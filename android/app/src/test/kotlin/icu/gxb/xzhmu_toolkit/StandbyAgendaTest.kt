package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StandbyAgendaTest {
    private val day = LocalDate.of(2026, 9, 1)
    private val morning = CampusClass("2026/3", day, ClassSession("内科学", 1, 2, 1, 2, location = "主楼 101"))
    private val lab = CampusClass("2026/3", day, ClassSession("外科学", 1, 2, 3, 4, location = "实验楼"))
    private val afternoon = CampusClass("2026/3", day, ClassSession("儿科学", 1, 2, 6, 7))
    private val exam = Exam("01", "生理学", "2026-09-01(08:30-09:00)", "201", "主校区", "期末", "", "笔试")

    @Test fun showsOnlyTheComingMonthAndMarksEveryExamAcrossTheYearBoundary() {
        val today = LocalDate.of(2026, 12, 30)
        val dates = listOf(-1L, 0L, 1L, 2L, 5L, 10L, 12L, 30L, 31L)
        val exams = dates.map { exam.copy(time = "${today.plusDays(it)}(10:00-11:00)") }
        val course = morning.copy(date = today.plusDays(2))
        val events = standbyEvents(listOf(course), exams + exam.copy(time = "待定"))
        val month = standbyMonth(today, events)
        assertEquals(today, month.first().date)
        assertEquals(LocalDate.of(2027, 1, 29), month.last().date)
        assertEquals(dates.filter { it in 0L..30L }.map(today::plusDays), month.filter { it.hasExam }.map { it.date })
        assertEquals(StandbyDay(LocalDate.of(2027, 1, 1), hasClass = true, hasExam = true), month[2])
        assertEquals(29, standbyMonth(LocalDate.of(2028, 2, 1), emptyList()).size)
    }

    @Test fun switchesCountdownAtTheStartAndUsesCalendarDatesForDistantClasses() {
        val event = standbyEvents(listOf(morning), emptyList()).single()
        assertEquals("还有 2 天", event.countdown(day.minusDays(2).atTime(17, 0)))
        assertEquals("明天", event.day(day.minusDays(1)))
        assertEquals("1 分钟后开始", event.countdown(event.start.minusSeconds(1)))
        assertEquals("1 小时 30 分后结束", event.countdown(event.start))
        assertEquals("1 分钟后结束", event.countdown(event.end.minusSeconds(1)))
    }

    @Test fun prioritizesAnExamOnlyWhileItOverlapsTheCurrentClass() {
        val events = standbyEvents(listOf(lab, morning), listOf(exam))
        val start = day.atTime(8, 30)
        val before = events.standbyAgenda(start.minusSeconds(1), 2)
        assertEquals(listOf("内科学", "生理学", "外科学"), before.map { it.name })
        assertFalse(before.first().isExam)
        assertEquals(morning.session.location, before.first().location)
        assertEquals(morning.starts, before.first().start)
        assertEquals(morning.ends, before.first().end)

        val during = events.standbyAgenda(start, 2)
        assertEquals(listOf("生理学", "内科学", "外科学"), during.map { it.name })
        assertTrue(during.first().isExam)
        assertEquals(exam.location, during.first().location)
        assertEquals(listOf("内科学", "外科学"), events.standbyAgenda(day.atTime(9, 0), 2).map { it.name })
        assertEquals("外科学", events.standbyAgenda(morning.ends, 2).single().name)
        assertTrue(events.standbyAgenda(lab.ends, 2).isEmpty())
    }

    @Test fun sortsAnExamBeforeAClassWithTheSameStart() {
        val events = standbyEvents(listOf(lab, morning), listOf(exam.copy(time = "2026-09-01(09:40-11:40)")))
        assertEquals(listOf("内科学", "生理学", "外科学"), events.standbyAgenda(morning.starts, 2).map { it.name })
        assertEquals("生理学", events.standbyAgenda(morning.ends, 0).single().name)
    }

    @Test fun reservesOneFollowingPlaceForTheNearestExamAndKeepsTheOthersInTimeOrder() {
        val later = exam.copy(code = "02", name = "病理学", time = "2026-09-02(08:00-09:30)")
        val events = standbyEvents(listOf(afternoon, lab, morning), listOf(later, exam.copy(time = "2026-09-01(18:00-19:30)")))
        fun names(places: Int) = events.standbyAgenda(morning.starts, places).map { it.name }
        assertEquals(listOf("内科学"), names(0))
        assertEquals(listOf("内科学", "生理学"), names(1))
        assertEquals(listOf("内科学", "外科学", "生理学"), names(2))
        assertEquals(listOf("内科学", "外科学", "儿科学", "生理学", "病理学"), names(4))
    }

    @Test fun keepsAnOvernightExamThroughMidnightAndSkipsUnscheduledOrZeroLengthExams() {
        val events = standbyEvents(emptyList(), listOf(
            exam.copy(time = "待定"), exam.copy(time = "2026-09-02(08:00-08:00)"),
            exam.copy(time = "2026-09-01(23:30-00:30)"),
        ))
        val midnight = day.plusDays(1).atStartOfDay()
        val ongoing = events.standbyAgenda(midnight, 2).single()
        assertEquals(day.atTime(23, 30), ongoing.start)
        assertEquals(midnight.plusMinutes(30), ongoing.end)
        assertTrue(events.standbyAgenda(ongoing.end, 2).isEmpty())
    }
}
