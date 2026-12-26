package icu.gxb.xzhmu_toolkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanProgressTest {
    private val pe = (1..4).map {
        PlannedCourse("PJ1308030$it", "体育$it", if (it == 1) 1.5 else 2.0, "", "", "否")
    }
    private val projects = listOf(
        CourseRecord(kch = "2301036", kcmc = "羽毛球1", xf = "1.5"),
        CourseRecord(kch = "2301035N2", kcmc = "乒乓球2", xf = "2"),
        CourseRecord(kch = "2301022L3", kcmc = "体能3", xf = "2"),
        CourseRecord(kch = "2301043T4", kcmc = "跆拳道4", xf = "2"),
    )
    private val policy = PlannedCourse("PJ13090312", "形势与政策", 2.0, "2025-2026", "2", "否", "必修")
    private val stages = (1..5).map { index ->
        policy.copy(code = "${policy.code}-$index", name = "${policy.name}$index", credits = 0.0,
            suggestedYear = (2023 + (index - 1) / 2).toString(), suggestedTerm = (2 - index % 2).toString())
    }
    private val policyGrade = CourseRecord(kch = policy.code, kcmc = policy.name, xf = "2.0", cj = "合格")

    @Test
    fun policyCourseWithOneFinalGradeDoesNotLeaveAnUnstudiedSemester() {
        val plan = TeachingPlan("", 2.0, stages + policy)
        for (grade in listOf(policyGrade, policyGrade.copy(kch = null))) {
            val stats = computeStats(listOf(grade))
            val audit = CreditAudit(plan, stats, emptyMap())
            val progress = PlanProgress(plan.courses, stats)
            assertEquals(listOf(CreditStatus.Passed), audit.entries.map { it.status })
            assertTrue(audit.openRequirements.isEmpty())
            assertTrue(progress.pending.isEmpty())
            assertTrue(stages.all(progress::hasPassed))
            assertEquals(2.0, audit.earnedCredits, 0.0)
            assertEquals(2.0, audit.summaries.single().earned, 0.0)
            assertTrue(progress.matchesQuery(grade, stages.first().name))
            assertTrue(progress.matchesQuery(grade, stages.last().code))
            assertEquals(6, plan.courses.size)
        }
    }

    @Test
    fun policyUsesTheFinalResultAndCountsOneOutstandingRequirement() {
        val plan = TeachingPlan("", 2.0, (stages + policy).map { it.copy(sfxwkc = "是") })
        val progress = PlanProgress(plan.courses, computeStats(emptyList()))
        assertEquals(listOf(plan.courses.last()), progress.pending)
        assertTrue(progress.matchesQuery(progress.pending.single(), stages.last().name))
        assertFalse(stages.any(progress::hasPassed))
        val forecast = analyzeTarget(progress, plan, 3.0, true)
        assertEquals(1, forecast.remainingCourseCount)
        assertEquals(2.0, forecast.remaining, 0.0)
        fun audit(vararg records: CourseRecord) = CreditAudit(plan, computeStats(records.toList()), emptyMap())
        assertEquals(CreditStatus.Missing, audit().openRequirements.single().status)
        val failed = policyGrade.copy(cj = "52")
        assertEquals(CreditStatus.Failed, audit(failed).openRequirements.single().status)
        assertEquals(CreditStatus.Passed, audit(failed, policyGrade.copy(cj = "78")).entries.single().status)
        assertEquals(CreditStatus.Exempt, audit(policyGrade.copy(cj = "免修")).entries.single().status)
        assertEquals(CreditStatus.Review, audit(policyGrade.copy(xf = "1")).openRequirements.single().status)
    }

    @Test
    fun onlyZeroCreditStagesOfTheMatchingPolicyCourseAreCombined() {
        val standalone = listOf(
            stages[1].copy(credits = 0.5),
            stages[2].copy(code = "OTHER-3"),
            stages[3].copy(name = "形势与政策专题4"),
            stages[4].copy(name = "大学英语5"),
        )
        val plan = listOf(policy, stages.first()) + standalone
        val progress = PlanProgress(plan, computeStats(listOf(policyGrade)))
        assertEquals(standalone, progress.pending)
        assertEquals(stages, PlanProgress(stages, computeStats(emptyList())).pending)
        val stageResult = CourseRecord(kch = stages.first().key, kcmc = stages.first().name, xf = "0", cj = "合格")
        assertFalse(PlanProgress(plan, computeStats(listOf(stageResult))).hasPassed(policy))
    }

    @Test
    fun matchesImportedStageNamesOnlyWhenTheFinalCourseIsUnambiguous() {
        val stage = stages.first().copy(code = "", name = "形势与政策（１）")
        val stats = computeStats(emptyList())
        assertEquals(listOf(policy), PlanProgress(listOf(stage, policy), stats).pending)
        val ambiguous = listOf(stage, policy, policy.copy(code = "OTHER"))
        assertEquals(ambiguous, PlanProgress(ambiguous, stats).pending)
    }

    @Test
    fun sportsProjectsCoverOnlyTheirOwnNumberedCourses() {
        val stats = computeStats(projects.reversed())
        val progress = PlanProgress(pe, stats)
        assertTrue(progress.pending.isEmpty())
        assertEquals(7.5, stats.all.totalCredits, 0.0)
        for ((index, project) in projects.withIndex()) {
            assertTrue(progress.matchesQuery(project, pe[index].name))
            assertTrue(progress.matchesQuery(project, pe[index].code))
            assertTrue(progress.matchesQuery(project, project.name))
            assertFalse(progress.matchesQuery(project, pe[(index + 1) % pe.size].name))
        }
    }

    @Test
    fun aMissingStageStaysPendingEvenWithAnotherNumberedCourseOrRepeatAttempt() {
        val records = projects - projects[2] + projects[1] + CourseRecord(kcmc = "大学英语3", xf = "2")
        val progress = PlanProgress(pe, computeStats(records))
        assertEquals(listOf(pe[2]), progress.pending)
    }

    @Test
    fun aProjectListedSeparatelyInThePlanCannotAlsoCoverTheGeneralCourse() {
        val project = projects.first()
        val byName = PlannedCourse("", project.name, 1.5, "", "", "否")
        val byCode = byName.copy(code = project.key, name = "羽毛球")
        for (course in listOf(byName, byCode)) {
            val progress = PlanProgress(pe + course, computeStats(listOf(project)))
            assertEquals(pe, progress.pending)
            assertFalse(progress.matchesQuery(project, "体育"))
        }
    }

    @Test
    fun numberedPeWithProjectInParenthesesMatchesOnlyTheSameStage() {
        val record = projects.first().copy(kcmc = "体育1（羽毛球）", cj = "80")
        val progress = PlanProgress(pe, computeStats(listOf(record)))
        assertEquals(pe.drop(1), progress.pending)
        assertEquals("体育1", academicSubject(record.name))
        assertEquals("体育2", academicSubject("大学体育Ⅱ(乒乓球)"))
        assertEquals("体育2（理论）", academicSubject("体育2（理论）"))
    }

    @Test
    fun unnumberedProjectsAndAmbiguousPlanStagesRemainUnassigned() {
        val duplicate = pe[0].copy(code = "", name = "大学体育（Ⅰ）")
        val plan = pe + duplicate
        val stats = computeStats(listOf(projects.first(), CourseRecord(kcmc = "羽毛球")))
        assertEquals(plan, PlanProgress(plan, stats).pending)
    }

    @Test
    fun degreeForecastChecksPassingGradesAndKeepsExemptCreditsSeparate() {
        val courses = pe.map { it.copy(sfxwkc = "是") }
        val plan = TeachingPlan("", 7.5, courses)
        val stats = computeStats(listOf(
            CourseRecord(kcmc = "篮球（１）", cj = "通过", sfxwkc = "是", xf = "1.5"),
            CourseRecord(kcmc = "网球Ⅱ", cj = "不及格", sfxwkc = "是", xf = "2"),
            CourseRecord(kcmc = "排球三", cj = "免修", sfxwkc = "是", xf = "2"),
        ))
        val progress = PlanProgress(courses, stats)
        assertEquals(listOf(courses.last()), progress.pending)
        val degree = analyzeTarget(progress, plan, 3.0, true)
        assertEquals(3, degree.remainingCourseCount)
        assertEquals(6.0, degree.remaining, 0.0)
        assertEquals(4.0, analyzeTarget(progress, plan, 3.0, false).remaining, 0.0)
    }
}
