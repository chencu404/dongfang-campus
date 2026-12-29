package io.github.chencu404.dongfang.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.BuildConfig
import io.github.chencu404.dongfang.data.CampusRepository
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.*
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StylePage(scene: Scene) {
    val vm = scene.vm
    val settings = scene.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val image = Files.readBitmap(context, uri, 1600) ?: return@withContext false
                runCatching { Files.background(context).outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 85, it) } }.isSuccess
            }
            if (saved) { vm.configure { it.copy(background = false) }; vm.configure { it.copy(background = true) } }
            else vm.notify("无法读取这张图片")
        }
    }
    Panel { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("主题")
        Choices(ThemeMode.entries, settings.mode, { it.title }) { vm.configure { s -> s.copy(mode = it) } }
        Choices(Accent.entries, settings.accent, { it.title }) { vm.configure { s -> s.copy(accent = it) } }
        SwitchRow("动画效果", settings.motion) { vm.configure { s -> s.copy(motion = it) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ picker.launch("image/*") }, shape = ButtonShape) { Text(if (settings.background) "更换背景" else "选择背景图片") }
            if (settings.background) TextButton({
                vm.configure { it.copy(background = false) }
                Files.background(context).delete()
            }) { Text("移除背景") }
        }
        Caption("背景图片只保存在本机，并会淡化以保证文字清晰。文字大小跟随系统设置。")
    } }
    Panel {
        Heading("首页模块")
        Caption("调整顺序或隐藏不需要的模块。", Modifier.padding(vertical = 5.dp))
        val all = settings.order.distinct() + Module.entries.filter { it !in settings.order }
        all.forEachIndexed { index, module ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(module.title, Modifier.weight(1f))
                TextButton({ vm.configure { it.move(module, -1) } }, Modifier.semantics { contentDescription = "上移 ${module.title}" },
                    enabled = index > 0) { Text("↑") }
                TextButton({ vm.configure { it.move(module, 1) } }, Modifier.semantics { contentDescription = "下移 ${module.title}" },
                    enabled = index < all.lastIndex) { Text("↓") }
                Switch(module !in settings.hidden, { on ->
                    vm.configure { it.copy(hidden = if (on) it.hidden - module else it.hidden + module) }
                }, Modifier.testTag("module${module.name}"))
            }
        }
        if (settings.weather) Caption("天气会向 Open-Meteo 查询哈尔滨北部的固定区域，不发送账号、课表和手机定位。")
        TextButton({ vm.configure { it.copy(order = Settings().order, hidden = Settings().hidden) } }) { Text("恢复默认布局") }
    }
}

@Composable
internal fun PeriodPage(scene: Scene) {
    val vm = scene.vm
    val settings = scene.settings
    Panel { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Heading("周课表显示")
        val week = settings.week
        fun set(change: (WeekOptions) -> WeekOptions) = vm.configure { it.copy(week = change(it.week)) }
        SwitchRow("周末", week.weekend, tag = "showWeekend") { on -> set { it.copy(weekend = on) } }
        SwitchRow("教室", week.room) { on -> set { it.copy(room = on) } }
        SwitchRow("教师", week.teacher) { on -> set { it.copy(teacher = on) } }
        SwitchRow("备注", week.note) { on -> set { it.copy(note = on) } }
        Text("色块不透明度 ${week.opacity}%")
        var opacity by remember(week.opacity) { mutableFloatStateOf(week.opacity.toFloat()) }
        Slider(opacity, { opacity = it }, valueRange = 30f..100f,
            onValueChangeFinished = { set { it.copy(opacity = opacity.toInt().coerceIn(30, 100)) } })
    } }
    Panel { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("上课时间")
        Choices(PeriodPlan.entries, settings.plan, { it.title }) { vm.configure { s -> s.copy(plan = it) } }
        Caption("“学校作息”按教务处公布的时间，并区分主楼与一教、二教。冬季和夏季模板的初始值相同，可按学校通知自行修改。")
        val times = settings.times
        if (times != null) {
            fun save(next: List<ClassTime>) = if (!Settings.valid(next)) vm.notify("时间有重叠或顺序不对，未保存")
                else vm.configure { if (it.plan == PeriodPlan.WINTER) it.copy(winter = next) else it.copy(summer = next) }
            fun shift(minutes: Long) = save(times.map { ClassTime("${it.start.plusMinutes(minutes)}", "${it.stop.plusMinutes(minutes)}") })
            Row { for (m in listOf(-10L, -5L, 5L, 10L)) TextButton({ shift(m) }) { Text("${if (m > 0) "推迟" else "提前"} ${kotlin.math.abs(m)} 分") } }
            times.forEachIndexed { i, time ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${i + 1}", Modifier.width(22.dp), fontWeight = FontWeight.Bold)
                    fun edit(value: ClassTime) = save(times.mapIndexed { n, old -> if (n == i) value else old })
                    TimeButton("始", time.start) { edit(ClassTime("$it", time.end)) }
                    TimeButton("止", time.stop) { edit(ClassTime(time.begin, "$it")) }
                }
            }
            TextButton({ save(schoolTimes) }) { Text("恢复为学校时间") }
        }
    } }
}

@Composable
internal fun WidgetPage(scene: Scene) {
    val vm = scene.vm
    Caption("在桌面长按空白处，选择小组件，再找到“东方课表”即可添加。组件会显示数据更新时间，断网时继续显示本机记录，不显示座位号和成绩。")
    for (kind in WidgetKind.entries) {
        val options = scene.settings.widgets[kind] ?: WidgetOptions()
        fun set(value: WidgetOptions) = vm.configure { it.copy(widgets = it.widgets + (kind to value)) }
        Panel { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading(kind.title)
            Choices(listOf<Accent?>(null) + Accent.entries, options.accent, { it?.title ?: "跟随应用" }) { set(options.copy(accent = it)) }
            SwitchRow("深色", options.dark) { set(options.copy(dark = it)) }
            if (kind != WidgetKind.CAMPUS) SwitchRow("显示教室", options.room) { set(options.copy(room = it)) }
            if (kind == WidgetKind.NEXT) SwitchRow("精确到秒的倒计时", options.countdown, "关闭后只显示开始时间") { set(options.copy(countdown = it)) }
        } }
    }
}

@Composable
internal fun DataPage(scene: Scene) {
    val vm = scene.vm
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var withSettings by remember { mutableStateOf(true) }
    var withPersonal by remember { mutableStateOf(false) }
    var incoming by remember { mutableStateOf<Backup?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val text = BackupCode.encode(scene.settings.copy(background = false).takeIf { withSettings }, scene.personal.takeIf { withPersonal })
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
            }
            vm.notify(if (ok) "已导出" else "导出失败，请换一个位置")
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            incoming = withContext(Dispatchers.IO) { Files.readText(context, uri)?.let(BackupCode::decode) }
            if (incoming == null) vm.notify("这不是有效的备份文件")
        }
    }
    Panel { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("导出与恢复")
        SwitchRow("外观、作息和首页布局", withSettings) { withSettings = it }
        SwitchRow("个人课程、备注、调课和待办", withPersonal, "文件未加密，可能含个人内容，请妥善保管") { withPersonal = it }
        Caption("不含密码、登录状态、教务课表、成绩、考试、附件和好友课表。")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ saver.launch("东方课表备份.json") }, enabled = withSettings || withPersonal, shape = ButtonShape) { Text("导出") }
            OutlinedButton({ opener.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, shape = ButtonShape) { Text("恢复") }
        }
    } }
    var version by remember { mutableIntStateOf(0) }
    val shared = remember(version) { Files.shared(context) }
    // With edits of several accounts on this device, an unused file here may still belong to another one.
    val orphans = remember(version, scene.personal) {
        Files.orphans(context, scene.personal, scene.account.owner.takeIf { !scene.sample })
    }
    fun size(files: List<java.io.File>) = "${files.size} 个文件，${(files.sumOf { it.length() } + 1023) / 1024} KB"
    Panel {
        Heading("清理缓存")
        Caption("只清理下列内容，不会删除个人课程、备注、待办、正在使用的附件和当前课表。", Modifier.padding(vertical = 5.dp))
        @Composable fun item(title: String, detail: String, enabled: Boolean, clean: () -> Unit) =
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(title); Caption(detail) }
                TextButton(clean, enabled = enabled) { Text("清理") }
            }
        val account = scene.account
        val old = account.reports.filter { it.term != account.currentTerm }
        if (!scene.sample) {
            item("往期成绩和考试", "${old.size} 份，可重新查询", old.isNotEmpty()) { vm.clearCache(CampusRepository.Cache.REPORTS) }
            item("其他学期课表", "${account.terms.size} 份，历史学期不一定能再次读取", account.terms.isNotEmpty()) { vm.clearCache(CampusRepository.Cache.TERMS) }
            item("变动与同步记录", "${account.changes.size + account.log.size} 条", account.changes.isNotEmpty() || account.log.isNotEmpty()) {
                vm.clearCache(CampusRepository.Cache.HISTORY)
            }
        }
        item("分享时生成的文件", size(shared), shared.isNotEmpty()) { shared.forEach { it.delete() }; version++ }
        item("未使用的附件", size(orphans), orphans.isNotEmpty()) { orphans.forEach { it.delete() }; version++ }
        val weather by vm.weather.state.collectAsState()
        item("天气", if (weather == null) "无记录" else "更新于 ${stamp(weather!!.at)}", weather != null) { vm.weather.clear() }
    }
    incoming?.let { backup ->
        AlertDialog({ incoming = null }, title = { Text("恢复备份？") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                backup.settings?.let { Text("外观、作息和首页布局：将替换当前设置。") }
                backup.personal?.let { p -> Text("个人内容：${p.entries.size} 项课程或活动、${p.styles.size} 门课程备注、${p.moves.size} 次调课、" +
                    "${p.rules.size} 天停补课、${p.tasks.size} 项待办、${p.countdowns.size} 个倒计时。相同项目会被替换，其余保留。") }
            }
        }, dismissButton = { TextButton({ incoming = null }) { Text("取消") } }, confirmButton = {
            TextButton({
                backup.settings?.let { s -> vm.configure { s.copy(background = it.background) } }
                val personal = backup.personal
                if (personal != null) vm.edit("已恢复") { BackupCode.merge(it, personal) } else vm.notify("已恢复")
                incoming = null
            }) { Text("恢复") }
        })
    }
}

@Composable
internal fun DiagnosticsPage(scene: Scene) {
    val context = LocalContext.current
    val account = scene.account
    val background = account.log.filter { it.background }
    Panel {
        Heading("后台同步")
        Text(if (account.periodic) "已开启，约每 6 小时一次" else if (!account.connected) "登录已过期，已暂停" else "已关闭", Modifier.padding(top = 6.dp))
        Caption(background.firstOrNull()?.let { "最近一次后台执行：${stamp(it.at)}，${it.problem?.message ?: "成功"}" }
            ?: "还没有后台执行记录。如果超过一天仍没有，请在系统设置中允许本应用后台运行。")
    }
    Panel {
        Heading("最近记录")
        if (account.log.isEmpty()) Caption("暂无记录。")
        for (event in account.log.take(15)) Column(Modifier.padding(top = 8.dp)) {
            Text("${stamp(event.at)} · ${if (event.background) "后台" else "前台"} · ${if (event.problem == null) "成功" else "未完成"}", fontSize = 14.sp)
            event.problem?.let { Caption(it.message) }
        }
    }
    val report = remember(account) { diagnosticReport(account, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT) }
    Panel {
        Heading("诊断报告")
        Caption("下面就是分享的全部内容，不含学号、课程、成绩和服务器返回内容。", Modifier.padding(vertical = 6.dp))
        SelectionContainer { Text(report, Modifier.testTag("report"), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp) }
        Button({ Files.shareText(context, report) }, shape = ButtonShape) { Text("分享报告") }
    }
}

@Composable
internal fun WeatherCard(weather: Weather?, first: LocalTime?) {
    val links = LocalUriHandler.current
    Panel {
        if (weather == null) Caption("暂无天气数据，联网后会自动更新。") else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${weather.temperature.toInt()}°", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("${weather.text}　${weather.low.toInt()}° ~ ${weather.high.toInt()}°")
                    Caption("明天 ${Weather.describe(weather.tomorrowCode)}，${weather.tomorrowLow.toInt()}° ~ ${weather.tomorrowHigh.toInt()}°")
                }
            }
            weather.advice(first).let { if (it.isNotBlank()) Text(it, Modifier.padding(top = 6.dp), fontSize = 14.sp) }
            Caption("校区附近 · 更新于 ${stamp(weather.at)}")
        }
        TextButton({ links.openUri("https://open-meteo.com/") }, contentPadding = PaddingValues(0.dp)) {
            Text("天气数据来自 Open-Meteo.com（CC BY 4.0）", fontSize = 12.sp)
        }
    }
}

/** An original snowball character. It reacts to the day but never blocks or sends anything. */
@Composable
internal fun PetCard(highlight: Highlight?, late: Int, motion: Boolean) {
    var pats by remember { mutableIntStateOf(0) }
    val bounce = if (motion) {
        val move = rememberInfiniteTransition(label = "pet")
        move.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "bounce").value
    } else 0f
    val words = when {
        pats > 0 && pats % 3 == 0 -> "再摸就要化啦！"
        pats > 0 -> "嘿嘿，谢谢你。"
        late > 0 -> "还有 $late 项待办逾期了，先做一项吧。"
        highlight == null -> "今天没有别的安排了，好好休息。"
        highlight.active -> "嘘，${highlight.plan.title}正在进行。"
        else -> "接下来是${highlight.plan.title}，别忘了带东西。"
    }
    Panel(Modifier.clickable(onClickLabel = "摸摸雪团") { pats++ }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val scarf = colors.primary
            Canvas(Modifier.size(64.dp).semantics { contentDescription = "雪团" }) {
                val u = size.width / 64
                val lift = bounce * 3 * u
                drawCircle(Color(0xffdfe7ea), 20 * u, Offset(32 * u, 43 * u - lift / 2))
                drawCircle(Color.White, 18.5f * u, Offset(32 * u, 43 * u - lift / 2))
                drawCircle(Color(0xffdfe7ea), 14.5f * u, Offset(32 * u, 21 * u - lift))
                drawCircle(Color.White, 13.3f * u, Offset(32 * u, 21 * u - lift))
                for (x in listOf(27f, 37f)) drawCircle(Color(0xff35312e), 1.8f * u, Offset(x * u, 19 * u - lift))
                drawLine(Color(0xffff8a3d), Offset(32 * u, 23 * u - lift), Offset(38 * u, 24.5f * u - lift), 3 * u, StrokeCap.Round)
                drawRoundRect(scarf, Offset(20 * u, 30 * u - lift), Size(24 * u, 5 * u), androidx.compose.ui.geometry.CornerRadius(3 * u))
                drawRoundRect(scarf, Offset(37 * u, 31 * u - lift), Size(5 * u, 13 * u), androidx.compose.ui.geometry.CornerRadius(2 * u))
            }
            Text(words, Modifier.weight(1f), lineHeight = 21.sp)
        }
    }
}
