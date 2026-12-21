/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.stats

object YearInMusic {
    fun yearOf(epochSec: Long): Int {
        val days = floorDiv(epochSec, 86_400L)
        val z = days + 719_468L
        val era = floorDiv(z, 146_097L)
        val doe = z - era * 146_097L
        val yoe = (doe - doe / 1_460L + doe / 36_524L - doe / 146_096L) / 365L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val month = if (mp < 10L) mp + 3L else mp - 9L
        val year = yoe + era * 400L + if (month <= 2L) 1L else 0L
        return year.toInt()
    }

    fun yearStartSec(year: Int): Long {
        val y = year.toLong() - 1L
        val era = floorDiv(y, 400L)
        val yoe = y - era * 400L
        val doy = 306L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return (era * 146_097L + doe - 719_468L) * 86_400L
    }

    fun yearRange(year: Int): LongRange = yearStartSec(year) until yearStartSec(year + 1)

    fun availableYears(
        data: StatsData,
        nowSec: Long,
    ): List<Int> {
        val current = yearOf(nowSec)
        val first = data.events.minOfOrNull { it.at }?.let(::yearOf) ?: current
        return (current downTo minOf(first, current)).toList()
    }

    fun summary(
        data: StatsData,
        year: Int,
        limit: Int = 5,
    ): StatsSummary {
        val range = yearRange(year)
        return StatsStore.summarizeBetween(data, range.first, range.last, limit)
    }

    private fun floorDiv(
        a: Long,
        b: Long,
    ): Long {
        val q = a / b
        return if ((a % b != 0L) && ((a < 0L) != (b < 0L))) q - 1L else q
    }
}
