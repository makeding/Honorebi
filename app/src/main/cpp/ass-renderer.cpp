#include <android/bitmap.h>
#include <jni.h>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>
#include <libass/ass.h>

struct AssRenderer {
    ASS_Library *library;
    ASS_Renderer *renderer;
    ASS_Track *track;
    std::string fontPath;
};

extern "C" JNIEXPORT jlong JNICALL
Java_com_beeregg2001_komorebi_NativeLib_openAssRenderer(JNIEnv *env, jobject, jstring fontPath) {
    const char *path = env->GetStringUTFChars(fontPath, nullptr);
    auto *ctx = new AssRenderer{};
    ctx->fontPath = path;
    ctx->library = ass_library_init();
    ass_set_extract_fonts(ctx->library, 1);
    ctx->renderer = ass_renderer_init(ctx->library);
    ass_set_fonts(ctx->renderer, path, nullptr, ASS_FONTPROVIDER_NONE, nullptr, 1);
    ctx->track = ass_new_track(ctx->library);
    env->ReleaseStringUTFChars(fontPath, path);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_addAssFont(JNIEnv *env, jobject, jlong handle, jstring name, jbyteArray data) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    const char *fontName = env->GetStringUTFChars(name, nullptr);
    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    ass_add_font(ctx->library, fontName, reinterpret_cast<char *>(bytes), env->GetArrayLength(data));
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    env->ReleaseStringUTFChars(name, fontName);
    ass_set_fonts(ctx->renderer, ctx->fontPath.c_str(), nullptr, ASS_FONTPROVIDER_NONE, nullptr, 1);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_setAssData(JNIEnv *env, jobject, jlong handle, jbyteArray data) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_free_track(ctx->track);
    const jsize size = env->GetArrayLength(data);
    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    ctx->track = ass_read_memory(ctx->library, reinterpret_cast<char *>(bytes), size, nullptr);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_setAssHeader(JNIEnv *env, jobject, jlong handle, jbyteArray data) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_free_track(ctx->track);
    ctx->track = ass_new_track(ctx->library);
    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    ass_process_codec_private(ctx->track, reinterpret_cast<char *>(bytes), env->GetArrayLength(data));
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_resetAssTrack(JNIEnv *, jobject, jlong handle) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_free_track(ctx->track);
    ctx->track = ass_new_track(ctx->library);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_addAssSample(JNIEnv *env, jobject, jlong handle, jbyteArray data, jlong startMs, jlong durationMs) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    ass_process_chunk(ctx->track, reinterpret_cast<char *>(bytes), env->GetArrayLength(data), startMs, durationMs);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_flushAss(JNIEnv *, jobject, jlong handle) {
    ass_flush_events(reinterpret_cast<AssRenderer *>(handle)->track);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_setAssStyle(JNIEnv *, jobject, jlong handle, jfloat scale, jint styleMode) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ASS_Style style{};
    static char empty[] = "";
    style.Name = empty;
    style.FontName = empty;
    style.ScaleX = 1;
    style.ScaleY = 1;
    style.BorderStyle = (styleMode == 3 || styleMode == 4) ? 3 : 1;
    style.Outline = styleMode == 0 || styleMode == 2 ? 0 : 2;
    style.Shadow = styleMode == 1 ? 1 : styleMode == 2 ? 2 : 0;
    int overrideFlags = ASS_OVERRIDE_BIT_SELECTIVE_FONT_SCALE | ASS_OVERRIDE_BIT_BORDER;
    if (styleMode == 3 || styleMode == 4) {
        style.PrimaryColour = 0xFFFFFF00;
        style.SecondaryColour = 0xFFFFFF00;
        style.OutlineColour = styleMode == 3 ? 0x00000000 : 0x00000052;
        style.BackColour = 0x00000000;
        overrideFlags |= ASS_OVERRIDE_BIT_COLORS;
    }
    ass_set_selective_style_override(ctx->renderer, &style);
    ass_set_selective_style_override_enabled(ctx->renderer, overrideFlags);
    ass_set_font_scale(ctx->renderer, scale);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_closeAssRenderer(JNIEnv *, jobject, jlong handle) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_free_track(ctx->track);
    ass_renderer_done(ctx->renderer);
    ass_library_done(ctx->library);
    delete ctx;
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_renderAss(JNIEnv *env, jobject, jlong handle, jobject bitmap, jlong timeMs, jintArray offsets) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    AndroidBitmapInfo info;
    AndroidBitmap_getInfo(env, bitmap, &info);
    void *pixels;
    AndroidBitmap_lockPixels(env, bitmap, &pixels);
    std::memset(pixels, 0, info.stride * info.height);
    ass_set_frame_size(ctx->renderer, info.width, info.height);
    ASS_Image *images = ass_render_frame(ctx->renderer, ctx->track, timeMs, nullptr);
    jint *shifts = images ? env->GetIntArrayElements(offsets, nullptr) : nullptr;
    int index = 0;
    for (ASS_Image *image = images; image; image = image->next) {
        const int shift = shifts[index++];
        const int red = image->color >> 24;
        const int green = (image->color >> 16) & 255;
        const int blue = (image->color >> 8) & 255;
        const int opacity = 255 - (image->color & 255);
        for (int y = 0; y < image->h; ++y) {
            const int dy = image->dst_y + y - shift;
            if (dy < 0 || dy >= static_cast<int>(info.height)) continue;
            auto *row = static_cast<uint8_t *>(pixels) + dy * info.stride;
            for (int x = 0; x < image->w; ++x) {
                const int dx = image->dst_x + x;
                if (dx < 0 || dx >= static_cast<int>(info.width)) continue;
                const int alpha = image->bitmap[y * image->stride + x] * opacity / 255;
                auto *pixel = row + dx * 4;
                pixel[0] = (red * alpha + pixel[0] * (255 - alpha)) / 255;
                pixel[1] = (green * alpha + pixel[1] * (255 - alpha)) / 255;
                pixel[2] = (blue * alpha + pixel[2] * (255 - alpha)) / 255;
                pixel[3] = alpha + pixel[3] * (255 - alpha) / 255;
            }
        }
    }
    if (shifts) env->ReleaseIntArrayElements(offsets, shifts, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_beeregg2001_komorebi_NativeLib_assRegions(JNIEnv *env, jobject, jlong handle, jint width, jint height, jlong timeMs) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_set_frame_size(ctx->renderer, width, height);
    std::vector<jint> regions;
    for (ASS_Image *image = ass_render_frame(ctx->renderer, ctx->track, timeMs, nullptr); image; image = image->next) {
        regions.insert(regions.end(), {image->dst_x, image->dst_y, image->w, image->h});
    }
    jintArray result = env->NewIntArray(regions.size());
    env->SetIntArrayRegion(result, 0, regions.size(), regions.data());
    return result;
}
