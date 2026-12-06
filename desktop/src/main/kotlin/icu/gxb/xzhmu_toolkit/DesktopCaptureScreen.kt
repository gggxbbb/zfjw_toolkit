package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

@Composable
internal fun CaptureScreen(kind: CaptureKind?, model: ToolkitModel, back: () -> Unit, startWithPortal: Boolean = false) {
    val context = LocalStorageContext.current
    val kinds = remember(kind) { kind?.let(::listOf) ?: CaptureKind.entries.toList() }
    var attempt by remember { mutableIntStateOf(0) }
    var browser by remember { mutableStateOf<DesktopCapture?>(null) }
    var message by remember { mutableStateOf("") }
    var review by remember { mutableStateOf<List<CourseRecord>?>(null) }
    var done by remember { mutableStateOf(false) }
    var lastProgress by remember { mutableStateOf(emptyList<ModuleSyncState>()) }
    val current = browser
    val status = current?.status?.collectAsState()?.value
    val progress = current?.progress?.collectAsState()?.value ?: lastProgress
    DisposableEffect(model) {
        model.enterForegroundCapture()
        onDispose { model.leaveForegroundCapture() }
    }
    LaunchedEffect(attempt) {
        val capture = DesktopCapture(context, kinds, CapturePurpose.Foreground, model.data?.rawPlan?.sourceId, startWithPortal)
        browser = capture
        done = false
        lastProgress = emptyList()
        message = ""
        try {
            val outcome = capture.run()
            lastProgress = outcome.modules
            if (outcome.batch != null) model.startOnlineSave(outcome.batch, outcome.issues).await()
            else if (outcome.issues.isNotEmpty()) model.recordCaptureFailure(outcome.issues)
            message = outcome.issues.joinToString("\n").ifEmpty { "教务数据已同步" }
            done = outcome.batch != null && outcome.issues.isEmpty()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            message = error.localizedMessage ?: "无法打开 WebView2"
            model.recordCaptureFailure(listOf(message))
        } finally { capture.close(); browser = null }
    }
    val importHtml = rememberDocumentOpen { file -> if (file != null) model.run({
        parseGradeHtml(DesktopDocuments.readDocument(file, 16 * 1024 * 1024)).also { require(it.isNotEmpty()) { "文件中没有成绩记录" } }
    }) { review = it } }
    ToolkitScreen(if (startWithPortal) "登录数字徐医" else "同步${kind?.label ?: "教务数据"}", back) { padding ->
        val records = review
        if (records != null) Box(Modifier.padding(padding)) {
            GradeImportReview(records) { model.update({ saveGrades("file", records) }) { review = null; model.message("成绩已导入"); back() } }
        } else Content(padding) {
            item { ToolkitCard {
                Text(status ?: message, style = MaterialTheme.typography.titleMedium)
                for (module in progress) {
                    val summary = model.data?.lastModuleChecks?.get(module.kind)?.summary
                    DetailValue(module.kind.label, if (module.status == SyncStep.Complete && !summary.isNullOrBlank()) summary else module.status.text)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (current == null) FilledTonalButton(onClick = { attempt++ }) { Text("重新同步") }
                    if (done) Button(onClick = back) { Text("完成") }
                    if (kind == null || kind == CaptureKind.Grades) OutlinedButton(onClick = {
                        current?.close(); importHtml.launch(arrayOf("text/html"))
                    }) { Text("从 HTML 导入成绩") }
                }
            } }
        }
    }
}
