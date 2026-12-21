cmake_minimum_required(VERSION 3.28)
project(komorebi-native)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(ARIBCC_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(ARIBCC_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
set(ARIBCC_NO_RENDERER OFF CACHE BOOL "" FORCE)
set(ARIBCC_USE_EMBEDDED_FREETYPE ON CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POLICY_VERSION_MINIMUM 3.5 CACHE STRING "" FORCE)

include(FetchContent)
find_package(ZLIB REQUIRED)

# Both native subtitle renderers use the same FreeType build. Keep the B62
# WOFF configuration used by libaribcaption.
set(FT_DISABLE_ZLIB OFF CACHE BOOL "" FORCE)
set(FT_DISABLE_BZIP2 ON CACHE BOOL "" FORCE)
set(FT_DISABLE_PNG ON CACHE BOOL "" FORCE)
set(FT_DISABLE_HARFBUZZ ON CACHE BOOL "" FORCE)
set(FT_DISABLE_BROTLI ON CACHE BOOL "" FORCE)
FetchContent_Declare(freetype
    GIT_REPOSITORY https://github.com/freetype/freetype.git
    GIT_TAG VER-2-15-0
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(freetype)

set(HB_BUILD_UTILS OFF CACHE BOOL "" FORCE)
set(HB_BUILD_SUBSET OFF CACHE BOOL "" FORCE)
FetchContent_Declare(harfbuzz
    GIT_REPOSITORY https://github.com/harfbuzz/harfbuzz.git
    GIT_TAG 10.4.0
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(harfbuzz)

FetchContent_Declare(fribidi
    URL https://github.com/fribidi/fribidi/releases/download/v1.0.16/fribidi-1.0.16.tar.xz
)
FetchContent_MakeAvailable(fribidi)
configure_file(fribidi-config.h.in "${CMAKE_CURRENT_BINARY_DIR}/fribidi-config.h" @ONLY)
set(FRIBIDI_SOURCES
    fribidi.c fribidi-arabic.c fribidi-bidi.c fribidi-bidi-types.c
    fribidi-char-sets.c fribidi-char-sets-cap-rtl.c fribidi-char-sets-cp1255.c
    fribidi-char-sets-cp1256.c fribidi-char-sets-iso8859-6.c
    fribidi-char-sets-iso8859-8.c fribidi-char-sets-utf8.c fribidi-deprecated.c
    fribidi-joining.c fribidi-joining-types.c fribidi-mirroring.c
    fribidi-brackets.c fribidi-run.c fribidi-shape.c
)
list(TRANSFORM FRIBIDI_SOURCES PREPEND "${fribidi_SOURCE_DIR}/lib/")
add_library(fribidi STATIC ${FRIBIDI_SOURCES})
target_compile_options(fribidi PRIVATE -Wno-enum-conversion)
target_include_directories(fribidi PUBLIC "${fribidi_SOURCE_DIR}/lib" "${CMAKE_CURRENT_BINARY_DIR}")
target_compile_definitions(fribidi PRIVATE HAVE_STDLIB_H=1 HAVE_STRING_H=1 HAVE_STRINGIZE=1 STDC_HEADERS=1)

FetchContent_Declare(libass
    GIT_REPOSITORY https://github.com/libass/libass.git
    GIT_TAG 0.17.4
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(libass)
file(MAKE_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/libass-config")
configure_file(libass-config.h "${CMAKE_CURRENT_BINARY_DIR}/libass-config/config.h" COPYONLY)
set(LIBASS_SOURCES
    c/c_be_blur.c c/c_blend_bitmaps.c c/c_blur.c c/c_rasterizer.c
    ass.c ass_bitmap.c ass_bitmap_engine.c ass_blur.c ass_cache.c ass_drawing.c
    ass_filesystem.c ass_font.c ass_fontselect.c ass_library.c ass_outline.c
    ass_parse.c ass_rasterizer.c ass_render.c ass_render_api.c ass_shaper.c
    ass_string.c ass_strtod.c ass_utils.c
)
list(TRANSFORM LIBASS_SOURCES PREPEND "${libass_SOURCE_DIR}/libass/")
add_library(ass STATIC ${LIBASS_SOURCES})
target_include_directories(ass PUBLIC "${libass_SOURCE_DIR}" "${libass_SOURCE_DIR}/libass"
    PRIVATE "${CMAKE_CURRENT_BINARY_DIR}/libass-config")
target_compile_definitions(ass PRIVATE _GNU_SOURCE)
target_link_libraries(ass PUBLIC freetype harfbuzz fribidi)

set(PNG_SHARED OFF CACHE BOOL "" FORCE)
set(PNG_STATIC ON CACHE BOOL "" FORCE)
set(PNG_TESTS OFF CACHE BOOL "" FORCE)
set(PNG_TOOLS OFF CACHE BOOL "" FORCE)
FetchContent_Declare(libpng
    GIT_REPOSITORY https://github.com/pnggroup/libpng.git
    GIT_TAG v1.6.59
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(libpng)
if(NOT TARGET PNG::PNG)
    add_library(PNG::PNG INTERFACE IMPORTED GLOBAL)
    set_target_properties(PNG::PNG PROPERTIES
        INTERFACE_LINK_LIBRARIES "png_static;ZLIB::ZLIB"
        INTERFACE_INCLUDE_DIRECTORIES "${libpng_SOURCE_DIR};${libpng_BINARY_DIR}"
    )
endif()
set(PNG_PNG_INCLUDE_DIR "${libpng_SOURCE_DIR}" CACHE PATH "" FORCE)
set(PNG_LIBRARY png_static CACHE FILEPATH "" FORCE)

set(PLUTOSVG_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(PLUTOVG_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
FetchContent_Declare(plutosvg
    GIT_REPOSITORY https://github.com/sammycage/plutosvg.git
    GIT_TAG v0.0.8
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(plutosvg)

add_library(PkgConfig::PLUTOSVG INTERFACE IMPORTED GLOBAL)
target_link_libraries(PkgConfig::PLUTOSVG INTERFACE plutosvg)
set(PLUTOSVG_FOUND TRUE)
set(__pkg_config_checked_PLUTOSVG 999)
set(__pkg_config_arguments_PLUTOSVG "REQUIRED;IMPORTED_TARGET;plutosvg")

add_subdirectory(third_party/libaribcaption EXCLUDE_FROM_ALL)

# tlvdemux は playback helper を提供し、同じ libaribtlv source checkout を
# 内部でビルドする。libaribcaption は静的リンクのまま維持したいため、
# 追加後に BUILD_SHARED_LIBS を切り替える。
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(TLVDEMUX_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(TLVDEMUX_BUILD_WASM_BINDINGS OFF CACHE BOOL "" FORCE)
set(TLVDEMUX_LIBARIBTLV_SOURCE_DIR
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libaribtlv"
    CACHE PATH "" FORCE)
add_subdirectory(third_party/tlvdemux EXCLUDE_FROM_ALL)
# The Android integration consumes tlvdemux's playback state/damage helpers.
# Its optional MSE remux sources still target the pre-0.5.0 video-color header,
# so keep that browser output slice out of this native elementary-stream path.
set_property(TARGET tlvdemux PROPERTY SOURCES
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tlvdemux/src/hevc_metadata.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tlvdemux/src/mse/hevc_parser.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tlvdemux/src/mse/video_layer_state_machine.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tlvdemux/src/playback_damage.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tlvdemux/src/playback_timing.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tlvdemux/src/playback.cpp"
)

# 1. tsreadex のコアロジック（ソースファイル群）を定義
set(TSREADEX_CORE_SRC
    util.cpp
    id3conv.cpp
    servicefilter.cpp
    aac.cpp
    huffman.cpp
    traceb24.cpp
)

# 2. JNI の橋渡し役となる native-lib.cpp とコアロジックをまとめてライブラリにする
add_library(
    komorebi-native
    SHARED
    native-lib.cpp
    ass-renderer.cpp
    ${TSREADEX_CORE_SRC}
)

# 3. ログ出力用のライブラリをリンク（Android の Logcat 用）
find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(
    komorebi-native
    ${log-lib}
    ${jnigraphics-lib}
    aribcaption::aribcaption
    ass
    tlvdemux::tlvdemux
)

# インクルードディレクトリの設定（カレントディレクトリを参照）
target_include_directories(komorebi-native PRIVATE .)
