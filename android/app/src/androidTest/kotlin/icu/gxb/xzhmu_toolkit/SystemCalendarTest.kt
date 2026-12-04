package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SystemCalendarTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun managesReadOnlyCalendarsAndReminders() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        SystemCalendar.permissions.forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
        val calendar = model.systemCalendar
        assumeFalse("使用尚未启用工具箱日历的测试设备", calendar.enabled)
        val store = model.store
        val before = runBlocking { store.exportBackup() }
        val initialMinutes = calendar.minutes(CalendarKind.Courses)
        val monday = LocalDate.of(2026, 8, 31)
        val session = ClassSession("日历验证课", 2, 1, 1, 2, location = "教学楼")
        val timetable = TimetableCapture("calendar-check", "日历验证学期", listOf(session))
        val exam = Exam("calendar-check", "日历验证考试", "2026-09-18 (09:00-11:00)", "考场", "", "", "", "")
        val schedule = ExamCapture(timetable.term, timetable.label, listOf(exam, exam))
        val resolver = context.contentResolver
        fun eventIds(title: String, location: String): List<Long> =
            checkNotNull(resolver.query(Events.CONTENT_URI, arrayOf(Events._ID),
                "${Events.TITLE}=? AND ${Events.EVENT_LOCATION}=? AND ${Events.ACCOUNT_TYPE}=?",
                arrayOf(title, location, context.getString(R.string.calendar_account_type)), null)).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
            }
        fun reminders(id: Long): Set<Int> = checkNotNull(resolver.query(Reminders.CONTENT_URI,
            arrayOf(Reminders.MINUTES), "${Reminders.EVENT_ID}=?", arrayOf(id.toString()), null)).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getInt(0)) }
        }
        fun verifyCalendars() {
            runBlocking {
                store.saveTimetable(timetable, monday, 4, null)
                store.saveExams(schedule)
            }
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText("首页")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("设置").performClick()
            compose.onNodeWithTag("设置内容").performScrollToNode(hasText("同步到系统日历"))
            compose.onNodeWithContentDescription("同步到系统日历").performClick()
            compose.waitUntil(15000) { eventIds(exam.name, exam.venue).size == 1 }
            checkNotNull(resolver.query(Calendars.CONTENT_URI,
                arrayOf(Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_ACCESS_LEVEL),
                "${Calendars.ACCOUNT_TYPE}=?", arrayOf(context.getString(R.string.calendar_account_type)), null)).use {
                val names = buildSet {
                    while (it.moveToNext()) {
                        assertEquals(Calendars.CAL_ACCESS_READ, it.getInt(1))
                        add(it.getString(0))
                    }
                }
                assertEquals(setOf("课表", "考试"), names)
            }
            val classId = eventIds(session.name, session.location).single()
            val examId = eventIds(exam.name, exam.venue).single()
            assertEquals(initialMinutes, reminders(classId))
            assertEquals(calendar.minutes(CalendarKind.Exams), reminders(examId))
            compose.onNodeWithTag("设置内容").performScrollToNode(hasText("课表提醒"))
            compose.onNodeWithText("课表提醒").performClick()
            compose.onNodeWithText("保存").assertExists()
            compose.waitForIdle()
            captureReviewScreen("calendar-reminders")
            compose.onNodeWithText("提前 5 分钟").performClick()
            compose.onNodeWithText("保存").performClick()
            val changed = if (5 in initialMinutes) initialMinutes - 5 else initialMinutes + 5
            compose.waitUntil(10000) { reminders(classId) == changed }
            runBlocking {
                store.applyOnlineCapture(CaptureBatch(timetable = timetable.copy(sessions = listOf(
                    session.copy(location = "实验楼")))), 2000000000)
                store.saveExams(schedule.copy(exams = emptyList()))
            }
            compose.waitUntil(15000) {
                eventIds(session.name, "实验楼") == listOf(classId) && eventIds(exam.name, exam.venue).isEmpty()
            }
            runBlocking { model.enableCalendar() }
            assertEquals(listOf(classId), eventIds(session.name, "实验楼"))
            assertEquals(changed, reminders(classId))
            runBlocking {
                model.saveCalendarReminders(CalendarKind.Courses, emptySet())
                store.saveExams(schedule.copy(exams = listOf(exam.copy(time = "2026-09-21 (14:00-16:00)"))))
            }
            assertTrue(reminders(classId).isEmpty())
            compose.waitUntil(10000) { eventIds(exam.name, exam.venue).size == 1 }
            val rescheduled = eventIds(exam.name, exam.venue).single()
            checkNotNull(resolver.query(Events.CONTENT_URI, arrayOf(Events.DTSTART), "${Events._ID}=?",
                arrayOf(rescheduled.toString()), null)).use {
                assertTrue(it.moveToFirst())
                assertEquals(java.time.Instant.parse("2026-09-21T06:00:00Z").toEpochMilli(), it.getLong(0))
            }
            assertEquals(calendar.minutes(CalendarKind.Exams), reminders(rescheduled))
            compose.onNodeWithTag("设置内容").performScrollToNode(hasText("同步到系统日历"))
            compose.onNodeWithContentDescription("同步到系统日历").performClick()
            compose.waitUntil(10000) { !calendar.enabled }
            assertTrue(eventIds(session.name, "实验楼").isEmpty())
        }
        try {
            verifyCalendars()
        } finally {
            runBlocking {
                if (calendar.enabled) calendar.disable()
                model.saveCalendarReminders(CalendarKind.Courses, initialMinutes)
                store.restoreBackup(store.previewBackup(before), replace = true)
            }
        }
    }
}
