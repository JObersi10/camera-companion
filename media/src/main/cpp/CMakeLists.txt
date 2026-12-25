cmake_minimum_required(VERSION 3.22.1)
project(companion_media LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
add_compile_options(-ffunction-sections -fdata-sections)

include(FetchContent)

foreach(option ENABLE_DECODER ENABLE_ENCODER ENABLE_SHERLOCK265 ENABLE_SDL
        ENABLE_INTERNAL_DEVELOPMENT_TOOLS WITH_FUZZERS ENABLE_AVX512)
    set(${option} OFF CACHE BOOL "" FORCE)
endforeach()
FetchContent_Declare(libde265
    URL https://github.com/strukturag/libde265/releases/download/v1.1.3/libde265-1.1.3.tar.gz
    URL_HASH SHA256=554228bd17788c99a7e63b37ab5634722190e6e2bf60c1dcb01cef328e133905)
FetchContent_MakeAvailable(libde265)
target_include_directories(de265 PUBLIC
    "$<BUILD_INTERFACE:${libde265_SOURCE_DIR}>" "$<BUILD_INTERFACE:${libde265_BINARY_DIR}>")
target_compile_definitions(de265 PUBLIC LIBDE265_STATIC_BUILD)
set(LIBDE265_INCLUDE_DIR "${libde265_SOURCE_DIR}" CACHE PATH "" FORCE)
set(LIBDE265_LIBRARY de265 CACHE STRING "" FORCE)

# Only HEVC decoding is needed. Everything else would add size and attack surface.
foreach(option WITH_X265 WITH_KVAZAAR WITH_UVG266 WITH_VVDEC WITH_VVENC WITH_X264 WITH_OpenH264_DECODER
        WITH_DAV1D WITH_AOM_DECODER WITH_AOM_ENCODER WITH_SvtEnc WITH_RAV1E WITH_JPEG_DECODER
        WITH_JPEG_ENCODER WITH_OpenJPEG_ENCODER WITH_OpenJPEG_DECODER WITH_FFMPEG_DECODER
        WITH_OPENJPH_ENCODER ENABLE_PLUGIN_LOADING WITH_EXAMPLES WITH_GDK_PIXBUF BUILD_TESTING
        BUILD_DOCUMENTATION WITH_LIBSHARPYUV WITH_UNCOMPRESSED_CODEC WITH_HEADER_COMPRESSION
        WITH_LIBDE265_PLUGIN)
    set(${option} OFF CACHE BOOL "" FORCE)
endforeach()
set(WITH_LIBDE265 ON CACHE BOOL "" FORCE)
set(ENABLE_PARALLEL_TILE_DECODING ON CACHE BOOL "" FORCE)
FetchContent_Declare(libheif
    URL https://github.com/strukturag/libheif/releases/download/v1.23.7/libheif-1.23.7.tar.gz
    URL_HASH SHA256=f7483e818503ea6224c8863e4a56ac02c7089021a98472c811c12aa19faf2475)
FetchContent_MakeAvailable(libheif)

# LibRaw has no build files for CMake. The files ending in _ph only exist for smaller builds.
FetchContent_Declare(libraw
    URL https://github.com/LibRaw/LibRaw/archive/refs/tags/0.22.3.tar.gz
    URL_HASH SHA256=7edf96c5b70cff88980a02ab0fc8af125cb6a4a377985573c654439d9d02355c)
FetchContent_MakeAvailable(libraw)
file(GLOB libraw_sources "${libraw_SOURCE_DIR}/src/*/*.cpp" "${libraw_SOURCE_DIR}/src/libraw_*.cpp")
list(FILTER libraw_sources EXCLUDE REGEX "_ph\\.cpp$")
add_library(raw STATIC ${libraw_sources})
target_include_directories(raw PUBLIC "${libraw_SOURCE_DIR}")
target_compile_definitions(raw PUBLIC NO_JASPER NO_LCMS NO_JPEG LIBRAW_NODLL)
target_compile_options(raw PRIVATE -w -O2 -fexceptions -frtti)
set_target_properties(raw PROPERTIES CXX_STANDARD 17)

add_library(companion_media SHARED media_jni.cpp raw_photo.cpp)
target_include_directories(companion_media PRIVATE
    "${libheif_SOURCE_DIR}/libheif/api" "${libheif_BINARY_DIR}")
target_compile_definitions(companion_media PRIVATE LIBHEIF_STATIC_BUILD)
target_link_libraries(companion_media PRIVATE heif de265 raw jnigraphics log)
target_link_options(companion_media PRIVATE
    "LINKER:--gc-sections" "LINKER:--exclude-libs,ALL" "LINKER:-z,max-page-size=16384")
