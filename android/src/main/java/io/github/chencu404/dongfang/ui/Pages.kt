package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.*
import java.time.LocalDate

/** Everything that opens above the tabs. The same name is used in the menu, in the title and in the search. */
internal enum class Page(val title: String, val icon: ImageVector, val inSample: Boolean = true) {
    TASKS("作业与待办", Glyphs.Tasks),
    SEARCH("搜索", Glyphs.Search),
    ADJUST("课程调整", Glyphs.Edit),
    TERMS("其他学期", Glyphs.Archive, false),
    CALENDAR("校历与倒计时", Glyphs.Calendar),
    STATS("课程统计", Glyphs.Stats),
    EXPORT("导出与壁纸", Glyphs.Image),
    FRIENDS("好友课表", Glyphs.Friends),
    ROOMS("空教室", Glyphs.Door, false),
    POWER("宿舍用电", Glyphs.Bolt),
    STYLE("外观与首页", Glyphs.Palette),
    PERIODS("作息与周表", Glyphs.Clock),
    WIDGETS("桌面组件", Glyphs.Widgets),
    DATA("备份与清理", Glyphs.Drive),
    DIAGNOSTICS("同步诊断", Glyphs.Pulse, false),
    LICENSES("开源许可", Glyphs.Code)
}

@Composable
internal fun PageHost(page: Page, scene: Scene, nav: Nav) {
    val table = scene.table
    when (page) {
        Page.TASKS -> TaskPage(scene, nav)
        Page.SEARCH -> SearchPage(scene, nav)
        Page.STYLE -> StylePage(scene, nav)
        Page.PERIODS -> PeriodPage(scene, nav)
        Page.WIDGETS -> WidgetPage(scene, nav)
        Page.DATA -> DataPage(scene, nav)
        Page.DIAGNOSTICS -> DiagnosticsPage(scene, nav)
        Page.TERMS -> TermsPage(scene, nav)
        Page.POWER -> PowerPage(scene, nav)
        Page.LICENSES -> LicensePage(nav)
        else -> if (table == null) Frame(page.title, nav.back) { NoTable(scene, scene.vm::sync) } else when (page) {
            Page.ADJUST -> AdjustPage(scene, table, nav)
            Page.CALENDAR -> CalendarPage(scene, table, nav)
            Page.STATS -> StatsPage(scene, table, nav)
            Page.EXPORT -> ExportPage(scene, table, nav)
            Page.FRIENDS -> FriendsPage(scene, table, nav)
            Page.ROOMS -> RoomsPage(scene, table, nav)
            else -> Unit
        }
    }
}

@Composable
private fun SearchPage(scene: Scene, nav: Nav) {
    var query by rememberSaveable { mutableStateOf("") }
    val reports = if (scene.sample) remember(scene.table, scene.today) {
        scene.table?.term?.studyTerm?.let { t -> ReportKind.entries.map { exampleReport(it, t, t, scene.today) } }.orEmpty()
    } else scene.account.reports
    val pages = Page.entries.filter { it != Page.SEARCH && (!scene.sample || it.inSample) }
    val hits = remember(query, scene.table, scene.personal, reports) {
        search(query, scene.table, scene.personal, reports, pages.map { it.title to it.name })
    }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = PageWidth).padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(nav.back, Modifier.testTag("back")) { Icon(Glyphs.Back, "返回") }
            SearchBox("课程、教师、教室、考试或待办", query, "searchField", Modifier.weight(1f), focus = true) { query = it }
        }
        Column(Modifier.weight(1f).widthIn(max = PageWidth).verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (query.isBlank()) Group("全部功能") {
                pages.forEachIndexed { i, page ->
                    if (i > 0) Line(52.dp)
                    ListRow(page.title, icon = page.icon, onClick = { nav.open(page) })
                }
            } else if (hits.isEmpty()) Blank("没有找到“${query.trim()}”", "换个说法试试，例如只输入教室编号。")
            for ((kind, items) in hits.groupBy { it.kind }) Group("${kind.title}　${items.size}") {
                for ((index, hit) in items.take(30).withIndex()) {
                    if (index > 0) Line()
                    ListRow(hit.title, hit.detail, tag = "hit${kind.name}$index", onClick = {
                        when (kind) {
                            HitKind.COURSE -> nav.edit(scene.personal.entries.firstOrNull { it.id == hit.target }
                                ?.let { Edit.Item(it, scene.today) } ?: Edit.Course(hit.target))
                            HitKind.GRADE -> nav.tab(2)
                            HitKind.EXAM -> nav.tab(3)
                            HitKind.TASK -> nav.open(Page.TASKS)
                            HitKind.CALENDAR -> nav.open(Page.CALENDAR)
                            HitKind.SETTING -> nav.open(Page.valueOf(hit.target))
                        }
                    })
                }
                if (items.size > 30) Caption("仅显示前 30 条，请输入更具体的内容。", Modifier.padding(16.dp, 10.dp))
            }
        }
    }
}

@Composable
private fun Undo(name: String, onClick: () -> Unit) = TextButton(onClick) { Text(name) }

@Composable
private fun AdjustPage(scene: Scene, table: Timetable, nav: Nav) {
    val vm = scene.vm
    val personal = scene.personal
    var adding by remember { mutableStateOf(false) }
    Frame(Page.ADJUST.title, nav.back) {
        Remark("这里的内容只保存在本机，与教务课表分开存放，同步后不会丢失。")
        val entries = personal.entries.filter { it.term == null || it.term == table.term.studyTerm }
        Group("个人课程与活动") {
            for (entry in entries) {
                ListRow(entry.name, entry.course?.let { "${it.weekday} ${it.sections}，${it.weekText}" }
                    ?: "${entry.date} ${entry.begin}–${entry.end}", value = entry.kind.title, onClick = { nav.edit(Edit.Item(entry, scene.today)) })
                Line()
            }
            ListRow("添加课程或活动", icon = Glyphs.Add, chevron = false, onClick = { nav.edit(Edit.Item(null, scene.today)) })
        }
        val names = table.courses.map { it.name }.distinct().sorted()
        if (names.isNotEmpty()) Group("教务课程的名称、备注和颜色") {
            names.forEachIndexed { i, name ->
                val style = personal.styles[name]
                if (i > 0) Line()
                val detail = listOfNotNull(style?.alias?.ifBlank { null }?.let { "显示为 $it" }, style?.note?.ifBlank { null },
                    "已隐藏".takeIf { style?.hidden == true }).joinToString("，")
                if (style?.hidden == true) ListRow(name, detail, onClick = { nav.edit(Edit.Course(name)) }) {
                    Undo("恢复显示") { vm.edit("已恢复显示") { it.with(name, style.copy(hidden = false)) } }
                } else ListRow(name, detail, onClick = { nav.edit(Edit.Course(name)) })
            }
        }
        Group("单次调课") {
            if (personal.moves.isEmpty()) Caption("在周课表长按课程，或点开课程后选“调整本次”。", Modifier.padding(16.dp))
            personal.moves.sortedBy { it.from }.forEachIndexed { i, move ->
                val active = table.lessons(LocalDate.parse(move.to), personal).any { it.move?.id == move.id }
                if (i > 0) Line()
                ListRow(move.name, "${dateText(LocalDate.parse(move.from))} 第 ${move.first} 节改到 ${dateText(LocalDate.parse(move.to))} 第 ${move.toFirst} 节" +
                    if (active) "" else "（原课程已不存在，未生效）") {
                    Undo("撤销") { vm.edit("已撤销调课") { p -> p.copy(moves = p.moves.filterNot { it.id == move.id }) } }
                }
            }
        }
        Group("停课与补课") {
            for (rule in personal.rules) {
                val day = LocalDate.parse(rule.date)
                ListRow(if (rule.source == null) "${longDate(day, scene.today)} 停课" else "${longDate(day, scene.today)} 补 ${dateText(LocalDate.parse(rule.source))} 的课",
                    rule.label) { Undo("撤销") { vm.edit("已撤销") { p -> p.copy(rules = p.rules - rule) } } }
                Line()
            }
            ListRow("添加停课或补课", icon = Glyphs.Add, chevron = false, onClick = { adding = true })
        }
    }
    if (adding) RuleForm(scene, table) { adding = false }
}

@Composable
private fun RuleForm(scene: Scene, table: Timetable, close: () -> Unit) {
    var target by remember { mutableStateOf(scene.today) }
    var makeup by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(scene.today.plusDays(1)) }
    var label by remember { mutableStateOf("") }
    val rule = if (makeup && source == target) null else DayRule(target.toString(), if (makeup) source.toString() else null, label.trim())
    FormSheet("停课与补课", close, rule?.let { { ->
        scene.vm.edit("已保存，今日和周课表已更新") { p -> p.with(it) }
        close()
    } }, label.isNotBlank() || target != scene.today) {
        Segments(listOf(false, true), makeup, { if (it) "补课" else "停课" }) { makeup = it }
        DateButton(if (makeup) "补课日期" else "停课日期", target) { target = it }
        if (makeup) DateButton("补哪天的课", source) { source = it }
        Field("说明（可选）", label, limit = 40) { label = it }
        if (rule == null) Text("补课日期不能与原日期相同。", color = colors.error, style = type.bodySmall)
        else {
            val preview = remember(rule, scene.personal, table) { table.lessons(target, scene.personal.with(rule)) }
            Notice("保存后当天课程：" + preview.joinToString("、") { "${it.begin} ${it.title}" }.ifBlank { "无" })
        }
    }
}

@Composable
private fun TermsPage(scene: Scene, nav: Nav) {
    val account = scene.account
    var shown by remember { mutableStateOf<StudyTerm?>(null) }
    var week by remember(shown) { mutableStateOf<Int?>(null) }
    var selected by remember { mutableStateOf<List<Session>>(emptyList()) }
    val table = account.terms.firstOrNull { it.term.studyTerm == shown }
    if (table != null) {
        androidx.activity.compose.BackHandler { shown = null }
        val exams = remember(account.reports, shown) { account.report(ReportKind.EXAMS, shown)?.exams.orEmpty().sittings() }
        val span = table.span()
        val open = (week ?: 1).coerceIn(span)
        Frame(table.weekLabel(open), { shown = null }, scroll = null) {
            Caption("${table.term.label}，只读" + if (table.term.source == CalendarSource.ESTIMATE) "。日期为推算值，周次和节次以教务为准。" else "",
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
            Box(Modifier.weight(1f)) {
                WeekPager(table, exams, scene.personal, scene.settings.week, span, open, scene.now, { week = it }, {}, WeekActions({ selected = it }))
            }
        }
        if (selected.isNotEmpty()) LessonSheet(selected, { selected = emptyList() })
        return
    }
    Frame(Page.TERMS.title, nav.back) {
        Remark("换学期时会自动存档。其他学期可以从教务读取一次，之后断网也能看。学校可能不开放历史学期，读取失败不影响当前课表。")
        val current = account.table?.term?.studyTerm
        Group {
            account.currentTerm?.choices().orEmpty().filter { it != current }.forEachIndexed { i, term ->
                val saved = account.terms.any { it.term.studyTerm == term }
                val ready = saved || account.connected && !account.busy
                if (i > 0) Line()
                ListRow(term.label, if (saved) "已存档，可离线查看" else "尚未读取", value = if (saved) "" else "读取", enabled = ready,
                    onClick = { if (saved) shown = term else scene.vm.openTerm(term) { shown = term } })
            }
        }
    }
}

@Composable
private fun CalendarPage(scene: Scene, table: Timetable, nav: Nav) {
    val vm = scene.vm
    var adding by remember { mutableStateOf(false) }
    Frame(Page.CALENDAR.title, nav.back) {
        Panel {
            Heading(table.term.label)
            Caption("第 1 周从 ${table.term.firstDay} 开始，共 ${table.weeks} 周，今天是${table.weekLabel(table.term.week(scene.today))}。", Modifier.padding(top = 4.dp))
        }
        Group("倒计时") {
            for (item in upcoming(scene.today, scene.personal, scene.exams, table)) {
                val text = daysText(scene.today, item.date)
                if (item.id == null) ListRow(item.title, longDate(item.date), value = text)
                else ListRow(item.title, longDate(item.date)) {
                    Text(text, style = type.bodyMedium, color = colors.onSurfaceVariant)
                    IconButton({ vm.edit("已删除“${item.title}”") { p -> p.copy(countdowns = p.countdowns.filterNot { it.id == item.id }) } }) {
                        Icon(Glyphs.Trash, "删除 ${item.title}", Modifier.size(19.dp), tint = colors.onSurfaceVariant)
                    }
                }
                Line()
            }
            ListRow("添加倒计时", icon = Glyphs.Add, tag = "addCountdown", chevron = false, onClick = { adding = true })
        }
        Group("2027 年法定节假日") {
            Caption("来自国务院办公厅通知（国办发明电〔2026〕10 号）。学校的停课和补课另行通知，确认后再设为停课。",
                Modifier.padding(16.dp, 12.dp))
            for (holiday in holidays.filter { it.to >= scene.today }) {
                val days = holiday.days.map { it.toString() }
                val applied = scene.personal.rules.any { it.date in days && it.label == holiday.name }
                Line()
                ListRow(holiday.name, dateText(holiday.from) + (if (holiday.to != holiday.from) "–${dateText(holiday.to)}" else "") +
                    if (holiday.workdays.isEmpty()) "" else "，调休上班 " + holiday.workdays.joinToString("、", transform = ::dateText)) {
                    Undo(if (applied) "取消停课" else "设为停课") {
                        if (applied) vm.edit("已取消") { p -> p.copy(rules = p.rules.filterNot { it.date in days && it.label == holiday.name }) }
                        // An arrangement the user entered by hand for one of these days is kept.
                        else vm.edit("已设为停课") { p -> days.filter { d -> p.rules.none { it.date == d } }
                            .fold(p) { acc, d -> acc.with(DayRule(d, null, holiday.name)) } }
                    }
                }
            }
        }
    }
    if (adding) {
        var title by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(scene.today.plusDays(7)) }
        FormSheet("添加倒计时", { adding = false }, if (title.isBlank()) null else ({
            val item = Countdown(newId(), title.trim(), date.toString())
            vm.edit("已添加") { it.copy(countdowns = it.countdowns + item) }
            adding = false
        }), title.isNotBlank()) {
            Field("名称", title, "countdownName", limit = 100, focus = true) { title = it }
            DateButton("日期", date) { date = it }
        }
    }
}

@Composable
private fun StatsPage(scene: Scene, table: Timetable, nav: Nav) {
    val stats = remember(table, scene.personal, scene.now) { table.stats(scene.personal, scene.now) }
    Frame(Page.STATS.title, nav.back) {
        Panel {
            val part = if (stats.total == 0) 0f else stats.finished.toFloat() / stats.total
            Heading("已上 ${stats.finished} 次课，还剩 ${stats.total - stats.finished} 次")
            Progress(part, "学期进度 ${(part * 100).toInt()}%", Modifier.padding(vertical = 11.dp))
            Caption("共 ${stats.hours} 节，分布在 ${stats.teachingDays} 天。早课（第 1 节开始）${stats.early} 次，晚课（第 9 节及以后）${stats.evening} 次。" +
                (stats.busiest?.let { "周${weekdayNames[it - 1]}课最多。" } ?: "") + "已计入停课、补课和单次调课，不含隐藏的课程。")
        }
        if (stats.courses.isNotEmpty()) Panel {
            Heading("各门课还剩多少次")
            for (course in stats.courses) Column(Modifier.padding(top = 13.dp)) {
                Row(Modifier.padding(bottom = 6.dp)) {
                    Text(course.name, Modifier.weight(1f), style = type.bodyLarge)
                    Text(if (course.left == 0) "已结课" else "剩 ${course.left} / ${course.total}", style = type.bodyMedium, color = colors.onSurfaceVariant)
                }
                Progress(course.finished.toFloat() / course.total, "${course.name} 已上 ${course.finished} 次，共 ${course.total} 次")
            }
        }
        ReviewImagePanel(scene, table, stats)
    }
}
