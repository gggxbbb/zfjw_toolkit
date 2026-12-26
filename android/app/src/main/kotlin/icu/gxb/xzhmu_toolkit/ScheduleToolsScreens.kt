package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun ScheduleTool(data: ToolkitData, model: ToolkitModel, visits: Boolean, back: () -> Unit) {
    val now by rememberTimetableTime()
    var selected by rememberSaveable { mutableStateOf(model.selectedTerm) }
    val today = now.toLocalDate()
    val term = data.terms.timetableAt(today, selected)
    ToolkitScreen(if (visits) "见习日程" else "两周课表对比", back) { padding ->
        if (term == null) {
            Content(padding) { item { Text("请先设置课表的开学日期") } }
            return@ToolkitScreen
        }
        WithSchedule(term, model) { version ->
            val sessions = version?.sessions.orEmpty()
            val terms = data.terms.sortedByDescending { it.monday }.associate { it.id to it.label }
            val showWeek: (Int) -> Unit = { week ->
                model.selectTimetableWeek(term.id, week)
                back()
            }
            val selector: @Composable () -> Unit = { StudyTermPicker(terms, term.id) { selected = it } }
            key(term.id) {
                if (visits) {
                    val schedule = remember(term, sessions) { visitSchedule(term, sessions) }
                    VisitAgenda(padding, schedule, data.visitPreparations, model, now, selector, showWeek)
                } else {
                    val original = data.terms.timetableAt(today, model.selectedTerm)
                    WeekComparison(padding, term, sessions, term.weekAt(today),
                        model.selectedWeek.takeIf { original?.id == term.id }, selector, showWeek)
                }
            }
        }
    }
}

@Composable
private fun VisitAgenda(
    padding: PaddingValues, visits: List<CampusClass>, preparations: Map<String, VisitPreparation>, model: ToolkitModel,
    now: java.time.LocalDateTime, selector: @Composable () -> Unit, showWeek: (Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val upcoming = visits.filter { it.ends > now }
    var past by rememberSaveable { mutableStateOf(upcoming.isEmpty()) }
    var search by rememberSaveable { mutableStateOf("") }
    val filtered = (if (past) visits.filter { it.ends <= now }.asReversed() else upcoming).filter { entry ->
        listOf(entry.session.name, entry.session.location, entry.session.group, entry.session.teacher,
            preparations[entry.visitId]?.meeting.orEmpty()).any { it.contains(search.trim(), true) }
    }
    Content(padding, modifier = Modifier.testTag("见习内容")) {
        item { selector() }
        if (visits.isEmpty()) {
            item { EmptyStateCard("本学期暂无见习", "这里汇总课表中标记为见习的课次。", Icons.Rounded.LocalHospital) {} }
            return@Content
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InputField("搜索课程、地点或教师", search, { search = it }, leadingIcon = Icons.Rounded.Search)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!past, { past = false }, { Text("待参加 ${upcoming.size}") })
                    FilterChip(past, { past = true }, { Text("已结束 ${visits.size - upcoming.size}") })
                }
            }
        }
        if (filtered.isEmpty()) item { SecondaryText("没有符合条件的见习") }
        for ((date, day) in filtered.groupBy { it.date }) {
            item { Heading(date.dayTitle) }
            items(day) { entry ->
                val session = entry.session
                val prep = preparations[entry.visitId]
                ToolkitCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(session.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        StatusPill(session.timeText, Meaning.Info)
                    }
                    IconLine(Icons.Rounded.LocationOn, session.location.ifBlank { "地点待定" })
                    val info = listOf(session.teacher, session.group).filter(String::isNotBlank).joinToString(" · ")
                    if (info.isNotEmpty()) SecondaryText(info)
                    if (prep != null) {
                        HorizontalDivider()
                        if (prep.meeting.isNotBlank()) IconLine(Icons.Rounded.Groups, prep.meeting)
                        prep.items.forEachIndexed { index, item ->
                            StudyCheck(item.name, item.ready, !model.busy) { ready ->
                                val updated = prep.items.mapIndexed { i, old -> if (index == i) old.copy(ready = ready) else old }
                                model.update({ savePreparation(entry.visitId, prep.copy(items = updated)) })
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ editing = entry.visitId }) { Text(if (prep == null) "添加见习准备" else "编辑见习准备") }
                        TextButton({ showWeek(session.week) }) { Text("查看第 ${session.week} 周") }
                    }
                }
            }
        }
    }
    visits.firstOrNull { it.visitId == editing }?.let { visit ->
        VisitEditor(preparations[visit.visitId], { editing = null }) { preparation ->
            model.update({ savePreparation(visit.visitId, preparation) }) { editing = null }
        }
    }
}

@Composable
internal fun StudyCheck(label: String, checked: Boolean, enabled: Boolean = true, onCheck: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Checkbox, onValueChange = onCheck),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(checked, null, enabled = enabled)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun VisitEditor(previous: VisitPreparation?, dismiss: () -> Unit, save: (VisitPreparation?) -> Unit) {
    var meeting by rememberSaveable { mutableStateOf(previous?.meeting.orEmpty()) }
    var items by rememberSaveable { mutableStateOf(previous?.items.orEmpty().map { it.name }) }
    var next by rememberSaveable { mutableStateOf("") }
    var duplicate by rememberSaveable { mutableStateOf(false) }
    fun addItem() {
        val text = next.trim()
        if (text.isEmpty()) return
        duplicate = text in items
        if (!duplicate) {
            items = items + text
            next = ""
        }
    }
    EditorSheet("见习准备", dismiss, if (duplicate) "清单中已有这一项" else null, onSave = {
        addItem()
        if (!duplicate) {
            val check = items.map { name -> previous?.items?.firstOrNull { it.name == name } ?: VisitItem(name, false) }
            save(VisitPreparation(meeting.trim(), check).takeIf { it.meeting.isNotEmpty() || it.items.isNotEmpty() })
        }
    }) {
        InputField("集合时间与地点", meeting, { meeting = it })
        Heading("携带物品")
        for (name in items) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f))
                IconButton({ items = items - name }) { Icon(Icons.Rounded.Close, "移除$name") }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (item in listOf("白大褂", "听诊器", "学生证", "见习记录本").filterNot { it in items }) {
                AssistChip({ items = items + item }, { Text(item) }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            InputField("其他物品", next, { next = it; duplicate = false }, Modifier.weight(1f))
            IconButton({ addItem() }, enabled = next.isNotBlank()) { Icon(Icons.Rounded.Add, "添加物品") }
        }
    }
}

@Composable
private fun WeekComparison(
    padding: PaddingValues, term: TimetableTerm, sessions: List<ClassSession>, actual: Int, selected: Int?,
    selector: @Composable () -> Unit, showWeek: (Int) -> Unit,
) {
    val lastPair = (term.weeks - 1).coerceAtLeast(1)
    var first by rememberSaveable(lastPair) { mutableIntStateOf((selected ?: actual).coerceIn(1, lastPair)) }
    var category by rememberSaveable(first) { mutableStateOf<String?>(null) }
    val changes = remember(sessions, first) { compareWeeks(sessions, first) }
    val visible = changes.filter { category == null || category == it.action }
    Content(padding, modifier = Modifier.testTag("两周对比内容")) {
        item { selector() }
        if (term.weeks < 2) {
            item { SecondaryText("本学期只有一周课表") }
            return@Content
        }
        item {
            HeroCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ first-- }, enabled = first > 1) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "向前一周") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("第 $first 周 → 第 ${first + 1} 周", style = MaterialTheme.typography.titleMedium)
                        Text("${term.dateFor(first, 1).format(studyDate)} 至 ${term.dateFor(first + 1, 7).format(studyDate)}",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton({ first++ }, enabled = first < lastPair) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, "向后一周") }
                }
                if (first != actual && actual in 1..lastPair) TextButton({ first = actual }) { Text("对比本周与下周") }
                if (first < actual && actual == term.weeks) Text("本周是学期最后一周")
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (action in listOf("新增", "取消", "调整")) {
                        FilterChip(category == action, { category = if (category == action) null else action },
                            { Text("$action ${changes.count { it.action == action }}") })
                    }
                }
                SecondaryText("取消表示后一周没有对应课次。")
            }
        }
        if (visible.isEmpty()) item { Text(if (category == null) "两周课程安排相同" else "暂无这类变化") }
        items(visible) { change ->
            ToolkitCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatusPill(change.action, when (change.action) {
                        "新增" -> Meaning.Success
                        "取消" -> Meaning.Danger
                        else -> Meaning.Warning
                    })
                    Text(change.course.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    change.course.teachingType?.let { SecondaryText(it.label) }
                }
                for (session in listOfNotNull(change.before, change.after)) {
                    HorizontalDivider()
                    val date = term.dateFor(session.week, session.day)
                    Text("${date.dayTitle} · ${session.timeText}", style = MaterialTheme.typography.titleSmall)
                    SecondaryText(listOf(session.location.ifBlank { "地点待定" }, session.teacher, session.group)
                        .filter(String::isNotBlank).joinToString(" · "))
                }
                TextButton({ showWeek(change.course.week) }) { Text("查看第 ${change.course.week} 周") }
            }
        }
    }
}
