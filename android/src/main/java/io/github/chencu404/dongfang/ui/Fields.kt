package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@Composable
internal fun Field(label: String, value: String, tag: String = "", lines: Int = 1, limit: Int = 160, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= limit) change(it) }, Modifier.fillMaxWidth().testTag(tag),
        label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = maxOf(lines, 1) + 2)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choices(items: List<T>, selected: T?, label: (T) -> String, pick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for (item in items) FilterChip(item == selected, { pick(item) }, { Text(label(item)) })
    }
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontSize = 13.sp, lineHeight = 19.sp, color = colors.onSurfaceVariant)

@Composable
internal fun Heading(text: String) = Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold)

@Composable
internal fun SwitchRow(title: String, checked: Boolean, detail: String = "", tag: String = "", change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 15.sp)
            if (detail.isNotEmpty()) Caption(detail)
        }
        Switch(checked, change, Modifier.testTag(tag))
    }
}

/** Minus and plus around a number. Both buttons are labelled for screen readers. */
@Composable
internal fun Stepper(label: String, value: Int, range: IntRange, text: (Int) -> String = { "$it" }, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp)
        TextButton({ change(value - 1) }, Modifier.semantics { contentDescription = "$label 减少" },
            enabled = value > range.first) { Text("−", fontSize = 20.sp) }
        Text(text(value), fontWeight = FontWeight.SemiBold)
        TextButton({ change(value + 1) }, Modifier.semantics { contentDescription = "$label 增加" },
            enabled = value < range.last) { Text("+", fontSize = 20.sp) }
    }
}

@Composable
internal fun ColorChoice(selected: Int?, change: (Int?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected == null, { change(null) }, { Text("自动") })
        palette().forEachIndexed { index, (back, ink) ->
            Box(Modifier.size(32.dp).clip(CircleShape).background(back)
                .border(if (selected == index) 3.dp else 1.dp, ink, CircleShape)
                .semantics { contentDescription = "颜色 ${index + 1}" }.clickable { change(index) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateButton(label: String, date: LocalDate, tag: String = "", change: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.testTag(tag), shape = ButtonShape) {
        Text("$label　${date.year}年${dateText(date)} 周${weekdayNames[date.dayOfWeek.value - 1]}")
    }
    if (open) {
        val state = rememberDatePickerState(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = 2020..2099)
        DatePickerDialog({ open = false }, confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { change(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                open = false
            }) { Text("确定") }
        }, dismissButton = { TextButton({ open = false }) { Text("取消") } }) { DatePicker(state) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeButton(label: String, time: LocalTime, change: (LocalTime) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, shape = ButtonShape) { Text("$label $time") }
    if (open) {
        val state = rememberTimePickerState(time.hour, time.minute, true)
        AlertDialog({ open = false }, title = { Text(label) }, text = { TimeInput(state) }, confirmButton = {
            TextButton({ change(LocalTime.of(state.hour, state.minute)); open = false }) { Text("确定") }
        }, dismissButton = { TextButton({ open = false }) { Text("取消") } })
    }
}

@Composable
internal fun EditDialog(title: String, close: () -> Unit, save: (() -> Unit)?, confirm: String = "保存",
                        extra: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(close, title = { Text(title) }, text = {
        Column(Modifier.testTag("editor").verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }, dismissButton = { Row { extra(); TextButton(close) { Text("取消") } } }, confirmButton = {
        TextButton({ save?.invoke() }, Modifier.testTag("save"), enabled = save != null) { Text(confirm) }
    })
}
