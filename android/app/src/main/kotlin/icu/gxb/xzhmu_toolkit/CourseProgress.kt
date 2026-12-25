package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal data class CourseSchedule(
    val name: String,
    private val classes: List<CampusClass>,
) {
    val firstClass = classes.first().date
    val lastClassEnd = classes.last().ends
    val lastSessionWeek = classes.last().session.week
    val observership: ClosedRange<LocalDate>? = classes.filter { it.session.teachingType?.label == "见习" }
        .let { visits -> visits.firstOrNull()?.let { it.date..visits.last().date } }

    fun nextSessionWeek(now: LocalDateTime): Int? = classes.firstOrNull { it.ends > now }?.session?.week

    fun remainingSessions(now: LocalDateTime): Int = classes.count { it.ends > now }

    fun daysUntilEnd(now: LocalDateTime): Long? =
        if (now < lastClassEnd) ChronoUnit.DAYS.between(now.toLocalDate(), lastClassEnd.toLocalDate()) else null
}

internal fun courseSchedules(term: TimetableTerm, sessions: List<ClassSession>): List<CourseSchedule> =
    sessions.distinctBy(ClassSession::semanticKey).groupBy(ClassSession::name).map { (name, rows) ->
        val classes = rows.map { CampusClass(term.id, term.dateFor(it.week, it.day), it) }
        CourseSchedule(name, classes.sortedBy(CampusClass::ends))
    }.sortedWith(compareBy(CourseSchedule::firstClass, CourseSchedule::name))

internal enum class CourseFilter(val label: String) {
    All("全部"), InProgress("进行中"), Observership("有见习"), Completed("已结课"),
}

internal fun List<CourseSchedule>.visibleCourses(now: LocalDateTime, filter: CourseFilter, byEnd: Boolean): List<CourseSchedule> {
    val matches = when (filter) {
        CourseFilter.All -> this
        CourseFilter.InProgress -> filter { it.daysUntilEnd(now) != null }
        CourseFilter.Observership -> filter { it.observership != null }
        CourseFilter.Completed -> filter { it.daysUntilEnd(now) == null }
    }
    return if (byEnd) matches.sortedBy { it.daysUntilEnd(now) ?: Long.MAX_VALUE } else matches
}
