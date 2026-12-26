@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ToolkitScreen(
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    titleContent: (@Composable () -> Unit)? = null,
    floatingActionButton: @Composable () -> Unit = {},
    loading: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable (PaddingValues) -> Unit,
) {
    val busy = LocalBusy.current
    val rootActions = LocalRootActions.current
    val dockSpacing = LocalDockSpacing.current
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val heading: @Composable () -> Unit = titleContent ?: {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val navigation: @Composable () -> Unit = {
        if (back != null) IconButton(onClick = back, enabled = !busy) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = containerColor,
        contentWindowInsets = if (dockSpacing > 0.dp) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        } else WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(
                    heading,
                    navigationIcon = navigation,
                    actions = {
                        actions()
                        rootActions()
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = containerColor,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = scroll,
                )
                if (busy || loading) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "正在处理数据" })
            }
        },
        floatingActionButton = floatingActionButton,
        snackbarHost = {
            SnackbarHost(LocalSnackbar.current, Modifier.padding(bottom = dockSpacing)) { message ->
                Snackbar(message, Modifier.testTag("底部操作提示"))
            }
        },
        content = content,
    )
}

@Composable
internal fun Content(
    padding: PaddingValues,
    maxWidth: Dp = 840.dp,
    bottomSpacing: Dp = 24.dp,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    horizontalPadding: Dp = 16.dp,
    items: LazyListScope.() -> Unit,
) {
    val dockSpacing = LocalDockSpacing.current
    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = state,
            modifier = modifier.widthIn(max = maxWidth).fillMaxWidth(),
            contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 12.dp,
                bottom = maxOf(bottomSpacing, dockSpacing)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = items,
        )
    }
}

@Composable
internal fun LoadState(padding: PaddingValues, error: String?, retry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        if (error == null) CircularProgressIndicator(Modifier.semantics { contentDescription = "正在读取数据" })
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = retry) { Text("重试") }
        }
    }
}

@Composable
internal fun Heading(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun DetailValue(label: String, value: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val valueMaxWidth = maxWidth * 0.62f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                value,
                Modifier.widthIn(max = valueMaxWidth),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
internal fun FloatingNavPill(
    tabs: List<Destination>,
    selected: Destination?,
    enabled: Boolean,
    onSelect: (Destination) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val pillShadow = Modifier.shadow(
        elevation = if (dark) 1.dp else 2.dp,
        shape = CircleShape,
        clip = false,
        ambientColor = if (dark) Color.Black.copy(alpha = 0.20f) else colors.onSurface.copy(alpha = 0.12f),
        spotColor = if (dark) Color.Black.copy(alpha = 0.28f) else colors.onSurface.copy(alpha = 0.22f),
    )
    Surface(
        pillShadow.testTag("悬浮导航"),
        CircleShape,
        color = if (dark) colors.surfaceContainerHigh else colors.surfaceContainerLowest,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (dark) 0.55f else 0.65f)),
    ) {
        SlidingPillRow(tabs, selected, onSelect, colors.primaryContainer, "导航选中背景",
            Modifier.height(54.dp).padding(horizontal = 4.dp), enabled) { tab, highlighted ->
            val tint by animateColorAsState(if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant,
                tween(180), label = "导航选中色")
            Row(Modifier.height(48.dp).semantics { contentDescription = tab.title }.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(checkNotNull(if (highlighted) tab.selectedIcon else tab.icon), null, Modifier.size(18.dp), tint)
                Text(tab.title, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
            }
        }
    }
}

private data class PillPosition<T>(val item: T, val bounds: Rect)

// 以相邻选项的中心为端点，让背景的宽度和位置随手指一起变化。
private fun <T> List<PillPosition<T>>.atPosition(x: Float): PillPosition<T> {
    val right = indexOfFirst { it.bounds.center.x >= x }
    if (right < 0) return last()
    if (right == 0) return first()
    val from = this[right - 1]
    val to = this[right]
    val fraction = (x - from.bounds.center.x) / (to.bounds.center.x - from.bounds.center.x)
    return PillPosition(if (fraction < 0.5f) from.item else to.item, lerp(from.bounds, to.bounds, fraction))
}

@Composable
internal fun <T : Any> SlidingPillRow(
    options: List<T>, selected: T?, onSelect: (T) -> Unit, indicatorColor: Color, indicatorTag: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, indicatorContentColor: Color? = null,
    content: @Composable (T, Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val bounds = remember(options) { mutableStateMapOf<T, Rect>() }
    var drag by remember(options, selected, enabled) { mutableStateOf<PillPosition<T>?>(null) }
    Box(
        modifier.pointerInput(options, selected, enabled) {
            if (!enabled || selected == null) return@pointerInput
            var grabOffset = 0f
            var positions = emptyList<PillPosition<T>>()
            detectDragGestures(
                orientationLock = Orientation.Horizontal,
                shouldAwaitTouchSlop = { true },
                onDragStart = { down, _, _ ->
                    positions = bounds.map { PillPosition(it.key, it.value) }.sortedBy { it.bounds.center.x }
                    val current = bounds.getValue(selected)
                    val x = down.position.x
                    grabOffset = if (x in current.left..current.right) x - current.center.x else 0f
                },
                onDragCancel = { drag = null },
                onDragEnd = {
                    val target = drag?.item
                    drag = null
                    if (target != null && target != selected) select(target)
                },
            ) { change, _ ->
                val next = positions.atPosition(change.position.x - grabOffset)
                if (next.item != (drag?.item ?: selected)) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                drag = next
            }
        },
        contentAlignment = AbsoluteAlignment.CenterLeft,
    ) {
        val target = drag?.bounds ?: selected?.let(bounds::get)
        val rect = if (target != null) {
            val animated by animateRectAsState(target, if (drag == null) spring(dampingRatio = 0.84f, stiffness = 600f) else snap(),
                label = "胶囊选中背景")
            drag?.bounds ?: animated
        } else null
        if (rect != null) {
            Box(Modifier.absoluteOffset { IntOffset(rect.left.roundToInt(), 0) }
                .size(with(LocalDensity.current) { rect.size.toDpSize() })
                .background(indicatorColor, CircleShape)
                .testTag(indicatorTag))
        }
        // 高亮横跨两个标签时，只改变背景覆盖部分的文字颜色。
        val labels = if (indicatorContentColor != null && rect != null) {
            Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRoundRect(indicatorContentColor, topLeft = rect.topLeft, size = rect.size,
                    cornerRadius = CornerRadius(rect.height / 2), blendMode = BlendMode.SrcAtop)
            }
        } else Modifier
        Row(labels.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            for (item in options) {
                Box(Modifier.onPlaced { bounds[item] = it.boundsInParent() }.clip(CircleShape)
                    .selectable(selected == item, enabled = enabled, role = Role.Tab, onClick = { onSelect(item) })) {
                    content(item, (drag?.item ?: selected) == item)
                }
            }
        }
    }
}

@Composable
internal fun Confirm(
    title: String, body: String, action: String, onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val busy = LocalBusy.current
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = { Text(body) },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
        confirmButton = {
            Button(
                onClick = onConfirm, enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError),
            ) { Text(action) }
        },
    )
}

@Composable
internal fun InputField(
    label: String,
    value: String,
    change: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    error: String? = null,
    leadingIcon: ImageVector? = null,
    clearable: Boolean = true,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, null) } },
        trailingIcon = if (clearable && value.isNotEmpty()) ({
            IconButton(onClick = { change("") }) { Icon(Icons.Rounded.Close, "清除$label") }
        }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
        keyboardActions = if (onImeAction != null) KeyboardActions(onAny = { onImeAction() }) else KeyboardActions.Default,
        shape = MaterialTheme.shapes.small,
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
    )
}

internal enum class Meaning { Success, Warning, Danger, Info, Neutral }

@Composable
internal fun Meaning.colors(): MeaningColors {
    val scheme = MaterialTheme.colorScheme
    val extended = LocalExtendedColors.current
    return when (this) {
        Meaning.Success -> extended.success
        Meaning.Warning -> extended.warning
        Meaning.Info -> extended.info
        Meaning.Danger -> MeaningColors(scheme.errorContainer, scheme.onErrorContainer, scheme.error)
        Meaning.Neutral -> MeaningColors(scheme.surfaceContainer, scheme.onSurfaceVariant, scheme.outline)
    }
}

internal val statusPillHorizontalPadding = 9.dp
internal val toolkitCardContentPadding = 16.dp

@Composable
internal fun StatusPill(
    label: String,
    meaning: Meaning = Meaning.Neutral,
    icon: ImageVector? = null,
    onTintedSurface: Boolean = false,
) {
    val colors = meaning.colors()
    val useInheritedTint = onTintedSurface && (meaning == Meaning.Info || meaning == Meaning.Neutral)
    val container = if (useInheritedTint) LocalContentColor.current.copy(alpha = 0.13f) else colors.container
    val content = if (useInheritedTint) LocalContentColor.current else colors.onContainer
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(Modifier.padding(horizontal = statusPillHorizontalPadding, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, null, Modifier.size(13.dp)) }
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal enum class HomeCardTone { Standard, Focus, AlertWarning, AlertDanger }

internal val HomeCardTone.isTinted get() = this != HomeCardTone.Standard

@Composable
internal fun HomeCardSurface(
    tone: HomeCardTone = HomeCardTone.Standard,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, contentColor, shape, border, padding) = when (tone) {
        HomeCardTone.Standard -> HomeCardStyle(
            container = LocalCardContainer.current,
            contentColor = scheme.onSurface,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
            padding = toolkitCardContentPadding,
        )
        HomeCardTone.Focus -> HomeCardStyle(
            container = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.14f)),
            padding = 18.dp,
        )
        HomeCardTone.AlertWarning -> {
            val warning = Meaning.Warning.colors()
            HomeCardStyle(
                container = warning.container,
                contentColor = warning.onContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, warning.accent.copy(alpha = 0.25f)),
                padding = 18.dp,
            )
        }
        HomeCardTone.AlertDanger -> HomeCardStyle(
            container = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.22f)),
            padding = 18.dp,
        )
    }
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
    if (onClick == null) Surface(modifier.fillMaxWidth(), shape, container, contentColor, border = border, content = body)
    else Surface(onClick, modifier.fillMaxWidth(), shape = shape, color = container, contentColor = contentColor,
        border = border, content = body)
}

private data class HomeCardStyle(
    val container: Color,
    val contentColor: Color,
    val shape: androidx.compose.ui.graphics.Shape,
    val border: BorderStroke,
    val padding: Dp,
)

@Composable
internal fun HomeMetaChip(
    icon: ImageVector,
    label: String,
    onTintedSurface: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val content = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = if (onTintedSurface) content.copy(alpha = 0.10f) else scheme.surfaceContainerLow,
        contentColor = if (onTintedSurface) content else scheme.onSurface,
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, null, Modifier.size(15.dp),
                tint = if (onTintedSurface) content.copy(alpha = 0.82f) else scheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
internal fun CountdownTile(
    mainText: String,
    caption: String? = null,
    largeNumber: Boolean = false,
    tone: Meaning = Meaning.Info,
    onTintedSurface: Boolean = false,
) {
    val colors = tone.colors()
    val content = LocalContentColor.current
    val typography = MaterialTheme.typography
    val style = when {
        largeNumber -> typography.headlineMedium.copy(fontFeatureSettings = "tnum")
        caption != null -> typography.titleMedium
        else -> typography.titleSmall
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (onTintedSurface) content.copy(alpha = 0.13f) else colors.container,
        contentColor = if (onTintedSurface) content else colors.onContainer,
        border = if (onTintedSurface) BorderStroke(1.dp, content.copy(alpha = 0.18f)) else null,
        modifier = Modifier.widthIn(min = 68.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(mainText, style = style, fontWeight = FontWeight.Bold)
            caption?.let { Text(it, style = typography.labelSmall) }
        }
    }
}

@Composable
internal fun ToolkitCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.5f))
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(toolkitCardContentPadding), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
    val container = LocalCardContainer.current
    if (onClick == null) Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.medium, container,
        border = border, content = body)
    else Surface(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = container, border = border, content = body)
}

@Composable
internal fun HeroCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
    if (onClick == null) Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, scheme.primaryContainer,
        scheme.onPrimaryContainer, content = body)
    else Surface(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer, content = body)
}

@Composable
internal fun BentoStatTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    description: String? = null,
    meaning: Meaning = Meaning.Neutral,
    onClick: (() -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    detail: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val iconTint = if (meaning == Meaning.Neutral) scheme.primary else meaning.colors().accent
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = iconTint.copy(alpha = 0.12f),
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(17.dp), tint = iconTint)
                    }
                }
                badge?.invoke()
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            AnimatedNumericText(value, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
            detail()
        }
    }
    val border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
    if (onClick == null) Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.medium, LocalCardContainer.current,
        border = border, content = body)
    else Surface(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = LocalCardContainer.current, border = border, content = body)
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.medium, LocalCardContainer.current,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.5f))) {
        Column {
            Text(title, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun SettingsRow(
    title: String, icon: ImageVector, subtitle: String? = null, divider: Boolean = false,
    enabled: Boolean = true, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val row: @Composable () -> Unit = {
        if (divider) HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (subtitle == null) 56.dp else 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .alpha(if (enabled) 1f else 0.38f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, null, tint = scheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }
            }
            trailing?.invoke()
        }
    }
    if (onClick == null) Column(content = { row() }) else Surface(onClick = onClick, enabled = enabled, color = Color.Transparent) {
        Column { row() }
    }
}

@Composable
internal fun ToolkitBottomSheet(
    title: String,
    dismiss: () -> Unit,
    scrollable: Boolean = true,
    horizontalPadding: Dp = 20.dp,
    subtitle: String? = null,
    headerBadge: (@Composable () -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val busy = LocalBusy.current
    val contentRipple = LocalRippleConfiguration.current
    val scheme = MaterialTheme.colorScheme
    val sheetContainer = if (isSystemInDarkTheme()) scheme.surfaceContainer else scheme.surfaceContainerLow
    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        ModalBottomSheet(
            onDismissRequest = { if (!busy) dismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetGesturesEnabled = !busy,
            containerColor = sheetContainer,
        ) {
            val snackbar = remember { SnackbarHostState() }
            CompositionLocalProvider(LocalRippleConfiguration provides contentRipple, LocalSnackbar provides snackbar) {
                val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
                Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = horizontalPadding).padding(bottom = 18.dp)) {
                    SnackbarHost(snackbar)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = if (horizontalPadding == 0.dp) 16.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            subtitle?.takeIf(String::isNotBlank)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                        }
                        headerBadge?.invoke()
                        IconButton(
                            onClick = dismiss,
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = "关闭$title" },
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape)
                                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                            }
                        }
                    }
                    val body = if (footer == null) Modifier else Modifier.weight(1f, fill = false)
                    Column(
                        body.then(scroll).fillMaxWidth().padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                    if (footer != null) {
                        Column(
                            Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                            footer()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SheetCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = LocalCardContainer.current,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun SheetInfoRow(
    label: String,
    value: String,
    icon: ImageVector? = null,
    divider: Boolean = false,
    copyable: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    if (divider) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = scheme.outlineVariant.copy(alpha = 0.4f))
    val action = if (copyable) {
        val clipboard = LocalClipboardManager.current
        val snackbar = LocalSnackbar.current
        val scope = rememberCoroutineScope()
        Modifier.clickable(role = Role.Button) {
            clipboard.setText(AnnotatedString(value))
            snackbar.currentSnackbarData?.dismiss()
            scope.launch { snackbar.showSnackbar("已复制$label") }
        }
    } else Modifier
    Row(
        Modifier.fillMaxWidth().then(action).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        icon?.let { Icon(it, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant) }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Text(
            value,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium),
            color = scheme.onSurface,
            textAlign = TextAlign.End,
        )
        if (copyable) Icon(Icons.Rounded.ContentCopy, "复制$label", Modifier.size(18.dp), tint = scheme.primary)
    }
}

@Composable
internal fun SheetNoticeBox(meaning: Meaning, content: @Composable ColumnScope.() -> Unit) {
    val colors = meaning.colors()
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = colors.container,
        contentColor = colors.onContainer,
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.22f)),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content)
    }
}

@Composable
internal fun <T> ToolkitPickerSheet(
    title: String, choices: List<T>, label: (T) -> String, dismiss: () -> Unit,
    search: Boolean = false, current: T? = null, group: ((T) -> String)? = null, select: (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = choices.filter { label(it).contains(query.trim(), ignoreCase = true) }
    val scheme = MaterialTheme.colorScheme
    ToolkitBottomSheet(title, dismiss, scrollable = false) {
        if (search) InputField("搜索", query, { query = it }, leadingIcon = Icons.Rounded.Search, imeAction = ImeAction.Search)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (matches.isEmpty()) item { Text("没有可选项", Modifier.padding(12.dp), color = scheme.onSurfaceVariant) }
            for ((section, entries) in matches.groupBy { group?.invoke(it).orEmpty() }) {
                if (section.isNotBlank()) item {
                    Text(section, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant)
                }
                item {
                    SheetCard {
                        entries.forEachIndexed { index, option ->
                            val selected = option == current
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp),
                                color = scheme.outlineVariant.copy(alpha = 0.4f))
                            Surface(
                                onClick = { select(option) },
                                color = if (selected) scheme.secondaryContainer.copy(alpha = 0.65f) else Color.Transparent,
                                contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                            ) {
                                ListItem(
                                    headlineContent = {
                                        Text(label(option), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                    },
                                    trailingContent = if (selected) ({
                                        Icon(Icons.Rounded.Check, "已选中", tint = scheme.onSecondaryContainer)
                                    }) else null,
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EmptyStateCard(
    title: String, description: String, icon: ImageVector,
    preview: (@Composable () -> Unit)? = null, action: @Composable () -> Unit,
) {
    ToolkitCard {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, null, Modifier.padding(15.dp).size(30.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
            Text(description, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            preview?.invoke()
            action()
        }
    }
}

@Composable
internal fun AnimatedNumericText(
    value: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
) {
    AnimatedContent(value, modifier, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
        label = "数值变化") {
        Text(it, style = style.copy(fontFeatureSettings = "tnum"), color = color)
    }
}

@Composable
internal fun AnimatedProgress(
    value: Float,
    label: String,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val progress by animateFloatAsState(value.coerceIn(0f, 1f), tween(360), label = label)
    LinearProgressIndicator(
        progress = { progress },
        modifier = modifier.semantics { contentDescription = label },
        color = color,
        trackColor = trackColor,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
internal fun IconLine(icon: ImageVector, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(17.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

internal val SessionChange.meaning get() = when {
    before == null -> Meaning.Success
    after == null -> Meaning.Danger
    else -> Meaning.Warning
}

internal fun display(value: Double?, digits: Int = 2) =
    value?.let { String.format(Locale.ROOT, "%.${digits}f", it) } ?: "—"

internal fun gpaDifference(value: Double?, target: Double) =
    value?.let { String.format(Locale.ROOT, "%+.2f", it - target) } ?: "—"

private val dateAndTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
internal fun instantLabel(second: Long) = Instant.ofEpochSecond(second).atZone(ZoneId.systemDefault()).format(dateAndTime)
