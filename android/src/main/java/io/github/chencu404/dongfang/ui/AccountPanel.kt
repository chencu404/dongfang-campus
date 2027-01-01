package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.BuildConfig
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.UpdateState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.SharedFlow

@Composable
internal fun MineTab(scene: Scene, nav: Nav, review: (Pending) -> Unit, showChanges: () -> Unit, calendar: () -> Unit, again: SharedFlow<Unit>,
                     update: UpdateState, showUpdate: () -> Unit) {
    val vm = scene.vm
    val account = scene.account
    val sample = scene.sample
    var asking by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(again) { again.collect { scroll.animateScrollTo(0) } }
    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        TitleBar("我的", Modifier.widthIn(max = PageWidth + 16.dp)) {
            IconButton({ nav.open(Page.SEARCH) }, Modifier.testTag("page${Page.SEARCH.name}")) { Icon(Glyphs.Search, "搜索") }
        }
        Column(Modifier.weight(1f).widthIn(max = PageWidth).verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Mascot(68.dp)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(if (sample) "示例账号" else "学号 ${account.masked}", style = type.titleLarge)
                        Text(when {
                            sample -> "未连接教务系统"
                            !account.connected -> "登录已过期，可以离线查看"
                            else -> "教务系统已连接"
                        }, style = type.bodyMedium, color = if (!sample && !account.connected) colors.error else colors.onSurfaceVariant)
                    }
                }
                Button({ if (sample || !account.connected) vm.showLogin() else vm.sync() },
                    Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 48.dp), !account.busy, ButtonShape) {
                    Text(when {
                        sample -> "登录并同步教务数据"
                        !account.connected -> "重新登录"
                        account.busy -> "正在同步…"
                        else -> "立即同步"
                    }, style = type.titleSmall)
                }
            }
            val tools = listOf(Page.TASKS, Page.ADJUST, Page.CALENDAR, Page.STATS, Page.FRIENDS, Page.EXPORT, Page.ROOMS, Page.TERMS)
                .filter { !sample || it.inSample }
            Surface(shape = CardShape, color = colors.surface) {
                Column(Modifier.padding(8.dp)) {
                    for (line in tools.chunked(4)) Row {
                        for (page in line) Deed(page.icon, page.title, Modifier.weight(1f), "page${page.name}") { nav.open(page) }
                        repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Line(8.dp)
                    Box(Modifier.padding(top = 4.dp).clip(ButtonShape)) {
                        ListRow(Page.POWER.title, icon = Page.POWER.icon, tag = "page${Page.POWER.name}", onClick = { nav.open(Page.POWER) },
                            value = if (scene.power.room == null) "选择宿舍" else scene.power.meter?.left?.let { "剩 ${amount(it)} 度" }.orEmpty())
                    }
                }
            }
            if (!sample) SyncGroup(scene, nav, review, showChanges, calendar)
            Group("设置") {
                listOf(Page.STYLE, Page.PERIODS, Page.WIDGETS, Page.DATA).forEachIndexed { i, page ->
                    if (i > 0) Line(52.dp)
                    ListRow(page.title, icon = page.icon, tag = "page${page.name}", onClick = { nav.open(page) })
                }
            }
            Group("帮助") {
                if (!sample) {
                    ListRow(Page.DIAGNOSTICS.title, icon = Page.DIAGNOSTICS.icon, tag = "page${Page.DIAGNOSTICS.name}", onClick = { nav.open(Page.DIAGNOSTICS) })
                    Line(52.dp)
                }
                ListRow("检查更新", icon = Glyphs.Save, tag = "checkUpdate", onClick = showUpdate,
                    value = update.available?.let { "有新版本 ${it.version}" } ?: BuildConfig.VERSION_NAME)
                Line(52.dp)
                ListRow("登录帮助", icon = Glyphs.Help, onClick = { asking = "help" })
                Line(52.dp)
                ListRow("数据与隐私", icon = Glyphs.Shield, onClick = { asking = "privacy" })
                Line(52.dp)
                ListRow(Page.LICENSES.title, icon = Page.LICENSES.icon, tag = "page${Page.LICENSES.name}", onClick = { nav.open(Page.LICENSES) })
            }
            if (!sample) Group {
                ListRow("更换教务账号", icon = Glyphs.Swap, enabled = !account.busy, onClick = { asking = "change" })
                Line(52.dp)
                ListRow("退出并清除本机数据", icon = Glyphs.Leave, danger = true, enabled = !account.busy, onClick = { asking = "leave" })
            }
            Text("东方晓课 Eastlight ${BuildConfig.VERSION_NAME}\n独立开发，不是学校官方应用", Modifier.fillMaxWidth(), style = type.labelMedium,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
    val close = { asking = "" }
    when (asking) {
        "leave" -> SignOutDialog(close) { vm.logout(); close() }
        "change" -> SwitchDialog(close) { vm.logout(keepEdits = true); close() }
        "help" -> LoginHelp(close)
        "privacy" -> PrivacySheet(close)
    }
}

@Composable
private fun SyncGroup(scene: Scene, nav: Nav, review: (Pending) -> Unit, showChanges: () -> Unit, calendar: () -> Unit) {
    val vm = scene.vm
    val account = scene.account
    Group("教务数据") {
        SwitchRow("自动同步", account.automatic, "约每 6 小时一次，打开应用时也会检查", "accountSync", Glyphs.Sync,
            enabled = !account.busy && account.connected, inset = 16.dp) { vm.automatic(it) }
        Line(52.dp)
        SwitchRow("保持登录", account.kept, if (account.kept) "密码加密存在本机，过期后自动重新登录" else "登录过期后需要手动登录",
            "accountKeep", Glyphs.Lock, enabled = !account.busy, inset = 16.dp) { if (it) vm.showLogin(keep = true) else vm.forgetLogin() }
        val pending = account.pending
        Line(52.dp)
        ListRow("课表", if (pending != null) "新结果未采用" else scene.table?.let { t ->
            "${t.courses.map { it.name }.distinct().size} 门课程，${t.courses.size} 条排课" }.orEmpty(), Glyphs.Week, stamp(account.updated), onClick = { nav.tab(1) })
        for (kind in ReportKind.entries) {
            val report = account.report(kind)
            Line(52.dp)
            ListRow(kind.title, when {
                report?.issue != null && report.updated > 0 -> "这次没有更新，显示上次记录"
                report?.issue != null -> "查询失败"
                report != null && report.updated > 0 && report.empty -> "暂无记录"
                else -> ""
            }, if (kind == ReportKind.GRADES) Glyphs.Grades else Glyphs.Exams, stamp(report?.updated ?: 0L), onClick = { nav.tab(kind.ordinal + 2) })
        }
        if (account.issue != null && account.attempted > 0) Caption("上次尝试 ${stamp(account.attempted)}", Modifier.padding(start = 52.dp, bottom = 10.dp))
        if (pending != null) {
            Line(52.dp)
            ListRow("核对未采用的新课表", icon = Glyphs.Warning, onClick = { review(pending) })
        }
        if (account.changes.isNotEmpty()) {
            Line(52.dp)
            ListRow("查看课表变动记录", icon = Glyphs.Clock, onClick = showChanges)
        }
        scene.table?.let { table ->
            Line(52.dp)
            ListRow("校准开学日期", icon = Glyphs.Calendar, value = longDate(table.term.monday, scene.today), enabled = !account.busy, onClick = calendar)
        }
    }
}

@Composable
private fun PrivacySheet(close: () -> Unit) = Sheet("数据与隐私", close) {
    IconLine(Glyphs.Shield, "教务数据只与学校系统通信", "登录信息通过 HTTPS 直接发送至 jw.hljeu.edu.cn。")
    IconLine(Glyphs.Sync, "密码默认不保存", "打开“保持登录”后，密码会加密存放在本机，只用于登录过期时重新登录。关闭开关、退出或更换账号时删除，不会进入备份。")
    IconLine(Glyphs.Lock, "记录加密存放在本机", "包括登录会话、课表、成绩、考试和个人内容。待办附件和背景图片放在应用私有目录，未另行加密。")
    IconLine(Glyphs.Place, "不读取手机定位", "天气默认关闭，开启后只向 Open-Meteo 发送学校所在区域的固定坐标。")
    IconLine(Glyphs.Bolt, "用电查询只发送房间编号", "选择宿舍后才会访问学校的用电查询网站。该网站不支持加密连接，请求不含学号和登录信息。所选宿舍和用电记录加密存放在本机，不会进入备份，退出或更换账号时清除。")
    IconLine(Glyphs.Save, "检查更新时访问 GitHub", "每天最多一次，可以在“检查更新”中关闭。请求不含学号、教务数据或设备信息，GitHub 能看到网络地址。")
    IconLine(Glyphs.Leave, "退出后清除", "教务和个人记录会清除，外观设置和背景图片保留。")
}

@Composable
internal fun SignOutDialog(close: () -> Unit, confirm: () -> Unit) {
    AlertDialog(close, title = { Text("清除本机记录？") }, text = {
        Text("本机登录状态、课表、成绩和考试，以及本机所有账号的个人课程、备注、待办、附件和宿舍用电记录都将被清除，无法恢复。需要保留时请先在“备份与清理”中导出。学校教务系统内的数据不受影响。")
    }, dismissButton = { TextButton(close) { Text("取消") } },
        confirmButton = { TextButton(confirm) { Text("确认清除", color = colors.error) } })
}

@Composable
private fun SwitchDialog(close: () -> Unit, confirm: () -> Unit) {
    AlertDialog(close, title = { Text("更换教务账号？") }, text = {
        Text("当前账号的登录状态、课表、成绩、考试、其他学期存档和宿舍用电记录会从本机清除，需要时可重新同步。\n\n" +
            "个人课程、备注、调课和待办会加密留在本机，新账号看不到，用原账号重新登录后恢复。")
    }, dismissButton = { TextButton(close) { Text("取消") } },
        confirmButton = { TextButton(confirm) { Text("退出并更换") } })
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
    DatePickerDialog(close, confirmButton = {
        TextButton({
            state.selectedDateMillis?.let { onDay(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
        }, enabled = state.selectedDateMillis != null) { Text("确定") }
    }, dismissButton = { TextButton(close) { Text("取消") } }) {
        DatePicker(state, title = { Text("选择第一教学周的周一", Modifier.padding(start = 24.dp, top = 16.dp)) },
            showModeToggle = false)
    }
}
