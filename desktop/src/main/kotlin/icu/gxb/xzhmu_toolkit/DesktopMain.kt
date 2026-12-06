package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import java.awt.Desktop
import java.awt.Frame
import java.net.URI
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger
import javax.swing.JOptionPane

internal typealias ToolkitApplication = StorageContext
internal open class PlatformViewModel(application: ToolkitApplication) : ViewModel()
internal val supportsDynamicColor = false
internal fun elapsedMillis() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
internal fun logWarning(tag: String, message: String, error: Exception) = Logger.getLogger(tag).log(Level.WARNING, message, error)
internal fun platformPalette(dynamicColor: Boolean, dark: Boolean) = if (dark) XzhmuDarkColorScheme else XzhmuLightColorScheme
internal val LocalDesktopFrame = staticCompositionLocalOf<Frame> { error("缺少应用窗口") }
private val LocalBackActions = staticCompositionLocalOf<MutableList<() -> Unit>> { error("缺少导航") }

@Composable
internal fun ToolkitAppIcon(modifier: Modifier) = Image(painterResource("ic_launcher_foreground.png"), null, modifier)

@Composable
internal fun ToolkitBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val actions = LocalBackActions.current
    val latest by rememberUpdatedState(onBack)
    DisposableEffect(enabled, actions) {
        val action = { latest() }
        if (enabled) actions.add(action)
        onDispose { actions.remove(action) }
    }
}

internal fun openProjectLink(context: StorageContext, model: ToolkitModel, url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }.onFailure { model.message(it.localizedMessage ?: "打开链接失败") }
}

@Composable
internal fun rememberProjectLinkOpener(model: ToolkitModel): (String) -> Unit {
    val context = LocalStorageContext.current
    return { openProjectLink(context, model, it) }
}

fun main() {
    val directory = System.getProperty("xzhmu.dataDir")?.let(Path::of)
        ?: Path.of(checkNotNull(System.getenv("LOCALAPPDATA")), "XzhmuToolkit")
    val context = StorageContext(directory)
    System.setProperty("org.eclipse.swt.browser.EdgeDataDir", directory.resolve("WebView2").toString())
    FileChannel.open(directory.resolve("application.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
        val lock = channel.tryLock()
        if (lock == null) {
            JOptionPane.showMessageDialog(null, "徐医工具箱已在运行")
            return
        }
        lock.use { runDesktop(context) }
    }
}

private fun runDesktop(context: StorageContext) = application {
    val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
    val actions = remember { mutableListOf<() -> Unit>() }
    val state = rememberWindowState(width = 1080.dp, height = 780.dp)
    val navigator = remember { java.util.concurrent.atomic.AtomicReference<androidx.navigation.NavHostController>() }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    Window(onCloseRequest = ::exitApplication, title = "徐医工具箱", state = state,
        icon = painterResource("ic_launcher_foreground.png"), onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && (event.key == Key.Escape || event.isAltPressed && event.key == Key.DirectionLeft)) {
                val action = actions.lastOrNull()
                val nav = navigator.get()
                if (action == null) nav?.previousBackStackEntry != null && nav.popBackStack() else { action(); true }
            } else false
        }) {
        SideEffect { window.minimumSize = java.awt.Dimension(380, 380) }
        CompositionLocalProvider(LocalStorageContext provides context, LocalDesktopFrame provides window,
            LocalBackActions provides actions, LocalViewModelStoreOwner provides owner) {
            val nav = rememberNavController()
            SideEffect { navigator.set(nav) }
            val model = viewModel { ToolkitModel(context) }
            val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
            val loaded = model.data != null
            LaunchedEffect(focused, loaded) {
                if (focused && loaded) {
                    model.checkBackgroundOnForeground()
                    model.refreshDormElectricityOnOpen()
                    model.checkReleaseUpdateOnOpen()
                }
            }
            ToolkitTheme { ToolkitApp(model, nav) }
        }
    }
}
