package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.io.File

private val reminderOptions = mapOf(0 to "开始时", 5 to "提前 5 分钟", 10 to "提前 10 分钟",
    15 to "提前 15 分钟", 30 to "提前 30 分钟", 60 to "提前 1 小时", 1440 to "提前 1 天")

@Composable
internal fun CalendarSettings(model: ToolkitModel) {
    val calendar = model.systemCalendar
    var enabled by remember { mutableStateOf(calendar.enabled) }
    var permitted by remember { mutableStateOf(calendar.permitted) }
    var editing by rememberSaveable { mutableStateOf<CalendarKind?>(null) }
    var choosingExport by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var preparedName by rememberSaveable { mutableStateOf<String?>(null) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        val file = preparedName?.let { File(context.cacheDir, it) }
        preparedName = null
        if (file != null && uri == null) file.delete()
        if (file != null && uri != null) model.saveCalendarDocument(file, uri)
    }
    var revision by remember { mutableIntStateOf(0) }
    val failure by SystemCalendar.syncFailure.collectAsState()
    fun reload() {
        enabled = calendar.enabled
        permitted = calendar.permitted
        revision++
    }
    LifecycleResumeEffect(calendar) {
        reload()
        onPauseOrDispose {}
    }
    fun update(operation: suspend () -> Unit) {
        model.run(operation, onFailure = { reload(); model.message(it) }, onSuccess = { reload() })
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (calendar.permitted) update { model.enableCalendar() }
        else model.message("请在系统设置中允许徐医工具箱访问日历")
    }
    SettingsGroup("系统日历") {
        SettingsRow("同步到系统日历", Icons.Rounded.CalendarMonth, "课表和考试将显示为只读日历",
            trailing = {
                Switch(enabled, { checked ->
                    when {
                        !checked -> update { calendar.disable() }
                        calendar.permitted -> update { model.enableCalendar() }
                        else -> permissions.launch(SystemCalendar.permissions)
                    }
                }, enabled = !model.busy, modifier = Modifier.semantics { contentDescription = "同步到系统日历" })
            })
        if (enabled && !permitted) SettingsRow("授予日历权限", Icons.Rounded.CalendarMonth,
            divider = true, onClick = { permissions.launch(SystemCalendar.permissions) })
        if (enabled && permitted && failure != null) SettingsRow("重试日历同步", Icons.Rounded.CalendarMonth,
            subtitle = failure, divider = true, enabled = !model.busy, onClick = { update { model.enableCalendar() } })
        CalendarKind.entries.forEach { kind ->
            val minutes = remember(revision, kind) { calendar.minutes(kind) }
            SettingsRow("${kind.label}提醒", Icons.Rounded.Notifications,
                minutes.sortedDescending().joinToString("、") { reminderOptions.getValue(it) }.ifEmpty { "关闭提醒" },
                divider = true, enabled = !model.busy, onClick = { editing = kind })
        }
        SettingsRow("导出 ICS 文件", Icons.Rounded.FileDownload, divider = true, enabled = !model.busy,
            onClick = { choosingExport = true })
    }
    if (choosingExport) AlertDialog(onDismissRequest = { choosingExport = false },
        title = { Text("导出日历") }, text = {
            Column {
                CalendarKind.entries.forEach { kind ->
                    TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                        choosingExport = false
                        model.run({
                            val bytes = model.exportCalendar(kind)
                            File.createTempFile("calendar-", ".ics", context.cacheDir).apply { writeBytes(bytes) }
                        }) { file ->
                            preparedName = file.name
                            saveFile.launch("徐医工具箱-${kind.label}.ics")
                        }
                    }) { Text(kind.label) }
                }
            }
        }, confirmButton = { TextButton(onClick = { choosingExport = false }) { Text("取消") } })
    editing?.let { kind ->
        var selected by rememberSaveable(kind) { mutableStateOf(calendar.minutes(kind).toIntArray()) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("${kind.label}提醒") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    reminderOptions.forEach { (minute, label) ->
                        val checked = minute in selected
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                            selected = if (it) selected + minute else selected.filter { value -> value != minute }.toIntArray()
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, null)
                            Spacer(Modifier.width(12.dp))
                            Text(label)
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = {
                editing = null
                update { model.saveCalendarReminders(kind, selected.toSet()) }
            }) { Text("保存") } }, dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } })
    }
}
