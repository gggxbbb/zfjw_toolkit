package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun AcademicScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, showHiddenGrades: () -> Unit) {
    ToolkitScreen("成绩", actions = {
        IconButton(onClick = { open(Destination.CaptureGrades) }) {
            Icon(Icons.Rounded.Download, "采集或导入成绩")
        }
    }) { padding -> GradesScreen(data, model, open, showHiddenGrades, padding) }
}

@Composable
private fun GradesScreen(
    data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, showHiddenGrades: () -> Unit, padding: PaddingValues,
) {
    var degreeOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var failingOnly by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(hashMapOf<String, Boolean>()) }
    var plansExpanded by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<GradeListEntry?>(null) }
    var correcting by remember { mutableStateOf(false) }
    var hiding by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val stats = remember(data.stats) { data.stats ?: computeStats(emptyList()) }
    val planned = remember(data.plan, stats) {
        val existing = stats.rows + stats.exempt
        val keys = existing.map(CourseRecord::key).toSet()
        val names = existing.map(CourseRecord::name).toSet()
        data.plan?.courses.orEmpty().filter { it.key !in keys && it.name !in names }.distinctBy(PlannedCourse::key)
    }
    val semesters = remember(stats, degreeOnly) { stats.semesters(degreeOnly).toMap() }
    val realSemesters = remember(stats) { stats.semesters(false).toMap() }
    val matchingTerm = query.trim()
    val filtering = matchingTerm.isNotEmpty() || degreeOnly || failingOnly
    val records = remember(data.grades, stats.selectedAttemptIndices, degreeOnly, failingOnly, matchingTerm) {
        data.grades.mapIndexedNotNull { index, record ->
            val matches = (!degreeOnly || record.degree) && (!failingOnly || (!record.exempt && !record.passed)) &&
                (record.name.contains(matchingTerm, ignoreCase = true) || record.key.contains(matchingTerm, ignoreCase = true))
            if (matches) GradeListEntry(record, superseded = index !in stats.selectedAttemptIndices) else null
        }.sortedByDescending { it.record.semesterOrder }.groupBy { it.record.semester }
    }
    val pending = remember(planned, stats, degreeOnly, matchingTerm) {
        planned.filter { (!degreeOnly || isDegreePlannedCourse(stats, it)) &&
            (it.name.contains(matchingTerm, true) || it.key.contains(matchingTerm, true)) }
    }
    val changeScope = { degreeOnly = !degreeOnly }
    BoxWithConstraints {
        val twoColumns = maxWidth >= 760.dp
        Content(padding, maxWidth = 1120.dp, modifier = Modifier.testTag("成绩内容")) {
            if (data.stats == null) item(key = "empty-grades") {
                EmptyStateCard("暂无成绩", "采集成绩后可查看绩点、学分和学期趋势。", Icons.Rounded.Assessment) {
                    Button(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                }
            }
            if (data.stats != null || data.plan != null) {
                item(key = "gpa-hero") { GpaHero(data, stats, degreeOnly, twoColumns, changeScope, open) }
            }
            if (data.stats != null) {
                val chart: @Composable () -> Unit = { GradeTrend(semesters, data.goals, degreeOnly, changeScope) }
                val distribution: @Composable () -> Unit = {
                    Distribution(if (degreeOnly) stats.degree.distribution else stats.all.distribution, degreeOnly, changeScope)
                }
                if (twoColumns) item(key = "wide-analytics") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) { GradeOverview(stats, data.gradeHistory.firstOrNull()) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { chart(); distribution() }
                    }
                } else {
                    item(key = "overview") { GradeOverview(stats, data.gradeHistory.firstOrNull()) }
                    item(key = "trend") { chart() }
                    item(key = "distribution") { distribution() }
                }
            }
            item(key = "filters") {
                if (data.grades.isNotEmpty()) {
                    GradeSectionHeading("单科成绩明细", degreeOnly, changeScope)
                    InputField(
                        "搜索课程名称或编号",
                        query,
                        { query = it },
                        leadingIcon = Icons.Rounded.Search,
                        imeAction = ImeAction.Search,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (data.grades.isNotEmpty()) {
                        FilterChip(failingOnly, { failingOnly = !failingOnly }, { Text("不及格") }, modifier = Modifier.semantics {
                            contentDescription = "仅看不及格课程"
                        })
                    }
                    TextButton(onClick = { open(Destination.ManageGrades) }) { Text("管理全部数据") }
                    TextButton(onClick = showHiddenGrades) { Text("查看已隐藏") }
                    if (data.plan == null) TextButton(onClick = { open(Destination.ManagePlan) }) { Text("管理教学计划") }
                }
            }
            if (data.plan != null) {
                item(key = "planned") { PendingPlanHeading(pending, plansExpanded) { plansExpanded = !plansExpanded } }
                if (plansExpanded) items(pending.size, key = { "planned-${pending[it].key}" }) { index ->
                    val course = pending[index]
                    ToolkitCard { DetailValue(course.name, "${display(course.credits, 1)} 学分") }
                }
            }
            if (records.isEmpty() && data.stats != null) item { Text("没有符合条件的成绩记录") }
            for ((semester, entries) in records) {
                val isExpanded = expanded[semester] ?: (semester == records.keys.first())
                item(key = "semester-$semester") {
                    val totals = realSemesters[semester]
                    ToolkitCard(onClick = { expanded = HashMap(expanded).apply { put(semester, !isExpanded) } }) {
                        ExpandHeading(semester, isExpanded)
                        val count = if (filtering) "筛选命中 ${entries.size} 门" else "${totals?.count ?: 0} 门"
                        Text("GPA ${display(totals?.gpa)} · $count · ${display(totals?.totalCredits ?: 0.0, 1)} 学分",
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (isExpanded) items(entries.size) { index ->
                    val entry = entries[index]
                    GradeRecordRow(entry) { focus.clearFocus(); selected = entry }
                }
            }
            if (stats.failing.isNotEmpty()) item { GradeWarnings("不及格课程", stats.failing, Meaning.Danger, Icons.Rounded.ErrorOutline) }
            if (stats.suspicious.isNotEmpty()) item { GradeWarnings("疑似异常成绩", stats.suspicious, Meaning.Warning, Icons.Rounded.WarningAmber) }
            if (stats.exempt.isNotEmpty()) item { GradeWarnings("免修课程", stats.exempt, Meaning.Info, Icons.Rounded.Info) }
        }
    }
    selected?.let { (record, superseded) ->
        val raw = data.rawGrades.firstOrNull { it.recordKey == record.recordKey }
        val patch = data.recordOverrides.patches.firstOrNull { it.key == record.recordKey }
        val close = { correcting = false; hiding = false; selected = null }
        if (correcting) GradeEditor(GradeRow(raw, record, patch), data, close) { overrides ->
            model.setting(recordOverridesKey, overrides.toJson(), close)
        } else ToolkitBottomSheet(
            title = record.name,
            dismiss = close,
            subtitle = listOf(record.key, record.semester).filter(String::isNotBlank).joinToString(" · "),
            footer = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { hiding = true }, modifier = Modifier.semantics { contentDescription = "隐藏记录" }) {
                        Text("隐藏记录", color = MaterialTheme.colorScheme.error)
                    }
                    Button(onClick = { correcting = true }, modifier = Modifier.weight(1f).semantics { contentDescription = "修正成绩或学分" }) {
                        Text("修正成绩/学分")
                    }
                }
            },
        ) {
            if (record.degree || record.exempt || superseded) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GradeBadges(record, superseded) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradeMetricTile("成绩", record.cj ?: display(record.score, 1), Modifier.weight(1f))
                GradeMetricTile("绩点", display(record.gradePoint), Modifier.weight(1f))
                GradeMetricTile("学分", display(record.credit, 1), Modifier.weight(1f))
            }
            val extraRows = buildList {
                if (!record.bfzcj.isNullOrBlank() && record.bfzcj != record.cj) add("百分制成绩" to record.bfzcj)
                if (!record.cjbz.isNullOrBlank()) add("备注" to record.cjbz)
            }
            if (extraRows.isNotEmpty()) {
                SheetCard {
                    extraRows.forEachIndexed { index, (label, value) ->
                        SheetInfoRow(label, value, divider = index > 0)
                    }
                }
            }
        }
        if (hiding) Confirm("隐藏记录", "隐藏后，此成绩记录将从统计中移除。", "确认隐藏", { hiding = false }) {
            val hidden = (patch ?: RecordPatch(record.recordKey, false, emptyMap())).copy(deleted = true)
            model.setting(recordOverridesKey, data.recordOverrides.withPatch(hidden).toJson(), close)
        }
    }
}

@Composable
private fun GradeMetricTile(label: String, value: String, modifier: Modifier) {
    SheetCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun GpaHero(data: ToolkitData, stats: GradeStats, degreeOnly: Boolean, wide: Boolean, toggle: () -> Unit, open: (Destination) -> Unit) {
    HeroCard {
        val summary: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GpaValue("总 GPA", stats.all.gpa, data.goals.getValue(Goal.TotalTarget), Modifier.weight(1f))
                GpaValue(
                    "学位 GPA",
                    stats.degree.gpa,
                    data.goals.getValue(Goal.DegreeTarget),
                    Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(onClick = toggle).semantics {
                        contentDescription = if (degreeOnly) "学位 GPA，查看全部课程" else "学位 GPA，仅看学位课"
                    },
                    interactive = true,
                    active = degreeOnly,
                )
            }
        }
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f)) { summary() }
            Column(Modifier.weight(1f)) { PlanGoalSummary(data, stats, degreeOnly, open) }
        } else {
            summary()
            PlanGoalSummary(data, stats, degreeOnly, open)
        }
    }
}

@Composable
private fun GpaValue(
    label: String,
    gpa: Double?,
    target: Double,
    modifier: Modifier,
    interactive: Boolean = false,
    active: Boolean = false,
) {
    val container = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.10f) else Color.Transparent
    Column(
        modifier.clip(MaterialTheme.shapes.small).background(container).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            if (interactive) Icon(Icons.Rounded.FilterList, null, Modifier.size(15.dp))
        }
        AnimatedNumericText(display(gpa), MaterialTheme.typography.displaySmall)
        if (gpa != null) {
            StatusPill(gpaDifference(gpa, target), if (gpa >= target) Meaning.Success else Meaning.Warning)
            if (target > 0) AnimatedProgress(
                (gpa / target).toFloat(),
                "$label 达成进度",
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f),
            )
        }
    }
}

@Composable
private fun GradeOverview(stats: GradeStats, latest: GradeHistoryEntry?) {
    var more by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoStatTile("加权平均分", display(stats.all.weightedAverage, 1), Icons.Rounded.Assessment, Modifier.weight(1f).fillMaxHeight()) {
                Text("算术均分 ${display(stats.all.average, 1)}", style = MaterialTheme.typography.bodySmall)
            }
            BentoStatTile("已获学分", display(stats.all.earnedCredits, 1), Icons.Rounded.School, Modifier.weight(1f).fillMaxHeight()) {
                Text("已修 ${display(stats.all.totalCredits, 1)} · 学位 ${display(stats.degree.earnedCredits, 1)}",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoStatTile("有效课程", "${stats.all.count} 门", Icons.AutoMirrored.Rounded.FactCheck, Modifier.weight(1f).fillMaxHeight()) {
                Text("学位 ${stats.degree.count} 门 · 修读 ${stats.attempts} 条", style = MaterialTheme.typography.bodySmall)
            }
            BentoStatTile("学业状态", if (stats.failing.isEmpty()) "全通过" else "${stats.failing.size} 门未通过",
                Icons.Rounded.CheckCircle, Modifier.weight(1f).fillMaxHeight(),
                meaning = if (stats.failing.isEmpty()) Meaning.Success else Meaning.Danger) {
                StatusPill("免修 ${stats.exempt.size} 门", Meaning.Info)
            }
        }
        TextButton(onClick = { more = !more }) {
            Text(if (more) "收起更多统计" else "展开更多统计")
            Icon(if (more) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
        }
        AnimatedVisibility(visible = more) {
            ToolkitCard {
                stats.all.highest?.let { DetailValue("最高分 · ${it.name}", display(it.score, 0)) }
                stats.all.lowest?.let { DetailValue("最低分 · ${it.name}", display(it.score, 0)) }
                DetailValue("非百分制", "${stats.all.nonNumeric} 门")
                latest?.let { DetailValue("最近采集", instantLabel(it.capturedAt)) }
            }
        }
    }
}

@Composable
private fun GradeTrend(semesters: Map<String, GradeAggregate>, goals: Map<Goal, Double>, degreeOnly: Boolean, toggle: () -> Unit) {
    ToolkitCard(Modifier.testTag("成绩趋势")) {
        GradeSectionHeading("学期 GPA 趋势", degreeOnly, toggle)
        val target = goals.getValue(if (degreeOnly) Goal.DegreeTarget else Goal.TotalTarget)
        val points = semesters.mapNotNull { (label, totals) -> totals.gpa?.let { label to it } }
        if (points.isNotEmpty()) SemesterChart(points, target)
        else Text("暂无学期数据")
    }
}

@Composable
private fun GradeSectionHeading(title: String, degreeOnly: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        FilterChip(degreeOnly, toggle, label = { Text("仅看学位课") }, modifier = Modifier.semantics {
            contentDescription = "$title：仅看学位课"
        })
    }
}

@Composable
private fun PendingPlanHeading(courses: List<PlannedCourse>, expanded: Boolean, toggle: () -> Unit) {
    ToolkitCard(onClick = toggle) {
        ExpandHeading("待修培养方案", expanded)
        Text("${courses.size} 门 · ${display(courses.sumOf(PlannedCourse::credits), 1)} 学分", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Distribution(counts: List<Int>, degreeOnly: Boolean, toggle: () -> Unit) {
    val total = counts.sum().coerceAtLeast(1)
    val colors = listOf(Meaning.Success, Meaning.Info, Meaning.Neutral, Meaning.Warning, Meaning.Danger)
    ToolkitCard {
        GradeSectionHeading("百分制成绩分布", degreeOnly, toggle)
        for ((index, label) in distributionLabels.withIndex()) {
            val count = counts[index]
            val fraction = count.toFloat() / total
            DetailValue(label, "$count 门 · ${(fraction * 100).roundToInt()}%")
            AnimatedProgress(fraction, "$label 分数段占比", colors[index].colors().accent)
        }
    }
}

private data class GradeListEntry(val record: CourseRecord, val superseded: Boolean)

@Composable
private fun GradeRecordRow(entry: GradeListEntry, open: () -> Unit) {
    val (record, superseded) = entry
    ToolkitCard(Modifier.semantics { contentDescription = "查看${record.name}成绩详情" }, onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(record.name, style = MaterialTheme.typography.titleMedium)
                if (record.degree || record.exempt || superseded) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { GradeBadges(record, superseded) }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val meaning = when {
                    record.exempt -> Meaning.Info
                    !record.passed -> Meaning.Danger
                    (record.score ?: 0.0) >= 90 -> Meaning.Success
                    else -> Meaning.Neutral
                }
                Text(record.score?.let { display(it, 0) } ?: record.cj.orEmpty(), color = meaning.colors().accent,
                    style = MaterialTheme.typography.titleLarge)
                Text("绩点 ${display(record.gradePoint)}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun GradeBadges(record: CourseRecord, superseded: Boolean) {
    if (record.degree) StatusPill("学位", Meaning.Info)
    if (record.exempt) StatusPill("免修", Meaning.Neutral)
    if (superseded) StatusPill("未计入统计")
}

@Composable
private fun ExpandHeading(label: String, expanded: Boolean, icon: ImageVector? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Icon(icon, null)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            if (expanded) "收起$label" else "展开$label")
    }
}

@Composable
private fun GradeWarnings(title: String, records: List<CourseRecord>, meaning: Meaning, icon: ImageVector) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val colors = meaning.colors()
    Surface(shape = MaterialTheme.shapes.medium, color = colors.container, contentColor = colors.onContainer,
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f))) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(onClick = { expanded = !expanded }, color = colors.container, contentColor = colors.onContainer,
                shape = MaterialTheme.shapes.small) {
                Row(Modifier.padding(8.dp)) { ExpandHeading("$title · ${records.size} 门", expanded, icon) }
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (record in records) {
                        HorizontalDivider(color = colors.accent.copy(alpha = 0.2f))
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            DetailValue(record.name, if (record.exempt) "${display(record.credit, 1)} 学分" else display(record.score, 0))
                        }
                    }
                }
            }
        }
    }
}
