package icu.gxb.xzhmu_toolkit

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class StudyToolsTest {
    private val monday = LocalDate.of(2026, 8, 31)
    private val term = TimetableTerm("2026/3", "2026-2027学年第1学期", monday, 20, 1)
    private val visit = ClassSession("内科学", 1, 1, 1, 2, TeachingType.values[4], location = "内科")
    private val exam = Exam("01", "内科学", "2026-08-31(09:00-11:00)", "", "", "", "", "")

    @Test
    fun timetableSelectsCurrentTeachingAndExamWeeksBeforeUpcomingTermsAndRespectsManualChoice() {
        val springStart = LocalDate.of(2027, 2, 22)
        val spring = term.copy(id = "2026/12", monday = springStart)
        val autumn = term.copy(configuredWeeks = 18)
        val all = listOf(autumn, spring)
        assertEquals(autumn, all.timetableAt(monday.plusWeeks(19), null))
        assertEquals(spring, all.timetableAt(monday.plusWeeks(21), null))
        assertEquals(spring, all.timetableAt(springStart, null))
        assertEquals(autumn, all.timetableAt(springStart, autumn.id))
        assertEquals(spring, all.timetableAt(springStart.plusWeeks(25), "已移除的学期"))
        assertNull(emptyList<TimetableTerm>().timetableAt(monday, null))
    }

    @Test
    fun finalScoreUsesDecimalWeightsWithoutEarlyRounding() {
        fun score(usual: String, weight: String, target: String) =
            finalScore(BigDecimal(usual), BigDecimal(weight), BigDecimal(target))
        assertEquals(47, score("80", "40", "60").minimum)
        assertEquals("60.2", score("80", "40", "60").totalAtMinimum!!.toPlainString())
        assertEquals(60, score("60", "33.3", "60").minimum)
        assertEquals(100, score("0", "40", "60").minimum)
        assertNull(score("0", "40", "60.1").minimum)
        assertEquals(0, score("100", "75", "60").minimum)
        assertEquals(81, score("73", "0", "80.1").minimum)
        assertNull(score("55", "100", "60").minimum)
        assertThrows(IllegalArgumentException::class.java) { score("0", "-1", "60") }
    }

    @Test
    fun graduationCountsEarnedCreditsOnceAndSeparatesOptionalTargets() {
        val pe = PlannedCourse("PJ13080301", "体育1", 1.5, "", "", "否", "必修")
        val core = PlannedCourse("01", "内科学", 4.0, "", "", "是", "必修")
        val elective = PlannedCourse("02", "专业选修", 2.0, "", "", "否", "限选")
        val grades = listOf(
            CourseRecord(kcmc = "羽毛球1", xf = "1.5", cj = "免修"),
            CourseRecord(kch = "01", xf = "4", cj = "55", sfxwkc = "1"),
            CourseRecord(kch = "01", xf = "4", cj = "75", sfxwkc = "1"),
            CourseRecord(kch = "03", xf = "3", cj = "50", kcxzmc = "必修"),
            CourseRecord(kcmc = "艺术鉴赏", xf = "2", cj = "合格", kcxzmc = "公选"),
        )
        val audit = CreditAudit(TeachingPlan("", 15.0, listOf(pe, core, elective)), computeStats(grades),
            mapOf(CreditGroup.Public to 4.0))
        assertEquals(7.5, audit.earnedCredits, 0.0)
        assertEquals(1.5, audit.exemptCredits, 0.0)
        val groups = audit.summaries.associateBy { it.group }
        assertEquals(0.0, groups.getValue(CreditGroup.Required).gap!!, 0.0)
        assertEquals(2.0, groups.getValue(CreditGroup.Public).gap!!, 0.0)
        assertNull(groups.getValue(CreditGroup.Limited).gap)
        assertEquals(4.0, groups.getValue(CreditGroup.Degree).earned, 0.0)
        assertEquals(CreditStatus.Missing, audit.entries.single { it.name == elective.name }.status)
        assertTrue(audit.openRequirements.isEmpty())
    }

    @Test
    fun retakingAnExamWithoutClassesStillRequiresAPassingScore() {
        val plan = TeachingPlan("", 4.0, listOf(PlannedCourse("01", "内科学", 4.0, "", "", "是", "必修")))
        val pending = CourseRecord(kch = "01", kcmc = "内科学", xf = "4", xnm = "2026", xqm = "3",
            cj = "免修不免考", cjbz = "重修（免修不免考）")
        fun audit(record: CourseRecord) = CreditAudit(plan, computeStats(listOf(record)), emptyMap())
        fun waiting(record: CourseRecord) = awaitedGrades(term.id, emptyList(), listOf(exam), listOf(record), monday.atTime(12, 0))
        assertEquals(0.0, audit(pending).earnedCredits, 0.0)
        assertEquals(CreditStatus.Review, audit(pending).openRequirements.single().status)
        assertEquals("内科学", waiting(pending).single().name)
        val failed = pending.copy(cj = "59")
        assertEquals(0.0, audit(failed).earnedCredits, 0.0)
        assertEquals(CreditStatus.Failed, audit(failed).openRequirements.single().status)
        assertTrue(waiting(failed).isEmpty())
        val passed = pending.copy(cj = "60")
        assertEquals(4.0, audit(passed).earnedCredits, 0.0)
        assertEquals(CreditStatus.Passed, audit(passed).entries.single().status)
        assertEquals(0.0, audit(passed).exemptCredits, 0.0)
        assertTrue(waiting(passed).isEmpty())
        assertEquals(4.0, audit(pending.copy(cj = "免修", cjbz = null)).exemptCredits, 0.0)
    }

    @Test
    fun graduationStillListsCompulsoryCoursesWhenOtherCreditsCoverTheTarget() {
        val courses = listOf("内科学", "外科学", "妇产科学", "儿科学").mapIndexed { index, name ->
            PlannedCourse(index.toString(), name, 2.0, "", "", "是", "必修")
        }
        val grades = listOf(
            CourseRecord(kch = "0", cj = "54", xf = "2"),
            CourseRecord(kch = "1", cj = "78", xf = "1.5"),
            CourseRecord(kch = "2", cj = "合格", xf = "2"),
            CourseRecord(kch = "4", cj = "88", xf = "5", kcxzmc = "必修"),
        )
        val audit = CreditAudit(TeachingPlan("", 8.0, courses), computeStats(grades), emptyMap())
        assertTrue(audit.earnedCredits > 8.0)
        assertEquals(listOf(CreditStatus.Failed, CreditStatus.Review, CreditStatus.Missing),
            audit.openRequirements.map { it.status })
        assertEquals(listOf("内科学", "外科学", "儿科学"), audit.openRequirements.map { it.name })
    }

    @Test
    fun pendingGradesCheckSemesterLateExamsAndCompletedCourses() {
        val now = monday.atTime(12, 0)
        val timetable = listOf(visit, visit.copy(name = "体育1"), visit.copy(name = "生理学"),
            visit.copy(name = "生理学", day = 2)).map { CampusClass(term.id, term.dateFor(it.week, it.day), it) }
        val pe = CourseRecord(kcmc = "羽毛球1", cj = "合格", xnmmc = "2026-2027", xqmmc = "1")
        val old = CourseRecord(kch = "01", cj = "85", xnm = "2025", xqm = "3")
        fun waiting(exams: List<Exam>, extra: List<CourseRecord> = emptyList()) =
            awaitedGrades(term.id, timetable, exams, listOf(pe, old) + extra, now)
        assertTrue(waiting(listOf(exam)).single().examined)
        assertFalse(waiting(emptyList()).single().examined)
        assertTrue(waiting(listOf(exam), listOf(old.copy(xnm = "2026"))).isEmpty())
        assertTrue(waiting(listOf(exam), listOf(old.copy(xnm = "2026", cj = "缓考", jd = "0"))).single().examined)
        assertTrue(waiting(listOf(exam), listOf(old.copy(xnm = "2026", cj = "0", jd = "0"))).isEmpty())
        assertTrue(waiting(listOf(exam, exam.copy(time = "2026-09-01(10:00-12:00)"))).isEmpty())
        assertTrue(waiting(listOf(exam.copy(time = "待定"))).isEmpty())
    }

    @Test
    fun onlyTheFinalPolicyCourseAwaitsAResult() {
        val now = monday.atTime(12, 0)
        val stage = PlannedCourse("PJ13090312-1", "形势与政策1", 0.0, "2026", "1", "否")
        val total = PlannedCourse("PJ13090312", "形势与政策", 2.0, "2028", "2", "否")
        val plan = TeachingPlan("", 2.0, listOf(stage, total))
        val classes = listOf(CampusClass(term.id, monday, visit.copy(name = stage.name)))
        val finalExam = exam.copy(code = total.code, name = total.name)
        val grade = CourseRecord(kch = total.code, kcmc = total.name, xf = "2", cj = "合格", xnm = "2026", xqm = "3")
        fun pending(courses: TeachingPlan?, grades: List<CourseRecord>) =
            awaitedGrades(term.id, classes, listOf(finalExam), grades, now, courses).map { it.name }
        assertEquals(listOf(total.name), pending(plan, emptyList()))
        assertEquals(listOf(total.name), pending(plan, listOf(grade.copy(xnm = "2025"))))
        assertTrue(pending(plan, listOf(grade)).isEmpty())
        assertEquals(listOf(stage.name), pending(null, listOf(grade)))
        assertEquals(listOf(stage.name), pending(plan.copy(courses = listOf(stage.copy(credits = 1.0), total)), listOf(grade)))
    }

    @Test
    fun comparesWeeksUsingRelativeDaysAndKeepsActualDatesForVisits() {
        val other = visit.copy(name = "外科学", day = 7)
        val moved = other.copy(week = 2, day = 3, location = "外科")
        val sessions = listOf(visit, visit, visit.copy(week = 2), other, moved,
            visit.copy(name = "生理学", teachingType = null), visit.copy(week = 2, name = "病理学", teachingType = null))
        val changes = compareWeeks(sessions, 1)
        assertEquals(listOf("取消", "新增", "调整"), changes.map { it.action }.sorted())
        val change = changes.single { it.action == "调整" }
        assertEquals(other, change.before)
        assertEquals(moved, change.after)
        val visits = visitSchedule(term, sessions)
        assertEquals(4, visits.size)
        assertEquals(monday.plusDays(9), visits.last().date)
        assertEquals(4, visits.distinctBy { it.visitId }.size)
    }

    @Test
    fun examWeekSubtractsTheUnionOfClassesAndExamsAndKeepsConflicts() {
        val overlap = exam.copy(time = "2026-08-31(10:30-11:30)")
        val classes = listOf(CampusClass(term.id, monday, visit))
        val days = examDays(monday, listOf(exam, overlap, exam.copy(time = "待定")), classes)
        assertEquals(7, days.size)
        assertEquals(-30L, overlap.intervalAfter(exam))
        assertEquals(630L, days.first().freeMinutes)
        assertEquals("11:30–22:00", days.first().free.single().label)
        assertEquals(840L, days.last().freeMinutes)
    }
}
