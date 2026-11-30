package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import java.time.LocalDateTime

internal data class CampusClass(val termId: String, val date: LocalDate, val session: ClassSession) {
    val starts = session.startsOn(date)
    val ends = session.endsOn(date)
}

internal fun List<TimetableTerm>.homeTermAt(date: LocalDate) =
    filter { it.weekAt(date) in 1..it.configuredWeeks }.maxByOrNull(TimetableTerm::monday)

internal sealed interface HomeAgenda {
    data class Today(val classes: List<CampusClass>) : HomeAgenda
    data class Tomorrow(val classes: List<CampusClass>, val next: CampusClass?) : HomeAgenda
    data class Vacation(val termEnded: Boolean, val nextStart: LocalDate?) : HomeAgenda
    data object Missing : HomeAgenda
}

internal fun TimetableTerm.homeClasses(version: TimetableVersion) =
    version.sessions.sortedWith(sessionOrder).map { CampusClass(id, dateFor(it.week, it.day), it) }

internal fun homeAgenda(
    now: LocalDateTime,
    terms: List<TimetableTerm>,
    schedules: Map<String, List<CampusClass>?>,
): HomeAgenda {
    val today = now.toLocalDate()
    val tomorrow = today.plusDays(1)
    val current = terms.homeTermAt(today)
    val upcoming = terms.homeTermAt(tomorrow)
    val currentClasses = current?.let { schedules[it.id] ?: return HomeAgenda.Missing }.orEmpty()
    val remaining = currentClasses.filter { it.date == today && it.ends > now }
    if (remaining.isNotEmpty()) return HomeAgenda.Today(remaining)
    if (upcoming != null) {
        val schedule = schedules[upcoming.id] ?: return HomeAgenda.Missing
        val classes = schedule.filter { it.date == tomorrow }
        val next = if (classes.isEmpty()) {
            val nextTerm = terms.filter { it.monday > tomorrow }.minByOrNull(TimetableTerm::monday)
            schedule.firstOrNull { it.date > tomorrow } ?: schedules[nextTerm?.id]?.firstOrNull()
        } else null
        return HomeAgenda.Tomorrow(classes, next)
    }
    if (terms.isEmpty()) return HomeAgenda.Missing
    return HomeAgenda.Vacation(
        termEnded = terms.any { it.monday <= today },
        nextStart = terms.filter { it.monday > today }.minOfOrNull(TimetableTerm::monday),
    )
}

internal enum class HomeCard { Electricity, Exam, Classes, Updates, AppUpdate, PendingTerm }

internal fun orderedHomeCards(
    agenda: HomeAgenda?,
    dormConfigured: Boolean,
    depleted: Boolean,
    low: Boolean,
    increasedUsage: Boolean,
    priorityExam: Boolean,
    hasChanges: Boolean,
    hasPendingTerm: Boolean,
    hasAppUpdate: Boolean = false,
) = buildList {
    if (dormConfigured && depleted) add(HomeCard.Electricity)
    if (priorityExam) add(HomeCard.Exam)
    if (dormConfigured && !depleted && low) add(HomeCard.Electricity)
    if (agenda is HomeAgenda.Today) add(HomeCard.Classes)
    if (hasChanges) add(HomeCard.Updates)
    if (dormConfigured && !depleted && !low && increasedUsage) add(HomeCard.Electricity)
    if (hasPendingTerm) add(HomeCard.PendingTerm)
    if (agenda !is HomeAgenda.Today && !(agenda == HomeAgenda.Missing && hasPendingTerm)) add(HomeCard.Classes)
    if (hasAppUpdate) add(HomeCard.AppUpdate)
    if (!priorityExam) add(HomeCard.Exam)
    if (dormConfigured && HomeCard.Electricity !in this) add(HomeCard.Electricity)
}
