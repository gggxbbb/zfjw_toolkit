package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

@Composable
internal fun GradeImportReview(records: List<CourseRecord>, save: () -> Unit) {
    val semesters = remember(records) {
        records.sortedByDescending(CourseRecord::semesterOrder).groupBy { record ->
            val year = record.xnmmc?.takeIf(String::isNotBlank) ?: record.xnm.orEmpty()
            val termName = record.xqmmc.orEmpty()
            val term = when {
                termName.isBlank() -> record.xqm?.takeIf(String::isNotBlank)?.let { "学期代码 $it" }.orEmpty()
                termName.all(Char::isDigit) || termName in listOf("一", "二", "三") -> "第${termName}学期"
                else -> termName
            }
            listOf(year, term).filter(String::isNotBlank).joinToString(" ").ifEmpty { "学期未注明" }
        }
    }
    val courseCount = remember(records) { records.distinctBy(CourseRecord::key).size }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f)) {
            Content(PaddingValues()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Heading("核对导入成绩")
                        Text("${records.size} 条成绩记录 · $courseCount 门课程", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                for ((semester, rows) in semesters) {
                    item { Text(semester, style = MaterialTheme.typography.titleMedium) }
                    items(rows.size) { index ->
                        val record = rows[index]
                        val grade = record.cj?.takeIf(String::isNotBlank) ?: record.bfzcj?.takeIf(String::isNotBlank)
                        DetailValue(record.name, grade ?: "成绩未注明")
                    }
                }
            }
        }
        Button(onClick = save, enabled = !LocalBusy.current,
            modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("保存导入成绩")
        }
    }
}
