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
        assertEquals(1, course.nextSessionWeek(monday.atTime(8, 30)))
        assertEquals(2, course.nextSessionWeek(monday.atTime(9, 30)))
        assertEquals(4, course.nextSessionWeek(lastDay.atTime(11, 59)))
        assertNull(course.nextSessionWeek(lastDay.atTime(12, 0)))
        assertEquals(4, course.lastSessionWeek)
        assertEquals(3, course.remainingSessions(monday.atTime(9, 30)))
        assertEquals(1, course.remainingSessions(lastDay.atTime(11, 59)))
        assertEquals(0, course.remainingSessions(lastDay.atTime(12, 0)))
        assertEquals(1L, course.daysUntilEnd(lastDay.minusDays(1).atTime(23, 59)))
        assertEquals(0L, course.daysUntilEnd(lastDay.atTime(11, 59)))
        assertNull(course.daysUntilEnd(lastDay.atTime(12, 0)))
    }

    @Test
    fun filtersByProgressAndOrdersUpcomingEndDatesBeforeCompletedCourses() {
        val monday = LocalDate.of(2026, 12, 28)
        val term = TimetableTerm("2026-1", "学期", monday, 8, 0)
        val courses = courseSchedules(term, listOf(
            ClassSession("已经结束", 1, 1, 1, 2),
            ClassSession("内科见习", 1, 2, 1, 2, TeachingType.values.single { it.label == "见习" }),
            ClassSession("内科见习", 6, 2, 3, 4),
            ClassSession("病理学", 3, 1, 1, 2),
        ))
        val now = monday.plusWeeks(2).atTime(8, 30)
        fun names(filter: CourseFilter, byEnd: Boolean = false) =
            courses.visibleCourses(now, filter, byEnd).map(CourseSchedule::name)
        assertEquals(listOf("已经结束", "内科见习", "病理学"), names(CourseFilter.All))
        assertEquals(listOf("病理学", "内科见习", "已经结束"), names(CourseFilter.All, true))
        assertEquals(listOf("病理学", "内科见习"), names(CourseFilter.InProgress, true))
        assertEquals(listOf("内科见习"), names(CourseFilter.Observership))
        assertEquals(listOf("已经结束"), names(CourseFilter.Completed))
    }
}
