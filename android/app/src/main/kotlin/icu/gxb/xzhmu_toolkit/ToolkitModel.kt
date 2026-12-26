package icu.gxb.xzhmu_toolkit

import android.app.Application
import android.os.SystemClock.elapsedRealtime
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

internal class ToolkitModel(private val application: Application) : AndroidViewModel(application) {
    private val database = ToolkitDatabase.open(application)
    val systemCalendar = SystemCalendar(application)
    suspend fun enableCalendar() = systemCalendar.enable(database)
    suspend fun exportCalendar(kind: CalendarKind) = database.calendarFile(kind, systemCalendar.minutes(kind))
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
    var timetableRequest by mutableIntStateOf(0)
        private set

    fun selectTimetableWeek(term: String?, week: Int?) {
        selectedTerm = term
        selectedWeek = week
        timetableRequest++
    }

    var syncNoticeDismissed by mutableStateOf(false)
        private set
    private var syncState by mutableStateOf(BackgroundSyncState())
    var backgroundSync: BackgroundSyncState
        get() = syncState
        private set(value) {
            if (value.status != syncState.status) syncNoticeDismissed = false
            syncState = value
        }

    fun dismissSyncNotice() {
        syncNoticeDismissed = true
    }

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
        return startupSyncScheduler.decide(settings, environment, Instant.now().epochSecond, elapsedRealtime()).also {
            when (it) {
                StartupSyncDecision.NoCookie -> requireSignIn()
                StartupSyncDecision.Offline -> showNetworkIssue(environment.connected)
                else -> Unit
            }
        }
    }

    private fun requireSignIn() {
        val expired = backgroundSync.sessions.portal == SessionHealth.Expired
        backgroundSync = backgroundSync.copy(
            status = when {
                expired -> SyncIndicatorStatus.NeedsAuth
                backgroundSync.status.hasNotice -> backgroundSync.status
                else -> SyncIndicatorStatus.Idle
            },
            sessions = CampusSessions(
                portal = if (expired) SessionHealth.Expired else SessionHealth.NotSignedIn,
                academic = SessionHealth.NotSignedIn,
            ),
            sessionCheckedAt = null,
            networkHint = null,
        )
    }

    private fun showNetworkIssue(connected: Boolean) {
        backgroundSync = backgroundSync.copy(
            status = if (backgroundSync.status.hasNotice) backgroundSync.status else SyncIndicatorStatus.Offline,
            networkHint = if (connected) "已启用仅限 Wi-Fi，请连接 Wi-Fi 后重试。" else "当前网络不可用，请检查网络连接后重试。",
        )
    }

    private suspend fun readSyncEnvironment(settings: SyncPreferences): SyncEnvironment? {
        val previous = backgroundSync
        return try {
            withContext(Dispatchers.IO) { SyncEnvironment.read(application) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("Toolkit", "检查教务登录和网络状态失败", error)
            if (canStartBackgroundSync() && backgroundSync === previous && data?.syncPreferences == settings) {
                recordCaptureFailure(listOf("无法检查登录和网络状态，请重新打开应用后重试"))
            }
            null
        }
    }

    suspend fun refreshAcademicNow(): ManualSyncDecision {
        if (!canStartBackgroundSync()) return ManualSyncDecision.Busy
        val settings = data?.syncPreferences ?: return ManualSyncDecision.Busy
        val stateBeforeCheck = backgroundSync
        val environment = readSyncEnvironment(settings) ?: return ManualSyncDecision.CheckFailed
        if (backgroundSync !== stateBeforeCheck || data?.syncPreferences != settings) return ManualSyncDecision.Busy
        val decision = manualSyncDecision(settings, environment, foregroundCaptures, backgroundJob?.isActive == true)
        when (decision) {
            ManualSyncDecision.Start -> startBackgroundSync(CapturePurpose.DataSync)
            ManualSyncDecision.SignIn -> requireSignIn()
            ManualSyncDecision.Offline, ManualSyncDecision.WifiRequired -> showNetworkIssue(environment.connected)
            ManualSyncDecision.Busy, ManualSyncDecision.CheckFailed -> Unit
        }
        return decision
    }

    suspend fun checkBackgroundOnForeground() {
        if (!canStartBackgroundSync()) return
        val settings = data?.syncPreferences ?: return
        if (!settings.autoOnLaunch && !settings.keepSessionAlive) return
        val stateBeforeCheck = backgroundSync
        val environment = readSyncEnvironment(settings) ?: return
        if (!canStartBackgroundSync() || backgroundSync !== stateBeforeCheck || data?.syncPreferences != settings) return
        val purpose = when (planStartupSync(environment)) {
            StartupSyncDecision.DataSync -> CapturePurpose.DataSync
            StartupSyncDecision.SessionKeepAlive -> CapturePurpose.SessionKeepAlive
            else -> return
        }
        startBackgroundSync(purpose)
    }

    private fun startBackgroundSync(purpose: CapturePurpose) {
        val capturing = purpose == CapturePurpose.DataSync
        val previousModules = backgroundSync.modules
        val unresolved = if (!capturing && backgroundSync.status == SyncIndicatorStatus.PartialOrFailed) {
            backgroundSync.issues.filter { message -> CaptureKind.entries.any { message.startsWith("${it.label}：") } }
        } else emptyList()
        backgroundSync = backgroundSync.copy(status = if (capturing) SyncIndicatorStatus.SyncingData else SyncIndicatorStatus.RefreshingSession,
            networkHint = null, issues = unresolved,
            modules = if (capturing) previousModules.map { it.copy(status = SyncStep.Pending, summary = "") } else previousModules)
        val runner = HeadlessCapture(application, purpose, if (capturing) data?.rawPlan?.sourceId else null) { batch, issues, sessions ->
            startOnlineSave(batch, issues, sessions = sessions)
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
                    outcome.sessions.portal == SessionHealth.Expired -> SyncIndicatorStatus.NeedsAuth
                    outcome.batch != null -> backgroundSync.status
                    issues.isNotEmpty() -> SyncIndicatorStatus.PartialOrFailed
                    capturing -> SyncIndicatorStatus.UpToDate
                    else -> SyncIndicatorStatus.Idle
                }
                backgroundSync = backgroundSync.copy(
                    status = status,
                    sessions = outcome.sessions,
                    sessionCheckedAt = now,
                    lastSuccessAt = if (status == SyncIndicatorStatus.UpToDate) now else backgroundSync.lastSuccessAt,
                    modules = if (capturing) backgroundSync.modules else previousModules,
                    issues = issues,
                )
                if (status == SyncIndicatorStatus.UpToDate) viewModelScope.launch {
                    val completed = backgroundSync
                    delay(2_000)
                    if (backgroundSync === completed) backgroundSync = backgroundSync.copy(status = SyncIndicatorStatus.Idle)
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
        val history = ElectricityHistory(application)
        val shouldRun = dormRefreshScheduler.shouldRefresh(
            configured = history.isConfigured,
            policy = history.autoRefreshPolicy,
            lastReadingTime = history.snapshot().latest?.time ?: 0L,
            nowMillis = System.currentTimeMillis(),
            elapsedMillis = elapsedRealtime(),
            inFlight = dormRefreshing,
        )
        if (shouldRun) refreshDormElectricityNow()
    }

    fun refreshDormElectricityNow(onFinished: ((Result<DormQueryResult>) -> Unit)? = null) {
        if (dormRefreshing) return
        dormRefreshing = true
        dormRefreshJob = viewModelScope.launch {
            try {
                val result = refreshDormElectricity(ElectricityHistory(application))
                onFinished?.invoke(result)
            } finally {
                dormRefreshing = false
            }
        }
    }

    fun checkReleaseUpdateOnOpen() {
        val store = ReleaseUpdateStore(application)
        val shouldRun = releaseUpdateScheduler.shouldCheck(
            enabled = store.autoCheckEnabled,
            lastSuccessAt = store.lastCheckedAt,
            lastAttemptAt = store.lastAttemptAt,
            nowMillis = System.currentTimeMillis(),
            elapsedMillis = elapsedRealtime(),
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

    fun startOnlineSave(
        batch: CaptureBatch, issues: List<String>, checkedAt: Long = Instant.now().epochSecond,
        sessions: CampusSessions = CampusSessions(academic = SessionHealth.Valid),
    ) =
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
                recordOnlineResult(summaries, checkedAt, issues, sessions)
            }
        }

    fun recordCaptureFailure(issues: List<String>, sessions: CampusSessions = CampusSessions()) =
        recordOnlineResult(emptyMap(), Instant.now().epochSecond, issues, sessions)

    private fun recordOnlineResult(
        summaries: Map<CaptureKind, String>, checkedAt: Long, issues: List<String>, sessions: CampusSessions,
    ) {
        val attempted = summaries.keys + CaptureKind.entries.filter { kind -> issues.any { it.startsWith("${kind.label}：") } }
        val unresolved = backgroundSync.issues.filter { message ->
            CaptureKind.entries.any { it !in attempted && message.startsWith("${it.label}：") }
        } + issues
        backgroundSync = backgroundSync.copy(
            status = when {
                sessions.portal == SessionHealth.Expired -> SyncIndicatorStatus.NeedsAuth
                unresolved.isNotEmpty() -> SyncIndicatorStatus.PartialOrFailed
                else -> SyncIndicatorStatus.UpToDate
            },
            sessions = sessions,
            sessionCheckedAt = checkedAt,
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
            networkHint = null,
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
