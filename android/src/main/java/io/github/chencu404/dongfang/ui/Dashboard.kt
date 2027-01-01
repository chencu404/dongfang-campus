package io.github.chencu404.dongfang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow

private val tabs = listOf(
    Tab("今日", Glyphs.Today, Glyphs.TodayOn), Tab("课表", Glyphs.Week, Glyphs.WeekOn),
    Tab("成绩", Glyphs.Grades, Glyphs.GradesOn), Tab("考试", Glyphs.Exams, Glyphs.ExamsOn),
    Tab("我的", Glyphs.Mine, Glyphs.MineOn))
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
    val personal: Personal, val settings: Settings, val sample: Boolean, val now: LocalDateTime,
    val power: Power = Power()
) {
    val today: LocalDate get() = now.toLocalDate()
}

/** Ways to get somewhere else, shared by the tabs and by the pages above them. */
internal class Nav(val open: (Page) -> Unit, val back: () -> Unit, val tab: (Int) -> Unit, val edit: (Edit) -> Unit)

private data class Route(val depth: Int, val page: Page?)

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
    val update by vm.updates.state.collectAsStateWithLifecycle()
    var updating by rememberSaveable { mutableStateOf(false) }
    val weather by vm.weather.state.collectAsStateWithLifecycle()
    val meter by vm.power.state.collectAsStateWithLifecycle()
    val power = if (sample) remember(today) { examplePower(today, System.currentTimeMillis()) } else meter
    val table = if (sample) remember(today) { example(today) } else account.table
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val pages = rememberSaveable(saver = listSaver({ list -> list.map { it.name } }, { names ->
        mutableStateListOf<Page>().apply { addAll(names.map(Page::valueOf)) }
    })) { mutableStateListOf<Page>() }
    val current = if (sample) table?.term?.studyTerm else account.currentTerm
    var maskGrades by rememberSaveable { mutableStateOf(false) }
    var gradeIndex by rememberSaveable(current?.key) { mutableIntStateOf(0) }
    var examIndex by rememberSaveable(current?.key) { mutableIntStateOf(0) }
    val choices = remember(current) { current?.choices().orEmpty() }
    fun request(which: ReportKind?, semester: StudyTerm?, force: Boolean) {
        if (sample) { if (force) vm.notify("示例不会同步，登录后可以使用"); return }
        if (account.busy) return
        if (which != null && semester != null) vm.syncReport(which, semester, force)
        else if (force) vm.sync()
    }
    val examReport = if (sample) remember(current, today) {
        current?.let { exampleReport(ReportKind.EXAMS, it, it, today) }
    } else account.report(ReportKind.EXAMS)
    val exams = remember(examReport?.exams) { examReport?.exams.orEmpty().sittings() }
    val examDays = remember(exams) { exams.map { it.date } }
    val extraDays = remember(examDays, personal) { examDays + personal.days() }
    val span = remember(table, extraDays) { table?.span(extraDays) ?: 1..1 }
    val scene = Scene(vm, account, table, exams, personal, settings, sample, now, power)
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
    val holder = rememberSaveableStateHolder()
    // A page that was closed starts afresh the next time, while the tabs keep their position.
    fun back() { pages.removeLastOrNull()?.let { holder.removeState("page${it.name}") } }
    fun showTab(index: Int) {
        if (index == 0) date = today
        if (index == 2) request(ReportKind.GRADES, choices.getOrNull(gradeIndex), false)
        if (index == 3) request(ReportKind.EXAMS, choices.getOrNull(examIndex), false)
        while (pages.isNotEmpty()) back()
        tab = index
    }
    fun inspect(plan: Plan, day: LocalDate) {
        when (plan) {
            is Lesson -> selected = listOf(Session(plan, day))
            is Sitting -> selectedExams = listOf(plan.exam)
            is Event -> editing = Edit.Item(plan.entry, day)
        }
    }
    // A second tap on the open tab returns to its beginning, as in most apps.
    val again = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val nav = Nav({ if (pages.lastOrNull() != it) pages += it }, ::back, ::showTab) { editing = it }
    LaunchedEffect(settings.weather, today) { vm.refreshWeather() }
    LaunchedEffect(vm.draft, sample) {
        val draft = vm.draft
        if (draft != null && !sample) {
            nav.open(Page.TASKS)
            editing = Edit.Todo(draft, true)
            vm.draft = null
        }
    }
    BackHandler(pages.isNotEmpty() || tab != 0 || sample) {
        if (pages.isNotEmpty()) back() else if (tab != 0) tab = 0 else vm.cancelLogin()
    }

    /** What needs attention, above the content of a tab. */
    @Composable
    fun Banner(kind: ReportKind?) {
        when {
            sample -> Notice(if (kind == null) "示例课表，仅供体验" else "示例数据，仅供体验", action = "去登录") { vm.showLogin() }
            account.busy -> Unit
            !account.connected -> Notice(when (val issue = account.issue) {
                null -> "登录已过期，正在显示本机记录。"
                Problem.CAPTCHA -> "教务要求填写验证码，请继续登录。"
                else -> issue.message
            }, true, "重新登录") { vm.showLogin() }
            account.issue != null && (kind == null || current == null) -> Notice(account.issue.message, true, "重试", vm::sync)
        }
        if (kind == null && tab == 0) update.news?.let { Notice("新版本 ${it.version} 可以下载了。", action = "查看") { updating = true } }
        if (sample || kind != null || table == null) return
        val pending = account.pending
        val unseen = account.changes.filter { !it.seen }
        if (pending != null && !pending.declined) {
            Notice("学校返回的课程明显变少，暂未替换。当前显示旧课表。", true, "核对") { review = pending }
        } else if (unseen.isNotEmpty()) {
            Notice("课表有 ${unseen.sumOf { it.items.size }} 处变动，已更新。", action = "查看") { openLogs(unseen) }
        }
        if (table.term.source == CalendarSource.ESTIMATE) Notice("开学日期为推算值，请对照校历。", action = "校准") { calendar = true }
    }

    val side = sideTabs()
    val motion = LocalMotion.current
    @Composable
    fun Home() = TabFrame(tabs, tab, side, { index ->
        if (index != tab) showTab(index) else {
            if (index == 0) date = today
            if (index == 1) chosenWeek = table?.term?.week(today)?.takeIf { it in span }
            again.tryEmit(Unit)
        }
    }) {
        val last = remember { intArrayOf(tab) }
        val shown = remember(tab) { Animatable(if (motion && last[0] != tab) .45f else 1f).also { last[0] = tab } }
        LaunchedEffect(shown) { shown.animateTo(1f, tween(200)) }
        Box(Modifier.graphicsLayer { alpha = shown.value }) { holder.SaveableStateProvider("tab$tab") {
            val stale = !sample && examReport?.issue != null
            when (tab) {
                0 -> TodayTab(scene, span, date, { date = it }, nav, ::inspect, { chosenWeek = table?.term?.week(it); tab = 1 },
                    weather, stale && date in examDays, { request(null, null, true) }, again) { Banner(null) }
                1 -> WeekTab(scene, span, week, { chosenWeek = it }, { date = it; tab = 0 }, { selected = it }, { plans, day ->
                    val sittings = plans.filterIsInstance<Sitting>()
                    if (plans.size == 1) inspect(plans.single(), day)
                    else if (sittings.size == plans.size) selectedExams = sittings.map { it.exam }
                    else { date = day; tab = 0 }
                }, nav, stale && table != null && examDays.any { table.term.week(it) == week },
                    { request(null, null, true) }) { Banner(null) }
                2, 3 -> {
                    val kind = if (tab == 2) ReportKind.GRADES else ReportKind.EXAMS
                    val term = choices.getOrNull(if (tab == 2) gradeIndex else examIndex) ?: current
                    key(kind, term) {
                        ReportTab(kind, current, term, choices, scene, maskGrades, { maskGrades = !maskGrades }, { index ->
                            if (kind == ReportKind.GRADES) gradeIndex = index else examIndex = index
                            request(kind, choices[index], false)
                        }, { request(kind, term, true) }, again) { Banner(kind) }
                    }
                }
                else -> MineTab(scene, nav, { review = it }, { openLogs(account.changes) }, { calendar = true }, again, update) {
                    vm.checkUpdate(force = true)
                    updating = true
                }
            }
        } }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(Route(pages.size, pages.lastOrNull()), Modifier.fillMaxSize(), transitionSpec = {
            val forward = targetState.depth > initialState.depth
            if (!motion) ContentTransform(EnterTransition.None, ExitTransition.None, targetState.depth.toFloat(), null)
            else ContentTransform(slideInHorizontally(tween(340, easing = Arriving)) { if (forward) it else -it / 4 },
                slideOutHorizontally(tween(340, easing = Arriving)) { if (forward) -it / 4 else it }, targetState.depth.toFloat(), null)
        }, label = "page") { route ->
            // Courses read their times from the active period plan, so a new plan redraws the content.
            // The page that edits the plan keeps its own state.
            key(if (route.page == Page.PERIODS) null else settings.times) {
                if (route.page == null) Home()
                else Box(Modifier.background(colors.background).edges()) {
                    holder.SaveableStateProvider("page${route.page.name}") { PageHost(route.page, scene, nav) }
                }
            }
        }
        Messages(snack, Modifier.align(Alignment.BottomCenter).testTag("messages"), when {
            pages.isEmpty() && !side -> 66.dp
            pages.lastOrNull() == Page.TASKS -> 84.dp
            else -> 12.dp
        })
    }
    if (selected.isNotEmpty()) LessonSheet(selected, { selected = emptyList() }, { selected = emptyList(); editing = it }) { move ->
        vm.edit("已撤销调课") { p -> p.copy(moves = p.moves.filterNot { it.id == move.id }) }
        selected = emptyList()
    }
    if (selectedExams.isNotEmpty()) ExamSheet(selectedExams, secure = !sample) { selectedExams = emptyList() }
    EditHost(editing, scene) { editing = null }
    if (updating) UpdateSheet(vm, settings.updates) { updating = false }
    val reviewing = review
    if (reviewing != null && table != null) ReviewSheet(table, reviewing, !account.busy, { review = null }) {
        vm.decide(reviewing, it)
        review = null
    }
    if (logs.isNotEmpty()) ChangeLogSheet(logs) { logs = emptyList() }
    if (calendar && table != null) CalendarDialog(table.term, { calendar = false }) {
        vm.chooseStart(it)
        calendar = false
    }
}

@Composable
private fun EditHost(edit: Edit?, scene: Scene, close: () -> Unit) {
    val vm = scene.vm
    if (edit is Edit.Todo) return key(edit.task.id) { TaskForm(edit.task, scene, edit.fresh, close) }
    val table = scene.table ?: return
    when (edit) {
        is Edit.Course -> StyleForm(edit.name, scene.personal.styles[edit.name] ?: Style(), close) { style ->
            vm.edit(if (style.hidden) "已隐藏，可在“课程调整”中恢复" else "已保存") { it.with(edit.name, style) }
            close()
        }
        is Edit.Shift -> ShiftForm(edit.session, table, scene.exams, scene.personal, close) { move ->
            vm.edit("已调整本次上课") { it.with(move) }
            close()
        }
        is Edit.Item -> EntryForm(edit, table, scene.exams, scene.personal, close, { entry ->
            vm.edit("已删除“${entry.name}”") { p -> p.copy(entries = p.entries.filterNot { it.id == entry.id }) }
            close()
        }) { entry -> vm.edit("已保存") { it.with(entry) }; close() }
        else -> Unit
    }
}
