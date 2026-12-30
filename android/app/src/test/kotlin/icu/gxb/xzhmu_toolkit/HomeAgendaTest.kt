package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAgendaTest {
    private val monday = LocalDate.of(2026, 8, 31)
    private val term = TimetableTerm("fall", "秋季学期", monday, weeks = 18, checkedAt = 1, configuredWeeks = 16)
    private val nextTerm = TimetableTerm("spring", "春季学期", monday.plusWeeks(21), weeks = 16, checkedAt = 2)
    private val terms = listOf(nextTerm, term)

    @Test
    fun displaysOnlyRecoverableSyncNoticesAndTracksActiveRefreshes() {
        assertEquals(listOf(SyncIndicatorStatus.NeedsAuth, SyncIndicatorStatus.PartialOrFailed),
            SyncIndicatorStatus.entries.filter { it.hasNotice })
        assertEquals(listOf(SyncIndicatorStatus.RefreshingSession, SyncIndicatorStatus.SyncingData),
            SyncIndicatorStatus.entries.filter { it.refreshing })
    }

    @Test
    fun switchesAtClassEndAndKeepsKnownFreeDaysSeparateFromMissingSchedules() {
        val first = CampusClass(term.id, monday, ClassSession("解剖学", 1, 1, 1, 2))
        val thursday = CampusClass(term.id, monday.plusDays(3), ClassSession("生理学", 1, 4, 11, 12))
        val schedules = mapOf(term.id to listOf(first, thursday))
        assertEquals(HomeAgenda.Today(listOf(first)), homeAgenda(first.ends.minusSeconds(1), terms, schedules))
        assertEquals(HomeAgenda.Tomorrow(emptyList(), thursday), homeAgenda(first.ends, terms, schedules))
        assertEquals(HomeAgenda.Tomorrow(listOf(thursday), null), homeAgenda(monday.plusDays(2).atNoon(), terms, schedules))
        assertEquals(HomeAgenda.Tomorrow(emptyList(), null), homeAgenda(first.ends, terms, mapOf(term.id to emptyList())))
        assertEquals(HomeAgenda.Missing, homeAgenda(first.ends, terms, emptyMap()))
    }

    @Test
    fun hidesTheClassCardAtTheLastBellUntilVacationEvenWithNextTermLoaded() {
        val last = CampusClass(term.id, monday, ClassSession("内科学", 1, 1, 1, 2))
        val spring = CampusClass(nextTerm.id, nextTerm.monday, ClassSession("生理学", 1, 1, 6, 8))
        val schedules = mapOf(term.id to listOf(last), nextTerm.id to listOf(spring))
        fun cardsAt(time: LocalDateTime) = orderedHomeCards(
            homeAgenda(time, terms, schedules), dormConfigured = false, depleted = false, low = false,
            increasedUsage = false, priorityExam = false, hasChanges = false, hasPendingTerm = false,
        )

        assertEquals(listOf(HomeCard.Classes, HomeCard.Exam), cardsAt(monday.atTime(9, 29, 59)))
        assertEquals(listOf(HomeCard.Exam), cardsAt(monday.atTime(9, 30)))
        assertEquals(listOf(HomeCard.Exam), cardsAt(monday.plusWeeks(16).minusDays(1).atNoon()))
        assertEquals(listOf(HomeCard.Classes, HomeCard.Exam), cardsAt(monday.plusWeeks(16).atStartOfDay()))
    }

    @Test
    fun usesTeachingWeeksForVacationAndPreviewsTheFirstDayOfAnotherTerm() {
        val spring = CampusClass(nextTerm.id, nextTerm.monday, ClassSession("生理学", 1, 1, 6, 8))
        val schedules = mapOf(term.id to emptyList(), nextTerm.id to listOf(spring))
        val vacation = monday.plusWeeks(16).atNoon()
        assertEquals(HomeAgenda.Vacation(true, nextTerm.monday), homeAgenda(vacation, terms, schedules))
        assertEquals(HomeAgenda.Vacation(true, null), homeAgenda(vacation, listOf(term), schedules))
        assertEquals(HomeAgenda.Tomorrow(listOf(spring), null), homeAgenda(nextTerm.monday.minusDays(1).atNoon(), terms, schedules))
    }

    @Test
    fun ranksEachCardOnceAndKeepsUpdatesAheadOfTomorrow() {
        val tomorrow = HomeAgenda.Tomorrow(emptyList(), null)
        fun order(depleted: Boolean, low: Boolean, spike: Boolean, exam: Boolean) =
            orderedHomeCards(tomorrow, true, depleted, low, spike, exam, true, false)
        assertEquals(listOf(HomeCard.Electricity, HomeCard.Exam, HomeCard.Updates, HomeCard.Classes),
            order(depleted = true, low = true, spike = true, exam = true))
        assertEquals(listOf(HomeCard.Exam, HomeCard.Electricity, HomeCard.Updates, HomeCard.Classes),
            order(depleted = false, low = true, spike = true, exam = true))
        assertEquals(listOf(HomeCard.Updates, HomeCard.Electricity, HomeCard.Classes, HomeCard.Exam),
            order(depleted = false, low = false, spike = true, exam = false))
        assertEquals(listOf(HomeCard.Updates, HomeCard.Classes, HomeCard.Exam, HomeCard.Electricity),
            order(depleted = false, low = false, spike = false, exam = false))
        assertEquals(
            listOf(HomeCard.Updates, HomeCard.Classes, HomeCard.AppUpdate, HomeCard.Exam, HomeCard.Electricity),
            orderedHomeCards(tomorrow, true, depleted = false, low = false, increasedUsage = false,
                priorityExam = false, hasChanges = true, hasPendingTerm = false, hasAppUpdate = true),
        )
        assertEquals(
            listOf(HomeCard.Classes, HomeCard.AppUpdate, HomeCard.Exam, HomeCard.Electricity),
            orderedHomeCards(HomeAgenda.Today(listOf(CampusClass(term.id, monday, ClassSession("解剖学", 1, 1, 1, 2)))),
                true, depleted = false, low = false, increasedUsage = false,
                priorityExam = false, hasChanges = false, hasPendingTerm = false, hasAppUpdate = true),
        )
    }

    private fun LocalDate.atNoon() = atTime(12, 0)
}
