package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Storage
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun AcademicScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit) {
    val target = model.academicTargetTab
    val state = rememberSaveableStateHolder()
    ToolkitScreen("学业", actions = {
        IconButton(onClick = { open(if (target) Destination.CapturePlan else Destination.CaptureGrades) }) {
            Icon(Icons.Rounded.CloudDownload, if (target) "采集教学计划" else "采集成绩")
        }
        IconButton(onClick = { open(if (target) Destination.ManagePlan else Destination.ManageGrades) }) {
            Icon(Icons.Rounded.Storage, "数据管理")
        }
    }) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 840.dp).padding(horizontal = 16.dp)) {
                    ChoiceBar(listOf("成绩", "目标分析"), if (target) 1 else 0) { model.academicTargetTab = it == 1 }
                }
            }
            Box(Modifier.weight(1f)) {
                state.SaveableStateProvider(target) {
                    if (target) TargetScreen(data, open) else GradesScreen(data, open)
                }
            }
        }
    }
}
private enum class GradeFilter(val label: String) { All("全部"), Degree("学位课"), Failing("不及格") }

@Composable
private fun GradesScreen(
    data: ToolkitData, open: (Destination) -> Unit,
) {
    var degreeOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(GradeFilter.All) }
    var expanded by rememberSaveable { mutableStateOf(hashMapOf<String, Boolean>()) }
    var selected by remember { mutableStateOf<CourseRecord?>(null) }
    val stats = data.stats
    val semesters = remember(stats, degreeOnly) { stats?.semesters(degreeOnly).orEmpty().toMap() }
    val filtering = query.isNotBlank() || filter != GradeFilter.All
    val records = remember(data.grades, degreeOnly, filter, query) {
        val term = query.trim()
        data.grades.filter {
            (!degreeOnly || it.degree) && (filter != GradeFilter.Degree || it.degree) &&
                (filter != GradeFilter.Failing || (!it.exempt && !it.passed)) &&
                (it.name.contains(term, ignoreCase = true) || it.key.contains(term, ignoreCase = true))
        }.sortedByDescending(CourseRecord::semesterOrder).groupBy(CourseRecord::semester)
    }
    Content(PaddingValues(), modifier = Modifier.testTag("成绩内容")) {
        if (stats == null) {
            item {
                EmptyStateCard("暂无成绩", "采集成绩后可查看绩点、学分和学期趋势。", Icons.Rounded.Assessment) {
                    Button(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                }
            }
        } else {
            item { GpaHero(stats, data.goals) }
            item { GradeOverview(stats, data.gradeHistory.firstOrNull()) }
            item { ChoiceBar(listOf("全部课程", "学位课程"), if (degreeOnly) 1 else 0) { degreeOnly = it == 1 } }
            item {
                ToolkitCard {
                    Heading("学期 GPA 趋势")
                    val target = data.goals.getValue(if (degreeOnly) Goal.DegreeTarget else Goal.TotalTarget)
                    val points = semesters.mapNotNull { (label, totals) -> totals.gpa?.let { label to it } }
                    if (points.isNotEmpty()) SemesterChart(points, target)
                    if (semesters.isEmpty()) Text("暂无学期数据")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((semester, totals) in semesters) {
                            StatusPill("${shortSemester(semester)} · ${display(totals.gpa)} GPA", Meaning.Info)
                        }
                    }
                }
            }
            item { Distribution(if (degreeOnly) stats.degree.distribution else stats.all.distribution) }
            item {
                Heading("单科成绩明细")
                InputField("搜索课程名称或编号", query, { query = it })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (choice in GradeFilter.entries) FilterChip(filter == choice, { filter = choice }, { Text(choice.label) })
                }
            }
            if (records.isEmpty()) item { Text("没有符合条件的成绩记录") }
            for ((semester, entries) in records) {
                val isExpanded = expanded[semester] ?: (semester == records.keys.first())
                item(key = "semester-$semester") {
                    val totals = semesters[semester]
                    ToolkitCard(onClick = { expanded = HashMap(expanded).apply { put(semester, !isExpanded) } }) {
                        ExpandHeading(semester, isExpanded)
                        val count = if (filtering) "筛选命中 ${entries.size} 门" else "${totals?.count ?: 0} 门"
                        Text("GPA ${display(totals?.gpa)} · $count · ${display(totals?.totalCredits ?: 0.0, 1)} 学分",
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (isExpanded) items(entries.size) { index -> GradeRecordRow(entries[index]) { selected = entries[index] } }
            }
            if (stats.failing.isNotEmpty()) item { GradeWarnings("不及格课程", stats.failing, Meaning.Danger, Icons.Rounded.ErrorOutline) }
            if (stats.suspicious.isNotEmpty()) item { GradeWarnings("疑似异常成绩", stats.suspicious, Meaning.Warning, Icons.Rounded.WarningAmber) }
            if (stats.exempt.isNotEmpty()) item { GradeWarnings("免修课程", stats.exempt, Meaning.Info, Icons.Rounded.Info) }
        }
    }
    selected?.let { record ->
        ToolkitBottomSheet("成绩记录", { selected = null }) {
            Heading(record.name)
            Text(listOf(record.key, record.semester).filter(String::isNotBlank).joinToString(" · "))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GradeBadges(record) }
            DetailValue("成绩", record.cj ?: display(record.score, 1))
            if (!record.bfzcj.isNullOrBlank() && record.bfzcj != record.cj) DetailValue("百分制成绩", record.bfzcj)
            DetailValue("绩点", display(record.gradePoint))
            DetailValue("学分", display(record.credit, 1))
            if (!record.cjbz.isNullOrBlank()) DetailValue("备注", record.cjbz)
            Button(onClick = { selected = null; open(Destination.ManageGrades) }) { Text("去数据管理编辑") }
        }
    }
}

@Composable
private fun GpaHero(stats: GradeStats, goals: Map<Goal, Double>) {
    HeroCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GpaValue("总 GPA", stats.all.gpa, goals.getValue(Goal.TotalTarget), Modifier.weight(1f))
            GpaValue("学位 GPA", stats.degree.gpa, goals.getValue(Goal.DegreeTarget), Modifier.weight(1f))
        }
    }
}

@Composable
private fun GpaValue(label: String, gpa: Double?, target: Double, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(display(gpa), style = MaterialTheme.typography.displaySmall)
        if (gpa != null) {
            StatusPill(gpaDifference(gpa, target), if (gpa >= target) Meaning.Success else Meaning.Warning)
            if (target > 0) AnimatedProgress((gpa / target).toFloat(), "$label 达成进度")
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
        if (more) ToolkitCard {
            stats.all.highest?.let { DetailValue("最高分 · ${it.name}", display(it.score, 0)) }
            stats.all.lowest?.let { DetailValue("最低分 · ${it.name}", display(it.score, 0)) }
            DetailValue("非百分制", "${stats.all.nonNumeric} 门")
            latest?.let { DetailValue("最近采集", instantLabel(it.capturedAt)) }
        }
    }
}

@Composable
private fun Distribution(counts: List<Int>) {
    val total = counts.sum().coerceAtLeast(1)
    val colors = listOf(Meaning.Success, Meaning.Info, Meaning.Neutral, Meaning.Warning, Meaning.Danger)
    ToolkitCard {
        Heading("百分制成绩分布")
        for ((index, label) in distributionLabels.withIndex()) {
            val count = counts[index]
            val fraction = count.toFloat() / total
            DetailValue(label, "$count 门 · ${(fraction * 100).roundToInt()}%")
            AnimatedProgress(fraction, "$label 分数段占比", colors[index].colors().accent)
        }
    }
}

@Composable
private fun GradeRecordRow(record: CourseRecord, open: () -> Unit) {
    ToolkitCard(onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(record.name, style = MaterialTheme.typography.titleMedium)
                if (record.degree || record.exempt) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { GradeBadges(record) }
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
private fun GradeBadges(record: CourseRecord) {
    if (record.degree) StatusPill("学位", Meaning.Info)
    if (record.exempt) StatusPill("免修", Meaning.Neutral)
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
            if (expanded) for (record in records) {
                HorizontalDivider(color = colors.accent.copy(alpha = 0.2f))
                Row(Modifier.padding(horizontal = 8.dp)) {
                    DetailValue(record.name, if (record.exempt) "${display(record.credit, 1)} 学分" else display(record.score, 0))
                }
            }
        }
    }
}
