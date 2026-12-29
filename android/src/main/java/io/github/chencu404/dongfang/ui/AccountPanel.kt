package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
internal fun AccountPanel(vm: CampusViewModel, account: AccountView, sample: Boolean,
                          table: Timetable?, review: (Pending) -> Unit, showChanges: () -> Unit,
                          calendar: () -> Unit) {
    var logout by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.AccountCircle, null, tint = colors.primary, modifier = Modifier.size(42.dp))
            Column {
                Text(if (sample) "示例账号" else "学号 ${account.masked}",
                    fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(when {
                    sample -> "未连接教务系统"
                    !account.connected -> "离线查看 · 需要重新登录"
                    else -> "教务系统已连接"
                }, fontSize = 13.sp, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(onClick = { if (sample || !account.connected) vm.showLogin() else vm.sync() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = ButtonShape, enabled = !account.busy) {
            Text(when {
                sample -> "登录并同步教务数据"
                !account.connected -> "重新登录"
                account.busy -> "正在同步…"
                else -> "立即同步"
            })
        }
    }
    if (!sample) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("自动同步教务数据", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text("课表、本学期成绩和考试约每 6 小时更新，打开应用时也会检查。",
                        color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 20.sp)
                }
                Switch(checked = account.automatic, onCheckedChange = { vm.automatic(it) },
                    enabled = !account.busy && account.connected)
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant)
            val pending = account.pending
            Text("课表　${stamp(account.updated)}${if (pending != null) " · 新结果未采用" else ""}", fontSize = 14.sp,
                color = if (pending != null) colors.error else colors.onSurface)
            for (kind in ReportKind.entries) {
                val report = account.report(kind)
                val status = when {
                    report?.issue != null && report.updated > 0 -> " · 显示缓存"
                    report?.issue != null -> " · 查询失败"
                    report != null && report.updated > 0 && report.empty -> " · 暂无记录"
                    else -> ""
                }
                Text("${kind.title}　${stamp(report?.updated ?: 0L)}$status", fontSize = 14.sp,
                    color = if (report?.issue != null) colors.error else colors.onSurface)
            }
            if (account.issue != null && account.attempted > 0) {
                Text("上次尝试　${stamp(account.attempted)}", fontSize = 14.sp)
            }
        }
    }
    if (table != null) {
        Panel {
            Text(table.term.label, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(8.dp))
            Text("第 1 周周一　${table.term.firstDay}", fontSize = 14.sp)
            Text("已收录 ${table.courses.map { it.name }.distinct().size} 门课程，${table.courses.size} 条排课",
                color = colors.onSurfaceVariant, fontSize = 13.sp)
            if (!sample) {
                account.pending?.let { pending ->
                    TextButton(onClick = { review(pending) }) {
                        Icon(Icons.Outlined.Info, null, Modifier.size(17.dp))
                        Text(" 核对未采用的新课表")
                    }
                }
                if (account.changes.isNotEmpty()) TextButton(onClick = showChanges) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(17.dp))
                    Text(" 查看课表变动记录")
                }
                TextButton(onClick = calendar, enabled = !account.busy) {
                    Icon(Icons.Outlined.Edit, null, Modifier.size(17.dp))
                    Text(" 校准开学日期")
                }
            }
        }
    }
    Panel {
        Text("数据与隐私", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("仅与学校教务系统通信。密码不保存，会话、个人课表、成绩和考试加密存放在本机。退出后本机记录将清除。",
            Modifier.padding(top = 8.dp), color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 21.sp)
        TextButton(onClick = { help = true }) { Text("登录帮助") }
        if (!sample) OutlinedButton(onClick = { logout = true }, shape = ButtonShape,
            enabled = !account.busy, modifier = Modifier.fillMaxWidth()) {
            Text("退出并清除本机数据", color = colors.error)
        }
    }
    if (logout) SignOutDialog({ logout = false }) { vm.logout(); logout = false }
    if (help) LoginHelp { help = false }
}

@Composable
internal fun SignOutDialog(close: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("清除本机记录？") }, text = {
        Text("本机登录状态、课表、成绩、考试和校准日期将被清除。学校教务系统内的数据不受影响。")
    }, dismissButton = { TextButton(onClick = close) { Text("取消") } },
        confirmButton = { TextButton(onClick = confirm) { Text("确认清除", color = colors.error) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarDialog(term: Term, close: () -> Unit, onDay: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = term.monday.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = term.year..term.year + 1,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).dayOfWeek.value == 1
        })
    DatePickerDialog(onDismissRequest = close, confirmButton = {
        TextButton(onClick = {
            state.selectedDateMillis?.let { onDay(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
        }, enabled = state.selectedDateMillis != null) { Text("确定") }
    }, dismissButton = { TextButton(onClick = close) { Text("取消") } }) {
        DatePicker(state, title = { Text("选择第一教学周的周一", Modifier.padding(start = 24.dp, top = 16.dp)) },
            showModeToggle = false)
    }
}
