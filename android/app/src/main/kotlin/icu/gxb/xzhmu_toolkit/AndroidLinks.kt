package icu.gxb.xzhmu_toolkit

import android.content.Context
import android.content.Intent
import android.net.Uri

internal fun openProjectLink(context: Context, model: ToolkitModel, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: android.content.ActivityNotFoundException) {
        model.message("请安装浏览器后打开链接")
    }
}
