package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.room.Room
import androidx.room.withTransaction as roomTransaction

internal val supportsDynamicColor get() = Build.VERSION.SDK_INT >= 31
@Composable
internal fun ToolkitAppIcon(modifier: androidx.compose.ui.Modifier) = androidx.compose.foundation.Image(
    androidx.compose.ui.res.painterResource(R.mipmap.ic_launcher_foreground), contentDescription = null, modifier = modifier)

internal typealias ToolkitApplication = android.app.Application
internal typealias PlatformViewModel = androidx.lifecycle.AndroidViewModel
internal fun elapsedMillis() = android.os.SystemClock.elapsedRealtime()
internal fun logWarning(tag: String, message: String, error: Exception) { android.util.Log.w(tag, message, error) }
internal typealias StorageContext = Context
internal val LocalStorageContext = LocalContext
internal fun StorageContext.preferences(name: String): SharedPreferences = getSharedPreferences(name, Context.MODE_PRIVATE)

@Composable
internal fun preferenceRevision(storage: SharedPreferences): Int {
    var revision by remember(storage) { mutableIntStateOf(0) }
    DisposableEffect(storage) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        storage.registerOnSharedPreferenceChangeListener(listener)
        onDispose { storage.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return revision
}

internal fun SyncEnvironment.Companion.read(context: Context, checkWifi: Boolean = true): SyncEnvironment {
    val cookies = CookieManager.getInstance()
    val hasCookie = listOf(portalUrl, "https://$academicHost/", "https://$authHost/authserver/", "https://xzhmu.edu.cn/")
        .any { !cookies.getCookie(it).isNullOrBlank() }
    val network = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
    val capabilities = network.activeNetwork?.let(network::getNetworkCapabilities)
    return SyncEnvironment(hasCookie, capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
        checkWifi && capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
}

internal fun ToolkitDatabase.Companion.open(context: Context): ToolkitDatabase =
    Room.databaseBuilder(context.applicationContext, ToolkitDatabase::class.java, "xzhmu-toolkit.db").build()

internal suspend fun <T> ToolkitDatabase.withTransaction(block: suspend () -> T): T = roomTransaction(block)

@Composable
internal fun platformPalette(dynamicColor: Boolean, dark: Boolean) = when {
    Build.VERSION.SDK_INT >= 31 && dynamicColor && dark -> dynamicDarkColorScheme(LocalContext.current)
    Build.VERSION.SDK_INT >= 31 && dynamicColor -> dynamicLightColorScheme(LocalContext.current)
    dark -> XzhmuDarkColorScheme
    else -> XzhmuLightColorScheme
}

@Composable
internal fun ToolkitBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

@Composable
internal fun rememberProjectLinkOpener(model: ToolkitModel): (String) -> Unit {
    val context = LocalContext.current
    return { url -> openProjectLink(context, model, url) }
}
