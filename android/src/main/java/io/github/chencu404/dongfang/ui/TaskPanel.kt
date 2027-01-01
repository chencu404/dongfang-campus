package io.github.chencu404.dongfang.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.Files
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun finishTask(vm: CampusViewModel, task: Task, today: LocalDate) {
    if (task.done) vm.edit("已恢复为未完成") { it.reopen(task.id) }
    else vm.edit(if (task.repeat == Repeat.NONE) "已完成" else "已完成，并生成下一次") {
        it.complete(task.id, System.currentTimeMillis(), today)
    }
}

/** A round box that can be ticked. The area that reacts is larger than the ring. */
@Composable
internal fun Ring(done: Boolean, name: String, important: Boolean = false, change: (Boolean) -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).toggleable(done, role = Role.Checkbox, onValueChange = change)
        .semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        val ink = if (important && !done) colors.error else colors.primary
        val fill = animateFloatAsState(if (done) 1f else 0f, settle(), label = "ring")
        Box(Modifier.size(23.dp).drawBehind { drawCircle(ink, size.minDimension / 2 * fill.value.coerceIn(0f, 1f)) }
            .border(1.8.dp, if (done || important) ink else colors.outline, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Glyphs.Check, null, Modifier.size(15.dp).graphicsLayer { scaleX = fill.value; scaleY = fill.value; alpha = fill.value.coerceIn(0f, 1f) },
                tint = colors.onPrimary)
        }
    }
}

@Composable
internal fun TaskRow(task: Task, today: LocalDate, toggle: () -> Unit, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(start = 6.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Ring(task.done, "完成 ${task.title}", task.priority == Priority.HIGH) { toggle() }
        Column(Modifier.weight(1f).padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(task.title, style = type.bodyLarge, textDecoration = if (task.done) TextDecoration.LineThrough else null,
                color = if (task.done) colors.onSurfaceVariant else colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(
                (Glyphs.Clock to task.dueText(today)).takeIf { !task.done && task.due != null },
                task.course.ifBlank { null }?.let { Glyphs.Book to it },
                (Glyphs.Sync to task.repeat.title).takeIf { task.repeat != Repeat.NONE },
                task.steps.takeIf { it.isNotEmpty() }?.let { Glyphs.Tasks to "${it.count(Step::done)}/${it.size}" },
                task.files.takeIf { it.isNotEmpty() }?.let { Glyphs.Attach to "${it.size}" })
            if (facts.isNotEmpty()) Facts(facts, if (task.overdue(today)) colors.error else colors.onSurfaceVariant)
        }
        if (task.priority == Priority.HIGH && !task.done) Text("重要", Modifier.padding(start = 8.dp), style = type.labelMedium, color = colors.error)
    }
}

/** Swiping a task to the left deletes it. The message that follows can bring it back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeTask(delete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { it * .4f })
    LaunchedEffect(state.currentValue) { if (state.currentValue == SwipeToDismissBoxValue.EndToStart) delete() }
    SwipeToDismissBox(state, {
        Row(Modifier.fillMaxSize().background(colors.errorContainer).padding(horizontal = 22.dp), Arrangement.End, Alignment.CenterVertically) {
            Icon(Glyphs.Trash, null, tint = colors.onErrorContainer)
            Text("删除", Modifier.padding(start = 6.dp), style = type.labelLarge, color = colors.onErrorContainer)
        }
    }, enableDismissFromStartToEnd = false) { Box(Modifier.background(colors.surface)) { content() } }
}

private fun deleteTask(vm: CampusViewModel, task: Task, discard: (List<Attachment>) -> Unit) =
    vm.edit("已删除“${task.title.take(12)}${if (task.title.length > 12) "…" else ""}”", { discard(task.files) }) { p ->
        p.copy(tasks = p.tasks.filterNot { it.id == task.id })
    }

@Composable
internal fun TaskPage(scene: Scene, nav: Nav) {
    val vm = scene.vm
    val today = scene.today
    val context = LocalContext.current.applicationContext
    val tasks = scene.personal.tasks
    val names = tasks.map { it.course }.filter(String::isNotBlank).distinct().sorted()
    var picked by rememberSaveable { mutableStateOf("") }
    // Once the last task of a course is gone, its filter cannot be switched off any more and must not hide the others.
    val course = picked.takeIf { it in names }.orEmpty()
    var day by remember { mutableStateOf<LocalDate?>(null) }
    var done by rememberSaveable { mutableStateOf(false) }
    Frame(Page.TASKS.title, nav.back, bottom = {
        ExtendedFloatingActionButton({ nav.edit(newTask(scene, day ?: today, course)) }, Modifier.testTag("addTask"), shape = CardShape,
            containerColor = colors.primary, contentColor = colors.onPrimary) {
            Icon(Glyphs.Add, null)
            Text("添加待办", Modifier.padding(start = 8.dp), style = type.titleSmall)
        }
    }) {
        val monday = today.monday()
        val week = tasks.count { t -> t.doneAt?.let { Instant.ofEpochMilli(it).atZone(beijing).toLocalDate() >= monday } == true }
        val late = tasks.count { it.overdue(today) }
        if (tasks.isNotEmpty()) Panel {
            Row(Modifier.fillMaxWidth()) {
                for ((name, count) in listOf("未完成" to tasks.count { !it.done }, "已逾期" to late, "本周完成" to week))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$count", style = type.headlineMedium, color = if (name == "已逾期" && late > 0) colors.error else colors.onSurface)
                        Caption(name)
                    }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 0L..6L) {
                    val date = today.plusDays(i)
                    val count = tasks.count { !it.done && it.dueDate == date }
                    val on = day == date
                    Column(Modifier.weight(1f).clip(ButtonShape).background(if (on) colors.primary else Color.Transparent)
                        .clickable(role = Role.Button) { day = if (on) null else date }.padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (i == 0L) "今" else weekdayNames[date.dayOfWeek.value - 1].toString(), style = type.labelMedium,
                            color = if (on) colors.onPrimary else colors.onSurfaceVariant)
                        Text("${date.dayOfMonth}", style = type.titleMedium, color = if (on) colors.onPrimary else colors.onSurface)
                        Text(if (count == 0) " " else "$count 项", style = type.labelSmall, color = if (on) colors.onPrimary else colors.primary)
                    }
                }
            }
        }
        if (names.isNotEmpty()) ChoiceStrip(listOf("") + names, course, { it.ifBlank { "全部课程" } }) { picked = it }
        fun List<Task>.chosen() = filter { (course.isBlank() || it.course == course) && (day == null || it.dueDate == day) }

        @Composable
        fun Rows(items: List<Task>) = items.forEachIndexed { index, task ->
            key(task.id) {
                if (index > 0) Line(58.dp)
                SwipeTask({ deleteTask(vm, task) { files -> files.forEach { Files.remove(context, it) } } }) {
                    TaskRow(task, today, { finishTask(vm, task, today) }) { nav.edit(Edit.Todo(task, false)) }
                }
            }
        }

        val shown = tasks.openTasks().chosen()
        if (shown.isEmpty()) {
            if (tasks.isEmpty()) Blank("还没有待办", "记下作业和要交的材料，到期前会显示在今日页。")
            else Blank(if (day == null && course.isBlank()) "都做完了" else "没有符合条件的待办")
        }
        for ((title, items) in shown.groupBy { task ->
            val due = task.dueDate
            when {
                due == null -> "没有日期"
                due < today -> "已逾期"
                due == today -> "今天"
                due <= today.plusDays(7) -> "接下来七天"
                else -> "更晚"
            }
        }) Group(title) { Rows(items) }
        val finished = tasks.filter { it.done }.sortedByDescending { it.doneAt }.chosen()
        if (finished.isNotEmpty()) Surface(shape = CardShape, color = colors.surface) {
            Column {
                ListRow("已完成 ${finished.size} 项", tag = "toggleDone", onClick = { done = !done }) {
                    Icon(if (done) Glyphs.Up else Glyphs.Down, if (done) "收起" else "展开", Modifier.padding(end = 8.dp).size(18.dp), tint = colors.outline)
                }
                if (done) Rows(finished.take(100))
            }
        }
        if (tasks.isNotEmpty()) Remark("左滑可以删除，点一下可以修改。")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskForm(task: Task, scene: Scene, fresh: Boolean, close: () -> Unit) {
    val vm = scene.vm
    val today = scene.today
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(task.title.takeIf { !fresh || it != "新待办" }.orEmpty()) }
    var note by remember { mutableStateOf(task.note) }
    var course by remember { mutableStateOf(task.course) }
    var due by remember { mutableStateOf(task.dueDate) }
    var priority by remember { mutableStateOf(task.priority) }
    var repeat by remember { mutableStateOf(task.repeat) }
    var steps by remember { mutableStateOf(task.steps) }
    var step by remember { mutableStateOf("") }
    var files by remember { mutableStateOf(task.files) }
    var problem by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val item = withContext(Dispatchers.IO) { Files.attach(context.applicationContext, uri) }
            problem = if (item == null) "无法添加附件，单个文件不能超过 20 MB。" else ""
            if (item != null) files = files + item
        }
    }
    // Files are removed only once the matching edit is certain, so cancelling never loses an attachment.
    fun discard(items: List<Attachment>) = items.forEach { Files.remove(context.applicationContext, it) }
    val cancel = { discard(files.filter { it !in task.files || fresh }); close() }
    val value = title.trim().takeIf { it.isNotEmpty() }?.let {
        task.copy(title = it, note = note.trim(), course = course, due = due?.toString(), priority = priority,
            repeat = if (due == null) Repeat.NONE else repeat, files = files,
            steps = if (step.isBlank()) steps else steps + Step(step.trim()))
    }
    fun addStep() { if (step.isNotBlank() && steps.size < 49) { steps = steps + Step(step.trim()); step = "" } }
    FormSheet(if (fresh) "添加待办" else "编辑待办", cancel, value?.let { { ->
        vm.edit("已保存", { discard(task.files.filter { old -> old !in files }) }) { p -> p.with(it) }
        close()
    } }, if (fresh) title.isNotBlank() || note.isNotBlank() || files.isNotEmpty() || steps.isNotEmpty() else value != task,
        delete = if (fresh) null else ({ deleteTask(vm, task) { discard(it + files) }; close() })) {
        Field("要做什么", title, "taskTitle", limit = 200, focus = fresh) { title = it }
        Block("截止", due?.let { longDate(it, today) } ?: "不设日期") {
            val quick = listOf("今天" to 0L, "明天" to 1L, "一周后" to 7L)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, days) in quick) Pill(name, due == today.plusDays(days)) { due = today.plusDays(days) }
                Pill("选日期", due != null && quick.none { due == today.plusDays(it.second) }, Modifier.testTag("pickDue")) { picking = true }
                Pill("不设", due == null) { due = null }
            }
        }
        if (due != null) Block("重复") { Segments(Repeat.entries, repeat, { it.title }) { repeat = it } }
        Block("重要程度") { Segments(Priority.entries, priority, { it.title }) { priority = it } }
        val names = scene.table?.courses.orEmpty().map { scene.personal.styles[it.name]?.alias?.ifBlank { null } ?: it.name }.distinct()
        if (names.isNotEmpty() || course.isNotBlank()) Block("所属课程") {
            Choices((listOf("") + names + course).distinct(), course, { it.ifBlank { "不关联" } }) { course = it }
        }
        Block("步骤", if (steps.isEmpty()) "" else "${steps.count(Step::done)}/${steps.size}") {
            for ((index, item) in steps.withIndex()) Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(item.done, "完成 ${item.title}") { on -> steps = steps.mapIndexed { i, s -> if (i == index) s.copy(done = on) else s } }
                Text(item.title, Modifier.weight(1f), style = type.bodyLarge)
                IconButton({ steps = steps.filterIndexed { i, _ -> i != index } }) {
                    Icon(Glyphs.Close, "移除 ${item.title}", Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                }
            }
            if (steps.size < 49) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Field("添加一步", step, limit = 100) { step = it } }
                TextButton(::addStep, enabled = step.isNotBlank()) { Text("加入") }
            }
        }
        Field("备注（可选）", note, lines = 2, limit = 4000) { note = it }
        if (!scene.sample || files.isNotEmpty()) Block("附件") {
            for (item in files) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (item.type.startsWith("image/")) Glyphs.Image else Glyphs.File, null, Modifier.size(20.dp), tint = colors.primary)
                Text(item.name, Modifier.weight(1f).clip(CellShape).clickable {
                    problem = if (Files.open(context, item)) "" else "没有可以打开这个附件的应用。"
                }.padding(10.dp), style = type.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ if (item !in task.files) discard(listOf(item)); files = files - item }) {
                    Icon(Glyphs.Close, "移除 ${item.name}", Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                }
            }
            if (problem.isNotEmpty()) Notice(problem, error = true)
            if (!scene.sample) TextButton({ picker.launch(arrayOf("image/*", "application/pdf", "text/*", "application/*")) },
                enabled = files.size < 9) {
                Icon(Glyphs.Attach, null, Modifier.size(18.dp))
                Text("添加图片或文档", Modifier.padding(start = 6.dp))
            }
        }
    }
    if (picking) DayDialog(due ?: today, { picking = false }) { due = it }
}
