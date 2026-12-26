package icu.gxb.xzhmu_toolkit

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CourseWindowTest {
    private val date = LocalDate.of(2026, 9, 1)
    private val first = CampusClass("2026/3", date, ClassSession("内科学", 1, 2, 1, 2, location = "主楼"))
    private val next = CampusClass("2026/3", date, ClassSession("外科学", 1, 2, 3, 3, location = "实验楼"))
    private val later = CampusClass("2026/3", date.plusDays(2), ClassSession("生理学", 1, 4, 6, 6))
    private val courses = listOf(later, next, first)

    @Test fun switchesAtLeadStartAndEndThenSleepsUntilNextDayWithClass() {
        val due = date.atTime(7, 50)
        assertEquals(CourseWindow(null, due), courseWindow(courses, due.minusSeconds(1), 10))
        assertEquals(CourseWindow(CourseNotice(listOf(first), false, next), first.starts), courseWindow(courses, due, 10))
        val ongoing = courseWindow(courses, first.starts, 10)
        assertEquals(CourseWindow(CourseNotice(listOf(first), true, next), first.ends), ongoing)
        assertTrue(ongoing.notice!!.nextLabel!!.contains("实验楼"))
        assertEquals(CourseWindow(CourseNotice(listOf(next), false, null), next.starts), courseWindow(courses, first.ends, 10))
        assertEquals(CourseWindow(null, later.starts.minusMinutes(10)), courseWindow(courses, next.ends, 10))
        assertEquals(CourseWindow(null, null), courseWindow(courses, later.ends, 10))
    }

    @Test fun showsOnlyUnpackedItemsForAnUnambiguousVisit() {
        val visit = first.copy(session = first.session.copy(teachingType = TeachingType.values[4]))
        val prep = VisitPreparation("7:55 大厅", listOf(VisitItem("听诊器", false), VisitItem("学生证", true)))
        val before = courseWindow(listOf(visit, next), date.atTime(7, 55), 10).notice!!
        assertEquals("即将见习 · 内科学", before.title)
        assertEquals(listOf("主楼 · 08:00–09:30", "集合 · 7:55 大厅", "待带 · 听诊器", "下一节 · 09:40 · 外科学 · 实验楼"),
            before.details(prep))
        val overlap = courseWindow(listOf(first, visit), date.atTime(8, 0), 10).notice!!
        assertNull(overlap.visit)
        assertEquals(1, overlap.details(prep).size)
    }

    @Test fun accountsForOverlapsAndHonorsZeroLead() {
        val lab = first.copy(session = first.session.copy(name = "实验", start = 2, end = 3))
        val sessions = listOf(first, lab)
        assertNull(courseWindow(sessions, first.starts.minusSeconds(1), 0).notice)
        assertEquals(lab.starts, courseWindow(sessions, first.starts, 0).updateAt)
        val conflict = courseWindow(sessions, lab.starts, 0)
        assertEquals(listOf(first, lab), conflict.notice!!.courses)
        assertEquals(first.ends, conflict.updateAt)
        assertEquals(lab, courseWindow(sessions, first.ends, 0).notice!!.course)
    }
}
