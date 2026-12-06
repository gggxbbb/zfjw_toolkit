package icu.gxb.xzhmu_toolkit

import java.net.NetworkInterface
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.eclipse.swt.SWT
import org.eclipse.swt.browser.Browser
import org.eclipse.swt.browser.LocationAdapter
import org.eclipse.swt.browser.LocationEvent
import org.eclipse.swt.custom.StackLayout
import org.eclipse.swt.widgets.Display
import org.eclipse.swt.widgets.Shell
import org.json.JSONObject

internal fun SyncEnvironment.Companion.read(context: StorageContext, checkWifi: Boolean): SyncEnvironment {
    val session = context.preferences("campus").getBoolean("verified", false)
    val connected = NetworkInterface.networkInterfaces().use { devices ->
        devices.anyMatch { it.isUp && !it.isLoopback && it.inetAddresses.hasMoreElements() }
    }
    // .NET 通过 Windows 网络接口类型区分无线网卡。
    val wifi = if (checkWifi && session && connected) {
        val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
            "[bool]([Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces() | Where-Object { " +
            "\$_.OperationalStatus -eq 'Up' -and \$_.NetworkInterfaceType -eq 'Wireless80211' -and " +
            "\$_.GetIPProperties().GatewayAddresses.Count -gt 0 })").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        check(process.waitFor() == 0) { "无法读取 Windows 网络状态" }
        output.equals("True", ignoreCase = true)
    } else false
    return SyncEnvironment(session, connected, wifi)
}

internal class DesktopCapture(
    private val context: StorageContext,
    private val kinds: List<CaptureKind>,
    private val purpose: CapturePurpose,
    private val planId: String?,
    private val signIn: Boolean = false,
) {
    private companion object {
        val browserThread = Executors.newSingleThreadExecutor { task -> Thread(task, "数字徐医 WebView2").apply { isDaemon = true } }
        val log = java.util.logging.Logger.getLogger("CampusBrowser")
    }
    private val cancelled = AtomicBoolean()
    val progress = MutableStateFlow(kinds.map { ModuleSyncState(it) })
    val status = MutableStateFlow("正在连接数字徐医…")
    private val finished = CompletableDeferred<HeadlessCaptureOutcome>()
    private val visible get() = purpose == CapturePurpose.Foreground
    private var batch = CaptureBatch()
    private val issues = mutableListOf<String>()
    private var index = 0
    private var waitingForLogin = false
    private var portalVisited = false
    private var verified = false
    private var injected = false
    private var navigationPending = false
    private var requestedUrl: String? = null
    private var deadline = 0L
    private lateinit var display: Display
    private lateinit var shell: Shell
    private lateinit var browser: Browser
    private val target get() = kinds.getOrNull(index)

    suspend fun run(): HeadlessCaptureOutcome {
        browserThread.execute {
            if (cancelled.get()) { finished.cancel(); return@execute }
            try {
                display = Display()
                try {
                    shell = Shell(display, if (visible) SWT.SHELL_TRIM else SWT.NO_TRIM or SWT.TOOL or SWT.NO_FOCUS).apply {
                        text = "数字徐医 · 徐医工具箱"
                        layout = StackLayout()
                        setSize(1000, 760)
                    }
                    createBrowser()
                    if (visible) shell.open() else {
                        // WebView2 需要已经显示的窗口才能持续执行学校页面的脚本。
                        shell.setLocation(display.bounds.x - shell.size.x - 100, display.bounds.y)
                        shell.isVisible = true
                    }
                    if (signIn) openPortal()
                    else fetch()
                    var pollDue = true
                    while (!shell.isDisposed && !cancelled.get() && !finished.isCompleted) {
                        if (display.readAndDispatch()) continue
                        if (pollDue) {
                            pollDue = false
                            try { processPage() } catch (error: Exception) { finish(error.localizedMessage ?: "读取学校页面失败") }
                            display.timerExec(250) { pollDue = true }
                        } else display.sleep()
                    }
                    if (!finished.isCompleted) {
                        if (cancelled.get()) finished.cancel()
                        else finish("已关闭学校登录窗口")
                    }
                } finally { display.dispose() }
            } catch (error: Throwable) { finished.completeExceptionally(error) }
        }
        return try { finished.await() } finally { close() }
    }

    fun close() { cancelled.set(true) }

    private fun createBrowser(): Browser {
        val next = try { Browser(shell, SWT.EDGE) } catch (error: org.eclipse.swt.SWTError) {
            throw IllegalStateException("无法打开 Microsoft Edge WebView2：${error.localizedMessage}", error)
        }
        check(next.browserType == "edge") { "请安装 Microsoft Edge WebView2 Runtime 后重新打开教务同步" }
        browser = next
        (shell.layout as StackLayout).topControl = next
        shell.layout()
        next.addOpenWindowListener { event ->
            navigationPending = true
            event.required = true
            event.browser = createBrowser()
        }
        next.addProgressListener(org.eclipse.swt.browser.ProgressListener.completedAdapter {
            if (next === browser && navigationPending && requestedUrl == next.url) navigationPending = false
        })
        next.addLocationListener(object : LocationAdapter() {
            override fun changing(event: LocationEvent) {
                if (!event.top || event.location == "about:blank") return
                val uri = runCatching { URI(event.location) }.getOrNull()
                val host = uri?.host.orEmpty()
                val school = host == "xzhmu.edu.cn" || host.endsWith(".xzhmu.edu.cn")
                if (uri?.scheme != "https" || !school || uri.port !in listOf(-1, 443)) {
                    event.doit = false
                    if (uri?.scheme == "http" && host == academicHost && uri.port == -1) {
                        display.asyncExec { if (!next.isDisposed) next.url = "https:" + uri.rawSchemeSpecificPart }
                    }
                }
            }
            override fun changed(event: LocationEvent) {
                if (event.top && next === browser) {
                    navigationPending = false
                    injected = false
                    deadline = elapsedMillis() + 60_000
                    val uri = runCatching { URI(event.location) }.getOrNull()
                    log.fine { "页面导航 ${uri?.host}${uri?.path}" }
                }
            }
        })
        return next
    }

    private fun navigate(url: String) {
        log.fine { "打开 ${URI(url).host}${URI(url).path}" }
        requestedUrl = url
        navigationPending = true
        deadline = elapsedMillis() + 60_000
        check(browser.setUrl(url)) { "无法打开学校页面" }
    }

    private fun openPortal() {
        portalVisited = true
        waitingForLogin = true
        deadline = elapsedMillis() + 60_000
        status.value = "正在打开数字徐医"
        navigate(portalUrl)
    }

    private fun fetch() {
        waitingForLogin = false
        injected = false
        val kind = target
        if (kind == null && purpose != CapturePurpose.SessionKeepAlive) { finish(); return }
        if (kind != null) update(kind, SyncStep.Active)
        status.value = if (kind == null) "正在检查会话" else "正在同步${kind.label}"
        navigate((kind ?: CaptureKind.Grades).url)
    }

    private fun update(kind: CaptureKind, step: SyncStep) {
        progress.value = progress.value.map { if (it.kind == kind) it.copy(status = step) else it }
    }

    private fun finish(reason: String? = null, needsAuth: Boolean = false) {
        if (reason != null) {
            if (target == null) issues.add(reason)
            for (kind in kinds.drop(index)) { update(kind, SyncStep.Skipped); issues.add("${kind.label}：$reason") }
        }
        if (needsAuth) context.preferences("campus").edit().putBoolean("verified", false).apply()
        finished.complete(HeadlessCaptureOutcome(batch.takeUnless { it.isEmpty }, progress.value, verified, needsAuth, issues.toList()))
    }

    private fun processPage() {
        if ((!visible || !waitingForLogin) && elapsedMillis() > deadline) { finish("学校页面响应超时"); return }
        if (navigationPending) return
        val uri = runCatching { URI(browser.url) }.getOrNull() ?: return
        if (uri.scheme != "https" || uri.port !in listOf(-1, 443)) return
        if (uri.host == authHost || uri.host == academicHost && (uri.path == "/" || uri.path.orEmpty().contains("login_slogin"))) {
            if (uri.host == academicHost && !portalVisited) openPortal()
            else if (!visible) finish("需要重新登录数字徐医", true)
            else { waitingForLogin = true; status.value = "请在数字徐医窗口完成登录" }
            return
        }
        if (uri.host == portalHost) {
            if (!injected && uri.path in portalHomePaths && ready()) {
                if (!portalVisited) { portalVisited = true; deadline = elapsedMillis() + 60_000 }
                waitingForLogin = true
                inject("portal.js", uri)
                status.value = "请在办事大厅打开教学管理平台"
            }
            return
        }
        if (uri.host != academicHost || !ready()) return
        val kind = target ?: CaptureKind.Grades
        if (waitingForLogin) {
            waitingForLogin = false
            if (uri.path != kind.path) { fetch(); return }
            injected = false
            deadline = elapsedMillis() + 60_000
            update(kind, SyncStep.Active)
            status.value = "正在同步${kind.label}"
        }
        if (uri.path != kind.path) return
        if (!verified) {
            verified = true
            context.preferences("campus").edit().putBoolean("verified", true).apply()
        }
        if (purpose == CapturePurpose.SessionKeepAlive) { finish(); return }
        if (!injected) inject(kind.script, uri)
        val guard = "location.origin === 'https://$academicHost' && location.pathname === " + JSONObject.quote(kind.path)
        val message = browser.evaluate("return ($guard && window.__xzhmuMessages?.shift()) || null") as? String ?: return
        val reply = JSONObject(message)
        when (reply.text("status")) {
            "action" -> if (visible) { status.value = reply.text("message"); deadline = elapsedMillis() + 600_000 }
                else advance(kind, "请在前台完成这项操作")
            "progress" -> deadline = elapsedMillis() + 60_000
            "error" -> advance(kind, reply.text("message").ifBlank { "学校暂未返回完整数据" })
            "ok" -> {
                batch = when (kind) {
                    CaptureKind.Grades -> {
                        val rows = reply.getJSONArray("rows").objects()
                        val records = if (reply.text("path") == "data" && rows.firstOrNull()?.let { !it.has("sfxwkc") || !it.has("bfzcj") } == true) {
                            val html = browser.evaluate("return $guard ? document.documentElement.outerHTML : null") as String
                            parseGradeHtml(html).also { require(it.size == rows.size) { "成绩总数与学校返回的记录不符" } }
                        } else rows.map { CourseRecord.fromJson(it, captured = true) }
                        require(records.isNotEmpty() && records.all { it.key.isNotEmpty() }) { "未读取到完整成绩" }
                        batch.copy(grades = records)
                    }
                    CaptureKind.Plan -> {
                        val plan = parseTeachingPlan(reply)
                        if (planId != null && plan.sourceId != planId && !reply.optBoolean("onlyPlan")) {
                            advance(kind, "请在前台重新选择教学计划"); return
                        }
                        batch.copy(plan = plan)
                    }
                    CaptureKind.Timetable -> batch.copy(timetable = parseTimetable(reply))
                    CaptureKind.Exams -> batch.copy(exams = parseExams(reply))
                }
                advance(kind, null)
            }
        }
    }

    private fun advance(kind: CaptureKind, issue: String?) {
        if (issue != null) issues.add("${kind.label}：$issue")
        update(kind, if (issue == null) SyncStep.Complete else SyncStep.Skipped)
        index++
        fetch()
    }

    private fun ready() = browser.evaluate("return document.readyState === 'complete'") == true

    private fun inject(name: String, uri: URI) {
        log.fine { "读取页面 $name" }
        val script = checkNotNull(javaClass.getResourceAsStream("/capture/$name")).bufferedReader().use { it.readText() }
        val selection = if (name == "plan.js" && planId != null) "window.__toolkitPlanId = ${JSONObject.quote(planId)};" else ""
        val page = JSONObject.quote(uri.toString())
        check(browser.execute("if (location.href === $page) { window.__xzhmuMessages = []; " +
            "window.toolkitCapture = {postMessage: m => window.__xzhmuMessages.push(m)}; $selection $script\n}")) { "无法读取学校页面" }
        injected = true
    }
}

internal class HeadlessCapture(context: StorageContext, purpose: CapturePurpose, requestedPlanId: String?,
    private val save: (CaptureBatch, List<String>) -> Deferred<Unit>) {
    private val browser = DesktopCapture(context, if (purpose == CapturePurpose.DataSync) CaptureKind.entries else emptyList(), purpose, requestedPlanId)
    suspend fun run(report: (List<ModuleSyncState>) -> Unit): HeadlessCaptureOutcome = coroutineScope {
        val watch = launch { browser.progress.collect(report) }
        try {
            val outcome = browser.run()
            outcome.batch?.let { save(it, outcome.issues).await() }
            outcome
        } finally { watch.cancel() }
    }
    fun close() = browser.close()
}
