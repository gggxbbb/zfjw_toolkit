package icu.gxb.xzhmu_toolkit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock.elapsedRealtime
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay


internal class CampusCapture(
    private val context: Context,
    private val queue: List<CaptureKind>,
    private val requestedTimetable: String?,
    private val purpose: CapturePurpose = CapturePurpose.Foreground,
    data: ToolkitData? = null,
    private val onOnlineResult: ((CaptureBatch, List<String>, CampusSessions) -> Unit)? = null,
    private val onFailure: ((List<String>, CampusSessions) -> Unit)? = null,
    private val onProgress: (() -> Unit)? = null,
) {
    private val headless get() = purpose != CapturePurpose.Foreground
    private val requestedPlanId = if (headless) data?.rawPlan?.sourceId else null
    private val configuredTerms = data?.terms.orEmpty().mapTo(mutableSetOf(), TimetableTerm::id)
    private val pendingTerms = data?.pendingTimetables.orEmpty().map(PendingTimetable::term)
    private var calendar: CalendarLookup? = null
    val modules = CaptureQueue(queue, purpose)
    private var stage by modules::stage
    private var access = CampusSession()
    val sessions get() = access.sessions
    private var desktopPortal = false
    private var manualPortal = false
    private var injected = false
    private var frame: FrameLayout? = null
    private var active: WebView? = null
    private val webViews = mutableListOf<WebView>()
    private var batch = CaptureBatch()
    val issues = mutableListOf<String>()
    var canGoBack by mutableStateOf(false)
        private set
    var inProgress by modules::inProgress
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

    private val current get() = modules.current
    val timeoutMillis get() = when {
        stage == BrowserStage.Calendar -> 12_000L
        stage == BrowserStage.Portal && desktopPortal -> 20_000L
        else -> 60_000L
    }

    fun progress(kind: CaptureKind) = modules.progress(kind)

    fun goBack() {
        val web = active ?: return
        if (interactive && web.canGoBack()) web.goBack()
    }

    fun reload() {
        val web = active ?: return
        if (!interactive) return
        if (stage == BrowserStage.Fetching && web.url.orEmpty().toUri().path == current?.path) {
            injected = false
            modules.fetch(elapsedRealtime())
            busy("正在同步${checkNotNull(current).label}…")
        }
        web.reload()
    }

    fun skipCurrent(request: ModuleWait? = modules.skipCandidate) {
        if (request == null || !modules.canSkip(request, elapsedRealtime())) return
        active?.stopLoading()
        skip("已手动跳过")
    }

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
            begin(startWithPortal)
        }
    }

    fun start() = begin(startWithPortal = false)

    fun signIn() = begin(startWithPortal = true)

    private fun begin(startWithPortal: Boolean) {
        if (active == null) return
        modules.reset()
        batch = CaptureBatch()
        calendar = null
        issues.clear()
        access = CampusSession()
        result = null
        failure = null
        if (startWithPortal || CookieManager.getInstance().getCookie("https://$academicHost/").isNullOrBlank()) route(access.enterPortal())
        else if (purpose == CapturePurpose.SessionKeepAlive) probeSession()
        else fetch()
    }

    fun importGrades(records: List<CourseRecord>) {
        active?.stopLoading()
        batch = CaptureBatch(grades = records, gradeSource = "file")
        modules.importGrades()
        issues.clear()
        finish()
    }

    fun timedOut() {
        when (stage) {
            BrowserStage.Fetching -> skip("等待学校返回${current?.label.orEmpty()}超时")
            BrowserStage.Calendar -> calendarUnavailable()
            BrowserStage.Probing -> fail("教务系统会话检查超时")
            BrowserStage.Portal -> {
                if (sessions.portal == SessionHealth.Valid) {
                    fail("连接教学管理平台超时，请稍后重试")
                } else if (desktopPortal && active?.url.orEmpty().toUri().host == portalHost) {
                    offerPortal()
                } else {
                    fail("学校登录页面响应超时")
                }
            }
            else -> Unit
        }
    }

    fun close() {
        if (stage != BrowserStage.Idle && result == null && batch.gradeSource != "file" && !batch.isEmpty) {
            onOnlineResult?.invoke(batch, issues.toList(), sessions)
        }
        stage = BrowserStage.Idle
        inProgress = false
        interactive = false
        canGoBack = false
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
        modules.fetch(elapsedRealtime())
        injected = false
        busy("正在同步${next.label}…")
        active?.loadUrl(next.url)
    }

    private fun startCalendar(timetable: TimetableCapture) {
        val lookup = CalendarLookup(timetable.term, configuredTerms, pendingTerms)
        batch = batch.copy(timetable = timetable, calendars = lookup.results())
        calendar = lookup
        nextCalendar()
    }

    private fun nextCalendar() {
        val lookup = checkNotNull(calendar)
        val page = lookup.page
        if (page == null) {
            calendar = null
            complete(CaptureKind.Timetable)
            return
        }
        stage = BrowserStage.Calendar
        injected = false
        busy("正在核对学期日期…")
        active?.loadUrl(page.url)
    }

    private fun acceptCalendar(reply: JSONObject?) {
        val lookup = checkNotNull(calendar)
        lookup.accept(reply)
        batch = batch.copy(calendars = lookup.results())
        nextCalendar()
    }

    private fun calendarUnavailable() {
        // 课表已经完整读取。校历服务不可用时仍保存课表，保留未确定日期的学期。
        if (calendar?.page == CalendarPage.Home) acceptCalendar(null)
        else {
            calendar = null
            complete(CaptureKind.Timetable)
        }
    }

    private fun calendarPage(uri: Uri): CalendarPage? = calendar?.page?.takeIf {
        uri.scheme == "https" && uri.host == academicHost && uri.path == it.path
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun probeSession() {
        stage = BrowserStage.Probing
        busy("正在检查教学管理平台会话…")
        active?.let { web ->
            web.settings.javaScriptEnabled = false
            web.loadUrl(CaptureKind.Grades.url)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openPortal() {
        // 教务页面可能继续上报重定向或网络错误，恢复时只接收新页面的回调。
        if (stage == BrowserStage.Fetching || stage == BrowserStage.Probing) {
            val previous = active
            install(createWebView())
            previous?.stopLoading()
        }
        injected = false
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
            fail("未找到教学管理平台入口，请在前台重试同步")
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
        onProgress?.invoke()
    }

    private fun skip(reason: String) {
        val target = current ?: return
        issues.add("${target.label}：$reason")
        modules.advance(SyncStep.Skipped)
        fetch()
    }

    private fun fail(reason: String) {
        modules.skipRemaining()
        if (sessions.portal == SessionHealth.Expired) {
            issues.add(reason)
        } else {
            queue.drop(modules.position).forEach { issues.add("${it.label}：$reason") }
        }
        if (!batch.isEmpty) {
            finish()
            return
        }
        stage = BrowserStage.Failed
        inProgress = false
        interactive = false
        failure = reason
        onFailure?.invoke(issues.toList().ifEmpty { listOf(reason) }, sessions)
        onProgress?.invoke()
    }

    private fun route(next: SessionRoute): Boolean {
        when (next) {
            SessionRoute.Continue -> return false
            SessionRoute.OpenPortal -> openPortal()
            SessionRoute.AwaitAcademic -> return true
            SessionRoute.Resume -> {
                if (!headless) CookieManager.getInstance().flush()
                if (purpose == CapturePurpose.SessionKeepAlive) probeSession() else fetch()
            }
            SessionRoute.AcademicUnavailable -> fail("教学管理平台暂时无法连接，请稍后重试")
            SessionRoute.NeedsAuth -> fail("需要重新登录数字徐医")
        }
        return true
    }

    private fun redirect(uri: Uri) = route(access.redirect(stage, uri.host, uri.path.orEmpty()))

    private fun checkPortalLogin(view: WebView, uri: Uri) {
        // CAS 中转也会经过认证域。只检查学校登录表单是否存在。
        val request = progressId
        val script = """Boolean(document.querySelector('form[action*="/authserver/login"] input[type="password"], form#qrLoginForm'))"""
        view.evaluateJavascript(script) { required ->
            if (view == active && stage == BrowserStage.Portal && progressId == request &&
                view.url == uri.toString() && required == "true") {
                route(access.loginFormRequired())
            }
        }
    }

    private fun finish() {
        stage = BrowserStage.Review
        inProgress = false
        interactive = false
        if (batch.isEmpty) {
            fail(issues.firstOrNull { "超时" in it } ?: issues.firstOrNull() ?: "学校暂未返回可用数据")
            return
        }
        publishResult()
    }

    private fun publishResult() {
        result = batch
        if (batch.gradeSource != "file") onOnlineResult?.invoke(batch, issues.toList(), sessions)
        onProgress?.invoke()
    }

    private fun install(web: WebView) {
        frame?.let { parent ->
            parent.removeAllViews()
            parent.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        active = web
        canGoBack = web.canGoBack()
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
                if (view != active || stage == BrowserStage.Failed || redirect(request.url)) return true
                if (stage == BrowserStage.Portal && request.url.toString() == "about:blank") return false
                val host = request.url.host.orEmpty()
                val allowedHost = host == academicHost || host.endsWith(".xzhmu.edu.cn")
                if (view == active && request.url.scheme == "http" && host == academicHost) {
                    view.loadUrl(request.url.buildUpon().scheme("https").build().toString())
                    return true
                }
                return request.url.scheme != "https" || !allowedHost
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                val uri = url.toUri()
                if (view != active || redirect(uri)) return
                canGoBack = view.canGoBack()
                if (!headless && stage == BrowserStage.Portal && uri.host == authHost) {
                    interactive = true
                    inProgress = false
                    status = "登录数字徐医"
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                if (view == active) canGoBack = view.canGoBack()
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (view != active || url != view.url) return
                canGoBack = view.canGoBack()
                pageFinished(view, url.toUri())
            }

            private fun acceptsError(view: WebView, request: WebResourceRequest): Boolean {
                if (view != active || !request.isForMainFrame) return false
                // WebView 可能在切换模块后才报告上一页的加载失败。
                return when (stage) {
                    BrowserStage.Fetching -> request.url.host != academicHost || !modules.hasPassedModule(request.url.path)
                    BrowserStage.Calendar -> calendarPage(request.url) != null
                    BrowserStage.Portal, BrowserStage.Probing -> true
                    else -> false
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (acceptsError(view, request)) {
                    if (stage == BrowserStage.Calendar) calendarUnavailable()
                    else fail("无法连接学校服务，请检查网络后重试")
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                if (!acceptsError(view, request)) return
                if (stage == BrowserStage.Calendar) {
                    calendarUnavailable()
                } else if (error.statusCode == 408 || error.statusCode == 504) {
                    timedOut()
                } else if (request.url.host == academicHost && error.statusCode in listOf(401, 403) &&
                    (stage == BrowserStage.Fetching || stage == BrowserStage.Probing)) {
                    route(access.academicDenied())
                } else if (stage == BrowserStage.Fetching) {
                    skip("学校暂时无法提供${current?.label.orEmpty()}")
                } else if (stage == BrowserStage.Portal) {
                    fail("学校登录服务暂时不可用")
                } else if (stage == BrowserStage.Probing) {
                    fail("教务系统暂时无法检查会话")
                }
            }
        }
    }

    private fun pageFinished(view: WebView, uri: Uri) {
        if (redirect(uri)) return
        val host = uri.host
        val path = uri.path.orEmpty()
        val target = current
        if (stage == BrowserStage.Calendar) {
            val page = calendarPage(uri) ?: return
            if (!injected) {
                injected = true
                val term = checkNotNull(calendar?.requested)
                val query = jsonObject("request" to progressId, "year" to term.schoolYear, "semester" to term.semester.toString())
                inject(view, page.script, "window.__toolkitCalendar = $query;\n")
            }
            return
        }
        if (stage == BrowserStage.Portal) {
            if (route(access.portalDestination(host, path))) return
            when {
                host == authHost && headless -> checkPortalLogin(view, uri)
                host == authHost -> {
                    interactive = true
                    status = "登录数字徐医"
                    inProgress = false
                }
                host == portalHost && path in portalHomePaths -> {
                    if (!headless) CookieManager.getInstance().flush()
                    if (!desktopPortal) {
                        desktopPortal = true
                        busy("正在连接教学管理平台…")
                        val browser = WebSettings.getDefaultUserAgent(context).substringAfter(") ")
                            .replace(" Version/4.0", "").replace(" Mobile Safari/", " Safari/")
                        view.settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) $browser"
                        view.loadUrl(portalUrl)
                    } else if (!manualPortal) {
                        if (!headless) busy("正在连接教学管理平台…")
                        inject(view, "portal.js")
                    }
                }
            }
            return
        }
        if (stage == BrowserStage.Probing) {
            when {
                host == academicHost && path == CaptureKind.Grades.path -> {
                    access.academicVerified()
                    inProgress = false
                    stage = BrowserStage.Review
                    onProgress?.invoke()
                }
                else -> fail("教务系统暂时无法检查会话")
            }
            return
        }
        if (stage != BrowserStage.Fetching || target == null) return
        when {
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
            when (reply.text("status")) {
                "portalReady" -> access.portalVerified()
                "portal" -> offerPortal()
            }
            return
        }
        val target = current ?: return
        if (stage == BrowserStage.Calendar && origin.host == academicHost && injected &&
            calendarPage(view.url.orEmpty().toUri()) != null) {
            val reply = try {
                JSONObject(message)
            } catch (_: org.json.JSONException) {
                calendarUnavailable()
                return
            }
            if (reply.optInt("request", -1) == progressId) acceptCalendar(reply)
            return
        }
        if (stage != BrowserStage.Fetching || origin.host != academicHost ||
            view.url.orEmpty().toUri().path != target.path || !injected) return
        try {
            val reply = JSONObject(message)
            when (reply.text("status")) {
                "action" -> {
                    if (headless) {
                        skip(if (target == CaptureKind.Plan) reply.text("message") else "请在前台完成这项操作")
                    } else {
                        status = reply.text("message")
                        interactive = true
                        modules.awaitInput(elapsedRealtime())
                    }
                }
                "progress" -> {
                    modules.progressReceived(elapsedRealtime())
                    busy("正在同步${target.label}…")
                }
                "error" -> skip(if ("超时" in reply.text("message")) "等待学校返回${target.label}超时" else "学校暂未返回完整数据")
                "ok" -> {
                    if (target == CaptureKind.Grades) acceptGrades(view, reply)
                    else {
                        batch = when (target) {
                            CaptureKind.Plan -> {
                                val plan = parseTeachingPlan(reply)
                                if (requestedPlanId != null && plan.sourceId != requestedPlanId && !reply.optBoolean("onlyPlan")) {
                                    skip("请在前台重新选择教学计划")
                                    return
                                }
                                batch.copy(plan = plan)
                            }
                            CaptureKind.Exams -> batch.copy(exams = parseExams(reply))
                            CaptureKind.Timetable -> {
                                val timetable = parseTimetable(reply)
                                if (requestedTimetable != null && timetable.term != requestedTimetable) {
                                    skip("课表与所选学期不一致")
                                } else {
                                    startCalendar(timetable)
                                }
                                return
                            }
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
                    val records = parseGradeHtml(html)
                    require(records.size == rows.size) { "成绩总数与学校返回的记录不符" }
                    gradeResult(records)
                } catch (_: Exception) {
                    skip("学校返回的成绩无法读取")
                }
            }
        } else {
            gradeResult(rows.map { CourseRecord.fromJson(it, captured = true) })
        }
    }

    private fun gradeResult(records: List<CourseRecord>) {
        require(records.isNotEmpty()) { "未读取到成绩" }
        require(records.all { it.key.isNotEmpty() }) { "成绩记录缺少课程代码和名称" }
        batch = batch.copy(grades = records)
        complete(CaptureKind.Grades)
    }

    private fun complete(kind: CaptureKind) {
        check(kind == current)
        if (!headless && sessions.academic != SessionHealth.Valid) CookieManager.getInstance().flush()
        access.academicVerified()
        modules.advance(SyncStep.Complete)
        fetch()
    }
}

@Composable
internal fun CaptureScreen(kind: CaptureKind?, model: ToolkitModel, back: () -> Unit, startWithPortal: Boolean = false) {
    val context = LocalContext.current
    var saving by remember(kind) { mutableStateOf<Deferred<Unit>?>(null) }
    var saveError by remember(kind) { mutableStateOf<String?>(null) }
    val controller = remember(kind) {
        val queue = kind?.let(::listOf) ?: CaptureKind.entries
        val selected = if (kind == CaptureKind.Timetable) model.selectedTerm else null
        CampusCapture(context, queue, selected, data = model.data, onOnlineResult = { batch, issues, sessions ->
            saving = model.startOnlineSave(batch, issues, sessions = sessions)
        }, onFailure = model::recordCaptureFailure)
    }
    var ready by remember { mutableStateOf(false) }
    val result = controller.result
    val failure = controller.failure
    val busy = LocalBusy.current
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
    val progressId = controller.progressId
    LaunchedEffect(progressId, controller.inProgress) {
        if (controller.inProgress) {
            delay(controller.timeoutMillis)
            if (controller.inProgress && controller.progressId == progressId) controller.timedOut()
        }
    }
    LaunchedEffect(saving) {
        val operation = saving ?: return@LaunchedEffect
        saveError = null
        try {
            operation.await()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            saveError = error.localizedMessage ?: "无法保存同步结果"
            return@LaunchedEffect
        }
        result?.timetable?.takeIf { captured -> model.data?.terms?.any { it.id == captured.term } == true }?.let {
            model.selectedTerm = it.term
            model.selectedWeek = null
        }
        model.message(if (controller.issues.isEmpty()) "同步数据已保存" else "已保存可用数据，请在同步状态中查看失败项目")
        back()
    }

    if (!ready) return
    val title = kind?.let { "同步${it.label}" } ?: "同步教务数据"
    val interactive = controller.interactive && result == null && failure == null
    ToolkitScreen(title, back, actions = {
        if (interactive) {
            IconButton(onClick = controller::goBack, enabled = controller.canGoBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "网页后退")
            }
            IconButton(onClick = controller::reload) { Icon(Icons.Rounded.Refresh, "刷新页面") }
        }
        if (importGrades != null && result == null && failure == null) {
            TextButton(onClick = importGrades, enabled = !busy) { Text("导入 HTML") }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (interactive) {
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
                        view.importantForAccessibility = if (interactive) {
                            android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        } else {
                            android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        }
                    },
                )
                if (!interactive) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when {
                            result?.gradeSource == "file" -> {
                                GradeImportReview(checkNotNull(result.grades)) {
                                    model.update({ saveGrades("file", checkNotNull(result.grades)) }) {
                                        model.message("成绩已导入")
                                        back()
                                    }
                                }
                            }
                            saveError != null && result != null -> Content(PaddingValues()) {
                                item { ToolkitCard {
                                    Text(checkNotNull(saveError))
                                    Button(onClick = { saving = model.startOnlineSave(result, controller.issues.toList(), sessions = controller.sessions) }) {
                                        Text("重试保存")
                                    }
                                } }
                            }
                            result != null -> SyncProgress(controller, "正在保存同步结果")
                            failure != null -> CaptureError(failure, controller::start, controller::signIn, importGrades)
                            else -> SyncProgress(controller)
                        }
                    }
                }
            }
        }
    }
}


@Composable
internal fun CaptureError(message: String, retry: () -> Unit, signIn: () -> Unit, importGrades: (() -> Unit)?) {
    Content(PaddingValues()) {
        item {
            ToolkitCard {
                StatusPill("同步失败", Meaning.Danger, Icons.Rounded.ErrorOutline)
                Text(message, style = MaterialTheme.typography.titleMedium)
                if ("无法连接" in message || "超时" in message) {
                    Text("若当前在校外网络，请确认是否需要连接校园 VPN 或稍后重试",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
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
        FilledTonalButton(onClick = signIn, enabled = enabled) { Text("打开数字徐医") }
        if (importGrades != null) TextButton(onClick = importGrades, enabled = enabled) { Text("从 HTML 文件导入成绩") }
    }
}

@Composable
internal fun SyncProgress(controller: CampusCapture, message: String = controller.status) {
    val kinds = controller.modules.kinds
    val candidate = controller.modules.skipCandidate
    var ready by remember(candidate) { mutableStateOf(false) }
    LaunchedEffect(candidate) {
        if (candidate == null) return@LaunchedEffect
        var remaining = candidate.remainingMillis(elapsedRealtime())
        while (remaining > 0L) {
            delay(remaining)
            remaining = candidate.remainingMillis(elapsedRealtime())
        }
        ready = true
    }
    Content(PaddingValues()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (kinds.none { controller.progress(it) == SyncStep.Active }) CircularProgressIndicator(
                    Modifier.size(18.dp).semantics { contentDescription = message }, strokeWidth = 2.dp,
                )
                Heading(message)
            }
        }
        items(kinds.size) { index ->
            val kind = kinds[index]
            val step = controller.progress(kind)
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
                if (ready && candidate != null && candidate.kind == kind) {
                    TextButton(onClick = { controller.skipCurrent(candidate) }) { Text("响应较慢？跳过此项继续") }
                }
            }
        }
    }
}
