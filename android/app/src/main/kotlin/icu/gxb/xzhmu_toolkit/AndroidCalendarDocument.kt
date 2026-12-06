package icu.gxb.xzhmu_toolkit

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal fun ToolkitModel.saveCalendarDocument(file: File, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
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
