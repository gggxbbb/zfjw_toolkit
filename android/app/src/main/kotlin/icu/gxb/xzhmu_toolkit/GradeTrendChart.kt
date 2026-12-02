package icu.gxb.xzhmu_toolkit

import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.common.insets
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.decoration.HorizontalLine
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.core.cartesian.marker.LineCartesianLayerMarkerTarget
import com.patrykandpatrick.vico.core.common.data.ExtraStore
import com.patrykandpatrick.vico.core.common.shader.ShaderProvider
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import kotlin.math.ceil
import kotlin.math.floor

private val academicYear = Regex("(\\d{4}).*第([12一二])学期")
private val semesterLabels = ExtraStore.Key<List<String>>()

internal fun shortSemester(label: String): String {
    val (year, term) = academicYear.find(label)?.destructured ?: return label
    return when (term) {
        "1", "一" -> "${year.takeLast(2)}秋"
        else -> "${(year.toInt() + 1).toString().takeLast(2)}春"
    }
}

@Composable
internal fun SemesterChart(points: List<Pair<String, Double>>, target: Double) {
    var showValues by rememberSaveable { mutableStateOf(false) }
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(points) {
        producer.runTransaction {
            lineSeries { series(y = points.map { it.second }) }
            extras { it[semesterLabels] = points.map { (label, _) -> shortSemester(label).ifBlank { "未标注学期" } } }
        }
    }
    val scheme = MaterialTheme.colorScheme
    val color = scheme.primary
    val referenceColor = Meaning.Info.colors().accent
    val axisLabel = rememberTextComponent(color = scheme.onSurfaceVariant, textSize = 11.sp)
    val point = rememberShapeComponent(fill(color), CorneredShape.Pill, strokeFill = fill(scheme.surface), strokeThickness = 1.dp)
    val markerIndicator = rememberShapeComponent(fill(color), CorneredShape.Pill, strokeFill = fill(scheme.surface), strokeThickness = 2.dp)
    val markerGuideline = rememberLineComponent(fill(color.copy(alpha = 0.45f)), thickness = 1.5.dp)
    val gridline = rememberLineComponent(fill(scheme.outlineVariant.copy(alpha = 0.35f)), thickness = 1.dp)
    val line = rememberLineComponent(fill(referenceColor), thickness = 1.dp)
    val decorations = remember(target, line) { listOf(HorizontalLine({ target }, line)) }
    val (range, tickCount) = remember(points, target) {
        val maxY = ceil(maxOf(5.0, target, points.maxOf { it.second }))
        val rawMin = minOf(target, points.minOf { it.second })
        val step = if (rawMin >= 2.5) 0.5 else 1.0
        val minY = if (rawMin >= 1.5) (floor((rawMin - step) / step) * step).coerceIn(0.0, maxY - step * 2) else 0.0
        val count = ((maxY - minY) / step).toInt() + 1
        CartesianLayerRangeProvider.fixed(minY = minY, maxY = maxY) to count
    }
    val yTicks = remember(tickCount) { VerticalAxis.ItemPlacer.count({ tickCount }) }
    val gradient = remember(color) {
        LineCartesianLayer.AreaFill.single(fill(ShaderProvider.verticalGradient(color.copy(alpha = 0.28f).toArgb(), Color.Transparent.toArgb())))
    }
    val markerLabel = rememberTextComponent(
        color = scheme.inverseOnSurface,
        textSize = 12.sp,
        typeface = Typeface.DEFAULT_BOLD,
        background = rememberShapeComponent(fill(scheme.inverseSurface), CorneredShape.Pill),
        padding = insets(horizontal = 10.dp, vertical = 5.dp),
        margins = insets(bottom = 6.dp),
    )
    val markerFormatter = remember {
        DefaultCartesianMarker.ValueFormatter { context, targets ->
            val entry = targets.filterIsInstance<LineCartesianLayerMarkerTarget>()
                .firstOrNull()?.points?.firstOrNull()?.entry ?: return@ValueFormatter ""
            val term = context.model.extraStore[semesterLabels].getOrNull(entry.x.toInt()).orEmpty()
            if (term.isNotBlank()) "$term · GPA ${display(entry.y)}" else "GPA ${display(entry.y)}"
        }
    }
    ProvideVicoTheme(rememberM3VicoTheme()) {
        val series = LineCartesianLayer.rememberLine(
            fill = LineCartesianLayer.LineFill.single(fill(color)), areaFill = gradient,
            pointProvider = LineCartesianLayer.PointProvider.single(LineCartesianLayer.Point(point, 7f)),
            pointConnector = LineCartesianLayer.PointConnector.cubic(),
        )
        CartesianChartHost(
            rememberCartesianChart(
                rememberLineCartesianLayer(LineCartesianLayer.LineProvider.series(series), pointSpacing = 42.dp, rangeProvider = range),
                startAxis = VerticalAxis.rememberStart(label = axisLabel, guideline = gridline, itemPlacer = yTicks),
                bottomAxis = HorizontalAxis.rememberBottom(label = axisLabel, guideline = null, valueFormatter = { context, value, _ ->
                    context.model.extraStore[semesterLabels].getOrNull(value.toInt()).orEmpty()
                }),
                marker = rememberDefaultCartesianMarker(
                    label = markerLabel,
                    valueFormatter = markerFormatter,
                    indicator = { markerIndicator },
                    indicatorSize = 10.dp,
                    guideline = markerGuideline,
                ),
                decorations = decorations,
            ),
            producer,
            Modifier.fillMaxWidth().height(190.dp).semantics {
                contentDescription = "按学期排列的 GPA 趋势图，目标 ${display(target)}"
                onClick(label = "查看各学期 GPA") { showValues = true; true }
            },
            scrollState = rememberVicoScrollState(scrollEnabled = points.size > 6),
        )
    }
    if (showValues) {
        ToolkitBottomSheet("各学期 GPA", dismiss = { showValues = false }) {
            for ((semester, gpa) in points) {
                Text("${semester.ifBlank { "未标注学期" }}，GPA ${display(gpa)}", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
