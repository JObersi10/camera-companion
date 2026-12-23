#include <android/bitmap.h>
#include <android/log.h>
#include <jni.h>
#include <libheif/heif.h>
#include <libheif/heif_properties.h>

#include <algorithm>
#include <cstring>
#include <exception>
#include <memory>
#include <vector>

namespace {

using Context = std::unique_ptr<heif_context, decltype(&heif_context_free)>;
using Handle = std::unique_ptr<const heif_image_handle, decltype(&heif_image_handle_release)>;
using Image = std::unique_ptr<const heif_image, decltype(&heif_image_release)>;
using Options = std::unique_ptr<heif_decoding_options, decltype(&heif_decoding_options_free)>;

constexpr int kMaxDimension = 16384;
constexpr size_t kHeaderBytes = 256 * 1024;

bool succeeded(const heif_error& error, const char* step) {
    if (error.code == heif_error_Ok) return true;
    __android_log_print(ANDROID_LOG_WARN, "HeifDecoder", "%s failed: %s", step, error.message);
    return false;
}

struct Rect {
    int left, top, width, height;
};

/**
 * A smaller copy inside Sony's files. Sony stores it padded to the codec's block size but declares
 * the size without padding, which libheif rejects.
 */
struct Rendition {
    int width, height;
    int paddedWidth, paddedHeight;
};
constexpr Rendition kRenditions[] = {{320, 212, 320, 256}, {1616, 1080, 1664, 1088}};

uint32_t readBigEndian(const uint8_t* p) {
    return uint32_t{p[0]} << 24 | uint32_t{p[1]} << 16 | uint32_t{p[2]} << 8 | uint32_t{p[3]};
}

void writeBigEndian(uint8_t* p, uint32_t value) {
    for (int i = 0; i < 4; ++i) p[i] = static_cast<uint8_t>(value >> (24 - 8 * i));
}

/** Declares the stored size of Sony's padded copies, so that they decode. The padding is cropped later. */
void declarePaddedSizes(std::vector<uint8_t>& data) {
    constexpr uint8_t kSizeBox[] = {0, 0, 0, 20, 'i', 's', 'p', 'e', 0, 0, 0, 0};
    const auto end = data.begin() + static_cast<ptrdiff_t>(std::min(data.size(), kHeaderBytes));
    auto at = data.begin();
    while ((at = std::search(at, end, std::begin(kSizeBox), std::end(kSizeBox))) != end) {
        if (end - at < 20) return;
        uint8_t* size = &*at + sizeof(kSizeBox);
        for (const Rendition& r : kRenditions) {
            if (readBigEndian(size) == uint32_t(r.width) && readBigEndian(size + 4) == uint32_t(r.height)) {
                writeBigEndian(size, r.paddedWidth);
                writeBigEndian(size + 4, r.paddedHeight);
                break;
            }
        }
        at += 20;
    }
}

int longSide(const heif_image_handle* handle) {
    return std::max(heif_image_handle_get_width(handle), heif_image_handle_get_height(handle));
}

/** Degrees anticlockwise. */
int rotationOf(const heif_context* context, const heif_image_handle* handle) {
    const heif_item_id item = heif_image_handle_get_item_id(handle);
    heif_property_id property = 0;
    const int found = heif_item_get_properties_of_type(
        context, item, heif_item_property_type_transform_rotation, &property, 1);
    return found == 1 ? heif_item_get_property_transform_rotation_ccw(context, item, property) : 0;
}

/** Where the real picture sits after padding on the right and bottom has been rotated with it. */
Rect pictureArea(const Rendition& r, int rotation) {
    const int right = r.paddedWidth - r.width;
    const int bottom = r.paddedHeight - r.height;
    switch (rotation) {
        case 90: return {0, right, r.height, r.width};
        case 180: return {right, bottom, r.width, r.height};
        case 270: return {bottom, 0, r.height, r.width};
        default: return {0, 0, r.width, r.height};
    }
}

jobject createBitmap(JNIEnv* env, int width, int height) {
    jclass configClass = env->FindClass("android/graphics/Bitmap$Config");
    jfieldID field = env->GetStaticFieldID(configClass, "ARGB_8888", "Landroid/graphics/Bitmap$Config;");
    jobject config = env->GetStaticObjectField(configClass, field);
    jclass bitmapClass = env->FindClass("android/graphics/Bitmap");
    jmethodID create = env->GetStaticMethodID(
        bitmapClass, "createBitmap", "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
    return env->CallStaticObjectMethod(bitmapClass, create, width, height, config);
}

jobject toBitmap(JNIEnv* env, const heif_image* image, const Rect& area) {
    size_t sourceStride = 0;
    const uint8_t* source = heif_image_get_plane_readonly2(image, heif_channel_interleaved, &sourceStride);
    if (source == nullptr || area.width <= 0 || area.height <= 0 ||
        area.left + area.width > heif_image_get_width(image, heif_channel_interleaved) ||
        area.top + area.height > heif_image_get_height(image, heif_channel_interleaved)) {
        return nullptr;
    }
    jobject bitmap = createBitmap(env, area.width, area.height);
    if (env->ExceptionCheck() || bitmap == nullptr) return nullptr;
    AndroidBitmapInfo info{};
    void* target = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        AndroidBitmap_lockPixels(env, bitmap, &target) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return nullptr;
    }
    for (int row = 0; row < area.height; ++row) {
        std::memcpy(static_cast<uint8_t*>(target) + row * static_cast<size_t>(info.stride),
                    source + (area.top + row) * sourceStride + area.left * size_t{4}, area.width * size_t{4});
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return bitmap;
}

Image decodeRgb(const heif_image_handle* handle) {
    Options options(heif_decoding_options_alloc(), heif_decoding_options_free);
    // Sony's files disagree with themselves about the colour range. This picks the right one.
    options->autocorrect_broken_input = 1;
    heif_image* image = nullptr;
    succeeded(heif_decode_image(handle, &image, heif_colorspace_RGB, heif_chroma_interleaved_RGBA, options.get()),
              "Decoding");
    return {image, heif_image_release};
}

/** Decodes the smallest stored copy that is large enough, which is far faster than the full picture. */
jobject decodeRendition(JNIEnv* env, const heif_context* context, const heif_image_handle* primary, int wantedSize) {
    heif_item_id ids[8];
    const int count = heif_image_handle_get_list_of_thumbnail_IDs(primary, ids, 8);
    for (const Rendition& r : kRenditions) {
        if (r.width < wantedSize) continue;
        for (int i = 0; i < count; ++i) {
            heif_image_handle* raw = nullptr;
            if (heif_image_handle_get_thumbnail(primary, ids[i], &raw).code != heif_error_Ok) continue;
            Handle handle(raw, heif_image_handle_release);
            const int rotation = rotationOf(context, raw);
            if (longSide(raw) != r.paddedWidth || rotation != rotationOf(context, primary)) continue;
            Image image = decodeRgb(raw);
            if (image) return toBitmap(env, image.get(), pictureArea(r, rotation));
        }
    }
    return nullptr;
}

jobject decodePrimary(JNIEnv* env, const heif_image_handle* primary, int maxSize) {
    Image image = decodeRgb(primary);
    if (!image) return nullptr;
    int width = heif_image_get_width(image.get(), heif_channel_interleaved);
    int height = heif_image_get_height(image.get(), heif_channel_interleaved);
    if (const int64_t largest = std::max(width, height); largest > maxSize) {
        width = std::max<int>(1, static_cast<int>(int64_t{width} * maxSize / largest));
        height = std::max<int>(1, static_cast<int>(int64_t{height} * maxSize / largest));
        heif_image* scaled = nullptr;
        if (!succeeded(heif_image_scale_image(image.get(), &scaled, width, height, nullptr), "Scaling")) {
            return nullptr;
        }
        image.reset(scaled);
    }
    return toBitmap(env, image.get(), {0, 0, width, height});
}

jobject decode(JNIEnv* env, std::vector<uint8_t>& data, int maxSize) {
    declarePaddedSizes(data);
    Context context(heif_context_alloc(), heif_context_free);
    if (!context || !succeeded(heif_context_read_from_memory_without_copy(
                                   context.get(), data.data(), data.size(), nullptr), "Reading")) {
        return nullptr;
    }
    heif_image_handle* raw = nullptr;
    if (!succeeded(heif_context_get_primary_image_handle(context.get(), &raw), "Opening")) return nullptr;
    Handle primary(raw, heif_image_handle_release);
    if (longSide(raw) > kMaxDimension) return nullptr;
    if (jobject bitmap = decodeRendition(env, context.get(), raw, maxSize)) return bitmap;
    return env->ExceptionCheck() ? nullptr : decodePrimary(env, raw, maxSize);
}

}  // namespace

extern "C" JNIEXPORT jobject JNICALL
Java_io_github_jobersi10_cameracompanion_media_HeifDecoder_decode(
        JNIEnv* env, jobject, jbyteArray bytes, jint maxSize) {
    try {
        std::vector<uint8_t> data(env->GetArrayLength(bytes));
        env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(data.size()), reinterpret_cast<jbyte*>(data.data()));
        return decode(env, data, maxSize);
    } catch (const std::exception&) {
        return nullptr;
    }
}
