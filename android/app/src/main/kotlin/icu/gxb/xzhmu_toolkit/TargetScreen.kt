package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private data class SimulationCourse(val key: String, val label: String, val score: Double, val completed: Boolean)

@Composable
internal fun TargetScreen(
    data: ToolkitData, open: (Destination) -> Unit,
) {
    var degreeOnly by rememberSaveable { mutableStateOf(false) }
    var remainingGpa by rememberSaveable { mutableFloatStateOf(3f) }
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
                SimulationCourse(it.key, "${it.name} · ${it.semester}", it.score?.coerceIn(0.0, 100.0) ?: 80.0, true)
            }
            val upcoming = plan?.courses.orEmpty()
                .filter { it.key !in takenKeys && it.name !in takenNames && (!degreeOnly || isDegreePlannedCourse(stats, it)) }
                .map { SimulationCourse(it.key, it.name, 80.0, false) }
            (completed + upcoming).distinctBy(SimulationCourse::key)
        }
    }
    val active = remember(catalog, scores) { catalog.filter { it.key in scores } }
    val remaining = remember(catalog, scores) { catalog.filterNot { it.key in scores } }
    Content(PaddingValues(), modifier = Modifier.testTag("目标分析内容")) {
        item { PlanSummary(plan, stats?.all?.totalCredits ?: 0.0, open) }
        if (stats == null) {
            item {
                EmptyStateCard("暂无成绩", "采集成绩后可计算达成目标所需的绩点。", Icons.Rounded.Assessment) {
                    Button(onClick = { open(Destination.CaptureGrades) }) { Text("采集成绩") }
                }
            }
        } else {
            item { ChoiceBar(listOf("全部课程", "学位课程"), if (degreeOnly) 1 else 0) { degreeOnly = it == 1 } }
            if (plan != null) item {
                val analysis = remember(stats, plan, target, degreeOnly) { analyzeTarget(stats, plan, target, degreeOnly) }
                val minimumAnalysis = remember(stats, plan, minimum, degreeOnly) { analyzeTarget(stats, plan, minimum, degreeOnly) }
                Diagnosis(analysis, minimumAnalysis, target, minimum, degreeOnly, remainingGpa) { remainingGpa = it }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("成绩模拟", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    FilledTonalButton(onClick = { pickCourse = true }, enabled = remaining.isNotEmpty()) { Text("添加模拟课程") }
                }
            }
            if (active.isNotEmpty()) item {
                val applied = remember(active, scores) { active.associate { it.key to scores.getValue(it.key) } }
                val (all, degree) = remember(stats, applied, plan) { simulateGrades(stats, applied, plan?.courses.orEmpty()) }
                SimulationComparison(if (degreeOnly) stats.degree else stats.all, if (degreeOnly) degree else all, target, minimum)
            }
            items(active.size, key = { active[it].key }) { index ->
                val course = active[index]
                SimulationInput(course, scores.getValue(course.key),
                    { score -> scores = HashMap(scores).apply { put(course.key, score) } },
                    { scores = HashMap(scores).apply { remove(course.key) } },
                )
            }
            if (active.isNotEmpty()) item {
                TextButton(onClick = { scores = HashMap(scores).apply { keys.removeAll(active.map(SimulationCourse::key).toSet()) } }) {
                    Text("清空模拟")
                }
            }
        }
    }
    if (pickCourse) {
        ToolkitPickerSheet("添加模拟课程", remaining, SimulationCourse::label, dismiss = { pickCourse = false },
            search = true, group = { if (it.completed) "已修" else "未修" }) { course ->
            scores = HashMap(scores).apply { put(course.key, course.score) }
            pickCourse = false
        }
    }
}

@Composable
private fun PlanSummary(plan: TeachingPlan?, completed: Double, open: (Destination) -> Unit) {
    ToolkitCard {
        IconLine(Icons.Rounded.School, if (plan == null) "暂无教学计划" else plan.programName.ifBlank { "教学计划" })
        if (plan != null) {
            val total = plan.graduationCredits
            DetailValue("已修 / 毕业要求", "${display(completed, 1)} / ${display(total, 1)} 学分")
            AnimatedProgress(if (total > 0) (completed / total).toFloat() else 0f, "教学计划学分进度")
        } else {
            Text("采集教学计划后可估算剩余学分和目标绩点。", style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { open(Destination.CapturePlan) }) { Text("采集教学计划") }
            TextButton(onClick = { open(Destination.ManagePlan) }) { Text("管理计划") }
        }
    }
}

@Composable
private fun Diagnosis(
    result: TargetAnalysis, minimumResult: TargetAnalysis, target: Double, minimum: Double, degreeOnly: Boolean,
    prediction: Float, updatePrediction: (Float) -> Unit,
) {
    val needed = result.required
    val (status, meaning) = when {
        needed != null && needed <= 0.0 -> "已达成" to Meaning.Success
        needed != null && needed <= 3.5 -> "稳步可达" to Meaning.Info
        needed != null && needed <= 5.0 -> "需要冲刺" to Meaning.Warning
        needed != null -> "超出 5.00 上限" to Meaning.Danger
        result.currentGpa == null -> "暂无可计算的 GPA" to Meaning.Neutral
        result.currentGpa >= target -> "已达成" to Meaning.Success
        else -> "剩余学分为 0，当前 GPA 低于目标" to Meaning.Danger
    }
    ToolkitCard {
        Heading("目标达成诊断")
        val colors = meaning.colors()
        Surface(Modifier.fillMaxWidth(), color = colors.container, contentColor = colors.onContainer,
            shape = MaterialTheme.shapes.small) {
            Text(status, Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DiagnosisValue("剩余学分", display(result.remaining, 1), Modifier.weight(1f))
            DiagnosisValue("所需平均 GPA", needed?.let { display(it.coerceAtLeast(0.0)) } ?: "—", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DiagnosisValue("目标 GPA", display(target), Modifier.weight(1f))
            Column(Modifier.weight(1f)) {
                DiagnosisValue("最低 GPA 要求", display(minimum))
                minimumResult.required?.let {
                    Text(if (it <= 0.0) "已达到最低要求" else "后续平均需达 ${display(it)}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        DetailValue("当前 GPA", display(result.currentGpa))
        if (degreeOnly) DetailValue("尚待通过", "${result.remainingCourseCount} 门学位课")
        if (!result.planScopeIdentified) Text("教学计划缺少学位课标记，剩余学分可能低于实际要求。")
        if (result.remaining > 0.0) {
            DetailValue("假设剩余课程平均 GPA", display(prediction.toDouble(), 1))
            ScoreSlider("假设剩余课程平均 GPA", prediction, 5f, listOf(2.5f, 3f, 3.5f, 4f), 1, updatePrediction)
            Text("预计最终 GPA", style = MaterialTheme.typography.labelLarge)
            AnimatedNumericText(display(result.project(prediction.toDouble())), MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun DiagnosisValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SimulationComparison(before: GradeAggregate, after: GradeAggregate, target: Double, minimum: Double) {
    HeroCard {
        Text("模拟结果", style = MaterialTheme.typography.titleMedium)
        AnimatedNumericText("${display(before.gpa)} → ${display(after.gpa)}", MaterialTheme.typography.headlineMedium)
        val changed = before.gpa?.let { gpaDifference(after.gpa, it) }
        val gpa = after.gpa
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            changed?.let { StatusPill("GPA $it", Meaning.Info) }
            if (gpa != null) when {
                gpa >= target -> StatusPill("达到目标", Meaning.Success)
                gpa < minimum -> StatusPill("低于最低要求", Meaning.Danger)
                else -> StatusPill("距目标 ${gpaDifference(gpa, target)}", Meaning.Warning)
            }
        }
        DetailValue("加权平均分", "${display(before.weightedAverage, 1)} → ${display(after.weightedAverage, 1)}")
    }
}

@Composable
private fun SimulationInput(course: SimulationCourse, score: Double, update: (Double) -> Unit, remove: () -> Unit) {
    ToolkitCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(course.label, style = MaterialTheme.typography.titleMedium)
                StatusPill(if (course.completed) "已修" else "未修", if (course.completed) Meaning.Success else Meaning.Info)
            }
            IconButton(onClick = remove) { Icon(Icons.Rounded.Close, "移除${course.label}") }
        }
        DetailValue("模拟分数", display(score, 0))
        ScoreSlider("${course.label}的模拟分数", score.toFloat(), 100f, listOf(60f, 75f, 85f, 95f), 0) { update(it.toDouble()) }
    }
}

@Composable
private fun ScoreSlider(label: String, value: Float, max: Float, presets: List<Float>, digits: Int, onChange: (Float) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Slider(value, onChange, valueRange = 0f..max,
        onValueChangeFinished = { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) },
        modifier = Modifier.semantics { contentDescription = label })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (preset in presets) {
            val shown = display(preset.toDouble(), digits)
            FilterChip(value == preset, onClick = {
                if (value != preset) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onChange(preset)
                }
            }, label = { Text(shown) }, modifier = Modifier.semantics { contentDescription = "$label $shown" })
        }
    }
}
