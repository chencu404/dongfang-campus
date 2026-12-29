package io.github.chencu404.dongfang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
internal fun Dashboard(vm: CampusViewModel, account: AccountView, snack: SnackbarHostState, sample: Boolean) {
    val now by produceState(initialValue = LocalDateTime.now(beijing)) {
        while (true) {
            value = LocalDateTime.now(beijing)
            delay((60 - value.second) * 1000L)
        }
    }
    val today = now.toLocalDate()
    val table = if (sample) remember(today) { example(today) } else account.table
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val current = if (sample) table?.term?.studyTerm else account.currentTerm
    var maskGrades by rememberSaveable { mutableStateOf(false) }
    var gradeIndex by rememberSaveable(current?.key) { mutableIntStateOf(0) }
    var examIndex by rememberSaveable(current?.key) { mutableIntStateOf(0) }
    val kind = when (tab) { 2 -> ReportKind.GRADES; 3 -> ReportKind.EXAMS; else -> null }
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
        tab = index
    }
    val examReport = if (sample) remember(current, today) {
        current?.let { exampleReport(ReportKind.EXAMS, it, it, today) }
    } else account.report(ReportKind.EXAMS)
    val exams = remember(examReport?.exams) { examReport?.exams.orEmpty().sittings() }
    val examDays = remember(exams) { exams.map { it.date } }
    val span = remember(table, examDays) { table?.span(examDays) ?: 1..1 }
    var date by remember(today, table?.term) { mutableStateOf(today) }
    // Until a week is picked by hand, follow the data: exams usually arrive just after the timetable.
    var chosenWeek by remember(today, table?.term) { mutableStateOf<Int?>(null) }
    val focusWeek = remember(table, examDays, today) { table?.let { it.term.week(it.focus(today, examDays)) } ?: 1 }
    val week = (chosenWeek ?: focusWeek).coerceIn(span)
    var selected by remember(table) { mutableStateOf<List<Course>>(emptyList()) }
    var selectedExams by remember(exams) { mutableStateOf<List<Exam>>(emptyList()) }
    var calendar by remember { mutableStateOf(false) }
    // Both dialogs keep the version the user opened, even if a background sync finishes meanwhile.
    var review by remember { mutableStateOf<Pending?>(null) }
    var logs by remember { mutableStateOf<List<ChangeLog>>(emptyList()) }
    fun openLogs(items: List<ChangeLog>) {
        logs = items
        items.maxOfOrNull { it.at }?.let(vm::changesSeen)
    }
    BackHandler(tab != 0 || sample) {
        if (tab != 0) tab = 0 else vm.cancelLogin()
    }
    Scaffold(
        containerColor = colors.background,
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
            Column(Modifier.widthIn(max = 800.dp).fillMaxSize().verticalScroll(key(tab, if (kind != null) selectedTerm else null) { rememberScrollState() })
                .padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Brand()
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
                when {
                    tab == 4 -> AccountPanel(vm, account, sample, table, { review = it }, { openLogs(account.changes) }) { calendar = true }
                    kind != null && current != null && selectedTerm != null -> key(kind, selectedTerm) {
                        ReportPanel(kind, current, selectedTerm, account, sample, now,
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
                    tab == 0 -> DayPanel(table, exams, span, date, now, !sample, { date = it }, {
                        when (it) {
                            is Lesson -> selected = listOf(it.course)
                            is Sitting -> selectedExams = listOf(it.exam)
                        }
                    }) {
                        chosenWeek = table.term.week(it)
                        tab = 1
                    }
                    else -> WeekPanel(table, exams, span, week, today, { chosenWeek = it },
                        { day -> date = day; tab = 0 }, { selected = it }, { selectedExams = it })
                }
                if (!sample && table != null && examReport?.issue != null && when (tab) {
                        0 -> date in examDays
                        1 -> examDays.any { table.term.week(it) == week }
                        else -> false
                    }) {
                    Text("考试安排为上次同步的记录，可能已有变动，请以教务通知为准。",
                        fontSize = 12.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
                }
                if (!sample && tab < 2 && account.updated != 0L) {
                    Text("上次同步  ${stamp(account.updated)}  ·  北京时间",
                        Modifier.align(Alignment.CenterHorizontally),
                        fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    if (selected.isNotEmpty()) CourseDialog(selected) { selected = emptyList() }
    if (selectedExams.isNotEmpty()) ExamDialog(selectedExams, secure = !sample) { selectedExams = emptyList() }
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
private fun DayPanel(table: Timetable, exams: List<Sitting>, span: IntRange, date: LocalDate, now: LocalDateTime,
                     personal: Boolean, choose: (LocalDate) -> Unit,
                     inspect: (Plan) -> Unit, showWeek: (LocalDate) -> Unit) {
    val today = now.toLocalDate()
    val items = table.agenda(date, exams)
    // Seat numbers get the same screenshot protection here as on the exam page.
    if (personal && items.any { it is Sitting }) ProtectReport()
    val highlight = items.highlight(date, now)
    val upcoming = highlight?.plan
    val active = highlight?.active == true
    val gap = highlight?.minutes
    val title = when (upcoming) {
        null -> dateText(date)
        is Lesson -> if (date != today) "当天首课" else if (active) "正在上课" else "下一节课"
        is Sitting -> if (date != today) "当天考试" else if (active) "正在考试" else "今日考试"
    }
    val finish = if (upcoming is Sitting) "结束" else "下课"
    val dark = isSystemInDarkTheme()
    Surface(shape = CardShape, color = if (dark) Color(0xff452e25) else Color(0xffffe5c6)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 156.dp)) {
            CampusScene(Modifier.align(Alignment.BottomEnd).fillMaxWidth(.58f).height(131.dp))
            Column(Modifier.padding(horizontal = 19.dp, vertical = 20.dp).fillMaxWidth(.65f),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(title + if (gap != null && gap <= 120) "  ·  $gap 分钟后${if (active) finish else "开始"}" else "",
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onPrimaryContainer)
                Text(upcoming?.title ?: if (items.isEmpty()) "当天没有安排" else "当天安排已结束",
                    fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (upcoming != null) {
                    val place = when (upcoming) {
                        is Lesson -> upcoming.course.room.ifBlank { "地点待定" }
                        is Sitting -> listOf(upcoming.exam.room.ifBlank { "考场待定" }, upcoming.exam.seatText)
                            .filter(String::isNotEmpty).joinToString(" · ")
                    }
                    Text(upcoming.timeText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(place, fontSize = 13.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = colors.onPrimaryContainer)
                } else if (table.courses.isNotEmpty() || exams.isNotEmpty()) {
                    TextButton(onClick = { showWeek(table.focus(date, exams.map { it.date })) },
                        contentPadding = PaddingValues(0.dp)) {
                        Text("查看有安排的周")
                    }
                }
            }
        }
    }
    val week = table.term.week(date)
    val m = date.monday()
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ choose(date.minusWeeks(1)) }, enabled = week > span.first) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一周")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(table.weekLabel(week), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("${dateText(m)} – ${dateText(m.plusDays(6))}", fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
            IconButton({ choose(date.plusWeeks(1)) }, enabled = week < span.last) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一周")
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..6) {
                val day = m.plusDays(i.toLong())
                val chosen = day == date
                Column(Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                    .background(if (chosen) colors.primary else Color.Transparent)
                    .clickable { choose(day) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(weekdayNames[i].toString(), color = if (chosen) colors.onPrimary else colors.onSurfaceVariant,
                        fontSize = 12.sp)
                    Text(day.dayOfMonth.toString(), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        color = when { chosen -> colors.onPrimary; day == today -> colors.primary; else -> colors.onSurface })
                    Spacer(Modifier.height(3.dp))
                    // A wide bar marks an exam day, a dot marks a day with classes only.
                    val examDay = exams.any { it.date == day }
                    Box(Modifier.size(if (examDay) 16.dp else 4.dp, 4.dp).background(when {
                        !examDay && table.on(day).isEmpty() -> Color.Transparent
                        chosen -> colors.onPrimary
                        else -> colors.primary
                    }, CircleShape).then(if (examDay) Modifier.semantics { contentDescription = "有考试" } else Modifier))
                }
            }
        }
    }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (date == today) "今日安排" else dateText(date) + "安排",
                fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (date == today) TextButton(onClick = { showWeek(date) }, modifier = Modifier.testTag("openWeek")) {
                Text("查看周课表")
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp))
            } else TextButton(onClick = { choose(today) }) { Text("回到今天") }
        }
        if (items.isEmpty()) Text(if (table.courses.isEmpty() && exams.isEmpty()) "这个学期暂无课程，请核对教务系统。" else "这一天没有安排。",
            Modifier.padding(vertical = 12.dp), color = colors.onSurfaceVariant)
        items.forEachIndexed { index, plan ->
            val overlap = items.any { it.clashes(plan) }
            val palette = when (plan) {
                is Lesson -> courseColors(plan.course)
                is Sitting -> colors.primaryContainer to colors.primary
            }
            val place = when (plan) {
                is Lesson -> listOf(plan.course.room, plan.course.teacher)
                is Sitting -> listOf(plan.exam.room.ifBlank { "考场待定" }, plan.exam.seatText)
            }.filter { it.isNotEmpty() }.joinToString(" · ")
            if (index != 0) HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().testTag("plan$index").clickable { inspect(plan) }.padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Text(plan.begin?.toString() ?: "待定", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    plan.end?.let { Text(it.toString(), fontSize = 13.sp, color = colors.onSurfaceVariant) }
                }
                Box(Modifier.size(4.dp, 40.dp).background(palette.second, CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(plan.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    if (place.isNotEmpty()) Text(place, color = colors.onSurfaceVariant, fontSize = 12.sp)
                    if (overlap && plan is Sitting) Text("与其他安排时间冲突", color = colors.error, fontSize = 12.sp)
                }
                Text(when (plan) {
                    is Lesson -> if (overlap) "冲突" else plan.course.sections.removePrefix("第 ")
                    is Sitting -> "考试"
                }, Modifier.background(palette.first, RoundedCornerShape(9.dp)).padding(7.dp, 5.dp),
                    fontSize = 12.sp, color = if (overlap && plan is Lesson) colors.error else palette.second)
            }
        }
    }
}

private val Exam.seatText get() = if (seat.isBlank()) "" else "座位 $seat"
private val Plan.timeText get() = when {
    begin == null -> "时间待定"
    end == null -> "$begin 开始"
    else -> "$begin – $end"
}

@Composable
internal fun courseColors(course: Course): Pair<Color, Color> {
    val colors = listOf(
        Color(0xffe5efff) to Color(0xff25588e),
        Color(0xffffead9) to Color(0xffaa411d),
        Color(0xffeeebff) to Color(0xff644798),
        Color(0xffddf3ea) to Color(0xff17634d),
        Color(0xfffff2d1) to Color(0xff835714)
    )
    val pair = colors[Math.floorMod(course.name.hashCode(), colors.size)]
    return if (isSystemInDarkTheme()) pair.second.copy(alpha = .52f) to pair.first else pair
}

@Composable
private fun CourseDialog(courses: List<Course>, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = {
        Text(if (courses.size > 1) "同一时段 · ${courses.size} 门课" else "课程详情")
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            courses.forEachIndexed { i, c ->
                if (i != 0) HorizontalDivider(color = colors.outlineVariant)
                Text(c.name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("${c.weekday}  ·  ${c.sections}  ·  ${c.time}")
                Text("上课周次　${c.weekText}")
                Text("上课地点　${c.room.ifBlank { "待定" }}")
                Text("授课教师　${c.teacher.ifBlank { "待定" }}")
                if (c.first <= 4 && c.last >= 3) Text(
                    if (c.delayed) "按一教、二教作息" else "按主楼作息",
                    fontSize = 13.sp, color = colors.onSurfaceVariant)
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("关闭") } })
}
