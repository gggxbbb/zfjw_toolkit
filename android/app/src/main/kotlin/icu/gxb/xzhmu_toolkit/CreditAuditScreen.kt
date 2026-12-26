package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
internal fun CreditAuditScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, back: () -> Unit) {
    val audit = remember(data.plan, data.stats, data.creditRequirements) {
        CreditAudit(data.plan, data.stats ?: computeStats(emptyList()), data.creditRequirements)
    }
    var selected by rememberSaveable { mutableStateOf<CreditGroup?>(null) }
    var status by rememberSaveable { mutableStateOf<CreditStatus?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var checkingRequired by rememberSaveable { mutableStateOf(false) }
    val group = selected
    val courses = audit.entries.filter { group == null || it.belongsTo(group) }
    val filtered = courses.filter { status == null || it.status == status }
    val goal = data.planOverrides.graduationCredits
    val remaining = goal?.let { (it - audit.earnedCredits).coerceAtLeast(0.0) }
    ToolkitScreen("毕业学分核对", back, actions = {
        IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "设置学分要求") }
    }) { padding ->
        Content(padding, modifier = Modifier.testTag("学分核对内容")) {
            item {
                HeroCard {
                    Text("已获学分", style = MaterialTheme.typography.titleMedium)
                    Text(display(audit.earnedCredits, 1) + (goal?.let { " / ${display(it, 1)}" } ?: ""),
                        style = MaterialTheme.typography.headlineLarge)
                    if (goal != null && goal > 0) {
                        AnimatedProgress((audit.earnedCredits / goal).toFloat(), "已获学分进度")
                        Text(if (remaining == 0.0) "已达到总学分要求" else "距总学分要求还差 ${display(remaining, 1)} 学分")
                    }
                    if (audit.exemptCredits > 0) Text("含免修 ${display(audit.exemptCredits, 1)} 学分")
                    if (goal == null) Text("请按本专业培养方案填写毕业要求。选修课按规定的最低学分核对。")
                    if (goal == null) FilledTonalButton({ editing = true }) { Text("设置学分要求") }
                    if (audit.openRequirements.isNotEmpty()) {
                        FilledTonalButton({ checkingRequired = true }) {
                            Text("核对 ${audit.openRequirements.size} 门必修课")
                        }
                    }
                }
            }
            if (data.rawPlan == null || data.grades.isEmpty() || audit.entries.any { it.group == CreditGroup.Unknown }) item {
                ToolkitCard {
                    SecondaryText(if (data.rawPlan == null || data.grades.isEmpty()) "同步教学计划和成绩后可逐门核对。" else
                        "部分课程缺少课程性质，可同步最新数据或在教学计划中补充。")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ open(Destination.Sync) }) { Text("同步教务数据") }
                        TextButton({ open(Destination.ManagePlan) }) { Text("管理教学计划") }
                    }
                }
            }
            if (audit.summaries.isNotEmpty()) item {
                ToolkitCard {
                    Heading("分类学分")
                    SecondaryText("学位课与其他分类有重叠，总学分按有效成绩计算。")
                    for (summary in audit.summaries) {
                        HorizontalDivider()
                        val target = summary.target
                        val met = target != null && summary.earned >= target
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(summary.group.label, style = MaterialTheme.typography.titleSmall)
                                val basis = when {
                                    summary.group in data.creditRequirements -> "要求 ${display(target, 1)}"
                                    summary.listed > 0 -> "计划列出 ${display(summary.listed, 1)}"
                                    else -> "要求未设置"
                                }
                                SecondaryText("已获 ${display(summary.earned, 1)} · $basis")
                            }
                            if (target != null) StatusPill(if (met) "学分达标" else "差 ${display(summary.gap, 1)} 学分",
                                if (met) Meaning.Success else Meaning.Warning)
                        }
                        if (target != null && target > 0) AnimatedProgress((summary.earned / target).toFloat(),
                            "${summary.group.label}学分进度")
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Heading("课程明细 · ${filtered.size} 门")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(group == null, { selected = null; status = null }, { Text("全部类别") })
                        for (item in audit.summaries) FilterChip(group == item.group, {
                            selected = item.group
                            status = null
                        }, { Text(item.group.label) })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((key, rows) in courses.groupBy(AuditedCourse::status).toSortedMap()) {
                            FilterChip(status == key, { status = if (status == key) null else key },
                                { Text("${key.label} ${rows.size}") })
                        }
                    }
                }
            }
            if (filtered.isEmpty()) item { SecondaryText("此分类下暂无课程") }
            items(filtered) { AuditedCourseCard(it) }
        }
    }
    if (editing) RequirementEditor(data, model) { editing = false }
    if (checkingRequired) ToolkitBottomSheet("必修课核对", { checkingRequired = false }, scrollable = false) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (audit.openRequirements.isEmpty()) item { SecondaryText("计划内必修课已全部通过或免修") }
            items(audit.openRequirements) { AuditedCourseCard(it) }
        }
    }
}

@Composable
private fun AuditedCourseCard(item: AuditedCourse) {
    ToolkitCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            val meaning = when (item.status) {
                CreditStatus.Passed, CreditStatus.Exempt -> Meaning.Success
                CreditStatus.Review -> Meaning.Warning
                CreditStatus.Failed -> Meaning.Danger
                else -> Meaning.Neutral
            }
            StatusPill(item.status.label, meaning)
        }
        item.gradeName?.let { SecondaryText("成绩课程 · $it") }
        SecondaryText(listOfNotNull(item.group.label, "学位课".takeIf { item.degree },
            item.listed?.let { "计划 ${display(it, 1)}" }, "已获 ${display(item.earned, 1)} 学分").joinToString(" · "))
        if (item.detail.isNotBlank()) SecondaryText(item.detail)
    }
}

@Composable
private fun RequirementEditor(data: ToolkitData, model: ToolkitModel, dismiss: () -> Unit) {
    val groups = CreditGroup.entries.filterNot { it == CreditGroup.Unknown }
    var total by rememberSaveable { mutableStateOf(data.planOverrides.graduationCredits?.toString().orEmpty()) }
    var values by rememberSaveable { mutableStateOf(groups.map { data.creditRequirements[it]?.toString().orEmpty() }) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    EditorSheet("设置学分要求", dismiss, error, onSave = {
        val goal = total.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
        val parsed = values.map { it.trim().toDoubleOrNull()?.takeIf { n -> n.isFinite() && n >= 0 } }
        val invalid = values.indices.firstOrNull { values[it].isNotBlank() && parsed[it] == null }
        when {
            total.isNotBlank() && goal == null -> error = "毕业总学分须大于 0"
            invalid != null -> error = "${groups[invalid].label}学分须为非负数"
            else -> model.update({
                saveCreditRequirements(goal, groups.mapIndexedNotNull { i, g -> parsed[i]?.let { g to it } }.toMap())
            }, dismiss)
        }
    }) {
        SecondaryText("必修留空按计划所列学分计算。其他要求留空时只汇总学分。")
        InputField("毕业总学分", total, { total = it }, keyboard = KeyboardType.Decimal)
        groups.forEachIndexed { index, group ->
            InputField("${group.label}最低学分", values[index], { text ->
                values = values.mapIndexed { i, previous -> if (i == index) text else previous }
            }, keyboard = KeyboardType.Decimal)
        }
    }
}
