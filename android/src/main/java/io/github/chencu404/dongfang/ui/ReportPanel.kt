package io.github.chencu404.dongfang.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.model.*
import java.time.LocalDateTime

@Composable
internal fun ProtectReport() {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val added = window != null && (window.attributes.flags and flag) == 0
        if (added) window?.addFlags(flag)
        onDispose { if (added) window?.clearFlags(flag) }
    }
}

@Composable
internal fun ReportPanel(
    kind: ReportKind, current: StudyTerm, term: StudyTerm, account: AccountView, sample: Boolean,
    now: LocalDateTime, table: Timetable?, maskGrades: Boolean, toggleMask: () -> Unit,
    select: (Int) -> Unit, refresh: () -> Unit
) {
    if (!sample) ProtectReport()
    var picker by remember { mutableStateOf(false) }
    val choices = remember(current, sample) { current.choices().let { if (sample) it.take(2) else it } }
    val report = if (sample) remember(kind, term, now.toLocalDate()) {
        exampleReport(kind, current, term, now.toLocalDate())
    } else account.report(kind, term)
    val grades = kind == ReportKind.GRADES
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (grades) "成绩查询" else "考试安排", fontWeight = FontWeight.Bold, fontSize = 24.sp)
            FilledTonalButton(onClick = { picker = true }, enabled = !account.busy,
                modifier = Modifier.testTag("termPicker"), shape = ButtonShape,
                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)) {
                Text(if (current == term) "本学期" else "切换学期", fontSize = 14.sp)
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(19.dp))
            }
        }
        Text(term.label, fontSize = 13.sp, color = colors.onSurfaceVariant)
    }
    if (picker) AlertDialog(onDismissRequest = { picker = false }, title = { Text("选择学期") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((index, item) in choices.withIndex()) {
                    val saved = account.report(kind, item)?.updated?.let { it > 0 } == true
                    Row(Modifier.fillMaxWidth().testTag("term$index").clickable {
                        picker = false
                        if (item != term) select(index)
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.label, color = if (item == term) colors.primary else colors.onSurface,
                                fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            val note = when {
                                item == current -> "本学期"
                                sample -> "示例"
                                saved -> "可离线查看"
                                account.connected -> "从教务查询"
                                else -> "本机暂无记录"
                            }
                            Text(note, fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                        if (term == item) Icon(Icons.Outlined.Check, "已选", tint = colors.primary)
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { picker = false }) { Text("关闭") } })

    val issue = report?.issue
    if (!sample && !account.busy && issue != null && account.connected) {
        Notice(issue.message, error = true, action = "重试", onClick = refresh)
    }
    when {
        report == null || report.updated == 0L && !sample -> Panel {
            Text(when {
                account.busy -> "正在查询${kind.title}…"
                !account.connected -> "当前学期暂无离线记录"
                issue != null -> "这次未能获取${kind.title}"
                else -> "本机还没有这一学期的记录"
            }, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (!account.busy && issue == null && account.connected) {
                TextButton(onClick = refresh) { Text("查询该学期${kind.title}") }
            }
        }
        report.empty -> Panel {
            Text(if (grades) "教务系统暂无成绩" else "教务系统暂无考试安排",
                fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("可以切换学期，或在学校发布后重新同步。", fontSize = 14.sp, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp))
            if (term == current && choices.size > 1) TextButton(enabled = !account.busy,
                onClick = { select(1) }) { Text("查看上一学期") }
        }
        grades -> GradePanel(report.grades, maskGrades, toggleMask)
        else -> ExamPanel(report.exams, now, issue != null, table?.takeIf { it.term.studyTerm == term })
    }
    if (!sample && report != null && report.updated > 0L) {
        Text("上次同步  ${stamp(report.updated)}  ·  北京时间", fontSize = 12.sp, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun DetailLine(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(70.dp), fontSize = 14.sp, color = colors.onSurfaceVariant)
        Text(value, Modifier.weight(1f), fontSize = 15.sp, color = colors.onSurface)
    }
}
