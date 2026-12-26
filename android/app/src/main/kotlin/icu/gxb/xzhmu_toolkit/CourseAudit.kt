package icu.gxb.xzhmu_toolkit

import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime

internal enum class CreditGroup(val label: String) {
    Required("必修"), Limited("限选"), Public("公选"), Elective("其他选修"), Degree("学位课"), Unknown("待分类");

    companion object {
        fun of(nature: String?) = when (cleanField(nature).removeSuffix("课")) {
            "必修" -> Required
            "限选", "专业选修", "限制性选修" -> Limited
            "公选", "公共选修", "通识选修" -> Public
            "选修", "任选", "任意选修" -> Elective
            else -> Unknown
        }
    }
}

internal fun readCreditRequirements(json: JSONObject?): Map<CreditGroup, Double> {
    if (json == null) return emptyMap()
    return json.keys().asSequence().associate { key ->
        val group = CreditGroup.valueOf(key)
        val value = json.value(key)
        require(group != CreditGroup.Unknown && value is Number && value.toDouble().isFinite() && value.toDouble() >= 0) {
            "分类学分要求无效"
        }
        group to value.toDouble()
    }
}

internal enum class CreditStatus(val label: String) {
    Passed("已通过"), Exempt("免修"), Failed("未通过"), Missing("未修"), Review("待核对"), Extra("计划外"),
}

internal data class AuditedCourse(
    val name: String, val group: CreditGroup, val degree: Boolean, val status: CreditStatus,
    val listed: Double?, val earned: Double, val gradeName: String? = null, val detail: String = "",
) {
    fun belongsTo(category: CreditGroup) = if (category == CreditGroup.Degree) degree else group == category
}

internal data class CreditSummary(val group: CreditGroup, val listed: Double, val earned: Double, val target: Double?) {
    val gap = target?.let { (it - earned).coerceAtLeast(0.0) }
}

internal val PlannedCourse.suggestedSemester: String get() {
    val term = if (suggestedTerm.isBlank() || "学期" in suggestedTerm) suggestedTerm else "第 $suggestedTerm 学期"
    return listOf(suggestedYear, term).filter(String::isNotBlank).joinToString(" · ")
}

internal class CreditAudit(plan: TeachingPlan?, stats: GradeStats, requirements: Map<CreditGroup, Double>) {
    private val progress = PlanProgress(plan?.courses.orEmpty().distinctBy(PlannedCourse::key), stats)
    private val allRecords = stats.rows + stats.exempt
    private fun earned(record: CourseRecord) =
        if (record.exempt || record.passed) record.credit ?: 0.0 else 0.0

    // 同名多门、多个不同编号的项目同时对应同一门计划课时，只按成绩记录计一次学分。
    private fun uniqueMatch(record: CourseRecord): PlannedCourse? {
        val choices = progress.coursesByGrade[record.key].orEmpty()
        return choices.singleOrNull { it.key == record.key } ?: choices.singleOrNull()
    }

    val entries = buildList {
        val assigned = mutableSetOf<String>()
        for (course in progress.requirements) {
            val candidates = progress.gradesByCourse[course].orEmpty()
            val record = candidates.singleOrNull { uniqueMatch(it) == course }
            val status = when {
                record == null && candidates.isNotEmpty() -> CreditStatus.Review
                record == null -> CreditStatus.Missing
                (record.exempt || record.passed) && record.credit != course.credits -> CreditStatus.Review
                record.exempt -> CreditStatus.Exempt
                record.passed -> CreditStatus.Passed
                record.hasResult -> CreditStatus.Failed
                else -> CreditStatus.Review
            }
            if (record != null) assigned.add(record.key)
            val group = CreditGroup.of(course.nature.ifBlank { record?.kcxzmc.orEmpty() })
            val detail = when {
                record == null && candidates.isNotEmpty() -> "课程对应关系待确认"
                record != null && record.credit != course.credits ->
                    if (record.credit == null) "成绩记录缺少学分" else "成绩记录为 ${display(record.credit, 1)} 学分，与计划不符"
                status == CreditStatus.Missing -> course.suggestedSemester
                else -> ""
            }
            add(AuditedCourse(course.name.ifEmpty { course.key }, group, progress.isDegree(course), status, course.credits,
                record?.let(::earned) ?: 0.0, record?.name?.takeIf { it != course.name }, detail))
        }
        for (record in allRecords.filterNot { it.key in assigned }) {
            val ambiguous = !progress.coursesByGrade[record.key].isNullOrEmpty()
            val status = if (ambiguous) CreditStatus.Review else CreditStatus.Extra
            val detail = when {
                ambiguous -> "多门课程可能对应此成绩"
                record.exempt -> "免修"
                !record.passed -> "未取得学分"
                else -> record.kcxzmc.orEmpty()
            }
            add(AuditedCourse(record.name, CreditGroup.of(record.kcxzmc), record.degree, status, null, earned(record), detail = detail))
        }
    }
    val openRequirements = entries.filter {
        it.group == CreditGroup.Required && it.listed != null &&
            it.status != CreditStatus.Passed && it.status != CreditStatus.Exempt
    }.sortedBy { it.status == CreditStatus.Missing }
    val earnedCredits = stats.recognizedCredits
    val exemptCredits = stats.exemptCredits
    val summaries = CreditGroup.entries.mapNotNull { group ->
        val rows = entries.filter { it.belongsTo(group) }
        val listed = rows.sumOf { it.listed ?: 0.0 }
        val target = requirements[group] ?: listed.takeIf { it > 0 && group == CreditGroup.Required }
        if (rows.isEmpty() && target == null) null else CreditSummary(group, listed, rows.sumOf { it.earned }, target)
    }
}

internal data class FinalScore(val minimum: Int?, val maximumTotal: BigDecimal, val totalAtMinimum: BigDecimal?)

internal fun finalScore(usual: BigDecimal, usualPercent: BigDecimal, target: BigDecimal): FinalScore {
    val hundred = BigDecimal(100)
    require(usual in BigDecimal.ZERO..hundred && usualPercent in BigDecimal.ZERO..hundred && target in BigDecimal.ZERO..hundred)
    val fixed = usual * usualPercent
    val weight = hundred - usualPercent
    fun total(final: Int) = (fixed + weight * BigDecimal(final)).movePointLeft(2).stripTrailingZeros()
    val missing = target * hundred - fixed
    val minimum = when {
        missing.signum() <= 0 -> 0
        weight.signum() == 0 || missing > weight * hundred -> null
        else -> missing.divide(weight, 0, RoundingMode.CEILING).intValueExact()
    }
    return FinalScore(minimum, total(100), minimum?.let(::total))
}

private val pendingScores = setOf("未出", "未出分", "待定", "未录入", "缓考", "-", "--")
internal val CourseRecord.hasResult: Boolean get() {
    if (exempt) return true
    val result = cleanField(cj)
    if (result in pendingScores || "不免考" in result) return false
    return result.isNotEmpty() || score != null || (gradePoint ?: 0.0) > 0.0
}

private fun CourseRecord.inTerm(term: String): Boolean {
    val year = cleanField(xnm).ifBlank { cleanField(xnmmc).take(4) }
    val number = cleanField(xqm).ifBlank { cleanField(xqmmc).removePrefix("第").removeSuffix("学期") }
    if (year.isBlank() || number.isBlank()) return false
    fun normalized(code: String) = when (code) {
        "1", "一", "3" -> "3"
        "2", "二", "12" -> "12"
        else -> code
    }
    return year == term.substringBefore('/') && normalized(number) == normalized(term.substringAfter('/'))
}

internal data class AwaitedGrade(val name: String, val end: LocalDateTime, val examined: Boolean)

internal fun awaitedGrades(
    termId: String, classes: List<CampusClass>, exams: List<Exam>, grades: List<CourseRecord>, now: LocalDateTime,
    plan: TeachingPlan? = null,
): List<AwaitedGrade> {
    val teachingOnly = plan?.courses.orEmpty().policyStages().keys.mapTo(mutableSetOf()) { academicSubject(it.name) }
    val results = grades.filter { it.hasResult && it.inTerm(termId) }
    val examGroups = exams.groupBy { academicSubject(it.name) }
    val lastClass = classes.filter { it.termId == termId }.groupBy { academicSubject(it.session.name) }
        .mapValues { it.value.maxBy(CampusClass::ends) }
    return (examGroups.keys + lastClass.keys).mapNotNull { subject ->
        if (subject in teachingOnly) return@mapNotNull null
        val tests = examGroups[subject].orEmpty()
        if (tests.any { it.end == null || it.start == null || it.end <= it.start }) return@mapNotNull null
        val exam = tests.maxByOrNull { checkNotNull(it.end) }
        val course = lastClass[subject]
        val end = exam?.end ?: course?.ends ?: return@mapNotNull null
        if (end > now || course != null && course.ends > now) return@mapNotNull null
        val codes = tests.map(Exam::code).filter(String::isNotBlank)
        if (results.any { it.key in codes || academicSubject(it.name) == subject }) return@mapNotNull null
        AwaitedGrade(exam?.name ?: checkNotNull(course).session.name, end, exam != null)
    }.sortedBy { it.end }
}
