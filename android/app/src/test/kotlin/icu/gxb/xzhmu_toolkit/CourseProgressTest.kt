package icu.gxb.xzhmu_toolkit

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CourseProgressTest {
    @Test
    fun groupsTeachingTypesAndCountsDistinctSessionsUntilTheyEnd() {
        val monday = LocalDate.of(2026, 12, 28)
        val term = TimetableTerm("2026-1", "第一学期", monday, 8, 0)
        val observership = TeachingType.values.single { it.label == "见习" }
        val lecture = ClassSession("内科学", 1, 1, 1, 2, TeachingType.values.first())
        val firstVisit = lecture.copy(week = 2, day = 2, teachingType = observership)
        val lastVisit = firstVisit.copy(week = 4, day = 6, start = 3, end = 5)
        val lastLecture = lecture.copy(week = 4, day = 6, start = 1, end = 1)
        val other = ClassSession("病理学", 3, 2, 1, 1)

        val (course, otherCourse) = courseSchedules(term, listOf(lastVisit, firstVisit, lecture, lecture, other, lastLecture))
        val lastDay = term.dateFor(4, 6)
        assertEquals("内科学", course.name)
        assertEquals(monday, course.firstClass)
        assertEquals(term.dateFor(2, 2)..lastDay, course.observership)
        assertEquals(lastDay.atTime(12, 0), course.lastClassEnd)
        assertNull(otherCourse.observership)
        assertEquals(4, course.remainingSessions(monday.atTime(8, 30)))
        assertEquals(3, course.remainingSessions(monday.atTime(9, 30)))
        assertEquals(1, course.remainingSessions(lastDay.atTime(11, 59)))
        assertEquals(0, course.remainingSessions(lastDay.atTime(12, 0)))
        assertEquals(1L, course.daysUntilEnd(lastDay.minusDays(1).atTime(23, 59)))
        assertEquals(0L, course.daysUntilEnd(lastDay.atTime(11, 59)))
        assertNull(course.daysUntilEnd(lastDay.atTime(12, 0)))
    }
}
