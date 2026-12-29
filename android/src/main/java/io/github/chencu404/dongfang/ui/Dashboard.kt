package io.github.chencu404.dongfang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val names = listOf("今日", "周课表", "成绩", "考试", "我的")
private val icons = listOf(Icons.Outlined.Home, Icons.Outlined.DateRange, Icons.AutoMirrored.Outlined.List,
    Icons.Outlined.Edit, Icons.Outlined.Person)
internal val weekdayNames = "一二三四五六日"
internal fun dateText(date: LocalDate) = "${date.monthValue}月${date.dayOfMonth}日"
internal fun stamp(time: Long): String = when (time) {
    0L -> "尚未同步"
    else -> Instant.ofEpochMilli(time).atZone(beijing)
        .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA))
}

/** Everything a page may need, taken from one consistent moment. */
internal data class Scene(
    val vm: CampusViewModel, val account: AccountView, val table: Timetable?, val exams: List<Sitting>,
    val personal: Personal, val settings: Settings, val sample: Boolean, val now: LocalDateTime
) {
    val today: LocalDate get() = now.toLocalDate()
}

@Composable
internal fun Dashboard(vm: CampusViewModel, account: AccountView, snack: SnackbarHostState, sample: Boolean) {
    val now by produceState(initialValue = LocalDateTime.now(beijing)) {
        while (true) {
            value = LocalDateTime.now(beijing)
            delay((60 - value.second) * 1000L)
        }
    }
    val today = now.toLocalDate()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val personal by vm.personal.collectAsStateWithLifecycle()
    val weather by vm.weather.state.collectAsStateWithLifecycle()
    val table = if (sample) remember(today) { example(today) } else account.table
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    val current = if (sample) table?.term?.studyTerm else account.currentTerm
    var maskGrades by rememberSaveable { mutableStateOf(false) }
    var gradeIndex by rememberSaveable(current?.key) { mutableIntStateOf(0) }
    var examIndex by rememberSaveable(current?.key) { mutableIntStateOf(0) }
    val kind = when (tab) { 2 -> ReportKind.GRADES; 3 -> ReportKind.EXAMS; else -> null }.takeIf { page == null }
    val choices = remember(current) { current?.choices().orEmpty() }
    val selectedTerm = choices.getOrNull(if (tab == 2) gradeIndex else examIndex) ?: current
    fun request(which: ReportKind?, semester: StudyTerm?, force: Boolean) {
        if (sample || account.busy) return
        if (which != null && semester != null) vm.syncReport(which, semester, force)
        else if (force) vm.sync()
    }
    fun showTab(index: Int) {
        if (index == 2) request(ReportKind.GRADES, choices.getOrNull(gradeIndex), false)
        if (index == 3) request(ReportKind.EXAMS, choices.getOrNull(examIndex), false)
        page = null
        tab = index
    }
    val examReport = if (sample) remember(current, today) {
        current?.let { exampleReport(ReportKind.EXAMS, it, it, today) }
    } else account.report(ReportKind.EXAMS)
    val exams = remember(examReport?.exams) { examReport?.exams.orEmpty().sittings() }
    val examDays = remember(exams) { exams.map { it.date } }
    val extraDays = remember(examDays, personal) { examDays + personal.days() }
    val span = remember(table, extraDays) { table?.span(extraDays) ?: 1..1 }
    val scene = Scene(vm, account, table, exams, personal, settings, sample, now)
    var date by remember(today, table?.term) { mutableStateOf(today) }
    // Until a week is picked by hand, follow the data: exams usually arrive just after the timetable.
    var chosenWeek by remember(today, table?.term) { mutableStateOf<Int?>(null) }
    val focusWeek = remember(table, extraDays, today) { table?.let { it.term.week(it.focus(today, extraDays)) } ?: 1 }
    val week = (chosenWeek ?: focusWeek).coerceIn(span)
    var selected by remember(table, personal) { mutableStateOf<List<Session>>(emptyList()) }
    var selectedExams by remember(exams) { mutableStateOf<List<Exam>>(emptyList()) }
    var editing by remember { mutableStateOf<Edit?>(null) }
    var calendar by remember { mutableStateOf(false) }
    // Both dialogs keep the version the user opened, even if a background sync finishes meanwhile.
    var review by remember { mutableStateOf<Pending?>(null) }
    var logs by remember { mutableStateOf<List<ChangeLog>>(emptyList()) }
    fun openLogs(items: List<ChangeLog>) {
        logs = items
        items.maxOfOrNull { it.at }?.let(vm::changesSeen)
    }
    fun inspect(plan: Plan, day: LocalDate) = when (plan) {
        is Lesson -> selected = listOf(Session(plan, day))
        is Sitting -> selectedExams = listOf(plan.exam)
        is Event -> editing = Edit.Item(plan.entry, day)
    }
    LaunchedEffect(settings.weather, today) { vm.refreshWeather() }
    LaunchedEffect(vm.draft, sample) { if (vm.draft != null && !sample) page = Page.TASKS }
    BackHandler(page != null || tab != 0 || sample) {
        if (page != null) page = null else if (tab != 0) tab = 0 else vm.cancelLogin()
    }
    Scaffold(
        containerColor = if (settings.background) Color.Transparent else colors.background,
        bottomBar = {
            Column {
                SnackbarHost(snack)
                NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
                    names.forEachIndexed { index, name ->
                        NavigationBarItem(
                            selected = tab == index, onClick = {
                                if (index == 0) date = today
                                showTab(index)
                            }, icon = { Icon(icons[index], null) }, label = { Text(name) },
                            modifier = Modifier.testTag("tab$index"),
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.primary, selectedTextColor = colors.primary,
                                indicatorColor = colors.primaryContainer)
                        )
                    }
                }
            }
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 800.dp).fillMaxSize()
                .verticalScroll(key(tab, page, if (kind != null) selectedTerm else null) { rememberScrollState() })
                .padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Brand(Modifier.weight(1f))
                    if (page == null) IconButton({ page = Page.SEARCH }, Modifier.testTag("search")) {
                        Icon(Icons.Outlined.Search, "搜索")
                    }
                    when {
                        sample -> TextButton(onClick = vm::showLogin) { Text("去登录") }
                        account.busy -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                        !account.connected -> TextButton(onClick = vm::showLogin) { Text("重新登录") }
                        else -> FilledTonalIconButton(onClick = { request(kind, selectedTerm, true) },
                            modifier = Modifier.testTag("refresh"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.primaryContainer)) {
                            Icon(Icons.Outlined.Refresh, "立即同步", tint = colors.primary)
                        }
                    }
                }
                when {
                    sample -> Notice(if (kind == null) "示例课表 · 仅供体验" else "示例数据 · 仅供体验")
                    account.busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    account.issue != null && (kind == null || !account.connected || current == null) -> Notice(account.issue.message, true,
                        if (account.connected) "重试" else "登录", vm::sync)
                }
                if (!sample && kind == null && table != null) {
                    val pending = account.pending
                    val unseen = account.changes.filter { !it.seen }
                    if (pending != null && !pending.declined) {
                        Notice("学校返回的课程明显变少，暂未替换。当前显示旧课表。", true, "核对") { review = pending }
                    } else if (unseen.isNotEmpty()) {
                        Notice("课表有 ${unseen.sumOf { it.items.size }} 处变动，已更新。", action = "查看") { openLogs(unseen) }
                    }
                }
                if (kind == null && table != null && table.term.source == CalendarSource.ESTIMATE && !sample) {
                    Notice("开学日期为推算值，请对照校历。", action = "校准") { calendar = true }
                }
                val opened = page
                // Courses read their times from the active period plan, so a new plan redraws the content.
                // The page that edits the plan keeps its own state.
                key(if (opened == Page.PERIODS) null else settings.times) { when {
                    opened != null -> PageHost(opened, scene, { page = null }, { page = it }, { showTab(it) }) { editing = it }
                    tab == 4 -> {
                        AccountPanel(vm, account, sample, table, { review = it }, { openLogs(account.changes) }) { calendar = true }
                        ToolGrid(sample) { page = it }
                    }
                    kind != null && current != null && selectedTerm != null -> key(kind, selectedTerm) {
                        ReportPanel(kind, current, selectedTerm, account, sample, now, table,
                            maskGrades, { maskGrades = !maskGrades }, select = { index ->
                            if (kind == ReportKind.GRADES) gradeIndex = index else examIndex = index
                            request(kind, choices[index], false)
                        }, refresh = { request(kind, selectedTerm, true) })
                    }
                    kind != null -> Panel {
                        Text("暂时无法确定本学期，请先同步教务数据。")
                        TextButton(onClick = vm::sync, enabled = !account.busy) { Text("重新同步") }
                    }
                    table == null -> Panel {
                        Text(if (account.busy) "正在同步个人课表" else "还没有本机课表",
                            fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("同步成功后，断网也可以查看。", Modifier.padding(top = 8.dp),
                            color = colors.onSurfaceVariant)
                        if (!account.busy) Button(onClick = vm::sync,
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp), shape = ButtonShape) {
                            Text(if (account.connected) "重新同步" else "重新登录")
                        }
                    }
                    tab == 0 -> DayPanel(scene, table, span, date, { date = it }, ::inspect, {
                        chosenWeek = table.term.week(it)
                        tab = 1
                    }, { editing = Edit.Item(null, it) }, { page = it }, { finishTask(vm, it, today) }, weather)
                    else -> WeekPanel(table, exams, personal, settings.week, span, week, today, { chosenWeek = it },
                        { day -> date = day; tab = 0 }, { selected = it }, { plans, day ->
                            val sittings = plans.filterIsInstance<Sitting>()
                            if (plans.size == 1) inspect(plans.single(), day)
                            else if (sittings.size == plans.size) selectedExams = sittings.map { it.exam }
                            else { date = day; tab = 0 }
                        }) { if (it.lesson.move == null) editing = Edit.Shift(it) else selected = listOf(it) }
                } }
                if (page == null && !sample && table != null && examReport?.issue != null && when (tab) {
                        0 -> date in examDays
                        1 -> examDays.any { table.term.week(it) == week }
                        else -> false
                    }) {
                    Text("考试安排为上次同步的记录，可能已有变动，请以教务通知为准。",
                        fontSize = 12.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
                }
                if (page == null && !sample && tab < 2 && account.updated != 0L) {
                    Text("上次同步  ${stamp(account.updated)}  ·  北京时间",
                        Modifier.align(Alignment.CenterHorizontally),
                        fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    if (selected.isNotEmpty()) LessonDialog(selected, { selected = emptyList() }, { selected = emptyList(); editing = it }) { move ->
        vm.edit("已撤销调课") { p -> p.copy(moves = p.moves.filterNot { it.id == move.id }) }
        selected = emptyList()
    }
    if (selectedExams.isNotEmpty()) ExamDialog(selectedExams, secure = !sample) { selectedExams = emptyList() }
    if (table != null) EditHost(editing, scene, table) { editing = null }
    val reviewing = review
    if (reviewing != null && table != null) ReviewDialog(table, reviewing, !account.busy, { review = null }) {
        vm.decide(reviewing, it)
        review = null
    }
    if (logs.isNotEmpty()) ChangeLogDialog(logs) { logs = emptyList() }
    if (calendar && table != null) CalendarDialog(table.term, { calendar = false }) {
        vm.chooseStart(it)
        calendar = false
    }
}

@Composable
private fun EditHost(edit: Edit?, scene: Scene, table: Timetable, close: () -> Unit) {
    val vm = scene.vm
    when (edit) {
        null -> Unit
        is Edit.Course -> StyleDialog(edit.name, scene.personal.styles[edit.name] ?: Style(), close) { style ->
            vm.edit(if (style.hidden) "已隐藏，可在「我的」中恢复" else "已保存") { it.with(edit.name, style) }
            close()
        }
        is Edit.Shift -> ShiftDialog(edit.session, table, scene.exams, scene.personal, close) { move ->
            vm.edit("已调整本次上课，点课程可撤销") { it.with(move) }
            close()
        }
        is Edit.Item -> EntryDialog(edit.entry, edit.date, table, scene.exams, scene.personal, close, { entry ->
            vm.edit("已删除") { p -> p.copy(entries = p.entries.filterNot { it.id == entry.id }) }
            close()
        }) { entry -> vm.edit("已保存") { it.with(entry) }; close() }
        is Edit.Homework -> TaskDialog(Task(newId(), "作业", course = edit.course,
            due = scene.today.plusDays(7).toString()), scene, true, close)
    }
}
