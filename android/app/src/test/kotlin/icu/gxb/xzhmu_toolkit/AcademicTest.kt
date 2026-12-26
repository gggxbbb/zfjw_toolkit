package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class AcademicTest {
    @Test
    fun semesterHeadersUseDegreeCreditsAndExpandMatchingHistory() {
        val core = CourseRecord(kch = "1", xf = "3", cj = "80", sfxwkc = "是")
        val other = core.copy(kch = "2", xf = "1", cj = "60", sfxwkc = "否")
        val stats = computeStats(listOf(core, other))
        val degree = stats.semesters(true).single().second
        assertEquals(3.0, degree.gpa!!, 0.0001)
        assertEquals(3.0, degree.totalCredits, 0.0001)
        assertEquals(2.5, stats.semesters(false).single().second.gpa!!, 0.0001)
        assertTrue(semesterExpanded(latest = false, searching = true, override = null))
        assertFalse(semesterExpanded(latest = false, searching = true, override = false))
        assertFalse(semesterExpanded(latest = false, searching = false, override = null))
        assertTrue(semesterExpanded(latest = true, searching = false, override = null))
    }

    @Test
    fun countsHighestAttemptAndKeepsExemptCreditSeparate() {
        val initial = CourseRecord(kch = "1", kcmc = "系统解剖学", xf = "4", bfzcj = "55", sfxwkc = "是")
        val retry = initial.copy(bfzcj = "90", jd = "4.3")
        val exempt = CourseRecord(kch = "2", kcmc = "免修课程", cj = "免修", xf = "2")
        val stats = computeStats(listOf(initial, retry, exempt))
        assertEquals(3, stats.attempts)
        assertEquals(setOf(1, 2), stats.selectedAttemptIndices)
        assertEquals(4.3, stats.all.gpa!!, 0.0001)
        assertEquals(4.3, stats.degree.gpa!!, 0.0001)
        assertEquals(4.0, stats.all.earnedCredits, 0.0001)
        assertEquals(listOf(exempt), stats.exempt)
        assertTrue(stats.failing.isEmpty())
    }

    @Test
    fun identifiesSelectedAttemptsWhenRecordsAreIdenticalOrExempt() {
        val first = CourseRecord(kch = "1", kcmc = "系统解剖学", bfzcj = "85")
        val differentCourse = first.copy(kch = "2")
        val scored = first.copy(kch = "3")
        val exempt = scored.copy(bfzcj = null, cj = "免修")
        val stats = computeStats(listOf(first, first, differentCourse, scored, exempt))

        assertEquals(setOf(0, 2, 4), stats.selectedAttemptIndices)
        assertEquals(listOf(first, differentCourse), stats.rows)
        assertEquals(listOf(exempt), stats.exempt)
    }

    @Test
    fun computesTargetAndForecastsGpaUsingCredits() {
        val record = CourseRecord(kch = "1", xf = "4", bfzcj = "80", jd = "3", sfxwkc = "是")
        val stats = computeStats(listOf(record))
        val course = PlannedCourse("2", "计划课程", 6.0, "2026", "1", "是")
        val plan = TeachingPlan("", 10.0, listOf(course))
        val analysis = analyzeTarget(PlanProgress(plan.courses, stats), plan, 3.0, true)
        assertEquals(3.0, analysis.required!!, 0.0001)
        assertEquals(3.6, analysis.project(4.0), 0.0001)
    }

    @Test
    fun expandsRecordedTimetableAndIgnoresPlatformMarkerInChangeComparison() {
        val fixture = checkNotNull(javaClass.getResourceAsStream("/live_capture_anonymized.json"))
            .bufferedReader().use { JSONObject(it.readText()) }
        val capture = parseTimetable(fixture)
        assertEquals("2026/3", capture.term)
        assertTrue(capture.sessions.size >= 155)
        assertEquals((1..7).toSet(), capture.sessions.map(ClassSession::day).toSet())
        assertTrue(capture.sessions.any { it.teachingType == TeachingType.values[4] })
        val old = capture.sessions.first()
        assertTrue(diffTimetable(listOf(old), listOf(old.copy(adjusted = !old.adjusted))).isEmpty())
        assertEquals("调整", diffTimetable(listOf(old), listOf(old.copy(location = "另一教室"))).single().action)
        assertEquals(listOf(2), parseWeeks("第2周"))
        assertEquals(listOf(1, 3, 5), parseWeeks("第1周、第3-5周（单周）"))
        assertThrows(IllegalArgumentException::class.java) { parseWeeks("1-3周、无效") }
    }

    @Test
    fun readsExamTimesAndLocations() {
        val capture = parseExams(jsonObject(
            "term" to "2026/3", "label" to "2026-2027学年第1学期", "rows" to JSONArray(listOf(jsonObject(
                "kch" to "1", "kcmc" to "课程样本", "kssj" to "2027-01-08(09:00-11:00)",
                "cdmc" to "考场样本", "cdxqmc" to "西校区",
            ))),
        ))
        val exam = capture.exams.single()
        assertEquals(LocalDateTime.of(2027, 1, 8, 9, 0), exam.start)
        assertEquals(LocalDateTime.of(2027, 1, 8, 11, 0), exam.end)
        assertEquals("西校区 · 考场样本", exam.location)
        assertEquals(exam, Exam.fromJson(exam.toJson()))
    }

    @Test
    fun parsesHtmlByNamedColumnsAndExportsSpreadsheetSafeCsv() {
        val html = """<table id="tabGrid"><tr class="jqgrow"><td aria-describedby="tabGrid_kcmc">=课程</td>
            <td aria-describedby="tabGrid_bfzcj">90</td><td aria-describedby="tabGrid_kch">C1</td></tr></table>"""
        val grades = parseGradeHtml(html)
        assertEquals("C1", grades.single().key)
        assertNotNull(grades.single().score)
        val csv = gradesCsv(grades).toString(Charsets.UTF_8)
        assertTrue(csv.startsWith("\uFEFF\"课程代码\""))
        assertTrue(csv.contains("\"'=课程\""))
        assertTrue(csv.endsWith("\r\n"))
        assertFalse(csv.contains("null"))
    }

    @Test
    fun rejectsIncompleteGradeAndPlanRecords() {
        val validRow = """<tr class="jqgrow"><td aria-describedby="tabGrid_kch">C1</td></tr>"""
        val decoration = """<tr class="jqgrow"><td colspan="4">成绩列表</td></tr>"""
        val partialRow = """<tr class="jqgrow"><td aria-describedby="tabGrid_bfzcj">80</td></tr>"""
        fun gradeTable(other: String) = """<table id="tabGrid">$validRow$other</table>"""
        assertEquals("C1", parseGradeHtml(gradeTable(decoration)).single().key)
        assertThrows(IllegalArgumentException::class.java) { parseGradeHtml(gradeTable(partialRow)) }
        val plan = JSONObject().put("courses", JSONArray().put(jsonObject("kch" to "C1")).put(jsonObject("xf" to "2")))
        assertThrows(IllegalArgumentException::class.java) { parseTeachingPlan(plan) }
    }
}
