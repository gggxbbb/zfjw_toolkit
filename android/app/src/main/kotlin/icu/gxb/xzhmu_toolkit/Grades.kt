package icu.gxb.xzhmu_toolkit

import org.json.JSONObject
import org.jsoup.Jsoup

internal fun parseGradeHtml(html: String): List<CourseRecord> {
    val grid = requireNotNull(Jsoup.parse(html).getElementById("tabGrid")) { "文件中未找到成绩表格" }
    return grid.select("tr.jqgrow").mapNotNull { row ->
        val values = JSONObject()
        row.select("td[aria-describedby^=tabGrid_]").forEach { cell ->
            val field = cell.attr("aria-describedby").removePrefix("tabGrid_")
            if (field in recordFields || field == "kcxzmc") values.put(field, cell.wholeText())
        }
        if (values.length() == 0) return@mapNotNull null
        CourseRecord.fromJson(values, captured = true).also { require(it.key.isNotEmpty()) { "成绩记录缺少课程代码和名称" } }
    }
}

internal fun parseTeachingPlan(payload: JSONObject): TeachingPlan {
    val courses = payload.getJSONArray("courses").objects().map(PlannedCourse::fromCapture)
    require(courses.all { it.key.isNotEmpty() }) { "教学计划课程缺少代码和名称" }
    require(courses.isNotEmpty()) { "未读取到教学计划课程" }
    val credits = number(payload.text("graduationCredits"))?.takeIf { it > 0 } ?: courses.sumOf(PlannedCourse::credits)
    val sourceId = (payload.value("planId") as String?)?.takeIf(String::isNotBlank)
    return TeachingPlan(payload.text("programName"), credits, courses, sourceId)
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
    val selectedAttemptIndices: Set<Int>,
) {
    val exemptCredits get() = exempt.sumOf { it.credit ?: 0.0 }
    val recognizedCredits get() = all.earnedCredits + exemptCredits
    val failing get() = rows.filterNot(CourseRecord::passed)
    val suspicious get() = rows.filter { row -> row.score?.let { it < 10 } == true }

    fun semesters(degreeOnly: Boolean) = rows.filter { !degreeOnly || it.degree }
        .groupBy(CourseRecord::semester).entries.sortedBy { it.value.first().semesterOrder }
        .map { (label, rows) -> label to aggregate(rows) }
}

internal fun computeStats(records: List<CourseRecord>): GradeStats {
    val best = linkedMapOf<String, Int>()
    for ((index, record) in records.withIndex()) {
        val previous = best[record.key]?.let(records::get)
        val score = record.score
        val previousScore = previous?.score
        if (previous == null || (record.exempt && !previous.exempt) ||
            (record.exempt == previous.exempt && score != null && (previousScore == null || score > previousScore))
        ) {
            best[record.key] = index
        }
    }
    val (exempt, rows) = best.values.map(records::get).partition(CourseRecord::exempt)
    return GradeStats(records.size, rows, exempt, aggregate(rows), aggregate(rows.filter(CourseRecord::degree)), best.values.toSet())
}

internal data class TargetAnalysis(
    val currentGpa: Double?, val completed: Double, val remaining: Double, val remainingCourseCount: Int,
    val basis: Double, val required: Double?, val planScopeIdentified: Boolean,
) {
    fun project(gpa: Double) = if (basis == 0.0) currentGpa ?: 0.0
        else ((currentGpa ?: 0.0) * completed + gpa * remaining) / basis
}

private val physicalEducation = setOf("体育", "大学体育")
private val sportsProjects = physicalEducation + setOf(
    "羽毛球", "乒乓球", "网球", "篮球", "足球", "排球", "气排球", "橄榄球", "棒垒球",
    "体能", "体能训练", "跆拳道", "武术", "太极拳", "散打", "健身气功", "八段锦",
    "健美操", "啦啦操", "体育舞蹈", "瑜伽", "健身健美", "游泳", "田径", "定向运动", "保健体育",
)
private val stageNumbers = listOf("1一Ⅰ１", "2二Ⅱ２", "3三Ⅲ３", "4四Ⅳ４")
private val parenthesizedStage = Regex("""[(（](.)[)）]$""")
private val namedSportsStage = Regex("""^((?:大学)?体育.)[(（]([^()（）]+)[)）]$""")

private fun physicalEducationStage(name: String, subjects: Set<String>): Int? {
    val text = cleanField(name)
    val named = namedSportsStage.matchEntire(text)
    val course = if (named != null && named.groupValues[2] in subjects) named.groupValues[1]
        else text.replace(parenthesizedStage, "$1")
    if (course.dropLast(1) !in subjects) return null
    val stage = stageNumbers.indexOfFirst { course.last() in it }
    return (stage + 1).takeIf { it > 0 }
}

internal fun academicSubject(name: String) =
    physicalEducationStage(name, sportsProjects)?.let { "体育$it" } ?: cleanField(name)

// 形势与政策的分学期安排为零学分，修读要求和成绩都记在同一门总课上。
private const val policySubject = "形势与政策"
private val policyStageName = Regex("""形势与政策([0-9０-９]+)""")

internal fun List<PlannedCourse>.policyStages(): Map<PlannedCourse, PlannedCourse> {
    val totals = filter { it.credits > 0 && cleanField(it.name) == policySubject }.distinctBy(PlannedCourse::key)
    if (totals.isEmpty()) return emptyMap()
    return buildMap {
        for (stage in this@policyStages) {
            if (stage.credits != 0.0) continue
            val name = cleanField(stage.name).replace(parenthesizedStage, "$1")
            val number = policyStageName.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (number < 1) continue
            val total = totals.singleOrNull {
                stage.code.isBlank() || it.code.isBlank() || stage.code == "${it.code}-$number"
            } ?: continue
            put(stage, total)
        }
    }
}

internal class PlanProgress(courses: List<PlannedCourse>, val stats: GradeStats) {
    private val stages = courses.policyStages()
    val requirements = courses.filterNot(stages::containsKey)
    val coursesByGrade: Map<String, List<PlannedCourse>>
    val gradesByCourse: Map<PlannedCourse, List<CourseRecord>>
    val pending: List<PlannedCourse>

    init {
        val byCode = requirements.groupBy(PlannedCourse::key)
        val byName = requirements.filter { it.name.isNotEmpty() }.groupBy(PlannedCourse::name)
        val pe = requirements.groupBy { physicalEducationStage(it.name, physicalEducation) }
        val records = stats.rows + stats.exempt
        coursesByGrade = records.associateBy(CourseRecord::key) { record ->
            // 计划单列具体项目时优先使用原课程，避免同一条成绩同时抵扣两门课程。
            val direct = byCode[record.key].orEmpty() + byName[record.name].orEmpty()
            if (direct.isNotEmpty()) return@associateBy direct.distinct()
            val stage = physicalEducationStage(record.name, sportsProjects) ?: return@associateBy emptyList()
            listOfNotNull(pe[stage]?.singleOrNull())
        }
        gradesByCourse = records.flatMap { record ->
            coursesByGrade.getValue(record.key).map { it to record }
        }.groupBy({ it.first }, { it.second })
        pending = requirements.filterNot { it in gradesByCourse }.distinctBy(PlannedCourse::key)
    }

    fun matchesQuery(course: PlannedCourse, query: String): Boolean {
        fun matches(item: PlannedCourse) = item.name.contains(query, true) || item.key.contains(query, true)
        return matches(course) || stages.any { (stage, total) -> total == course && matches(stage) }
    }

    fun matchesQuery(record: CourseRecord, query: String) =
        record.name.contains(query, true) || record.key.contains(query, true) ||
            coursesByGrade[record.key].orEmpty().any { matchesQuery(it, query) }

    fun isDegree(course: PlannedCourse) = CourseRecord(sfxwkc = course.sfxwkc).degree ||
        gradesByCourse[course].orEmpty().any { !it.exempt && it.degree }

    fun hasPassed(course: PlannedCourse) = gradesByCourse[stages[course] ?: course].orEmpty().any { !it.exempt && it.passed }
}

internal fun analyzeTarget(progress: PlanProgress, plan: TeachingPlan, target: Double, degreeOnly: Boolean): TargetAnalysis {
    val stats = progress.stats
    val selected = if (degreeOnly) stats.degree else stats.all
    val completed = selected.totalCredits
    val degreeCourses = if (degreeOnly) progress.requirements.filter(progress::isDegree) else emptyList()
    val remainingCourses = degreeCourses.filterNot(progress::hasPassed)
    val remaining = if (degreeOnly) remainingCourses.sumOf(PlannedCourse::credits)
        else (plan.graduationCredits - completed).coerceAtLeast(0.0)
    val basis = if (degreeOnly) completed + remaining else plan.graduationCredits
    val required = if (remaining == 0.0 || basis == 0.0) null else
        (target * basis - (selected.gpa ?: 0.0) * completed) / remaining
    return TargetAnalysis(selected.gpa, completed, remaining, remainingCourses.size, basis, required,
        !degreeOnly || degreeCourses.isNotEmpty())
}
