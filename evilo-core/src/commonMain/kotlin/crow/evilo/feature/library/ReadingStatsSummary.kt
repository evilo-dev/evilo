package crow.evilo.feature.library

import crow.evilo.model.MediaKind
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

data class KindReadingStat(
    val kind: MediaKind,
    val durationMillis: Long,
    val chaptersCompleted: Int,
    val sessionsCount: Int,
)

data class DailyTotalStat(
    val day: String,
    val durationMillis: Long,
    val chaptersCompleted: Int,
)

data class ReadingStatsSummary(
    val totalDurationMillis: Long = 0L,
    val totalChapters: Int = 0,
    val totalSessions: Int = 0,
    val activeDays: Int = 0,
    val byKind: List<KindReadingStat> = emptyList(),
    val recentDays: List<DailyTotalStat> = emptyList(),
)

fun summarizeReadingStats(
    stats: List<DailyReadingStat>,
    todayDay: String,
    recentDayCount: Int = 14,
): ReadingStatsSummary {
    val totalDuration = stats.sumOf { it.durationMillis }
    val totalChapters = stats.sumOf { it.chaptersCompleted }
    val totalSessions = stats.sumOf { it.sessionsCount }
    val activeDays = stats.asSequence()
        .filter { it.durationMillis > 0L || it.chaptersCompleted > 0 || it.sessionsCount > 0 }
        .map { it.day }
        .distinct()
        .count()

    val byKind = MediaKind.entries.mapNotNull { kind ->
        val matching = stats.filter { it.kind == kind }
        if (matching.isEmpty()) null
        else KindReadingStat(
            kind = kind,
            durationMillis = matching.sumOf { it.durationMillis },
            chaptersCompleted = matching.sumOf { it.chaptersCompleted },
            sessionsCount = matching.sumOf { it.sessionsCount },
        )
    }

    val byDay = stats.groupBy { it.day }
    val today = runCatching { LocalDate.parse(todayDay) }.getOrNull()
    val recentDays = if (today != null && recentDayCount > 0) {
        (recentDayCount - 1 downTo 0).map { offset ->
            val date = today.minus(DatePeriod(days = offset)).toString()
            val entries = byDay[date].orEmpty()
            DailyTotalStat(
                day = date,
                durationMillis = entries.sumOf { it.durationMillis },
                chaptersCompleted = entries.sumOf { it.chaptersCompleted },
            )
        }
    } else {
        byDay.entries.sortedBy { it.key }.takeLast(recentDayCount.coerceAtLeast(1)).map { (day, entries) ->
            DailyTotalStat(
                day = day,
                durationMillis = entries.sumOf { it.durationMillis },
                chaptersCompleted = entries.sumOf { it.chaptersCompleted },
            )
        }
    }

    return ReadingStatsSummary(
        totalDurationMillis = totalDuration,
        totalChapters = totalChapters,
        totalSessions = totalSessions,
        activeDays = activeDays,
        byKind = byKind,
        recentDays = recentDays,
    )
}
