package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*

private fun Timetable.summary() = "${courses.map { it.name }.distinct().size} 门课程，${courses.size} 条排课"

private fun Course.describe(teacher: Boolean) = listOfNotNull(
    "$weekday ${sections.replace(" ", "")}", weekText, room.ifBlank { "地点待定" },
    this.teacher.ifBlank { "教师待定" }.takeIf { teacher }
).joinToString(" · ")

@Composable
private fun ChangeRow(change: Change) {
    val removed = change.after == null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(change.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = colors.onSurface)
            for (tag in change.tags) Text(tag, Modifier.background(
                if (removed) colors.errorContainer else colors.primaryContainer, RoundedCornerShape(8.dp))
                .padding(7.dp, 3.dp), fontSize = 12.sp,
                color = if (removed) colors.onErrorContainer else colors.onPrimaryContainer)
        }
        val both = change.before != null && change.after != null
        change.before?.let {
            Text((if (both) "原　" else "") + it.describe(change.teacherChanged), fontSize = 13.sp,
                lineHeight = 19.sp, color = colors.onSurfaceVariant)
        }
        change.after?.let {
            Text((if (both) "现　" else "") + it.describe(change.teacherChanged), fontSize = 13.sp,
                lineHeight = 19.sp, color = if (both) colors.onSurface else colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChangeList(items: List<Change>) {
    items.forEachIndexed { index, change ->
        if (index != 0) HorizontalDivider(color = colors.outlineVariant)
        ChangeRow(change)
    }
}

/** Closing the dialog without choosing keeps the old timetable and leaves the question open. */
@Composable
internal fun ReviewDialog(current: Timetable, pending: Pending, enabled: Boolean, close: () -> Unit,
                          decide: (Boolean) -> Unit) {
    val changes = remember(current, pending) { pending.table.changesFrom(current) }
    AlertDialog(onDismissRequest = close, title = { Text("核对课表变动") }, text = {
        Column(Modifier.testTag("reviewList").verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("学校在 ${stamp(pending.at)} 返回的课程明显变少，可能是教务系统尚未完整发布。确认前继续使用旧课表。",
                fontSize = 14.sp, lineHeight = 21.sp)
            DetailLine("当前课表", current.summary())
            DetailLine("新结果", pending.table.summary())
            HorizontalDivider(color = colors.outlineVariant)
            ChangeList(changes)
        }
    }, dismissButton = {
        TextButton(onClick = { decide(true) }, enabled = enabled) { Text("使用新课表", color = colors.error) }
    }, confirmButton = {
        TextButton(onClick = { decide(false) }, enabled = enabled) { Text("保留旧课表") }
    })
}

@Composable
internal fun ChangeLogDialog(logs: List<ChangeLog>, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("课表变动") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (log in logs) {
                Text("${stamp(log.at)}  ·  ${log.items.size} 处", fontSize = 13.sp,
                    fontWeight = FontWeight.Medium, color = colors.primary)
                ChangeList(log.items)
            }
            Text("以上变动已更新到本机课表，请以学校教务系统为准。", fontSize = 12.sp, lineHeight = 18.sp,
                color = colors.onSurfaceVariant)
        }
    }, confirmButton = { TextButton(onClick = close) { Text("知道了") } })
}
