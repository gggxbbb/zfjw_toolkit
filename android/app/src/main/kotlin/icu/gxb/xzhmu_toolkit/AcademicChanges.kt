package icu.gxb.xzhmu_toolkit

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@Entity(tableName = "pending_timetables")
internal data class PendingTimetable(
    @PrimaryKey val term: String, val label: String, val sessions: List<ClassSession>, val capturedAt: Long,
)

@Entity(tableName = "sync_checks")
internal data class SyncCheck(@PrimaryKey val scope: String, val checkedAt: Long, val summary: String)

@Entity(tableName = "academic_changes")
internal data class StoredChange(
    @PrimaryKey val id: String, val kind: String, val term: String?, val action: String,
    val title: String, val capturedAt: Long, val payload: String, val isRead: Boolean,
) {
    fun toChange(): AcademicChange {
        val body = JSONObject(payload)
        val module = CaptureKind.valueOf(kind)
        val lines = body.getJSONArray("details")
        return AcademicChange(id, module, term, action, title, List(lines.length(), lines::getString), capturedAt,
            body.optJSONObject("before"), body.optJSONObject("after"), isRead)
    }
}

internal data class AcademicChange(
    val id: String, val kind: CaptureKind, val term: String?, val action: String, val title: String,
    val details: List<String>, val capturedAt: Long, val before: JSONObject?, val after: JSONObject?,
    val isRead: Boolean,
) {
    val beforeSession = before?.takeIf { kind == CaptureKind.Timetable }?.let(ClassSession::fromJson)
    val afterSession = after?.takeIf { kind == CaptureKind.Timetable }?.let(ClassSession::fromJson)
    val beforeExam = before?.takeIf { kind == CaptureKind.Exams }?.let(Exam::fromJson)
    val afterExam = after?.takeIf { kind == CaptureKind.Exams }?.let(Exam::fromJson)
}

internal data class ChangeDetail(
    val title: String, val before: JSONObject?, val after: JSONObject?, val lines: List<String>,
) {
    fun stored(kind: CaptureKind, term: String?, at: Long): StoredChange {
        val action = when {
            before == null -> "新增"
            after == null -> "取消"
            else -> "调整"
        }
        val payload = jsonObject("before" to before, "after" to after, "details" to JSONArray(lines))
        return StoredChange(UUID.randomUUID().toString(), kind.name, term, action, title, at, payload.toString(), false)
    }
}

private fun <T, K> matchedChanges(
    old: List<T>, new: List<T>, key: (T) -> K, equivalent: (T, T) -> Boolean = { a, b -> a == b },
): List<Pair<T?, T?>> {
    val oldGroups = old.groupBy(key)
    val newGroups = new.groupBy(key)
    return buildList {
        for (identity in oldGroups.keys + newGroups.keys) {
            val previous = oldGroups[identity].orEmpty()
            val remaining = newGroups[identity].orEmpty().toMutableList()
            val removed = previous.filter { oldRow ->
                val index = remaining.indexOfFirst { equivalent(oldRow, it) }
                if (index >= 0) remaining.removeAt(index)
                index < 0
            }
            if (removed.size == 1 && remaining.size == 1) {
                add(removed.single() to remaining.single())
            } else {
                removed.forEach { add(it to null) }
                remaining.forEach { add(null to it) }
            }
        }
    }
}

private fun differences(before: JSONObject?, after: JSONObject?, labels: Map<String, String>): List<String> =
    labels.mapNotNull { (key, label) ->
        val old = before?.value(key)?.toString().orEmpty()
        val new = after?.value(key)?.toString().orEmpty()
        when {
            old == new -> null
            before == null -> "$label $new"
            after == null -> "$label $old"
            else -> "$label ${old.ifBlank { "未提供" }} → ${new.ifBlank { "未提供" }}"
        }
    }

private val gradeLabels = mapOf("cj" to "成绩", "bfzcj" to "百分制成绩", "jd" to "课程绩点", "cjbz" to "成绩备注",
    "xf" to "学分", "sfxwkc" to "学位课", "kcmc" to "课程名称", "kch" to "课程代码",
    "xnmmc" to "学年", "xqmmc" to "学期", "xnm" to "学年代码", "xqm" to "学期代码")
private val examLabels = mapOf("time" to "考试时间", "campus" to "校区", "venue" to "考场", "method" to "考试方式",
    "note" to "备注", "examName" to "考试名称", "name" to "课程名称", "code" to "课程代码")
private val planLabels = mapOf("name" to "课程名称", "credits" to "学分", "suggestedYear" to "建议修读学年",
    "suggestedTerm" to "建议修读学期", "sfxwkc" to "学位课", "code" to "课程代码", "nature" to "课程性质")

private fun gradePeriodKey(
    records: List<CourseRecord>, code: (CourseRecord) -> String?, label: (CourseRecord) -> String?,
): (CourseRecord) -> String {
    val labelCodes = records.mapNotNull {
        val id = cleanField(code(it))
        val text = cleanField(label(it))
        if (id.isEmpty() || text.isEmpty()) null else text to id
    }.groupBy({ it.first }, { it.second }).mapValues { it.value.distinct().singleOrNull() }
    return { record ->
        val text = cleanField(label(record))
        val id = cleanField(code(record)).ifEmpty { labelCodes[text].orEmpty() }
        if (id.isEmpty()) "名称/$text" else "代码/$id"
    }
}

internal fun gradeChanges(before: List<CourseRecord>, after: List<CourseRecord>, overrides: RecordOverrides): List<ChangeDetail> {
    val records = before + after
    val year = gradePeriodKey(records, CourseRecord::xnm, CourseRecord::xnmmc)
    val term = gradePeriodKey(records, CourseRecord::xqm, CourseRecord::xqmmc)
    val changed = matchedChanges(before, after, { RecordKey(it.key, year(it), term(it)) }) { a, b ->
        a == b || a.values().map { it.orEmpty() } == b.values().map { it.orEmpty() }
    }
    if (changed.isEmpty()) return emptyList()
    val previous = computeStats(overrides.applyTo(before))
    val current = computeStats(overrides.applyTo(after))
    val gpa = buildList {
        fun compare(label: String, old: Double?, new: Double?) {
            val digits = (2..6).firstOrNull { display(old, it) != display(new, it) } ?: return
            add("本次同步$label ${display(old, digits)} → ${display(new, digits)}")
        }
        compare("总 GPA", previous.all.gpa, current.all.gpa)
        compare("学位 GPA", previous.degree.gpa, current.degree.gpa)
    }
    return changed.map { (old, new) ->
        val oldRecord = old?.toJson()
        val newRecord = new?.toJson()
        ChangeDetail((new ?: checkNotNull(old)).name, oldRecord, newRecord, differences(oldRecord, newRecord, gradeLabels) + gpa)
    }
}

internal fun examChanges(before: List<Exam>, after: List<Exam>): List<ChangeDetail> =
    matchedChanges(before, after, { listOf(it.code.ifBlank { it.name }, it.examName) }).map { (old, new) ->
        val a = old?.toJson()
        val b = new?.toJson()
        ChangeDetail((new ?: checkNotNull(old)).name, a, b, differences(a, b, examLabels))
    }

internal fun teachingPlanChanges(old: TeachingPlan, new: TeachingPlan): List<ChangeDetail> = buildList {
    fun header(plan: TeachingPlan) = jsonObject("programName" to plan.programName, "graduationCredits" to plan.graduationCredits,
        "sourceId" to plan.sourceId)
    val a = header(old)
    val b = header(new)
    val fields = differences(a, b, mapOf("programName" to "专业", "graduationCredits" to "毕业学分"))
    if (fields.isNotEmpty()) add(ChangeDetail("教学计划", a, b, fields))
    val courses = matchedChanges(old.courses, new.courses, PlannedCourse::key) { before, after ->
        before == after || before.nature.isBlank() && before.copy(nature = after.nature) == after
    }
    for ((oldCourse, newCourse) in courses) {
        val before = oldCourse?.toJson()
        val after = newCourse?.toJson()
        add(ChangeDetail((newCourse ?: checkNotNull(oldCourse)).name, before, after, differences(before, after, planLabels)))
    }
}

internal fun timetableChanges(old: List<ClassSession>, new: List<ClassSession>) = diffTimetable(old, new).map {
    ChangeDetail(it.course.name, it.before?.toJson(), it.after?.toJson(), it.details)
}
