package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.awt.Desktop
import java.nio.file.Files
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class SystemCalendar(context: StorageContext) {
    private val directory = context.directory.resolve("Calendars")
    val preferences = context.preferences("calendar")
    private val mutex = Mutex()
    val enabled get() = preferences.getBoolean("enabled", false)
    fun minutes(kind: CalendarKind) = preferences.getString(kind.name, null)?.split(',')
        ?.filter(String::isNotEmpty)?.map(String::toInt)?.toSet() ?: kind.defaults

    suspend fun enable(database: ToolkitDatabase) = mutex.withLock {
        publish(database)
        preferences.edit().putBoolean("enabled", true).apply()
    }
    suspend fun disable() = mutex.withLock { preferences.edit().putBoolean("enabled", false).apply() }
    suspend fun setMinutes(kind: CalendarKind, minutes: Set<Int>, database: ToolkitDatabase) = mutex.withLock {
        preferences.edit().putString(kind.name, minutes.sorted().joinToString(",")).apply()
        if (enabled) publish(database)
    }
    suspend fun refresh(database: ToolkitDatabase) = mutex.withLock { if (enabled) publish(database) }
    private suspend fun publish(database: ToolkitDatabase) {
        Files.createDirectories(directory)
        for ((kind, entries) in database.calendarEntries()) {
            writeFileAtomically(directory.resolve("徐医工具箱-${kind.label}.ics"), calendarBytes(kind, entries, minutes(kind)))
        }
    }
    fun showDirectory() = Desktop.getDesktop().open(directory.toFile())
}

@Composable
internal fun CalendarSettings(model: ToolkitModel) {
    val calendar = model.systemCalendar
    preferenceRevision(calendar.preferences)
    var reminders by remember { mutableStateOf<CalendarKind?>(null) }
    SettingsGroup("日历") {
        SettingsRow("自动更新本地日历文件", Icons.Rounded.CalendarMonth,
            "课表与考表更新时写入 ICS 文件，可在支持本地日历的应用中打开", trailing = {
                Switch(calendar.enabled, { enable -> model.run({ if (enable) model.enableCalendar() else calendar.disable() }) {} },
                    enabled = !model.busy)
            })
        if (calendar.enabled) SettingsRow("打开日历文件夹", Icons.Rounded.CalendarMonth, onClick = calendar::showDirectory)
        for (kind in CalendarKind.entries) {
            val save = rememberDocumentSave("text/calendar") { path ->
                if (path != null) model.run({ writeFileAtomically(path, model.exportCalendar(kind)) }) { model.message("日历文件已保存") }
            }
            SettingsRow("导出${kind.label} ICS", Icons.Rounded.FileDownload,
                onClick = { save.launch("徐医工具箱-${kind.label}.ics") }, enabled = !model.busy)
            SettingsRow("${kind.label}提醒", Icons.Rounded.Notifications,
                calendar.minutes(kind).sorted().joinToString("、") { if (it == 0) "开始时" else "提前 $it 分钟" }.ifEmpty { "关闭提醒" },
                onClick = { reminders = kind })
        }
    }
    reminders?.let { kind ->
        var selected by remember(kind) { mutableStateOf(calendar.minutes(kind)) }
        AlertDialog(onDismissRequest = { reminders = null }, title = { Text("${kind.label}提醒") },
            text = { Column { for (minute in listOf(0, 5, 10, 15, 30, 60, 1440)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(minute in selected, { on -> selected = if (on) selected + minute else selected - minute })
                    Text(if (minute == 0) "开始时" else "提前 $minute 分钟")
                }
            } } },
            confirmButton = { TextButton(onClick = {
                model.run({ model.saveCalendarReminders(kind, selected) }) { reminders = null }
            }) { Text("保存") } }, dismissButton = { TextButton(onClick = { reminders = null }) { Text("取消") } })
    }
}
