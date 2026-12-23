/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.innertube

import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem

private val writtenCount = Regex("""(\d(?:[\d., ]*\d)?) ?(milliards?|millions?|mille|Md|[KMBG])?(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE)

internal fun countWrittenIn(text: String): Long? {
    val match = writtenCount.find(text.replace('\u00A0', ' ').replace('\u202F', ' ')) ?: return null
    val number = match.groupValues[1]
    val unit =
        when (match.groupValues[2].lowercase()) {
            "k", "mille" -> 1_000.0
            "m", "million", "millions" -> 1_000_000.0
            "b", "g", "md", "milliard", "milliards" -> 1_000_000_000.0
            else -> return number.filter(Char::isDigit).toLongOrNull()
        }
    return number.replace(" ", "").replace(',', '.').toDoubleOrNull()?.let { (it * unit + 0.5).toLong() }
}

internal fun YTItem.withCountInFrench(): YTItem {
    val song = this as? SongItem ?: return this
    val count = song.viewCountText?.let(::countWrittenIn) ?: return this
    return song.copy(viewCount = count)
}
