/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import kotlinx.serialization.Serializable

/** The writings whose romanisation can be turned off one by one, as on Android. */
@Serializable
enum class LyricsScript(
    val label: String,
) {
    JAPANESE("Romaniser les paroles japonaises"),
    KOREAN("Romaniser les paroles coréennes"),
    CHINESE("Romaniser les paroles chinoises"),
    HINDI("Romaniser les paroles hindies"),
    OTHER("Romaniser les autres paroles non latines"),
    ;

    companion object {
        private val KANA = 0x3040..0x30FF
        private val HANGUL = listOf(0x1100..0x11FF, 0x3130..0x318F, 0xAC00..0xD7AF)
        private val HAN = listOf(0x3400..0x4DBF, 0x4E00..0x9FFF)
        private val DEVANAGARI = 0x0900..0x097F

        /** Chinese characters alone are Japanese when the rest of the song uses kana. */
        fun of(
            line: String,
            inJapaneseSong: Boolean,
        ): LyricsScript? {
            if (!LyricsExtras.needsRomanization(line)) return null
            return when {
                line.any { it.code in KANA } -> JAPANESE
                line.any { letter -> HANGUL.any { letter.code in it } } -> KOREAN
                line.any { letter -> HAN.any { letter.code in it } } -> if (inJapaneseSong) JAPANESE else CHINESE
                line.any { it.code in DEVANAGARI } -> HINDI
                else -> OTHER
            }
        }

        fun isJapanese(lines: List<String>): Boolean = lines.any { line -> line.any { it.code in KANA } }
    }
}
