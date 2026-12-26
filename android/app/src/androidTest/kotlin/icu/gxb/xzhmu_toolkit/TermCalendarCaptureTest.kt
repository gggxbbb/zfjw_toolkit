package icu.gxb.xzhmu_toolkit

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TermCalendarCaptureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    // 只保留学校页面中与日期有关的字段，用 Android WebView 和应用内的采集脚本读取。
    private val home = """
        <table><tr class="tab-th-1"><th rowspan="3" class="xl_jb">&nbsp;</th>
        <th colspan="30">2026-2027学年1学期(2026-08-31至2027-02-21)</th></tr>
        <tr><th>一</th><td id="2026-08-31" title="农历：2026年七月十九">31</td><td id=""></td></tr>
        <tr><td>日</td><td id="2027-01-17" title="考试周">17</td></tr>
        <tr>${(0L..34L).joinToString("") {
            val day = LocalDate.of(2027, 1, 18).plusDays(it)
            """<td id="$day" title="寒假" class="nextDay">${day.dayOfMonth}</td>"""
        }}</tr></table>
    """
    private val previousSpring = """
        <span id="zs" class="ui-alert1">第1周   2026-03-02/2026-03-08</span>
        <div id="xnm" class="ui-alert" style="display: block;">2025-2026</div>
        <div id="xqm" class="ui-alert" style="display: block;">2</div>
    """

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun read(lookup: CalendarLookup, html: String): JSONObject {
        val page = checkNotNull(lookup.page)
        val term = checkNotNull(lookup.requested)
        val request = jsonObject("request" to 42, "year" to term.schoolYear, "semester" to term.semester.toString())
        val script = context.assets.open("capture/${page.script}").bufferedReader().use { it.readText() }
        val result = CompletableDeferred<String>()
        val origin = "https://appassets.androidplatform.net"
        lateinit var web: WebView
        instrumentation.runOnMainSync {
            web = WebView(context)
            web.settings.javaScriptEnabled = true
            WebViewCompat.addWebMessageListener(web, channelName, setOf(origin)) { _, message, _, mainFrame, _ ->
                if (mainFrame) result.complete(checkNotNull(message.data))
            }
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript("window.__toolkitCalendar = $request;\n$script", null)
                }
            }
            web.loadDataWithBaseURL("$origin/", html, "text/html", "UTF-8", null)
        }
        return try {
            JSONObject(withTimeout(12_000) { result.await() }).also { assertEquals(42, it.getInt("request")) }
        } finally {
            instrumentation.runOnMainSync { web.destroy() }
        }
    }

    @Test fun activatesTheLatestPendingTimetableOnlyOnceWhenDatesArriveWithCourseChanges() = runBlocking {
        val name = "pending-${UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, ToolkitDatabase::class.java, name).build()
        try {
            val store = ToolkitStore(database)
            val lesson = ClassSession("眼科学", 16, 1, 1, 2, location = "教学楼")
            val spring = TimetableCapture("2025/12", "2025-2026学年第2学期", listOf(lesson))
            val original = CaptureBatch(timetable = spring)
            val time = 1_800_000_000L
            store.applyOnlineCapture(original, time)
            val lookup = CalendarLookup(spring.term, emptySet(), listOf(spring.term))
            lookup.accept(null)
            lookup.accept(read(lookup, previousSpring))
            val revised = spring.copy(sessions = listOf(lesson.copy(location = "实验楼")))
            val update = CaptureBatch(timetable = revised, calendars = lookup.results())
            store.applyOnlineCapture(update, time - 1)
            assertEquals(spring.sessions, store.load().pendingTimetables.single().sessions)
            store.applyOnlineCapture(update, time + 1)
            store.applyOnlineCapture(update, time + 2)
            val data = store.load()
            assertTrue(data.pendingTimetables.isEmpty())
            assertEquals(LocalDate.of(2026, 3, 2), data.terms.single().monday)
            assertEquals(revised.sessions, store.timetableHistory(spring.term).single().sessions)
            assertEquals(lesson, data.unreadChanges.single().beforeSession)
            assertEquals(revised.sessions.single(), data.unreadChanges.single().afterSession)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun fillsPendingAndNewTermsFromTheSchoolPagesAndPreservesEditsAndHistory() = runBlocking {
        val name = "calendar-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, ToolkitDatabase::class.java, name).build()
        var database = open()
        try {
            val store = ToolkitStore(database)
            val autumn = TimetableCapture("2026/3", "2026-2027学年第1学期", listOf(ClassSession("儿科学", 2, 2, 4, 5)))
            val spring = TimetableCapture("2025/12", "2025-2026学年第2学期", listOf(ClassSession("眼科学", 16, 1, 1, 2)))
            val time = 1_800_000_000L
            store.applyOnlineCapture(CaptureBatch(timetable = autumn), time)
            val lookup = CalendarLookup(spring.term, emptySet(), store.load().pendingTimetables.map { it.term })
            lookup.accept(read(lookup, home))
            lookup.accept(read(lookup, previousSpring))
            assertEquals(2, lookup.results().size)
            val batch = CaptureBatch(timetable = spring, calendars = lookup.results())
            store.applyOnlineCapture(batch, time + 1)
            val data = store.load()
            assertTrue(data.pendingTimetables.isEmpty())
            assertTrue(data.unreadChanges.isEmpty())
            val current = data.terms.single { it.id == autumn.term }
            assertEquals(20, current.configuredWeeks)
            assertEquals(17, current.weekAt(LocalDate.of(2026, 12, 26)))
            assertEquals(LocalDate.of(2026, 9, 8), current.dateFor(2, 2))
            assertEquals(time, store.timetableHistory(autumn.term).single().capturedAt)
            val previous = data.terms.single { it.id == spring.term }
            assertEquals(LocalDate.of(2026, 3, 2), previous.monday)
            assertEquals(16, previous.configuredWeeks)
            val backup = BackupDocument.parse(store.exportBackup().encode())
            store.saveTermSettings(spring.term, previous.monday.plusWeeks(1), 21)
            store.applyOnlineCapture(batch, time + 2)
            val edited = store.load().terms.single { it.id == spring.term }
            assertEquals(previous.monday.plusWeeks(1), edited.monday)
            assertEquals(21, edited.configuredWeeks)
            assertEquals(1, store.timetableHistory(spring.term).size)
            store.restoreBackup(store.previewBackup(backup), replace = true)
            database.close()
            database = open()
            val restored = ToolkitStore(database)
            assertEquals(data.terms, restored.load().terms)
            assertEquals(autumn.sessions, restored.latestTimetable(autumn.term)?.sessions)
            assertEquals(spring.sessions, restored.latestTimetable(spring.term)?.sessions)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
        Unit
    }
}
