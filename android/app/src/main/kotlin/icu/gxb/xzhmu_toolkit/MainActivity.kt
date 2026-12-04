package icu.gxb.xzhmu_toolkit

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model: ToolkitModel = viewModel()
            val loaded = model.data != null
            LaunchedEffect(model, loaded) {
                if (loaded) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.checkBackgroundOnForeground()
                    awaitCancellation()
                }
            }
            LaunchedEffect(model) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.refreshDormElectricityOnOpen()
                    model.checkReleaseUpdateOnOpen()
                    awaitCancellation()
                }
            }
            ToolkitTheme(dynamicColor = model.data?.dynamicColorEnabled ?: true) {
                ToolkitApp(model)
            }
        }
    }
}

internal class ToolkitModel(application: Application) : AndroidViewModel(application) {
    private val database = ToolkitDatabase.open(application)
    val systemCalendar = SystemCalendar(application)
    suspend fun enableCalendar() = systemCalendar.enable(database)
    suspend fun exportCalendar(kind: CalendarKind) = database.calendarFile(kind, systemCalendar.minutes(kind))
    fun saveCalendarDocument(file: File, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            file.inputStream().use { input ->
                checkNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt")) {
                    "无法打开保存位置"
                }.use { output -> input.copyTo(output) }
            }
            message("ICS 文件已保存")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message("ICS 文件保存失败：${error.localizedMessage}")
        } finally {
            file.delete()
        }
    }
    suspend fun saveCalendarReminders(kind: CalendarKind, minutes: Set<Int>) =
        systemCalendar.setMinutes(kind, minutes, database)
    val store = ToolkitStore(database)
    private val messages = Channel<String>(Channel.BUFFERED)
    val notifications = messages.receiveAsFlow()
    var data by mutableStateOf<ToolkitData?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var selectedTerm by mutableStateOf<String?>(null)
    var selectedWeek by mutableStateOf<Int?>(null)
    var backgroundSync by mutableStateOf(BackgroundSyncState())
        private set
    private val dataAccess = Mutex()
    var dormRefreshing by mutableStateOf(false)
        private set
    private val startupSyncScheduler = StartupSyncScheduler()
    private val dormRefreshScheduler = DormRefreshScheduler()
    private val releaseUpdateScheduler = ReleaseUpdateScheduler()
    private var headless: HeadlessCapture? = null
    private var backgroundJob: Job? = null
    private var dormRefreshJob: Job? = null
    private var releaseUpdateInFlight = false
    private var foregroundCaptures = 0

    private fun planStartupSync(environment: SyncEnvironment): StartupSyncDecision {
        val settings = data?.syncPreferences ?: return StartupSyncDecision.NothingDue
        val pendingRecovery = backgroundSync.status == SyncIndicatorStatus.PartialOrFailed ||
            backgroundSync.status == SyncIndicatorStatus.NeedsAuth
        return startupSyncScheduler.decide(settings, environment, Instant.now().epochSecond, SystemClock.elapsedRealtime()).also {
            backgroundSync = when (it) {
                StartupSyncDecision.NoCookie -> backgroundSync.copy(
                    status = if (pendingRecovery) backgroundSync.status else SyncIndicatorStatus.Idle,
                    session = if (backgroundSync.session == SessionHealth.Expired) SessionHealth.Expired else SessionHealth.NotSignedIn,
                )
                StartupSyncDecision.Offline -> if (pendingRecovery) backgroundSync else backgroundSync.copy(status = SyncIndicatorStatus.Offline)
                else -> backgroundSync
            }
        }
    }

    suspend fun checkBackgroundOnForeground() {
        if (!canStartBackgroundSync()) return
        val stateBeforeCheck = backgroundSync
        val environment = withContext(Dispatchers.IO) { SyncEnvironment.read(getApplication()) }
        if (!canStartBackgroundSync() || backgroundSync !== stateBeforeCheck) return
        val purpose = when (planStartupSync(environment)) {
            StartupSyncDecision.DataSync -> CapturePurpose.DataSync
            StartupSyncDecision.SessionKeepAlive -> CapturePurpose.SessionKeepAlive
            else -> return
        }
        val capturing = purpose == CapturePurpose.DataSync
        val previousModules = backgroundSync.modules
        val unresolved = if (!capturing && backgroundSync.status == SyncIndicatorStatus.PartialOrFailed) backgroundSync.issues else emptyList()
        backgroundSync = backgroundSync.copy(status = if (capturing) SyncIndicatorStatus.SyncingData else SyncIndicatorStatus.RefreshingSession,
            issues = unresolved, modules = if (capturing) previousModules.map { it.copy(status = SyncStep.Pending, summary = "") } else previousModules)
        val runner = HeadlessCapture(getApplication(), purpose, if (capturing) data?.rawPlan?.sourceId else null) { batch, issues ->
            startOnlineSave(batch, issues)
        }
        headless = runner
        backgroundJob = viewModelScope.launch {
            try {
                val outcome = runner.run { progress ->
                    if (capturing) backgroundSync = backgroundSync.copy(modules = progress.map { module ->
                        module.copy(checkedAt = previousModules.firstOrNull { it.kind == module.kind }?.checkedAt)
                    })
                }
                val now = Instant.now().epochSecond
                val issues = (unresolved + outcome.issues).distinct()
                val status = when {
                    outcome.needsAuth -> SyncIndicatorStatus.NeedsAuth
                    outcome.batch != null -> backgroundSync.status
                    issues.isNotEmpty() -> SyncIndicatorStatus.PartialOrFailed
                    capturing -> SyncIndicatorStatus.UpToDate
                    else -> SyncIndicatorStatus.Idle
                }
                backgroundSync = backgroundSync.copy(
                    status = status,
                    session = when {
                        outcome.needsAuth -> SessionHealth.Expired
                        outcome.sessionVerified -> SessionHealth.Valid
                        else -> backgroundSync.session
                    },
                    sessionCheckedAt = if (outcome.sessionVerified || outcome.needsAuth) now else backgroundSync.sessionCheckedAt,
                    lastSuccessAt = if (status == SyncIndicatorStatus.UpToDate) now else backgroundSync.lastSuccessAt,
                    modules = if (capturing) backgroundSync.modules else previousModules,
                    issues = issues,
                )
                if (status == SyncIndicatorStatus.UpToDate) {
                    delay(2_000)
                    if (backgroundSync.status == status) backgroundSync = backgroundSync.copy(status = SyncIndicatorStatus.Idle)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("Toolkit", "静默同步失败", error)
                backgroundSync = backgroundSync.copy(status = SyncIndicatorStatus.PartialOrFailed, issues = (unresolved + "静默同步失败，请重试").distinct())
            } finally {
                if (headless === runner) headless = null
            }
        }
    }

    fun refreshDormElectricityOnOpen() {
        val history = ElectricityHistory(getApplication())
        val shouldRun = dormRefreshScheduler.shouldRefresh(
            configured = history.isConfigured,
            policy = history.autoRefreshPolicy,
            lastReadingTime = history.snapshot().latest?.time ?: 0L,
            nowMillis = System.currentTimeMillis(),
            elapsedMillis = SystemClock.elapsedRealtime(),
            inFlight = dormRefreshing,
        )
        if (shouldRun) refreshDormElectricityNow()
    }

    fun refreshDormElectricityNow(onFinished: ((Result<DormQueryResult>) -> Unit)? = null) {
        if (dormRefreshing) return
        dormRefreshing = true
        dormRefreshJob = viewModelScope.launch {
            try {
                val result = refreshDormElectricity(ElectricityHistory(getApplication()))
                onFinished?.invoke(result)
            } finally {
                dormRefreshing = false
            }
        }
    }

    fun checkReleaseUpdateOnOpen() {
        val store = ReleaseUpdateStore(getApplication())
        val shouldRun = releaseUpdateScheduler.shouldCheck(
            enabled = store.autoCheckEnabled,
            lastSuccessAt = store.lastCheckedAt,
            lastAttemptAt = store.lastAttemptAt,
            nowMillis = System.currentTimeMillis(),
            elapsedMillis = SystemClock.elapsedRealtime(),
            inFlight = releaseUpdateInFlight,
        )
        if (!shouldRun) return
        releaseUpdateInFlight = true
        viewModelScope.launch {
            try {
                performReleaseUpdateCheck(store)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("Toolkit", "自动检查更新失败", error)
            } finally {
                releaseUpdateInFlight = false
            }
        }
    }

    private fun canStartBackgroundSync() = foregroundCaptures == 0 && backgroundJob?.isActive != true

    fun startOnlineSave(batch: CaptureBatch, issues: List<String>, checkedAt: Long = Instant.now().epochSecond) =
        viewModelScope.async {
            dataAccess.withLock {
                val (summaries, latest) = try {
                    withContext(Dispatchers.IO) { store.applyOnlineCapture(batch, checkedAt, issues) to store.load() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    recordCaptureFailure(listOf(error.localizedMessage ?: "无法保存教务数据"))
                    throw error
                }
                data = latest
                recordOnlineResult(summaries, checkedAt, issues)
            }
        }

    fun recordCaptureFailure(issues: List<String>) = recordOnlineResult(emptyMap(), Instant.now().epochSecond, issues)

    private fun recordOnlineResult(summaries: Map<CaptureKind, String>, checkedAt: Long, issues: List<String>) {
        val attempted = summaries.keys + CaptureKind.entries.filter { kind -> issues.any { it.startsWith("${kind.label}：") } }
        val unresolved = backgroundSync.issues.filter { message ->
            CaptureKind.entries.any { it !in attempted && message.startsWith("${it.label}：") }
        } + issues
        backgroundSync = backgroundSync.copy(
            status = if (unresolved.isEmpty()) SyncIndicatorStatus.UpToDate else SyncIndicatorStatus.PartialOrFailed,
            session = if (summaries.isNotEmpty()) SessionHealth.Valid else backgroundSync.session,
            sessionCheckedAt = if (summaries.isNotEmpty()) checkedAt else backgroundSync.sessionCheckedAt,
            lastSuccessAt = if (summaries.isNotEmpty() && issues.isEmpty()) checkedAt else backgroundSync.lastSuccessAt,
            modules = backgroundSync.modules.map { module ->
                val summary = summaries[module.kind]
                val issue = issues.firstOrNull { it.startsWith("${module.kind.label}：") }
                when {
                    summary != null -> module.copy(status = SyncStep.Complete, checkedAt = checkedAt, summary = summary)
                    issue != null -> module.copy(status = SyncStep.Skipped, checkedAt = checkedAt, summary = "同步失败")
                    else -> module
                }
            },
            issues = unresolved.distinct(),
        )
    }

    fun cancelBackgroundSync() {
        backgroundJob?.cancel()
        backgroundJob = null
        headless?.close()
        headless = null
        if (backgroundSync.status in listOf(SyncIndicatorStatus.SyncingData, SyncIndicatorStatus.RefreshingSession, SyncIndicatorStatus.UpToDate)) {
            backgroundSync = backgroundSync.copy(status = SyncIndicatorStatus.Idle,
                modules = backgroundSync.modules.map { if (it.status == SyncStep.Active) it.copy(status = SyncStep.Pending) else it })
        }
    }

    fun enterForegroundCapture() {
        cancelBackgroundSync()
        foregroundCaptures++
    }

    fun leaveForegroundCapture() {
        foregroundCaptures--
    }

    init {
        refresh()
        viewModelScope.launch(Dispatchers.IO) {
            database.invalidationTracker.createFlow("timetable_terms", "timetable_snapshots", "exam_schedules")
                .collect {
                    try {
                        systemCalendar.refresh(database)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w("SystemCalendar", "系统日历同步失败", error)
                        message("系统日历同步失败：${error.localizedMessage}")
                    }
                }
        }
    }

    fun refresh() {
        loadError = null
        run(store::load, onFailure = { loadError = it }, onSuccess = { data = it })
    }

    fun message(text: String) {
        messages.trySend(text)
    }

    fun update(operation: suspend ToolkitStore.() -> Unit, onSuccess: () -> Unit = {}) =
        run({ store.operation(); store.load() }, onSuccess = { data = it; onSuccess() })

    fun setting(key: String, value: Any?, onSuccess: () -> Unit = {}) =
        update({ setSetting(key, value) }, onSuccess)

    fun <T> run(
        operation: suspend () -> T,
        onFailure: (String) -> Unit = ::message,
        onSuccess: (T) -> Unit,
    ) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                dataAccess.withLock {
                    val next = withContext(Dispatchers.IO) { operation() }
                    onSuccess(next)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("Toolkit", "操作失败", error)
                onFailure(error.message ?: "操作失败，请重试")
            } finally {
                busy = false
            }
        }
    }

    override fun onCleared() {
        headless?.close()
        database.close()
    }
}

internal enum class Destination(val title: String, val icon: ImageVector? = null, val selectedIcon: ImageVector? = null) {
    Home("首页", Icons.Outlined.Home, Icons.Rounded.Home),
    Timetable("课表", Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    Grades("成绩", Icons.Outlined.School, Icons.Rounded.School),
    Settings("设置"),
    Exams("考表"),
    CourseProgress("课程进度"),
    ManageGrades("成绩管理"),
    ManagePlan("教学计划管理"),
    Backup("数据与备份"),
    CaptureGrades("成绩采集"),
    CapturePlan("采集教学计划"),
    CaptureTimetable("采集课表"),
    CaptureExams("同步考表"),
    Sync("同步教务数据"),
    SyncProgress("同步进度"),
    SyncLogin("登录数字徐医"),
    DormElectricity("宿舍电量"),
}

internal val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("缺少消息提示组件") }
internal val LocalBusy = staticCompositionLocalOf { false }
internal val LocalDockSpacing = staticCompositionLocalOf { 0.dp }
internal val LocalRootActions = staticCompositionLocalOf<@Composable RowScope.() -> Unit> { {} }

internal fun NavHostController.openToolkitDetail(model: ToolkitModel, destination: Destination) {
    if (destination in listOf(Destination.CaptureGrades, Destination.CapturePlan, Destination.CaptureTimetable,
            Destination.CaptureExams, Destination.Sync, Destination.SyncLogin)) model.cancelBackgroundSync()
    navigate(destination.name) { launchSingleTop = true }
}

@Composable
internal fun ToolkitApp(model: ToolkitModel, nav: NavHostController = rememberNavController()) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: Destination.Home.name
    val data = model.data
    val snackbar = remember { SnackbarHostState() }
    var syncSheet by rememberSaveable { mutableStateOf(false) }
    val showSync = { syncSheet = true }
    val tabs = Destination.entries.filter { it.icon != null }
    val tabRoutes = tabs.map { it.name }.toSet()
    fun openTab(destination: Destination) {
        if (route == destination.name) return
        nav.navigate(destination.name) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            restoreState = true
            launchSingleTop = true
        }
    }
    val open: (Destination) -> Unit = { destination ->
        if (destination.name in tabRoutes) openTab(destination)
        else nav.openToolkitDetail(model, destination)
    }
    val back: () -> Unit = { nav.popBackStack() }
    val showHiddenGrades: () -> Unit = {
        nav.navigate("${Destination.ManageGrades.name}?hidden=true") { launchSingleTop = true }
    }

    LaunchedEffect(model) {
        model.notifications.collect { snackbar.showSnackbar(it) }
    }
    CompositionLocalProvider(LocalSnackbar provides snackbar, LocalBusy provides model.busy) {
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val compactHeight = maxHeight < 480.dp
                val useRail = maxWidth >= 840.dp || (maxWidth >= 600.dp && compactHeight)
                val toolsInRail = useRail && !compactHeight
                val root = data != null && route in tabRoutes
                val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val gestureArea = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
                val settings: @Composable () -> Unit = {
                    IconButton(onClick = { open(Destination.Settings) }, enabled = !model.busy) {
                        Icon(Icons.Rounded.Settings, "设置")
                    }
                }
                val renderRoot: @Composable (@Composable () -> Unit) -> Unit = { content ->
                    val actions: @Composable RowScope.() -> Unit = {
                        if (!toolsInRail) {
                            SyncStatusButton(model, showSync)
                            settings()
                        }
                    }
                    CompositionLocalProvider(LocalDockSpacing provides if (keyboardVisible || useRail) 0.dp else 76.dp + gestureArea,
                        LocalRootActions provides actions, content = content)
                }
                Row(Modifier.fillMaxSize()) {
                    if (root && useRail) NavigationRail {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            for (destination in tabs) {
                                val selected = route == destination.name
                                NavigationRailItem(selected, { openTab(destination) },
                                    icon = { Icon(checkNotNull(if (selected) destination.selectedIcon else destination.icon), null) },
                                    modifier = Modifier.semantics { contentDescription = destination.title },
                                    enabled = !model.busy, label = { Text(destination.title) })
                            }
                        }
                        if (toolsInRail) {
                            SyncStatusButton(model, showSync)
                            settings()
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        nav,
                        startDestination = Destination.Home.name,
                        enterTransition = {
                            if (targetState.destination.route in tabRoutes) fadeIn(tween(180))
                            else fadeIn(tween(200)) + slideInHorizontally(tween(200)) { it / 10 }
                        },
                        exitTransition = { fadeOut(tween(150)) },
                        popEnterTransition = { fadeIn(tween(180)) },
                        popExitTransition = {
                            if (initialState.destination.route in tabRoutes) fadeOut(tween(150))
                            else fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 10 }
                        },
                    ) {
                        composable(Destination.Home.name) {
                            if (data == null) {
                                val today = LocalDate.now(campusZone)
                                ToolkitScreen(homeDateTitle(today), titleContent = { HomeDateHeading(today, null) }) { padding ->
                                    LoadState(padding, model.loadError, model::refresh)
                                }
                            } else renderRoot { HomeScreen(data, model, open) }
                        }
                        composable(Destination.Grades.name) { data?.let { renderRoot { AcademicScreen(it, model, open, showHiddenGrades) } } }
                        composable(Destination.Timetable.name) {
                            data?.let {
                                renderRoot {
                                    TimetableScreen(it, model, open) { termId ->
                                        nav.navigate("${Destination.CourseProgress.name}/${Uri.encode(termId)}") {
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            }
                        }
                        composable(
                            "${Destination.CourseProgress.name}/{termId}",
                            arguments = listOf(navArgument("termId") { type = NavType.StringType }),
                        ) { item ->
                            val termId = checkNotNull(item.arguments?.getString("termId"))
                            CourseProgressScreen(data, termId, model, back)
                        }
                        composable(Destination.Exams.name) { data?.let { ExamsScreen(it, open, back) } }
                        composable(Destination.Settings.name) { data?.let { SettingsScreen(it, model, open, back) } }
                        composable("${Destination.ManageGrades.name}?hidden={hidden}", arguments = listOf(navArgument("hidden") {
                            type = NavType.BoolType
                            defaultValue = false
                        })) { item ->
                            data?.let { ManagementScreen(it, model, false, back, initiallyHidden = item.arguments?.getBoolean("hidden") == true) }
                        }
                        composable(Destination.ManagePlan.name) { data?.let { ManagementScreen(it, model, true, back) } }
                        composable(Destination.Backup.name) { data?.let { BackupScreen(it, model, back) } }
                        composable(Destination.CaptureGrades.name) { CaptureScreen(CaptureKind.Grades, model, back) }
                        composable(Destination.CapturePlan.name) { CaptureScreen(CaptureKind.Plan, model, back) }
                        composable(Destination.CaptureTimetable.name) { CaptureScreen(CaptureKind.Timetable, model, back) }
                        composable(Destination.CaptureExams.name) { CaptureScreen(CaptureKind.Exams, model, back) }
                        composable(Destination.Sync.name) { CaptureScreen(null, model, back) }
                        composable(Destination.SyncProgress.name) { SyncStatusView(model, fullScreen = true, dismiss = back, open = open) }
                        composable(Destination.SyncLogin.name) { CaptureScreen(null, model, back, startWithPortal = true) }
                        composable(Destination.DormElectricity.name) {
                            DormElectricitySettingsScreen(model.dormRefreshing, model::refreshDormElectricityNow, back)
                        }
                    }
                    }
                }
                AnimatedVisibility(
                    visible = root && !useRail && !keyboardVisible,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp),
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
                ) {
                    FloatingNavPill {
                        for (destination in tabs) FloatingNavItem(destination, route == destination.name, !model.busy) {
                            openTab(destination)
                        }
                    }
                }
                BackHandler(enabled = model.busy) {}
                if (syncSheet) SyncStatusView(model, fullScreen = false, dismiss = { syncSheet = false }) { destination ->
                    syncSheet = false
                    open(destination)
                }
            }
        }
    }
}
