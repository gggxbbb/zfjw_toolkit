package icu.gxb.xzhmu_toolkit

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

internal fun jsonObject(vararg fields: Pair<String, Any?>) =
    JSONObject().apply { fields.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } }

internal fun JSONArray.objects() = List(length(), ::getJSONObject)
internal fun JSONObject.value(key: String): Any? = opt(key).takeUnless { it == JSONObject.NULL }
internal fun JSONObject.text(key: String) = value(key)?.toString().orEmpty()

private val invisibleCharacters = Regex("[\\p{Cf}\\p{Zs}]")
internal fun cleanField(value: String?) = value.orEmpty().replace(invisibleCharacters, "").trim()
internal fun number(value: String?) = cleanField(value).toDoubleOrNull()

internal val recordFields = listOf(
    "kch", "kcmc", "xf", "jd", "bfzcj", "cj", "cjbz", "sfxwkc", "xnm", "xqm", "xnmmc", "xqmmc",
)

internal data class CourseRecord(
    val kch: String? = null,
    val kcmc: String? = null,
    val xf: String? = null,
    val jd: String? = null,
    val bfzcj: String? = null,
    val cj: String? = null,
    val cjbz: String? = null,
    val sfxwkc: String? = null,
    val xnm: String? = null,
    val xqm: String? = null,
    val xnmmc: String? = null,
    val xqmmc: String? = null,
    val kcxzmc: String? = null,
) {
    val key get() = kch?.takeIf(String::isNotEmpty) ?: kcmc.orEmpty()
    val name get() = kcmc?.takeIf(String::isNotBlank) ?: key
    val credit get() = number(xf)
    val score get() = number(bfzcj) ?: number(cj)
    val gradePoint get() = number(jd) ?: score?.let { if (it >= 60) (it - 50) / 10 else 0.0 }
    val degree get() = sfxwkc.orEmpty().contains("是") || cleanField(sfxwkc) in degreeYes
    // 徐医重修报名中的“免修不免考”仍需按考试结果取得学分。
    val exempt get() = isExemption(cj) || isExemption(cjbz)
    val passed get() = number(jd)?.let { it > 0 } ?: score?.let { it >= 60 }
        ?: (cj ?: bfzcj).orEmpty().trim().let { it in passTexts }
    val semester get() = "${xnmmc ?: "?"} 第${xqmmc ?: "?"}学期"
    val semesterOrder get() = (xnm?.toDoubleOrNull()?.toInt() ?: 0) * 100 +
        (xqm?.toDoubleOrNull()?.toInt() ?: 0)
    val recordKey get() = RecordKey(key, xnm.orEmpty(), xqm.orEmpty())

    fun values() = listOf(kch, kcmc, xf, jd, bfzcj, cj, cjbz, sfxwkc, xnm, xqm, xnmmc, xqmmc)
    fun toJson() = jsonObject(*recordFields.zip(values()).toTypedArray()).apply {
        kcxzmc?.let { put("kcxzmc", it) }
    }

    companion object {
        private val degreeYes = setOf("1", "true", "Y", "y", "yes")
        private val passTexts = setOf("合格", "通过", "优秀", "良好", "中等", "及格")

        private fun isExemption(text: String?): Boolean {
            if (text == null || "免修" !in text) return false
            return "不免考" !in cleanField(text)
        }

        fun fromJson(json: JSONObject, captured: Boolean = false): CourseRecord {
            fun field(key: String) = if (captured) cleanField(json.text(key)) else json.value(key) as String?
            return CourseRecord(
                field("kch"), field("kcmc"), field("xf"), field("jd"), field("bfzcj"), field("cj"),
                field("cjbz"), field("sfxwkc"), field("xnm"), field("xqm"), field("xnmmc"), field("xqmmc"),
                field("kcxzmc")?.takeIf(String::isNotBlank),
            )
        }
    }
}

internal data class RecordKey(val courseKey: String, val xnm: String, val xqm: String) {
    companion object {
        fun fromJson(json: JSONObject) = RecordKey(json.text("courseKey"), json.text("xnm"), json.text("xqm"))
    }
}

internal data class RecordPatch(val key: RecordKey, val deleted: Boolean, val fields: Map<String, String>) {
    fun applyTo(record: CourseRecord) = record.copy(
        cj = fields["cj"] ?: record.cj, bfzcj = fields["bfzcj"] ?: record.bfzcj,
        xf = fields["xf"] ?: record.xf, jd = fields["jd"] ?: record.jd, sfxwkc = fields["sfxwkc"] ?: record.sfxwkc,
    )

    fun toJson() = jsonObject(
        "courseKey" to key.courseKey, "xnm" to key.xnm, "xqm" to key.xqm, "deleted" to deleted,
        *fields.toList().toTypedArray(),
    )

    companion object {
        val fieldNames = listOf("cj", "bfzcj", "xf", "jd", "sfxwkc")
        fun fromJson(json: JSONObject) = RecordPatch(
            RecordKey.fromJson(json), json.optBoolean("deleted"),
            fieldNames.mapNotNull { field -> (json.value(field) as String?)?.let { field to it } }.toMap(),
        )
    }
}

internal data class RecordOverrides(
    val patches: List<RecordPatch> = emptyList(),
    val additions: List<CourseRecord> = emptyList(),
) {
    fun applyTo(records: List<CourseRecord>): List<CourseRecord> {
        val byKey = patches.associateBy(RecordPatch::key)
        return records.mapNotNull { record ->
            val patch = byKey[record.recordKey]
            if (patch?.deleted == true) null else patch?.applyTo(record) ?: record
        } + additions.filterNot { byKey[it.recordKey]?.deleted == true }
    }

    fun withPatch(patch: RecordPatch) = copy(patches = patches.filterNot { it.key == patch.key } +
        listOfNotNull(patch.takeIf { it.deleted || it.fields.isNotEmpty() }))
    fun withAddition(record: CourseRecord, previousKey: RecordKey = record.recordKey) =
        copy(additions = additions.filterNot { it.recordKey == previousKey || it.recordKey == record.recordKey } + record)
    fun toJson() = if (patches.isEmpty() && additions.isEmpty()) null else jsonObject(
        "patches" to JSONArray(patches.map(RecordPatch::toJson)),
        "additions" to JSONArray(additions.map(CourseRecord::toJson)),
    )

    companion object {
        fun fromJson(json: JSONObject?) = RecordOverrides(
            json?.optJSONArray("patches")?.objects().orEmpty().map(RecordPatch::fromJson),
            json?.optJSONArray("additions")?.objects().orEmpty().map { CourseRecord.fromJson(it, captured = true) },
        )
    }
}

internal data class PlannedCourse(
    val code: String,
    val name: String,
    val credits: Double,
    val suggestedYear: String,
    val suggestedTerm: String,
    val sfxwkc: String,
    val nature: String = "",
) {
    val key get() = code.ifEmpty { name }
    fun toJson() = jsonObject(
        "code" to code, "name" to name, "credits" to credits, "suggestedYear" to suggestedYear,
        "suggestedTerm" to suggestedTerm, "sfxwkc" to sfxwkc,
    ).apply { if (nature.isNotBlank()) put("nature", nature) }

    companion object {
        fun fromCapture(json: JSONObject): PlannedCourse {
            fun field(vararg keys: String) = cleanField(keys.firstNotNullOfOrNull { json.value(it)?.toString() })
            return PlannedCourse(
                field("kch", "kch_id", "kcdm"), field("kcmc", "kcmc_id"),
                number(field("xf", "xf_id")) ?: 0.0, field("jyxdxnm", "jynj", "jxzxjhnj"),
                field("jyxdxqm", "jyxq", "jxzxjhxq"), field("sfxwkc", "sfxwkc_id", "sfxw", "zyzgkcbj"),
                field("kcxzmc", "xfyqjdmc"),
            )
        }

        fun fromJson(json: JSONObject) = PlannedCourse(
            json.text("code"), json.text("name"), json.optDouble("credits", 0.0), json.text("suggestedYear"),
            json.text("suggestedTerm"), json.text("sfxwkc"), json.text("nature"),
        )
    }
}

internal data class TeachingPlan(
    val programName: String, val graduationCredits: Double, val courses: List<PlannedCourse>, val sourceId: String? = null,
    val savedAt: Long? = null,
) {
    fun toJson() = jsonObject(
        "programName" to programName, "graduationCredits" to graduationCredits,
        "courses" to JSONArray(courses.map(PlannedCourse::toJson)),
    ).apply {
        sourceId?.let { put("sourceId", it) }
        savedAt?.let { put("savedAt", Instant.ofEpochSecond(it).toString()) }
    }

    companion object {
        fun fromJson(json: JSONObject) = TeachingPlan(
            json.text("programName"), json.optDouble("graduationCredits", 0.0),
            json.optJSONArray("courses")?.objects().orEmpty().map(PlannedCourse::fromJson),
            json.value("sourceId") as String?,
            (json.value("savedAt") as String?)?.let { Instant.parse(it).epochSecond },
        )
    }
}

internal data class PlanCoursePatch(val key: String, val deleted: Boolean, val fields: Map<String, Any>) {
    fun applyTo(course: PlannedCourse) = course.copy(
        credits = (fields["credits"] as Number?)?.toDouble() ?: course.credits,
        sfxwkc = fields["sfxwkc"] as String? ?: course.sfxwkc,
        suggestedYear = fields["suggestedYear"] as String? ?: course.suggestedYear,
        suggestedTerm = fields["suggestedTerm"] as String? ?: course.suggestedTerm,
        nature = fields["nature"] as String? ?: course.nature,
    )

    fun toJson() = jsonObject("key" to key, "deleted" to deleted, *fields.toList().toTypedArray())

    companion object {
        val fieldNames = listOf("credits", "sfxwkc", "suggestedYear", "suggestedTerm", "nature")
        fun fromJson(json: JSONObject) = PlanCoursePatch(
            json.text("key"), json.optBoolean("deleted"),
            fieldNames.mapNotNull { field -> json.value(field)?.let { field to it } }.toMap(),
        )
    }
}

internal data class PlanOverrides(
    val programName: String? = null,
    val graduationCredits: Double? = null,
    val patches: List<PlanCoursePatch> = emptyList(),
    val additions: List<PlannedCourse> = emptyList(),
) {
    fun applyTo(plan: TeachingPlan): TeachingPlan {
        val byKey = patches.associateBy(PlanCoursePatch::key)
        val courses = plan.courses.mapNotNull { course ->
            val patch = byKey[course.key]
            if (patch?.deleted == true) null else patch?.applyTo(course) ?: course
        } + additions
        return plan.copy(programName = programName ?: plan.programName, graduationCredits = graduationCredits ?: plan.graduationCredits,
            courses = courses)
    }

    fun withPatch(patch: PlanCoursePatch) = copy(patches = patches.filterNot { it.key == patch.key } +
        listOfNotNull(patch.takeIf { it.deleted || it.fields.isNotEmpty() }))
    fun withAddition(course: PlannedCourse, previousKey: String = course.key) =
        copy(additions = additions.filterNot { it.key == previousKey || it.key == course.key } + course)
    fun toJson(): JSONObject? {
        if (programName == null && graduationCredits == null && patches.isEmpty() && additions.isEmpty()) return null
        return jsonObject(
            "patches" to JSONArray(patches.map(PlanCoursePatch::toJson)),
            "additions" to JSONArray(additions.map(PlannedCourse::toJson)),
        ).apply {
            programName?.let { put("programName", it) }
            graduationCredits?.let { put("graduationCredits", it) }
        }
    }

    companion object {
        fun fromJson(json: JSONObject?) = PlanOverrides(
            json?.value("programName") as String?, (json?.value("graduationCredits") as Number?)?.toDouble(),
            json?.optJSONArray("patches")?.objects().orEmpty().map(PlanCoursePatch::fromJson),
            json?.optJSONArray("additions")?.objects().orEmpty().map(PlannedCourse::fromJson),
        )
    }
}
