package icu.gxb.xzhmu_toolkit

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.Strictness
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.QuoteMode
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAccessor

internal enum class BackupTable(val section: String, val label: String, val fields: List<String>) {
    Profiles("profiles", "档案", listOf("id", "name", "createdAt", "rulePreset")),
    Snapshots("snapshots", "成绩快照", listOf("id", "profileId", "source", "capturedAt", "records")),
    Terms("terms", "课表学期", listOf("id", "label", "monday", "weeks", "checkedAt")),
    Versions("versions", "课表快照", listOf("id", "term", "capturedAt", "sessions")),
    Exams("exams", "考表学期", listOf("id", "label", "checkedAt", "exams")),
    Pending("pendingTimetables", "待设置的学期", listOf("id", "label", "capturedAt", "sessions")),
    Changes("academicChanges", "教务变化", listOf("id", "kind", "term", "action", "title", "capturedAt", "payload", "isRead")),
    Checks("syncChecks", "模块检查记录", listOf("id", "checkedAt", "summary")),
}

internal val timestamps = setOf("createdAt", "capturedAt", "checkedAt")
private const val backupFormat = "xzhmu-toolkit-backup"
private const val backupVersion = 4
private val strictJson = GsonBuilder().setStrictness(Strictness.STRICT).create()
private val backupDatePattern = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?(?:Z|[+-]\d{2}:\d{2})?""")

internal fun backupDate(value: String): TemporalAccessor {
    require(backupDatePattern.matches(value)) { "备份日期无效 $value" }
    val date = DateTimeFormatter.ISO_DATE_TIME.parse(value)
    require(date.get(ChronoField.YEAR) in 1900..2200) { "备份日期超出范围 $value" }
    return date
}

private fun TemporalAccessor.toLocalDateTime() = LocalDateTime.from(this)
internal fun TemporalAccessor.toLocalDate() = toLocalDateTime().toLocalDate()

internal fun timestamp(value: String): Instant {
    val date = backupDate(value)
    val local = date.toLocalDateTime()
    require(local.nano == 0) { "采集时间须使用秒精度" }
    return if (date.isSupported(ChronoField.OFFSET_SECONDS)) {
        local.toInstant(ZoneOffset.from(date))
    } else {
        local.atZone(ZoneId.systemDefault()).toInstant()
    }
}

internal class BackupDocument private constructor(private val root: JSONObject) {
    val data: JSONObject get() = root.getJSONObject("data")
    fun encode(): String = root.toString(2)

    companion object {
        fun create(data: JSONObject): BackupDocument = BackupDocument(jsonObject(
            "format" to backupFormat, "version" to backupVersion, "exportedAt" to
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString(),
            "appVersion" to BuildConfig.VERSION_NAME, "data" to data,
        ))

        fun parse(text: String): BackupDocument {
            val parsed = strictJson.fromJson(text, JsonElement::class.java)
            require(parsed?.isJsonObject == true) { "备份必须为 JSON 对象" }
            val root = JSONObject(parsed.toString())
            require(root.value("format") == backupFormat) { "文件格式须为徐医工具箱完整备份" }
            val version = root.integer("version", 2..backupVersion)
            backupDate(root.string("exportedAt", nonempty = true))
            root.string("appVersion", nonempty = true)
            val data = root.getJSONObject("data")
            if (version == 2) {
                for (table in listOf(BackupTable.Pending, BackupTable.Changes, BackupTable.Checks)) {
                    require(!data.has(table.section)) { "备份版本与数据不一致" }
                    data.put(table.section, JSONArray())
                }
            }
            root.put("version", backupVersion)
            data.checkKeys("备份数据", BackupTable.entries.map(BackupTable::section) + "preferences")
            val ids = BackupTable.entries.associateWith { table ->
                val unique = mutableSetOf<String>()
                for (row in data.getJSONArray(table.section).objects()) {
                    row.checkKeys(table.label, table.fields)
                    val id = row.string("id", nonempty = true)
                    require(unique.add(id)) { "${table.label}含有重复标识 $id" }
                    for (field in row.keys().asSequence().filter { it in timestamps }.toList()) {
                        row.put(field, timestamp(row.string(field)).toString())
                    }
                }
                unique
            }
            for (profile in data.getJSONArray("profiles").objects()) {
                profile.string("name")
                require(profile.value("rulePreset") == "xzhmu") { "备份须使用徐医成绩规则" }
            }
            for (snapshot in data.getJSONArray("snapshots").objects()) {
                require(snapshot.value("profileId") in ids.getValue(BackupTable.Profiles)) { "成绩快照引用了不存在的档案" }
                require(snapshot.value("source") in setOf("webview", "file", "manual")) { "无效的采集来源" }
                snapshot.getJSONArray("records").objects().forEach(::validateRecord)
            }
            for (term in data.getJSONArray("terms").objects()) {
                term.string("label", nonempty = true)
                term.integer("weeks", 1..60)
                val date = backupDate(term.string("monday"))
                require(!date.isSupported(ChronoField.OFFSET_SECONDS) && date.toLocalDate().dayOfWeek == DayOfWeek.MONDAY &&
                    date.toLocalDateTime().toLocalTime() == java.time.LocalTime.MIDNIGHT) { "学期起始日期须为本地周一零点" }
                term.put("monday", date.toLocalDate().toString() + "T00:00:00")
            }
            for (version in data.getJSONArray("versions").objects()) {
                require(version.value("term") in ids.getValue(BackupTable.Terms)) { "课表快照引用了不存在的学期" }
                version.getJSONArray("sessions").objects().forEach(::validateSession)
            }
            for (schedule in data.getJSONArray("exams").objects()) {
                schedule.string("label", nonempty = true)
                schedule.getJSONArray("exams").objects().forEach(::validateExam)
            }
            for (pending in data.getJSONArray("pendingTimetables").objects()) {
                require(pending.getString("id") !in ids.getValue(BackupTable.Terms)) { "学期已设置起始日期" }
                pending.string("label", nonempty = true)
                pending.getJSONArray("sessions").objects().forEach(::validateSession)
            }
            data.getJSONArray("academicChanges").objects().forEach(::validateAcademicChange)
            for (check in data.getJSONArray("syncChecks").objects()) {
                val id = check.getString("id")
                val kind = CaptureKind.valueOf(id.substringBefore('/'))
                if (kind == CaptureKind.Exams || kind == CaptureKind.Timetable) {
                    require(id.substringAfter('/', "").isNotBlank()) { "缺少同步学期" }
                } else require(id == kind.name) { "同步模块标识无效" }
                check.string("summary")
            }
            validatePreferences(data.getJSONObject("preferences"))
            return BackupDocument(root)
        }
    }
}

internal data class BackupPreview(
    val incoming: BackupDocument,
    val local: BackupDocument,
    val merged: JSONObject,
    val conflicts: List<String>,
    val added: Map<BackupTable, Int>,
    val skipped: Map<BackupTable, Int>,
)

internal fun previewBackup(incoming: BackupDocument, local: BackupDocument): BackupPreview {
    val merged = JSONObject()
    val conflicts = mutableListOf<String>()
    val added = mutableMapOf<BackupTable, Int>()
    val skipped = mutableMapOf<BackupTable, Int>()
    for (table in BackupTable.entries) {
        val rows = local.data.getJSONArray(table.section).objects().associateByTo(linkedMapOf()) { it.getString("id") }
        var newCount = 0
        var sameCount = 0
        for (row in incoming.data.getJSONArray(table.section).objects()) {
            val id = row.getString("id")
            val existing = rows[id]
            when {
                existing == null -> {
                    rows[id] = row
                    newCount++
                }
                canonical(row) == canonical(existing) -> sameCount++
                else -> conflicts.add("${table.label} $id 的内容不同")
            }
        }
        merged.put(table.section, JSONArray(rows.values))
        added[table] = newCount
        skipped[table] = sameCount
    }
    val terms = merged.getJSONArray("terms").objects().map { it.getString("id") }.toSet()
    for (pending in merged.getJSONArray("pendingTimetables").objects()) {
        if (pending.getString("id") in terms) conflicts.add("学期 ${pending.getString("id")} 的起始日期设置不同")
    }
    val localPreferences = local.data.getJSONObject("preferences")
    val incomingPreferences = incoming.data.getJSONObject("preferences")
    val settings = JSONObject()
    for ((key, label) in preferenceLabels) {
        val current = localPreferences.value(key)
        val next = incomingPreferences.value(key)
        if (current != null && next != null && canonical(current) != canonical(next)) {
            conflicts.add("$label 与本机不同")
        }
        settings.put(key, current ?: next ?: JSONObject.NULL)
    }
    merged.put("preferences", settings)
    return BackupPreview(incoming, local, merged, conflicts, added, skipped)
}

internal fun canonical(value: Any?): Any? = when (value) {
    is JSONObject -> value.keys().asSequence().associateWith { canonical(value.value(it)) }
    is JSONArray -> List(value.length()) { canonical(value.opt(it)) }
    is Number -> value.toString().toBigDecimal().stripTrailingZeros()
    JSONObject.NULL -> null
    else -> value
}

private fun JSONObject.checkKeys(label: String, required: Collection<String>, optional: List<String> = emptyList()) {
    val existing = keys().asSequence().toSet()
    require(existing.containsAll(required) && existing.all { it in required || it in optional }) {
        "$label 缺少字段或含不支持的字段"
    }
}

private fun JSONObject.string(key: String, nonempty: Boolean = false): String {
    val field = value(key)
    require(field is String && (!nonempty || field.isNotBlank())) { "$key 须为有效文本" }
    return field
}

private fun JSONObject.integer(key: String, range: IntRange): Int {
    val field = value(key)
    require(field is Int && field in range) { "$key 须为 ${range.first}–${range.last} 内的整数" }
    return field
}

private fun JSONObject.nonnegative(key: String) {
    val field = value(key)
    require(field is Number && field.toDouble().isFinite() && field.toDouble() >= 0) { "$key 须为非负数" }
}

private fun JSONObject.boolean(key: String) {
    require(value(key) is Boolean) { "$key 须为布尔值" }
}

private fun validateRecord(record: JSONObject) {
    record.checkKeys("成绩记录", recordFields, listOf("kcxzmc"))
    if (record.has("kcxzmc")) record.string("kcxzmc", nonempty = true)
    recordFields.filter { record.value(it) != null }.forEach { record.string(it) }
}

private fun validateExam(entry: JSONObject) {
    entry.checkKeys("考试", Exam.fields)
    Exam.fields.forEach { entry.string(it, nonempty = it == "name") }
    Exam.fromJson(entry)
}

private fun validateAcademicChange(row: JSONObject) {
    val kind = CaptureKind.valueOf(row.string("kind"))
    if (kind == CaptureKind.Exams || kind == CaptureKind.Timetable) row.string("term", nonempty = true)
    else require(row.value("term") == null) { "教务变化的学期无效" }
    row.string("title")
    row.boolean("isRead")
    val payload = row.getJSONObject("payload")
    payload.checkKeys("变化内容", listOf("before", "after", "details"))
    val details = payload.getJSONArray("details")
    require((0 until details.length()).all { details.get(it) is String }) { "变化说明须为文本" }
    val old = payload.value("before")
    val new = payload.value("after")
    require(old != null || new != null) { "缺少变化前后内容" }
    val action = if (old == null) "新增" else if (new == null) "取消" else "调整"
    require(row.value("action") == action) { "教务变化类型与内容不符" }
    for (value in listOfNotNull(old, new)) {
        require(value is JSONObject) { "教务记录须为对象" }
        when (kind) {
            CaptureKind.Grades -> validateRecord(value)
            CaptureKind.Exams -> validateExam(value)
            CaptureKind.Timetable -> validateSession(value)
            CaptureKind.Plan -> if (value.has("programName")) {
                value.checkKeys("教学计划", listOf("programName", "sourceId", "graduationCredits"))
                value.string("programName")
                value.nonnegative("graduationCredits")
                if (value.value("sourceId") != null) value.string("sourceId")
            } else validateCourse(value)
        }
    }
}

private fun validateSession(session: JSONObject) {
    val textFields = listOf("teacher", "location", "rawTitle", "rawTime", "group")
    session.checkKeys("课次", listOf("name", "week", "day", "start", "end", "teachingType", "adjusted") + textFields)
    session.string("name", nonempty = true)
    textFields.forEach { session.string(it) }
    session.integer("week", 1..60)
    session.integer("day", 1..7)
    val start = session.integer("start", 1..100)
    session.integer("end", start..100)
    session.boolean("adjusted")
    if (session.value("teachingType") != null) {
        val type = session.getJSONObject("teachingType")
        type.checkKeys("教学类型", listOf("symbol", "label", "known"))
        type.string("symbol")
        type.string("label")
        type.boolean("known")
    }
}

private fun validateCourse(course: JSONObject) {
    val fields = listOf("code", "name", "suggestedYear", "suggestedTerm", "sfxwkc")
    course.checkKeys("计划课程", fields + "credits", listOf("nature"))
    if (course.has("nature")) course.string("nature")
    fields.forEach { course.string(it) }
    course.nonnegative("credits")
}

private fun validatePreferences(settings: JSONObject) {
    val optional = listOf(showNonCurrentWeekCoursesFlag, showTimetableWeekendsFlag, creditRequirementsKey, visitPreparationsKey)
    settings.checkKeys("设置", preferenceLabels.keys - optional.toSet(), optional)
    for (key in preferenceLabels.keys) {
        if (settings.value(key) == null) continue
        when (key) {
            dynamicColorFlag, autoSyncOnLaunchFlag, keepSessionAliveFlag, backgroundSyncWifiOnlyFlag -> settings.boolean(key)
            showNonCurrentWeekCoursesFlag, showTimetableWeekendsFlag -> settings.boolean(key)
            autoSyncIntervalHoursKey -> require(settings.integer(key, 0..24) in syncIntervals) { "自动同步间隔无效" }
            lastSilentSyncAtKey -> {
                val value = settings.value(key)
                require(value is Int && value >= 0 || value is Long && value >= 0) { "最近一次静默检查须为非负整数" }
            }
            creditRequirementsKey -> readCreditRequirements(settings.getJSONObject(key))
            visitPreparationsKey -> readVisitPreparations(settings.getJSONObject(key))
            teachingPlanKey -> {
                val plan = settings.getJSONObject(key)
                plan.checkKeys("教学计划", listOf("programName", "graduationCredits", "courses"), listOf("sourceId", "savedAt"))
                plan.string("programName")
                plan.nonnegative("graduationCredits")
                plan.getJSONArray("courses").objects().forEach(::validateCourse)
                if (plan.has("sourceId")) plan.string("sourceId", nonempty = true)
                if (plan.has("savedAt")) plan.put("savedAt", timestamp(plan.string("savedAt")).toString())
            }
            recordOverridesKey, planOverridesKey -> validateOverrides(settings.getJSONObject(key), key == planOverridesKey)
            else -> settings.nonnegative(key)
        }
    }
}

private fun validateOverrides(overrides: JSONObject, plan: Boolean) {
    val optional = if (plan) listOf("programName", "graduationCredits") else emptyList()
    overrides.checkKeys("手动修改", listOf("patches", "additions"), optional)
    if (overrides.has("programName")) overrides.string("programName")
    if (overrides.has("graduationCredits")) overrides.nonnegative("graduationCredits")
    val additions = overrides.getJSONArray("additions").objects()
    additions.forEach { if (plan) validateCourse(it) else validateRecord(it) }
    val keyFields = if (plan) listOf("key") else listOf("courseKey", "xnm", "xqm")
    val editable = if (plan) PlanCoursePatch.fieldNames else RecordPatch.fieldNames
    val unique = mutableSetOf<List<String>>()
    for (patch in overrides.getJSONArray("patches").objects()) {
        patch.checkKeys("课程修改", keyFields + "deleted", editable)
        val key = keyFields.mapIndexed { index, field -> patch.string(field, nonempty = index == 0) }
        require(unique.add(key)) { "备份含有重复的课程修改" }
        patch.boolean("deleted")
        for (field in editable.filter(patch::has)) {
            if (field == "credits") patch.nonnegative(field) else patch.string(field)
        }
    }
}

private val csvHeaders = listOf(
    "课程代码", "课程名称", "学分", "绩点", "百分制成绩", "成绩", "成绩备注", "是否学位课", "学年码", "学期码", "学年名称", "学期名称",
)
private val csvFormula = Regex("^\\s*[=+@-]")

internal fun gradesCsv(records: List<CourseRecord>): ByteArray {
    val content = StringBuilder("\uFEFF")
    val format = CSVFormat.RFC4180.builder().setQuoteMode(QuoteMode.ALL).get()
    format.print(content).use { csv ->
        csv.printRecord(csvHeaders)
        records.forEach { record ->
            csv.printRecord(record.values().map { value ->
                val text = value.orEmpty()
                if (csvFormula.containsMatchIn(text) && text.trim().toDoubleOrNull() == null) "'$text" else text
            })
        }
    }
    return content.toString().toByteArray(Charsets.UTF_8)
}
