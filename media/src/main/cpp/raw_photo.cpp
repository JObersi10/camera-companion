#include "raw_photo.h"

#include <libraw/libraw.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <thread>

namespace {

constexpr int kLevels = 1024;

float brightness(float r, float g, float b) { return r * 0.2126f + g * 0.7152f + b * 0.0722f; }

/** How many of the values lie at or below each level, from 0 to 1. */
using Spread = std::array<float, kLevels>;

struct Measured {
    Spread spread{};
    float colour = 0;
};

/** The outer edge is left out, because lens corrections make it differ between RAW and JPEG. */
template <typename T>
Measured measure(const std::vector<T>& rgb, int width, int height, float full) {
    Measured result;
    double count = 0, colour = 0;
    const int left = width / 12, top = height / 12;
    const int step = std::max(1, width / 600);
    for (int y = top; y < height - top; y += step) {
        for (int x = left; x < width - left; x += step) {
            const T* p = &rgb[(size_t(y) * width + x) * 3];
            const float r = p[0] / full, g = p[1] / full, b = p[2] / full;
            const float light = brightness(r, g, b);
            result.spread[std::min(kLevels - 1, int(light * kLevels))] += 1;
            count += 1;
            // Very dark and very bright places say nothing about colour.
            if (light > 0.08f && light < 0.92f) colour += (std::max({r, g, b}) - std::min({r, g, b})) / light;
        }
    }
    float sum = 0;
    for (float& value : result.spread) {
        sum += value;
        value = count > 0 ? sum / float(count) : 0;
    }
    result.colour = count > 0 ? float(colour / count) : 0;
    return result;
}

/** A value between the noted distances, where [place] is 0 in the middle and 1 in the corners. */
float between(const std::vector<int>& values, float place) {
    const float at = std::clamp(place * float(values.size() - 1) - 0.5f, 0.f, float(values.size() - 1));
    const size_t below = std::min(values.size() - 2, size_t(at));
    return float(values[below]) + float(values[below + 1] - values[below]) * (at - float(below));
}

constexpr int kSteps = 2048;

/** Above this, a whole photo needs more memory than phones give to an app. */
constexpr int64_t kMostPixels = 64'000'000;

}  // namespace

void inParallel(int count, const std::function<void(int, int)>& work) {
    const int parts = std::clamp(int(std::thread::hardware_concurrency()), 1, 8);
    std::vector<std::thread> threads;
    for (int part = 1; part < parts; ++part) {
        threads.emplace_back(work, int(int64_t(count) * part / parts), int(int64_t(count) * (part + 1) / parts));
    }
    work(0, count / parts);
    for (auto& thread : threads) thread.join();
}

bool findPreviews(const void* file, size_t size, RawPreviews& result) {
    auto raw = std::make_unique<LibRaw>();
    if (raw->open_buffer(file, size) != LIBRAW_SUCCESS) return false;
    result.turn = raw->imgdata.sizes.flip;
    result.longest = std::max(raw->imgdata.sizes.width, raw->imgdata.sizes.height);
    const auto* bytes = static_cast<const uint8_t*>(file);
    const auto& list = raw->imgdata.thumbs_list;
    for (int i = 0; i < std::min(list.thumbcount, LIBRAW_THUMBNAIL_MAXCOUNT); ++i) {
        const auto& item = list.thumblist[i];
        const int64_t offset = item.toffset, length = item.tlength;
        if (offset <= 0 || length < 4 || offset > int64_t(size) - length) continue;
        // Some are not packed at all, or as HEVC. Every JPEG begins like this.
        if (bytes[offset] == 0xff && bytes[offset + 1] == 0xd8) result.jpegs.push_back({offset, length});
    }
    return true;
}

bool developRaw(const void* file, size_t size, bool half, bool brighten, DeepPicture& result) {
    auto raw = std::make_unique<LibRaw>();
    auto& options = raw->imgdata.params;
    options.output_bps = 16;
    options.output_color = 1;
    options.gamm[0] = 1 / 2.4;
    options.gamm[1] = 12.92;
    options.no_auto_bright = brighten ? 0 : 1;
    options.use_camera_wb = 1;
    options.half_size = half ? 1 : 0;
    // Blends blown highlights, so that they turn white instead of pink.
    options.highlight = 2;
    options.user_qual = 3;
    if (raw->open_buffer(file, size) != LIBRAW_SUCCESS) return false;
    if (int64_t(raw->imgdata.sizes.width) * raw->imgdata.sizes.height > kMostPixels) options.half_size = 1;
    // Fujifilm's sensors have a pattern of their own. Going over it three times takes half as long again, and hardly shows.
    if (raw->imgdata.idata.filters == LIBRAW_XTRANS) options.user_qual = 2;
    if (raw->unpack() != LIBRAW_SUCCESS) return false;
    if (raw->imgdata.other.iso_speed >= 1600) options.fbdd_noiserd = 1;
    if (raw->dcraw_process() != LIBRAW_SUCCESS) return false;
    int width = 0, height = 0, colors = 0, bits = 0;
    raw->get_mem_image_format(&width, &height, &colors, &bits);
    if ((colors != 3 && colors != 1) || bits != 16 || width <= 0 || height <= 0) return false;
    result.width = width;
    result.height = height;
    result.rgb.resize(size_t(width) * height * 3);
    if (raw->copy_mem_image(result.rgb.data(), width * 2 * colors, 0) != LIBRAW_SUCCESS) return false;
    // Cameras that only see black and white. From the end, so that nothing is overwritten before it was read.
    if (colors == 1) for (size_t i = size_t(width) * height; i-- > 0;) std::fill_n(&result.rgb[i * 3], 3, uint16_t(result.rgb[i]));
    return true;
}

void shrink(DeepPicture& picture, int maxSize) {
    const int longest = std::max(picture.width, picture.height);
    if (longest <= maxSize) return;
    const int width = std::max(1, int(int64_t(picture.width) * maxSize / longest));
    const int height = std::max(1, int(int64_t(picture.height) * maxSize / longest));
    std::vector<uint16_t> small(size_t(width) * height * 3);
    for (int y = 0; y < height; ++y) {
        const int top = int(int64_t(y) * picture.height / height);
        const int bottom = std::max(top + 1, int(int64_t(y + 1) * picture.height / height));
        for (int x = 0; x < width; ++x) {
            const int left = int(int64_t(x) * picture.width / width);
            const int right = std::max(left + 1, int(int64_t(x + 1) * picture.width / width));
            uint64_t sum[3] = {0, 0, 0};
            for (int row = top; row < bottom; ++row) {
                const uint16_t* p = &picture.rgb[(size_t(row) * picture.width + left) * 3];
                for (int column = left; column < right; ++column, p += 3) {
                    sum[0] += p[0]; sum[1] += p[1]; sum[2] += p[2];
                }
            }
            const uint64_t count = uint64_t(bottom - top) * (right - left);
            for (int c = 0; c < 3; ++c) small[(size_t(y) * width + x) * 3 + c] = uint16_t(sum[c] / count);
        }
    }
    picture = {width, height, std::move(small)};
}

void matchLook(DeepPicture& picture, const Reference& reference) {
    if (picture.rgb.empty() || reference.rgb.empty()) return;
    const Measured own = measure(picture.rgb, picture.width, picture.height, 65535.f);
    const Measured wanted = measure(reference.rgb, reference.width, reference.height, 255.f);

    // For every brightness, the one that takes the same place in the other picture.
    std::array<float, kLevels + 1> curve{};
    int at = 0;
    for (int level = 0; level < kLevels; ++level) {
        while (at < kLevels - 1 && wanted.spread[at] < own.spread[level]) ++at;
        curve[level + 1] = float(at + 1) / kLevels;
    }
    // Few pixels lie at the ends, so the curve is led to black and white instead of jumping.
    curve[0] = 0;
    curve[kLevels] = 1;
    std::array<float, kLevels + 1> smooth = curve;
    for (int pass = 0; pass < 3; ++pass) {
        const auto before = smooth;
        for (int level = 1; level < kLevels; ++level) {
            const int reach = std::min({24, level, kLevels - level});
            float sum = 0;
            for (int i = -reach; i <= reach; ++i) sum += before[level + i];
            smooth[level] = sum / float(2 * reach + 1);
        }
    }
    const float strength = own.colour > 0.01f ? std::clamp(wanted.colour / own.colour, 0.8f, 1.4f) : 1.f;

    const size_t row = size_t(picture.width) * 3;
    inParallel(picture.height, [&](int from, int until) {
    for (size_t i = from * row; i < until * row; i += 3) {
        uint16_t* p = &picture.rgb[i];
        const float r = p[0] / 65535.f, g = p[1] / 65535.f, b = p[2] / 65535.f;
        const float light = brightness(r, g, b);
        const float place = std::clamp(light, 0.f, 1.f) * kLevels;
        const int below = std::min(kLevels - 1, int(place));
        const float target = smooth[below] + (smooth[below + 1] - smooth[below]) * (place - float(below));
        const float gain = light > 0.0005f ? target / light : 1.f;
        const float colours[3] = {r, g, b};
        for (int c = 0; c < 3; ++c) {
            const float value = target + (colours[c] * gain - target) * strength;
            p[c] = uint16_t(std::clamp(value, 0.f, 1.f) * 65535.f + 0.5f);
        }
    }
    });
}

void correctLens(DeepPicture& picture, const LensFaults& faults) {
    const bool bends = faults.distortion.size() > 1;
    const bool fringes = faults.red.size() > 1 && faults.blue.size() == faults.red.size();
    if ((!bends && !fringes) || picture.rgb.empty()) return;

    // How much further out than its place a pixel is found, for each colour.
    std::array<std::array<float, kSteps + 1>, 3> reach{};
    for (int i = 0; i <= kSteps; ++i) {
        const float place = float(i) / kSteps;
        const float bend = bends ? 1 + between(faults.distortion, place) / 16384.f : 1.f;
        reach[0][i] = bend * (fringes ? 1 + between(faults.red, place) / 2097152.f : 1.f);
        reach[1][i] = bend;
        reach[2][i] = bend * (fringes ? 1 + between(faults.blue, place) / 2097152.f : 1.f);
    }

    const int width = picture.width, height = picture.height;
    const float middleX = (width - 1) / 2.f, middleY = (height - 1) / 2.f;
    const float corner = std::hypot(middleX, middleY);
    // As much of the picture as possible, without empty places at the edges.
    float scale = bends ? 2.f : 1.f;
    for (const float edge : {std::min(middleX, middleY) / corner, std::max(middleX, middleY) / corner, 1.f}) {
        float fits = 1;
        for (int pass = 0; pass < 8; ++pass) fits = 1 / reach[1][std::clamp(int(edge * fits * kSteps), 0, kSteps)];
        scale = std::min(scale, fits);
    }

    std::vector<uint16_t> straight(picture.rgb.size());
    inParallel(height, [&](int from, int until) {
        for (int y = from; y < until; ++y) {
            const float down = (y - middleY) * scale;
            uint16_t* out = &straight[size_t(y) * width * 3];
            for (int x = 0; x < width; ++x, out += 3) {
                const float across = (x - middleX) * scale;
                const int step = std::min(kSteps, int(std::sqrt(across * across + down * down) / corner * kSteps));
                for (int c = 0; c < 3; ++c) {
                    const float atX = std::clamp(middleX + across * reach[c][step], 0.f, width - 1.001f);
                    const float atY = std::clamp(middleY + down * reach[c][step], 0.f, height - 1.001f);
                    const int left = int(atX), top = int(atY);
                    const float u = atX - left, v = atY - top;
                    const uint16_t* p = &picture.rgb[(size_t(top) * width + left) * 3 + c];
                    const uint16_t* q = p + size_t(width) * 3;
                    const float value = (p[0] * (1 - u) + p[3] * u) * (1 - v) + (q[0] * (1 - u) + q[3] * u) * v;
                    out[c] = uint16_t(std::min(65535.f, value + 0.5f));
                }
            }
        }
    });
    picture.rgb.swap(straight);
}
