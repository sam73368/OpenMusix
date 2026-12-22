/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.stats.ListenEvent
import moe.rukamori.archivetune.shared.stats.StatsData
import moe.rukamori.archivetune.shared.stats.YearInMusic
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class YearInMusicTest {
    @Test
    fun yearBoundariesMatchJavaTime() {
        for (year in listOf(1969, 1970, 2000, 2024, 2025, 2026, 2100)) {
            val expected = LocalDate.of(year, 1, 1).atStartOfDay().toEpochSecond(ZoneOffset.UTC)
            assertEquals(expected, YearInMusic.yearStartSec(year))
            assertEquals(year, YearInMusic.yearOf(expected))
            assertEquals(year - 1, YearInMusic.yearOf(expected - 1))
        }
    }

    @Test
    fun summaryOnlyCountsTheChosenYear() {
        val start2025 = YearInMusic.yearStartSec(2025)
        val start2026 = YearInMusic.yearStartSec(2026)
        val data =
            StatsData(
                songs = mapOf("a" to SavedSong(id = "a", title = "A"), "b" to SavedSong(id = "b", title = "B")),
                events =
                    listOf(
                        ListenEvent("a", start2025 + 100, 200),
                        ListenEvent("a", start2026 - 1, 200),
                        ListenEvent("b", start2026, 180),
                    ),
            )
        val y2025 = YearInMusic.summary(data, 2025)
        assertEquals(2, y2025.plays)
        assertEquals("a", y2025.topSongs.single().song.id)
        assertEquals(1, YearInMusic.summary(data, 2026).plays)
        assertEquals(listOf(2026, 2025), YearInMusic.availableYears(data, start2026 + 1000))
    }
}
