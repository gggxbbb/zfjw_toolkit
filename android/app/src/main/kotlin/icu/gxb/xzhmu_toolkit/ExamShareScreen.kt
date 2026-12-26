package icu.gxb.xzhmu_toolkit

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun ExamShareScreen(
    schedule: ExamSchedule, exams: List<Exam>, model: ToolkitModel, initial: List<Int>?, single: Boolean, back: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initial?.filter { it in exams.indices } ?: exams.indices.toList()) }
    var includeSeats by rememberSaveable { mutableStateOf(false) }
    var seats by rememberSaveable { mutableStateOf(List(exams.size) { "" }) }
    var direct by rememberSaveable { mutableStateOf(single && selected.size == 1) }
    var preview by rememberSaveable { mutableStateOf(direct) }
    if (preview && selected.isNotEmpty()) {
        val entries = selected.sorted().map { ExamCardEntry.from(exams[it], seats[it].takeIf { includeSeats }) }
        val select: () -> Unit = { direct = false; preview = false }
        val close = if (direct) back else select
        BackHandler(onBack = close)
        ExamCardPreview(schedule.label, entries, model, close, select)
        return
    }
    ToolkitScreen("分享考表", back, actions = {
        TextButton({ preview = true }, enabled = selected.isNotEmpty()) { Text("预览 (${selected.size})") }
    }) { padding ->
        Content(padding, modifier = Modifier.testTag("分享考表内容")) {
            item {
                ToolkitCard {
                    Text(schedule.label, style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已选 ${selected.size} 场", Modifier.weight(1f))
                        TextButton({ selected = if (selected.size == exams.size) emptyList() else exams.indices.toList() }) {
                            Text(if (selected.size == exams.size) "取消全选" else "全选")
                        }
                    }
                    HorizontalDivider()
                    StudyCheck("在卡片中显示座位号", includeSeats) { includeSeats = it }
                    if (selected.size > examsPerImage) SecondaryText("每张卡片最多 $examsPerImage 场，可逐张保存或分享。")
                }
            }
            itemsIndexed(exams) { index, exam ->
                val chosen = index in selected
                ToolkitCard {
                    StudyCheck(exam.name, chosen) { selected = if (it) selected + index else selected - index }
                    SecondaryText(listOf(exam.start?.toLocalDate()?.dayTitle, exam.timeRange).filterNotNull().joinToString(" · "))
                    Text(exam.location.ifBlank { "考场待定" })
                    if (chosen && includeSeats) InputField("座位号（选填）", seats[index], { value ->
                        seats = seats.mapIndexed { i, seat -> if (i == index) value else seat }
                    })
                }
            }
            item {
                Button({ preview = true }, enabled = selected.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Text("预览考试卡片")
                }
            }
        }
    }
}

@Composable
private fun ExamCardPreview(
    term: String, entries: List<ExamCardEntry>, model: ToolkitModel, back: () -> Unit, select: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val cards = entries.chunked(examsPerImage)
    var index by rememberSaveable { mutableIntStateOf(0) }
    var saving by rememberSaveable { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val name = saving
        saving = null
        if (uri != null && name != null) model.run({
            val file = File(context.cacheDir, "exam-cards/$name")
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "无法打开保存位置" }.use { output ->
                file.inputStream().use { it.copyTo(output) }
            }
        }) { model.message("已保存考试卡片") }
    }
    val result by key(index, entries, scheme) {
        produceState<Result<Bitmap>?>(null) {
            value = try {
                Result.success(withContext(Dispatchers.Default) {
                    renderExamCard(term, cards[index], scheme, index + 1, cards.size)
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }
    val image = result?.getOrNull()
    ToolkitScreen("考试卡片", back, loading = result == null, actions = {
        IconButton(enabled = image != null && !model.busy, onClick = {
            model.run({ cacheExamCard(context, checkNotNull(image)) }) { file ->
                saving = file.name
                save.launch("徐医考试安排-${index + 1}.png")
            }
        }) { Icon(Icons.Rounded.Download, "保存图片") }
        IconButton(enabled = image != null && !model.busy, onClick = {
            model.run({ examCardIntent(context, cacheExamCard(context, checkNotNull(image))) }) { intent ->
                context.startActivity(Intent.createChooser(intent, "分享考试卡片"))
            }
        }) { Icon(Icons.Rounded.Share, "分享图片") }
    }) { padding ->
        Content(padding, maxWidth = 550.dp) {
            if (cards.size > 1) item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ index-- }, enabled = index > 0 && !model.busy) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "上一张")
                    }
                    Text("第 ${index + 1} 张，共 ${cards.size} 张")
                    IconButton({ index++ }, enabled = index < cards.lastIndex && !model.busy) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, "下一张")
                    }
                }
            }
            result?.exceptionOrNull()?.let { error ->
                item { Text(error.message ?: "生成图片失败", color = MaterialTheme.colorScheme.error) }
            }
            if (image != null) item {
                Image(image.asImageBitmap(), cards[index].joinToString("，") { "${it.name} ${it.date} ${it.time} ${it.place}" },
                    modifier = Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
            }
            item { OutlinedButton(select, Modifier.fillMaxWidth()) { Text("重新选择场次") } }
        }
    }
}
