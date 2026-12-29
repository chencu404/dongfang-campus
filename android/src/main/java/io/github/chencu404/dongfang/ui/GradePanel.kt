package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.Grade
import java.math.BigDecimal

@Composable
internal fun GradePanel(grades: List<Grade>, hidden: Boolean) {
    var query by remember(grades) { mutableStateOf("") }
    var selected by remember(grades) { mutableStateOf<Grade?>(null) }
    var limit by remember(query, grades) { mutableIntStateOf(30) }
    val focus = LocalFocusManager.current
    val included = remember(grades, query) {
        val term = query.trim()
        grades.filter { it.name.contains(term, true) || it.code.contains(term, true) }
    }
    val published = grades.count { it.published }
    val credits = remember(grades) {
        val values = grades.mapNotNull { it.credit.takeIf { v -> v.matches(Regex("""\d{1,3}(\.\d{1,4})?""")) }
            ?.toBigDecimalOrNull() }
        if (values.size != grades.size) null else values.fold(BigDecimal.ZERO, BigDecimal::add)
            .stripTrailingZeros().toPlainString()
    }
    Panel {
        Heading(when (published) {
            grades.size -> "$published 门成绩已全部公布"
            0 -> "${grades.size} 门成绩还没有公布"
            else -> "已公布 $published 门，还差 ${grades.size - published} 门"
        })
        // One piece per course, so that the bar can be counted and not only estimated.
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(if (grades.size > 24) 1.dp else 3.dp)) {
            for (i in grades.indices) Box(Modifier.weight(1f).height(7.dp)
                .background(if (i < published) colors.secondary else colors.surfaceVariant, CircleShape))
        }
        Caption(if (credits == null) "只统计教务已经返回的课程" else "共 $credits 学分，包含还没有公布的课程")
    }
    SearchBox("搜索课程名或课程号", query, "gradeSearch") { query = it }
    if (included.isEmpty()) Blank("没有匹配的课程", "换个课程名或课程号试试。")
    else Group {
        included.take(limit).forEachIndexed { index, item ->
            if (index > 0) Line()
            Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); selected = item }.testTag("grade$index")
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(item.name, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val facts = listOfNotNull(item.category.ifBlank { null }, item.credit.ifBlank { null }?.let { "$it 学分" },
                        item.point.takeIf { !hidden && it.isNotBlank() }?.let { "绩点 $it" })
                    if (facts.isNotEmpty()) Caption(facts.joinToString("　"))
                }
                val value = when {
                    hidden -> "•••"
                    !item.published -> item.score.takeIf { it.length > 2 } ?: "待公布"
                    else -> item.score
                }
                val large = item.published && value.length <= 3
                Text(value, Modifier.padding(start = 12.dp).widthIn(max = 120.dp), fontSize = if (large) 23.sp else 14.sp,
                    lineHeight = if (large) 30.sp else 20.sp, fontWeight = if (item.published) FontWeight.Bold else FontWeight.Normal,
                    color = if (item.published) colors.primary else colors.onSurfaceVariant, textAlign = TextAlign.End,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (included.size > limit) TextButton({ limit += 30 }, Modifier.align(Alignment.CenterHorizontally)) { Text("显示更多课程") }
    }
    selected?.let { grade ->
        Sheet(grade.name, { selected = null }) {
            DetailLine("成绩", if (hidden) "已隐藏" else grade.score.ifBlank { "待公布" })
            if (!hidden) DetailLine("绩点", grade.point)
            DetailLine("学分", grade.credit)
            DetailLine("课程号", grade.code)
            DetailLine("课程类别", grade.category)
            DetailLine("考试性质", grade.assessment)
            DetailLine("授课教师", grade.teacher)
            if (!hidden) DetailLine("备注", grade.note)
        }
    }
}
