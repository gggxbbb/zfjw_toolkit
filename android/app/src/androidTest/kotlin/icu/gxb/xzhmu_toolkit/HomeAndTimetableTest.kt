package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeAndTimetableTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun keepsTwoDigitWeekAndToolsReadableWithAWeekendReminder() {
        val database = ToolkitDatabase.open(compose.activity)
        try {
            val store = ToolkitStore(database)
            val backup = runBlocking { store.exportBackup() }
            try {
                val monday = LocalDateTime.now(campusZone).toLocalDate().with(DayOfWeek.MONDAY).minusWeeks(12)
                val term = TimetableCapture("wide-week", "2026 第一学期", listOf(ClassSession("见习", 14, 6, 1, 2)))
                runBlocking {
                    store.setSetting(showTimetableWeekendsFlag, false)
                    store.saveTimetable(term, monday, 18, null)
                }
                compose.runOnUiThread {
                    ViewModelProvider(compose.activity)[ToolkitModel::class.java].apply {
                        selectTimetableWeek(term.term, 14)
                        refresh()
                    }
                }
                waitFor("首页")
                compose.onNodeWithContentDescription("课表").performClick()
                waitFor("周末有 1 次课 · 切换 7 天视图")
                captureReviewScreen("week-title-two-digits")
                val firstDay = monday.plusWeeks(13)
                for (label in listOf("第 14 周", "2026秋", "回本周", "5天", "08:40", "${firstDay.monthValue}/${firstDay.dayOfMonth}")) {
                    compose.onNodeWithText(label, substring = label == "2026秋", useUnmergedTree = true).assertIsDisplayed()
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { read ->
                            val layouts = mutableListOf<TextLayoutResult>()
                            assertTrue(read(layouts))
                            val layout = layouts.single()
                            assertTrue("$label 需要完整显示，文本尺寸 ${layout.multiParagraph.width} × ${layout.multiParagraph.height}，可用尺寸 ${layout.size}",
                                !layout.hasVisualOverflow && !layout.isLineEllipsized(0))
                        }
                }
                compose.onNodeWithContentDescription("课表更多选项").assertIsDisplayed().performClick()
                compose.onNodeWithText("历史快照与对比").performScrollTo().assertIsDisplayed()
                compose.onNodeWithContentDescription("关闭选择教学周").performClick()
                compose.onNodeWithContentDescription("回本周").performClick()
                compose.onNodeWithContentDescription("选择教学周，当前第 13 周").assertIsDisplayed()
                compose.onNodeWithTag("周课表").performTouchInput {
                    swipeUp(startY = height * 0.7f, endY = height * 0.15f)
                }
                compose.onNodeWithText("20:30", useUnmergedTree = true).assertIsDisplayed()
                val last = compose.onNodeWithText("21:20", useUnmergedTree = true).assertIsDisplayed()
                compose.onAllNodes(hasTestTag("悬浮导航")).fetchSemanticsNodes().singleOrNull()?.let { dock ->
                    assertTrue(last.fetchSemanticsNode().boundsInRoot.bottom <= dock.boundsInRoot.top)
                }
                captureReviewScreen("week-last-period")
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun rendersSavedAgendaAndNavigatesBetweenWeeksAndSnapshots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = ToolkitDatabase.open(context)
        try {
            val store = ToolkitStore(database)
            val before = runBlocking { store.exportBackup() }
            try {
                val now = LocalDateTime.now(campusZone)
                val monday = now.toLocalDate().minusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val day = now.dayOfWeek.value
                val minutes = now.hour * 60 + now.minute
                val hasRemainingClasses = minutes < periodMinute(13, end = true)
                val focus = ClassSession("解剖学", 2, day, 1, 13, teachingType = TeachingType.values.first(), location = "教学楼", adjusted = true)
                val later = ClassSession("生理学", 2, day, 13, 13)
                val nextDay = if (hasRemainingClasses) emptyList() else listOf(
                    focus.copy(week = if (day == 7) 3 else 2, day = day % 7 + 1, start = 4, end = 5),
                )
                val conflict = ClassSession("医学统计学", 3, 1, 1, 2)
                val practice = ClassSession("医学实践", 3, 1, 1, 2, location = "西校区实验楼", teacher = "张老师", adjusted = true)
                val weekend = ClassSession("组织学", 4, 6, 1, 2)
                val other = ClassSession("病理学", 4, 2, 3, 4, location = "实验教学楼", teacher = "李老师")
                val stable = listOf(other, other.copy(week = 5), other.copy(week = 6),
                    ClassSession("内科学", 3, 2, 1, 2, TeachingType.values[0], "陈老师", "西区教学楼"),
                    ClassSession("生理学", 3, 3, 4, 5, TeachingType.values[1], "赵老师", "医学实验楼"),
                    ClassSession("免疫学", 3, 4, 6, 7, TeachingType.values[0], "孙老师", "主校区三教"),
                    ClassSession("医学影像学", 3, 5, 3, 4, TeachingType.values[3], "周老师", "临床教学楼")) + nextDay
                val term = "2026-1"
                val termLabel = "2026–2027 学年临床医学专业本科生教学安排第一学期"
                val stamp = Instant.now().epochSecond
                val nextExamDate = now.toLocalDate().plusDays(3)
                val gridExamDate = monday.plusDays(16)
                val nextExam = Exam("MED01", "医学考试", "$nextExamDate (19:00-20:30)", "教学楼", "主校区", "期末考试", "携带学生证", "闭卷")
                val exams = if (nextExamDate == gridExamDate) listOf(nextExam) else
                    listOf(nextExam, nextExam.copy(code = "MED02", name = "医学综合考试", time = "$gridExamDate (19:00-20:30)"))
                val gridExam = exams.last()
                val weekendExam = nextExam.copy(code = "MED04", name = "医学伦理学",
                    time = "${monday.plusWeeks(3).plusDays(6)} (09:00-11:00)")
                val finalExamDate = monday.plusWeeks(8).plusDays(3)
                val finalExam = nextExam.copy(code = "MED03", name = "学期最后一场考试", time = "$finalExamDate (19:00-20:30)")
                runBlocking {
                    store.setSetting(dynamicColorFlag, InstrumentationRegistry.getArguments().getString("reviewBrandColor") != "true")
                    store.setSetting(showNonCurrentWeekCoursesFlag, false)
                    store.setSetting(showTimetableWeekendsFlag, null)
                    database.dao().putTerms(listOf(StoredTerm(term, termLabel, monday.toEpochDay(), 8, stamp)))
                    database.dao().insertVersions(listOf(
                        StoredTimetable("test-old", term, stamp - 60, listOf(focus.copy(location = "实验楼"), later,
                            ClassSession("医学导论", 3, 3, 3, 4)) + stable),
                        StoredTimetable("test-current", term, stamp, listOf(focus, later, conflict, practice, weekend) + stable),
                    ))
                    store.saveGrades("manual", listOf(CourseRecord(kch = "MED01", kcmc = "解剖学", xf = "4", cj = "85", sfxwkc = "1")))
                    store.saveExams(ExamCapture(term, termLabel, exams + weekendExam + finalExam))
                }
                compose.runOnUiThread {
                    ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh()
                }
                waitFor(if (hasRemainingClasses) "讲课" else "明日课程")
                val width = compose.activity.resources.configuration.screenWidthDp
                val dateTitle = compose.onNodeWithText("${now.monthValue}月${now.dayOfMonth}日").getUnclippedBoundsInRoot()
                val weekCaption = compose.onNodeWithText(weekdays[day - 1]).getUnclippedBoundsInRoot()
                val weekBadge = compose.onNodeWithText("第 2 周").getUnclippedBoundsInRoot()
                assertTrue(dateTitle.bottom <= weekCaption.top)
                assertEquals(dateTitle.left.value, weekCaption.left.value, 1f)
                assertTrue(weekCaption.right <= weekBadge.left && weekBadge.top < weekCaption.bottom && weekCaption.top < weekBadge.bottom)
                captureReviewScreen("polish-home")
                compose.onNodeWithTag("首页内容").performScrollToNode(hasContentDescription("查看解剖学课次详情"))
                compose.onNodeWithContentDescription("查看解剖学课次详情").performClick()
                compose.onNodeWithText("教务系统标记为调课").assertIsDisplayed()
                captureReviewScreen("home-class-sheet")
                val handleLabel = compose.activity.getString(androidx.compose.material3.R.string.m3c_bottom_sheet_drag_handle_description)
                val handle = compose.onNodeWithContentDescription(handleLabel)
                handle.performTouchInput { down(center) }
                compose.mainClock.advanceTimeBy(250)
                captureReviewScreen("home-class-sheet-pressed")
                handle.performTouchInput { cancel() }
                handle.performTouchInput { swipeDown(startY = centerY, endY = centerY + 500f) }
                compose.onNodeWithText("教务系统标记为调课").assertDoesNotExist()
                compose.onNodeWithTag("首页内容").performScrollToNode(hasText("最近一场考试"))
                compose.onNodeWithText("最近一场考试").assertIsDisplayed()
                compose.onNodeWithText("总 GPA").assertDoesNotExist()
                compose.onNodeWithContentDescription("课表").performClick()
                waitFor("08:00")
                val weekPager = compose.onNodeWithTag("周课表")
                val screen = compose.onRoot().getUnclippedBoundsInRoot()
                val pagerBounds = weekPager.getUnclippedBoundsInRoot()
                val (leftInset, rightInset) = compose.runOnIdle {
                    val density = compose.activity.resources.displayMetrics.density
                    val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                    (insets?.left ?: 0) / density to (insets?.right ?: 0) / density
                }
                assertEquals(screen.right.value - rightInset, pagerBounds.right.value, 1f)
                if (width < 840) assertEquals(screen.left.value + leftInset, pagerBounds.left.value, 1f)
                else assertTrue(pagerBounds.left.value > screen.left.value + leftInset)
                compose.onNodeWithText("2026秋", substring = true).assertIsDisplayed()
                compose.onNodeWithText("08:00").assertIsDisplayed()
                val currentMonth = monday.plusWeeks(1).monthValue
                val awayMonth = monday.plusWeeks(2).monthValue
                val returnToCurrent = compose.onNodeWithContentDescription("回本周")
                returnToCurrent.assertDoesNotExist()
                val currentHeader = weekHeaderBounds(2, currentMonth)
                val currentClock = hasContentDescription("当前时间 ", substring = true)
                compose.onNode(hasAnyAncestor(hasTestTag("第 2 周课表")) and currentClock).assertExists()
                captureReviewScreen("v3-week-title-current")
                compose.onNodeWithContentDescription("选择教学周，当前第 2 周").performClick()
                compose.onNodeWithText("第 3 周").performClick()
                returnToCurrent.assertIsDisplayed()
                assertSameVerticalBounds(currentHeader, weekHeaderBounds(3, awayMonth))
                val weekThree = hasAnyAncestor(hasTestTag("第 3 周课表"))
                compose.onNode(weekThree and currentClock).assertDoesNotExist()
                compose.onNode(weekThree and hasText("六")).assertIsDisplayed()
                compose.onNode(weekThree and hasText("日")).assertIsDisplayed()
                captureReviewScreen("v3-week-title-away")
                returnToCurrent.performClick()
                returnToCurrent.assertDoesNotExist()
                assertSameVerticalBounds(currentHeader, weekHeaderBounds(2, currentMonth))
                compose.onNodeWithContentDescription("选择教学周，当前第 2 周").performClick()
                compose.onNodeWithText("第 3 周").performClick()
                val switchToFiveDays = "当前 7 天视图，切换为 5 天视图"
                val switchToSevenDays = "当前 5 天视图，切换为 7 天视图"
                compose.onNodeWithContentDescription(switchToFiveDays).performClick()
                waitForViewToggle(switchToSevenDays)
                compose.onNode(weekThree and hasText("六")).assertDoesNotExist()
                compose.onNode(weekThree and hasText("日")).assertDoesNotExist()
                compose.onNodeWithContentDescription("选择教学周，当前第 3 周").performClick()
                compose.onNodeWithText("第 4 周").performClick()
                val weekFour = hasAnyAncestor(hasTestTag("第 4 周课表"))
                val weekendClass = compose.onNode(weekFour and hasContentDescription("${weekend.name}，${weekend.whenText}"))
                compose.onNodeWithContentDescription("$switchToSevenDays，周末有 1 场考试、1 次课").assertIsDisplayed()
                compose.onNode(weekFour and hasText("六")).assertDoesNotExist()
                weekendClass.assertDoesNotExist()
                val weekendHint = compose.onNodeWithText("周末有 1 场考试、1 次课 · 切换 7 天视图")
                weekendHint.assertIsDisplayed()
                captureReviewScreen("weekend-reminder")
                weekendHint.performClick()
                waitForViewToggle(switchToFiveDays)
                weekendHint.assertDoesNotExist()
                weekendClass.assertIsDisplayed()
                compose.onNode(weekFour and hasContentDescription("查看医学伦理学考试详情")).assertIsDisplayed()
                compose.onNodeWithContentDescription("选择教学周，当前第 4 周").performClick()
                compose.onNodeWithText("第 3 周").performClick()
                for (period in 1..12) compose.onNode(
                    weekThree and hasContentDescription("第 $period 节，${periodTime(period)} 至 ${periodTime(period, true)}")).assertIsDisplayed()
                if (width < 840) {
                    val lastPeriod = compose.onNode(weekThree and hasContentDescription("第 12 节，19:50 至 20:30")).getUnclippedBoundsInRoot()
                    val dock = compose.onNodeWithTag("悬浮导航").getUnclippedBoundsInRoot()
                    assertTrue(lastPeriod.bottom < dock.top)
                }
                compose.onNodeWithText("午休").assertDoesNotExist()
                compose.onNodeWithContentDescription("选择教学周，当前第 3 周").performClick()
                val switch = compose.onNodeWithContentDescription("显示非本周课程")
                switch.performClick().assertIsOn()
                compose.waitForIdle()
                captureReviewScreen("v3-week-picker")
                compose.onNodeWithContentDescription("关闭选择教学周").performClick()
                compose.onNode(weekThree and hasContentDescription("非本周，病理学，第 4–6 周")).performClick()
                compose.onNodeWithText("实际开课周次").assertIsDisplayed()
                compose.onNodeWithText("第 4–6 周").assertIsDisplayed()
                compose.copyAndCheck("上课地点", other.location)
                compose.copyAndCheck("任课教师", other.teacher)
                captureReviewScreen("session-copy")
                compose.onNodeWithContentDescription("关闭病理学").performClick()
                compose.onNode(weekThree and hasContentDescription("查看${gridExam.name}考试详情")).performClick()
                compose.onNodeWithText("携带学生证").assertIsDisplayed()
                compose.copyAndCheck("考试时间", gridExam.time)
                compose.copyAndCheck("考试地点", gridExam.location)
                captureReviewScreen("exam-copy")
                compose.onNodeWithContentDescription("查看完整考表").performClick()
                compose.onNodeWithContentDescription("返回").performClick()
                compose.onNodeWithContentDescription("选择教学周，当前第 3 周").assertIsDisplayed()
                captureReviewScreen("v3-week-seven")
                val firstOverlap = practice
                compose.onNodeWithContentDescription("${firstOverlap.name}，${firstOverlap.whenText}，平台调课，2 个课次时间冲突").performClick()
                val sheet = if (width >= 840) firstOverlap.name else "时间冲突课次"
                compose.onNodeWithContentDescription("关闭$sheet").assertIsDisplayed().performClick()
                weekPager.performTouchInput { swipeLeft() }
                compose.onNodeWithContentDescription("选择教学周，当前第 4 周").assertIsDisplayed().performClick()
                compose.onNodeWithText("学期设置").performClick()
                compose.onNodeWithText("本周一").performClick()
                compose.onNodeWithText(monday.plusWeeks(1).toString()).assertIsDisplayed()
                compose.onNodeWithText("下周一").performClick()
                compose.onNodeWithText(monday.plusWeeks(2).toString()).assertIsDisplayed()
                compose.onNodeWithText("上周一").performClick()
                captureReviewScreen("term-presets")
                compose.onNodeWithText(monday.toString()).performClick()
                compose.onNodeWithText("请点选第一教学周的周一（周二至周日不可选）").assertIsDisplayed()
                captureReviewScreen("term-monday")
                compose.onNodeWithText("选择日期").assertIsDisplayed()
                compose.onNodeWithContentDescription("关闭选择第一周的周一").performClick()
                compose.onNodeWithContentDescription("选择教学周，当前第 4 周").performClick()
                compose.onNodeWithText("第 9 周").assertIsDisplayed().performClick()
                compose.onNodeWithContentDescription("查看${finalExam.name}考试详情").assertIsDisplayed()
                captureReviewScreen("v3-week-title-final-exam")
                returnToCurrent.performClick()
                compose.onNodeWithContentDescription("课表更多选项").assertIsDisplayed().performClick()
                compose.onNodeWithText("历史快照与对比").performClick()
                compose.onNodeWithText("当前课表").assertIsDisplayed().performClick()
                val search = compose.onNodeWithText("搜索课程、教师或地点")
                val weeks = hasAnyAncestor(hasTestTag("快照周次筛选"))
                search.performTextReplacement("张老师")
                compose.onNodeWithContentDescription("查看医学实践课次详情").assertIsDisplayed()
                compose.onNodeWithContentDescription("查看医学统计学课次详情").assertDoesNotExist()
                compose.onNode(hasText("第 4 周") and weeks).performScrollTo().performClick()
                compose.onNodeWithText("没有符合条件的课次").assertIsDisplayed()
                search.performTextReplacement("实验教学楼")
                compose.onNodeWithContentDescription("查看病理学课次详情").assertIsDisplayed()
                search.performTextReplacement("组织学")
                compose.onNodeWithContentDescription("查看组织学课次详情").assertIsDisplayed()
                captureReviewScreen("snapshot-search")
                compose.onNodeWithContentDescription("返回").performClick()
                compose.onNodeWithText("对比上一份快照").performClick()
                compose.onNodeWithText("新增 3").assertIsDisplayed()
                compose.onNodeWithText("取消 1").assertIsDisplayed()
                compose.onNodeWithText("调整 1").assertIsDisplayed()
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(before), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun waitFor(label: String) {
        compose.waitUntil(5000) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForViewToggle(description: String) {
        compose.waitUntil(5000) { compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun weekHeaderBounds(week: Int, month: Int): Map<String, DpRect> {
        val page = hasAnyAncestor(hasTestTag("第 $week 周课表"))
        return mapOf(
            "周次标题" to compose.onNodeWithContentDescription("选择教学周，当前第 $week 周"),
            "日期和学期" to compose.onNodeWithText("2026秋", substring = true),
            "顶栏视图切换" to compose.onNodeWithContentDescription("天视图，切换为", substring = true),
            "月份表头" to compose.onNode(page and hasText("${month}月")),
            "星期表头" to compose.onNode(page and hasText("一")),
        ).mapValues { (_, node) -> node.assertIsDisplayed().getUnclippedBoundsInRoot() }
    }

    private fun assertSameVerticalBounds(expected: Map<String, DpRect>, actual: Map<String, DpRect>) {
        for ((label, bounds) in expected) {
            val measured = actual.getValue(label)
            assertEquals("$label 的上边缘", bounds.top.value, measured.top.value, 0.5f)
            assertEquals("$label 的下边缘", bounds.bottom.value, measured.bottom.value, 0.5f)
        }
    }
}
