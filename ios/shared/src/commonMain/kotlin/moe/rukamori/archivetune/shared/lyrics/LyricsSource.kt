/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

enum class LyricsSource(
    val label: String,
) {
    LRCLIB("LrcLib"),
    LRC_RED("lrc.red"),
    BINI("BiniLyrics"),
    BETTER("BetterLyrics"),
    BETTER_PORTATO("BetterLyrics (Portato)"),
    YOULY_PLUS("YouLyPlus"),
    UNISON("Unison"),
    SIMPMUSIC("SimpMusic"),
    KUGOU("KuGou"),
    YOUTUBE("YouTube Music"),
}

/** Lyrics found by one source, to choose from in the manual search. */
class FoundLyrics(
    val source: LyricsSource,
    val lyrics: Lyrics,
)

fun Lyrics.asText(): String =
    when (this) {
        is Lyrics.Plain -> text
        is Lyrics.Synced -> lines.joinToString("\n") { it.text }
        Lyrics.Instrumental -> ""
    }

/** The text of a .lrc file, or plain text when the lines have no time. */
fun Lyrics.asLrc(): String =
    when (this) {
        is Lyrics.Synced -> lines.joinToString("\n") { "[${stamp(it.timeMs)}]${it.text}" }
        else -> asText()
    }

private fun stamp(ms: Long): String {
    val minutes = (ms / 60_000).toString().padStart(2, '0')
    val seconds = (ms / 1000 % 60).toString().padStart(2, '0')
    val hundredths = (ms % 1000 / 10).toString().padStart(2, '0')
    return "$minutes:$seconds.$hundredths"
}
