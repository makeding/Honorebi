#include <android/bitmap.h>
#include <jni.h>
#include <algorithm>
#include <cctype>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>
#include <libass/ass.h>

namespace {

constexpr int ASS_STYLE_MODE_ARIB = 3;
constexpr uint32_t ARIB_BOX_COLOR = 0x00000070;
constexpr double ARIB_SAFE_BOTTOM_MARGIN_FRACTION = 0.085;
constexpr double MAX_NORMAL_DIALOGUE_MARGIN_FRACTION = 0.25;

struct InkRows {
    int top;
    int bottom; // exclusive
};

// libass bitmaps include transparent rasterizer padding. Measure the visible
// edges at half coverage, independently of the layer's display opacity.
InkRows inkRows(const ASS_Image &image) {
    if (!image.w || !image.h) return {image.dst_y, image.dst_y};
    auto covered = [&](int y) {
        const auto *row = image.bitmap + y * image.stride;
        return std::any_of(row, row + image.w, [](uint8_t alpha) { return alpha >= 128; });
    };
    int top = 0, bottom = image.h;
    while (top < bottom && !covered(top)) ++top;
    while (bottom > top && !covered(bottom - 1)) --bottom;
    return {image.dst_y + top, image.dst_y + bottom};
}

// BorderStyle 3 centers the font's ascent/descent box, not its painted glyphs.
// libass emits each event's outlines first, then its text runs in line order.
// Keep a shared baseline across inline style changes and leave the box fixed.
std::vector<int> aribTextOffsets(const ASS_Image *images) {
    std::vector<int> offsets;
    for (const ASS_Image *image = images; image;) {
        if (image->type != ASS_Image::IMAGE_TYPE_OUTLINE || image->color != ARIB_BOX_COLOR) {
            offsets.push_back(0);
            image = image->next;
            continue;
        }
        const auto *firstBox = image;
        while (image && image->type == ASS_Image::IMAGE_TYPE_OUTLINE) {
            offsets.push_back(0);
            image = image->next;
        }
        const auto *firstText = image;
        for (auto *outline = firstBox; outline != firstText; outline = outline->next) {
            if (!image || image->type != ASS_Image::IMAGE_TYPE_CHARACTER) break;
            if (outline->color != ARIB_BOX_COLOR) continue;
            const auto bounds = inkRows(*outline);
            InkRows text{bounds.bottom, bounds.top};
            const auto start = offsets.size();
            while (image && image->type == ASS_Image::IMAGE_TYPE_CHARACTER) {
                const auto rows = inkRows(*image);
                if (rows.top < bounds.top || rows.bottom > bounds.bottom) break;
                if (rows.top < rows.bottom) {
                    text.top = std::min(text.top, rows.top);
                    text.bottom = std::max(text.bottom, rows.bottom);
                }
                offsets.push_back(0);
                image = image->next;
            }
            if (text.top < text.bottom) {
                const int dy = (bounds.top + bounds.bottom - text.top - text.bottom) / 2;
                std::fill(offsets.begin() + start, offsets.end(), dy);
            }
        }
    }
    return offsets;
}

bool startsWithTag(const char *p, const char *tag) {
    const size_t len = std::strlen(tag);
    if (std::strncmp(p, tag, len) != 0) return false;
    const char next = p[len];
    return next == '\0' || next == '\\' || next == '}' || next == '(' ||
           std::isdigit(static_cast<unsigned char>(next)) || next == '-' || next == '+' || next == '.';
}

struct EventOverrideAnalysis {
    bool isEffectOrPositioned = false;
    int inlineValign = -1; // -1 = unset, 0 = bottom, 4 = top, 8 = middle
};

EventOverrideAnalysis analyzeEventText(const char *text) {
    EventOverrideAnalysis result{};
    if (!text) return result;
    const char *p = text;
    while (*p) {
        if (p[0] == '\\' && p[1] != '\0') {
            p += 2;
            continue;
        }
        if (*p != '{') {
            ++p;
            continue;
        }
        ++p;
        while (*p && *p != '}') {
            if (*p == '\\') {
                const char *tag = p + 1;
                if (startsWithTag(tag, "pos") || startsWithTag(tag, "move") ||
                    startsWithTag(tag, "clip") || startsWithTag(tag, "iclip") ||
                    startsWithTag(tag, "org") || startsWithTag(tag, "pbo") ||
                    startsWithTag(tag, "t") ||
                    startsWithTag(tag, "kf") || startsWithTag(tag, "ko") ||
                    startsWithTag(tag, "kt") || startsWithTag(tag, "k") ||
                    (tag[0] == 'p' && (tag[1] == '\0' || tag[1] == '\\' || tag[1] == '}' ||
                                       std::isdigit(static_cast<unsigned char>(tag[1]))))) {
                    result.isEffectOrPositioned = true;
                } else if (tag[0] == 'a' && tag[1] == 'n' &&
                           std::isdigit(static_cast<unsigned char>(tag[2]))) {
                    const int num = tag[2] - '0';
                    if (num >= 1 && num <= 3) result.inlineValign = VALIGN_SUB;
                    else if (num >= 4 && num <= 6) result.inlineValign = VALIGN_CENTER;
                    else if (num >= 7 && num <= 9) result.inlineValign = VALIGN_TOP;
                } else if (tag[0] == 'a' && std::isdigit(static_cast<unsigned char>(tag[1]))) {
                    int num = tag[1] - '0';
                    if (std::isdigit(static_cast<unsigned char>(tag[2]))) {
                        num = num * 10 + (tag[2] - '0');
                    }
                    if (num >= 1 && num <= 3) result.inlineValign = VALIGN_SUB;
                    else if (num >= 5 && num <= 7) result.inlineValign = VALIGN_TOP;
                    else if (num >= 9 && num <= 11) result.inlineValign = VALIGN_CENTER;
                }
            }
            ++p;
        }
        if (*p == '}') ++p;
    }
    return result;
}

bool isLikelyNonDialogueStyleName(const char *name) {
    if (!name || !*name) return false;
    std::string lower;
    for (const char *p = name; *p; ++p) {
        lower.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(*p))));
    }
    static constexpr const char *kKeywords[] = {
        "sign", "title", "lyric", "kara", "staff", "credit", "note",
        "logo", "banner", "screen", "top", "rubi", "ruby", "furi",
        "opening", "ending",
    };
    for (const char *kw : kKeywords) {
        if (lower.find(kw) != std::string::npos) return true;
    }
    return lower == "op" || lower == "ed" ||
           lower.rfind("op_", 0) == 0 || lower.rfind("ed_", 0) == 0 ||
           lower.rfind("op-", 0) == 0 || lower.rfind("ed-", 0) == 0 ||
           lower.rfind("op ", 0) == 0 || lower.rfind("ed ", 0) == 0;
}

double computeMedian(std::vector<double> &values) {
    if (values.empty()) return 0.0;
    const size_t mid = values.size() / 2;
    std::nth_element(values.begin(), values.begin() + mid, values.end());
    return values[mid];
}

double computeAribSafeLinePosition(const ASS_Track *track) {
    if (!track) return 0.0;
    const double playResY = track->PlayResY > 0 ? static_cast<double>(track->PlayResY) : 288.0;
    std::vector<double> dialogueMargins;

    if (track->n_events > 0) {
        dialogueMargins.reserve(static_cast<size_t>(track->n_events));
        for (int i = 0; i < track->n_events; ++i) {
            const ASS_Event &event = track->events[i];
            if (event.Effect && event.Effect[0] != '\0') continue;
            if (event.Style < 0 || event.Style >= track->n_styles) continue;
            const ASS_Style &style = track->styles[event.Style];
            const EventOverrideAnalysis analysis = analyzeEventText(event.Text);
            if (analysis.isEffectOrPositioned) continue;
            const int valign = analysis.inlineValign >= 0
                ? analysis.inlineValign
                : (style.Alignment & 12);
            if (valign != VALIGN_SUB) continue;
            const int marginV = event.MarginV > 0 ? event.MarginV : style.MarginV;
            const double ratio = std::max(0.0, static_cast<double>(marginV) / playResY);
            if (ratio > MAX_NORMAL_DIALOGUE_MARGIN_FRACTION) continue;
            dialogueMargins.push_back(ratio);
        }
        // If the track is overwhelmingly signs/effects (e.g. a signs-only track), leave untouched.
        if (dialogueMargins.empty() ||
            (track->n_events >= 10 && dialogueMargins.size() * 10 < static_cast<size_t>(track->n_events))) {
            return 0.0;
        }
    } else if (track->n_styles > 0) {
        // Header-only embedded track (e.g. Matroska before samples arrive): inspect declared styles.
        std::vector<double> preferredMargins;
        std::vector<double> fallbackMargins;
        for (int i = 0; i < track->n_styles; ++i) {
            const ASS_Style &style = track->styles[i];
            if ((style.Alignment & 12) != VALIGN_SUB) continue;
            const double ratio = std::max(0.0, static_cast<double>(style.MarginV) / playResY);
            if (ratio > MAX_NORMAL_DIALOGUE_MARGIN_FRACTION) continue;
            if (isLikelyNonDialogueStyleName(style.Name)) {
                fallbackMargins.push_back(ratio);
            } else {
                preferredMargins.push_back(ratio);
            }
        }
        dialogueMargins = !preferredMargins.empty() ? std::move(preferredMargins) : std::move(fallbackMargins);
        if (dialogueMargins.empty()) return 0.0;
    } else {
        return 0.0;
    }

    const double baselineMargin = computeMedian(dialogueMargins);
    if (baselineMargin >= ARIB_SAFE_BOTTOM_MARGIN_FRACTION) return 0.0;
    const double linePosition =
        ((ARIB_SAFE_BOTTOM_MARGIN_FRACTION - baselineMargin) / (1.0 - baselineMargin)) * 100.0;
    return std::clamp(linePosition, 0.0, 15.0);
}

} // namespace

struct AssRenderer {
    ASS_Library *library;
    ASS_Renderer *renderer;
    ASS_Track *track;
    std::string fontPath;
    int styleMode;
};

static void applyAribLinePosition(AssRenderer *ctx) {
    if (!ctx || !ctx->renderer) return;
    const double linePosition =
        ctx->styleMode == ASS_STYLE_MODE_ARIB ? computeAribSafeLinePosition(ctx->track) : 0.0;
    ass_set_line_position(ctx->renderer, linePosition);
}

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
    applyAribLinePosition(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_setAssHeader(JNIEnv *env, jobject, jlong handle, jbyteArray data) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_free_track(ctx->track);
    ctx->track = ass_new_track(ctx->library);
    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    ass_process_codec_private(ctx->track, reinterpret_cast<char *>(bytes), env->GetArrayLength(data));
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    applyAribLinePosition(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_beeregg2001_komorebi_NativeLib_resetAssTrack(JNIEnv *, jobject, jlong handle) {
    auto *ctx = reinterpret_cast<AssRenderer *>(handle);
    ass_free_track(ctx->track);
    ctx->track = ass_new_track(ctx->library);
    applyAribLinePosition(ctx);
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
    ctx->styleMode = styleMode;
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
        style.OutlineColour = styleMode == ASS_STYLE_MODE_ARIB ? ARIB_BOX_COLOR : 0x00000052;
        style.BackColour = 0x00000000;
        overrideFlags |= ASS_OVERRIDE_BIT_COLORS;
    }
    ass_set_selective_style_override(ctx->renderer, &style);
    ass_set_selective_style_override_enabled(ctx->renderer, overrideFlags);
    ass_set_font_scale(ctx->renderer, scale);
    applyAribLinePosition(ctx);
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
    const auto textOffsets = ctx->styleMode == ASS_STYLE_MODE_ARIB
        ? aribTextOffsets(images) : std::vector<int>{};
    jint *shifts = images ? env->GetIntArrayElements(offsets, nullptr) : nullptr;
    int index = 0;
    for (ASS_Image *image = images; image; image = image->next) {
        const int shift = shifts[index] - (textOffsets.empty() ? 0 : textOffsets[index]);
        ++index;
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
