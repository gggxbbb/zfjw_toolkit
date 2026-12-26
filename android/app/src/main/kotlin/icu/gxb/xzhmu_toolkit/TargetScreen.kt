package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.School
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun PlanGoalSummary(
    data: ToolkitData, progress: PlanProgress, degreeOnly: Boolean, open: (Destination) -> Unit, editGoals: () -> Unit,
) {
    val plan = data.plan
    HomeCardSurface {
        HomeSummaryCardHeader(
            icon = Icons.Rounded.School,
            label = plan?.programName?.ifBlank { "培养方案" } ?: "培养方案与目标",
            badge = {
                if (plan == null) {
                    TextButton(
                        onClick = { open(Destination.CapturePlan) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.semantics { contentDescription = "采集教学计划" },
                    ) { Text("采集教学计划") }
                } else {
                    TextButton(
                        onClick = { open(Destination.ManagePlan) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.semantics { contentDescription = "教学计划管理" },
                    ) { Text("管理培养方案") }
                }
            },
        )
        if (plan == null) {
            Text(
                "暂无培养方案",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val completed = progress.stats.recognizedCredits
            val goal = data.planOverrides.graduationCredits
            val total = goal ?: plan.courses.distinctBy(PlannedCourse::key).sumOf(PlannedCourse::credits)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (goal != null) "已获 / 毕业要求" else "已获 / 计划列出", Modifier.padding(end = 12.dp),
                    style = MaterialTheme.typography.bodyMedium)
                Text("${display(completed, 1)} / ${display(total, 1)} 学分",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
            }
            AnimatedProgress(
                if (total > 0) (completed / total).toFloat() else 0f,
                if (goal != null) "毕业学分进度" else "计划学分进度",
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            )
            val target = data.goals.getValue(if (degreeOnly) Goal.DegreeTarget else Goal.TotalTarget)
            val analysis = remember(progress, plan, target, degreeOnly) { analyzeTarget(progress, plan, target, degreeOnly) }
            GoalPrediction(analysis, target, degreeOnly, editGoals)
        }
    }
}

@Composable
private fun GoalPrediction(analysis: TargetAnalysis, target: Double, degreeOnly: Boolean, editGoals: () -> Unit) {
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
    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = if (expanded) "收起目标预测" else "展开目标预测"
        },
        shape = MaterialTheme.shapes.small,
        color = colors.container,
        contentColor = colors.onContainer,
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.25f)),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(state, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("剩余 ${display(analysis.remaining, 1)} 学分 · 所需 GPA ${display(need?.coerceAtLeast(0.0))}",
                    style = MaterialTheme.typography.labelSmall)
            }
            Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
        }
    }
    AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!analysis.planScopeIdentified) {
                Text("培养方案缺少学位课标记", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text("目标 GPA  ${display(target)}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = editGoals, enabled = !LocalBusy.current) { Text("修改目标") }
            }
            if (analysis.remaining > 0) {
                DetailValue("假设剩余课程平均 GPA", display(prediction.toDouble(), 1))
                ScoreSlider("假设剩余课程平均 GPA", prediction, 5f, listOf(2.5f, 3f, 3.5f, 4f), 1) { prediction = it }
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("预计最终 GPA", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AnimatedNumericText(
                            display(analysis.project(prediction.toDouble())),
                            MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreSlider(label: String, value: Float, max: Float, presets: List<Float>, digits: Int, onChange: (Float) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Slider(
        value,
        onChange,
        valueRange = 0f..max,
        onValueChangeFinished = { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) },
        modifier = Modifier.semantics { contentDescription = label },
    )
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
