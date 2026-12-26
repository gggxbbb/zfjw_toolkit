package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TermCalendarTest {
    private val autumn = SchoolTerm(2026, 1)
    private val spring = SchoolTerm(2026, 2)
    private val start = LocalDate.of(2026, 8, 31)
    private fun home() = jsonObject(
        "heading" to "2026-2027学年1学期(2026-08-31至2027-02-21)",
        "firstMonday" to "2026-08-31",
        "holidays" to JSONArray(List(35) { LocalDate.of(2027, 1, 18).plusDays(it.toLong()).toString() }),
    )
    private fun week(year: String, semester: String, range: String) =
        jsonObject("year" to year, "semester" to semester, "week" to range)

    @Test fun includesBothExamWeeksAndExcludesTheWinterBreak() {
        val (term, dates) = checkNotNull(readSchoolCalendar(home()))
        assertEquals(autumn, term)
        assertEquals("2026/3", term.id)
        assertEquals(TermCalendar(start, 20), dates)
        assertEquals(LocalDate.of(2027, 1, 17), dates.monday.plusWeeks(dates.weeks!!.toLong()).minusDays(1))
        assertNull(readSchoolCalendar(home().put("holidays", JSONArray()))?.second?.weeks)
    }

    @Test fun rejectsAmbiguousCalendarYearsAndInconsistentDates() {
        assertNull(readSchoolCalendar(home().put("firstMonday", "2026-09-07")))
        assertNull(readSchoolCalendar(home().put("heading", "2026-2028学年1学期(2026-08-31至2027-02-21)")))
        assertNull(readSchoolCalendar(home().put("heading", "2026-2027学年2学期(2026-08-31至2027-02-21)")))
        assertNull(readSchoolCalendar(home().put("heading", "2026-2027学年1学期(2026-08-31至2027-02-30)")))
        assertNull(readSchoolCalendar(home().put("heading", "2026-2027学年1学期(2026-08-31至2027-02-22)")))
    }

    @Test fun mapsThePublishedWeekRangesToTheFirstMondayAcrossYears() {
        val current = week("2026-2027", "1", "第17周2026-12-21/2026-12-27")
        assertEquals(start, autumn.readTeachingWeek(current)?.monday)
        val next = week("2026-2027", "2", "第1周2027-02-22/2027-02-28")
        assertEquals(LocalDate.of(2027, 2, 22), spring.readTeachingWeek(next)?.monday)
        val prior = week("2025-2026", "2", "第26周2026-08-24/2026-08-30")
        assertEquals(LocalDate.of(2026, 3, 2), SchoolTerm(2025, 2).readTeachingWeek(prior)?.monday)
        assertNull(spring.readTeachingWeek(current))
        assertNull(spring.readTeachingWeek(prior))
    }

    @Test fun refusesStaleAndMalformedWeekResultsAfterAChangeOfSemester() {
        for (range in listOf("第17周2026-12-21/2026-12-27", "第1周2026-03-02/2026-03-08",
            "第1周2027-02-23/2027-03-01", "第1周2027-02-22/2027-02-27",
            "第0周2027-02-22/2027-02-28", "第1周2027-02-30/2027-03-08", "")) {
            assertNull(range, spring.readTeachingWeek(week("2026-2027", "2", range)))
        }
    }

    @Test fun usesTheHomeCalendarOnceAndQueriesOnlyOtherUnconfiguredTerms() {
        val lookup = CalendarLookup("2025/12", setOf("2024/3"), listOf("2026/3", "2024/3", "2025/12", "2025/6"))
        assertEquals(CalendarPage.Home, lookup.page)
        lookup.accept(home())
        assertEquals(CalendarPage.Week, lookup.page)
        assertEquals(SchoolTerm(2025, 2), lookup.requested)
        lookup.accept(week("2025-2026", "2", "第1周2026-03-02/2026-03-08"))
        assertNull(lookup.page)
        assertEquals(mapOf("2026/3" to TermCalendar(start, 20), "2025/12" to TermCalendar(LocalDate.of(2026, 3, 2))),
            lookup.results())
        assertNull(CalendarLookup(autumn.id, setOf(autumn.id), emptyList()).page)
        assertNull(CalendarLookup("2026/6", emptySet(), emptyList()).page)
    }

    @Test fun keepsUnverifiedDatesPendingAndUsesOnlyTheMatchingPublishedSchedule() {
        val lookup = CalendarLookup("2025/12", emptySet(), listOf(spring.id))
        lookup.accept(home())
        lookup.accept(week("2026-2027", "2", "第1周2027-02-22/2027-02-28"))
        lookup.accept(null)
        assertNull(lookup.page)
        assertEquals(mapOf(spring.id to TermCalendar(LocalDate.of(2027, 2, 22), 20)), lookup.results())
        val unknown = CalendarLookup("2025/12", emptySet(), emptyList())
        unknown.accept(null)
        unknown.accept(null)
        assertTrue(unknown.results().isEmpty())
    }
}
