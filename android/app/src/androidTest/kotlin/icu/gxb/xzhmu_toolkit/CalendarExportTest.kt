package icu.gxb.xzhmu_toolkit

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import biweekly.Biweekly
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarExportTest {
    @Test fun exportsScheduledEventsAndIndependentReminders() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, ToolkitDatabase::class.java).build()
        try {
            val store = ToolkitStore(db)
            val course = ClassSession("解剖学,实验;A", 2, 2, 1, 2, location = "教学楼\\东区")
            val exam = Exam("01", "内科考试", "2026-09-18 (23:30-01:00)", "考场", "", "", "携带证件\n提前入场", "")
            store.saveTimetable(TimetableCapture("test", "秋季", listOf(course)), LocalDate.parse("2026-08-31"), 8, null)
            store.saveExams(ExamCapture("test", "秋季", listOf(exam, exam, exam.copy(time = "待定"))))
            suspend fun export(kind: CalendarKind, minutes: Set<Int>): biweekly.component.VEvent {
                val file = File(context.cacheDir, "${kind.name}.ics")
                file.writeBytes(db.calendarFile(kind, minutes))
                return Biweekly.parse(file).first().events.single()
            }
            val lesson = export(CalendarKind.Courses, emptySet())
            assertEquals(course.name, lesson.summary.value)
            assertEquals(course.location, lesson.location.value)
            assertEquals(0, lesson.alarms.size)
            val first = export(CalendarKind.Exams, setOf(30, 1440))
            assertEquals(Instant.parse("2026-09-18T15:30:00Z").toEpochMilli(), first.dateStart.value.time)
            assertEquals(Instant.parse("2026-09-18T17:00:00Z").toEpochMilli(), first.dateEnd.value.time)
            assertEquals(exam.note, first.description.value)
            assertEquals(setOf(-1800000L, -86400000L), first.alarms.map { it.trigger.duration.toMillis() }.toSet())
            assertEquals(first.uid.value, export(CalendarKind.Exams, setOf(30, 1440)).uid.value)
            val later = exam.copy(time = "2026-09-21 (09:00-11:00)")
            store.saveExams(ExamCapture("test", "秋季", listOf(exam, later)))
            val two = Biweekly.parse(db.calendarFile(CalendarKind.Exams, emptySet()).decodeToString()).first().events
            val laterUid = two.single { it.dateStart.value.after(first.dateStart.value) }.uid.value
            store.saveExams(ExamCapture("test", "秋季", listOf(later)))
            val remaining = Biweekly.parse(db.calendarFile(CalendarKind.Exams, emptySet()).decodeToString()).first()
            assertEquals(laterUid, remaining.events.single().uid.value)
            store.saveExams(ExamCapture("test", "秋季", listOf(later.copy(venue = "新考场"))))
            val moved = Biweekly.parse(db.calendarFile(CalendarKind.Exams, emptySet()).decodeToString()).first()
            assertEquals(laterUid, moved.events.single().uid.value)
            store.saveExams(ExamCapture("test", "秋季", listOf(exam.copy(time = "待定"))))
            val error = runCatching { db.calendarFile(CalendarKind.Exams, emptySet()) }.exceptionOrNull()
            assertEquals("没有已确定时间的考试可供导出", error?.message)
        } finally {
            db.close()
        }
    }
}
