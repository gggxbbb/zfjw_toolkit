package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.temporal.ChronoUnit

private val scoreFormat = Regex("""[0-9]{1,3}(?:\.[0-9]{0,4})?""")
private fun scoreInput(text: String): BigDecimal? = text.trim().takeIf { scoreFormat.matches(it) }
    ?.toBigDecimalOrNull()?.takeIf { it <= BigDecimal(100) }

@Composable
internal fun FinalScoreScreen(back: () -> Unit) {
    var usual by rememberSaveable { mutableStateOf("") }
    var percent by rememberSaveable { mutableStateOf("40") }
    var target by rememberSaveable { mutableStateOf("60") }
    val weight = scoreInput(percent)
    val score = scoreInput(usual) ?: BigDecimal.ZERO.takeIf { weight?.signum() == 0 && usual.isBlank() }
    val goal = scoreInput(target)
    val result = if (score != null && weight != null && goal != null) finalScore(score, weight, goal) else null
    fun error(text: String) = if (text.isNotEmpty() && scoreInput(text) == null) "请输入 0 至 100 之间的数，最多 4 位小数" else null
    ToolkitScreen("期末成绩反推", back, actions = {
        TextButton({ usual = ""; percent = "40"; target = "60" }) { Text("重置") }
    }) { padding ->
        Content(padding, modifier = Modifier.testTag("反推内容")) {
            item {
                HeroCard {
                    Text("期末最低整数分", style = MaterialTheme.typography.titleMedium)
                    val value = result?.minimum
                    Text(when {
                        result == null -> "—"
                        value == null -> "目标超出上限"
                        else -> "$value 分"
                    }, style = MaterialTheme.typography.headlineLarge)
                    if (result == null) Text("填写平时分、占比和目标总评后自动计算。")
                    else {
                        val total = result.totalAtMinimum?.toPlainString()
                        if (total != null) Text("对应总评 $total 分")
                        Text("期末满分时，总评 ${result.maximumTotal.toPlainString()} 分")
                    }
                }
            }
            item {
                ToolkitCard {
                    InputField("平时分", usual, { usual = it }, keyboard = KeyboardType.Decimal, error = error(usual))
                    InputField("平时占比（%）", percent, { percent = it }, keyboard = KeyboardType.Decimal, error = error(percent))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        for (choice in listOf("40", "50")) {
                            FilterChip(percent == choice, { percent = choice }, { Text("平时 $choice%") })
                        }
                        if (weight != null) SecondaryText("期末 ${(BigDecimal(100) - weight).stripTrailingZeros().toPlainString()}%")
                    }
                    InputField("目标总评", target, { target = it }, keyboard = KeyboardType.Decimal, error = error(target))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in listOf("60", "70", "80", "90")) {
                            FilterChip(target == choice, { target = choice }, { Text("$choice 分") })
                        }
                    }
                }
            }
            item { SecondaryText("按百分制加权，使用取整前的总评判断是否达到目标。课程占比与单项及格要求以教学大纲为准。") }
        }
    }
}

@Composable
internal fun AwaitedGradesScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, back: () -> Unit) {
    val now by rememberTimetableTime()
    val terms = remember(data.terms, data.exams, data.pendingTimetables) {
        val labels = data.exams.associate { it.id to it.label } + data.terms.associate { it.id to it.label } +
            data.pendingTimetables.associate { it.term to it.label }
        labels.toSortedMap(compareByDescending<String> { it.substringBefore('/').toIntOrNull() }
            .thenByDescending { it.substringAfter('/').toIntOrNull() }.thenByDescending { it })
    }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    val today = now.toLocalDate()
    val active = data.terms.timetableAt(today, null)?.takeIf { it.weekAt(today) in 1..it.weeks }
    val selected = choice?.takeIf { it in terms } ?: active?.id ?: terms.keys.firstOrNull()
    val term = data.terms.firstOrNull { it.id == selected }
    val context = LocalContext.current
    ToolkitScreen("待出分列表", back, actions = {
        IconButton({ open(Destination.CaptureGrades) }) { Icon(Icons.Rounded.Refresh, "同步成绩") }
    }) { padding ->
        if (selected == null) {
            Content(padding) {
                item {
                    EmptyStateCard("暂无课程安排", "同步课表、考表和成绩后可核对待出分课程。", Icons.Rounded.PendingActions) {
                        Button({ open(Destination.Sync) }) { Text("同步教务数据") }
                    }
                }
            }
            return@ToolkitScreen
        }
        WithSchedule(term, model) { version ->
            val exams = data.exams.firstOrNull { it.id == selected }?.exams
            val classes = remember(term, version) { if (term != null && version != null) term.homeClasses(version) else emptyList() }
            val awaiting = remember(data.grades, data.rawGrades, data.plan, classes, exams, selected, now) {
                awaitedGrades(selected, classes, exams.orEmpty(), data.rawGrades + data.grades, now, data.plan)
            }
            Content(padding, modifier = Modifier.testTag("待出分内容")) {
                item { StudyTermPicker(terms, selected) { choice = it } }
                if (data.stats == null) {
                    item { EmptyStateCard("请先同步成绩", "需要本学期的成绩记录才能核对。", Icons.Rounded.PendingActions) {
                        Button({ open(Destination.CaptureGrades) }) { Text("同步成绩") }
                    } }
                    return@Content
                }
                item {
                    HeroCard {
                        Text("待出分 ${awaiting.size} 门", style = MaterialTheme.typography.headlineMedium)
                        Text("已考试 ${awaiting.count { it.examined }} 门 · 仅已结课 ${awaiting.count { !it.examined }} 门")
                        data.lastModuleChecks[CaptureKind.Grades]?.checkedAt?.let { Text("成绩检查于 ${instantLabel(it)}") }
                    }
                }
                if (version == null || exams == null) item {
                    ToolkitCard {
                        if (version == null) {
                            SecondaryText("课表日期尚未确定，当前仅按考表核对。")
                            TextButton({ open(Destination.Timetable) }) { Text("查看课表") }
                        }
                        if (exams == null) {
                            SecondaryText("本学期缺少考表，结课时间仅供参考。")
                            TextButton({ open(Destination.CaptureExams) }) { Text("同步考表") }
                        }
                    }
                }
                for ((examined, rows) in awaiting.groupBy(AwaitedGrade::examined).entries.sortedByDescending { it.key }) {
                    item { Heading(if (examined) "考试已结束" else "已结课 · 待确认") }
                    items(rows) { row ->
                        val date = row.end.toLocalDate()
                        val days = ChronoUnit.DAYS.between(date, now.toLocalDate())
                        ToolkitCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(row.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                StatusPill(if (days == 0L) "今天" else "$days 天前", Meaning.Info)
                            }
                            SecondaryText("${date.dayTitle} · " + if (examined) "考试结束" else "最后一次课")
                        }
                    }
                }
                if (awaiting.isEmpty()) item { SecondaryText("已保存的安排中暂无待出分课程") }
                if (selected == "2026/3" && awaiting.any { it.examined }) item {
                    ToolkitCard {
                        SecondaryText("本学期录入时限一般为考后两周，最后一周的考试为一周。实际公布时间以教务平台为准。")
                        TextButton({ openProjectLink(context, model, "https://jwc.xzhmu.edu.cn/info/1093/5828.htm") }) {
                            Text("查看徐医成绩录入通知")
                        }
                    }
                }
            }
        }
    }
}
