package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TimetableLayoutTest {
    @Test
    fun countsOnlyWeekendEventsHiddenInTheSelectedWeek() {
        val term = TimetableTerm("2026-1", "第一学期", LocalDate.of(2026, 8, 31), 16, 0L)
        val sessions = listOf(
            ClassSession("内科学", 1, 5, 1, 2),
            ClassSession("见习", 1, 6, 3, 4),
            ClassSession("解剖学", 1, 7, 1, 5),
            ClassSession("儿科学", 2, 6, 1, 2),
        )
        val exam = Exam("A", "病理学", "2026-09-06 (18:30-20:30)", "", "", "", "", "")
        val exams = listOf(exam, exam, exam.copy(time = "2026-09-04 (08:00-10:00)"),
            exam.copy(time = "2026-09-19 (08:00-10:00)"))
        assertEquals(WeekendEvents(2, 1), hiddenWeekendEvents(term, 1, 5, sessions, exams))
        assertEquals(WeekendEvents(1, 0), hiddenWeekendEvents(term, 2, 5, sessions, exams))
        assertEquals(WeekendEvents(0, 1), hiddenWeekendEvents(term, 3, 5, sessions, exams))
        assertEquals(null, hiddenWeekendEvents(term, 4, 5, sessions, exams))
        assertEquals(null, hiddenWeekendEvents(term, 1, 7, sessions, exams))
    }

    @Test
    fun marksTheCurrentTimeWithinPeriodsAndAtTheirBoundaries() {
        assertEquals(0f, timetableTimePosition(7 * 60f, 13), 0.0001f)
        assertEquals(0.5f, timetableTimePosition(8 * 60f + 20, 13), 0.0001f)
        assertEquals(1f, timetableTimePosition(8 * 60f + 45, 13), 0.0001f)
        assertEquals(5f, timetableTimePosition(13 * 60f, 13), 0.0001f)
        assertEquals(10f, timetableTimePosition(18 * 60f + 20, 13), 0.0001f)
        assertEquals(13f, timetableTimePosition(22 * 60f, 13), 0.0001f)
    }

    @Test
    fun keepsCourseColorsInOrderAcrossWeeks() {
        val courses = (1..12).reversed().map { ClassSession("课程%02d".format(it), it, 1, 1, 2) }
        val order = courseColorOrder(courses + courses.first().copy(week = 2))
        assertEquals((0..11).toList(), order.values.toList())
        assertEquals(0, order["课程01"])
        assertEquals(order, courseColorOrder(courses.reversed()))
    }

    @Test
    fun mapsEveningExamAndOnlyUsesFreeSlotsForOtherWeeks() {
        val term = TimetableTerm("2026-1", "第一学期", LocalDate.of(2026, 8, 31), 16, 0L)
        val exam = Exam("A", "医学考试", "2026-09-02 (18:30-20:30)", "", "", "", "", "")
        val exams = examSlots(term, 1, listOf(exam, exam))
        assertEquals(listOf(ExamSlot(exam, 3, 11, 12)), exams)
        assertEquals(emptyList<ExamSlot>(), examSlots(term, 2, listOf(exam)))
        val ongoing = ClassSession("解剖学", 1, 1, 2, 3)
        val free = ClassSession("病理学", 3, 2, 2, 3)
        val rows = listOf(ongoing, ongoing.copy(week = 2), free, free.copy(week = 4),
            ClassSession("生理学", 2, 1, 3, 4), ClassSession("组织学", 2, 3, 12, 13))
        assertEquals(listOf(OtherWeekCourse(free, listOf(3, 4))), otherWeekCourses(1, rows, exams))
    }

    @Test
    fun usesTheWeekWhenTheLastTimedExamEnds() {
        val monday = LocalDate.of(2026, 8, 31)
        val overnight = Exam("A", "医学考试", "2026-10-04 (23:00-00:30)", "", "", "", "", "")
        val untimed = overnight.copy(time = "时间待定")
        val zeroDuration = overnight.copy(time = "2026-11-01 (09:00-09:00)")
        assertEquals(6, lastExamWeek(monday, listOf(overnight, untimed, zeroDuration)))
        assertEquals(1, lastExamWeek(monday, listOf(untimed, overnight.copy(time = "2026-08-20 (09:00-11:00)"))))
        assertEquals(60, lastExamWeek(monday, listOf(overnight.copy(time = "${monday.plusWeeks(60)} (09:00-11:00)"))))
    }
}
