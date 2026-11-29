package icu.gxb.xzhmu_toolkit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDate
import kotlinx.coroutines.delay

internal const val portalUrl = "https://ehall.xzhmu.edu.cn/"
private const val portalHost = "ehall.xzhmu.edu.cn"
internal const val authHost = "authserver.xzhmu.edu.cn"
internal const val academicHost = "jwpt.xzhmu.edu.cn"
private const val channelName = "toolkitCapture"

internal enum class CaptureKind(val label: String, val path: String, val menu: String, val script: String) {
    Grades("成绩", "/cjcx/cjcx_cxDgXscj.html", "N305005", "grades.js"),
    Plan("教学计划", "/jxzxjhgl/jxzxjhck_cxJxzxjhckIndex.html", "N153540", "plan.js"),
    Exams("考表", "/kwgl/kscx_cxXsksxxIndex.html", "N358105", "exams.js"),
    Timetable("课表", "/kbcx/xskbcx_cxXskbcxIndex.html", "N2151", "timetable.js"),
    ;

    val url get() = "https://$academicHost$path?gnmkdm=$menu&layout=default"
}

internal data class CaptureBatch(
    val grades: List<CourseRecord>? = null,
    val gradeSource: String = "webview",
    val plan: TeachingPlan? = null,
    val exams: ExamCapture? = null,
    val timetable: TimetableCapture? = null,
) {
    val isEmpty get() = grades == null && plan == null && exams == null && timetable == null
    fun contains(kind: CaptureKind) = when (kind) {
        CaptureKind.Grades -> grades != null
        CaptureKind.Plan -> plan != null
        CaptureKind.Exams -> exams != null
        CaptureKind.Timetable -> timetable != null
    }
}

internal data class TimetableReview(
    val capture: TimetableCapture,
    val term: TimetableTerm?,
    val previous: TimetableVersion?,
    val changes: List<SessionChange>,
)

private enum class BrowserStage { Idle, Fetching, Probing, Portal, Review, Failed }
internal enum class CapturePurpose { Foreground, DataSync, SessionKeepAlive }
internal enum class SyncStep(val text: String, val meaning: Meaning) {
    Pending("待开始", Meaning.Neutral), Active("进行中", Meaning.Info),
    Complete("已完成", Meaning.Success), Skipped("已跳过", Meaning.Warning),
}

internal val CaptureKind.icon: ImageVector get() = when (this) {
    CaptureKind.Grades -> Icons.Rounded.Assessment
    CaptureKind.Plan -> Icons.Rounded.School
    CaptureKind.Exams -> Icons.Rounded.Event
    CaptureKind.Timetable -> Icons.Rounded.CalendarMonth
}

internal class CampusCapture(
    private val context: Context,
    private val queue: List<CaptureKind>,
    private val requestedTimetable: String?,
    private val purpose: CapturePurpose = CapturePurpose.Foreground,
    private val requestedPlanId: String? = null,
) {
    private val headless get() = purpose != CapturePurpose.Foreground
    private var position = 0
    private var stage = BrowserStage.Idle
    private var portalOpened = false
    private var desktopPortal = false
    private var manualPortal = false
    private var injected = false
    private var frame: FrameLayout? = null
    private var active: WebView? = null
    private val webViews = mutableListOf<WebView>()
    private var batch = CaptureBatch()
    val issues = mutableListOf<String>()
    private val steps = mutableStateMapOf<CaptureKind, SyncStep>()
    var inProgress by mutableStateOf(false)
        private set
    var progressId by mutableStateOf(0)
        private set
    var interactive by mutableStateOf(false)
        private set
    var status by mutableStateOf("正在连接数字徐医…")
        private set
    var result by mutableStateOf<CaptureBatch?>(null)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var needsAuth by mutableStateOf(false)
        private set
    var sessionVerified by mutableStateOf(false)
        private set
    var sessionCheckFinished by mutableStateOf(false)
        private set

    private val current get() = queue.getOrNull(position)
    val timeoutMillis get() = if (stage == BrowserStage.Portal && desktopPortal) 20_000L else 60_000L

    fun progress(kind: CaptureKind) = steps[kind] ?: if (kind in queue) SyncStep.Pending else SyncStep.Skipped

    fun createView(startWithPortal: Boolean): FrameLayout = object : FrameLayout(context) {
        override fun onInterceptTouchEvent(event: MotionEvent) = !interactive || super.onInterceptTouchEvent(event)
        override fun onTouchEvent(event: MotionEvent) = !interactive || super.onTouchEvent(event)
    }.also { container ->
        frame = container
        initialize(startWithPortal)
    }

    fun startHidden() {
        check(headless && frame == null)
        initialize()
    }

    private fun initialize(startWithPortal: Boolean = false) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            fail("请更新 Android System WebView 后重新同步")
        } else {
            install(createWebView())
            if (startWithPortal) signIn() else start()
        }
    }

    fun start() {
        if (active == null) return
        position = 0
        batch = CaptureBatch()
        issues.clear()
        steps.clear()
        portalOpened = false
        result = null
        failure = null
        needsAuth = false
        sessionVerified = false
        sessionCheckFinished = false
        if (CookieManager.getInstance().getCookie("https://$academicHost/").isNullOrBlank()) openPortal()
        else if (purpose == CapturePurpose.SessionKeepAlive) probeSession()
        else fetch()
    }

    fun signIn() {
        if (active == null) return
        if (position >= queue.size) {
            position = 0
            steps.clear()
        }
        failure = null
        result = null
        openPortal()
    }

    fun importGrades(records: List<CourseRecord>) {
        active?.stopLoading()
        batch = CaptureBatch(grades = records, gradeSource = "file")
        position = queue.size
        issues.clear()
        steps[CaptureKind.Grades] = SyncStep.Complete
        finish()
    }

    fun timedOut() {
        when (stage) {
            BrowserStage.Fetching -> skip("等待学校返回${current?.label.orEmpty()}超时")
            BrowserStage.Probing -> fail("教务系统会话检查超时")
            BrowserStage.Portal -> {
                if (desktopPortal && Uri.parse(active?.url.orEmpty()).host == portalHost) {
                    offerPortal()
                } else {
                    fail("学校登录页面响应超时")
                }
            }
            else -> Unit
        }
    }

    fun close() {
        stage = BrowserStage.Idle
        frame?.removeAllViews()
        for (web in webViews) {
            web.stopLoading()
            web.destroy()
        }
        active = null
        frame = null
        webViews.clear()
    }

    private fun fetch() {
        val next = current
        if (next == null) {
            finish()
            return
        }
        stage = BrowserStage.Fetching
        injected = false
        steps[next] = SyncStep.Active
        busy("正在同步${next.label}…")
        active?.loadUrl(next.url)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun probeSession() {
        stage = BrowserStage.Probing
        busy("正在检查数字徐医会话…")
        active?.let { web ->
            web.settings.javaScriptEnabled = false
            web.loadUrl(CaptureKind.Grades.url)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openPortal() {
        portalOpened = true
        desktopPortal = false
        manualPortal = false
        stage = BrowserStage.Portal
        busy("正在打开数字徐医…")
        active?.let { web ->
            web.settings.javaScriptEnabled = true
            web.settings.userAgentString = null
            web.loadUrl(portalUrl)
        }
    }

    private fun offerPortal() {
        if (headless) {
            fail("请在数字徐医手动打开教学管理平台")
            return
        }
        manualPortal = true
        interactive = true
        inProgress = false
        status = "请在办事大厅打开教学管理平台"
    }

    private fun busy(text: String) {
        status = text
        interactive = false
        inProgress = true
        progressId++
    }

    private fun skip(reason: String) {
        current?.let {
            steps[it] = SyncStep.Skipped
            issues.add("${it.label}：$reason")
        }
        position++
        fetch()
    }

    private fun fail(reason: String) {
        queue.drop(position).forEach { steps[it] = SyncStep.Skipped }
        if (!batch.isEmpty) {
            queue.drop(position).forEach { issues.add("${it.label}：$reason") }
            finish()
            return
        }
        stage = BrowserStage.Failed
        inProgress = false
        interactive = false
        failure = reason
    }

    private fun stopAtAuthentication(uri: Uri): Boolean {
        val loginPage = uri.path.orEmpty().contains("login_slogin", ignoreCase = true)
        if (!headless || uri.host != authHost && !(uri.host == academicHost && loginPage)) return false
        stopForAuthentication()
        return true
    }

    private fun stopForAuthentication() {
        if (stage == BrowserStage.Idle || stage == BrowserStage.Failed) return
        stage = BrowserStage.Failed
        queue.drop(position).forEach { steps[it] = SyncStep.Skipped }
        inProgress = false
        needsAuth = true
        sessionVerified = false
        active?.stopLoading()
    }

    private fun finish() {
        stage = BrowserStage.Review
        inProgress = false
        interactive = false
        if (batch.isEmpty) fail(issues.firstOrNull() ?: "学校暂未返回可用数据") else result = batch
    }

    private fun install(web: WebView) {
        frame?.let { parent ->
            parent.removeAllViews()
            parent.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        active = web
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView = WebView(context).also { web ->
        webViews += web
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            useWideViewPort = true
            loadWithOverviewMode = true
            javaScriptCanOpenWindowsAutomatically = true
            if (headless) blockNetworkImage = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, channelName, setOf("https://$academicHost", "https://$portalHost")) {
                    source, message, origin, mainFrame, _ ->
                if (source == active && mainFrame) {
                    acceptMessage(source, origin, message.data)
                }
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                if (view != active || stage == BrowserStage.Failed || stopAtAuthentication(request.url)) return true
                if (stage == BrowserStage.Portal && request.url.toString() == "about:blank") return false
                val host = request.url.host.orEmpty()
                val allowedHost = host == academicHost || host.endsWith(".xzhmu.edu.cn")
                if (view == active && request.url.scheme == "http" && host == academicHost) {
                    if (stage == BrowserStage.Fetching && request.url.path.orEmpty().contains("login_slogin")) {
                        if (!portalOpened) openPortal() else fail("登录已过期，请重新登录")
                    } else {
                        view.loadUrl(request.url.buildUpon().scheme("https").build().toString())
                    }
                    return true
                }
                return request.url.scheme != "https" || !allowedHost
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                val uri = Uri.parse(url)
                if (view != active || stopAtAuthentication(uri)) return
                if (stage == BrowserStage.Portal && uri.host == authHost) {
                    interactive = true
                    inProgress = false
                    status = "登录数字徐医"
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (view == active && url == view.url) pageFinished(view, Uri.parse(url))
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (view == active && request.isForMainFrame && stage in listOf(BrowserStage.Portal, BrowserStage.Fetching, BrowserStage.Probing)) {
                    fail("无法连接学校服务，请检查网络后重试")
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                if (view != active || !request.isForMainFrame) return
                if (stage == BrowserStage.Fetching) {
                    if (!portalOpened && error.statusCode in listOf(401, 403)) openPortal()
                    else skip("学校暂时无法提供${current?.label.orEmpty()}")
                } else if (stage == BrowserStage.Portal) {
                    fail("学校登录服务暂时不可用")
                } else if (stage == BrowserStage.Probing) {
                    if (!portalOpened && error.statusCode in listOf(401, 403)) openPortal()
                    else if (error.statusCode == 401) stopForAuthentication()
                    else fail("教务系统暂时无法检查会话")
                }
            }
        }
    }

    private fun pageFinished(view: WebView, uri: Uri) {
        if (stopAtAuthentication(uri)) return
        val host = uri.host
        val path = uri.path.orEmpty()
        val target = current
        if (stage == BrowserStage.Portal) {
            when {
                host == authHost -> {
                    interactive = true
                    status = "登录数字徐医"
                    inProgress = false
                }
                host == portalHost && (path == "/" || path == "/index.html") -> {
                    if (!headless) CookieManager.getInstance().flush()
                    if (!desktopPortal) {
                        desktopPortal = true
                        busy("正在连接教学管理平台…")
                        val browser = WebSettings.getDefaultUserAgent(context).substringAfter(") ")
                            .replace(" Version/4.0", "").replace(" Mobile Safari/", " Safari/")
                        view.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) $browser"
                        view.loadUrl(portalUrl)
                    } else if (!manualPortal) {
                        busy("正在连接教学管理平台…")
                        inject(view, "portal.js")
                    }
                }
                host == academicHost && (path.contains("login_slogin") || path == "/") -> {
                    if (headless) stopForAuthentication() else fail("教学管理平台需要重新登录")
                }
                host == academicHost -> {
                    if (!headless) CookieManager.getInstance().flush()
                    if (purpose == CapturePurpose.SessionKeepAlive) probeSession() else fetch()
                }
            }
            return
        }
        if (stage == BrowserStage.Probing) {
            when {
                host == portalHost && !portalOpened -> openPortal()
                host == academicHost && path == CaptureKind.Grades.path -> {
                    sessionVerified = true
                    inProgress = false
                    stage = BrowserStage.Review
                    sessionCheckFinished = true
                }
                else -> fail("教务系统暂时无法检查会话")
            }
            return
        }
        if (stage != BrowserStage.Fetching || target == null) return
        when {
            host == authHost || host == portalHost || (host == academicHost && path.contains("login_slogin")) -> {
                if (!portalOpened) openPortal() else fail("登录已过期，请重新登录")
            }
            host == academicHost && path == target.path && !injected -> {
                injected = true
                val selection = when {
                    target == CaptureKind.Timetable && requestedTimetable != null ->
                        "window.__toolkitTimetableTerm = ${JSONArray(requestedTimetable.split('/'))};\n"
                    target == CaptureKind.Plan && requestedPlanId != null ->
                        "window.__toolkitPlanId = ${JSONObject.quote(requestedPlanId)};\n"
                    else -> ""
                }
                inject(view, target.script, selection)
            }
        }
    }

    private fun inject(view: WebView, name: String, prefix: String = "") {
        val script = context.assets.open("capture/$name").bufferedReader().use { it.readText() }
        view.evaluateJavascript(prefix + script, null)
    }

    private fun acceptMessage(view: WebView, origin: Uri, message: String?) {
        if (message == null) return
        if (stage == BrowserStage.Portal && origin.host == portalHost) {
            val reply = JSONObject(message)
            if (reply.text("status") == "portal") {
                offerPortal()
            }
            return
        }
        val target = current ?: return
        if (stage != BrowserStage.Fetching || origin.host != academicHost ||
            Uri.parse(view.url.orEmpty()).path != target.path || !injected) return
        try {
            val reply = JSONObject(message)
            when (reply.text("status")) {
                "action" -> {
                    if (headless) {
                        skip(if (target == CaptureKind.Plan) "教学计划需要手动选择" else "请在前台完成这项操作")
                    } else {
                        status = reply.text("message")
                        interactive = true
                        inProgress = false
                    }
                }
                "progress" -> busy("正在同步${target.label}…")
                "error" -> skip("学校暂未返回完整数据")
                "ok" -> {
                    if (target == CaptureKind.Grades) acceptGrades(view, reply)
                    else {
                        batch = when (target) {
                            CaptureKind.Plan -> {
                                val plan = parseTeachingPlan(reply)
                                if (requestedPlanId != null && plan.sourceId != requestedPlanId) {
                                    skip("请在前台重新选择教学计划")
                                    return
                                }
                                batch.copy(plan = plan)
                            }
                            CaptureKind.Exams -> batch.copy(exams = parseExams(reply))
                            CaptureKind.Timetable -> batch.copy(timetable = parseTimetable(reply))
                            CaptureKind.Grades -> batch
                        }
                        complete(target)
                    }
                }
            }
        } catch (_: Exception) {
            skip("学校返回的数据无法读取")
        }
    }

    private fun acceptGrades(view: WebView, reply: JSONObject) {
        val rows = reply.getJSONArray("rows").objects()
        if (reply.text("path") == "data" && rows.firstOrNull()?.let { !it.has("sfxwkc") || !it.has("bfzcj") } == true) {
            view.evaluateJavascript("document.documentElement.outerHTML") { encoded ->
                if (view != active || stage != BrowserStage.Fetching || current != CaptureKind.Grades) return@evaluateJavascript
                try {
                    val html = JSONTokener(encoded).nextValue() as String
                    gradeResult(parseGradeHtml(html))
                } catch (_: Exception) {
                    skip("学校返回的成绩无法读取")
                }
            }
        } else {
            gradeResult(rows.map { CourseRecord.fromJson(it, captured = true) }.filter { it.key.isNotEmpty() })
        }
    }

    private fun gradeResult(records: List<CourseRecord>) {
        require(records.isNotEmpty()) { "未读取到成绩" }
        batch = batch.copy(grades = records)
        complete(CaptureKind.Grades)
    }

    private fun complete(kind: CaptureKind) {
        if (!sessionVerified) {
            if (!headless) CookieManager.getInstance().flush()
            sessionVerified = true
        }
        steps[kind] = SyncStep.Complete
        position++
        fetch()
    }
}

@Composable
internal fun CaptureScreen(kind: CaptureKind?, model: ToolkitModel, back: () -> Unit, startWithPortal: Boolean = false) {
    val context = LocalContext.current
    val data = model.data ?: return
    val controller = remember(kind) {
        val queue = kind?.let(::listOf) ?: CaptureKind.entries
        val selected = if (kind == CaptureKind.Timetable) model.selectedTerm else null
        CampusCapture(context, queue, selected)
    }
    var timetable by remember { mutableStateOf<TimetableReview?>(null) }
    var timetableError by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var weeks by remember { mutableStateOf(1) }
    var configure by remember { mutableStateOf(false) }
    var showChanges by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val result = controller.result
    val failure = controller.failure
    val busy = LocalBusy.current
    BackHandler(showChanges && !busy) { showChanges = false }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.run({
            val html = context.contentResolver.readDocument(uri, 64 * 1024 * 1024)
            parseGradeHtml(html).also { require(it.isNotEmpty()) { "文件中没有成绩记录" } }
        }) { controller.importGrades(it) }
    }
    val importGrades = if (kind == CaptureKind.Grades) {
        { file.launch(arrayOf("text/html", "text/plain", "application/octet-stream")) }
    } else null
    DisposableEffect(controller) {
        model.enterForegroundCapture()
        ready = true
        onDispose {
            controller.close()
            model.leaveForegroundCapture()
        }
    }
    LaunchedEffect(controller.progressId, controller.inProgress) {
        if (controller.inProgress) {
            delay(controller.timeoutMillis)
            controller.timedOut()
        }
    }
    LaunchedEffect(result) {
        timetable = null
        timetableError = null
        val captured = result?.timetable ?: return@LaunchedEffect
        try {
            val current = model.store.latestTimetable(captured.term)
            val term = data.terms.firstOrNull { it.id == captured.term }
            timetable = TimetableReview(captured, term, current, diffTimetable(current?.sessions.orEmpty(), captured.sessions))
            date = term?.monday
            weeks = maxOf(term?.configuredWeeks ?: 1, captured.sessions.lastWeek())
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            timetableError = "无法核对本机课表，请重新同步"
        }
    }

    if (!ready) return
    val title = when {
        showChanges -> "课表差异"
        kind != null -> "同步${kind.label}"
        else -> "同步教务数据"
    }
    ToolkitScreen(title, if (showChanges) ({ showChanges = false }) else back, actions = {
        if (importGrades != null && result == null && failure == null && !controller.interactive) {
            TextButton(onClick = importGrades, enabled = !busy) { Text("导入 HTML") }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (controller.interactive && result == null && failure == null) {
                val colors = Meaning.Info.colors()
                Surface(Modifier.fillMaxWidth(), color = colors.container, contentColor = colors.onContainer) {
                    IconLine(Icons.AutoMirrored.Rounded.Login, controller.status, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
            Box(Modifier.weight(1f)) {
                AndroidView(
                    factory = { controller.createView(startWithPortal) },
                    modifier = Modifier.fillMaxSize(),
                    update = { view ->
                        view.importantForAccessibility = if (controller.interactive) {
                            android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        } else {
                            android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        }
                    },
                )
                if (!controller.interactive || result != null || failure != null) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when {
                            result != null -> {
                                val review = timetable
                                CaptureReviewContent(result, review, controller.issues + listOfNotNull(timetableError),
                                    date, showChanges, { showChanges = true }, { configure = true },
                                    controller::start, controller::signIn) {
                                    if (review != null && date == null) {
                                        configure = true
                                    } else {
                                        model.update({ saveCapture(result, review, date, weeks) }) {
                                            if (review != null) {
                                                model.selectedTerm = review.capture.term
                                                model.selectedWeek = null
                                            }
                                            model.recordManualCapture(result, controller.sessionVerified && result.gradeSource != "file", controller.issues.toList())
                                            model.message("同步数据已保存")
                                            back()
                                        }
                                    }
                                }
                            }
                            failure != null -> CaptureError(failure, controller::start, controller::signIn, importGrades)
                            else -> SyncProgress(controller.status, kind?.let(::listOf) ?: CaptureKind.entries, controller::progress)
                        }
                    }
                }
            }
        }
    }
    val review = timetable
    if (configure && review != null && result != null) {
        val exams = result.examsForTerm(review.capture.term, data.exams)
        TermSettingsDialog(date, weeks, review.capture.sessions.lastWeek(), exams, { configure = false }) { monday, count ->
            date = monday
            weeks = count
            configure = false
        }
    }
}

@Composable
internal fun PendingCaptureReviewScreen(model: ToolkitModel, open: (Destination) -> Unit, back: () -> Unit) {
    val pending = remember { model.pendingSync }
    if (pending == null) {
        ToolkitScreen("核对同步结果", back) { padding -> Content(padding) { item { Text("暂无待核对的更新") } } }
        return
    }
    val review = pending.timetableReview
    var monday by remember { mutableStateOf(review?.term?.monday) }
    var weeks by remember { mutableStateOf(maxOf(review?.term?.configuredWeeks ?: 1, review?.capture?.sessions.orEmpty().lastWeek())) }
    var configure by remember { mutableStateOf(false) }
    var showChanges by remember { mutableStateOf(false) }
    val leave: () -> Unit = if (showChanges) ({ showChanges = false }) else back
    BackHandler(showChanges && !LocalBusy.current, onBack = leave)
    ToolkitScreen(if (showChanges) "课表差异" else "核对同步结果", leave) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            CaptureReviewContent(pending.batch, review, pending.issues, monday, showChanges,
                { showChanges = true }, { configure = true }, { open(Destination.Sync) }, { open(Destination.SyncLogin) }) {
                if (review != null && monday == null) configure = true
                else model.update({ savePendingSync(pending, monday, weeks) }) {
                    if (review != null) {
                        model.selectedTerm = review.capture.term
                        model.selectedWeek = null
                    }
                    model.finishPendingSync(pending)
                    model.message("同步更新已保存")
                    back()
                }
            }
        }
    }
    if (configure && review != null) {
        val exams = pending.batch.examsForTerm(review.capture.term, model.data?.exams.orEmpty())
        TermSettingsDialog(monday, weeks, review.capture.sessions.lastWeek(), exams, { configure = false }) { date, count ->
            monday = date
            weeks = count
            configure = false
        }
    }
}

private fun CaptureBatch.examsForTerm(term: String, saved: List<ExamSchedule>): List<Exam> =
    exams?.takeIf { it.term == term }?.exams ?: saved.firstOrNull { it.id == term }?.exams.orEmpty()

@Composable
private fun CaptureReviewContent(
    batch: CaptureBatch,
    review: TimetableReview?,
    issues: List<String>,
    monday: LocalDate?,
    showChanges: Boolean,
    openChanges: () -> Unit,
    configure: () -> Unit,
    retry: () -> Unit,
    signIn: () -> Unit,
    save: () -> Unit,
) {
    Content(PaddingValues()) {
        if (showChanges && review != null) {
            item { Heading(review.capture.label) }
            changeItems(review.changes)
        } else {
            item { Heading("核对同步结果") }
            batch.grades?.let { records -> item {
                CaptureResultCard(CaptureKind.Grades, "${records.size} 条成绩记录 · ${records.map(CourseRecord::key).distinct().size} 门课程")
            } }
            batch.plan?.let { plan -> item { CaptureResultCard(CaptureKind.Plan, "${plan.courses.size} 门课程") } }
            batch.exams?.let { capture -> item { CaptureResultCard(CaptureKind.Exams, "${capture.exams.size} 场考试") } }
            review?.let { current -> item {
                ToolkitCard {
                    IconLine(CaptureKind.Timetable.icon, "课表 · ${current.capture.sessions.size} 次课")
                    ChangeTotals(current.changes)
                    if (current.changes.isNotEmpty()) TextButton(onClick = openChanges) { Text("查看课表差异") }
                    if (current.term == null) FilledTonalButton(onClick = configure) {
                        Text(monday?.let { "学期起始日期 $it" } ?: "设置学期起始日期")
                    }
                }
            } }
            if (issues.isNotEmpty()) item {
                ToolkitCard {
                    StatusPill("部分数据同步失败", Meaning.Warning, Icons.Rounded.ErrorOutline)
                    issues.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    CaptureRecoveryActions(retry, signIn, null)
                }
            }
            item {
                Button(onClick = save, enabled = !LocalBusy.current && (batch.timetable == null || review != null)) {
                    Text("保存同步结果")
                }
            }
        }
    }
}

@Composable
private fun CaptureResultCard(kind: CaptureKind, description: String) {
    ToolkitCard {
        IconLine(kind.icon, kind.label)
        Text(description, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun CaptureError(message: String, retry: () -> Unit, signIn: () -> Unit, importGrades: (() -> Unit)?) {
    Content(PaddingValues()) {
        item {
            ToolkitCard {
                StatusPill("同步失败", Meaning.Danger, Icons.Rounded.ErrorOutline)
                Text(message, style = MaterialTheme.typography.titleMedium)
                CaptureRecoveryActions(retry, signIn, importGrades)
            }
        }
    }
}

@Composable
private fun CaptureRecoveryActions(retry: () -> Unit, signIn: () -> Unit, importGrades: (() -> Unit)?) {
    val enabled = !LocalBusy.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = retry, enabled = enabled) { Text("重试") }
        FilledTonalButton(onClick = signIn, enabled = enabled) { Text("重新登录数字徐医") }
        if (importGrades != null) TextButton(onClick = importGrades, enabled = enabled) { Text("从 HTML 文件导入成绩") }
    }
}

@Composable
private fun SyncProgress(message: String, kinds: List<CaptureKind>, status: (CaptureKind) -> SyncStep) {
    Content(PaddingValues()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (kinds.none { status(it) == SyncStep.Active }) CircularProgressIndicator(
                    Modifier.size(18.dp).semantics { contentDescription = message }, strokeWidth = 2.dp,
                )
                Heading(message)
            }
        }
        items(kinds.size) { index ->
            val kind = kinds[index]
            val step = status(kind)
            ToolkitCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconLine(kind.icon, kind.label, Modifier.weight(1f))
                    if (step == SyncStep.Active) CircularProgressIndicator(
                        Modifier.size(18.dp).semantics { contentDescription = "正在同步${kind.label}" }, strokeWidth = 2.dp,
                    )
                    StatusPill(step.text, step.meaning, when (step) {
                        SyncStep.Complete -> Icons.Rounded.CheckCircle
                        SyncStep.Pending -> Icons.Rounded.Pending
                        SyncStep.Skipped -> Icons.Rounded.SkipNext
                        SyncStep.Active -> null
                    })
                }
            }
        }
    }
}
