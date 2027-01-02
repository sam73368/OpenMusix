/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.stats

/** One chip of the period row: everything heard from [fromSec] to [untilSec]. */
data class StatsRange(
    val label: String,
    val fromSec: Long,
    val untilSec: Long,
)

/** How the period row of the statistics is cut, as on Android. */
enum class StatsMode(
    val label: String,
) {
    CONTINUOUS("Continu"),
    WEEKS("Semaines"),
    MONTHS("Mois"),
    YEARS("Années"),
    ;

    fun ranges(
        data: StatsData,
        nowSec: Long,
        utcOffsetSec: Int,
    ): List<StatsRange> {
        if (this == CONTINUOUS) {
            return StatsPeriod.entries.filter { it != StatsPeriod.DAY }.map { period ->
                StatsRange(period.label, period.days?.let { nowSec - it * DAY } ?: Long.MIN_VALUE, Long.MAX_VALUE)
            }
        }
        val first = (data.events.minOfOrNull { it.at } ?: nowSec) + utcOffsetSec
        val now = nowSec + utcOffsetSec
        val ranges = mutableListOf<StatsRange>()

        fun add(
            label: String,
            from: Long,
            until: Long,
        ) {
            ranges += StatsRange(label, from - utcOffsetSec, until - utcOffsetSec - 1)
        }
        when (this) {
            WEEKS -> {
                var start = now.floorDiv(DAY) * DAY - ((StatsStore.weekday(now, 0) + 6) % 7) * DAY
                while (ranges.isEmpty() || (start + 7 * DAY > first && ranges.size < MOST)) {
                    add(
                        when (ranges.size) {
                            0 -> "Cette semaine"
                            1 -> "Semaine dernière"
                            else -> "Il y a ${ranges.size} semaines"
                        },
                        start,
                        start + 7 * DAY,
                    )
                    start -= 7 * DAY
                }
            }
            MONTHS -> {
                var year = YearInMusic.yearOf(now)
                var month = (1..12).last { monthStart(year, it) <= now }
                while (ranges.isEmpty() || (monthEnd(year, month) > first && ranges.size < MOST)) {
                    add("${NAMES[month - 1]} $year", monthStart(year, month), monthEnd(year, month))
                    if (month == 1) {
                        month = 12
                        year--
                    } else {
                        month--
                    }
                }
            }
            else ->
                (YearInMusic.yearOf(now) downTo YearInMusic.yearOf(minOf(first, now))).forEach { year ->
                    add(year.toString(), YearInMusic.yearStartSec(year), YearInMusic.yearStartSec(year + 1))
                }
        }
        return ranges
    }

    companion object {
        private const val DAY = 86_400L
        private const val MOST = 60
        private val NAMES = listOf("Janvier", "Février", "Mars", "Avril", "Mai", "Juin", "Juillet", "Août", "Septembre", "Octobre", "Novembre", "Décembre")
        private val LENGTHS = listOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

        private fun monthStart(
            year: Int,
            month: Int,
        ): Long {
            val leap = if (month > 2 && (YearInMusic.yearStartSec(year + 1) - YearInMusic.yearStartSec(year)) / DAY == 366L) 1 else 0
            return YearInMusic.yearStartSec(year) + (LENGTHS.take(month - 1).sum() + leap) * DAY
        }

        private fun monthEnd(
            year: Int,
            month: Int,
        ): Long = if (month == 12) YearInMusic.yearStartSec(year + 1) else monthStart(year, month + 1)
    }
}
