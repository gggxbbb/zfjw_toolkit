package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

internal fun semesterExpanded(latest: Boolean, searching: Boolean, override: Boolean?): Boolean =
    override ?: (searching || latest)

@Composable
internal fun AcademicScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, showHiddenGrades: () -> Unit) {
    BoxWithConstraints {
        GradesScreen(data, model, open, showHiddenGrades, twoColumns = maxWidth >= 760.dp)
    }
}

@Composable
private fun GradesScreen(
    data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, showHiddenGrades: () -> Unit, twoColumns: Boolean,
) {
    val list = rememberLazyListState()
    val search = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var degreeOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var failingOnly by rememberSaveable { mutableStateOf(false) }
    var sortByScore by rememberSaveable { mutableStateOf(false) }
    val regularExpanded = rememberSaveable { mutableStateOf(emptyMap<String, Boolean>()) }
    var plansExpanded by rememberSaveable { mutableStateOf(false) }
    var editGoals by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(stateSaver = gradeEntrySaver) { mutableStateOf<GradeListEntry?>(null) }
    var correcting by rememberSaveable { mutableStateOf(false) }
    var hiding by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val stats = remember(data.stats) { data.stats ?: computeStats(emptyList()) }
    val progress = remember(data.plan, stats) { PlanProgress(data.plan?.courses.orEmpty(), stats) }
    val semesters = remember(stats, degreeOnly) { stats.semesters(degreeOnly).toMap() }
    val hiddenCount = remember(data.recordOverrides) { data.recordOverrides.patches.count { it.deleted } }
    val matchingTerm = query.trim()
    val searching = matchingTerm.isNotEmpty() || failingOnly
    val filtering = searching || degreeOnly
    val searchExpanded = rememberSaveable(matchingTerm, failingOnly, degreeOnly) { mutableStateOf(emptyMap<String, Boolean>()) }
    var expanded by if (searching) searchExpanded else regularExpanded
    val records = remember(data.grades, progress, degreeOnly, failingOnly, sortByScore, matchingTerm) {
        val grouped = data.grades.mapIndexedNotNull { index, record ->
            val matches = (!degreeOnly || record.degree) && (!failingOnly || (!record.exempt && !record.passed)) &&
                progress.matchesQuery(record, matchingTerm)
            if (matches) GradeListEntry(record, superseded = index !in stats.selectedAttemptIndices) else null
        }.sortedByDescending { it.record.semesterOrder }.groupBy { it.record.semester }
        if (!sortByScore) grouped
        else grouped.mapValues { (_, list) ->
            list.sortedWith(
                compareByDescending<GradeListEntry> { it.record.score ?: -1.0 }
                    .thenByDescending { it.record.gradePoint ?: -1.0 },
            )
        }
    }
    val pending = remember(progress, degreeOnly, matchingTerm) {
        progress.pending.filter { (!degreeOnly || progress.isDegree(it)) && progress.matchesQuery(it, matchingTerm) }
    }
    val changeScope = { degreeOnly = !degreeOnly }
    ToolkitScreen(
        "成绩",
        actions = {
            if (data.grades.isNotEmpty()) IconButton(onClick = {
                scope.launch {
                    // 概览、成绩工具和图表之后是筛选栏。
                    list.scrollToItem(if (twoColumns) 3 else 6)
                    search.requestFocus()
                    keyboard?.show()
                }
            }) { Icon(Icons.Rounded.Search, "搜索课程") }
            IconButton(onClick = { open(Destination.CaptureGrades) }) {
                Icon(Icons.Rounded.Download, "采集或导入成绩")
            }
        },
        containerColor = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
    ) { padding ->
        Content(padding, maxWidth = 1120.dp, modifier = Modifier.testTag("成绩内容"), state = list) {
            if (data.stats == null) item(key = "empty-grades") {
                EmptyStateCard("暂无成绩", "采集成绩后可查看绩点、学分和学期趋势。", Icons.Rounded.Assessment) {
                    Button(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                }
            }
            if (data.stats != null || data.plan != null) {
                if (twoColumns) {
                    item(key = "gpa-hero") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) { GpaHero(data, stats, degreeOnly, changeScope) }
                            Column(Modifier.weight(1f)) { PlanGoalSummary(data, progress, degreeOnly, open) { editGoals = true } }
                        }
                    }
                } else {
                    item(key = "gpa-hero") { GpaHero(data, stats, degreeOnly, changeScope) }
                    item(key = "plan-goal") { PlanGoalSummary(data, progress, degreeOnly, open) { editGoals = true } }
                }
            }
            item(key = "academic-tools") { AcademicActions(open) }
            if (data.stats != null) {
                val chart: @Composable () -> Unit = { GradeTrend(semesters, data.goals, degreeOnly) }
                val distribution: @Composable () -> Unit = {
                    Distribution(if (degreeOnly) stats.degree.distribution else stats.all.distribution, degreeOnly)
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (data.grades.isNotEmpty()) {
                        HomeSummaryCardHeader(
                            Icons.Rounded.School,
                            "单科成绩明细",
                            badge = if (degreeOnly) ({ StatusPill("仅看学位课", Meaning.Info) }) else null,
                        )
                        InputField(
                            "搜索课程名称或编号",
                            query,
                            { query = it },
                            leadingIcon = Icons.Rounded.Search,
                            imeAction = ImeAction.Search,
                            modifier = Modifier.focusRequester(search),
                            onImeAction = { focus.clearFocus() },
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                failingOnly,
                                { failingOnly = !failingOnly },
                                { Text("不及格") },
                                modifier = Modifier.semantics { contentDescription = "仅看不及格课程" },
                            )
                            FilterChip(
                                sortByScore,
                                { sortByScore = !sortByScore },
                                { Text("按分数排序") },
                                modifier = Modifier.semantics { contentDescription = "按分数排序" },
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { open(Destination.ManageGrades) }) { Text("管理全部数据") }
                        if (hiddenCount > 0) FilledTonalButton(onClick = showHiddenGrades) { Text("已隐藏 ($hiddenCount)") }
                        if (data.plan == null) FilledTonalButton(onClick = { open(Destination.ManagePlan) }) { Text("管理教学计划") }
                    }
                }
            }
            if (!failingOnly && pending.isNotEmpty()) {
                item(key = "planned") {
                    GradeSection(
                        title = "待修培养方案",
                        summary = "${pending.size} 门 · ${display(pending.sumOf(PlannedCourse::credits), 1)} 学分",
                        expanded = plansExpanded,
                        toggle = { plansExpanded = !plansExpanded },
                        modifier = Modifier.testTag("待修培养方案列表"),
                    ) { PendingPlanRows(pending) }
                }
            }
            if (records.isEmpty() && data.stats != null) item { Text("没有符合条件的成绩记录") }
            for ((semester, entries) in records) {
                val isExpanded = semesterExpanded(semester == records.keys.first(), searching, expanded[semester])
                item(key = "semester-$semester") {
                    val totals = semesters[semester]
                    val count = if (filtering) "筛选命中 ${entries.size} 门" else "${totals?.count ?: 0} 门"
                    val label = if (degreeOnly) "学位 GPA" else "GPA"
                    key(matchingTerm, failingOnly, degreeOnly) {
                        GradeSection(
                            title = semester,
                            summary = "$count · ${display(totals?.totalCredits ?: 0.0, 1)} 学分",
                            expanded = isExpanded,
                            toggle = { expanded = expanded + (semester to !isExpanded) },
                            badge = "$label ${display(totals?.gpa)}",
                        ) {
                            entries.forEach { entry ->
                                GradeRowDivider()
                                GradeRecordRow(entry) { focus.clearFocus(); selected = entry }
                            }
                        }
                    }
                }
            }
            if (stats.failing.isNotEmpty()) item { GradeWarnings("不及格课程", stats.failing, Meaning.Danger, Icons.Rounded.ErrorOutline) }
            if (stats.suspicious.isNotEmpty()) item { GradeWarnings("疑似异常成绩", stats.suspicious, Meaning.Warning, Icons.Rounded.WarningAmber) }
            if (stats.exempt.isNotEmpty()) item { GradeWarnings("免修课程", stats.exempt, Meaning.Info, Icons.Rounded.Info) }
        }
    }
    if (editGoals) GpaGoalsEditorSheet(data, model) { editGoals = false }
    selected?.let { (record, superseded) ->
        val raw = data.rawGrades.firstOrNull { it.recordKey == record.recordKey }
        val patch = data.recordOverrides.patches.firstOrNull { it.key == record.recordKey }
        val close = { correcting = false; hiding = false; selected = null }
        if (correcting) GradeEditor(GradeRow(raw, record, patch), data, close) { overrides ->
            model.setting(recordOverridesKey, overrides.toJson(), close)
        } else ToolkitBottomSheet(
            title = record.name,
            dismiss = close,
            subtitle = record.semester,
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
                if (!record.kch.isNullOrBlank()) add("课程代码" to record.kch)
                if (!record.bfzcj.isNullOrBlank() && record.bfzcj != record.cj) add("百分制成绩" to record.bfzcj)
                if (!record.cjbz.isNullOrBlank()) add("备注" to record.cjbz)
            }
            if (extraRows.isNotEmpty()) {
                SheetCard {
                    extraRows.forEachIndexed { index, (label, value) ->
                        SheetInfoRow(label, value, divider = index > 0, copyable = label == "课程代码")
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
private fun GpaHero(data: ToolkitData, stats: GradeStats, degreeOnly: Boolean, toggle: () -> Unit) {
    HomeCardSurface(HomeCardTone.Focus) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.School,
            label = "学业绩点",
            onTintedSurface = true,
            badge = { ScopeSegmentedToggle(degreeOnly, toggle) },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val textMeasurer = rememberTextMeasurer()
            val valueStyle = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
            val labelStyle = MaterialTheme.typography.labelLarge
            val differenceStyle = MaterialTheme.typography.labelMedium
            val totalTarget = data.goals.getValue(Goal.TotalTarget)
            val degreeTarget = data.goals.getValue(Goal.DegreeTarget)
            val spacing = 10.dp
            val fitsTwoColumns = with(LocalDensity.current) {
                val contentWidth = (constraints.maxWidth - spacing.roundToPx()) / 2 - 2 * 12.dp.roundToPx()
                fun fits(label: String, gpa: Double?, target: Double): Boolean {
                    val labelWidth = textMeasurer.measure(label, labelStyle).size.width
                    val valueWidth = textMeasurer.measure(display(gpa), valueStyle).size.width
                    val badgeWidth = if (gpa == null) 0 else {
                        textMeasurer.measure(gpaDifference(gpa, target), differenceStyle).size.width + 2 * statusPillHorizontalPadding.roundToPx()
                    }
                    return maxOf(labelWidth, valueWidth, badgeWidth) <= contentWidth
                }
                fits("总 GPA", stats.all.gpa, totalTarget) && fits("学位 GPA", stats.degree.gpa, degreeTarget)
            }
            val values: @Composable (Modifier) -> Unit = { tile ->
                GpaValue("总 GPA", stats.all.gpa, totalTarget, tile,
                    active = !degreeOnly)
                GpaValue(
                    label = "学位 GPA",
                    gpa = stats.degree.gpa,
                    target = degreeTarget,
                    modifier = tile.semantics {
                        contentDescription = if (degreeOnly) "学位 GPA，查看全部课程" else "学位 GPA，仅看学位课"
                    },
                    onClick = toggle,
                    active = degreeOnly,
                )
            }
            if (fitsTwoColumns) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) { values(Modifier.weight(1f)) }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) { values(Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun ScopeSegmentedToggle(degreeOnly: Boolean, toggle: () -> Unit) {
    val content = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = content.copy(alpha = 0.12f),
    ) {
        SlidingPillRow(
            options = listOf(false, true), selected = degreeOnly, onSelect = { if (it != degreeOnly) toggle() },
            indicatorColor = scheme.primary, indicatorTag = "成绩筛选背景", modifier = Modifier.padding(3.dp),
            indicatorContentColor = scheme.onPrimary,
        ) { degree, _ ->
            Text(
                if (degree) "仅看学位课" else "全部课程",
                Modifier.semantics { if (degree) contentDescription = "仅看学位课" }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun GpaValue(
    label: String,
    gpa: Double?,
    target: Double,
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
    active: Boolean = false,
) {
    val content = LocalContentColor.current
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = content.copy(alpha = 0.84f))
            AnimatedNumericText(display(gpa), MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold))
            if (gpa != null) {
                StatusPill(gpaDifference(gpa, target), if (gpa >= target) Meaning.Success else Meaning.Warning)
                if (target > 0) AnimatedProgress(
                    (gpa / target).toFloat(),
                    "$label 达成进度",
                    color = content,
                    trackColor = content.copy(alpha = 0.18f),
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                )
            }
        }
    }
    val fill = content.copy(alpha = if (active) 0.12f else 0.06f)
    if (onClick == null) Surface(modifier, shape = MaterialTheme.shapes.medium, color = fill, contentColor = content, content = body)
    else Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = fill, contentColor = content, content = body)
}

@Composable
private fun GradeOverview(stats: GradeStats, latest: GradeHistoryEntry?) {
    var more by rememberSaveable { mutableStateOf(false) }
    val statusIcon = if (stats.failing.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline
    val rotation by animateFloatAsState(if (more) 180f else 0f, label = "更多统计箭头")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoStatTile("加权平均分", display(stats.all.weightedAverage, 1), Icons.Rounded.Assessment, Modifier.weight(1f).fillMaxHeight()) {
                Text("算术均分 ${display(stats.all.average, 1)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BentoStatTile("已获学分", display(stats.recognizedCredits, 1), Icons.Rounded.School, Modifier.weight(1f).fillMaxHeight()) {
                val detail = if (stats.exemptCredits > 0) "含免修 ${display(stats.exemptCredits, 1)}"
                    else "已修 ${display(stats.all.totalCredits, 1)}"
                val degreeCredits = stats.degree.earnedCredits + stats.exempt.filter(CourseRecord::degree).sumOf { it.credit ?: 0.0 }
                Text("$detail · 学位 ${display(degreeCredits, 1)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoStatTile("有效课程", "${stats.all.count} 门", Icons.AutoMirrored.Rounded.FactCheck, Modifier.weight(1f).fillMaxHeight()) {
                Text("学位 ${stats.degree.count} 门 · 修读 ${stats.attempts} 条", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BentoStatTile("学业状态", if (stats.failing.isEmpty()) "全通过" else "${stats.failing.size} 门未通过",
                statusIcon, Modifier.weight(1f).fillMaxHeight(),
                meaning = if (stats.failing.isEmpty()) Meaning.Success else Meaning.Danger) {
                StatusPill("免修 ${stats.exempt.size} 门", Meaning.Info)
            }
        }
        SheetCard {
            Surface(onClick = { more = !more }, color = Color.Transparent) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(if (more) "收起更多统计" else "展开更多统计", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.rotate(rotation),
                        tint = MaterialTheme.colorScheme.primary)
                }
            }
            AnimatedVisibility(visible = more) {
                val extra = buildList {
                    stats.all.highest?.let { add("最高分 · ${it.name}" to display(it.score, 0)) }
                    stats.all.lowest?.let { add("最低分 · ${it.name}" to display(it.score, 0)) }
                    add("非百分制" to "${stats.all.nonNumeric} 门")
                    latest?.let { add("最近采集" to instantLabel(it.capturedAt)) }
                }
                Column {
                    extra.forEach { (label, value) ->
                        SheetInfoRow(label, value, divider = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeTrend(semesters: Map<String, GradeAggregate>, goals: Map<Goal, Double>, degreeOnly: Boolean) {
    val target = goals.getValue(if (degreeOnly) Goal.DegreeTarget else Goal.TotalTarget)
    val points = semesters.mapNotNull { (label, totals) -> totals.gpa?.let { label to it } }
    HomeCardSurface(modifier = Modifier.testTag("成绩趋势")) {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.Assessment,
            label = "学期 GPA 趋势",
            badge = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (degreeOnly) StatusPill("仅看学位课", Meaning.Info)
                    StatusPill("目标 ${display(target)}", Meaning.Info)
                }
            },
        )
        if (points.isNotEmpty()) SemesterChart(points, target)
        else Text("暂无学期数据", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GradeSection(
    title: String, summary: String, expanded: Boolean, toggle: () -> Unit,
    modifier: Modifier = Modifier, badge: String? = null, content: @Composable () -> Unit,
) {
    val expansion = updateTransition(expanded, label = "成绩分组展开")
    val rotation by expansion.animateFloat(transitionSpec = { tween(220) }, label = "分组箭头") {
        if (it) 180f else 0f
    }
    SheetCard(modifier) {
        Surface(onClick = toggle, color = Color.Transparent) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading),
                        fontWeight = FontWeight.SemiBold)
                    Text(summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (badge != null) StatusPill(badge, Meaning.Info)
                Icon(Icons.Rounded.KeyboardArrowDown, if (expanded) "收起$title" else "展开$title",
                    Modifier.rotate(rotation), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        expansion.AnimatedVisibility(
            visible = { it },
            enter = expandVertically(tween(220), expandFrom = Alignment.Top) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(220), shrinkTowards = Alignment.Top) + fadeOut(tween(160)),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun GradeRowDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun PendingPlanRows(courses: List<PlannedCourse>) {
    val groups = remember(courses) { courses.groupBy(PlannedCourse::suggestedSemester).toSortedMap() }
    val scheme = MaterialTheme.colorScheme
    for ((term, rows) in groups) {
        if (groups.size > 1) {
            Text(term.ifBlank { "未设置建议学期" },
                Modifier.fillMaxWidth().background(scheme.surfaceContainerLow).semantics { heading() }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelLarge, color = scheme.primary)
        }
        rows.forEachIndexed { index, course ->
            if (index > 0 || groups.size == 1) GradeRowDivider()
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
                .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(course.name.ifBlank { course.key }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("${display(course.credits, 1)} 学分", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Distribution(counts: List<Int>, degreeOnly: Boolean) {
    val rawTotal = counts.sum()
    val total = rawTotal.coerceAtLeast(1)
    val colors = listOf(Meaning.Success, Meaning.Info, Meaning.Neutral, Meaning.Warning, Meaning.Danger)
    HomeCardSurface {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.Assessment,
            label = "百分制成绩分布",
            badge = if (degreeOnly) ({ StatusPill("仅看学位课", Meaning.Info) }) else null,
        )
        if (rawTotal > 0) {
            Row(
                Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                counts.forEachIndexed { index, count ->
                    if (count > 0) {
                        Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(colors[index].colors().accent))
                    }
                }
            }
        }
        for ((index, label) in distributionLabels.withIndex()) {
            val count = counts[index]
            val fraction = count.toFloat() / total
            val accent = colors[index].colors().accent
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "$count 门 · ${(fraction * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    )
                }
                AnimatedProgress(
                    fraction,
                    "$label 分数段占比",
                    accent,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                )
            }
        }
    }
}

private data class GradeListEntry(val record: CourseRecord, val superseded: Boolean)

private val gradeEntrySaver = listSaver<GradeListEntry?, String>(
    save = { entry -> entry?.let { listOf(it.record.toJson().toString(), it.superseded.toString()) }.orEmpty() },
    restore = { (record, superseded) -> GradeListEntry(CourseRecord.fromJson(JSONObject(record)), superseded.toBooleanStrict()) },
)

@Composable
private fun GradeRecordRow(entry: GradeListEntry, open: () -> Unit) {
    val (record, superseded) = entry
    Surface(
        onClick = open,
        color = Color.Transparent,
        modifier = Modifier.semantics { contentDescription = "查看${record.name}成绩详情" },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(record.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${display(record.credit, 1)} 学分",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GradeBadges(record, superseded)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val meaning = when {
                    record.exempt -> Meaning.Info
                    !record.passed -> Meaning.Danger
                    (record.score ?: 0.0) >= 90 -> Meaning.Success
                    else -> Meaning.Neutral
                }
                Text(
                    record.score?.let { display(it, 0) } ?: record.cj.orEmpty(),
                    color = meaning.colors().accent,
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                )
                Text(
                    "绩点 ${display(record.gradePoint)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
