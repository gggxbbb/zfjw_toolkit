package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries

@Composable
internal fun AcademicScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit) {
    val target = model.academicTargetTab
    val state = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val segments: @Composable () -> Unit = {
        ChoiceBar(listOf("成绩", "目标分析"), if (target) 1 else 0) { model.academicTargetTab = it == 1 }
    }
    state.SaveableStateProvider(target) {
        if (target) TargetScreen(data, open, segments) else GradesScreen(data, open, segments)
    }
}

@Composable
private fun GradesScreen(data: ToolkitData, open: (Destination) -> Unit, segments: @Composable () -> Unit) {
    var degreeOnly by rememberSaveable { mutableStateOf(false) }
    val stats = data.stats
    Screen("学业") { padding ->
        Content(padding) {
            item { segments() }
            if (stats == null) {
                item {
                    EmptyContent("暂无成绩", "从教务系统采集成绩后，可查看绩点、学分和学期趋势。") {
                        Button(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                    }
                    TextButton(onClick = { open(Destination.ManageGrades) }) { Text("数据管理") }
                }
            } else {
                item {
                    Card(colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                GpaValue("总 GPA", stats.all.gpa, Modifier.weight(1f))
                                GpaValue("学位 GPA", stats.degree.gpa, Modifier.weight(1f))
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                                FilledTonalButton(onClick = { open(Destination.ManageGrades) }) { Text("数据管理") }
                            }
                        }
                    }
                }
                item {
                    Section("成绩概览") {
                        Metric("总 GPA 距目标", gpaDifference(stats.all.gpa, data.goals.getValue(Goal.TotalTarget)))
                        Metric("学位 GPA 距目标", gpaDifference(stats.degree.gpa, data.goals.getValue(Goal.DegreeTarget)))
                        HorizontalDivider()
                        Metric("加权平均分", display(stats.all.weightedAverage, 1))
                        Metric("算术平均分", display(stats.all.average, 1))
                        Metric("学分（已获 / 已修）", "${display(stats.all.earnedCredits, 1)} / ${display(stats.all.totalCredits, 1)}")
                        Metric("学位学分（已获 / 已修）", "${display(stats.degree.earnedCredits, 1)} / ${display(stats.degree.totalCredits, 1)}")
                        Metric("课程门数", "${stats.all.count} 门 · 学位课 ${stats.degree.count} 门")
                        Metric("修读记录", "${stats.attempts} 条")
                        Metric("不及格", "${stats.all.failingCount} 门")
                        if (stats.all.nonNumeric > 0) Metric("非百分制", "${stats.all.nonNumeric} 门")
                        if (stats.exempt.isNotEmpty()) {
                            Metric("免修", "${stats.exempt.size} 门 · ${display(stats.exempt.sumOf { it.credit ?: 0.0 }, 1)} 学分")
                        }
                        stats.all.highest?.let { Metric("最高分 · ${it.name}", display(it.score, 0)) }
                        stats.all.lowest?.let { Metric("最低分 · ${it.name}", display(it.score, 0)) }
                        data.gradeHistory.firstOrNull()?.let { Metric("最近采集", instantLabel(it.capturedAt)) }
                    }
                }
                item { ChoiceBar(listOf("全部课程", "学位课程"), if (degreeOnly) 1 else 0) { degreeOnly = it == 1 } }
                item {
                    val semesters = remember(stats, degreeOnly) { stats.semesters(degreeOnly) }
                    Section("学期趋势") {
                        val points = semesters.mapNotNull { (label, result) -> result.gpa?.let { label to it } }
                        if (points.size > 1) SemesterChart(points)
                        if (semesters.isEmpty()) Text("暂无学期数据")
                        for ((label, result) in semesters) {
                            Metric(label, "${display(result.gpa)} GPA")
                            Metric("课程与学分", "${result.count} 门 · ${display(result.totalCredits, 1)} 学分")
                        }
                    }
                }
                item {
                    val distribution = if (degreeOnly) stats.degree.distribution else stats.all.distribution
                    val total = distribution.sum().coerceAtLeast(1)
                    Section("百分制成绩分布") {
                        for ((label, count) in distributionLabels.zip(distribution)) {
                            Metric(label, "$count 门")
                            LinearProgressIndicator(progress = { count.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                if (stats.failing.isNotEmpty()) item { GradeWarnings("不及格课程", stats.failing) }
                if (stats.suspicious.isNotEmpty()) item { GradeWarnings("疑似异常成绩", stats.suspicious) }
                if (stats.exempt.isNotEmpty()) item { GradeWarnings("免修课程", stats.exempt, false) }
            }
        }
    }
}

@Composable
private fun GpaValue(label: String, value: Double?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(display(value), style = MaterialTheme.typography.displaySmall)
    }
}

@Composable
private fun GradeWarnings(title: String, records: List<CourseRecord>, warning: Boolean = true) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Section("$title · ${records.size} 门") {
        val visible = if (expanded) records else records.take(5)
        for (record in visible) {
            Text(record.name, color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Metric(record.semester, if (warning) display(record.score, 0) else "${display(record.credit, 1)} 学分")
        }
        if (records.size > 5) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "收起" else "展开全部")
        }
    }
}

@Composable
private fun SemesterChart(points: List<Pair<String, Double>>) {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(points) {
        producer.runTransaction { lineSeries { series(y = points.map { it.second }) } }
    }
    ProvideVicoTheme(rememberM3VicoTheme()) {
        CartesianChartHost(
            rememberCartesianChart(rememberLineCartesianLayer(), startAxis = VerticalAxis.rememberStart()),
            producer,
            Modifier.fillMaxWidth().height(148.dp).semantics { contentDescription = "按时间排列的学期 GPA 曲线" },
        )
    }
}

private data class SimulationCourse(val key: String, val label: String, val score: Double)

@Composable
private fun TargetScreen(data: ToolkitData, open: (Destination) -> Unit, segments: @Composable () -> Unit) {
    var degreeOnly by rememberSaveable { mutableStateOf(false) }
    var remainingGpa by rememberSaveable { mutableStateOf(3f) }
    var scores by rememberSaveable { mutableStateOf(hashMapOf<String, Double>()) }
    var pickCourse by rememberSaveable { mutableStateOf(false) }
    val stats = data.stats
    val plan = data.plan
    val target = data.goals.getValue(if (degreeOnly) Goal.DegreeTarget else Goal.TotalTarget)
    val minimum = data.goals.getValue(if (degreeOnly) Goal.DegreeMinimum else Goal.TotalMinimum)
    val catalog = remember(stats, plan, degreeOnly) {
        if (stats == null) emptyList() else {
            val takenKeys = stats.rows.map(CourseRecord::key).toSet()
            val takenNames = stats.rows.map(CourseRecord::kcmc).toSet()
            val completed = stats.rows.filter { !degreeOnly || it.degree }.map {
                SimulationCourse(it.key, "${it.name} · ${it.semester}", it.score?.coerceIn(0.0, 100.0) ?: 80.0)
            }
            val upcoming = plan?.courses.orEmpty()
                .filter { it.key !in takenKeys && it.name !in takenNames && (!degreeOnly || isDegreePlannedCourse(stats, it)) }
                .map { SimulationCourse(it.key, "${it.name} · 未修", 80.0) }
            (completed + upcoming).distinctBy(SimulationCourse::key)
        }
    }
    val activeScores = remember(catalog, scores) {
        val valid = catalog.map(SimulationCourse::key).toSet()
        scores.filterKeys { it in valid }
    }
    LaunchedEffect(catalog) {
        if (scores.size != activeScores.size) scores = HashMap(activeScores)
    }

    Screen("学业") { padding ->
        Content(padding) {
            item { segments() }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { open(Destination.CapturePlan) }) { Text("采集教学计划") }
                    FilledTonalButton(onClick = { open(Destination.ManagePlan) }) { Text("管理计划") }
                }
            }
            if (stats == null) {
                item {
                    EmptyContent("暂无成绩", "采集成绩后可计算达成目标所需的绩点。") {
                        TextButton(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                    }
                }
            } else {
                item { ChoiceBar(listOf("全部课程", "学位课程"), if (degreeOnly) 1 else 0) { degreeOnly = it == 1 } }
                item {
                    if (plan == null) {
                        Section("暂无教学计划") { Text("采集教学计划后可估算剩余学分和目标绩点。") }
                    } else {
                        val result = remember(stats, plan, target, degreeOnly) { analyzeTarget(stats, plan, target, degreeOnly) }
                        val minimumResult = remember(stats, plan, minimum, degreeOnly) { analyzeTarget(stats, plan, minimum, degreeOnly) }
                        Section("目标绩点") {
                            if (plan.programName.isNotBlank()) Text(plan.programName, style = MaterialTheme.typography.titleSmall)
                            Metric("当前 GPA", display(result.currentGpa))
                            Metric("目标 GPA", display(target))
                            Metric("最低 GPA 要求", display(minimum))
                            Metric("最终学分基准", display(result.basis, 1))
                            Metric("已修学分", display(result.completed, 1))
                            Metric("剩余学分", display(result.remaining, 1))
                            if (degreeOnly) Metric("尚待通过", "${result.remainingCourseCount} 门学位课")
                            if (!result.planScopeIdentified) Text("教学计划中未标明学位课，剩余学分估算可能偏低。")
                            result.required?.let {
                                Metric("达到目标所需平均 GPA", if (it <= 0) "已达成" else display(it))
                                if (it > 5) Text("达到目标所需的绩点超过 5.00", color = MaterialTheme.colorScheme.error)
                            }
                            minimumResult.required?.let { Metric("达到最低要求所需平均 GPA", if (it <= 0) "已达成" else display(it)) }
                            if (result.remaining > 0) {
                                HorizontalDivider()
                                Metric("假设剩余课程平均 GPA", display(remainingGpa.toDouble(), 1))
                                Slider(value = remainingGpa, onValueChange = { remainingGpa = it }, valueRange = 0f..5f,
                                    modifier = Modifier.semantics { contentDescription = "假设剩余课程平均 GPA" })
                                Metric("预计最终 GPA", display(result.project(remainingGpa.toDouble())))
                            }
                        }
                    }
                }
                item {
                    Section("成绩模拟") {
                        FilledTonalButton(onClick = { pickCourse = true }, enabled = catalog.any { it.key !in activeScores }) {
                            Text("添加模拟课程")
                        }
                        for ((key, score) in activeScores) {
                            val course = catalog.first { it.key == key }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(course.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { scores = HashMap(scores).apply { remove(key) } }) {
                                    Icon(Icons.Default.Close, contentDescription = "移除${course.label}")
                                }
                            }
                            Metric("模拟分数", display(score, 0))
                            Slider(
                                value = score.toFloat(), onValueChange = { scores = HashMap(scores).apply { put(key, it.toDouble()) } },
                                valueRange = 0f..100f, modifier = Modifier.semantics { contentDescription = "${course.label}的模拟分数" },
                            )
                        }
                        if (activeScores.isNotEmpty()) {
                            val (all, degree) = remember(stats, activeScores, plan) {
                                simulateGrades(stats, activeScores, plan?.courses.orEmpty())
                            }
                            val before = if (degreeOnly) stats.degree else stats.all
                            val next = if (degreeOnly) degree else all
                            HorizontalDivider()
                            Metric("GPA", "${display(before.gpa)} → ${display(next.gpa)}")
                            Metric("加权平均分", "${display(before.weightedAverage, 1)} → ${display(next.weightedAverage, 1)}")
                            Metric("模拟 GPA 距目标", gpaDifference(next.gpa, target))
                            if (next.gpa?.let { it < minimum } == true) {
                                Text("模拟结果低于最低 GPA 要求", color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(onClick = { scores = hashMapOf() }) { Text("清空模拟") }
                        }
                    }
                }
            }
        }
    }
    if (pickCourse) {
        PickerDialog("添加模拟课程", catalog.filterNot { it.key in activeScores }, SimulationCourse::label,
            dismiss = { pickCourse = false }, search = true) { course ->
            scores = HashMap(scores).apply { put(course.key, course.score) }
            pickCourse = false
        }
    }
}
