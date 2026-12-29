package io.github.chencu404.dongfang.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.CampusViewModel
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.Files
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

@Composable
internal fun TaskRow(task: Task, today: LocalDate, toggle: () -> Unit, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(task.done, { toggle() }, Modifier.semantics { contentDescription = "完成 ${task.title}" })
        Column(Modifier.weight(1f)) {
            Text(task.title, fontWeight = FontWeight.Medium, textDecoration = if (task.done) TextDecoration.LineThrough else null)
            val info = listOfNotNull(task.dueText(today).takeIf { !task.done }, task.course.ifBlank { null },
                task.repeat.title.takeIf { task.repeat != Repeat.NONE },
                task.steps.takeIf { it.isNotEmpty() }?.let { "${it.count { s -> s.done }}/${it.size} 步" },
                task.files.takeIf { it.isNotEmpty() }?.let { "${it.size} 个附件" })
            Text(info.joinToString(" · "), fontSize = 12.sp, lineHeight = 17.sp,
                color = if (task.overdue(today)) colors.error else colors.onSurfaceVariant)
        }
        if (task.priority == Priority.HIGH && !task.done) Text("重要", color = colors.error, fontSize = 12.sp)
    }
}

@Composable
internal fun TaskPage(scene: Scene) {
    val vm = scene.vm
    val today = scene.today
    val tasks = scene.personal.tasks
    var course by rememberSaveable { mutableStateOf("") }
    var day by remember { mutableStateOf<LocalDate?>(null) }
    var done by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Task, Boolean>?>(null) }
    LaunchedEffect(vm.draft) { if (!scene.sample) vm.draft?.let { editing = it to true; vm.draft = null } }
    val monday = today.monday()
    Panel {
        val week = tasks.filter { t -> t.doneAt != null && java.time.Instant.ofEpochMilli(t.doneAt).atZone(beijing).toLocalDate() >= monday }.size
        Text("未完成 ${tasks.count { !it.done }}，逾期 ${tasks.count { it.overdue(today) }}，本周完成 $week",
            fontWeight = FontWeight.SemiBold)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 0L..6L) {
                val date = today.plusDays(i)
                val count = tasks.count { !it.done && it.dueDate == date }
                Surface({ day = if (day == date) null else date }, Modifier.weight(1f), shape = ButtonShape,
                    color = if (day == date) colors.primaryContainer else colors.surfaceVariant) {
                    Column(Modifier.padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (i == 0L) "今" else weekdayNames[date.dayOfWeek.value - 1].toString(), fontSize = 12.sp)
                        Text("${date.dayOfMonth}", fontWeight = FontWeight.Bold)
                        Text(if (count == 0) " " else "$count 项", fontSize = 10.sp, color = colors.primary)
                    }
                }
            }
        }
        Button({ editing = Task(newId(), "新待办", due = (day ?: today).toString(), course = course) to true },
            Modifier.fillMaxWidth().padding(top = 10.dp).testTag("addTask"), shape = ButtonShape) { Text("添加作业或待办") }
    }
    val names = tasks.map { it.course }.filter(String::isNotBlank).distinct().sorted()
    if (names.isNotEmpty()) Choices(listOf("") + names, course, { it.ifBlank { "全部课程" } }) { course = it }
    fun List<Task>.chosen() = filter { (course.isBlank() || it.course == course) && (day == null || it.dueDate == day) }
    val shown = tasks.openTasks().chosen()
    Panel {
        if (shown.isEmpty()) Caption("没有符合条件的待办。")
        for (task in shown) TaskRow(task, today, { finishTask(vm, task, today) }) { editing = task to false }
    }
    val finished = tasks.filter { it.done }.sortedByDescending { it.doneAt }.chosen()
    if (finished.isNotEmpty()) Panel {
        TextButton({ done = !done }) { Text("${if (done) "收起" else "查看"}已完成 ${finished.size} 项") }
        if (done) for (task in finished.take(100)) TaskRow(task, today, { finishTask(vm, task, today) }) { editing = task to false }
    }
    editing?.let { (task, fresh) -> key(task.id) { TaskDialog(task, scene, fresh) { editing = null } } }
}

@Composable
internal fun TaskDialog(task: Task, scene: Scene, fresh: Boolean, close: () -> Unit) {
    val vm = scene.vm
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val item = withContext(Dispatchers.IO) { Files.attach(context.applicationContext, uri) }
            if (item == null) vm.notify("无法添加附件，单个文件不能超过 20 MB") else files = files + item
        }
    }
    // Files are removed only once the matching edit is certain, so cancelling never loses an attachment.
    fun discard(items: List<Attachment>) = items.forEach { Files.remove(context, it) }
    val cancel = { discard(files.filter { it !in task.files || fresh }); close() }
    val value = title.trim().takeIf { it.isNotEmpty() }?.let {
        task.copy(title = it, note = note.trim(), course = course, due = due?.toString(), priority = priority,
            repeat = if (due == null) Repeat.NONE else repeat, files = files,
            steps = if (step.isBlank()) steps else steps + Step(step.trim()))
    }
    EditDialog(if (fresh) "添加待办" else "编辑待办", cancel, value?.let { { ->
        vm.edit("已保存", { discard(task.files.filter { old -> old !in files }) }) { p -> p.with(it) }
        close()
    } }, extra = {
        if (!fresh) TextButton({
            vm.edit("已删除", { discard(task.files + files) }) { p -> p.copy(tasks = p.tasks.filterNot { it.id == task.id }) }
            close()
        }) { Text("删除", color = colors.error) }
    }) {
        Field("内容", title, "taskTitle", limit = 200) { title = it }
        val names = scene.table?.courses.orEmpty().map { scene.personal.styles[it.name]?.alias?.ifBlank { null } ?: it.name }.distinct()
        if (names.isNotEmpty() || course.isNotBlank()) {
            Caption("所属课程")
            Choices((listOf("") + names + course).distinct(), course, { it.ifBlank { "无" } }) { course = it }
        }
        SwitchRow("设置截止日期", due != null) { due = if (it) scene.today else null }
        due?.let { date ->
            DateButton("截止", date) { due = it }
            Row { for (days in listOf(1L, 3L, 7L)) TextButton({ due = maxOf(date, scene.today).plusDays(days) }) { Text("延后 $days 天") } }
            Choices(Repeat.entries, repeat, { it.title }) { repeat = it }
        }
        Choices(Priority.entries, priority, { it.title }) { priority = it }
        for ((index, item) in steps.withIndex()) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(item.done, { on -> steps = steps.mapIndexed { i, s -> if (i == index) s.copy(done = on) else s } })
            Text(item.title, Modifier.weight(1f))
            TextButton({ steps = steps.filterIndexed { i, _ -> i != index } }) { Text("移除") }
        }
        if (steps.size < 49) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Field("子任务", step, limit = 100) { step = it } }
            TextButton({ steps = steps + Step(step.trim()); step = "" }, enabled = step.isNotBlank()) { Text("加入") }
        }
        Field("备注", note, lines = 2, limit = 4000) { note = it }
        for (item in files) Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ if (!Files.open(context, item)) vm.notify("没有可打开此附件的应用") }, Modifier.weight(1f)) { Text(item.name) }
            TextButton({ if (item !in task.files) discard(listOf(item)); files = files - item }) { Text("移除") }
        }
        if (!scene.sample) TextButton({ picker.launch(arrayOf("image/*", "application/pdf", "text/*", "application/*")) },
            enabled = files.size < 9) { Text("＋ 添加图片或文档") }
    }
}
