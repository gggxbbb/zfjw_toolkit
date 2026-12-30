package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeUpdatesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun switchesToNextTermsMondayThenRanksVacationExamsAndFreshDepletion() = withElectricityPrefs { history ->
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        val store = ToolkitStore(database)
        try {
            val backup = runBlocking { store.exportBackup() }
            try {
                val monday = LocalDate.of(2040, 9, 3)
                val sunday = monday.plusDays(6)
                val holiday = monday.plusWeeks(3)
                val now = mutableStateOf(sunday.atTime(8, 39))
                val oldTerm = TimetableCapture("home-summer", "暑期学期", listOf(ClassSession("内科见习", 1, 7, 1, 1)))
                val wednesdayClass = ClassSession("内科学2", 1, 3, 3, 4, location = "四大（西区）")
                val nextTerm = TimetableCapture("home-fall", "秋季学期", listOf(ClassSession("人体解剖学", 1, 1, 1, 2),
                    ClassSession("神经病学", 1, 1, 6, 8), ClassSession("医学实验", 1, 1, 11, 12), wednesdayClass))
                val exam = Exam("E1", "假期补考", "$holiday (13:30-15:00)", "东校区", "", "", "", "")
                var destination: Destination? = null
                runBlocking {
                    database.dao().clearPending()
                    database.dao().clearChanges()
                    store.saveTimetable(oldTerm, monday, 1, null)
                    store.saveTimetable(nextTerm, monday.plusWeeks(1), 1, null)
                    store.saveExams(ExamCapture(nextTerm.term, nextTerm.label, listOf(exam)))
                }
                val model = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
                compose.waitUntil(5_000) { !model.busy }
                compose.runOnUiThread {
                    model.refresh()
                    compose.activity.setContent {
                        ToolkitTheme {
                            CompositionLocalProvider(LocalSnackbar provides remember { SnackbarHostState() }) {
                                model.data?.let { data ->
                                    HomeScreenContent(data, model, now.value, { destination = Destination.SyncProgress }) { destination = it }
                                }
                            }
                        }
                    }
                }
                fun waitForText(text: String) = compose.waitUntil(5_000) {
                    compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
                }
                fun assertFirst(card: HomeCard) {
                    val grid = compose.onNodeWithTag("首页内容")
                    val first = compose.onNodeWithTag("首页卡片-${card.name}").assertIsDisplayed().getUnclippedBoundsInRoot()
                    assertEquals(grid.getUnclippedBoundsInRoot().top.value + 12f, first.top.value, 1f)
                }
                waitForText("正在上课 · 剩余 1 分钟")
                assertFirst(HomeCard.Classes)
                compose.runOnUiThread { now.value = sunday.atTime(8, 40) }
                waitForText("明日课程")
                compose.onNodeWithText("3 个课次").assertIsDisplayed()
                for (label in listOf("上午", "下午", "晚上")) {
                    compose.onNodeWithTag("首页内容").performScrollToNode(hasText(label))
                    compose.onNodeWithText(label).assertIsDisplayed()
                }
                compose.onNodeWithContentDescription("查看医学实验课次详情").performClick()
                compose.onNodeWithContentDescription("关闭医学实验").assertIsDisplayed().performClick()
                compose.onNodeWithTag("首页内容").performScrollToNode(hasText("查看课表"))
                compose.onNodeWithText("查看课表").performClick()
                compose.runOnIdle {
                    assertEquals(Destination.Timetable, destination)
                    assertEquals(nextTerm.term, model.selectedTerm)
                    assertEquals(1, model.selectedWeek)
                }
                val wednesday = sunday.plusDays(3)
                val details = "查看${wednesdayClass.name}课次详情"
                compose.runOnUiThread { now.value = wednesday.minusDays(2).atTime(22, 0) }
                waitForText("明天无课")
                compose.onNodeWithText("下次上课 · ${homeDateTitle(wednesday)}").assertIsDisplayed()
                compose.onNodeWithContentDescription(details).performClick()
                compose.onNodeWithContentDescription("关闭${wednesdayClass.name}").assertIsDisplayed().performClick()
                compose.runOnUiThread { now.value = wednesday.minusDays(1).atTime(22, 0) }
                waitForText("上午")
                fun textBounds(label: String) = compose.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val heading = textBounds("明日课程")
                val badge = textBounds("上午")
                val name = textBounds(wednesdayClass.name)
                val classTime = textBounds(wednesdayClass.timeText)
                val room = textBounds(wednesdayClass.location)
                assertTrue(heading.right <= badge.left && heading.top < badge.bottom && badge.top < heading.bottom)
                assertTrue(heading.bottom <= name.top && name.bottom <= classTime.top && classTime.bottom <= room.top)
                assertTrue(room.bottom <= textBounds("查看课表").top)
                compose.onNodeWithContentDescription(details).performClick()
                compose.onNodeWithContentDescription("关闭${wednesdayClass.name}").assertIsDisplayed().performClick()
                compose.runOnIdle { destination = null }
                compose.onNodeWithText("查看课表").performClick()
                compose.runOnIdle { assertEquals(Destination.Timetable, destination) }

                compose.runOnUiThread { now.value = wednesday.atTime(11, 9) }
                waitForText("正在上课 · 剩余 1 分钟")
                compose.runOnUiThread { now.value = wednesday.atTime(11, 10) }
                compose.onNodeWithTag("首页卡片-${HomeCard.Classes.name}").assertDoesNotExist()
                assertFirst(HomeCard.Exam)
                captureReviewScreen("home-after-last-class")

                val makeup = ClassSession("内科学补课", 1, 5, 6, 7)
                val save = compose.runOnIdle {
                    model.startOnlineSave(CaptureBatch(timetable = nextTerm.copy(sessions = nextTerm.sessions + makeup)),
                        emptyList(), Instant.now().epochSecond + 1)
                }
                runBlocking { save.await() }
                waitForText("我知道了")
                compose.onNodeWithText("我知道了").performClick()
                compose.waitUntil(5_000) { compose.onAllNodes(hasText("我知道了")).fetchSemanticsNodes().isEmpty() }
                waitForText("明天无课")
                assertFirst(HomeCard.Classes)
                compose.onNodeWithText("下次上课 · ${homeDateTitle(wednesday.plusDays(2))}").assertIsDisplayed()
                compose.onNodeWithContentDescription("查看${makeup.name}课次详情").assertIsDisplayed()
                captureReviewScreen("home-makeup")
                compose.runOnUiThread { now.value = wednesday.plusDays(2).atTime(15, 30) }
                compose.onNodeWithTag("首页卡片-${HomeCard.Classes.name}").assertDoesNotExist()
                assertFirst(HomeCard.Exam)

                compose.runOnUiThread { now.value = holiday.atTime(13, 30) }
                waitForText("进行中")
                assertFirst(HomeCard.Exam)
                compose.onNodeWithTag("首页内容").performScrollToNode(hasText("本学期课程已结束"))
                compose.onNodeWithText("本学期课程已结束").assertIsDisplayed()
                compose.onNodeWithTag("首页内容").performScrollToIndex(0)
                val meter = DormMeter("202302010410", "1000058", "西校区宿舍", "51101")
                history.saveAccount(DormAccount(meter.school, meter.account))
                history.setAutoRefreshPolicy(DormAutoRefreshPolicy.ManualOnly)
                val collected = now.value
                val time = collected.atZone(campusZone).toInstant().toEpochMilli()
                val recorded = collected.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                history.record(meter, ElectricityReading(time, 0.0), details = DormPageDetails(meter.type, 0.0,
                    null, recorded, "一般送电", emptyList(), emptyList()))
                waitForText("电量已耗尽")
                assertFirst(HomeCard.Electricity)
                compose.runOnUiThread { now.value = holiday.plusDays(2).atStartOfDay() }
                waitForText("本学期课程已结束")
                assertFirst(HomeCard.Classes)
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun keepsUpdatesUntilAcknowledgedAndPreservesNewlySyncedChanges() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        val store = ToolkitStore(database)
        try {
            val backup = runBlocking { store.exportBackup() }
            try {
                val date = LocalDate.now(campusZone).plusDays(1)
                val exam = Exam("A1", "临床技能考核", "$date (08:00-09:30)", "一教", "主校区", "期末", "", "")
                val exams = ExamCapture("home-updates", "当前学期", listOf(exam))
                val initialGrade = CourseRecord(kch = "A2", kcmc = "临床药理学", cj = "80", xf = "2", sfxwkc = "1")
                val otherGrade = initialGrade.copy(kch = "A3", kcmc = "医学影像学", cj = "75")
                val now = Instant.now().epochSecond
                val changed = CaptureBatch(grades = listOf(initialGrade.copy(cj = "90"), otherGrade.copy(cj = "85")),
                    exams = exams.copy(exams = listOf(exam.copy(venue = "三教"))))
                runBlocking {
                    store.applyOnlineCapture(CaptureBatch(grades = listOf(initialGrade, otherGrade), exams = exams), now)
                    database.dao().clearChanges()
                    store.applyOnlineCapture(changed, now + 1)
                }
                compose.runOnUiThread { ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh() }
                val examDetails = "查看${exam.name}考试详情"
                compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(examDetails)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription(examDetails).assertIsDisplayed()
                compose.onNode(hasText("考场 一教 → 三教") and hasAnyAncestor(hasTestTag("首页卡片-Exam"))).assertIsDisplayed()
                compose.onNodeWithContentDescription(examDetails).performClick()
                compose.onNodeWithContentDescription("关闭${exam.name}").assertIsDisplayed()
                fun remaining() = runBlocking { store.load().unreadChanges }
                val originalIds = remaining().map(AcademicChange::id).toSet()
                assertEquals(setOf(exam.name, initialGrade.name, otherGrade.name), remaining().map(AcademicChange::title).toSet())
                compose.onNodeWithContentDescription("关闭${exam.name}").performClick()
                compose.onNodeWithTag("首页内容").performScrollToNode(hasText(initialGrade.name))
                compose.onAllNodes(hasText("本次同步总 GPA", substring = true), useUnmergedTree = true).assertCountEquals(1)
                compose.onAllNodes(hasText("本次同步学位 GPA", substring = true), useUnmergedTree = true).assertCountEquals(1)
                compose.onNodeWithText("成绩 80 → 90").assertIsDisplayed().performClick()
                compose.onNodeWithContentDescription("关闭${initialGrade.name}").assertIsDisplayed()
                compose.onNodeWithContentDescription("关闭${initialGrade.name}").performClick()
                runBlocking { store.applyOnlineCapture(changed, now + 2) }
                assertEquals(originalIds, remaining().map(AcademicChange::id).toSet())
                compose.runOnUiThread { ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh() }
                val home = compose.onNodeWithTag("首页内容")
                val acknowledge = compose.onNodeWithText("我知道了")
                home.performScrollToKey(HomeCard.Updates.name)
                val scroll = home.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                val before = compose.runOnIdle { scroll.value() }
                if (before > 0f) {
                    home.performTouchInput { swipeDown(startY = height * 0.25f, endY = height * 0.45f, durationMillis = 500) }
                    assertTrue(compose.runOnIdle { scroll.value() } < before)
                    compose.onNodeWithText("教务数据同步").assertDoesNotExist()
                }
                home.performScrollToKey(HomeCard.Updates.name)
                home.performScrollToNode(hasText("我知道了"))
                acknowledge.assertIsDisplayed()
                captureReviewScreen("home-updates-acknowledgment")
                runBlocking {
                    store.applyOnlineCapture(changed.copy(grades = listOf(initialGrade.copy(cj = "95"), otherGrade.copy(cj = "85"))), now + 3)
                }
                val newlySynced = remaining().single { it.id !in originalIds }
                acknowledge.performClick()
                compose.waitUntil(5_000) { remaining().map(AcademicChange::id) == listOf(newlySynced.id) }
                home.performScrollToNode(hasText("我知道了"))
                compose.onNodeWithText("成绩 90 → 95").assertIsDisplayed()
                acknowledge.performClick()
                compose.waitUntil(5_000) { remaining().isEmpty() }
                compose.waitUntil(5_000) { compose.onAllNodes(hasText("教务更新")).fetchSemanticsNodes().isEmpty() }
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    private fun openHistory() {
        compose.onNodeWithContentDescription("查看教务数据同步").performClick()
        compose.onNodeWithText("查看历史更新记录").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("历史教务更新")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun opensEveryModuleFromHistoryAndPreservesUnreadChanges() {
        val database = ToolkitDatabase.open(compose.activity)
        try {
            val store = ToolkitStore(database)
            val backup = runBlocking { store.exportBackup() }
            try {
                val date = LocalDate.now(campusZone).plusDays(1)
                val term = TimetableCapture("history-links", "秋季学期", listOf(ClassSession("内科学", 1, 1, 1, 2)))
                val added = ClassSession("组织学", 5, 3, 5, 6)
                val exam = Exam("EX01", "临床考核", "$date (08:00-09:30)", "一教", "主校区", "期末", "", "")
                val grade = CourseRecord(kch = "MED02", kcmc = "医学英语", cj = "75", xf = "2")
                val course = PlannedCourse("MED03", "医学统计学", 4.0, "2025", "1", "是")
                val plan = TeachingPlan("临床医学", 8.0, listOf(course))
                val exams = ExamCapture(term.term, term.label, listOf(exam))
                val at = Instant.now().epochSecond
                val unread = runBlocking {
                    store.applyOnlineCapture(CaptureBatch(listOf(grade), plan = plan, timetable = term, exams = exams), at)
                    store.configurePendingTerm(term.term, date.with(java.time.DayOfWeek.MONDAY), 8)
                    database.dao().clearChanges()
                    store.applyOnlineCapture(CaptureBatch(
                        grades = listOf(grade.copy(cj = "85")),
                        plan = plan.copy(courses = listOf(course.copy(credits = 3.0))),
                        timetable = term.copy(sessions = term.sessions + added),
                        exams = exams.copy(exams = listOf(exam.copy(venue = "三教"))),
                    ), at + 1)
                    store.load().unreadChanges
                }
                assertEquals(4, unread.size)
                val model = compose.runOnIdle { ViewModelProvider(compose.activity)[ToolkitModel::class.java].also { it.refresh() } }
                compose.waitUntil(5_000) { compose.runOnIdle { model.data?.unreadChanges?.size == 4 } }
                fun navigate(kind: CaptureKind, name: String, tag: String) {
                    openHistory()
                    compose.onNode(hasText(kind.label) and hasAnyAncestor(hasTestTag("历史更新筛选"))).performClick()
                    compose.onNode(hasText(name) and hasText("未读") and hasAnyAncestor(hasTestTag("历史教务更新"))).performClick()
                    compose.onNodeWithText("前往查看").performClick()
                    compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag(tag).assertIsDisplayed()
                    compose.onNodeWithTag("历史教务更新").assertDoesNotExist()
                }
                navigate(CaptureKind.Timetable, added.name, "第 5 周课表")
                compose.onNodeWithContentDescription("选择教学周，当前第 5 周").assertIsDisplayed()
                navigate(CaptureKind.Exams, exam.name, "考表内容")
                compose.onNodeWithContentDescription("返回").performClick()
                navigate(CaptureKind.Grades, grade.name, "成绩内容")
                compose.onNodeWithContentDescription("首页").performClick()
                navigate(CaptureKind.Plan, course.name, "成绩内容")
                assertEquals(unread.map(AcademicChange::id), runBlocking { store.load().unreadChanges.map(AcademicChange::id) })
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun marksDisplayedUpdatesAndOpensChangedAndCancelledWeeksFromHistory() {
        val database = ToolkitDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val store = ToolkitStore(database)
            val backup = runBlocking { store.exportBackup() }
            try {
                val date = LocalDate.now(campusZone).plusDays(1)
                val exam = Exam("U1", "综合考核", "$date (08:00-09:30)", "一教", "主校区", "期末", "", "")
                val moved = ClassSession("生物化学", 1, 1, 1, 2)
                val cancelled = ClassSession("临床技能", 3, 2, 3, 4)
                val added = ClassSession("组织胚胎学", 5, 3, 5, 6)
                val term = TimetableCapture("updates-week", "秋季学期", listOf(moved, cancelled))
                val exams = ExamCapture(term.term, term.label, listOf(exam))
                val grades = listOf("医学英语", "医学统计").map { CourseRecord(kch = it, kcmc = it, cj = "75", xf = "2") }
                val time = Instant.now().epochSecond
                val changed = CaptureBatch(grades = grades.map { it.copy(cj = "85") },
                    exams = exams.copy(exams = listOf(exam.copy(venue = "三教"))),
                    timetable = term.copy(sessions = listOf(moved.copy(week = 4), added)))
                runBlocking {
                    store.applyOnlineCapture(CaptureBatch(grades = grades, exams = exams, timetable = term), time)
                    store.configurePendingTerm(term.term, date.with(java.time.DayOfWeek.MONDAY), 8)
                    database.dao().clearChanges()
                    store.applyOnlineCapture(changed, time + 1)
                }
                fun unread() = runBlocking { store.load().unreadChanges }
                fun allUpdates(count: Int) {
                    val label = "查看全部 $count 项更新"
                    compose.onNodeWithTag("首页内容").performScrollToKey(HomeCard.Updates.name)
                    compose.onNodeWithText(label).assertIsDisplayed().performClick()
                    compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("全部教务更新")).fetchSemanticsNodes().isNotEmpty() }
                }
                fun checkWeek(week: Int) {
                    compose.onNodeWithText("前往查看").performClick()
                    val title = "选择教学周，当前第 $week 周"
                    compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(title)).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithContentDescription(title).assertIsDisplayed()
                    compose.runOnIdle {
                        val model = ViewModelProvider(compose.activity)[ToolkitModel::class.java]
                        assertEquals(term.term, model.selectedTerm)
                        assertEquals(week, model.selectedWeek)
                    }
                }
                compose.runOnUiThread { ViewModelProvider(compose.activity)[ToolkitModel::class.java].refresh() }
                val examDetails = "查看${exam.name}考试详情"
                compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(examDetails)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription(examDetails).performClick()
                compose.onNodeWithText("标为已读").performScrollTo().performClick()
                compose.waitUntil(5_000) { unread().size == 5 }
                allUpdates(5)
                compose.onNodeWithTag("全部教务更新").performScrollToNode(hasText(moved.name))
                compose.onNode(hasText(moved.name) and hasAnyAncestor(hasTestTag("全部教务更新"))).performClick()
                checkWeek(4)
                openHistory()
                fun history() = compose.onNodeWithTag("历史教务更新")
                val inHistory = hasAnyAncestor(hasTestTag("历史教务更新"))
                val inFilters = hasAnyAncestor(hasTestTag("历史更新筛选"))
                compose.onNode(hasText("考表") and inFilters).performClick()
                history().performScrollToNode(hasText(exam.name))
                compose.onNode(hasText(exam.name) and hasText("已读") and inHistory).assertIsDisplayed().performClick()
                compose.onNodeWithText("标为已读").assertDoesNotExist()
                compose.onNodeWithContentDescription("关闭${exam.name}").performClick()
                compose.onNode(hasText("课表") and inFilters).performClick()
                compose.onNode(hasText(exam.name) and inHistory).assertDoesNotExist()
                captureReviewScreen("history-timetable")
                history().performScrollToNode(hasText(cancelled.name))
                compose.onNode(hasText(cancelled.name) and hasText("未读") and inHistory).performClick()
                checkWeek(3)
                openHistory()
                history().performScrollToNode(hasText(added.name))
                compose.onNode(hasText(added.name) and inHistory).performClick()
                compose.onNodeWithText("标为已读").performClick()
                compose.waitUntil(5_000) { unread().size == 4 }
                compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("历史教务更新")).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("关闭历史更新记录").performClick()
                compose.onNodeWithContentDescription("关闭教务数据同步").performClick()
                compose.onNodeWithContentDescription("首页").performClick()
                allUpdates(4)
                runBlocking { store.applyOnlineCapture(CaptureBatch(grades = changed.grades!!.map { it.copy(cj = "90") }), time + 2) }
                compose.onNodeWithText("全部标为已读").performClick()
                compose.waitUntil(5_000) { unread().size == 2 }
                assertTrue(unread().all { it.capturedAt == time + 2 })
            } finally {
                runBlocking { store.restoreBackup(store.previewBackup(backup), replace = true) }
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun showsAndDismissesHomeAppUpdateCardAndPersistsAutoCheckSetting() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val updateStore = ReleaseUpdateStore(context)
        val previous = updateStore.storage.all
        try {
            updateStore.clearAll()
            updateStore.setAutoCheckEnabled(true)
            updateStore.recordSuccess(ReleaseUpdate.Available("v99.0.0"), System.currentTimeMillis())
            compose.waitUntil(5_000) { compose.onAllNodes(hasText("发现新版本")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("首页内容").performScrollToNode(hasText("发现新版本"))
            compose.onNodeWithText("${BuildConfig.VERSION_NAME} → 99.0.0").assertIsDisplayed()
            compose.onNodeWithText("查看更新").assertIsDisplayed()
            compose.onNodeWithText("忽略此版本").assertIsDisplayed()
            captureReviewScreen("home-app-update")
            compose.onNodeWithText("忽略此版本").performClick()
            compose.onNodeWithText("发现新版本").assertDoesNotExist()

            compose.onNodeWithContentDescription("设置").performClick()
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("设置内容")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("设置内容").performScrollToNode(hasText("自动检查更新"))
            val autoSwitch = compose.onNodeWithContentDescription("自动检查更新")
            autoSwitch.performClick()
            compose.waitUntil(5_000) { !updateStore.autoCheckEnabled }
        } finally {
            val editor = updateStore.storage.edit().clear()
            for ((key, value) in previous) {
                when (value) {
                    is String -> editor.putString(key, value)
                    is Long -> editor.putLong(key, value)
                    is Int -> editor.putInt(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                }
            }
            editor.commit()
        }
    }
}
