package icu.gxb.xzhmu_toolkit

import org.json.JSONObject
import org.jsoup.Jsoup

internal fun parseGradeHtml(html: String): List<CourseRecord> {
    val grid = requireNotNull(Jsoup.parse(html).getElementById("tabGrid")) { "文件中未找到成绩表格" }
    return grid.select("tr.jqgrow").map { row ->
        val values = JSONObject()
        row.select("td[aria-describedby^=tabGrid_]").forEach { cell ->
            values.put(cell.attr("aria-describedby").removePrefix("tabGrid_"), cell.wholeText())
        }
        CourseRecord.fromJson(values, captured = true)
    }.filter { it.key.isNotEmpty() }
}

internal fun parseTeachingPlan(payload: JSONObject): TeachingPlan {
    val courses = payload.getJSONArray("courses").objects().map(PlannedCourse::fromCapture).filter { it.key.isNotEmpty() }
    require(courses.isNotEmpty()) { "未读取到教学计划课程" }
    val credits = number(payload.text("graduationCredits"))?.takeIf { it > 0 } ?: courses.sumOf(PlannedCourse::credits)
    return TeachingPlan(payload.text("programName"), credits, courses)
}

internal data class GradeAggregate(
    val count: Int,
    val gpa: Double?,
    val weightedAverage: Double?,
    val average: Double?,
    val earnedCredits: Double,
    val totalCredits: Double,
    val failingCount: Int,
    val nonNumeric: Int,
    val highest: CourseRecord?,
    val lowest: CourseRecord?,
    val distribution: List<Int>,
)

internal val distributionLabels = listOf("90–100", "80–89", "70–79", "60–69", "低于 60")

internal fun aggregate(records: List<CourseRecord>): GradeAggregate {
    val withGpa = records.mapNotNull { row -> row.credit?.let { credit -> row.gradePoint?.let { credit to it } } }
    val withScore = records.mapNotNull { row -> row.score?.let { row to it } }
    val weightedScores = withScore.mapNotNull { (row, score) -> row.credit?.let { it to score } }
    fun weighted(values: List<Pair<Double, Double>>): Double? =
        values.sumOf { it.first }.takeIf { it > 0 }?.let { total -> values.sumOf { it.first * it.second } / total }

    val distribution = IntArray(distributionLabels.size)
    for ((_, score) in withScore) {
        val bucket = when {
            score >= 90 -> 0
            score >= 80 -> 1
            score >= 70 -> 2
            score >= 60 -> 3
            else -> 4
        }
        distribution[bucket]++
    }
    return GradeAggregate(
        records.size, weighted(withGpa), weighted(weightedScores),
        withScore.takeIf { it.isNotEmpty() }?.let { it.sumOf { pair -> pair.second } / it.size },
        records.filter(CourseRecord::passed).sumOf { it.credit ?: 0.0 },
        records.sumOf { it.credit ?: 0.0 }, records.count { !it.passed }, records.size - withScore.size,
        withScore.maxByOrNull { it.second }?.first, withScore.minByOrNull { it.second }?.first, distribution.toList(),
    )
}

internal data class GradeStats(
    val attempts: Int, val rows: List<CourseRecord>, val exempt: List<CourseRecord>,
    val all: GradeAggregate, val degree: GradeAggregate,
) {
    val failing get() = rows.filterNot(CourseRecord::passed)
    val suspicious get() = rows.filter { row -> row.score?.let { it < 10 } == true }

    fun semesters(degreeOnly: Boolean) = rows.filter { !degreeOnly || it.degree }
        .groupBy(CourseRecord::semester).entries.sortedBy { it.value.first().semesterOrder }
        .map { (label, rows) -> label to aggregate(rows) }
}

internal fun computeStats(records: List<CourseRecord>): GradeStats {
    val best = linkedMapOf<String, CourseRecord>()
    for (record in records) {
        val previous = best[record.key]
        val score = record.score
        val previousScore = previous?.score
        if (previous == null || (record.exempt && !previous.exempt) ||
            (record.exempt == previous.exempt && score != null && (previousScore == null || score > previousScore))
        ) {
            best[record.key] = record
        }
    }
    val (exempt, rows) = best.values.partition(CourseRecord::exempt)
    return GradeStats(records.size, rows, exempt, aggregate(rows), aggregate(rows.filter(CourseRecord::degree)))
}

internal data class TargetAnalysis(
    val currentGpa: Double?, val completed: Double, val remaining: Double, val remainingCourseCount: Int,
    val basis: Double, val required: Double?, val planScopeIdentified: Boolean,
) {
    fun project(gpa: Double) = if (basis == 0.0) currentGpa ?: 0.0
        else ((currentGpa ?: 0.0) * completed + gpa * remaining) / basis
}

private fun PlannedCourse.matches(record: CourseRecord) = key == record.key || (name.isNotEmpty() && name == record.kcmc)

internal fun isDegreePlannedCourse(stats: GradeStats, course: PlannedCourse) =
    course.sfxwkc.contains("是") || stats.rows.any { it.degree && course.matches(it) }

internal fun analyzeTarget(stats: GradeStats, plan: TeachingPlan, target: Double, degreeOnly: Boolean): TargetAnalysis {
    val selected = if (degreeOnly) stats.degree else stats.all
    val completed = selected.totalCredits
    val degreeCourses = if (degreeOnly) plan.courses.filter { isDegreePlannedCourse(stats, it) } else emptyList()
    val remainingCourses = degreeCourses.filter { course -> stats.rows.none { it.passed && course.matches(it) } }
    val remaining = if (degreeOnly) remainingCourses.sumOf(PlannedCourse::credits)
        else (plan.graduationCredits - completed).coerceAtLeast(0.0)
    val basis = if (degreeOnly) completed + remaining else plan.graduationCredits
    val required = if (remaining == 0.0 || basis == 0.0) null else
        (target * basis - (selected.gpa ?: 0.0) * completed) / remaining
    return TargetAnalysis(selected.gpa, completed, remaining, remainingCourses.size, basis, required,
        !degreeOnly || degreeCourses.isNotEmpty())
}

internal fun simulateGrades(
    stats: GradeStats,
    scores: Map<String, Double>,
    planned: List<PlannedCourse>,
): Pair<GradeAggregate, GradeAggregate> {
    val pending = scores.toMutableMap()
    val rows = stats.rows.map { record ->
        val score = pending.remove(record.key)?.toString()
        if (score == null) record else record.copy(jd = null, bfzcj = score, cj = score)
    } + pending.mapNotNull { (key, score) ->
        planned.firstOrNull { it.key == key }?.let {
            CourseRecord(kch = it.code, kcmc = it.name, xf = it.credits.toString(),
                bfzcj = score.toString(), cj = score.toString(), sfxwkc = it.sfxwkc)
        }
    }
    return aggregate(rows) to aggregate(rows.filter(CourseRecord::degree))
}
