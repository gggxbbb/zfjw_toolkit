package icu.gxb.xzhmu_toolkit

import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model: ToolkitModel = viewModel()
            ToolkitTheme(dynamicColor = model.data?.dynamicColorEnabled ?: true) {
                ToolkitApp(model)
            }
        }
    }
}

internal class ToolkitModel(application: Application) : AndroidViewModel(application) {
    private val database = ToolkitDatabase.open(application)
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
    var scheduleExamTab by mutableStateOf(false)
    var academicTargetTab by mutableStateOf(false)
    var backgroundSync by mutableStateOf(BackgroundSyncState())
        private set
    private val startupSyncScheduler = StartupSyncScheduler()

    fun planStartupSync(): StartupSyncDecision {
        val settings = data?.syncPreferences ?: return StartupSyncDecision.NothingDue
        val environment = SyncEnvironment.read(getApplication())
        return startupSyncScheduler.decide(settings, environment, Instant.now().epochSecond, SystemClock.elapsedRealtime()).also {
            backgroundSync = when (it) {
                StartupSyncDecision.NoCookie -> backgroundSync.copy(status = SyncIndicatorStatus.Idle, session = SessionHealth.NotSignedIn)
                StartupSyncDecision.Offline -> backgroundSync.copy(status = SyncIndicatorStatus.Offline)
                else -> backgroundSync
            }
        }
    }

    init {
        refresh()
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
                val next = withContext(Dispatchers.IO) { operation() }
                onSuccess(next)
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
        database.close()
    }
}

internal enum class Destination(val title: String, val icon: ImageVector? = null, val selectedIcon: ImageVector? = null) {
    Home("首页", Icons.Outlined.Home, Icons.Rounded.Home),
    Schedule("日程", Icons.Outlined.CalendarMonth, Icons.Rounded.DateRange),
    Academic("学业", Icons.Outlined.School, Icons.Rounded.School),
    Settings("设置", Icons.Outlined.Settings, Icons.Rounded.Settings),
    Timetable("课表"),
    Exams("考表"),
    ManageGrades("数据管理"),
    ManagePlan("数据管理"),
    Backup("数据与备份"),
    CaptureGrades("成绩采集"),
    CapturePlan("采集教学计划"),
    CaptureTimetable("采集课表"),
    CaptureExams("同步考表"),
    Sync("同步教务数据"),
}

internal val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("缺少消息提示组件") }
internal val LocalBusy = staticCompositionLocalOf { false }

@Composable
private fun ToolkitApp(model: ToolkitModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: Destination.Home.name
    val data = model.data
    val snackbar = remember { SnackbarHostState() }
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
    val open: (Destination) -> Unit = { destination -> nav.navigate(destination.name) { launchSingleTop = true } }
    val openFromHome: (Destination) -> Unit = { destination ->
        when (destination) {
            Destination.Timetable, Destination.Exams -> {
                model.scheduleExamTab = destination == Destination.Exams
                openTab(Destination.Schedule)
            }
            Destination.Academic -> {
                model.academicTargetTab = false
                openTab(Destination.Academic)
            }
            else -> open(destination)
        }
    }
    val back: () -> Unit = { nav.popBackStack() }

    LaunchedEffect(model) {
        model.notifications.collect { snackbar.showSnackbar(it) }
    }
    CompositionLocalProvider(LocalSnackbar provides snackbar, LocalBusy provides model.busy) {
        Surface(Modifier.fillMaxSize()) {
            val layout = if (data != null && route in tabRoutes) {
                NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
            } else NavigationSuiteType.None
            NavigationSuiteScaffold(
                layoutType = layout,
                navigationSuiteItems = {
                    for (destination in tabs) {
                        val selected = route == destination.name
                        item(
                            selected = selected,
                            enabled = !model.busy,
                            onClick = { openTab(destination) },
                            icon = { Icon(checkNotNull(if (selected) destination.selectedIcon else destination.icon), contentDescription = null) },
                            label = { Text(destination.title) },
                        )
                    }
                },
            ) {
                Box {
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
                                ToolkitScreen("徐医工具箱") { padding ->
                                    LoadState(padding, model.loadError, model::refresh)
                                }
                            } else HomeScreen(data, model, openFromHome)
                        }
                        composable(Destination.Academic.name) { data?.let { AcademicScreen(it, model, open) } }
                        composable(Destination.Schedule.name) { data?.let { ScheduleScreen(it, model, open) } }
                        composable(Destination.Timetable.name) { data?.let { TimetableScreen(it, model, open, back) } }
                        composable(Destination.Exams.name) { data?.let { ExamsScreen(it, open, back) } }
                        composable(Destination.Settings.name) { data?.let { SettingsScreen(it, model, open) } }
                        composable(Destination.ManageGrades.name) { data?.let { ManagementScreen(it, model, false, back) } }
                        composable(Destination.ManagePlan.name) { data?.let { ManagementScreen(it, model, true, back) } }
                        composable(Destination.Backup.name) { data?.let { BackupScreen(it, model, back) } }
                        composable(Destination.CaptureGrades.name) { CaptureScreen(CaptureKind.Grades, model, back) }
                        composable(Destination.CapturePlan.name) { CaptureScreen(CaptureKind.Plan, model, back) }
                        composable(Destination.CaptureTimetable.name) { CaptureScreen(CaptureKind.Timetable, model, back) }
                        composable(Destination.CaptureExams.name) { CaptureScreen(CaptureKind.Exams, model, back) }
                        composable(Destination.Sync.name) { CaptureScreen(null, model, back) }
                    }
                    BackHandler(enabled = model.busy) {}
                }
            }
        }
    }
}
