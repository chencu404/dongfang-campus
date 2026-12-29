package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDate

internal enum class Page(val title: String, val detail: String, val inSample: Boolean = true) {
    TASKS("作业与待办", "截止、重复、附件"),
    SEARCH("搜索", "课程、教室、考试"),
    ADJUST("个人课程与调整", "加课、隐藏、停补课"),
    TERMS("其他学期课表", "只读查看，离线回看", false),
    CALENDAR("校历与倒计时", "节假日、重要日期"),
    STATS("课程统计与回顾", "剩余课次、学期长图"),
    EXPORT("导出与壁纸", "图片、日历文件"),
    FRIENDS("好友课表", "共同空闲时间"),
    ROOMS("空教室", "按周次和节次查询", false),
    STYLE("外观与首页", "主题、背景、模块"),
    PERIODS("作息与周表", "自定时段、显示内容"),
    WIDGETS("桌面组件", "样式与添加方法"),
    DATA("备份与清理", "迁移设置、清理缓存"),
    DIAGNOSTICS("同步诊断", "同步记录与报告", false)
}

@Composable
internal fun ToolGrid(sample: Boolean, open: (Page) -> Unit) {
    Panel {
        Heading("校园工具")
        for (row in Page.entries.filter { !sample || it.inSample }.chunked(2)) {
            Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                for (page in row) Surface({ open(page) }, Modifier.weight(1f).testTag("page${page.name}"),
                    shape = ButtonShape, color = colors.surfaceVariant) {
                    Column(Modifier.padding(13.dp)) {
                        Text(page.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(page.detail, fontSize = 12.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun PageHost(page: Page, scene: Scene, back: () -> Unit, open: (Page) -> Unit, showTab: (Int) -> Unit,
                      edit: (Edit) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(back, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        Text(page.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
    val table = scene.table
    when (page) {
        Page.TASKS -> TaskPage(scene)
        Page.SEARCH -> SearchPage(scene, open, showTab, edit)
        Page.STYLE -> StylePage(scene)
        Page.PERIODS -> PeriodPage(scene)
        Page.WIDGETS -> WidgetPage(scene)
        Page.DATA -> DataPage(scene)
        Page.DIAGNOSTICS -> DiagnosticsPage(scene)
        Page.TERMS -> TermsPage(scene)
        else -> if (table == null) Panel { Text("同步课表后可以使用。") } else when (page) {
            Page.ADJUST -> AdjustPage(scene, table, edit)
            Page.CALENDAR -> CalendarPage(scene, table)
            Page.STATS -> StatsPage(scene, table)
            Page.EXPORT -> ExportPage(scene, table)
            Page.FRIENDS -> FriendsPage(scene, table)
            Page.ROOMS -> RoomsPage(scene, table)
            else -> Unit
        }
    }
}

@Composable
private fun SearchPage(scene: Scene, open: (Page) -> Unit, showTab: (Int) -> Unit, edit: (Edit) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val reports = if (scene.sample) remember(scene.table, scene.today) {
        scene.table?.term?.studyTerm?.let { t -> ReportKind.entries.map { exampleReport(it, t, t, scene.today) } }.orEmpty()
    } else scene.account.reports
    Field("搜索课程、教师、教室、考试、待办或功能", query, "searchField") { query = it }
    val hits = remember(query, scene.table, scene.personal, reports) {
        search(query, scene.table, scene.personal, reports, Page.entries.filter { !scene.sample || it.inSample }.map { it.title to it.name })
    }
    if (query.isNotBlank() && hits.isEmpty()) Panel { Text("没有找到“${query.trim()}”。") }
    for ((kind, items) in hits.groupBy { it.kind }) Panel {
        Heading("${kind.title} · ${items.size}")
        for ((index, hit) in items.take(30).withIndex()) {
            if (index != 0) HorizontalDivider(color = colors.outlineVariant)
            Column(Modifier.fillMaxWidth().testTag("hit${kind.name}$index").clickable {
                when (kind) {
                    HitKind.COURSE -> scene.personal.entries.firstOrNull { it.id == hit.target }
                        ?.let { edit(Edit.Item(it, scene.today)) } ?: edit(Edit.Course(hit.target))
                    HitKind.GRADE -> showTab(2)
                    HitKind.EXAM -> showTab(3)
                    HitKind.TASK -> open(Page.TASKS)
                    HitKind.CALENDAR -> open(Page.CALENDAR)
                    HitKind.SETTING -> open(Page.valueOf(hit.target))
                }
            }.padding(vertical = 10.dp)) {
                Text(hit.title, fontWeight = FontWeight.SemiBold)
                Caption(hit.detail)
            }
        }
        if (items.size > 30) Caption("仅显示前 30 条，请输入更具体的内容。")
    }
}

@Composable
private fun AdjustPage(scene: Scene, table: Timetable, edit: (Edit) -> Unit) {
    val vm = scene.vm
    val personal = scene.personal
    Caption("以下内容只保存在本机，与教务课表分开存放，同步后不会丢失。")
    Panel {
        Heading("个人课程与活动")
        val entries = personal.entries.filter { it.term == null || it.term == table.term.studyTerm }
        if (entries.isEmpty()) Caption("还没有添加。", Modifier.padding(top = 6.dp))
        for (entry in entries) Row(Modifier.fillMaxWidth().clickable { edit(Edit.Item(entry, scene.today)) }
            .padding(vertical = 9.dp)) {
            Column(Modifier.weight(1f)) {
                Text(entry.name, fontWeight = FontWeight.SemiBold)
                Caption(entry.course?.let { "${it.weekday} ${it.sections} · ${it.weekText}" }
                    ?: "${entry.date} ${entry.begin}–${entry.end}")
            }
            Caption(entry.kind.title)
        }
        Button({ edit(Edit.Item(null, scene.today)) }, shape = ButtonShape) { Text("添加") }
    }
    Panel {
        Heading("课程备注与隐藏")
        for (name in table.courses.map { it.name }.distinct().sorted()) {
            val style = personal.styles[name]
            Row(Modifier.fillMaxWidth().clickable { edit(Edit.Course(name)) }.padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.Medium)
                    val info = listOfNotNull(style?.alias?.ifBlank { null }?.let { "显示为 $it" }, style?.note?.ifBlank { null })
                    if (info.isNotEmpty()) Caption(info.joinToString(" · "))
                }
                if (style?.hidden == true) TextButton({
                    vm.edit("已恢复显示") { it.with(name, style.copy(hidden = false)) }
                }) { Text("恢复显示") } else Caption("编辑")
            }
        }
    }
    Panel {
        Heading("单次调课")
        if (personal.moves.isEmpty()) Caption("在周课表长按课程，或在课程详情中点“调整本次”。", Modifier.padding(top = 6.dp))
        for (move in personal.moves.sortedBy { it.from }) {
            val active = table.lessons(LocalDate.parse(move.to), personal).any { it.move?.id == move.id }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(move.name, fontWeight = FontWeight.Medium)
                    Caption("${move.from} 第 ${move.first} 节 → ${move.to} 第 ${move.toFirst} 节" +
                        if (active) "" else "（原课程已不存在，未生效）")
                }
                TextButton({ vm.edit("已撤销调课") { p -> p.copy(moves = p.moves.filterNot { it.id == move.id }) } }) { Text("撤销") }
            }
        }
    }
    RulePanel(scene, table)
}

@Composable
private fun RulePanel(scene: Scene, table: Timetable) {
    val vm = scene.vm
    var target by remember { mutableStateOf(scene.today) }
    var makeup by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(scene.today.plusDays(1)) }
    var label by remember { mutableStateOf("") }
    Panel {
        Heading("停课与补课")
        for (rule in scene.personal.rules) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (rule.source == null) "${rule.date} 停课" else "${rule.date} 补 ${rule.source} 的课")
                if (rule.label.isNotBlank()) Caption(rule.label)
            }
            TextButton({ vm.edit("已撤销") { p -> p.copy(rules = p.rules - rule) } }) { Text("撤销") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choices(listOf(false, true), makeup, { if (it) "补课" else "停课" }) { makeup = it }
            DateButton("日期", target) { target = it }
            if (makeup) DateButton("补哪天的课", source) { source = it }
            Field("说明（可选）", label, limit = 40) { label = it }
            val valid = !makeup || source != target
            if (valid) {
                val rule = DayRule(target.toString(), if (makeup) source.toString() else null, label.trim())
                val preview = remember(rule, scene.personal, table) { table.lessons(target, scene.personal.with(rule)) }
                Caption("保存后当天课程：" + preview.joinToString("、") { "${it.begin} ${it.title}" }.ifBlank { "无" })
                Button({ vm.edit("已保存，今日和周课表已更新") { it.with(rule) }; label = "" }, shape = ButtonShape) { Text("保存") }
            } else Text("补课日期不能与原日期相同。", color = colors.error, fontSize = 13.sp)
        }
    }
}

@Composable
private fun TermsPage(scene: Scene) {
    val account = scene.account
    var shown by remember { mutableStateOf<StudyTerm?>(null) }
    var week by remember(shown) { mutableStateOf<Int?>(null) }
    var selected by remember { mutableStateOf<List<Session>>(emptyList()) }
    val table = account.terms.firstOrNull { it.term.studyTerm == shown }
    if (table != null) {
        TextButton({ shown = null }) { Text("选择其他学期") }
        Notice("只读预览，不影响当前课表。" + if (table.term.source == CalendarSource.ESTIMATE) "日期为推算值，周次和节次以教务为准。" else "")
        val exams = remember(account.reports, shown) { account.report(ReportKind.EXAMS, shown)?.exams.orEmpty().sittings() }
        WeekPanel(table, exams, scene.personal, scene.settings.week, table.span(), week ?: 1, scene.today,
            { week = it }, {}, { selected = it }, { _, _ -> }, null)
        if (selected.isNotEmpty()) AlertDialog({ selected = emptyList() }, title = { Text("课程详情") }, text = {
            Column { for (s in selected) {
                Text(s.lesson.title, fontWeight = FontWeight.Bold)
                Caption("${s.lesson.course.weekday} ${s.lesson.course.sections} · ${s.lesson.course.weekText}\n" +
                    "${s.lesson.course.room} ${s.lesson.course.teacher}")
            } }
        }, confirmButton = { TextButton({ selected = emptyList() }) { Text("关闭") } })
        return
    }
    Caption("换学期时会自动存档。其他学期可从教务读取一次，之后断网也能看。学校可能不开放历史学期，读取失败不影响当前课表。")
    Panel {
        val current = account.table?.term?.studyTerm
        for (term in account.currentTerm?.choices().orEmpty()) {
            if (term == current) continue
            val saved = account.terms.any { it.term.studyTerm == term }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(term.label, fontSize = 15.sp)
                    Caption(if (saved) "已存档，可离线查看" else "尚未读取")
                }
                TextButton({ if (saved) shown = term else scene.vm.openTerm(term) { shown = term } },
                    enabled = saved || account.connected && !account.busy) { Text(if (saved) "查看" else "读取") }
            }
        }
    }
}

@Composable
private fun CalendarPage(scene: Scene, table: Timetable) {
    val vm = scene.vm
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(scene.today.plusDays(7)) }
    Panel {
        Heading("${table.term.label}")
        Caption("第 1 周从 ${table.term.firstDay} 开始，共 ${table.weeks} 周，今天是 ${table.weekLabel(table.term.week(scene.today))}。",
            Modifier.padding(top = 5.dp))
        for (item in upcoming(scene.today, scene.personal, scene.exams, table)) Row(Modifier.padding(top = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, fontWeight = FontWeight.Medium)
                Caption("${item.date} 周${weekdayNames[item.date.dayOfWeek.value - 1]}")
            }
            Text(daysText(scene.today, item.date), color = colors.primary, fontWeight = FontWeight.SemiBold)
            if (item.id != null) TextButton({
                vm.edit("已删除") { p -> p.copy(countdowns = p.countdowns.filterNot { it.id == item.id }) }
            }) { Text("删除") }
        }
    }
    Panel {
        Heading("添加倒计时")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("名称", title, "countdownName", limit = 100) { title = it }
            DateButton("日期", date) { date = it }
            Button({
                val item = Countdown(newId(), title.trim(), date.toString())
                vm.edit("已添加") { it.copy(countdowns = it.countdowns + item) }
                title = ""
            }, enabled = title.isNotBlank(), shape = ButtonShape) { Text("添加") }
        }
    }
    Panel {
        Heading("2027 年法定节假日")
        Caption("来自国务院办公厅通知（国办发明电〔2026〕10 号）。学校的停课和补课另行通知，确认后再点“设为停课”。",
            Modifier.padding(vertical = 6.dp))
        for (holiday in holidays.filter { it.to >= scene.today }) {
            val days = holiday.days.map { it.toString() }
            val applied = scene.personal.rules.any { it.date in days && it.label == holiday.name }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(holiday.name, fontWeight = FontWeight.Medium)
                    Caption(dateText(holiday.from) + (if (holiday.to != holiday.from) "–${dateText(holiday.to)}" else "") +
                        if (holiday.workdays.isEmpty()) "" else "，调休上班 " + holiday.workdays.joinToString("、", transform = ::dateText))
                }
                TextButton({
                    if (applied) vm.edit("已取消") { p -> p.copy(rules = p.rules.filterNot { it.date in days && it.label == holiday.name }) }
                    // An arrangement the user entered by hand for one of these days is kept.
                    else vm.edit("已设为停课") { p -> days.filter { d -> p.rules.none { it.date == d } }
                        .fold(p) { acc, d -> acc.with(DayRule(d, null, holiday.name)) } }
                }) { Text(if (applied) "取消停课" else "设为停课") }
            }
        }
    }
}

@Composable
private fun StatsPage(scene: Scene, table: Timetable) {
    val stats = remember(table, scene.personal, scene.now) { table.stats(scene.personal, scene.now) }
    Panel {
        Heading("学期进度")
        val part = if (stats.total == 0) 0f else stats.finished.toFloat() / stats.total
        LinearProgressIndicator({ part }, Modifier.fillMaxWidth().padding(vertical = 10.dp))
        Text("已上 ${stats.finished} 次，还剩 ${stats.total - stats.finished} 次", fontWeight = FontWeight.SemiBold)
        Caption("共 ${stats.hours} 节，分布在 ${stats.teachingDays} 天。早课（第 1 节开始）${stats.early} 次，晚课（第 9 节及以后）${stats.evening} 次。" +
            (stats.busiest?.let { "周${weekdayNames[it - 1]}课最多。" } ?: ""), Modifier.padding(top = 5.dp))
        Caption("已计入停课、补课和单次调课，不含隐藏的课程。")
    }
    Panel {
        Heading("剩余课次")
        for (course in stats.courses) Column(Modifier.padding(top = 10.dp)) {
            Row {
                Text(course.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Text("剩 ${course.left} / ${course.total}", textAlign = TextAlign.End, fontSize = 14.sp)
            }
            LinearProgressIndicator({ course.finished.toFloat() / course.total }, Modifier.fillMaxWidth().padding(top = 5.dp))
        }
    }
    ReviewImagePanel(scene, table, stats)
}
