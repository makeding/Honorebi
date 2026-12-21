package com.beeregg2001.komorebi.data

import androidx.annotation.StringRes
import com.beeregg2001.komorebi.R

enum class TifNoSignalStyle(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
) {
    BANNER(R.string.tif_style_banner, R.string.tif_style_banner_description),
    SCREENSAVER(R.string.tif_style_screensaver, R.string.tif_style_screensaver_description),
    NOK_CALLSIGN(R.string.tif_style_nok_callsign, R.string.tif_style_nok_callsign_description),
    DVD_BOUNCE(R.string.tif_style_dvd_bounce, R.string.tif_style_dvd_bounce_description),
    HONOREBI_BOUNCE(R.string.tif_style_honorebi_bounce, R.string.tif_style_honorebi_bounce_description),
    ARIB_COLOR_BARS(R.string.tif_style_arib_color_bars, R.string.tif_style_arib_color_bars_description),
    ARIB_COLOR_BARS_SCROLL(R.string.tif_style_arib_color_bars_scroll, R.string.tif_style_arib_color_bars_scroll_description),
    ANALOG_STATIC(R.string.tif_style_analog_static, R.string.tif_style_analog_static_description),
    SIGNAL_WAVE(R.string.tif_style_signal_wave, R.string.tif_style_signal_wave_description),
    MINIMAL_CLOCK(R.string.tif_style_minimal_clock, R.string.tif_style_minimal_clock_description),
    AURORA_AMBIENT(R.string.tif_style_aurora_ambient, R.string.tif_style_aurora_ambient_description),
    DOT_MATRIX(R.string.tif_style_dot_matrix, R.string.tif_style_dot_matrix_description),
    STARFIELD(R.string.tif_style_starfield, R.string.tif_style_starfield_description),
    CRAYON_TITLE(R.string.tif_style_crayon_title, R.string.tif_style_crayon_title_description),
    PRECURE_SPARKLE(R.string.tif_style_precure_sparkle, R.string.tif_style_precure_sparkle_description);
    // AIPRI_LIVE("アイプリ風", "ひみつのライブステージ風バズリウム演出");

    companion object {
        fun fromPreference(value: String?): TifNoSignalStyle =
            entries.firstOrNull { it.name == value } ?: BANNER
    }
}

enum class TifNoSignalAccentColor(
    @StringRes val labelRes: Int,
    val deepArgb: Long,
    val mainArgb: Long,
    val ribbonArgb: Long,
) {
    RANDOM(R.string.tif_accent_random, 0xFFB51B0B, 0xFFC94121, 0xFFF29A86),
    CRIMSON(R.string.tif_accent_crimson, 0xFFB51B0B, 0xFFC94121, 0xFFF29A86),
    EMERALD(R.string.tif_accent_emerald, 0xFF0E6B47, 0xFF1A8A5E, 0xFF86DFB8),
    COBALT(R.string.tif_accent_cobalt, 0xFF0F3B82, 0xFF1D56B3, 0xFF8CB6F5),
    VIOLET(R.string.tif_accent_violet, 0xFF3D1566, 0xFF5B2396, 0xFFC39BF0),
    SLATE(R.string.tif_accent_slate, 0xFF0B0D11, 0xFF191D24, 0xFF7A8290),
    GRAY(R.string.tif_accent_gray, 0xFF525D69, 0xFF6E7B88, 0xFFB8C4D0);

    companion object {
        val concreteEntries: List<TifNoSignalAccentColor> = entries.filter { it != RANDOM }

        fun fromPreference(value: String?): TifNoSignalAccentColor =
            entries.firstOrNull { it.name == value } ?: RANDOM
    }
}
