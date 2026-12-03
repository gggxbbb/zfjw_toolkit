package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal data class CourseSchedule(
    val name: String,
    val firstClass: LocalDate,
    val lastClassEnd: LocalDateTime,
    val observership: ClosedRange<LocalDate>?,
    private val sessionEnds: List<LocalDateTime>,
) {
    fun remainingSessions(now: LocalDateTime): Int = sessionEnds.count { it > now }

    fun daysUntilEnd(now: LocalDateTime): Long? =
        if (now < lastClassEnd) ChronoUnit.DAYS.between(now.toLocalDate(), lastClassEnd.toLocalDate()) else null
}

internal fun courseSchedules(term: TimetableTerm, sessions: List<ClassSession>): List<CourseSchedule> =
    sessions.distinctBy(ClassSession::semanticKey).groupBy(ClassSession::name).map { (name, rows) ->
        val classes = rows.map { CampusClass(term.id, term.dateFor(it.week, it.day), it) }
        val observershipDates = classes.filter { it.session.teachingType?.label == "见习" }.map(CampusClass::date)
        val observership = observershipDates.minOrNull()?.let { it..observershipDates.max() }
        val sessionEnds = classes.map(CampusClass::ends)
        CourseSchedule(name, classes.minOf(CampusClass::date), sessionEnds.max(), observership, sessionEnds)
    }.sortedWith(compareBy(CourseSchedule::firstClass, CourseSchedule::name))
