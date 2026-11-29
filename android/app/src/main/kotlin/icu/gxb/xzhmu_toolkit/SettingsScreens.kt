package icu.gxb.xzhmu_toolkit

import androidx.compose.material.icons.rounded.Palette
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.apache.commons.io.input.BoundedInputStream
import java.nio.ByteBuffer
import java.time.LocalDate

@Composable
internal fun SettingsScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit) {
    var editGoals by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val busy = LocalBusy.current
    Screen("设置") { padding ->
        Content(padding) {
            if (android.os.Build.VERSION.SDK_INT >= 31) item {
                SettingsGroup("外观与显示") {
                    SettingsRow(
                        title = "跟随系统动态配色",
                        icon = androidx.compose.material.icons.Icons.Rounded.Palette,
                        trailing = {
                            Switch(data.dynamicColorEnabled, { model.setting(dynamicColorFlag, it) }, enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = "跟随系统动态配色" })
                        },
                    )
                }
            }
            item {
                Section("GPA 设置") {
                    Goal.entries.forEach { goal -> Metric(goal.label, display(data.goals.getValue(goal))) }
                    TextButton(onClick = { editGoals = true }, enabled = !busy) { Text("编辑 GPA 设置") }
                }
            }
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                ) {
                    ListItem(
                        headlineContent = { Text("课表") },
                        supportingContent = { Text("显示离线课表和历史快照") },
                        trailingContent = {
                            Switch(data.timetableEnabled, { model.setting(timetableFlag, it) }, enabled = !busy)
                        },
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = { open(Destination.Backup) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                ) { Text("数据与备份") }
            }
            item {
                Section("关于") {
                    Metric("徐医工具箱", BuildConfig.VERSION_NAME)
                    if (BuildConfig.GIT_COMMIT.isNotBlank()) Metric("提交", BuildConfig.GIT_COMMIT.take(12))
                    if (BuildConfig.BUILD_TIME_UTC.isNotBlank()) Metric("构建时间", BuildConfig.BUILD_TIME_UTC)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { openProjectLink(context, model, "") }) { Text("源代码") }
                        TextButton(onClick = { openProjectLink(context, model, "/releases") }) { Text("版本发布") }
                    }
                }
            }
        }
    }
    if (editGoals) {
        val initial = Goal.entries.map { display(data.goals.getValue(it)) }
        var values by rememberSaveable { mutableStateOf(ArrayList(initial)) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        EditDialog("编辑 GPA 设置", { editGoals = false }, error, onSave = {
            val parsed = values.map { it.trim().toDoubleOrNull()?.takeIf { v -> v.isFinite() && v > 0 } }
            val invalid = values.indices.firstOrNull { values[it].isNotBlank() && parsed[it] == null }
            if (invalid != null) {
                error = "${Goal.entries[invalid].label}须为正数，留空可使用默认值"
            } else {
                model.update({ saveGoals(Goal.entries.zip(parsed).toMap()) }) { editGoals = false }
            }
        }) {
            Goal.entries.forEachIndexed { index, goal ->
                InputField(goal.label, values[index], { value -> values = ArrayList(values).apply { set(index, value) } },
                    KeyboardType.Decimal)
            }
        }
    }
}

private fun openProjectLink(context: Context, model: ToolkitModel, path: String) {
    val url = Uri.parse("https://github.com/gggxbbb/zfjw_toolkit$path")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url))
    } catch (_: android.content.ActivityNotFoundException) {
        model.message("请安装浏览器后打开链接")
    }
}

@Composable
internal fun BackupScreen(data: ToolkitData, model: ToolkitModel, back: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val busy = LocalBusy.current
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var replace by remember { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var csvTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({
            val text = resolver.readDocument(uri, 64 * 1024 * 1024)
            model.store.previewBackup(BackupDocument.parse(text))
        }) { preview = it }
    }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.run({
            resolver.writeDocument(uri, model.store.exportBackup().encode().toByteArray(Charsets.UTF_8))
        }) { model.message("完整备份已保存") }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val target = csvTarget
            val current = data.grades
            model.run({
                val records = if (target == null) current else model.store.gradesFor(target)
                require(records.isNotEmpty()) { "没有可导出的成绩" }
                resolver.writeDocument(uri, gradesCsv(records))
            }) { model.message("成绩文件已保存") }
        }
    }
    val pending = preview
    Screen("数据与备份", back) { padding ->
        Content(padding) {
            if (pending == null) {
                item {
                    Section("完整备份") {
                        Text("备份包含成绩快照、教学计划、手动修改、课表和应用设置。")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { saveBackup.launch("徐医工具箱-${LocalDate.now()}.json") }, enabled = !busy) {
                                Text("导出完整备份")
                            }
                            FilledTonalButton(onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                                enabled = !busy) { Text("导入完整备份") }
                        }
                    }
                }
                item {
                    Section("成绩 CSV") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                csvTarget = null
                                saveCsv.launch("当前成绩-${LocalDate.now()}.csv")
                            }, enabled = !busy && data.grades.isNotEmpty()) { Text("导出当前成绩") }
                            OutlinedButton(onClick = { history = true }, enabled = !busy && data.gradeHistory.isNotEmpty()) {
                                Text("导出历史成绩")
                            }
                        }
                    }
                }
            } else {
                item {
                    Section("导入预览") {
                        BackupTable.entries.forEach { table ->
                            Metric(table.label, "新增 ${pending.added.getValue(table)} · 重复 ${pending.skipped.getValue(table)}")
                        }
                        if (pending.conflicts.isNotEmpty()) {
                            HorizontalDivider()
                            Text("${pending.conflicts.size} 项冲突", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                items(pending.conflicts.size) { index ->
                    ListItem(headlineContent = { Text(pending.conflicts[index]) })
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            model.update({ restoreBackup(pending, false) }) {
                                preview = null
                                model.message("已合并备份")
                            }
                        }, enabled = !busy && pending.conflicts.isEmpty()) { Text("合并数据") }
                        OutlinedButton(onClick = { replace = true }, enabled = !busy) { Text("替换本机数据") }
                        TextButton(onClick = { preview = null }, enabled = !busy) { Text("取消导入") }
                    }
                }
            }
        }
    }
    if (history) {
        PickerDialog("选择历史成绩", data.gradeHistory, { "${instantLabel(it.capturedAt)} · ${it.sourceLabel}" },
            dismiss = { history = false }) { snapshot ->
            history = false
            csvTarget = snapshot.id
            saveCsv.launch("历史成绩-${snapshot.id.take(8)}.csv")
        }
    }
    if (replace && pending != null) {
        Confirm("替换本机数据", "本机的成绩、课表和设置将被备份中的内容替换。", "确认替换", { replace = false }) {
            model.update({ restoreBackup(pending, true) }) {
                replace = false
                preview = null
                model.message("本机数据已恢复")
            }
        }
    }
}

internal fun ContentResolver.readDocument(uri: Uri, limit: Int): String =
    checkNotNull(openInputStream(uri)) { "无法打开所选文件" }.use { input ->
        val bytes = BoundedInputStream.builder().setInputStream(input).setMaxCount(limit.toLong() + 1)
            .setPropagateClose(false).get().use { it.readBytes() }
        require(bytes.size <= limit) { "文件超过 ${limit / (1024 * 1024)} MB" }
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    }

private fun ContentResolver.writeDocument(uri: Uri, bytes: ByteArray) {
    checkNotNull(openOutputStream(uri, "wt")) { "无法打开保存位置" }.use { it.write(bytes) }
}
