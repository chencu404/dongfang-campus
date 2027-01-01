package io.github.chencu404.dongfang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.POWER_PAGE

/** On the first tab. The room itself is only named on the page. */
@Composable
internal fun PowerCard(power: Power, open: () -> Unit) = Panel(Modifier.testTag("powerCard"), open) {
    val meter = power.meter
    Row(verticalAlignment = Alignment.CenterVertically) {
        Heading("宿舍用电", Modifier.weight(1f))
        if (meter?.left != null) Text("剩 ${amount(meter.left)} 度", style = type.titleMedium, color = if (power.low) colors.error else colors.primary)
    }
    Caption(when {
        power.gone -> "没有查到所选的宿舍，请重新选择。"
        meter == null -> "还没有读到电量，点开可以重试。"
        else -> listOf(if (power.low) "电量不多了，记得充值" else "", power.outlook, "${stamp(meter.at)} 更新").filter { it.isNotEmpty() }.joinToString("，")
    }, Modifier.padding(top = 4.dp))
}

@Composable
internal fun PowerPage(scene: Scene, nav: Nav) {
    val vm = scene.vm
    val power = scene.power
    val room = power.room
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) return DormPicker(vm, room, { picking = false }) {
        vm.chooseDorm(it)
        picking = false
    }
    val links = LocalUriHandler.current
    LaunchedEffect(room, scene.sample) { if (room != null) vm.refreshPower(details = true) }
    Frame(Page.POWER.title, nav.back, {
        if (room != null && !scene.sample) IconButton({ vm.refreshPower(force = true, details = true) }, Modifier.testTag("powerRefresh"), !vm.readingPower) {
            if (vm.readingPower) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Glyphs.Sync, "刷新用电数据")
        }
    }) {
        if (room == null) {
            Blank("选择自己的宿舍", "可以查看剩余电量、每月用电和缴费记录。数据来自学校的用电查询网站，只需要选一次，不用登录。", "选择宿舍") { picking = true }
            Remark("该网站不支持加密连接。应用只向它发送房间编号，不含学号和登录信息。")
            return@Frame
        }
        if (scene.sample) Notice("示例数据，仅供体验")
        else if (power.gone) Notice("用电查询网站没有返回这间宿舍的数据，请核对房间。", true, "重新选择") { picking = true }
        else if (power.failed && !vm.readingPower) Notice(if (power.meter == null) "暂时连不上用电查询网站。" else "暂时连不上用电查询网站，显示上次记录。",
            true, "重试") { vm.refreshPower(force = true, details = true) }
        Balance(power, room)
        Button({ runCatching { links.openUri(POWER_PAGE) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp), !scene.sample, ButtonShape) {
            Text("去网站缴费", style = type.titleSmall)
        }
        Remark("缴费在浏览器中完成，网页上需要再选一次宿舍，付款前请核对房间。应用不经手付款。")
        if (power.months.isNotEmpty()) MonthChart(power.months.takeLast(12))
        if (power.payments.isNotEmpty()) Payments(power.payments)
        Panel {
            Heading("低电量提醒")
            Caption("剩余电量不多于所选度数时，在今日页的“每日简报”中提示。", Modifier.padding(top = 4.dp, bottom = 12.dp))
            Segments(listOf(0, 5, 10, 20, 30), power.alarm, { if (it == 0) "关闭" else "$it 度" }) {
                if (scene.sample) vm.notify("示例不会保存设置，登录后可以使用") else vm.powerAlarm(it)
            }
        }
        if (!scene.sample) Group {
            ListRow("更换宿舍", icon = Glyphs.Swap, tag = "dormChange", onClick = { picking = true })
            Line(52.dp)
            ListRow("移除宿舍和用电记录", icon = Glyphs.Trash, tag = "dormRemove", danger = true, onClick = vm::clearPower)
        }
        Remark("数据来自学校的用电查询网站，可能比电表晚，请以网站为准。打开应用时最多每小时更新一次，开启自动同步后也会在后台更新。")
    }
}

@Composable
private fun Balance(power: Power, room: Dorm) = Panel {
    val meter = power.meter
    Text(room.title, style = type.titleMedium)
    if (meter == null) {
        Caption("还没有读到电量。", Modifier.padding(top = 4.dp))
        return@Panel
    }
    Caption("剩余电量", Modifier.padding(top = 10.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(meter.left?.let(::amount) ?: "未知", Modifier.testTag("powerLeft"), style = type.displaySmall, fontWeight = FontWeight.Bold,
            color = if (power.low) colors.error else colors.onSurface)
        Text("度", Modifier.padding(start = 6.dp, bottom = 5.dp), style = type.titleMedium)
    }
    if (power.outlook.isNotEmpty()) Text(power.outlook, Modifier.padding(top = 4.dp), style = type.bodyMedium)
    val facts = listOfNotNull(
        meter.money?.let { "剩余金额" to "${amount(it)} 元" }, meter.bought?.let { "其中购买" to "${amount(it)} 度" },
        meter.gifted?.let { "其中补贴" to "${amount(it)} 度" }, meter.month?.let { "本月已用" to "${amount(it)} 度" },
        meter.lastMonth?.let { "上月用电" to "${amount(it)} 度" }, meter.total?.let { "累计用电" to "${amount(it)} 度" },
        meter.state.ifEmpty { null }?.let { "电表状态" to it })
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (line in facts.chunked(2)) Row {
            for ((name, value) in line) Column(Modifier.weight(1f)) {
                Caption(name)
                Text(value, style = type.titleSmall)
            }
            if (line.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Caption("${stamp(meter.at)} 更新", Modifier.padding(top = 12.dp))
}

/** One column per month. Only the chosen one is told in numbers, a tap chooses another. */
@Composable
private fun MonthChart(months: List<MonthUse>) = Panel {
    var chosen by rememberSaveable(months.last().month) { mutableStateOf(months.last().month) }
    val shown = months.firstOrNull { it.month == chosen } ?: months.last()
    val top = months.maxOf { it.amount }.coerceAtLeast(1.0)
    fun name(use: MonthUse) = "${use.time.year}年${use.time.monthValue}月"
    Heading("每月用电")
    Text("${name(shown)} ${amount(shown.amount)} 度" + (shown.gift?.takeIf { it > 0 }?.let { "，当月补贴 ${amount(it)} 度" } ?: ""),
        Modifier.padding(top = 4.dp).testTag("powerMonth"), style = type.bodyMedium)
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup()) {
        for (use in months) {
            val on = use === shown
            Column(Modifier.weight(1f).clip(CellShape).selectable(on, role = Role.RadioButton) { chosen = use.month }
                .semantics { contentDescription = "${name(use)} ${amount(use.amount)} 度" }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(120.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.width(16.dp).fillMaxHeight((use.amount / top).toFloat().coerceIn(.015f, 1f))
                        .background(if (on) colors.primary else colors.primary.copy(alpha = .38f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                }
                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                Text("${use.time.monthValue}", Modifier.padding(vertical = 5.dp), style = type.labelMedium,
                    color = if (on) colors.onSurface else colors.onSurfaceVariant, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
        // A few months keep the width they have in a full year.
        if (months.size < 6) Spacer(Modifier.weight((6 - months.size).toFloat()))
    }
}

@Composable
private fun Payments(payments: List<TopUp>) {
    var all by rememberSaveable { mutableStateOf(false) }
    Group("缴费记录") {
        payments.take(if (all) payments.size else 4).forEachIndexed { i, pay ->
            if (i > 0) Line()
            ListRow("${amount(pay.money)} 元", pay.way, value = pay.time)
        }
        if (!all && payments.size > 4) {
            Line()
            ListRow("查看全部 ${payments.size} 条", chevron = false, onClick = { all = true })
        }
    }
}

/** Building, then floor, then room. Typing a room number looks through all of them. */
@Composable
private fun DormPicker(vm: CampusViewModel, current: Dorm?, close: () -> Unit, pick: (Dorm) -> Unit) {
    BackHandler(onBack = close)
    LaunchedEffect(Unit) { vm.loadDorms() }
    var building by rememberSaveable { mutableStateOf(current?.building) }
    var floor by rememberSaveable { mutableStateOf(current?.floor) }
    var query by rememberSaveable { mutableStateOf("") }
    Frame("选择宿舍", close) {
        val dorms = vm.dorms
        if (dorms == null) {
            if (vm.dormsFailed) Blank("暂时连不上用电查询网站", "请检查网络后重试。", "重试", vm::loadDorms) else Blank("正在读取宿舍列表")
            return@Frame
        }
        SearchBox("房间号，例如 2-305", query, "dormSearch") { query = it }
        val key = query.trim()
        if (key.isNotEmpty()) {
            val hits = remember(key, dorms) { dorms.values.flatten().filter { it.name.contains(key, ignoreCase = true) }.sortedBy { it.name.length } }
            if (hits.isEmpty()) Blank("没有找到“$key”", "房间号的写法与电费网站一致，也可以清空后按楼栋选择。")
            else Group {
                hits.take(30).forEachIndexed { i, room ->
                    if (i > 0) Line()
                    ListRow(room.name, room.building, tag = "dorm${room.id}", onClick = { pick(room) })
                }
            }
            if (hits.size > 30) Remark("仅显示前 30 间，请输入更完整的房间号。")
            return@Frame
        }
        Group("楼栋") { Box(Modifier.padding(14.dp)) { Choices(dorms.keys.toList(), building, { it }) { building = it; floor = null } } }
        val rooms = building?.let(dorms::get) ?: return@Frame
        val floors = remember(rooms) { rooms.sortedBy { it.floor }.groupBy { it.floor } }
        Group("楼层") { Box(Modifier.padding(14.dp)) { Choices(floors.keys.toList(), floor, { "$it 层" }) { floor = it } } }
        val shown = floors[floor] ?: return@Frame
        Group("房间") { Box(Modifier.padding(14.dp)) {
            Choices(shown.sortedWith(compareBy({ it.name.length }, { it.name })), current, { it.name }, pick = pick)
        } }
    }
}
