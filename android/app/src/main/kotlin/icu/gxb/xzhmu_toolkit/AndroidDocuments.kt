package icu.gxb.xzhmu_toolkit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import android.content.ContentResolver
import android.net.Uri
import org.apache.commons.io.input.BoundedInputStream
import java.nio.ByteBuffer

@Composable
internal fun documentStorage() = LocalContext.current.contentResolver

@Composable
internal fun rememberDocumentOpen(select: (Uri?) -> Unit) =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), select)

@Composable
internal fun rememberDocumentSave(mime: String, select: (Uri?) -> Unit) =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime), select)

internal fun ContentResolver.readDocument(uri: Uri, limit: Int): String =
    checkNotNull(openInputStream(uri)) { "无法打开所选文件" }.use { input ->
        val bytes = BoundedInputStream.builder().setInputStream(input).setMaxCount(limit.toLong() + 1)
            .setPropagateClose(false).get().use { it.readBytes() }
        require(bytes.size <= limit) { "文件超过 ${limit / (1024 * 1024)} MB" }
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    }

internal fun ContentResolver.writeDocument(uri: Uri, bytes: ByteArray) {
    checkNotNull(openOutputStream(uri, "wt")) { "无法打开保存位置" }.use { it.write(bytes) }
}
