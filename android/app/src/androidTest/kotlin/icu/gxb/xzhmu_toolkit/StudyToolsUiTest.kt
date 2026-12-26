package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import java.time.Instant
import java.time.LocalDate

class StudyToolsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[ToolkitModel::class.java]
    private val term = "2026/3"
    private val title = "2026-2027 学年第一学期"
    private val monday = LocalDate.now(campusZone).monday()
    private lateinit var db: ToolkitDatabase
    private lateinit var store: ToolkitStore
    private var backup: BackupDocument? = null

    @Before fun prepare() {
        db = ToolkitDatabase.open(compose.activity)
        store = ToolkitStore(db)
        compose.waitUntil(12_000) { compose.onAllNodesWithContentDescription("成绩").fetchSemanticsNodes().isNotEmpty() }
        val initial = runBlocking { store.load() }
        assumeTrue(initial.rawGrades.isEmpty() && initial.terms.isEmpty() && initial.exams.isEmpty() && initial.rawPlan == null)
        fun exam(code: String, name: String, days: Long, time: String, room: String) =
            Exam(code, name, "${monday.plusDays(days)}($time)", room, "主校区", "期末考试", "携带学生证", "闭卷")
        val exams = listOf(
            exam("301", "药理学", -3, "09:00-11:00", "教学楼 101"),
            exam("302", "内科学", 7, "09:00-11:00", "博学楼 302"),
            exam("303", "外科学", 7, "14:00-16:00", "博学楼 203"),
            exam("304", "儿科学", 9, "10:00-11:30", "教学楼 201"),
            exam("305", "医学统计学", 14, "09:00-10:30", "图书馆 101"),
        )
        val sessions = listOf(
            ClassSession("药理学", 1, 1, 1, 2),
            ClassSession("医学影像学", 1, 2, 3, 4),
            ClassSession("内科学", 2, 2, 1, 2, teacher = "张老师", location = "教学楼 101"),
            ClassSession("外科学", 2, 3, 3, 4, location = "实验楼 202"),
            ClassSession("内科学", 3, 2, 3, 4, teacher = "张老师", location = "教学楼 301"),
            ClassSession("儿科学", 3, 4, 6, 7, TeachingType.values.single { it.label == "见习" },
                "王老师", "徐医附院 · 儿科门诊", group = "第二组"),
            ClassSession("医学统计学", 3, 1, 8, 9, location = "计算机中心"),
        )
        val plan = TeachingPlan("临床医学", 24.0, listOf(
            PlannedCourse("101", "人体解剖学", 3.0, "2026", "1", "是", "必修"),
            PlannedCourse("201", "体育1", 1.0, "2026", "1", "否", "必修"),
            PlannedCourse("302", "内科学", 5.0, "2026", "1", "是", "必修"),
            PlannedCourse("305", "医学统计学", 2.0, "2026", "1", "否", "限选"),
        ))
        runBlocking {
            backup = store.exportBackup()
            store.saveGrades("manual", listOf(
                CourseRecord(kch = "101", kcmc = "人体解剖学", xf = "3", cj = "88", sfxwkc = "是",
                    xnm = "2026", xqm = "3", xnmmc = "2026-2027", xqmmc = "1", kcxzmc = "必修"),
                CourseRecord(kch = "202", kcmc = "体育1（羽毛球）", xf = "1", cj = "免修",
                    xnm = "2026", xqm = "3", xnmmc = "2026-2027", xqmmc = "1", kcxzmc = "必修"),
            ))
            store.setSetting(teachingPlanKey, plan.toJson())
            store.applyOnlineCapture(CaptureBatch(timetable = TimetableCapture(term, title, sessions),
                exams = ExamCapture(term, title, exams)), Instant.now().epochSecond)
            store.configurePendingTerm(term, monday.minusWeeks(1), 6)
        }
        compose.runOnUiThread {
            model.selectTimetableWeek(term, 2)
            model.refresh()
        }
        compose.waitForIdle()
    }

    @After fun restore() {
        if (!::db.isInitialized) return
        try {
            backup?.let { runBlocking { store.restoreBackup(store.previewBackup(it), true) } }
        } finally {
            db.close()
        }
    }

    private fun text(label: String): SemanticsNodeInteraction {
        compose.waitUntil(8_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNodeWithText(label)
    }

    private fun button(label: String): SemanticsNodeInteraction {
        compose.waitUntil(8_000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNodeWithContentDescription(label)
    }

    private fun scroll(tag: String, label: String): SemanticsNodeInteraction {
        compose.onNodeWithTag(tag).performScrollToNode(hasText(label))
        return text(label).performScrollTo().assertIsDisplayed()
    }

    private fun openTools(label: String) {
        compose.onNodeWithTag("成绩内容").performScrollToKey("academic-tools")
        text(label).assertIsDisplayed().performClick()
    }

    private fun timetableAction(label: String) {
        button("课表更多选项").performClick()
        text(label).performScrollTo().assertIsDisplayed().performClick()
    }

    private fun shot(label: String) {
        compose.waitForIdle()
        captureReviewScreen("study-$label")
    }

    @Test fun previewsCoursesAndScrubsTeachingWeeksWithoutOpeningDetails() {
        button("课表").performClick()
        val title = button("选择教学周，当前第 2 周")
        val course = compose.onNode(hasContentDescription("内科学，第 2 周", substring = true))
        val next = compose.onNode(hasContentDescription("外科学，第 2 周", substring = true))
        val distance = next.fetchSemanticsNode().boundsInRoot.center - course.fetchSemanticsNode().boundsInRoot.center
        val preview = hasAnyAncestor(hasTestTag("课表长按预览"))
        course.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(700)
        compose.onNode(preview and hasText("教学楼 101")).assertIsDisplayed()
        compose.onNode(preview and hasText("张老师")).assertIsDisplayed()
        shot("course-preview")
        course.performTouchInput { moveBy(Offset(distance.x, 0f)) }
        compose.onNodeWithTag("课表长按预览").assertDoesNotExist()
        course.performTouchInput { moveBy(Offset(0f, distance.y)) }
        compose.onNode(preview and hasText("实验楼 202")).assertIsDisplayed()
        shot("course-preview-moved")
        course.performTouchInput { up() }
        compose.onNodeWithTag("课表长按预览").assertDoesNotExist()
        compose.onNodeWithText("上课地点").assertDoesNotExist()
        title.assertIsDisplayed()
        course.performTouchInput { click() }
        text("上课地点").assertIsDisplayed()
        button("关闭内科学").performClick()

        title.performTouchInput {
            down(center)
            moveBy(Offset(48.dp.toPx(), 0f))
        }
        compose.onNodeWithText("第 4 周", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("第 2 周课表").assertIsDisplayed()
        shot("week-drag")
        title.performTouchInput { cancel() }
        compose.onNodeWithText("第 2 周", useUnmergedTree = true).assertIsDisplayed()
        title.performTouchInput {
            down(center)
            moveBy(Offset(24.dp.toPx(), 0f))
            up()
        }
        button("选择教学周，当前第 3 周").assertIsDisplayed()
        compose.onNodeWithTag("第 3 周课表").assertIsDisplayed()
        button("回本周").performClick()
        title.assertIsDisplayed()
        compose.onNodeWithTag("周课表").performTouchInput { swipeLeft() }
        button("选择教学周，当前第 3 周").assertIsDisplayed()
    }

    @Test fun scrubsExamDaysAndRestoresTheSelectedDateOnCancel() {
        button("课表").performClick()
        timetableAction("查看完整考表")
        scroll("考表内容", "考试周").performClick()
        val first = button("${monday.plusDays(7).dayTitle}，2 场考试").assertIsSelected()
        val third = button("${monday.plusDays(9).dayTitle}，1 场考试")
        val last = button("${monday.plusDays(13).dayTitle}，0 场考试")
        val origin = first.fetchSemanticsNode().boundsInRoot.center
        val toThird = third.fetchSemanticsNode().boundsInRoot.center - origin
        val toLast = last.fetchSemanticsNode().boundsInRoot.center - origin
        first.performTouchInput {
            down(center)
            moveBy(toThird)
        }
        third.assertIsSelected()
        text("儿科学").assertExists()
        shot("exam-drag")
        first.performTouchInput { moveTo(center + toLast) }
        last.assertIsSelected()
        text("可复习 14 小时").assertExists()
        first.performTouchInput { cancel() }
        first.assertIsSelected()
        text("距上一场结束 3 小时").assertExists()
        first.performTouchInput { swipe(center, center + toThird, 350) }
        third.assertIsSelected()
        text("10:00–11:30").assertExists()
        last.performTouchInput { click() }.assertIsSelected()
        scroll("考试周内容", "可复习 14 小时")
    }

    @Test fun slidesGradeScopeAndCrossesTheGpaTarget() {
        button("成绩").performClick()
        val all = text("全部课程").assertIsSelected()
        val degree = button("仅看学位课")
        val from = all.fetchSemanticsNode().boundsInRoot
        val to = degree.fetchSemanticsNode().boundsInRoot
        val distance = to.center - from.center
        all.performTouchInput {
            down(center)
            moveBy(distance * 0.6f)
        }
        all.assertIsSelected()
        val indicator = compose.onNodeWithTag("成绩筛选背景").fetchSemanticsNode().boundsInRoot
        assertEquals(from.center.x + distance.x * 0.6f, indicator.center.x, 2f)
        assertEquals(from.width + (to.width - from.width) * 0.6f, indicator.width, 2f)
        shot("scope-drag")
        all.performTouchInput { cancel() }
        all.assertIsSelected()
        all.performTouchInput { swipe(center, center + distance, 300) }
        degree.assertIsSelected()
        shot("scope-degree")
        all.performTouchInput { click() }.assertIsSelected()
        button("展开目标预测").performClick()
        val label = "假设剩余课程平均 GPA"
        // 让预测结果与预设按钮一起滚动到底部导航上方。
        scroll("成绩内容", "学分核对")
        val slider = button(label).performScrollTo()
        fun estimate() = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        slider.performTouchInput { swipe(center, Offset(width * 0.2f, centerY), 350) }
        shot("gpa-below")
        assertTrue("滑杆应在目标左侧，当前为 ${estimate()}", estimate() < 2.5f)
        compose.onNodeWithContentDescription("预计达到目标").assertDoesNotExist()
        slider.performTouchInput { swipe(Offset(width * 0.2f, centerY), Offset(width * 0.85f, centerY), 500) }
        shot("gpa-above")
        assertTrue("滑杆应在目标右侧，当前为 ${estimate()}", estimate() > 3.5f)
        button("预计达到目标").assertExists()
        button("$label 2.5").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("预计达到目标").assertDoesNotExist()
        button("$label 3.5").performClick().assertIsSelected()
        button("预计达到目标").assertExists()
    }

    @Test fun animatesSemesterRowsTogetherWithTheHeader() {
        button("成绩").performClick()
        val semester = "2026-2027 第1学期"
        compose.onNodeWithTag("成绩内容").performScrollToKey("semester-$semester")
        val header = button("收起$semester").performScrollTo()
        val record = button("查看人体解剖学成绩详情").assertIsDisplayed()
        val clock = compose.mainClock
        clock.autoAdvance = false
        try {
            header.performClick()
            clock.advanceTimeBy(100)
            compose.onNodeWithContentDescription("展开$semester").assertIsDisplayed()
            if (android.os.Build.VERSION.SDK_INT >= 26 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                record.assertIsDisplayed()
                shot("semester-closing")
            }
        } finally {
            clock.autoAdvance = true
        }
        record.assertDoesNotExist()
        button("展开$semester").performClick()
        record.performScrollTo().assertIsDisplayed()
    }

    @Test fun expandsPendingPlanAndCountsPolicyOnlyOnceBeforeAndAfterTheFinalGrade() {
        val initial = runBlocking { store.load() }
        val plan = checkNotNull(initial.plan)
        val policy = PlannedCourse("PJ13090312", "形势与政策", 2.0, "2025-2026", "2", "否", "必修")
        val stages = (1..5).map { index ->
            policy.copy(code = "${policy.code}-$index", name = "${policy.name}$index", credits = 0.0,
                suggestedYear = (2023 + (index - 1) / 2).toString(), suggestedTerm = (2 - index % 2).toString())
        }
        val theory = PlannedCourse("301", "毛泽东思想和中国特色社会主义理论体系概论", 3.0, "2026", "1", "否", "必修")
        val updated = plan.copy(courses = stages + policy + theory + plan.courses)
        runBlocking { store.setSetting(teachingPlanKey, updated.toJson()) }
        compose.runOnUiThread { model.refresh() }
        compose.waitUntil(8_000) { model.data?.plan?.courses == updated.courses }
        button("成绩").performClick()
        val list = compose.onNodeWithTag("成绩内容")
        list.performScrollToKey("planned")
        button("展开待修培养方案").performClick()
        list.performScrollToKey("planned")
        shot("pending-plan")
        button("收起待修培养方案").assert(hasText("4 门 · 12.0 学分"))
        val inside = hasAnyAncestor(hasTestTag("待修培养方案列表"))
        compose.onNode(inside and hasText(policy.name)).assert(hasText("2.0 学分")).assertIsDisplayed()
        compose.onNode(inside and hasText(theory.name)).assert(hasText("3.0 学分")).performScrollTo().assertIsDisplayed()
        for (stage in stages) compose.onNodeWithText(stage.name).assertDoesNotExist()

        val result = CourseRecord(kch = policy.code, kcmc = policy.name, xf = "2", cj = "合格",
            xnm = "2025", xqm = "12", xnmmc = "2025-2026", xqmmc = "2")
        runBlocking { store.saveGrades("manual", initial.rawGrades + result) }
        compose.runOnUiThread { model.refresh() }
        compose.waitUntil(8_000) { model.data?.grades?.contains(result) == true }
        list.performScrollToKey("planned")
        button("收起待修培养方案").assert(hasText("3 门 · 10.0 学分"))
        compose.onNode(inside and hasText(policy.name, substring = true)).assertDoesNotExist()
        shot("pending-after-grade")
        button("收起待修培养方案").performClick()
        compose.onNodeWithText(theory.name).assertDoesNotExist()
        button("展开待修培养方案").assertIsDisplayed()

        button("搜索课程").performClick()
        val search = text("搜索课程名称或编号")
        search.performTextInput(stages.last().code)
        search.performImeAction()
        val detail = "查看${policy.name}成绩详情"
        list.performScrollToNode(hasContentDescription(detail))
        button(detail).assertIsDisplayed()
        compose.onNodeWithTag("待修培养方案列表").assertDoesNotExist()
        shot("policy-search")
        openTools("学分核对")
        text("核对 2 门必修课").performScrollTo().performClick()
        text(theory.name).assertIsDisplayed()
        text("内科学").assertIsDisplayed()
        for (stage in stages) compose.onNodeWithText(stage.name).assertDoesNotExist()
        shot("policy-requirements")
        button("关闭必修课核对").performClick()
        scroll("学分核对内容", policy.name)
        shot("policy-audit")
    }

    @Test fun scrollsToTheLastPendingSemesterAndCollapsesTheWholePlan() {
        val semesters = listOf(
            listOf("生物化学", "组织学与胚胎学", "医学免疫学", "生理学", "医学遗传学"),
            listOf("药理学", "病理生理学", "病理学", "诊断学", "医学统计学"),
            listOf("内科学", "外科学", "妇产科学", "儿科学", "医学影像学"),
            listOf("神经病学", "传染病学", "眼科学", "耳鼻咽喉科学", "临床实习"),
        )
        val courses = semesters.flatMapIndexed { index, names ->
            names.map { name -> PlannedCourse("", name, 2.0, (2026 + index / 2).toString(),
                (index % 2 + 1).toString(), "否") }
        }
        runBlocking { store.setSetting(teachingPlanKey, TeachingPlan("临床医学", 40.0, courses).toJson()) }
        compose.runOnUiThread { model.refresh() }
        compose.waitUntil(8_000) { model.data?.plan?.courses == courses }
        button("成绩").performClick()
        val list = compose.onNodeWithTag("成绩内容")
        list.performScrollToKey("planned")
        button("展开待修培养方案").assert(hasText("20 门 · 40.0 学分")).performClick()
        list.performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }
        scroll("成绩内容", "人体解剖学")
        val last = text("临床实习").assertIsDisplayed()
        compose.onAllNodesWithTag("悬浮导航").fetchSemanticsNodes().singleOrNull()?.let { dock ->
            assertTrue(last.fetchSemanticsNode().boundsInRoot.bottom <= dock.boundsInRoot.top)
        }
        shot("pending-last-term")
        list.performScrollToKey("planned")
        button("收起待修培养方案").performClick()
        compose.onNodeWithText("生物化学").assertDoesNotExist()
        compose.onNodeWithText("临床实习").assertDoesNotExist()
        button("展开待修培养方案").assertIsDisplayed()
    }

    @Test fun reconcilesCreditsCalculatesScoreAndListsUnpostedCourses() {
        button("成绩").performClick()
        scroll("成绩内容", "已获 / 计划列出")
        text("4.0 / 11.0 学分").assertIsDisplayed()
        button("教学计划管理").performScrollTo().performClick()
        text("编辑计划信息").performClick()
        text("毕业学分").performScrollTo().performTextReplacement("24")
        text("保存").performClick()
        compose.waitUntil(5_000) { runBlocking { store.load().planOverrides.graduationCredits == 24.0 } }
        button("返回").performClick()
        scroll("成绩内容", "已获 / 毕业要求")
        text("4.0 / 24.0 学分").assertIsDisplayed()
        scroll("成绩内容", "含免修 1.0 · 学位 3.0")
        openTools("学分核对")
        text("已获学分").assertIsDisplayed()
        text("含免修 1.0 学分").assertIsDisplayed()
        button("设置学分要求").performClick()
        text("毕业总学分").performScrollTo().performTextReplacement("180")
        text("公选最低学分").performScrollTo().performTextReplacement("8")
        text("保存").performClick()
        compose.waitUntil(8_000) { compose.onAllNodesWithText("距总学分要求", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(8.0, runBlocking { store.load().creditRequirements.getValue(CreditGroup.Public) }, 0.0)
        shot("credits")
        text("核对 1 门必修课").performScrollTo().performClick()
        text("内科学").assertIsDisplayed()
        text("未修").assertIsDisplayed()
        shot("requirements")
        button("关闭必修课核对").performClick()
        scroll("学分核对内容", "成绩课程 · 体育1（羽毛球）")
        text("体育1").assertIsDisplayed()
        shot("courses")
        button("返回").performClick()
        openTools("成绩反推")
        text("平时分").performTextReplacement("80")
        text("47 分").assertIsDisplayed()
        text("平时 50%").performClick()
        text("40 分").assertIsDisplayed()
        shot("score")
        button("返回").performClick()
        openTools("待出分")
        text("待出分 2 门").assertIsDisplayed()
        text("药理学").assertIsDisplayed()
        scroll("待出分内容", "医学影像学")
        shot("awaiting")
    }

    @Test fun opensAnAutomaticallyDatedSemesterAndKeepsItsSettingsEditable() {
        val spring = TimetableCapture("2026/12", "2026-2027学年第2学期", listOf(ClassSession("病理学", 1, 1, 1, 2)))
        val lookup = CalendarLookup(spring.term, setOf(term), emptyList())
        lookup.accept(null)
        lookup.accept(jsonObject("year" to "2026-2027", "semester" to "2", "week" to "第1周2027-02-22/2027-02-28"))
        val operation = compose.runOnIdle {
            model.startOnlineSave(CaptureBatch(timetable = spring, calendars = lookup.results()), emptyList())
        }
        runBlocking { operation.await() }
        button("课表").performClick()
        compose.onNodeWithText("待设置学期").assertDoesNotExist()
        button("选择教学周，当前第 2 周").performClick()
        text("切换学期").performScrollTo().performClick()
        text(spring.label).performScrollTo().performClick()
        compose.waitUntil(8_000) { compose.runOnIdle { model.selectedTerm == spring.term } }
        val saved = runBlocking { store.load().terms.single { it.id == spring.term } }
        assertEquals(20, saved.configuredWeeks)
        val week = saved.weekAt(LocalDate.now(campusZone)).coerceIn(1, saved.weeks)
        if (week != 1) {
            button("选择教学周，当前第 $week 周").performClick()
            button("第 1 周").performScrollTo().performClick()
        }
        button("病理学，${spring.sessions.single().whenText}").assertIsDisplayed()
        shot("auto-term")
        button("选择教学周，当前第 1 周").performClick()
        text("学期设置").performScrollTo().performClick()
        text("2027-02-22").assertIsDisplayed()
        compose.onNodeWithText("徐医开学日 · 2月22日").assertDoesNotExist()
        text("学期总周数").performScrollTo().assertIsDisplayed()
        shot("auto-settings")
        val adjusted = if (monday == saved.monday) monday.minusWeeks(1) else monday
        text(if (adjusted == monday) "本周一" else "上周一").performScrollTo().performClick()
        text("徐医开学日 · 2月22日").performScrollTo().assertIsDisplayed()
        text("确认").performClick()
        compose.waitUntil(8_000) {
            runBlocking { store.load().terms.single { it.id == spring.term }.monday == adjusted }
        }
    }

    @Test fun setsTheNextSemesterFromTheUniversityTeachingCalendar() {
        val spring = TimetableCapture("2026/12", "2026-2027 学年第二学期", listOf(ClassSession("病理学", 1, 1, 1, 2)))
        runBlocking {
            store.applyOnlineCapture(CaptureBatch(timetable = spring), Instant.now().epochSecond)
        }
        compose.runOnUiThread { model.refresh() }
        button("课表").performClick()
        button("设置${spring.label}开学日期").performScrollTo().performClick()
        text("徐医开学日 · 2月22日").performScrollTo().performClick()
        text("2027-02-22").assertIsDisplayed()
        text("确认").performClick()
        compose.waitUntil(8_000) { runBlocking { store.load().terms.any { it.id == spring.term } } }
        val saved = runBlocking { store.load().terms.single { it.id == spring.term } }
        assertEquals(LocalDate.of(2027, 2, 22), saved.dateFor(1, 1))
    }

    @Test fun editsVisitChecklistAndComparesAdjacentWeeks() {
        button("课表").performClick()
        timetableAction("见习日程")
        text("添加见习准备").performClick()
        text("集合时间与地点").performTextReplacement("13:40 门诊楼大厅")
        text("白大褂").performClick()
        text("听诊器").performClick()
        text("保存").performClick()
        text("编辑见习准备")
        scroll("见习内容", "白大褂").performClick()
        compose.waitUntil(8_000) { runBlocking { store.load().visitPreparations.values.singleOrNull()?.items?.first()?.ready == true } }
        text("白大褂").assertIsOn()
        shot("visits")
        scroll("见习内容", "查看第 3 周").performClick()
        button("选择教学周，当前第 3 周")
        timetableAction("两周对比")
        text("对比本周与下周").performScrollTo().performClick()
        text("第 2 周 → 第 3 周").assertIsDisplayed()
        text("调整 1").performClick()
        scroll("两周对比内容", "内科学")
        shot("compare")
        button("向后一周").performClick()
        text("第 3 周 → 第 4 周").assertIsDisplayed()
    }

    @Test fun browsesExamWeekAndPreviewsSelectedSeats() {
        button("课表").performClick()
        timetableAction("查看完整考表")
        compose.onNodeWithTag("考表内容").performScrollToNode(hasContentDescription("分享内科学考试"))
        button("分享内科学考试").performScrollTo().performClick()
        compose.waitUntil(8_000) {
            compose.onAllNodes(hasContentDescription("内科学 ${monday.plusDays(7).dayTitle}", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        button("保存图片").assertIsEnabled()
        compose.onNode(hasContentDescription("外科学", substring = true)).assertDoesNotExist()
        button("返回").performClick()
        scroll("考表内容", "考试周").performClick()
        text("09:00–11:00").assertIsDisplayed()
        button("${monday.plusDays(13).dayTitle}，0 场考试").assertIsDisplayed()
        shot("week")
        scroll("考试周内容", "距上一场结束 3 小时")
        compose.onNodeWithTag("考试周内容").performScrollToNode(hasText("可复习", substring = true))
        shot("interval")
        button("下一个考试周").performScrollTo().assertIsDisplayed().performClick()
        text("09:00–10:30").assertIsDisplayed()
        button("分享考表").performClick()
        text("已选 1 场").assertIsDisplayed()
        text("在卡片中显示座位号").assertIsOff()
        scroll("分享考表内容", "医学统计学").assertIsOn()
        button("返回").performClick()
        text("09:00–10:30").assertIsDisplayed()
        button("返回").performClick()
        scroll("考表内容", "分享考表").performClick()
        text("在卡片中显示座位号").assertIsOff().performClick()
        text("取消全选").performClick()
        scroll("分享考表内容", "内科学").performClick()
        scroll("分享考表内容", "座位号（选填）").performTextReplacement("15")
        shot("select")
        text("预览 (1)").performClick()
        button("分享图片")
        compose.waitUntil(8_000) { compose.onAllNodes(hasContentDescription("座位 15", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        button("保存图片").assertIsEnabled()
        shot("card")
        text("重新选择场次").performClick()
        text("在卡片中显示座位号").performClick()
        text("预览 (1)").performClick()
        compose.waitUntil(8_000) { compose.onAllNodes(hasContentDescription("内科学", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasContentDescription("座位 15", substring = true)).assertDoesNotExist()
    }

    @Test fun configuresSchedulingAndNotificationLeadTime() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("studyDevice") == "isolated")
        val schedule = ModuleSchedule(compose.activity)
        val alarms = CourseAlarms(compose.activity)
        assumeTrue(!alarms.enabled && schedule.interval(CaptureKind.Timetable) == 0)
        try {
            button("设置").performClick()
            scroll("设置内容", "按模块定时同步").performClick()
            text("课表").performClick()
            text("每 3 小时").performScrollTo().performClick()
            compose.waitUntil(8_000) { schedule.interval(CaptureKind.Timetable) == 180 }
            shot("sync")
            text("课表").performClick()
            text("课表同步频率")
            compose.onNode(hasText("关闭") and !hasAnyAncestor(hasTestTag("定时同步内容"))).performScrollTo().performClick()
            compose.waitUntil(8_000) { schedule.interval(CaptureKind.Timetable) == 0 }
            button("返回").performClick()
            scroll("设置内容", "常驻课程通知")
            button("常驻课程通知").performClick()
            compose.waitUntil(8_000) { alarms.enabled }
            scroll("设置内容", "开始显示").performClick()
            text("提前 5 分钟").performClick()
            compose.waitUntil(8_000) { alarms.minutes == 5 }
            scroll("设置内容", "课程提醒")
            shot("notifications")
            button("常驻课程通知").performScrollTo().assertIsDisplayed().performClick()
            compose.waitUntil(8_000) { !alarms.enabled }
        } finally {
            runBlocking { alarms.configure(db, false, 10) }
            if (schedule.interval(CaptureKind.Timetable) > 0) schedule.configure(CaptureKind.Timetable, 0)
        }
    }
}
