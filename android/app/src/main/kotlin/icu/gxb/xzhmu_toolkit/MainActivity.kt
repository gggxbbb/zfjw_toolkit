package icu.gxb.xzhmu_toolkit

import android.app.Application
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.platform.LocalContext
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ToolkitTheme {
                ToolkitApp()
            }
        }
    }
}

@Composable
internal fun ToolkitTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val palette = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = palette, content = content)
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

internal enum class Destination(val title: String, val icon: ImageVector? = null) {
    Home("首页", Icons.Default.Home),
    Grades("成绩", Icons.AutoMirrored.Filled.List),
    Target("目标分析", Icons.Default.Star),
    Schedule("日程", Icons.Default.DateRange),
    Timetable("课表"),
    Exams("考表"),
    Settings("设置", Icons.Default.Settings),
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
private fun ToolkitApp(model: ToolkitModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: Destination.Home.name
    val data = model.data
    val snackbar = remember { SnackbarHostState() }
    val home = Destination.entries.filter { it.icon != null }
    val open: (Destination) -> Unit = { destination -> nav.navigate(destination.name) { launchSingleTop = true } }
    val back: () -> Unit = { nav.popBackStack() }

    LaunchedEffect(model) {
        model.notifications.collect { snackbar.showSnackbar(it) }
    }
    CompositionLocalProvider(LocalSnackbar provides snackbar, LocalBusy provides model.busy) {
        Surface(Modifier.fillMaxSize()) {
            val layout = if (data != null && home.any { it.name == route }) {
                NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
            } else NavigationSuiteType.None
            NavigationSuiteScaffold(
                layoutType = layout,
                navigationSuiteItems = {
                    for (destination in home) {
                        item(
                            selected = route == destination.name,
                            enabled = !model.busy,
                            onClick = {
                                nav.navigate(destination.name) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    restoreState = true
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(checkNotNull(destination.icon), contentDescription = null) },
                            label = { Text(destination.title) },
                        )
                    }
                },
            ) {
                Box {
                    NavHost(nav, startDestination = Destination.Home.name) {
                        composable(Destination.Home.name) {
                            if (data == null) {
                                Screen("徐医工具箱") { padding ->
                                    LoadState(padding, model.loadError, model::refresh)
                                }
                            } else HomeScreen(data, model, open)
                        }
                        composable(Destination.Grades.name) { data?.let { GradesScreen(it, open) } }
                        composable(Destination.Target.name) { data?.let { TargetScreen(it, open) } }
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
