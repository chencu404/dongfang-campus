package io.github.chencu404.dongfang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.launch

internal val PageWidth = 680.dp

@Composable
internal fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val base = modifier.fillMaxWidth()
    val body: @Composable () -> Unit = { Column(Modifier.padding(16.dp), content = content) }
    if (onClick == null) Surface(base, CardShape, colors.surface, content = body)
    else Surface(onClick, base, shape = CardShape, color = colors.surface, content = body)
}

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = type.titleMedium)

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = type.bodySmall, color = colors.onSurfaceVariant)

/** A caption that stands between the cards. It lines up with the text inside them. */
@Composable
internal fun Remark(text: String) = Caption(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp))

/** A titled list. Rows bring their own padding, so that the whole width reacts to touch. */
@Composable
internal fun Group(title: String = "", modifier: Modifier = Modifier, color: Color = colors.surface, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title.isNotEmpty()) Text(title, Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() },
            style = type.labelLarge, color = colors.onSurfaceVariant)
        Surface(Modifier.fillMaxWidth(), CardShape, color) { Column(content = content) }
    }
}

@Composable
internal fun Line(inset: Dp = 16.dp) = HorizontalDivider(Modifier.padding(start = inset), .7.dp, colors.outlineVariant)

@Composable
internal fun ListRow(
    title: String, detail: String = "", icon: ImageVector? = null, value: String = "", tag: String = "",
    danger: Boolean = false, enabled: Boolean = true, chevron: Boolean = true, onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null
) {
    val ink = if (danger) colors.error else colors.onSurface
    Row(Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(enabled, onClick = onClick))
        .testTag(tag).heightIn(min = 54.dp).padding(start = 16.dp, end = if (trailing == null) 14.dp else 8.dp).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = if (danger) colors.error else colors.primary)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = type.bodyLarge, color = if (enabled) ink else ink.copy(alpha = .5f))
            if (detail.isNotEmpty()) Caption(detail)
        }
        if (value.isNotEmpty()) Text(value, Modifier.padding(start = 10.dp).widthIn(max = 190.dp), style = type.bodyMedium,
            color = colors.onSurfaceVariant, textAlign = TextAlign.End)
        if (trailing != null) trailing()
        else if (onClick != null && chevron && !danger) Icon(Glyphs.Next, null, Modifier.padding(start = 6.dp).size(17.dp), tint = colors.outline)
    }
}

/** The whole row switches, not only the small control at its end. */
@Composable
internal fun SwitchRow(title: String, checked: Boolean, detail: String = "", tag: String = "", icon: ImageVector? = null,
                       enabled: Boolean = true, inset: Dp = 0.dp, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, change).testTag(tag).heightIn(min = 54.dp)
        .padding(horizontal = inset, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = colors.primary)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = type.bodyLarge)
            if (detail.isNotEmpty()) Caption(detail)
        }
        Switch(checked, null, enabled = enabled)
    }
}

@Composable
internal fun Notice(message: String, error: Boolean = false, action: String? = null, onClick: () -> Unit = {}) {
    val ink = if (error) colors.onErrorContainer else colors.onPrimaryContainer
    Surface(shape = ButtonShape, color = if (error) colors.errorContainer else colors.primaryContainer) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = if (action == null) 14.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(if (error) Glyphs.Warning else Glyphs.Info, null, Modifier.size(19.dp), tint = ink)
            Text(message, Modifier.weight(1f).padding(start = 10.dp, top = 10.dp, bottom = 10.dp), color = ink, style = type.bodySmall)
            if (action != null) TextButton(onClick) { Text(action, color = ink, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Says what is missing and offers the next step. */
@Composable
internal fun Blank(title: String, detail: String = "", action: String? = null, onClick: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = type.titleMedium, textAlign = TextAlign.Center)
        if (detail.isNotEmpty()) Text(detail, Modifier.padding(top = 6.dp), style = type.bodyMedium,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) FilledTonalButton(onClick, Modifier.padding(top = 16.dp), shape = ButtonShape,
            colors = ButtonDefaults.filledTonalButtonColors(colors.primaryContainer, colors.onPrimaryContainer)) { Text(action) }
    }
}

@Composable
internal fun Tag(text: String, back: Color = colors.surfaceVariant, ink: Color = colors.onSurfaceVariant) =
    Text(text, Modifier.background(back, RoundedCornerShape(7.dp)).padding(7.dp, 3.dp), style = type.labelMedium, color = ink)

/** An icon with its name below, for the few things that can be done with the item above. */
@Composable
internal fun Deed(icon: ImageVector, name: String, modifier: Modifier = Modifier, tag: String = "", detail: String = "", onClick: () -> Unit) {
    Column(modifier.clip(ButtonShape).clickable(role = Role.Button, onClick = onClick).testTag(tag).padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(46.dp).background(colors.primaryContainer, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(23.dp), tint = colors.onPrimaryContainer)
        }
        Text(name, Modifier.padding(top = 7.dp), style = type.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
        if (detail.isNotEmpty()) Text(detail, style = type.labelSmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** One detail of a class or an exam, told by its icon instead of a label. */
@Composable
internal fun IconLine(icon: ImageVector, text: String, detail: String = "") {
    if (text.isBlank()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.padding(top = 1.dp).size(textWidth(20)), tint = colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(text, style = type.bodyLarge)
            if (detail.isNotBlank()) Caption(detail)
        }
    }
}

/** Short facts side by side. Each has an icon, so nothing needs to separate them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Facts(items: List<Pair<ImageVector, String>>, ink: Color, modifier: Modifier = Modifier, style: TextStyle = type.bodySmall) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for ((icon, text) in items) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(textWidth(15)), tint = ink)
            Text(text, Modifier.padding(start = 4.dp), style = style, color = ink)
        }
    }
}

/** How far something has come. [name] says it in words for screen readers. */
@Composable
internal fun Progress(part: Float, name: String, modifier: Modifier = Modifier, color: Color = colors.primary,
                      track: Color = colors.surfaceVariant) {
    val motion = LocalMotion.current
    val shown = remember { Animatable(if (motion) 0f else part) }
    LaunchedEffect(part, motion) { if (motion) shown.animateTo(part, tween(700, easing = Arriving)) else shown.snapTo(part) }
    Canvas(modifier.fillMaxWidth().height(6.dp).semantics { contentDescription = name }) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = round)
        if (part > 0) drawRoundRect(color, size = Size((size.width * shown.value.coerceIn(0f, 1f)).coerceAtLeast(size.height), size.height), cornerRadius = round)
    }
}

/** A dashed outline always means the same: something can be added here. */
internal fun Modifier.dashed(color: Color, corner: Dp) = drawBehind {
    val width = 1.3.dp.toPx()
    drawRoundRect(color, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), CornerRadius(corner.toPx()),
        Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

/** Two to four short alternatives. */
@Composable
internal fun <T> Segments(items: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, pick: (T) -> Unit) {
    val place = animateFloatAsState(items.indexOf(selected).toFloat(), settle(), label = "segment")
    val thumb = colors.surface
    Row(modifier.fillMaxWidth().clip(ButtonShape).background(colors.surfaceVariant).padding(3.dp).drawBehind {
        if (selected !in items) return@drawBehind
        val width = size.width / items.size
        drawRoundRect(thumb, Offset(width * place.value, 0f), Size(width, size.height), CornerRadius(11.dp.toPx()))
    }.selectableGroup()) {
        for (item in items) {
            val on = item == selected
            Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(11.dp))
                .selectable(on, role = Role.RadioButton) { pick(item) }.padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(label(item), style = type.labelLarge, textAlign = TextAlign.Center,
                    color = if (on) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

// Pages

@Composable
internal fun TitleBar(title: String, modifier: Modifier = Modifier, detail: String = "", onTitle: (() -> Unit)? = null,
                      tag: String = "", soft: Color = colors.onSurfaceVariant, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 12.dp, end = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f, fill = false).clip(ButtonShape)
            .then(if (onTitle == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onTitle)).testTag(tag)
            .padding(horizontal = 8.dp, vertical = 5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.semantics { heading() }, fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
                if (onTitle != null) Icon(Glyphs.Down, null, Modifier.padding(start = 4.dp).size(18.dp), tint = soft)
            }
            if (detail.isNotEmpty()) Text(detail, style = type.labelMedium, color = soft,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** A page above the tabs, with the way back always in the same corner. Without [scroll] the content gets the whole space. */
@Composable
internal fun Frame(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {},
                   bottom: @Composable (() -> Unit)? = null, scroll: ScrollState? = rememberScrollState(),
                   content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back, Modifier.testTag("back")) { Icon(Glyphs.Back, "返回") }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = type.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
        if (scroll == null) Column(Modifier.weight(1f).navigationBarsPadding(), content = content)
        else Box(Modifier.weight(1f).imePadding()) {
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = PageWidth).fillMaxSize().verticalScroll(scroll)
                .padding(horizontal = 16.dp).padding(top = 6.dp).navigationBarsPadding()
                .padding(bottom = if (bottom == null) 28.dp else 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
            ButtonShade()
            if (bottom != null) Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp)) { bottom() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PullBox(busy: Boolean, refresh: () -> Unit, modifier: Modifier = Modifier, top: Dp = 0.dp, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(busy, refresh, modifier.fillMaxSize(), state, indicator = {
        PullToRefreshDefaults.Indicator(state, busy, Modifier.align(Alignment.TopCenter).padding(top = top),
            containerColor = colors.surface, color = colors.primary)
    }, content = content)
}

/** When the data was last read. Tapping it does the same as pulling the page down. */
@Composable
internal fun Updated(time: Long, busy: Boolean, refresh: () -> Unit) {
    TextButton(refresh, Modifier.fillMaxWidth().testTag("refresh"), enabled = !busy) {
        Text(if (busy) "正在同步…" else "${stamp(time)} 更新，点此同步", style = type.labelMedium, color = colors.onSurfaceVariant)
    }
}

/** Room for a camera or a navigation bar at the left or right edge, which only phones on their side have. */
@Composable
internal fun Modifier.edges(sides: WindowInsetsSides = WindowInsetsSides.Horizontal) = windowInsetsPadding(WindowInsets.safeDrawing.only(sides))

/** Keeps the three navigation buttons apart from what scrolls behind them. There is none with gestures. */
@Composable
internal fun BoxScope.ButtonShade() = Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
    .windowInsetsBottomHeight(WindowInsets.tappableElement.exclude(WindowInsets.ime)).background(colors.background.copy(alpha = .93f)))

/** Name, icon and icon while chosen. */
internal typealias Tab = Triple<String, ImageVector, ImageVector>

/**
 * The tabs are at the bottom of a phone held upright and at the [side] elsewhere. There the content also stays clear of
 * both system bars, because their icons can only have one colour and the tabs are always light. The content keeps
 * its state when the device is turned.
 */
@Composable
internal fun TabFrame(tabs: List<Tab>, selected: Int, side: Boolean, select: (Int) -> Unit, content: @Composable () -> Unit) {
    Layout({
        Box(if (side) Modifier.edges(WindowInsetsSides.End + WindowInsetsSides.Vertical) else Modifier.edges(), propagateMinConstraints = true) { content() }
        Surface(color = colors.surface) { if (side) TabRail(tabs, selected, select) else TabBar(tabs, selected, select) }
    }, Modifier.fillMaxSize()) { (page, bar), limits ->
        val width = limits.maxWidth
        val height = limits.maxHeight
        val edge = bar.measure(if (side) Constraints(0, width, height, height) else Constraints(width, width, 0, height))
        val body = page.measure(if (side) Constraints.fixed(width - edge.width, height) else Constraints.fixed(width, height - edge.height))
        layout(width, height) {
            body.place(if (side) edge.width else 0, 0)
            edge.place(0, if (side) 0 else height - edge.height)
        }
    }
}

@Composable
private fun TabBar(tabs: List<Tab>, selected: Int, select: (Int) -> Unit) = Column {
    HorizontalDivider(thickness = .7.dp, color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().navigationBarsPadding().selectableGroup(), Arrangement.Center) {
        for (index in tabs.indices) TabItem(tabs, index, index == selected, Modifier.weight(1f, fill = false).widthIn(max = 132.dp).fillMaxWidth(), select)
    }
}

@Composable
private fun TabRail(tabs: List<Tab>, selected: Int, select: (Int) -> Unit) = Row {
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).edges(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
        .width(76.dp).selectableGroup(), Arrangement.Center) {
        for (index in tabs.indices) TabItem(tabs, index, index == selected, Modifier.fillMaxWidth(), select)
    }
    VerticalDivider(thickness = .7.dp, color = colors.outlineVariant)
}

@Composable
private fun TabItem(tabs: List<Tab>, index: Int, chosen: Boolean, modifier: Modifier, select: (Int) -> Unit) {
    val (name, off, on) = tabs[index]
    val ink by animateColorAsState(if (chosen) colors.primary else colors.onSurfaceVariant, label = "tab")
    val motion = LocalMotion.current
    val grown = remember { Animatable(1f) }
    val before = remember { booleanArrayOf(chosen) }
    LaunchedEffect(chosen) {
        // Only a change counts, so that nothing moves when the bar itself appears.
        if (motion && chosen && !before[0]) {
            grown.snapTo(.78f)
            grown.animateTo(1f, spring(dampingRatio = .45f, stiffness = Spring.StiffnessMedium))
        }
        before[0] = chosen
    }
    Column(modifier.testTag("tab$index").selectable(chosen, remember { MutableInteractionSource() }, ripple(bounded = false, radius = 38.dp),
        role = Role.Tab) { select(index) }.heightIn(min = 58.dp).padding(vertical = 7.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(if (chosen) on else off, null, Modifier.size(24.dp).graphicsLayer { scaleX = grown.value; scaleY = grown.value }, tint = ink)
        Text(name, Modifier.padding(top = 2.dp), style = type.labelSmall, color = ink, maxLines = 1,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
internal fun Messages(snack: SnackbarHostState, modifier: Modifier = Modifier, lift: Dp = 12.dp) {
    SnackbarHost(snack, modifier.navigationBarsPadding().imePadding().padding(bottom = lift).widthIn(max = 560.dp)) {
        Snackbar(it, shape = ButtonShape, containerColor = colors.inverseSurface, contentColor = colors.inverseOnSurface,
            actionColor = colors.inversePrimary)
    }
}

// Sheets

private val SheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
/** With the keyboard open a long form takes the whole remaining height, but it never slides under the clock. */
private fun Modifier.belowClock() = statusBarsPadding().padding(top = 8.dp)

@Composable
private fun Grip() = Box(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 3.dp), contentAlignment = Alignment.Center) {
    Box(Modifier.size(34.dp, 4.dp).background(colors.outlineVariant, CircleShape))
}

/** Sheets are narrower than a screen on its side, so a navigation bar at the edge does not concern them. */
@Composable
internal fun Modifier.bottomInset() = windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))

@Composable
private fun sheetHeight() = windowSize().height * .92f

/** Tablets and phones on their side have the tabs at the edge instead of the bottom. */
@Composable
internal fun sideTabs() = windowSize().width >= 600.dp

/** The window of this app, which is smaller than the screen while another app shares it. */
@Composable
internal fun windowSize(): DpSize = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }

/**
 * Details that slide up from the bottom. The visible close button does the same as swiping down or tapping outside.
 * [secure] blocks screenshots when the page behind is not already protected.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(title: String, close: () -> Unit, secure: Boolean = false, tag: String = "", bottom: @Composable (ColumnScope.() -> Unit)? = null,
                   content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(close, Modifier.belowClock(), state, shape = SheetShape, containerColor = colors.surface, contentColor = colors.onSurface,
        dragHandle = { Grip() }, contentWindowInsets = { WindowInsets(0) }, properties = ModalBottomSheetProperties(
            if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit, true)) {
        Column(Modifier.heightIn(max = sheetHeight()).bottomInset()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = type.titleLarge)
                IconButton({ scope.launch { state.hide() }.invokeOnCompletion { close() } }) {
                    Icon(Glyphs.Close, "关闭", Modifier.size(21.dp), tint = colors.onSurfaceVariant)
                }
            }
            Column(Modifier.testTag(tag).weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            if (bottom != null) Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp), content = bottom)
        }
    }
}

/**
 * A form with cancel on the left and save on the right. Once something was [changed], a stray swipe or tap outside asks
 * before anything typed is lost.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormSheet(title: String, close: () -> Unit, save: (() -> Unit)?, changed: Boolean, confirm: String = "保存",
                       delete: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val dirty = rememberUpdatedState(changed)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = remember {
        { next: SheetValue -> (next != SheetValue.Hidden || !dirty.value).also { if (!it) asking = true } }
    })
    fun leave() { if (dirty.value) asking = true else close() }
    ModalBottomSheet(close, Modifier.belowClock(), state, shape = SheetShape, containerColor = colors.surface, contentColor = colors.onSurface,
        dragHandle = { Grip() }, contentWindowInsets = { WindowInsets(0) },
        properties = ModalBottomSheetProperties(SecureFlagPolicy.Inherit, false)) {
        BackHandler { leave() }
        Column(Modifier.heightIn(max = sheetHeight()).bottomInset().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(::leave) { Text("取消", style = type.bodyLarge, color = colors.onSurfaceVariant) }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = type.titleMedium, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton({ save?.invoke() }, Modifier.testTag("save"), enabled = save != null) {
                    Text(confirm, style = type.bodyLarge, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.testTag("editor").weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                content()
                if (delete != null) TextButton(delete, Modifier.fillMaxWidth().testTag("delete")) {
                    Icon(Glyphs.Trash, null, Modifier.size(18.dp), tint = colors.error)
                    Text("删除", Modifier.padding(start = 6.dp), color = colors.error)
                }
            }
        }
    }
    if (asking) AlertDialog({ asking = false }, title = { Text("放弃修改？") }, text = { Text("还没有保存的内容会丢失。") },
        dismissButton = { TextButton({ asking = false; close() }) { Text("放弃", color = colors.error) } },
        confirmButton = { TextButton({ asking = false }) { Text("继续编辑") } })
}

/** Name of a group of controls inside a form, with an optional value at its end. */
@Composable
internal fun Block(name: String, value: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = type.labelLarge, color = colors.onSurfaceVariant)
            if (value.isNotEmpty()) Text(value, style = type.labelLarge, color = colors.primary)
        }
        content()
    }
}
