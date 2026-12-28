package icu.gxb.xzhmu_toolkit

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.runtime.key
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
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.savedstate.read
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.time.LocalDate

internal enum class Destination(val title: String, val icon: ImageVector? = null, val selectedIcon: ImageVector? = null) {
    Home("首页", Icons.Outlined.Home, Icons.Rounded.Home),
    Standby("墨水屏待机"),
    Timetable("课表", Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    Grades("成绩", Icons.Outlined.School, Icons.Rounded.School),
    Settings("设置"),
    Exams("考表"),
    CourseProgress("课程进度"),
    Visits("见习日程"),
    CompareWeeks("两周课表对比"),
    CreditAudit("毕业学分核对"),
    AwaitedGrades("待出分列表"),
    FinalScore("期末成绩反推"),
    ManageGrades("成绩管理"),
    ManagePlan("教学计划管理"),
    Backup("数据与备份"),
    CaptureGrades("成绩采集"),
    CapturePlan("采集教学计划"),
    CaptureTimetable("采集课表"),
    CaptureExams("同步考表"),
    Sync("同步教务数据"),
    SyncProgress("同步进度"),
    ModuleSync("按模块定时同步"),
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
        if (nav.currentDestination?.route == destination.name) return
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
    LaunchedEffect(model.noticeAction, data != null) {
        if (data == null) return@LaunchedEffect
        when (model.noticeAction) {
            NoticeAction.Course -> {
                val today = LocalDate.now(campusZone)
                val term = data.terms.homeTermAt(today)
                model.selectTimetableWeek(term?.id, term?.weekAt(today))
                open(Destination.Timetable)
            }
            NoticeAction.Updates -> open(Destination.Home)
            NoticeAction.SignIn -> open(Destination.SyncLogin)
            null -> return@LaunchedEffect
        }
        model.noticeAction = null
    }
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
                val selectedTab = tabs.firstOrNull { it.name == route }
                val root = data != null && selectedTab != null
                val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val showPill = root && !useRail && !keyboardVisible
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
                                val selected = selectedTab == destination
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
                            if (targetState.destination.route == Destination.Standby.name) EnterTransition.None
                            else if (targetState.destination.route in tabRoutes) fadeIn(tween(180))
                            else fadeIn(tween(200)) + slideInHorizontally(tween(200)) { it / 10 }
                        },
                        exitTransition = {
                            if (targetState.destination.route == Destination.Standby.name ||
                                initialState.destination.route == Destination.Standby.name) ExitTransition.None
                            else fadeOut(tween(150))
                        },
                        popEnterTransition = {
                            if (initialState.destination.route == Destination.Standby.name) EnterTransition.None
                            else fadeIn(tween(180))
                        },
                        popExitTransition = {
                            if (initialState.destination.route == Destination.Standby.name) ExitTransition.None
                            else if (initialState.destination.route in tabRoutes) fadeOut(tween(150))
                            else fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 10 }
                        },
                    ) {
                        composable(Destination.Home.name) {
                            if (data == null) {
                                val today = LocalDate.now(campusZone)
                                ToolkitScreen(homeDateTitle(today), titleContent = { HomeDateHeading(today, null) }) { padding ->
                                    LoadState(padding, model.loadError, model::refresh)
                                }
                            } else renderRoot { HomeScreen(data, model, showSync, open) }
                        }
                        composable(Destination.Standby.name) {
                            if (data != null) StandbyScreen(data, model.store, back)
                            else ToolkitScreen(Destination.Standby.title, back) { LoadState(it, model.loadError, model::refresh) }
                        }
                        composable(Destination.Grades.name) { data?.let { renderRoot { AcademicScreen(it, model, open, showHiddenGrades) } } }
                        composable(Destination.CreditAudit.name) { data?.let { CreditAuditScreen(it, model, open, back) } }
                        composable(Destination.AwaitedGrades.name) { data?.let { AwaitedGradesScreen(it, model, open, back) } }
                        composable(Destination.FinalScore.name) { FinalScoreScreen(back) }
                        composable(Destination.Timetable.name) {
                            data?.let {
                                renderRoot {
                                    key(model.timetableRequest) {
                                        TimetableScreen(it, model, open) { termId ->
                                            nav.navigate("${Destination.CourseProgress.name}/${Uri.encode(termId)}") {
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        composable(
                            "${Destination.CourseProgress.name}/{termId}",
                            arguments = listOf(navArgument("termId") { type = NavType.StringType }),
                        ) { item ->
                            val termId = checkNotNull(item.arguments?.read { getString("termId") })
                            CourseProgressScreen(data, termId, model, back) { week ->
                                model.selectTimetableWeek(termId, week)
                                back()
                            }
                        }
                        composable(Destination.Visits.name) { data?.let { ScheduleTool(it, model, true, back) } }
                        composable(Destination.CompareWeeks.name) { data?.let { ScheduleTool(it, model, false, back) } }
                        composable(Destination.Exams.name) { data?.let { ExamsScreen(it, model, open, back) } }
                        composable(Destination.Settings.name) { data?.let { SettingsScreen(it, model, open, back) } }
                        composable("${Destination.ManageGrades.name}?hidden={hidden}", arguments = listOf(navArgument("hidden") {
                            type = NavType.BoolType
                            defaultValue = false
                        })) { item ->
                            data?.let { ManagementScreen(it, model, false, back, initiallyHidden = item.arguments?.read { getBoolean("hidden") } == true) }
                        }
                        composable(Destination.ManagePlan.name) { data?.let { ManagementScreen(it, model, true, back) } }
                        composable(Destination.Backup.name) { data?.let { BackupScreen(it, model, back) } }
                        composable(Destination.CaptureGrades.name) { CaptureScreen(CaptureKind.Grades, model, back) }
                        composable(Destination.CapturePlan.name) { CaptureScreen(CaptureKind.Plan, model, back) }
                        composable(Destination.CaptureTimetable.name) { CaptureScreen(CaptureKind.Timetable, model, back) }
                        composable(Destination.CaptureExams.name) { CaptureScreen(CaptureKind.Exams, model, back) }
                        composable(Destination.Sync.name) { CaptureScreen(null, model, back) }
                        composable(Destination.SyncProgress.name) { SyncStatusView(model, fullScreen = true, dismiss = back, open = open) }
                        composable(Destination.ModuleSync.name) { data?.let { ModuleSyncScreen(it, model, open, back) } }
                        composable(Destination.SyncLogin.name) { CaptureScreen(null, model, back, startWithPortal = true) }
                        composable(Destination.DormElectricity.name) {
                            DormElectricitySettingsScreen(model.dormRefreshing, model::refreshDormElectricityNow, back)
                        }
                    }
                    }
                }
                if (route != Destination.Standby.name) AnimatedVisibility(
                    visible = showPill,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp),
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
                ) {
                    FloatingNavPill(tabs, selectedTab, enabled = showPill && !model.busy, onSelect = ::openTab)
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
