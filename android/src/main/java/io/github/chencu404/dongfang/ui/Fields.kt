package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.Periods
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@Composable
private fun boxColors() = OutlinedTextFieldDefaults.colors(
    unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface,
    unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary,
    unfocusedLabelColor = colors.onSurfaceVariant, unfocusedPlaceholderColor = colors.onSurfaceVariant)

@Composable
internal fun Field(label: String, value: String, tag: String = "", lines: Int = 1, limit: Int = 160, focus: Boolean = false,
                   change: (String) -> Unit) {
    val target = remember { FocusRequester() }
    OutlinedTextField(value, { if (it.length <= limit) change(it) }, Modifier.fillMaxWidth().focusRequester(target).testTag(tag),
        label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = maxOf(lines, 1) + 2,
        shape = ButtonShape, colors = boxColors())
    if (focus) LaunchedEffect(Unit) { runCatching { target.requestFocus() } }
}

/** A search box with a clear button. The keyboard's search key only closes the keyboard, results follow every letter. */
@Composable
internal fun SearchBox(hint: String, value: String, tag: String, modifier: Modifier = Modifier, focus: Boolean = false, change: (String) -> Unit) {
    val manager = LocalFocusManager.current
    val target = remember { FocusRequester() }
    TextField(value, { change(it.take(80)) }, modifier.fillMaxWidth().focusRequester(target).testTag(tag),
        placeholder = { Text(hint) }, leadingIcon = { Icon(Glyphs.Search, null, Modifier.size(20.dp)) },
        trailingIcon = if (value.isEmpty()) null else ({
            IconButton({ change("") }) { Icon(Glyphs.Close, "清空搜索", Modifier.size(18.dp)) }
        }), singleLine = true, shape = ButtonShape, colors = TextFieldDefaults.colors(
            unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface,
            unfocusedIndicatorColor = Color.Transparent, focusedIndicatorColor = Color.Transparent,
            unfocusedPlaceholderColor = colors.onSurfaceVariant, focusedPlaceholderColor = colors.onSurfaceVariant,
            unfocusedLeadingIconColor = colors.onSurfaceVariant, focusedLeadingIconColor = colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { manager.clearFocus() }))
    if (focus) LaunchedEffect(Unit) { runCatching { target.requestFocus() } }
}

@Composable
internal fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, back: Color = colors.surfaceVariant, pick: () -> Unit) {
    Box(modifier.clip(CircleShape).background(if (on) colors.primary else back)
        .selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        Text(text, style = type.labelLarge, color = if (on) colors.onPrimary else colors.onSurface)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choices(items: List<T>, selected: T?, label: (T) -> String, back: Color = colors.surfaceVariant, pick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (item in items) Pill(label(item), item == selected, back = back) { pick(item) }
    }
}

/** The same as [Choices] on one line that scrolls sideways, for filters above a list. */
@Composable
internal fun <T> ChoiceStrip(items: List<T>, selected: T?, label: (T) -> String, back: Color = colors.surface, pick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (item in items) Pill(label(item), item == selected, back = back) { pick(item) }
    }
}

/** Minus and plus around a number. Both buttons are labelled for screen readers. */
@Composable
internal fun Stepper(label: String, value: Int, range: IntRange, text: (Int) -> String = { "$it" }, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = type.bodyLarge)
        IconButton({ change(value - 1) }, Modifier.semantics { contentDescription = "$label 减少" }, enabled = value > range.first) {
            Icon(Glyphs.Back, null, Modifier.size(18.dp))
        }
        Text(text(value), fontWeight = FontWeight.SemiBold)
        IconButton({ change(value + 1) }, Modifier.semantics { contentDescription = "$label 增加" }, enabled = value < range.last) {
            Icon(Glyphs.Next, null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Cell(text: String, on: Boolean, modifier: Modifier, detail: String = "", enabled: Boolean = true, name: String = "", pick: () -> Unit) {
    Column(modifier.clip(CellShape).background(if (on) colors.primary else colors.surfaceVariant)
        .toggleable(on, enabled) { pick() }.semantics { if (name.isNotEmpty()) contentDescription = name }
        .heightIn(min = 48.dp).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val ink = if (on) colors.onPrimary else colors.onSurface
        Text(text, style = type.titleSmall, color = if (enabled || on) ink else ink.copy(alpha = .35f))
        if (detail.isNotEmpty()) Text(detail, fontSize = 10.sp, lineHeight = 13.sp, color = if (on) ink else
            colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else .5f))
    }
}

@Composable
internal fun WeekdayPicker(day: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (i in 1..7) Cell(weekdayNames[i - 1].toString(), i == day, Modifier.weight(1f).testTag("day$i"), name = "星期${weekdayNames[i - 1]}") { change(i) }
    }
}

/**
 * The ten class periods of a day. The first tap picks one period, a second tap extends it to a range. With [size] the
 * length is fixed and one tap moves the whole block.
 */
@Composable
internal fun PeriodPicker(first: Int, last: Int, size: Int? = null, change: (Int, Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((name, range) in listOf("上午" to 1..4, "下午" to 5..8, "晚上" to 9..10)) Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, Modifier.width(textWidth(34)), style = type.labelMedium, color = colors.onSurfaceVariant)
            for (n in range) {
                val begin = Periods.slot(n).first
                Cell("$n", n in first..last, Modifier.weight(1f).testTag("period$n"), begin, size == null || n + size - 1 <= 10, "第 $n 节，$begin 开始") {
                    if (size != null) change(n, n + size - 1)
                    else if (open) { change(minOf(first, n), maxOf(first, n)); open = false }
                    else { change(n, n); open = true }
                }
            }
            repeat(4 - range.count()) { Spacer(Modifier.weight(1f)) }
        }
        if (open) Caption("再点一格选择结束节次，只上一节可不选。")
    }
}

@Composable
internal fun WeeksPicker(weeks: Set<Int>, top: Int, change: (Set<Int>) -> Unit) {
    val all = (1..top).toSet()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((name, set) in listOf("全部" to all, "单周" to all.filter { it % 2 == 1 }.toSet(), "双周" to all.filter { it % 2 == 0 }.toSet()))
            Pill(name, weeks == set) { change(set) }
        if (weeks.isNotEmpty()) TextButton({ change(emptySet()) }) { Text("清空") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (line in all.chunked(6)) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (n in line) Cell("$n", n in weeks, Modifier.weight(1f).testTag("week$n"), name = "第 $n 周") {
                change(if (n in weeks) weeks - n else weeks + n)
            }
            repeat(6 - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Reads as "1–8、10 周", the same way the school writes it. */
internal fun weeksText(weeks: Collection<Int>): String {
    val out = mutableListOf<IntRange>()
    for (n in weeks.sorted()) if (out.lastOrNull()?.last == n - 1) out[out.lastIndex] = out.last().first..n else out += n..n
    return if (out.isEmpty()) "未选择" else out.joinToString("、") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" } + " 周"
}

@Composable
internal fun ColorChoice(selected: Int?, change: (Int?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill("自动", selected == null) { change(null) }
        palette().forEachIndexed { index, (back, ink) ->
            Box(Modifier.weight(1f, fill = false).size(44.dp).clip(CircleShape).selectable(selected == index, role = Role.RadioButton) { change(index) }
                .semantics { contentDescription = "颜色 ${index + 1}" }.padding(5.dp).clip(CircleShape).background(back)
                .border(if (selected == index) 2.5.dp else 1.dp, if (selected == index) ink else ink.copy(alpha = .35f), CircleShape),
                contentAlignment = Alignment.Center) {
                if (selected == index) Icon(Glyphs.Check, null, Modifier.size(17.dp), tint = ink)
            }
        }
    }
}

/** Looks like a field, opens a picker. */
@Composable
internal fun PickerRow(label: String, value: String, modifier: Modifier = Modifier, tag: String = "", onClick: () -> Unit) {
    Surface(onClick, modifier.testTag(tag), shape = ButtonShape, color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = type.bodyLarge, color = colors.onSurfaceVariant)
            Text(value, style = type.titleSmall)
        }
    }
}

internal fun longDate(date: LocalDate, today: LocalDate? = null) =
    (if (today != null && date.year == today.year) "" else "${date.year}年") + "${dateText(date)} 周${weekdayNames[date.dayOfWeek.value - 1]}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayDialog(date: LocalDate, close: () -> Unit, pick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), yearRange = 2020..2099)
    DatePickerDialog(close, confirmButton = {
        TextButton({
            state.selectedDateMillis?.let { pick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            close()
        }) { Text("确定") }
    }, dismissButton = { TextButton(close) { Text("取消") } }) { DatePicker(state) }
}

@Composable
internal fun DateButton(label: String, date: LocalDate, modifier: Modifier = Modifier, tag: String = "", change: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickerRow(label, longDate(date), modifier, tag) { open = true }
    if (open) DayDialog(date, { open = false }, change)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeButton(label: String, time: LocalTime, modifier: Modifier = Modifier, change: (LocalTime) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickerRow(label, "$time", modifier) { open = true }
    if (open) {
        val state = rememberTimePickerState(time.hour, time.minute, true)
        AlertDialog({ open = false }, title = { Text(label) }, text = { TimeInput(state) }, confirmButton = {
            TextButton({ change(LocalTime.of(state.hour, state.minute)); open = false }) { Text("确定") }
        }, dismissButton = { TextButton({ open = false }) { Text("取消") } })
    }
}
