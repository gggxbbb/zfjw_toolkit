package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal data class GradeRow(val raw: CourseRecord?, val record: CourseRecord, val patch: RecordPatch?) {
    val hidden get() = patch?.deleted == true
}

private data class PlanRow(val raw: PlannedCourse?, val course: PlannedCourse, val patch: PlanCoursePatch?) {
    val hidden get() = patch?.deleted == true
}

private val gradeRowSaver = listSaver<GradeRow?, String>(
    save = { row ->
        if (row == null) emptyList() else listOf(
            row.raw?.toJson()?.toString().orEmpty(),
            row.record.toJson().toString(),
            row.patch?.toJson()?.toString().orEmpty(),
        )
    },
    restore = { (raw, record, patch) ->
        GradeRow(
            raw.takeIf(String::isNotEmpty)?.let { CourseRecord.fromJson(JSONObject(it)) },
            CourseRecord.fromJson(JSONObject(record)),
            patch.takeIf(String::isNotEmpty)?.let { RecordPatch.fromJson(JSONObject(it)) },
        )
    },
)

private val planRowSaver = listSaver<PlanRow?, String>(
    save = { row ->
        if (row == null) emptyList() else listOf(
            row.raw?.toJson()?.toString().orEmpty(),
            row.course.toJson().toString(),
            row.patch?.toJson()?.toString().orEmpty(),
        )
    },
    restore = { (raw, course, patch) ->
        PlanRow(
            raw.takeIf(String::isNotEmpty)?.let { PlannedCourse.fromJson(JSONObject(it)) },
            PlannedCourse.fromJson(JSONObject(course)),
            patch.takeIf(String::isNotEmpty)?.let { PlanCoursePatch.fromJson(JSONObject(it)) },
        )
    },
)

private enum class ManagementFilter(val label: String) {
    All("全部"), Degree("学位课"), Edited("已修改"), Added("手动新增"), Hidden("已隐藏");

    fun includes(degree: Boolean, hidden: Boolean, modified: Boolean, added: Boolean) = when (this) {
        All -> true
        Degree -> degree && !hidden
        Edited -> modified && !hidden
        Added -> added
        Hidden -> hidden
    }
}

@Composable
internal fun ManagementScreen(data: ToolkitData, model: ToolkitModel, plan: Boolean, back: () -> Unit, initiallyHidden: Boolean = false) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(if (initiallyHidden) ManagementFilter.Hidden else ManagementFilter.All) }
    var gradeEditor by rememberSaveable(stateSaver = gradeRowSaver) { mutableStateOf<GradeRow?>(null) }
    var planEditor by rememberSaveable(stateSaver = planRowSaver) { mutableStateOf<PlanRow?>(null) }
    var planInfo by rememberSaveable { mutableStateOf(false) }
    val gradeRows = remember(data) {
        val patches = data.recordOverrides.patches.associateBy(RecordPatch::key)
        data.rawGrades.map { raw ->
            val patch = patches[raw.recordKey]
            GradeRow(raw, patch?.applyTo(raw) ?: raw, patch)
        } + data.recordOverrides.additions.map { GradeRow(null, it, patches[it.recordKey]) }
    }
    val planRows = remember(data) {
        val patches = data.planOverrides.patches.associateBy(PlanCoursePatch::key)
        data.rawPlan?.courses.orEmpty().map { raw ->
            val patch = patches[raw.key]
            PlanRow(raw, patch?.applyTo(raw) ?: raw, patch)
        } + data.planOverrides.additions.map { PlanRow(null, it, null) }
    }
    val term = query.trim()
    val busy = LocalBusy.current
    ToolkitScreen(if (plan) "教学计划管理" else "成绩管理", back, floatingActionButton = {
        val label = if (plan) "新增计划课程" else "新增成绩"
        ExtendedFloatingActionButton(
            text = { Text(label) },
            icon = { Icon(Icons.Rounded.Add, null) },
            modifier = Modifier.semantics { contentDescription = label },
            onClick = {
                if (!busy) {
                    if (plan) planEditor = PlanRow(null, PlannedCourse("", "", 0.0, "", "", ""), null)
                    else gradeEditor = GradeRow(null, CourseRecord(), null)
                }
            },
        )
    }) { padding ->
        Content(padding, bottomSpacing = 96.dp, modifier = Modifier.testTag("数据管理内容")) {
            if (plan) item { FilledTonalButton(onClick = { planInfo = true }, enabled = !busy) { Text("编辑计划信息") } }
            item { InputField("搜索课程", query, { query = it }, leadingIcon = Icons.Rounded.Search, imeAction = ImeAction.Search) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (choice in ManagementFilter.entries) {
                        FilterChip(filter == choice, onClick = { filter = choice }, label = { Text(choice.label) },
                            modifier = Modifier.semantics { contentDescription = "筛选${choice.label}" })
                    }
                }
            }
            if (plan) {
                val visible = planRows.filter {
                    filter.includes(CourseRecord(sfxwkc = it.course.sfxwkc).degree, it.hidden, it.patch != null, it.raw == null) &&
                        (it.course.name.contains(term, true) || it.course.code.contains(term, true))
                }
                if (visible.isEmpty()) item { Text("没有符合条件的计划课程") }
                for ((group, rows) in visible.groupBy {
                    val course = it.course
                    if (it.hidden) "已隐藏" else listOf(course.suggestedYear, course.suggestedTerm)
                        .filter(String::isNotBlank).joinToString(" · ").ifEmpty { "未设置建议学期" }
                }.toSortedMap()) {
                    item { Heading(group) }
                    items(rows.size) { index ->
                        val row = rows[index]
                        EditRow(row.course.name, "${display(row.course.credits, 1)} 学分", row.hidden, row.patch != null,
                            row.raw == null, CourseRecord(sfxwkc = row.course.sfxwkc).degree) { planEditor = row }
                    }
                }
            } else {
                val visible = gradeRows.filter {
                    filter.includes(it.record.degree, it.hidden, it.patch != null, it.raw == null) &&
                        (it.record.name.contains(term, true) || it.record.key.contains(term, true))
                }
                if (visible.isEmpty()) item { Text("没有符合条件的成绩记录") }
                val groups = visible.sortedByDescending { it.record.semesterOrder }
                    .groupBy { if (it.hidden) "已隐藏" else it.record.semester }
                for ((group, rows) in groups) {
                    item { Heading(group) }
                    items(rows.size) { index ->
                        val row = rows[index]
                        val record = row.record
                        val details = listOfNotNull(
                            record.cj?.takeIf(String::isNotBlank) ?: record.bfzcj,
                            record.credit?.let { "${display(it, 1)} 学分" },
                        ).joinToString(" · ")
                        EditRow(record.name, details, row.hidden, row.patch != null, row.raw == null, record.degree) { gradeEditor = row }
                    }
                }
            }
        }
    }

    gradeEditor?.let { row ->
        GradeEditor(row, data, dismiss = { gradeEditor = null }) { overrides ->
            model.setting(recordOverridesKey, overrides.toJson()) { gradeEditor = null }
        }
    }
    planEditor?.let { row ->
        PlanEditor(row, data.planOverrides, dismiss = { planEditor = null }) { overrides ->
            model.setting(planOverridesKey, overrides.toJson()) { planEditor = null }
        }
    }
    if (planInfo) {
        PlanInfoEditor(data, dismiss = { planInfo = false }) { overrides ->
            model.setting(planOverridesKey, overrides.toJson()) { planInfo = false }
        }
    }
}

@Composable
private fun EditRow(title: String, details: String, hidden: Boolean, modified: Boolean, added: Boolean, degree: Boolean, open: () -> Unit) {
    val busy = LocalBusy.current
    ToolkitCard(onClick = if (busy) null else open) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodyMedium)
        if (hidden || modified || added || degree) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (degree) StatusPill("学位", Meaning.Info)
            when {
                hidden -> StatusPill("已隐藏", Meaning.Neutral)
                added -> StatusPill("手动新增", Meaning.Success)
                modified -> StatusPill("已修改", Meaning.Warning)
            }
        }
    }
}

private val gradeEditFields = mapOf("cj" to "成绩", "bfzcj" to "百分制成绩", "xf" to "学分", "jd" to "绩点")
private val gradeIdentityFields = mapOf("kcmc" to "课程名称", "kch" to "课程代码", "xnmmc" to "学年", "xqmmc" to "学期")
private val yearCode = Regex("""\d{4}""")
private val termCode = Regex("""\d+""")
private val chineseTerms = mapOf("一" to "1", "二" to "2", "三" to "3")
private val gradeInputSaver = listSaver<SnapshotStateMap<String, String>, String>(
    save = { fields -> recordFields.map(fields::getValue) },
    restore = { values -> mutableStateMapOf(*recordFields.zip(values).toTypedArray()) },
)

@Composable
internal fun GradeEditor(row: GradeRow, data: ToolkitData, dismiss: () -> Unit, save: (RecordOverrides) -> Unit) {
    val overrides = data.recordOverrides
    val raw = row.raw
    val item = row.record
    val original = raw?.toJson()
    val newItem = raw == null && item.key.isEmpty()
    val input = rememberSaveable(row, saver = gradeInputSaver) {
        val json = item.toJson()
        mutableStateMapOf(*recordFields.map { it to json.text(it) }.toTypedArray())
    }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var degree by rememberSaveable { mutableStateOf(item.degree) }
    var manualPoint by rememberSaveable { mutableStateOf(row.patch?.fields?.containsKey("jd") == true || (raw == null && !item.jd.isNullOrBlank())) }
    var disposition by rememberSaveable { mutableStateOf<String?>(null) }

    if (disposition != null) {
        Confirm(
            checkNotNull(disposition),
            when (disposition) {
                "删除成绩" -> "此操作将删除手动新增的成绩记录。"
                "隐藏成绩" -> "隐藏后，这条成绩将从统计中移除。"
                else -> "此操作将移除这条成绩记录的手动修改。"
            },
            "确认", { disposition = null },
        ) {
            val next = when (disposition) {
                "恢复原始成绩" -> overrides.withPatch(RecordPatch(item.recordKey, false, emptyMap()))
                "隐藏成绩" -> overrides.withPatch(RecordPatch(item.recordKey, true, emptyMap()))
                else -> overrides.copy(additions = overrides.additions.filterNot { it.recordKey == item.recordKey })
            }
            save(next)
        }
    } else {
        EditorSheet(if (newItem) "新增成绩" else item.name, dismiss, error, confirm = if (row.hidden) "恢复" else "保存", onSave = {
            if (row.hidden) {
                save(overrides.withPatch(checkNotNull(row.patch).copy(deleted = false)))
                return@EditorSheet
            }
            val fields = input.mapValues { it.value.trim() }
            val invalid = listOf("bfzcj", "xf", "jd").firstOrNull { field ->
                val value = fields.getValue(field)
                value.isNotEmpty() && value.toDoubleOrNull()?.isFinite() != true
            }
            if (invalid != null) {
                error = "请填写有效的${gradeEditFields.getValue(invalid)}"
                return@EditorSheet
            }
            val next = if (raw == null) {
                if (fields.getValue("kcmc").isBlank() || (fields.getValue("cj").isBlank() && fields.getValue("bfzcj").isBlank())) {
                    error = "请填写课程名称和成绩"
                    return@EditorSheet
                }
                val year = fields.getValue("xnmmc")
                val term = fields.getValue("xqmmc")
                val existingTerm = data.rawGrades.firstOrNull { it.xnmmc == year && it.xqmmc == term }
                val record = CourseRecord.fromJson(jsonObject(
                    *fields.filterKeys { it in gradeEditFields || it in gradeIdentityFields }.toList().toTypedArray(),
                    "xnm" to (existingTerm?.xnm ?: yearCode.find(year)?.value.orEmpty()),
                    "xqm" to (existingTerm?.xqm ?: chineseTerms[term] ?: termCode.find(term)?.value.orEmpty()),
                    "sfxwkc" to if (degree) "是" else "否",
                ), captured = true)
                overrides.withAddition(record, item.recordKey)
            } else {
                val patch = gradeEditFields.keys.mapNotNull { key ->
                    fields.getValue(key).takeIf { it.isNotEmpty() && it != original?.text(key) }?.let { key to it }
                }.toMap().toMutableMap()
                if (degree != raw.degree) patch["sfxwkc"] = if (degree) "是" else "否"
                overrides.withPatch(RecordPatch(item.recordKey, false, patch))
            }
            save(next)
        }) {
            if (row.hidden) {
                Text("恢复后，这条成绩将重新计入统计。")
            } else {
                if (raw == null) for ((key, label) in gradeIdentityFields) {
                    InputField(label, input.getValue(key), { input[key] = it })
                }
                for ((key, label) in gradeEditFields) {
                    InputField(label, input.getValue(key), { value ->
                        input[key] = value
                        if (key == "jd") manualPoint = true
                        if ((key == "cj" || key == "bfzcj") && !manualPoint) {
                            val current = CourseRecord(cj = input["cj"], bfzcj = input["bfzcj"])
                            current.gradePoint?.let { input["jd"] = display(it, 1) }
                        }
                    }, keyboard = if (key == "cj") KeyboardType.Text else KeyboardType.Decimal)
                }
                if (manualPoint) TextButton(onClick = {
                    manualPoint = false
                    val course = CourseRecord(cj = input["cj"], bfzcj = input["bfzcj"])
                    input["jd"] = course.gradePoint?.let { display(it, 1) }.orEmpty()
                }) { Text("按成绩计算绩点") }
                DegreeSwitch(degree) { degree = it }
                if (row.patch != null) TextButton(onClick = { disposition = "恢复原始成绩" }) { Text("恢复原始成绩") }
                if (!newItem) TextButton(onClick = { disposition = if (raw == null) "删除成绩" else "隐藏成绩" }) {
                    Text(if (raw == null) "删除成绩" else "隐藏成绩", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun PlanEditor(row: PlanRow, overrides: PlanOverrides, dismiss: () -> Unit, save: (PlanOverrides) -> Unit) {
    val raw = row.raw
    val item = row.course
    val newItem = raw == null && item.key.isEmpty()
    var name by rememberSaveable { mutableStateOf(item.name) }
    var code by rememberSaveable { mutableStateOf(item.code) }
    var credits by rememberSaveable { mutableStateOf(if (newItem) "" else item.credits.toString()) }
    var year by rememberSaveable { mutableStateOf(item.suggestedYear) }
    var term by rememberSaveable { mutableStateOf(item.suggestedTerm) }
    var nature by rememberSaveable { mutableStateOf(item.nature) }
    var degree by rememberSaveable { mutableStateOf(CourseRecord(sfxwkc = item.sfxwkc).degree) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var disposition by rememberSaveable { mutableStateOf<String?>(null) }
    if (disposition != null) {
        Confirm(checkNotNull(disposition), when (disposition) {
            "删除课程" -> "此操作将删除手动新增的课程。"
            "隐藏课程" -> "隐藏后，这门课程将从目标分析中移除。"
            else -> "此操作将移除这门课程的手动修改。"
        }, "确认", { disposition = null }) {
            save(when (disposition) {
                "恢复原始课程" -> overrides.withPatch(PlanCoursePatch(item.key, false, emptyMap()))
                "隐藏课程" -> overrides.withPatch(PlanCoursePatch(item.key, true, emptyMap()))
                else -> overrides.copy(additions = overrides.additions.filterNot { it.key == item.key })
            })
        }
    } else {
        EditorSheet(if (newItem) "新增计划课程" else item.name, dismiss, error, confirm = if (row.hidden) "恢复" else "保存", onSave = {
            if (row.hidden) {
                save(overrides.withPatch(PlanCoursePatch(item.key, false, emptyMap())))
                return@EditorSheet
            }
            val parsed = number(credits)?.takeIf { it.isFinite() && it >= 0 }
            if ((credits.isNotBlank() && parsed == null) || (raw == null && (name.isBlank() || parsed == null || parsed <= 0))) {
                error = "请填写有效的课程名称和学分"
                return@EditorSheet
            }
            val degreeLabel = if (degree) "是" else "否"
            val next = if (raw == null) {
                overrides.withAddition(PlannedCourse(cleanField(code), name.trim(), checkNotNull(parsed), year.trim(), term.trim(),
                    degreeLabel, nature.trim()), item.key)
            } else {
                val fields = buildMap<String, Any> {
                    if (parsed != null && parsed != raw.credits) put("credits", parsed)
                    if (year.isNotBlank() && year.trim() != raw.suggestedYear) put("suggestedYear", year.trim())
                    if (term.isNotBlank() && term.trim() != raw.suggestedTerm) put("suggestedTerm", term.trim())
                    if (nature.trim() != raw.nature) put("nature", nature.trim())
                    if (degree != CourseRecord(sfxwkc = raw.sfxwkc).degree) put("sfxwkc", degreeLabel)
                }
                overrides.withPatch(PlanCoursePatch(item.key, false, fields))
            }
            save(next)
        }) {
            if (row.hidden) {
                Text("恢复后，这门课程将重新计入目标分析。")
            } else {
                if (raw == null) {
                    InputField("课程名称", name, { name = it })
                    InputField("课程代码", code, { code = it })
                }
                InputField("学分", credits, { credits = it }, keyboard = KeyboardType.Decimal)
                InputField("建议学年", year, { year = it })
                InputField("建议学期", term, { term = it })
                InputField("课程性质", nature, { nature = it })
                DegreeSwitch(degree) { degree = it }
                if (row.patch != null) TextButton(onClick = { disposition = "恢复原始课程" }) { Text("恢复原始课程") }
                if (!newItem) TextButton(onClick = { disposition = if (raw == null) "删除课程" else "隐藏课程" }) {
                    Text(if (raw == null) "删除课程" else "隐藏课程", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun PlanInfoEditor(data: ToolkitData, dismiss: () -> Unit, save: (PlanOverrides) -> Unit) {
    var name by rememberSaveable { mutableStateOf(data.plan?.programName.orEmpty()) }
    var credits by rememberSaveable { mutableStateOf(data.planOverrides.graduationCredits?.toString().orEmpty()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    EditorSheet("编辑计划信息", dismiss, error, onSave = {
        val value = number(credits)?.takeIf { it.isFinite() && it > 0 }
        if (credits.isNotBlank() && value == null) {
            error = "请填写有效的毕业学分"
        } else {
            save(data.planOverrides.copy(
                programName = name.trim().takeIf { it.isNotBlank() && it != data.rawPlan?.programName },
                graduationCredits = value,
            ))
        }
    }) {
        InputField("培养方案名称", name, { name = it })
        InputField("毕业学分", credits, { credits = it }, keyboard = KeyboardType.Decimal)
        if (data.planOverrides.programName != null || data.planOverrides.graduationCredits != null) {
            TextButton(onClick = { save(data.planOverrides.copy(programName = null, graduationCredits = null)) }) { Text("恢复原始计划信息") }
        }
    }
}

@Composable
private fun DegreeSwitch(checked: Boolean, change: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text("学位课程") },
        trailingContent = {
            Switch(checked, change, modifier = Modifier.semantics { contentDescription = "标记为学位课程" })
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
internal fun EditorSheet(
    title: String,
    dismiss: () -> Unit,
    error: String?,
    confirm: String = "保存",
    onSave: () -> Unit,
    form: @Composable () -> Unit,
) {
    val busy = LocalBusy.current
    ToolkitBottomSheet(title, dismiss, footer = {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
                TextButton(onClick = dismiss, enabled = !busy) { Text("取消") }
                Button(onClick = onSave, enabled = !busy) { Text(confirm) }
            }
        }
    }) { form() }
}
