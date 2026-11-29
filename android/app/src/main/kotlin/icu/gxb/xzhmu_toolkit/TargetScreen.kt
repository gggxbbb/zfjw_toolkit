package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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

@Composable
internal fun PlanGoalSummary(data: ToolkitData, stats: GradeStats, degreeOnly: Boolean, open: (Destination) -> Unit) {
    val plan = data.plan
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(plan?.programName?.ifBlank { "培养方案" } ?: "暂无培养方案", Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall)
            if (plan == null) {
                TextButton(onClick = { open(Destination.CapturePlan) }, modifier = Modifier.semantics {
                    contentDescription = "采集教学计划"
                }) { Text("采集教学计划") }
            } else {
                TextButton(onClick = { open(Destination.ManagePlan) }, modifier = Modifier.semantics {
                    contentDescription = "教学计划管理"
                }) { Text("管理培养方案") }
            }
        }
        if (plan != null) {
            val completed = stats.all.totalCredits
            val total = plan.graduationCredits
            DetailValue("已修 / 毕业要求", "${display(completed, 1)} / ${display(total, 1)} 学分")
            AnimatedProgress(if (total > 0) (completed / total).toFloat() else 0f, "毕业学分进度")
            val target = data.goals.getValue(if (degreeOnly) Goal.DegreeTarget else Goal.TotalTarget)
            val analysis = remember(stats, plan, target, degreeOnly) { analyzeTarget(stats, plan, target, degreeOnly) }
            GoalPrediction(analysis, target, degreeOnly)
        }
    }
}

@Composable
private fun GoalPrediction(analysis: TargetAnalysis, target: Double, degreeOnly: Boolean) {
    var expanded by rememberSaveable(degreeOnly) { mutableStateOf(false) }
    var prediction by rememberSaveable(degreeOnly) { mutableFloatStateOf(3f) }
    val need = analysis.required
    val (state, meaning) = when {
        need != null && need <= 0.0 -> "已达成" to Meaning.Success
        need != null && need <= 3.5 -> "稳步可达" to Meaning.Info
        need != null && need <= 5.0 -> "需要冲刺" to Meaning.Warning
        need != null -> "超出上限" to Meaning.Danger
        (analysis.currentGpa ?: 0.0) >= target -> "已达成" to Meaning.Success
        analysis.currentGpa != null -> "超出上限" to Meaning.Danger
        else -> "暂无可计算的 GPA" to Meaning.Neutral
    }
    val colors = meaning.colors()
    Surface(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().semantics {
        contentDescription = if (expanded) "收起目标预测" else "展开目标预测"
    }, shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.onContainer) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(state, style = MaterialTheme.typography.titleSmall)
                Text("剩余 ${display(analysis.remaining, 1)} 学分 · 所需 GPA ${display(need?.coerceAtLeast(0.0))}",
                    style = MaterialTheme.typography.labelSmall)
            }
            Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
        }
    }
    if (expanded) {
        if (!analysis.planScopeIdentified) {
            Text("培养方案缺少学位课标记", style = MaterialTheme.typography.bodySmall)
        }
        DetailValue("目标 GPA", display(target))
        if (analysis.remaining > 0) {
            DetailValue("假设剩余课程平均 GPA", display(prediction.toDouble(), 1))
            ScoreSlider("假设剩余课程平均 GPA", prediction, 5f, listOf(2.5f, 3f, 3.5f, 4f), 1) { prediction = it }
            Text("预计最终 GPA", style = MaterialTheme.typography.labelLarge)
            AnimatedNumericText(display(analysis.project(prediction.toDouble())), MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
internal fun TrialGpaSummary(stats: GradeStats, simulated: Pair<GradeAggregate, GradeAggregate>, goals: Map<Goal, Double>) {
    Surface(Modifier.fillMaxWidth().testTag("试算 GPA"), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 2.dp) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrialGpa("总 GPA", stats.all.gpa, simulated.first.gpa, goals.getValue(Goal.TotalTarget), Modifier.weight(1f))
            TrialGpa("学位 GPA", stats.degree.gpa, simulated.second.gpa, goals.getValue(Goal.DegreeTarget), Modifier.weight(1f))
        }
    }
}

@Composable
private fun TrialGpa(label: String, before: Double?, after: Double?, target: Double, modifier: Modifier) {
    val comparison = "${display(before)} → ${display(after)}"
    val difference = before?.let { gpaDifference(after, it) }
    Column(modifier.semantics { contentDescription = "试算$label，$comparison" }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        AnimatedNumericText(comparison, MaterialTheme.typography.titleMedium)
        if (after != null) {
            val color = if (after >= target) Meaning.Success else Meaning.Warning
            Text(listOfNotNull(difference, "目标 ${display(target)}").joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = color.colors().accent)
        }
    }
}

@Composable
internal fun ScoreSlider(label: String, value: Float, max: Float, presets: List<Float>, digits: Int, onChange: (Float) -> Unit) {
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
