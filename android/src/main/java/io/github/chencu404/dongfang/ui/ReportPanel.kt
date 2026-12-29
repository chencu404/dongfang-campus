package io.github.chencu404.dongfang.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.chencu404.dongfang.model.*
import kotlinx.coroutines.flow.SharedFlow

@Composable
internal fun ProtectReport() {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val added = window != null && (window.attributes.flags and flag) == 0
        if (added) window?.addFlags(flag)
        onDispose { if (added) window?.clearFlags(flag) }
    }
}

/** Grades or exams of one semester. The title opens the list of semesters. */
@Composable
internal fun ReportTab(
    kind: ReportKind, current: StudyTerm?, term: StudyTerm?, choices: List<StudyTerm>, scene: Scene,
    hidden: Boolean, toggleMask: () -> Unit, select: (Int) -> Unit, refresh: () -> Unit,
    again: SharedFlow<Unit>, banner: @Composable () -> Unit
) {
    val account = scene.account
    val sample = scene.sample
    val grades = kind == ReportKind.GRADES
    val busy = account.busy && !sample
    var picking by remember { mutableStateOf(false) }
    if (!sample) ProtectReport()
    val scroll = rememberScrollState()
    LaunchedEffect(again) { again.collect { scroll.animateScrollTo(0) } }
    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        TitleBar(if (grades) "成绩查询" else "考试安排", Modifier.widthIn(max = PageWidth + 16.dp), term?.label.orEmpty(),
            if (term == null || busy) null else ({ picking = true }), "termPicker") {
            if (grades) IconButton(toggleMask, Modifier.testTag("maskGrades")) {
                Icon(if (hidden) Glyphs.EyeOff else Glyphs.Eye, if (hidden) "显示分数" else "隐藏分数")
            }
        }
        PullBox(busy, refresh, Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = PageWidth).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    banner()
                    if (current == null || term == null) {
                        if (busy) Blank("正在查询${kind.title}")
                        else Blank("还不能确定本学期", "先同步一次教务数据。", "重新同步", scene.vm::sync)
                        return@Column
                    }
                    val report = if (sample) remember(kind, term, scene.today) { exampleReport(kind, current, term, scene.today) }
                        else account.report(kind, term)
                    val issue = report?.issue
                    if (!busy && issue != null && account.connected) Notice(issue.message, true, "重试", refresh)
                    when {
                        report == null || report.updated == 0L && !sample -> when {
                            busy -> Blank("正在查询${kind.title}")
                            !account.connected -> Blank("这一学期还没有离线记录", "重新登录后可以从教务查询。")
                            issue != null -> Blank("这次没有查到${kind.title}", "可以稍后重试，或到教务系统核对。")
                            else -> Blank("本机还没有这一学期的记录", action = "查询该学期${kind.title}", onClick = refresh)
                        }
                        report.empty -> Blank(if (grades) "教务系统暂无成绩" else "教务系统暂无考试安排", "学校发布后下拉就能更新。",
                            "查看上一学期".takeIf { term == current && choices.size > 1 && !busy }) { select(1) }
                        grades -> GradePanel(report.grades, hidden)
                        else -> ExamPanel(report.exams, scene.now, issue != null, scene.table?.takeIf { it.term.studyTerm == term })
                    }
                    if (!sample && report != null && report.updated > 0L) Updated(report.updated, busy, refresh)
                }
            }
        }
    }
    if (picking && term != null) TermSheet(kind, if (sample) choices.take(2) else choices, current, term, scene, { picking = false }) {
        picking = false
        if (choices[it] != term) select(it)
    }
}

@Composable
private fun TermSheet(kind: ReportKind, choices: List<StudyTerm>, current: StudyTerm?, term: StudyTerm, scene: Scene,
                      close: () -> Unit, pick: (Int) -> Unit) = Sheet("选择学期", close) {
    val account = scene.account
    Group(color = colors.background) {
        for ((index, item) in choices.withIndex()) {
            val saved = account.report(kind, item)?.updated?.let { it > 0 } == true
            if (index > 0) Line()
            ListRow(item.label, when {
                item == current -> "本学期"
                scene.sample -> "示例"
                saved -> "可离线查看"
                account.connected -> "从教务查询"
                else -> "本机暂无记录"
            }, tag = "term$index", onClick = { pick(index) }) {
                if (term == item) Icon(Glyphs.Check, "已选", Modifier.padding(end = 8.dp).size(21.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
internal fun DetailLine(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.width(textWidth(66)), style = type.bodyMedium, color = colors.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = type.bodyLarge)
    }
}
