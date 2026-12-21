package com.beeregg2001.komorebi.data

import android.content.Context
import com.beeregg2001.komorebi.R

enum class DataBroadcastingVirtualRemoteMode(
    val preferenceValue: String,
    val label: Int,
) {
    AUTO("AUTO", R.string.broadcast_remote_auto),
    ALWAYS("ALWAYS", R.string.broadcast_remote_always),
    MANUAL("MANUAL", R.string.broadcast_remote_manual);

    fun next(): DataBroadcastingVirtualRemoteMode = when (this) {
        AUTO -> ALWAYS
        ALWAYS -> MANUAL
        MANUAL -> AUTO
    }

    companion object {
        fun fromPreference(value: String?): DataBroadcastingVirtualRemoteMode = when (value) {
            ALWAYS.preferenceValue -> ALWAYS
            MANUAL.preferenceValue -> MANUAL
            else -> AUTO
        }
    }
}

data class DataBroadcastingPrefecture(
    val code: Int,
    val regionCode: Int,
    val label: Int,
) {
    val preferenceValue: String get() = code.toString()
}

data class DataBroadcastingSettings(
    val allowExternalNetwork: Boolean = false,
    val zipcode: String = "",
    val prefectureCode: Int? = null,
    val virtualRemoteMode: DataBroadcastingVirtualRemoteMode = DataBroadcastingVirtualRemoteMode.AUTO,
    val preloadB24InBackground: Boolean = false,
) {
    val prefecture: DataBroadcastingPrefecture?
        get() = prefectureCode?.let { DataBroadcastingPrefectures.findByCode(it) }

    val regionCode: Int?
        get() = prefecture?.regionCode

    val formattedZipcode: String
        get() = if (zipcode.length == 7) "${zipcode.substring(0, 3)}-${zipcode.substring(3)}" else ""

    fun displayZipcode(context: Context): String = formattedZipcode.ifEmpty { context.getString(R.string.broadcast_setting_unset) }

    fun displayPrefecture(context: Context): String = context.getString(prefecture?.label ?: R.string.broadcast_setting_unset)

    companion object {
        private val SEVEN_DIGITS = Regex("^\\d{7}$")

        /**
         * Normalizes user-entered Japanese postal codes.
         * Accepts blank (clears setting), `000-0000`, `0000000`, full-width digits/hyphens.
         * Returns null when the input is invalid.
         */
        fun normalizeZipcode(raw: String): String? {
            val normalized = buildString {
                for (ch in raw.trim()) {
                    when {
                        ch in '0'..'9' -> append(ch)
                        ch in '０'..'９' -> append(('0'.code + (ch.code - '０'.code)).toChar())
                        ch == '-' || ch == 'ー' || ch == '－' || ch == '‐' || ch.isWhitespace() -> Unit
                        else -> return null
                    }
                }
            }
            if (normalized.isEmpty()) return ""
            return if (SEVEN_DIGITS.matches(normalized)) normalized else null
        }
    }
}

/**
 * ARIB STD-B24 / STD-B62 prefecture and 12-bit region code table.
 */
object DataBroadcastingPrefectures {
    const val UNSET_PREFERENCE_VALUE = ""

    val ALL: List<DataBroadcastingPrefecture> = listOf(
        DataBroadcastingPrefecture(2, 0b000101101011, R.string.broadcast_prefecture_west_hokkaido),
        DataBroadcastingPrefecture(1, 0b000101101011, R.string.broadcast_prefecture_east_hokkaido),
        DataBroadcastingPrefecture(3, 0b010001100111, R.string.broadcast_prefecture_aomori),
        DataBroadcastingPrefecture(4, 0b010111010100, R.string.broadcast_prefecture_iwate),
        DataBroadcastingPrefecture(5, 0b011101011000, R.string.broadcast_prefecture_miyagi),
        DataBroadcastingPrefecture(6, 0b101011000110, R.string.broadcast_prefecture_akita),
        DataBroadcastingPrefecture(7, 0b111001001100, R.string.broadcast_prefecture_yamagata),
        DataBroadcastingPrefecture(8, 0b000110101110, R.string.broadcast_prefecture_fukushima),
        DataBroadcastingPrefecture(9, 0b110001101001, R.string.broadcast_prefecture_ibaraki),
        DataBroadcastingPrefecture(10, 0b111000111000, R.string.broadcast_prefecture_tochigi),
        DataBroadcastingPrefecture(11, 0b100110001011, R.string.broadcast_prefecture_gunma),
        DataBroadcastingPrefecture(12, 0b011001001011, R.string.broadcast_prefecture_saitama),
        DataBroadcastingPrefecture(13, 0b000111000111, R.string.broadcast_prefecture_chiba),
        DataBroadcastingPrefecture(14, 0b101010101100, R.string.broadcast_prefecture_tokyo_mainland),
        DataBroadcastingPrefecture(49, 0b101010101100, R.string.broadcast_prefecture_tokyo_islands),
        DataBroadcastingPrefecture(15, 0b010101101100, R.string.broadcast_prefecture_kanagawa),
        DataBroadcastingPrefecture(16, 0b010011001110, R.string.broadcast_prefecture_niigata),
        DataBroadcastingPrefecture(17, 0b010100111001, R.string.broadcast_prefecture_toyama),
        DataBroadcastingPrefecture(18, 0b011010100110, R.string.broadcast_prefecture_ishikawa),
        DataBroadcastingPrefecture(19, 0b100100101101, R.string.broadcast_prefecture_fukui),
        DataBroadcastingPrefecture(20, 0b110101001010, R.string.broadcast_prefecture_yamanashi),
        DataBroadcastingPrefecture(21, 0b100111010010, R.string.broadcast_prefecture_nagano),
        DataBroadcastingPrefecture(22, 0b101001100101, R.string.broadcast_prefecture_gifu),
        DataBroadcastingPrefecture(23, 0b101001011010, R.string.broadcast_prefecture_shizuoka),
        DataBroadcastingPrefecture(24, 0b100101100110, R.string.broadcast_prefecture_aichi),
        DataBroadcastingPrefecture(25, 0b001011011100, R.string.broadcast_prefecture_mie),
        DataBroadcastingPrefecture(26, 0b110011100100, R.string.broadcast_prefecture_shiga),
        DataBroadcastingPrefecture(27, 0b010110011010, R.string.broadcast_prefecture_kyoto),
        DataBroadcastingPrefecture(28, 0b110010110010, R.string.broadcast_prefecture_osaka),
        DataBroadcastingPrefecture(29, 0b011001110100, R.string.broadcast_prefecture_hyogo),
        DataBroadcastingPrefecture(30, 0b101010010011, R.string.broadcast_prefecture_nara),
        DataBroadcastingPrefecture(31, 0b001110010110, R.string.broadcast_prefecture_wakayama),
        DataBroadcastingPrefecture(32, 0b110100100011, R.string.broadcast_prefecture_tottori),
        DataBroadcastingPrefecture(33, 0b001100011011, R.string.broadcast_prefecture_shimane),
        DataBroadcastingPrefecture(34, 0b001010110101, R.string.broadcast_prefecture_okayama),
        DataBroadcastingPrefecture(35, 0b101100110001, R.string.broadcast_prefecture_hiroshima),
        DataBroadcastingPrefecture(36, 0b101110011000, R.string.broadcast_prefecture_yamaguchi),
        DataBroadcastingPrefecture(37, 0b111001100010, R.string.broadcast_prefecture_tokushima),
        DataBroadcastingPrefecture(38, 0b100110110100, R.string.broadcast_prefecture_kagawa),
        DataBroadcastingPrefecture(39, 0b000110011101, R.string.broadcast_prefecture_ehime),
        DataBroadcastingPrefecture(40, 0b001011100011, R.string.broadcast_prefecture_kochi),
        DataBroadcastingPrefecture(41, 0b011000101101, R.string.broadcast_prefecture_fukuoka),
        DataBroadcastingPrefecture(42, 0b100101011001, R.string.broadcast_prefecture_saga),
        DataBroadcastingPrefecture(43, 0b101000101011, R.string.broadcast_prefecture_nagasaki),
        DataBroadcastingPrefecture(44, 0b100010100111, R.string.broadcast_prefecture_kumamoto),
        DataBroadcastingPrefecture(45, 0b110010001101, R.string.broadcast_prefecture_oita),
        DataBroadcastingPrefecture(46, 0b110100011100, R.string.broadcast_prefecture_miyazaki),
        DataBroadcastingPrefecture(47, 0b110101000101, R.string.broadcast_prefecture_kagoshima_mainland),
        DataBroadcastingPrefecture(50, 0b110101000101, R.string.broadcast_prefecture_kagoshima_islands),
        DataBroadcastingPrefecture(48, 0b001101110010, R.string.broadcast_prefecture_okinawa),
    )

    private val byCode: Map<Int, DataBroadcastingPrefecture> = ALL.associateBy { it.code }

    fun findByCode(code: Int): DataBroadcastingPrefecture? = byCode[code]

    fun selectionOptions(context: Context): List<Pair<String, String>> =
        listOf(context.getString(R.string.broadcast_setting_unset) to UNSET_PREFERENCE_VALUE) + ALL.map { context.getString(it.label) to it.preferenceValue }
}
