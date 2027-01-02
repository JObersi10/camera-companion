#pragma once

#include <cstddef>
#include <cstdint>
#include <functional>
#include <memory>
#include <vector>

/** A picture with 16 bits per colour, row by row, already upright and in the usual sRGB brightness curve. */
struct DeepPicture {
    int width = 0, height = 0;
    std::vector<uint16_t> rgb;
};

/** The JPEG that the camera made of the same photo. */
struct Reference {
    int width = 0, height = 0;
    std::vector<uint8_t> rgb;
};

/** Calls [work] with parts of 0 until [count], on several processor cores at once. */
void inParallel(int count, const std::function<void(int from, int until)>& work);

/** Where the JPEGs lie that the camera put into its RAW file. */
struct RawPreviews {
    /** 0 is upright, 3 upside down, 5 a quarter turn anticlockwise and 6 clockwise. */
    int turn = 0;
    /** How many pixels the longer side of the whole photo has. */
    int longest = 0;
    struct Jpeg { int64_t offset, length; };
    std::vector<Jpeg> jpegs;
};

/** False if the file is no RAW file, or one that LibRaw does not know. */
bool findPreviews(const void* file, size_t size, RawPreviews& result);

/**
 * Develops a RAW file with the camera's white balance. With [half], it takes a quarter of the time and size. [brighten]
 * is for files without a picture of the camera to compare with.
 */
bool developRaw(const void* file, size_t size, bool half, bool brighten, DeepPicture& result);

/**
 * What the camera noted about the faults of the lens, at evenly spaced distances from the middle. An empty
 * list means that nothing is to be corrected. The numbers are as stored in the file.
 */
struct LensFaults {
    std::vector<int> distortion, red, blue;
};

/** Straightens lines and puts the colours on top of each other, like the camera does. */
void correctLens(DeepPicture& picture, const LensFaults& faults);

/** Makes the picture at most [maxSize] long by averaging, which also removes noise. */
void shrink(DeepPicture& picture, int maxSize);

/**
 * Gives [picture] the brightness and strength of colour of [reference]. A RAW file holds no look, so without
 * this it would be darker and flatter than the photo the photographer saw on the camera.
 */
void matchLook(DeepPicture& picture, const Reference& reference);
