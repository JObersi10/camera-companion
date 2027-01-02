#include <android/bitmap.h>
#include <android/log.h>
#include <jni.h>
#include <libheif/heif.h>
#include <libheif/heif_properties.h>

#include "raw_photo.h"

#include <sys/mman.h>
#include <sys/stat.h>

#include <algorithm>
#include <cstring>
#include <exception>
#include <memory>
#include <mutex>
#include <new>
#include <unordered_map>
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

Image decodeRgb(const heif_image_handle* handle, heif_chroma chroma) {
    Options options(heif_decoding_options_alloc(), heif_decoding_options_free);
    // Sony's files disagree with themselves about the colour range. This picks the right one.
    options->autocorrect_broken_input = 1;
    heif_image* image = nullptr;
    succeeded(heif_decode_image(handle, &image, heif_colorspace_RGB, chroma, options.get()), "Decoding");
    return {image, heif_image_release};
}

/** The smallest stored copy that is large enough, which decodes far faster than the full picture. */
Image pickRendition(const heif_context* context, const heif_image_handle* primary, int wantedSize, heif_chroma chroma, Rect& area) {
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
            Image image = decodeRgb(raw, chroma);
            if (!image) continue;
            area = pictureArea(r, rotation);
            return image;
        }
    }
    return {nullptr, heif_image_release};
}

/** The full picture, made smaller if its longer side exceeds [maxSize]. */
Image pickPrimary(const heif_image_handle* primary, int maxSize, heif_chroma chroma, Rect& area) {
    Image image = decodeRgb(primary, chroma);
    if (!image) return image;
    int width = heif_image_get_width(image.get(), heif_channel_interleaved);
    int height = heif_image_get_height(image.get(), heif_channel_interleaved);
    if (const int64_t largest = std::max(width, height); largest > maxSize) {
        width = std::max<int>(1, static_cast<int>(int64_t{width} * maxSize / largest));
        height = std::max<int>(1, static_cast<int>(int64_t{height} * maxSize / largest));
        heif_image* scaled = nullptr;
        if (!succeeded(heif_image_scale_image(image.get(), &scaled, width, height, nullptr), "Scaling")) {
            return {nullptr, heif_image_release};
        }
        image.reset(scaled);
    }
    area = {0, 0, width, height};
    return image;
}

Image pick(std::vector<uint8_t>& data, int maxSize, heif_chroma chroma, Rect& area) {
    declarePaddedSizes(data);
    Context context(heif_context_alloc(), heif_context_free);
    if (!context || !succeeded(heif_context_read_from_memory_without_copy(
                                   context.get(), data.data(), data.size(), nullptr), "Reading")) {
        return {nullptr, heif_image_release};
    }
    heif_image_handle* raw = nullptr;
    if (!succeeded(heif_context_get_primary_image_handle(context.get(), &raw), "Opening")) return {nullptr, heif_image_release};
    Handle primary(raw, heif_image_handle_release);
    if (longSide(raw) > kMaxDimension) return {nullptr, heif_image_release};
    if (Image image = pickRendition(context.get(), raw, maxSize, chroma, area)) return image;
    return pickPrimary(raw, maxSize, chroma, area);
}

/** Keeps all brightness levels of the file, spread over 16 bits. */
bool toDeepPicture(const heif_image* image, const Rect& area, DeepPicture& result) {
    size_t stride = 0;
    const uint8_t* source = heif_image_get_plane_readonly2(image, heif_channel_interleaved, &stride);
    const int bits = heif_image_get_bits_per_pixel_range(image, heif_channel_interleaved);
    if (source == nullptr || bits < 8 || bits > 16 || area.width <= 0 || area.height <= 0 ||
        area.left + area.width > heif_image_get_width(image, heif_channel_interleaved) ||
        area.top + area.height > heif_image_get_height(image, heif_channel_interleaved)) {
        return false;
    }
    result.width = area.width;
    result.height = area.height;
    result.rgb.resize(size_t(area.width) * area.height * 3);
    const uint32_t full = (1u << bits) - 1;
    for (int row = 0; row < area.height; ++row) {
        const auto* in = reinterpret_cast<const uint16_t*>(source + (area.top + row) * stride) + area.left * size_t{3};
        uint16_t* out = &result.rgb[size_t(row) * area.width * 3];
        for (int i = 0; i < area.width * 3; ++i) out[i] = uint16_t(std::min<uint32_t>(in[i], full) * 65535u / full);
    }
    return true;
}

/** Lent to Java until it gives them back, so that a photo never has to be in memory twice. */
std::mutex lentLock;
std::unordered_map<void*, std::vector<uint16_t>> lent;

void giveBack(void* memory) {
    std::vector<uint16_t> last;
    const std::lock_guard<std::mutex> guard(lentLock);
    if (const auto found = lent.find(memory); found != lent.end()) {
        last = std::move(found->second);
        lent.erase(found);
    }
}

/** The numbers stay outside Java's memory, which is too small for them on many phones. */
jobject toDeepPhoto(JNIEnv* env, DeepPicture& picture) {
    const size_t bytes = picture.rgb.size() * sizeof(uint16_t);
    void* memory = picture.rgb.data();
    {
        const std::lock_guard<std::mutex> guard(lentLock);
        lent.emplace(memory, std::move(picture.rgb));
    }
    jobject buffer = env->NewDirectByteBuffer(memory, static_cast<jlong>(bytes));
    jclass type = env->FindClass("app/jobersi10/cameracompanion/media/DeepPhoto");
    jobject photo = buffer == nullptr || type == nullptr ? nullptr
        : env->NewObject(type, env->GetMethodID(type, "<init>", "(IILjava/nio/ByteBuffer;)V"), picture.width, picture.height, buffer);
    if (photo == nullptr) giveBack(memory);
    return photo;
}

/** Too little memory is something else than a file that cannot be read, so Java hears of it. */
jobject outOfMemory(JNIEnv* env) {
    if (jclass type = env->FindClass("java/lang/OutOfMemoryError"); type != nullptr) env->ThrowNew(type, "Photo too large");
    return nullptr;
}

std::vector<int> toVector(JNIEnv* env, jintArray values) {
    std::vector<int> result(env->GetArrayLength(values));
    env->GetIntArrayRegion(values, 0, static_cast<jsize>(result.size()), result.data());
    return result;
}

Reference toReference(JNIEnv* env, jobject bitmap) {
    Reference result;
    AndroidBitmapInfo info{};
    void* pixels = nullptr;
    if (bitmap == nullptr || AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return result;
    }
    result.width = static_cast<int>(info.width);
    result.height = static_cast<int>(info.height);
    result.rgb.resize(size_t(info.width) * info.height * 3);
    for (uint32_t row = 0; row < info.height; ++row) {
        const auto* in = static_cast<const uint8_t*>(pixels) + row * size_t{info.stride};
        uint8_t* out = &result.rgb[size_t(row) * info.width * 3];
        for (uint32_t x = 0; x < info.width; ++x, in += 4, out += 3) std::memcpy(out, in, 3);
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return result;
}

/** A file in memory without reading it all at once. */
class MappedFile {
public:
    explicit MappedFile(int descriptor) {
        struct stat status{};
        if (fstat(descriptor, &status) != 0 || status.st_size <= 0) return;
        void* mapped = mmap(nullptr, static_cast<size_t>(status.st_size), PROT_READ, MAP_PRIVATE, descriptor, 0);
        if (mapped == MAP_FAILED) return;
        data = mapped;
        size = static_cast<size_t>(status.st_size);
    }
    ~MappedFile() { if (data != nullptr) munmap(data, size); }
    MappedFile(const MappedFile&) = delete;
    MappedFile& operator=(const MappedFile&) = delete;

    void* data = nullptr;
    size_t size = 0;
};

}  // namespace

extern "C" JNIEXPORT jobject JNICALL
Java_app_jobersi10_cameracompanion_media_HeifDecoder_decode(
        JNIEnv* env, jobject, jbyteArray bytes, jint maxSize) {
    try {
        std::vector<uint8_t> data(env->GetArrayLength(bytes));
        env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(data.size()), reinterpret_cast<jbyte*>(data.data()));
        Rect area{};
        Image image = pick(data, maxSize, heif_chroma_interleaved_RGBA, area);
        return image ? toBitmap(env, image.get(), area) : nullptr;
    } catch (const std::bad_alloc&) {
        return outOfMemory(env);
    } catch (const std::exception&) {
        return nullptr;
    }
}

extern "C" JNIEXPORT jobject JNICALL
Java_app_jobersi10_cameracompanion_media_DeepNative_heif(JNIEnv* env, jobject, jbyteArray bytes, jint maxSize) {
    try {
        std::vector<uint8_t> data(env->GetArrayLength(bytes));
        env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(data.size()), reinterpret_cast<jbyte*>(data.data()));
        Rect area{};
        Image image = pick(data, maxSize, heif_chroma_interleaved_RRGGBB_LE, area);
        DeepPicture picture;
        return image && toDeepPicture(image.get(), area, picture) ? toDeepPhoto(env, picture) : nullptr;
    } catch (const std::bad_alloc&) {
        return outOfMemory(env);
    } catch (const std::exception&) {
        return nullptr;
    }
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_app_jobersi10_cameracompanion_media_DeepNative_previews(JNIEnv* env, jobject, jint descriptor) {
    try {
        const MappedFile file(descriptor);
        RawPreviews previews;
        if (file.data == nullptr || !findPreviews(file.data, file.size, previews)) return nullptr;
        std::vector<jlong> numbers{previews.turn, previews.longest};
        for (const auto& jpeg : previews.jpegs) numbers.insert(numbers.end(), {jpeg.offset, jpeg.length});
        jlongArray result = env->NewLongArray(static_cast<jsize>(numbers.size()));
        if (result != nullptr) env->SetLongArrayRegion(result, 0, static_cast<jsize>(numbers.size()), numbers.data());
        return result;
    } catch (const std::bad_alloc&) {
        outOfMemory(env);
        return nullptr;
    } catch (const std::exception&) {
        return nullptr;
    }
}

extern "C" JNIEXPORT jobject JNICALL
Java_app_jobersi10_cameracompanion_media_DeepNative_raw(
        JNIEnv* env, jobject, jint descriptor, jint maxSize, jintArray distortion, jintArray red, jintArray blue, jobject look) {
    try {
        DeepPicture picture;
        {
            const MappedFile file(descriptor);
            // A photo of 26 megapixels is still 3100 pixels long at half its size.
            if (file.data == nullptr || !developRaw(file.data, file.size, maxSize <= 2000, look == nullptr, picture)) return nullptr;
        }
        correctLens(picture, {toVector(env, distortion), toVector(env, red), toVector(env, blue)});
        shrink(picture, maxSize);
        matchLook(picture, toReference(env, look));
        return toDeepPhoto(env, picture);
    } catch (const std::bad_alloc&) {
        return outOfMemory(env);
    } catch (const std::exception&) {
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_app_jobersi10_cameracompanion_media_DeepNative_free(JNIEnv* env, jobject, jobject buffer) {
    giveBack(env->GetDirectBufferAddress(buffer));
}
