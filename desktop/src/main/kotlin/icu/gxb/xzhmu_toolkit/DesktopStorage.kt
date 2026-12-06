package icu.gxb.xzhmu_toolkit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.room.Room
import androidx.room.Transactor.SQLiteTransactionType
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

internal class StorageContext(val directory: Path) {
    private val stores = ConcurrentHashMap<String, DesktopPreferences>()
    init { Files.createDirectories(directory) }
    fun preferences(name: String): DesktopPreferences =
        stores.computeIfAbsent(name) { DesktopPreferences(directory.resolve("$name.json")) }
}

internal val LocalStorageContext = staticCompositionLocalOf<StorageContext> { error("缺少应用数据目录") }

internal fun writeFileAtomically(path: Path, bytes: ByteArray) {
    val temporary = Files.createTempFile(path.toAbsolutePath().parent, ".xzhmu-", ".part")
    try {
        Files.write(temporary, bytes)
        Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(temporary)
    }
}

internal class DesktopPreferences(private val file: Path) {
    private var values = if (Files.exists(file)) JSONObject(Files.readString(file)) else JSONObject()
    val revision = MutableStateFlow(0)
    @Synchronized fun getString(key: String, default: String?): String? = if (values.has(key)) values.getString(key) else default
    @Synchronized fun getLong(key: String, default: Long): Long = values.optLong(key, default)
    @Synchronized fun getBoolean(key: String, default: Boolean): Boolean = values.optBoolean(key, default)
    fun edit() = Editor()

    inner class Editor {
        private val changes = mutableMapOf<String, Any?>()
        private var clearFirst = false
        fun putString(key: String, value: String?) = apply { changes[key] = value }
        fun putLong(key: String, value: Long) = apply { changes[key] = value }
        fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        fun remove(key: String) = apply { changes[key] = null }
        fun clear() = apply { clearFirst = true }
        fun apply() = synchronized(this@DesktopPreferences) {
            val updated = if (clearFirst) JSONObject() else JSONObject(values.toString())
            for ((key, value) in changes) updated.put(key, value)
            writeFileAtomically(file, updated.toString().toByteArray())
            values = updated
            revision.update { it + 1 }
        }
    }
}

@Composable
internal fun preferenceRevision(storage: DesktopPreferences) = storage.revision.collectAsState().value

internal fun ToolkitDatabase.Companion.open(context: StorageContext): ToolkitDatabase =
    Room.databaseBuilder<ToolkitDatabase>(context.directory.resolve("xzhmu-toolkit.db").toString())
        .setDriver(BundledSQLiteDriver()).build()

internal suspend fun <T> ToolkitDatabase.withTransaction(block: suspend () -> T): T =
    useWriterConnection { connection -> connection.withTransaction(SQLiteTransactionType.IMMEDIATE) { block() } }

internal object BuildConfig {
    private val version = Properties().apply {
        checkNotNull(BuildConfig::class.java.getResourceAsStream("/version.properties")).use(::load)
    }
    val VERSION_NAME: String = version.getProperty("versionName")
    val GIT_COMMIT: String = version.getProperty("gitCommit")
    const val BUILD_TIME_UTC = ""
}
