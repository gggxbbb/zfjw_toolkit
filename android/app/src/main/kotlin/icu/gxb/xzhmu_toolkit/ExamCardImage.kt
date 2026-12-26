package icu.gxb.xzhmu_toolkit

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import java.io.File

internal data class ExamCardEntry(val name: String, val date: String, val time: String, val place: String) {
    companion object {
        fun from(exam: Exam, seat: String?): ExamCardEntry {
            val location = exam.location.ifBlank { "考场待定" }
            val seatLabel = seat?.trim()?.takeIf { it.isNotEmpty() }?.let { " · 座位 $it" }.orEmpty()
            return ExamCardEntry(exam.name, exam.start?.toLocalDate()?.dayTitle.orEmpty(), exam.timeRange,
                location + seatLabel)
        }
    }
}

internal const val examsPerImage = 6

private fun cardText(text: String, size: Float, color: Int, width: Int, bold: Boolean = false): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setIncludePad(false)
        .setLineSpacing(3f, 1f)
        .build()
}

private fun Canvas.drawLabel(text: StaticLayout, x: Float, y: Float) {
    withSave {
        translate(x, y)
        text.draw(this)
    }
}

internal fun renderExamCard(term: String, entries: List<ExamCardEntry>, colors: ColorScheme, page: Int, pages: Int): Bitmap {
    require(entries.size in 1..examsPerImage && page in 1..pages)
    val ink = colors.onSurface.toArgb()
    val accent = colors.primary.toArgb()
    val subtle = colors.onSurfaceVariant.toArgb()
    val title = cardText("考试安排", 66f, colors.onPrimary.toArgb(), 660, bold = true)
    val school = cardText("徐州医科大学", 32f, colors.onPrimary.toArgb(), 290)
    val semester = cardText(term, 34f, colors.onPrimary.toArgb(), 930)
    val header = 118 + title.height + semester.height
    val rows = entries.map { row ->
        listOf(
            cardText(listOf(row.date, row.time).filter(String::isNotBlank).joinToString("     "), 36f, accent, 866, bold = true),
            cardText(row.name, 47f, ink, 866, bold = true),
            cardText(row.place, 35f, subtle, 866),
        )
    }
    val heights = rows.map { row -> row.sumOf { it.height } + 108 }
    val height = header + heights.sum() + 22 * rows.size + 116
    require(height <= 4096) { "卡片文字过长，请减少本次选择的场次" }
    val bitmap = createBitmap(1080, height)
    val canvas = Canvas(bitmap)
    canvas.drawColor(colors.surfaceContainer.toArgb())
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    fill.color = accent
    canvas.drawRect(0f, 0f, 1080f, header.toFloat(), fill)
    canvas.drawLabel(title, 64f, 44f)
    canvas.drawLabel(school, 816f, 68f)
    canvas.drawLabel(semester, 64f, 64f + title.height)
    var top = header.toFloat()
    for ((index, row) in rows.withIndex()) {
        top += 22f
        val bottom = top + heights[index]
        fill.color = colors.surface.toArgb()
        canvas.drawRoundRect(40f, top, 1040f, bottom, 36f, 36f, fill)
        fill.color = accent
        canvas.drawRoundRect(80f, top + 38f, 90f, bottom - 38f, 5f, 5f, fill)
        var y = top + 36f
        for (line in row) {
            canvas.drawLabel(line, 124f, y)
            y += line.height + 18f
        }
        top = bottom
    }
    canvas.drawLabel(cardText("徐医工具箱    ·    以教务系统最新安排为准", 28f, subtle, 820), 64f, top + 36f)
    if (pages > 1) canvas.drawLabel(cardText("$page / $pages", 28f, subtle, 150), 916f, top + 36f)
    return bitmap
}

internal fun cacheExamCard(context: Context, bitmap: Bitmap): File {
    val folder = File(context.cacheDir, "exam-cards")
    check(folder.isDirectory || folder.mkdirs()) { "无法创建卡片目录" }
    val expired = System.currentTimeMillis() - 86_400_000L
    folder.listFiles()?.filter { it.lastModified() < expired }?.forEach { it.delete() }
    val target = File.createTempFile("exam-", ".png", folder)
    target.outputStream().use { output ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "无法生成考试卡片" }
    }
    return target
}

internal fun examCardIntent(context: Context, file: File): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.examcards", file)
    return Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, "考试安排", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
