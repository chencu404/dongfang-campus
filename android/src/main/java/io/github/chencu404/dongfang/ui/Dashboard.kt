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
    var date by remember(today, table?.term) { mutableStateOf(today) }
    var week by remember(today, table?.term) {
        mutableIntStateOf(table?.let { it.term.week(it.focus(today)).coerceIn(1, it.weeks) } ?: 1)
    }
    var selected by remember(table) { mutableStateOf<List<Course>>(emptyList()) }
    var calendar by remember { mutableStateOf(false) }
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
                if (kind == null && table != null && table.term.source == CalendarSource.ESTIMATE && !sample) {
                    Notice("开学日期为推算值，请对照校历。", action = "校准") { calendar = true }
                }
                when {
                    tab == 4 -> AccountPanel(vm, account, sample, table) { calendar = true }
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
                    tab == 0 -> DayPanel(table, date, now, { date = it }, { selected = listOf(it) }) {
                        week = table.term.week(it).coerceIn(1, table.weeks)
                        tab = 1
                    }
                    else -> WeekPanel(table, week.coerceIn(1, table.weeks), today, { week = it },
                        { day -> date = day; tab = 0 }, { selected = it })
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
    if (calendar && table != null) CalendarDialog(table.term, { calendar = false }) {
        vm.chooseStart(it)
        calendar = false
    }
}

@Composable
private fun DayPanel(table: Timetable, date: LocalDate, now: LocalDateTime, choose: (LocalDate) -> Unit,
                     inspect: (Course) -> Unit, showWeek: (LocalDate) -> Unit) {
    val today = now.toLocalDate()
    val items = table.on(date)
    val time = now.toLocalTime().withSecond(0).withNano(0)
    val upcoming = items.firstOrNull { date != today || time < it.end }
    val active = upcoming != null && date == today && time >= upcoming.begin
    val title = when {
        upcoming == null -> dateText(date)
        date != today -> "当天首课"
        active -> "正在上课"
        else -> "下一节课"
    }
    val gap = upcoming?.takeIf { date == today }?.let {
        Duration.between(time, if (active) it.end else it.begin).toMinutes()
    }
    val dark = isSystemInDarkTheme()
    Surface(shape = CardShape, color = if (dark) Color(0xff452e25) else Color(0xffffe5c6)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 156.dp)) {
            CampusScene(Modifier.align(Alignment.BottomEnd).fillMaxWidth(.58f).height(131.dp))
            Column(Modifier.padding(horizontal = 19.dp, vertical = 20.dp).fillMaxWidth(.65f),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(title + if (gap != null && gap <= 120) "  ·  $gap 分钟后${if (active) "下课" else "开始"}" else "",
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onPrimaryContainer)
                Text(upcoming?.name ?: if (items.isEmpty()) "当天没有课" else "课程已结束",
                    fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (upcoming != null) {
                    Text(upcoming.time, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(upcoming.room.ifBlank { "地点待定" }, fontSize = 13.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = colors.onPrimaryContainer)
                } else if (table.courses.isNotEmpty()) {
                    TextButton(onClick = { showWeek(table.focus(date)) }, contentPadding = PaddingValues(0.dp)) {
                        Text("查看有课周")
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
            IconButton({ choose(date.minusWeeks(1)) }, enabled = week > 1) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一周")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(when {
                    week < 1 -> "开学前"
                    week > table.weeks -> "学期已结束"
                    else -> "第 $week 周"
                }, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("${dateText(m)} – ${dateText(m.plusDays(6))}", fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
            IconButton({ choose(date.plusWeeks(1)) }, enabled = week < table.weeks) {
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
                    Box(Modifier.size(4.dp).background(when {
                        table.on(day).isEmpty() -> Color.Transparent
                        chosen -> colors.onPrimary
                        else -> colors.primary
                    }, CircleShape))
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
        if (items.isEmpty()) Text(if (table.courses.isEmpty()) "这个学期暂无课程，请核对教务系统。" else "这一天没有安排。",
            Modifier.padding(vertical = 12.dp), color = colors.onSurfaceVariant)
        items.forEachIndexed { index, course ->
            val palette = courseColors(course)
            if (index != 0) HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable { inspect(course) }.padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Text(course.begin.toString(), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(course.end.toString(), fontSize = 13.sp, color = colors.onSurfaceVariant)
                }
                Box(Modifier.size(4.dp, 40.dp).background(palette.second, CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(course.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    val place = listOf(course.room, course.teacher).filter { it.isNotEmpty() }.joinToString(" · ")
                    if (place.isNotEmpty()) Text(place, color = colors.onSurfaceVariant, fontSize = 12.sp)
                }
                val overlap = items.any { it.overlaps(course) }
                Text(if (overlap) "冲突" else course.sections.removePrefix("第 "),
                    Modifier.background(palette.first, RoundedCornerShape(9.dp)).padding(7.dp, 5.dp),
                    fontSize = 12.sp, color = if (overlap) colors.error else palette.second)
            }
        }
    }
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
