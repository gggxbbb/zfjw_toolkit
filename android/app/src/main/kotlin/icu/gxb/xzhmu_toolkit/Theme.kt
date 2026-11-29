package icu.gxb.xzhmu_toolkit

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal val XzhmuLightColorScheme = lightColorScheme(
    primary = Color(0xFF1A45B5), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE1FF), onPrimaryContainer = Color(0xFF00174D),
    secondary = Color(0xFF4E5B78), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E1FB), onSecondaryContainer = Color(0xFF121E37),
    tertiary = Color(0xFF006B5E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9DF2E3), onTertiaryContainer = Color(0xFF00201B),
    background = Color(0xFFF7F9FC), surface = Color(0xFFF7F9FC),
    onBackground = Color(0xFF181C24), onSurface = Color(0xFF181C24),
    onSurfaceVariant = Color(0xFF4A5263),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF1F4FA),
    surfaceContainer = Color(0xFFE9EEF6), surfaceContainerHigh = Color(0xFFE1E7F0),
    outlineVariant = Color(0xFFDCE2EE), outline = Color(0xFF747C8F),
    surfaceContainerHighest = Color(0xFFDCE2EE), surfaceVariant = Color(0xFFE0E5F0),
    surfaceDim = Color(0xFFD7DEE9), surfaceBright = Color(0xFFF7F9FC),
    inverseSurface = Color(0xFF2D3442), inverseOnSurface = Color(0xFFEEF0F7), inversePrimary = Color(0xFFB5C4FF),
)

internal val XzhmuDarkColorScheme = darkColorScheme(
    primary = Color(0xFFB5C4FF), onPrimary = Color(0xFF00267D),
    primaryContainer = Color(0xFF0038AC), onPrimaryContainer = Color(0xFFDCE1FF),
    secondary = Color(0xFFBDC7E4), onSecondary = Color(0xFF25314B),
    secondaryContainer = Color(0xFF3A4661), onSecondaryContainer = Color(0xFFD7E1FB),
    tertiary = Color(0xFF7AD7C7), onTertiary = Color(0xFF003730),
    tertiaryContainer = Color(0xFF005046), onTertiaryContainer = Color(0xFF9DF2E3),
    background = Color(0xFF10131A), surface = Color(0xFF10131A),
    onBackground = Color(0xFFE3E6F0), onSurface = Color(0xFFE3E6F0),
    onSurfaceVariant = Color(0xFFC3C9D8),
    surfaceContainerLowest = Color(0xFF0B0E14), surfaceContainerLow = Color(0xFF181C24),
    surfaceContainer = Color(0xFF1E232D), surfaceContainerHigh = Color(0xFF282E3B),
    outlineVariant = Color(0xFF2F3645), outline = Color(0xFF8E98AD),
    surfaceContainerHighest = Color(0xFF2F3645), surfaceVariant = Color(0xFF384153),
    surfaceDim = Color(0xFF10131A), surfaceBright = Color(0xFF333A48),
    inverseSurface = Color(0xFFE3E6F0), inverseOnSurface = Color(0xFF2D3442), inversePrimary = Color(0xFF1A45B5),
)

internal data class MeaningColors(val container: Color, val onContainer: Color, val accent: Color)
internal data class ExtendedColors(val success: MeaningColors, val warning: MeaningColors, val info: MeaningColors)

private val lightExtendedColors = ExtendedColors(
    MeaningColors(Color(0xFFDCF5EA), Color(0xFF0B6B46), Color(0xFF108A5B)),
    MeaningColors(Color(0xFFFFF0D6), Color(0xFF8A5200), Color(0xFFD98200)),
    MeaningColors(Color(0xFFE0EEFF), Color(0xFF12509E), Color(0xFF2563EB)),
)
private val darkExtendedColors = ExtendedColors(
    MeaningColors(Color(0xFF113B2B), Color(0xFF84DFB9), Color(0xFF52C899)),
    MeaningColors(Color(0xFF3F2A08), Color(0xFFFFCB7D), Color(0xFFFFB74D)),
    MeaningColors(Color(0xFF142F52), Color(0xFF9CC8FF), Color(0xFF60A5FA)),
)
internal val LocalExtendedColors = staticCompositionLocalOf { lightExtendedColors }
internal val LocalCardContainer = staticCompositionLocalOf { XzhmuLightColorScheme.surfaceContainerLowest }

internal data class CourseColors(val container: Color, val content: Color)

internal object TimetablePalette {
    private val light = listOf(
        0xFFA43F59, 0xFF227461, 0xFF246B9E, 0xFF73519B,
        0xFFA34A33, 0xFF826219, 0xFF475C7C, 0xFF176E75,
        0xFF3957BC, 0xFF8E407E, 0xFF556C38, 0xFF825438,
    )
    private val dark = listOf(
        0xFF954057, 0xFF246B58, 0xFF2D638D, 0xFF67498E,
        0xFF93472E, 0xFF795B23, 0xFF445875, 0xFF19646D,
        0xFF4056A8, 0xFF823D72, 0xFF4E6236, 0xFF764E37,
    )

    @Composable
    fun colors(index: Int): CourseColors {
        val palette = if (isSystemInDarkTheme()) dark else light
        return CourseColors(Color(palette[index % palette.size]), Color.White)
    }
}

internal val XzhmuTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFeatureSettings = "tnum"),
        headlineLarge = headlineLarge.copy(fontFeatureSettings = "tnum"),
        headlineMedium = headlineMedium.copy(fontFeatureSettings = "tnum"),
        titleLarge = titleLarge.copy(fontFeatureSettings = "tnum"),
    )
}

internal val XzhmuShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
internal fun ToolkitTheme(dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val palette = when {
        Build.VERSION.SDK_INT >= 31 && dynamicColor && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= 31 && dynamicColor -> dynamicLightColorScheme(context)
        dark -> XzhmuDarkColorScheme
        else -> XzhmuLightColorScheme
    }
    CompositionLocalProvider(
        LocalExtendedColors provides if (dark) darkExtendedColors else lightExtendedColors,
        LocalCardContainer provides if (dark) palette.surfaceContainerLow else palette.surfaceContainerLowest,
    ) {
        MaterialTheme(colorScheme = palette, typography = XzhmuTypography, shapes = XzhmuShapes, content = content)
    }
}
