package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val courseDateFormat = DateTimeFormatter.ofPattern("yyyy年M月d日")

@Composable
internal fun CourseProgressSheet(term: TimetableTerm, courses: List<CourseSchedule>, now: LocalDateTime, close: () -> Unit) {
    ToolkitBottomSheet("课程进度", close, scrollable = false, subtitle = term.label) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            modifier = Modifier.fillMaxWidth().testTag("课程进度列表"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SheetCard {
                    SheetInfoRow("课程总数", "${courses.size} 门")
                    SheetInfoRow("有见习的课程", "${courses.count { it.observership != null }} 门", divider = true)
                }
            }
            items(courses, key = CourseSchedule::name) { course ->
                CourseProgressCard(course, now, showName = true)
            }
        }
    }
}

@Composable
internal fun CourseProgressCard(course: CourseSchedule, now: LocalDateTime, showName: Boolean = false) {
    val remaining = course.remainingSessions(now)
    val days = course.daysUntilEnd(now)
    val endStatus = when (days) {
        null -> "已结课"
        0L -> "今天结课"
        else -> "还有 $days 天结课"
    }
    SheetCard {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showName) Text(course.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "还剩 $remaining 次课 · $endStatus",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SheetInfoRow("开课日期", course.firstClass.format(courseDateFormat), divider = true)
        SheetInfoRow("结课日期", course.lastClassEnd.toLocalDate().format(courseDateFormat), divider = true)
        course.observership?.let { dates ->
            val first = dates.start.format(courseDateFormat)
            val last = dates.endInclusive.format(courseDateFormat)
            SheetInfoRow("见习日期", if (first == last) first else "$first 至 $last", divider = true)
        }
    }
}
