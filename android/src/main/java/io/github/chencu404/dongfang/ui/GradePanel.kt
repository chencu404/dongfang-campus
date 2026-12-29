package io.github.chencu404.dongfang.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chencu404.dongfang.model.Grade
import java.math.BigDecimal

@Composable
internal fun GradePanel(grades: List<Grade>, hidden: Boolean, toggleMask: () -> Unit) {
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
    Surface(Modifier.fillMaxWidth(), shape = CardShape, color = colors.secondaryContainer) {
        Column(Modifier.padding(horizontal = 19.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("出分进度", color = colors.onSecondaryContainer, fontSize = 14.sp)
                    Text("$published / ${grades.size} 门", fontSize = 28.sp, lineHeight = 37.sp,
                        fontWeight = FontWeight.Bold, color = colors.onSecondaryContainer)
                }
                OutlinedButton(onClick = toggleMask, shape = ButtonShape,
                    modifier = Modifier.testTag("maskGrades"), contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSecondaryContainer)) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (hidden) "显示分数" else "隐藏分数", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { published.toFloat() / grades.size },
                modifier = Modifier.fillMaxWidth(), color = colors.secondary,
                trackColor = colors.secondary.copy(alpha = .14f))
            Text(if (credits == null) "统计仅包含教务已返回的课程" else "所列课程共 $credits 学分 · 含未出分课程",
                Modifier.padding(top = 9.dp), fontSize = 12.sp, lineHeight = 18.sp, color = colors.onSecondaryContainer)
        }
    }
    OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().testTag("gradeSearch"),
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton({ query = ""; focus.clearFocus() }) { Icon(Icons.Outlined.Close, "清空搜索") } }
        } else null, placeholder = { Text("搜索课程名或课程号") },
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.surface,
            unfocusedBorderColor = colors.outlineVariant), shape = ButtonShape, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
    Surface(Modifier.fillMaxWidth(), shape = CardShape, color = colors.surface) {
        Column {
            if (included.isEmpty()) Text("没有匹配的课程", Modifier.padding(18.dp), color = colors.onSurfaceVariant)
            included.take(limit).forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().testTag("grade$index").clickable {
                    focus.clearFocus()
                    selected = item
                }.padding(18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(item.name, fontSize = 17.sp, lineHeight = 22.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val labels = listOfNotNull(item.category.takeIf(String::isNotBlank),
                            item.credit.takeIf(String::isNotBlank)?.let { "$it 学分" },
                            item.point.takeIf { !hidden && it.isNotBlank() }?.let { "绩点 $it" })
                        if (labels.isNotEmpty()) Text(labels.joinToString(" · "), color = colors.onSurfaceVariant,
                            fontSize = 12.sp, lineHeight = 18.sp)
                    }
                    val value = when {
                        hidden -> "•••"
                        !item.published -> item.score.takeIf { it.length > 2 } ?: "待公布"
                        else -> item.score
                    }
                    Text(value, Modifier.widthIn(max = 110.dp).background(
                        if (item.published) colors.secondaryContainer else colors.surfaceVariant,
                        RoundedCornerShape(11.dp)).padding(11.dp, 7.dp),
                        color = if (item.published) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        fontSize = if (value.length <= 3) 17.sp else 14.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                }
            }
            if (included.size > limit) TextButton(onClick = { limit += 30 },
                Modifier.align(Alignment.CenterHorizontally)) { Text("显示更多课程") }
        }
    }
    selected?.let { grade ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(grade.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DetailLine("成绩", if (hidden) "已隐藏" else grade.score.ifBlank { "待公布" })
                    if (!hidden) DetailLine("绩点", grade.point)
                    DetailLine("学分", grade.credit)
                    DetailLine("课程号", grade.code)
                    DetailLine("课程类别", grade.category)
                    DetailLine("考试性质", grade.assessment)
                    DetailLine("授课教师", grade.teacher)
                    if (!hidden) DetailLine("备注", grade.note)
                }
            }, confirmButton = { TextButton(onClick = { selected = null }) { Text("关闭") } })
    }
}
