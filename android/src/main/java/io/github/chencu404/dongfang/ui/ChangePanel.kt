package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.*

private fun Timetable.summary() = "${courses.map { it.name }.distinct().size} 门课程，${courses.size} 条排课"

private fun Course.describe(teacher: Boolean) = listOfNotNull(
    "$weekday ${sections.replace(" ", "")}", weekText, room.ifBlank { "地点待定" },
    this.teacher.ifBlank { "教师待定" }.takeIf { teacher }
).joinToString("，")

@Composable
private fun ChangeRow(change: Change) {
    val removed = change.after == null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(change.name, Modifier.weight(1f), style = type.titleMedium)
            for (tag in change.tags) if (removed) Tag(tag, colors.errorContainer, colors.onErrorContainer)
                else Tag(tag, colors.primaryContainer, colors.onPrimaryContainer)
        }
        val both = change.before != null && change.after != null
        change.before?.let { Caption((if (both) "原　" else "") + it.describe(change.teacherChanged)) }
        change.after?.let {
            Text((if (both) "现　" else "") + it.describe(change.teacherChanged), style = type.bodySmall,
                color = if (both) colors.onSurface else colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChangeList(items: List<Change>) {
    items.forEachIndexed { index, change ->
        if (index != 0) Line(0.dp)
        ChangeRow(change)
    }
}

/** Closing the sheet without choosing keeps the old timetable and leaves the question open. */
@Composable
internal fun ReviewSheet(current: Timetable, pending: Pending, enabled: Boolean, close: () -> Unit,
                         decide: (Boolean) -> Unit) {
    val changes = remember(current, pending) { pending.table.changesFrom(current) }
    Sheet("核对课表变动", close, tag = "reviewList", bottom = {
        Button({ decide(false) }, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled, ButtonShape) { Text("保留旧课表") }
        TextButton({ decide(true) }, Modifier.fillMaxWidth(), enabled) { Text("使用新课表", color = colors.error) }
    }) {
        Text("学校在 ${stamp(pending.at)} 返回的课程明显变少，可能是教务系统还没有发布完整。确认前继续使用旧课表。", style = type.bodyMedium)
        DetailLine("当前课表", current.summary())
        DetailLine("新结果", pending.table.summary())
        Line(0.dp)
        ChangeList(changes)
    }
}

@Composable
internal fun ChangeLogSheet(logs: List<ChangeLog>, close: () -> Unit) {
    Sheet("课表变动", close, bottom = {
        Button(close, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = ButtonShape) { Text("知道了") }
    }) {
        for (log in logs) {
            Text("${stamp(log.at)}，${log.items.size} 处", style = type.labelLarge, color = colors.primary)
            ChangeList(log.items)
        }
        Caption("以上变动已更新到本机课表，请以学校教务系统为准。")
    }
}
