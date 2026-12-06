package icu.gxb.xzhmu_toolkit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SemesterChart(points: List<Pair<String, Double>>, target: Double) {
    var detail by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val ceiling = maxOf(5.0, points.maxOf { it.second }, target)
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "查看各学期 GPA") { detail = true }) {
        Canvas(Modifier.fillMaxWidth().height(150.dp).padding(8.dp).semantics {
            contentDescription = "学期 GPA 趋势，目标 ${display(target)}"
        }) {
            fun position(index: Int, value: Double) = Offset(
                if (points.size == 1) size.width / 2 else size.width * index / (points.size - 1),
                size.height * (1 - value / ceiling).toFloat())
            val y = position(0, target).y
            drawLine(colors.tertiary, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            val coordinates = points.mapIndexed { index, point -> position(index, point.second) }
            coordinates.zipWithNext().forEach { (a, b) -> drawLine(colors.primary, a, b, 2.dp.toPx()) }
            coordinates.forEach { drawCircle(colors.primary, 4.dp.toPx(), it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(points.first().first, style = MaterialTheme.typography.labelSmall)
            if (points.size > 1) Text(points.last().first, style = MaterialTheme.typography.labelSmall)
        }
    }
    if (detail) ToolkitBottomSheet("各学期 GPA", { detail = false }) {
        points.forEach { (term, value) -> DetailValue(term, display(value)) }
    }
}
