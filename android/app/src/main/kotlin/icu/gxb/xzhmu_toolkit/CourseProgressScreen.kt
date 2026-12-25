package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val courseDateFormat = DateTimeFormatter.ofPattern("yyyy年M月d日")

@Composable
internal fun rememberTimetableTime() = produceState(LocalDateTime.now(campusZone)) {
    while (true) {
        delay(15_000)
        value = LocalDateTime.now(campusZone)
    }
}

@Composable
internal fun CourseProgressScreen(
    data: ToolkitData?, termId: String, model: ToolkitModel, back: () -> Unit, onOpenWeek: (Int) -> Unit,
) {
    val term = data?.terms?.firstOrNull { it.id == termId }
    var retry by remember { mutableIntStateOf(0) }
    val now by rememberTimetableTime()
    val progress by produceState<Result<List<CourseSchedule>>?>(null, term, retry) {
        value = null
        if (term == null) return@produceState
        value = try {
            val version = model.store.latestTimetable(term.id)
            Result.success(courseSchedules(term, version?.sessions.orEmpty()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    ToolkitScreen(Destination.CourseProgress.title, back = back) { padding ->
        val courses = progress?.getOrNull()
        when {
            data == null -> LoadState(padding, model.loadError, model::refresh)
            term == null -> Content(padding) {
                item { Text("未找到该学期的课表") }
            }
            courses == null -> LoadState(padding, progress?.exceptionOrNull()?.let { it.message ?: "读取课程进度失败" }) { retry++ }
            else -> CourseProgressList(padding, term, courses, now, onOpenWeek)
        }
    }
}

@Composable
private fun CourseProgressList(
    padding: PaddingValues, term: TimetableTerm, courses: List<CourseSchedule>, now: LocalDateTime,
    onOpenWeek: (Int) -> Unit,
) {
    var filter by rememberSaveable(term.id) { mutableStateOf(CourseFilter.All) }
    var byEnd by rememberSaveable(term.id) { mutableStateOf(false) }
    val visible = remember(courses, filter, byEnd, now) { courses.visibleCourses(now, filter, byEnd) }
    Content(padding, maxWidth = 1120.dp, modifier = Modifier.testTag("课程进度列表")) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(term.label, style = MaterialTheme.typography.titleMedium)
                SheetCard {
                    SheetInfoRow("课程总数", "${courses.size} 门")
                    SheetInfoRow("有见习的课程", "${courses.count { it.observership != null }} 门", divider = true)
                }
                FlowRow(Modifier.fillMaxWidth().testTag("课程进度筛选"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (choice in CourseFilter.entries) {
                        FilterChip(filter == choice, { filter = choice }, { Text(choice.label) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, "排序", Modifier.align(Alignment.CenterVertically))
                    FilterChip(!byEnd, { byEnd = false }, { Text("按开课时间") })
                    FilterChip(byEnd, { byEnd = true }, { Text("按结课倒计时") })
                }
            }
        }
        if (visible.isEmpty()) item { Text("没有符合条件的课程") }
        items(visible, key = CourseSchedule::name) { course -> CourseCountdownCard(course, now, onOpenWeek) }
    }
}

@Composable
private fun CourseCountdownCard(course: CourseSchedule, now: LocalDateTime, onOpenWeek: (Int) -> Unit) {
    val days = course.daysUntilEnd(now)
    val week = course.nextSessionWeek(now) ?: course.lastSessionWeek
    HomeCardSurface(
        modifier = Modifier.testTag("课程卡片 ${course.name}").semantics { contentDescription = "定位至第 $week 周课表" },
        onClick = { onOpenWeek(week) },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(course.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("还剩 ${course.remainingSessions(now)} 次课", style = MaterialTheme.typography.bodyMedium)
                CourseDates(course) { label, value ->
                    Text("$label $value", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when (days) {
                null -> CountdownTile("已结课", tone = Meaning.Neutral)
                0L -> CountdownTile("今天", caption = "结课")
                1L -> CountdownTile("明天", caption = "结课")
                else -> CountdownTile(days.toString(), caption = "天后结课", largeNumber = true)
            }
        }
    }
}

@Composable
internal fun CourseProgressCard(course: CourseSchedule, now: LocalDateTime) {
    val remaining = course.remainingSessions(now)
    val days = course.daysUntilEnd(now)
    val endStatus = when (days) {
        null -> "已结课"
        0L -> "今天结课"
        else -> "还有 $days 天结课"
    }
    SheetCard {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "还剩 $remaining 次课 · $endStatus",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CourseDates(course) { label, value -> SheetInfoRow(label, value, divider = true) }
    }
}

@Composable
private fun CourseDates(course: CourseSchedule, date: @Composable (label: String, value: String) -> Unit) {
    date("开课日期", course.firstClass.format(courseDateFormat))
    date("结课日期", course.lastClassEnd.toLocalDate().format(courseDateFormat))
    course.observership?.let { dates ->
        val first = dates.start.format(courseDateFormat)
        val last = dates.endInclusive.format(courseDateFormat)
        date("见习日期", if (first == last) first else "$first 至 $last")
    }
}
