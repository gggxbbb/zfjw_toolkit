@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package icu.gxb.xzhmu_toolkit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ToolkitScreen(
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    titleBadge: (@Composable () -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    floatingActionButton: @Composable () -> Unit = {},
    loading: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val busy = LocalBusy.current
    val rootActions = LocalRootActions.current
    val dockSpacing = LocalDockSpacing.current
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val heading: @Composable () -> Unit = titleContent ?: {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            titleBadge?.invoke()
        }
    }
    val navigation: @Composable () -> Unit = {
        if (back != null) IconButton(onClick = back, enabled = !busy) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = if (dockSpacing > 0.dp) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        } else WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(heading, navigationIcon = navigation, actions = {
                    actions()
                    rootActions()
                }, scrollBehavior = scroll)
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
internal fun FloatingNavPill(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.testTag("悬浮导航"), CircleShape,
        color = if (isSystemInDarkTheme()) colors.surfaceContainerHigh else colors.surfaceContainerLowest,
        shadowElevation = 4.dp, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f))) {
        Row(Modifier.height(54.dp).padding(horizontal = 4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
internal fun FloatingNavItem(destination: Destination, selected: Boolean, enabled: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) colors.primaryContainer else Color.Transparent, tween(180), label = "导航选中背景")
    val tint by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant, tween(180), label = "导航选中色")
    Row(Modifier.height(48.dp).clip(CircleShape)
        .background(container)
        .selectable(selected, enabled = enabled, role = Role.Tab, onClick = open)
        .semantics { contentDescription = destination.title }
        .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(checkNotNull(if (selected) destination.selectedIcon else destination.icon), null, Modifier.size(18.dp), tint)
        Text(destination.title, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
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
        modifier = Modifier.fillMaxWidth(),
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
internal fun StatusPill(label: String, meaning: Meaning = Meaning.Neutral, icon: ImageVector? = null) {
    val colors = meaning.colors()
    Surface(shape = CircleShape, color = colors.container, contentColor = colors.onContainer) {
        Row(Modifier.padding(horizontal = statusPillHorizontalPadding, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, null, Modifier.size(13.dp)) }
            Text(label, style = MaterialTheme.typography.labelMedium)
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
    ToolkitCard(modifier, onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (meaning == Meaning.Neutral) MaterialTheme.colorScheme.primary
                else meaning.colors().accent)
            badge?.invoke()
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
        AnimatedNumericText(value, MaterialTheme.typography.headlineMedium)
        description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        detail()
    }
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
    title: String, dismiss: () -> Unit, scrollable: Boolean = true, horizontalPadding: Dp = 20.dp,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val busy = LocalBusy.current
    val contentRipple = LocalRippleConfiguration.current
    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        ModalBottomSheet(
            onDismissRequest = { if (!busy) dismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetGesturesEnabled = !busy,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            CompositionLocalProvider(LocalRippleConfiguration provides contentRipple) {
                val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
                Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = horizontalPadding).padding(bottom = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = if (horizontalPadding == 0.dp) 16.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = dismiss, enabled = !busy) { Icon(Icons.Rounded.Close, "关闭$title") }
                    }
                    val body = if (footer == null) Modifier else Modifier.weight(1f, fill = false)
                    Column(body.then(scroll).fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                    footer?.invoke(this)
                }
            }
        }
    }
}

@Composable
internal fun <T> ToolkitPickerSheet(
    title: String, choices: List<T>, label: (T) -> String, dismiss: () -> Unit,
    search: Boolean = false, current: T? = null, group: ((T) -> String)? = null, select: (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = choices.filter { label(it).contains(query.trim(), ignoreCase = true) }
    ToolkitBottomSheet(title, dismiss, scrollable = false) {
        if (search) InputField("搜索", query, { query = it }, leadingIcon = Icons.Rounded.Search, imeAction = ImeAction.Search)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            if (matches.isEmpty()) item { Text("没有可选项", Modifier.padding(12.dp)) }
            for ((section, entries) in matches.groupBy { group?.invoke(it).orEmpty() }) {
                if (section.isNotBlank()) item {
                    Text(section, Modifier.padding(12.dp), style = MaterialTheme.typography.labelLarge)
                }
                items(entries.size) { index ->
                    val option = entries[index]
                    Surface(
                        onClick = { select(option) },
                        shape = MaterialTheme.shapes.small,
                        color = if (option == current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    ) {
                        ListItem(
                            headlineContent = { Text(label(option)) },
                            trailingContent = if (option == current) ({ Icon(Icons.Rounded.Check, "已选中") }) else null,
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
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
) {
    val progress by animateFloatAsState(value.coerceIn(0f, 1f), tween(360), label = label)
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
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
