package icu.gxb.xzhmu_toolkit

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.apache.commons.io.input.BoundedInputStream
import java.nio.ByteBuffer
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(data: ToolkitData, model: ToolkitModel, open: (Destination) -> Unit, back: () -> Unit) {
    var editGoals by rememberSaveable { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<ReleaseUpdate.Available?>(null) }
    val context = LocalContext.current
    val busy = LocalBusy.current
    val scope = rememberCoroutineScope()
    val (_, dormSnapshot) = rememberElectricitySnapshot()
    val (updateStore, updateSnapshot) = rememberReleaseUpdateSnapshot()
    val dormSubtitle = remember(dormSnapshot) {
        val latest = dormSnapshot.latest
        when {
            !dormSnapshot.configured -> "粘贴企业微信水电链接，查看余额与预测"
            latest != null -> buildString {
                val room = dormSnapshot.currentRoom.ifBlank { dormSnapshot.targetRoom?.fullName.orEmpty() }
                if (room.isNotBlank()) append("$room · ")
                append("${display(latest.balance, 2)} 度")
                if (dormSnapshot.alert.hasAlert) append(" · 需注意")
            }
            else -> "已绑定学号 ${dormSnapshot.account?.account.orEmpty()}，待刷新"
        }
    }
    ToolkitScreen("设置", back) { padding ->
        Content(padding, modifier = Modifier.testTag("设置内容")) {
            item {
                SettingsGroup("外观与显示") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsRow(
                            title = "跟随系统动态配色", icon = Icons.Rounded.Palette,
                            trailing = {
                                Switch(data.dynamicColorEnabled, { model.setting(dynamicColorFlag, it) }, enabled = !busy,
                                    modifier = Modifier.semantics { contentDescription = "跟随系统动态配色" })
                            },
                        )
                    }
                    ThemePreview(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && data.dynamicColorEnabled)
                }
            }
            item { SyncSettings(data.syncPreferences, model) }
            item { CalendarSettings(model) }
            item {
                SettingsGroup("宿舍电量") {
                    SettingsRow("宿舍电量与预警", Icons.Rounded.ElectricBolt, dormSubtitle,
                        onClick = { if (!busy) open(Destination.DormElectricity) }, trailing = { SettingsArrow() })
                }
            }
            item {
                SettingsGroup("学业目标") {
                    SettingsRow("GPA 目标与最低要求", Icons.Rounded.Flag,
                        "总 GPA ${display(data.goals.getValue(Goal.TotalTarget))} · 学位 GPA ${display(data.goals.getValue(Goal.DegreeTarget))}",
                        onClick = { if (!busy) editGoals = true }, trailing = { SettingsArrow() })
                }
            }
            item {
                SettingsGroup("数据") {
                    SettingsRow("数据与备份", Icons.Rounded.Backup, "完整备份、成绩表格和历史导出",
                        onClick = { if (!busy) open(Destination.Backup) }, trailing = { SettingsArrow() })
                }
            }
            item {
                SettingsGroup("关于") {
                    AppBadge()
                    SettingsRow(
                        title = "自动检查更新",
                        icon = Icons.Rounded.SystemUpdate,
                        subtitle = "每日启动时检查 GitHub 新版本并在首页提示",
                        divider = true,
                        trailing = {
                            Switch(
                                checked = updateSnapshot.autoCheckEnabled,
                                onCheckedChange = { updateStore.setAutoCheckEnabled(it) },
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = "自动检查更新" },
                            )
                        },
                    )
                    SettingsRow("检查更新", Icons.Rounded.Sync, divider = true, enabled = !checkingUpdate,
                        onClick = {
                            checkingUpdate = true
                            scope.launch {
                                try {
                                    when (val update = performReleaseUpdateCheck(updateStore, BuildConfig.VERSION_NAME)) {
                                        is ReleaseUpdate.Available -> availableUpdate = update
                                        is ReleaseUpdate.Message -> model.message(update.text)
                                    }
                                } finally {
                                    checkingUpdate = false
                                }
                            }
                        }, trailing = {
                            if (checkingUpdate) CircularProgressIndicator(Modifier.size(18.dp).semantics {
                                contentDescription = "正在检查更新"
                            }, strokeWidth = 2.dp) else SettingsArrow()
                        })
                    SettingsRow("源代码", Icons.AutoMirrored.Rounded.OpenInNew, divider = true,
                        onClick = { openProjectLink(context, model, projectUrl) })
                    SettingsRow("版本发布", Icons.AutoMirrored.Rounded.OpenInNew, divider = true,
                        onClick = { openProjectLink(context, model, "$projectUrl/releases") })
                }
            }
        }
    }
    availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = { availableUpdate = null },
            title = { Text("有新版本") },
            text = { Text("当前版本 ${BuildConfig.VERSION_NAME}，最新版本 ${update.version}") },
            dismissButton = { TextButton(onClick = { availableUpdate = null }) { Text("稍后") } },
            confirmButton = {
                Button(onClick = {
                    availableUpdate = null
                    openProjectLink(context, model, update.url)
                }) { Text("查看发布") }
            },
        )
    }
    if (editGoals) {
        val initial = Goal.entries.map { display(data.goals.getValue(it)) }
        var values by rememberSaveable { mutableStateOf(ArrayList(initial)) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        EditorSheet("编辑 GPA 设置", { editGoals = false }, error, onSave = {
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

@Composable
private fun SyncSettings(preferences: SyncPreferences, model: ToolkitModel) {
    var chooseInterval by rememberSaveable { mutableStateOf(false) }
    val enabled = !LocalBusy.current
    SettingsGroup("同步与会话") {
        SyncSettingSwitch("启动时自动静默同步", Icons.Rounded.Sync,
            "打开应用时检查并保存教务更新，在首页查看变化", preferences.autoOnLaunch, enabled) {
            model.setting(autoSyncOnLaunchFlag, it)
        }
        SettingsRow("自动同步间隔", Icons.Rounded.Schedule, syncIntervalLabel(preferences.intervalHours),
            divider = true, enabled = preferences.autoOnLaunch && enabled,
            onClick = { chooseInterval = true }, trailing = { SettingsArrow() })
        SyncSettingSwitch("启动时静默刷新登录态", Icons.Rounded.Key,
            "后台检查并刷新数字徐医会话。学校会话到期后需要重新登录。", preferences.keepSessionAlive, enabled, divider = true) {
            model.setting(keepSessionAliveFlag, it)
        }
        SyncSettingSwitch("仅在 Wi-Fi 下后台联网", Icons.Rounded.Wifi,
            "限制静默同步和会话刷新使用 Wi-Fi", preferences.wifiOnly, enabled, divider = true) {
            model.setting(backgroundSyncWifiOnlyFlag, it)
        }
    }
    if (chooseInterval) {
        ToolkitPickerSheet("自动同步间隔", syncIntervals, ::syncIntervalLabel, { chooseInterval = false },
            current = preferences.intervalHours) { hours -> model.setting(autoSyncIntervalHoursKey, hours) { chooseInterval = false } }
    }
}

private fun syncIntervalLabel(hours: Int) = when (hours) {
    0 -> "每次启动"
    12 -> "每 12 小时（推荐）"
    else -> "每 $hours 小时"
}

@Composable
private fun SyncSettingSwitch(
    label: String, icon: ImageVector, subtitle: String, checked: Boolean, enabled: Boolean,
    divider: Boolean = false, change: (Boolean) -> Unit,
) {
    SettingsRow(label, icon, subtitle, divider = divider, trailing = {
        Switch(checked, change, enabled = enabled, modifier = Modifier.semantics { contentDescription = label })
    })
}

@Composable
private fun ThemePreview(dynamic: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val label = if (dynamic) "系统动态色" else "徐医蓝品牌色"
    Row(Modifier.padding(start = 56.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (color in listOf(scheme.primary, scheme.secondary, scheme.tertiary)) {
            Box(Modifier.size(12.dp).background(color, CircleShape))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsArrow() {
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
}

@Composable
private fun AppBadge() {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Image(painterResource(R.mipmap.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(48.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("徐医工具箱", style = MaterialTheme.typography.titleMedium)
            Text("版本 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium)
            if (BuildConfig.GIT_COMMIT.isNotBlank()) {
                Text("提交 ${BuildConfig.GIT_COMMIT.take(12)}", style = MaterialTheme.typography.labelMedium)
            }
            if (BuildConfig.BUILD_TIME_UTC.isNotBlank()) {
                Text("构建时间 ${BuildConfig.BUILD_TIME_UTC}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

internal fun openProjectLink(context: Context, model: ToolkitModel, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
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
    ToolkitScreen("数据与备份", back) { padding ->
        Content(padding) {
            if (pending == null) {
                item {
                    ToolkitCard {
                        IconLine(Icons.Rounded.Backup, "完整备份（JSON）")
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
                    ToolkitCard {
                        IconLine(Icons.Rounded.Description, "成绩表格（CSV）")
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
                    ToolkitCard {
                        Heading("导入预览")
                        BackupTable.entries.forEach { table ->
                            DetailValue(table.label, "新增 ${pending.added.getValue(table)} · 重复 ${pending.skipped.getValue(table)}")
                        }
                        if (pending.conflicts.isNotEmpty()) {
                            StatusPill("${pending.conflicts.size} 项冲突", Meaning.Danger, Icons.Rounded.ErrorOutline)
                        }
                    }
                }
                items(pending.conflicts.size) { index ->
                    val colors = Meaning.Danger.colors()
                    Surface(shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.onContainer) {
                        IconLine(Icons.Rounded.ErrorOutline, pending.conflicts[index], Modifier.padding(12.dp))
                    }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            model.update({ restoreBackup(pending, false) }) {
                                preview = null
                                model.message("已合并备份")
                            }
                        }, enabled = !busy && pending.conflicts.isEmpty()) { Text("合并数据") }
                        val scheme = MaterialTheme.colorScheme
                        OutlinedButton(onClick = { replace = true }, enabled = !busy,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                            border = BorderStroke(1.dp, if (busy) scheme.outlineVariant else scheme.error)) { Text("替换本机数据") }
                        TextButton(onClick = { preview = null }, enabled = !busy) { Text("取消导入") }
                    }
                }
            }
        }
    }
    if (history) {
        ToolkitPickerSheet("选择历史成绩", data.gradeHistory, { "${instantLabel(it.capturedAt)} · ${it.sourceLabel}" },
            dismiss = { history = false }) { snapshot ->
            history = false
            csvTarget = snapshot.id
            saveCsv.launch("历史成绩-${snapshot.id.take(8)}.csv")
        }
    }
    if (replace && pending != null) {
        Confirm("替换本机数据", "本机教务数据、修改记录和设置将全部替换为备份中的内容。此操作无法撤销。",
            "确认替换", { replace = false }) {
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
