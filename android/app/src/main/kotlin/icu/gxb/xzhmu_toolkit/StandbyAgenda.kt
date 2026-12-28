package icu.gxb.xzhmu_toolkit

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal data class StandbyEvent(
    val name: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val location: String,
    val course: CampusClass? = null,
) {
    val isExam get() = course == null
    val isVisit get() = course?.session?.teachingType?.label == "见习"

    fun day(today: LocalDate) = when (val date = start.toLocalDate()) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        today.minusDays(1) -> "昨天"
        else -> date.format(studyDate)
    }

    fun countdown(now: LocalDateTime): String {
        val ongoing = start <= now
        val target = if (ongoing) end else start
        val days = ChronoUnit.DAYS.between(now.toLocalDate(), target.toLocalDate())
        if (days > 1) return "还有 $days 天"
        val minutes = Duration.between(now.truncatedTo(ChronoUnit.MINUTES), target).toMinutes()
        return minutesText(minutes) + if (ongoing) "后结束" else "后开始"
    }
}

internal suspend fun ToolkitStore.standbyEvents(data: ToolkitData, today: LocalDate): List<StandbyEvent> {
    val classes = data.terms.filter { it.dateFor(it.configuredWeeks, 7) >= today }.flatMap { term ->
        val version = latestTimetable(term.id) ?: return@flatMap emptyList()
        term.homeClasses(version).filter { it.date >= today && data.terms.homeTermAt(it.date)?.id == term.id }
    }
    return standbyEvents(classes, data.exams.flatMap { it.exams })
}

internal fun standbyEvents(classes: List<CampusClass>, exams: List<Exam>): List<StandbyEvent> = buildList {
    for (item in classes) {
        add(StandbyEvent(item.session.name, item.starts, item.ends, item.session.location, item))
    }
    for (exam in exams) if (exam.scheduled) {
        add(StandbyEvent(exam.name, checkNotNull(exam.start), checkNotNull(exam.end), exam.location))
    }
}.distinct().sortedWith(compareBy(StandbyEvent::start, { !it.isExam }, StandbyEvent::end))

internal fun List<StandbyEvent>.standbyAgenda(now: LocalDateTime, followingCount: Int): List<StandbyEvent> {
    val remaining = filter { it.end > now }
    val focus = remaining.firstOrNull { it.isExam && it.start <= now } ?: remaining.firstOrNull() ?: return emptyList()
    val following = remaining - focus
    val nextExam = following.firstOrNull { it.isExam }
    // 为最近一场考试保留一行，其余安排按时间先后显示。
    val rows = following.take(followingCount)
    return if (followingCount > 0 && nextExam != null && nextExam !in rows) {
        listOf(focus) + rows.dropLast(1) + nextExam
    } else listOf(focus) + rows
}

internal data class StandbyDay(val date: LocalDate, val hasClass: Boolean, val hasExam: Boolean)

// 月历使用全部安排，日程列表的显示行数只影响列表本身。
internal fun standbyMonth(today: LocalDate, events: List<StandbyEvent>): List<StandbyDay> {
    val until = today.plusMonths(1)
    val dates = events.groupBy { it.start.toLocalDate() }
    return List(ChronoUnit.DAYS.between(today, until).toInt()) { index ->
        val date = today.plusDays(index.toLong())
        val items = dates[date].orEmpty()
        StandbyDay(date, items.any { !it.isExam }, items.any { it.isExam })
    }
}
