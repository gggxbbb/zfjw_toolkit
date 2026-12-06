package icu.gxb.xzhmu_toolkit

import androidx.compose.runtime.Composable
import java.awt.FileDialog
import java.awt.Frame
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path

internal object DesktopDocuments {
    fun readDocument(path: Path, limit: Int): String {
        val bytes = Files.newInputStream(path).use { it.readNBytes(limit + 1) }
        require(bytes.size <= limit) { "文件超过 ${limit / (1024 * 1024)} MB" }
        return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    }
    fun writeDocument(path: Path, bytes: ByteArray) = writeFileAtomically(path, bytes)
}

internal fun documentStorage() = DesktopDocuments
internal class DocumentLauncher<T>(val launch: (T) -> Unit)

private fun chooseDocument(owner: Frame?, save: Boolean, name: String?): Path? {
    val dialog = FileDialog(owner, if (save) "保存文件" else "打开文件", if (save) FileDialog.SAVE else FileDialog.LOAD)
    try {
        dialog.file = name
        dialog.isVisible = true
        return dialog.files.firstOrNull()?.toPath()
    } finally {
        dialog.dispose()
    }
}

@Composable
internal fun rememberDocumentOpen(select: (Path?) -> Unit): DocumentLauncher<Array<String>> {
    val owner = LocalDesktopFrame.current
    return DocumentLauncher { select(chooseDocument(owner, false, null)) }
}

@Composable
internal fun rememberDocumentSave(mime: String, select: (Path?) -> Unit): DocumentLauncher<String> {
    val owner = LocalDesktopFrame.current
    return DocumentLauncher { name -> select(chooseDocument(owner, true, name)) }
}
