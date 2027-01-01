package io.github.chencu404.dongfang.tools

import android.annotation.SuppressLint
import android.content.res.Resources
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.ui.lessonTones
import io.github.chencu404.dongfang.ui.paintCampus
import io.github.chencu404.dongfang.ui.paper
import io.github.chencu404.dongfang.ui.periodGroups
import io.github.chencu404.dongfang.ui.tones

internal data class ImageOptions(
    val accent: Accent = Accent.EMBLEM, val dark: Boolean = false, val room: Boolean = true,
    val teacher: Boolean = false, val exams: Boolean = true, val weekend: Boolean = true
)

/** Draws the week without account, seat, grade or note. */
internal object Render {
    private class Ink(val options: ImageOptions) {
        private val paper = paper(options.dark)
        val page = paper.page.toArgb()
        val card = paper.card.toArgb()
        val text = paper.text.toArgb()
        val soft = paper.soft.toArgb()
        val empty = paper.empty.toArgb()
        val main = options.accent.tones(options.dark)[0].toArgb()
        val onMain = options.accent.tones(options.dark)[1].toArgb()
    }

    private fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    // Layout has the same values as LineBreaker, which older systems do not know.
    @SuppressLint("WrongConstant")
    private fun Canvas.block(text: String, paint: TextPaint, x: Float, y: Float, width: Float, lines: Int,
                             center: Boolean = false): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
            .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).build()
        save()
        translate(x, y)
        layout.draw(this)
        restore()
        return y + layout.height
    }

    fun week(table: Timetable, week: Int, exams: List<Sitting>, personal: Personal, options: ImageOptions,
             width: Int, height: Int, transparentPage: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (!transparentPage) canvas.drawColor(Ink(options).card)
        drawWeek(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()), table, week, exams, personal, options)
        return bitmap
    }

    /** Leaves room for the lock screen clock above and shortcuts below. */
    fun wallpaper(resources: Resources, table: Timetable, week: Int, exams: List<Sitting>, personal: Personal, options: ImageOptions,
                  width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        paintCampus(canvas, resources, width, height, height * .15f, options.dark)
        drawWeek(canvas, RectF(width * .04f, height * .27f, width * .96f, height * .85f), table, week, exams, personal, options)
        return bitmap
    }

    private fun drawWeek(canvas: Canvas, area: RectF, table: Timetable, week: Int, exams: List<Sitting>,
                         personal: Personal, options: ImageOptions) {
        val ink = Ink(options)
        val days = (1..if (options.weekend) 7 else 5).map { table.term.date(week, it) }
        val unit = area.width() / 360f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = ink.card
        canvas.drawRoundRect(area, 14 * unit, 14 * unit, fill)
        val pad = 8 * unit
        val left = area.left + pad + 30 * unit
        val column = (area.right - pad - left) / days.size
        var y = area.top + pad + 2 * unit
        y = canvas.block("${table.weekLabel(week)}　${days.first().monthValue}月${days.first().dayOfMonth}日 – ${days.last().monthValue}月${days.last().dayOfMonth}日",
            paint(14 * unit, ink.text, true), area.left + pad, y, area.width() - 2 * pad, 1) + 6 * unit
        val small = paint(9.5f * unit, ink.soft)
        val plans = days.map { table.agenda(it, if (options.exams) exams else emptyList(), personal) }
        days.forEachIndexed { i, day ->
            canvas.block("周${"一二三四五六日"[day.dayOfWeek.value - 1]}\n${day.dayOfMonth}", paint(10.5f * unit, ink.text, true),
                left + i * column, y, column, 2, true)
        }
        y += 30 * unit
        val gap = 1.5f * unit
        fun cell(i: Int, top: Float, bottom: Float, color: Int) {
            fill.color = color
            canvas.drawRoundRect(RectF(left + i * column + gap, top + gap, left + (i + 1) * column - gap, bottom - gap),
                5 * unit, 5 * unit, fill)
        }
        fun words(i: Int, top: Float, bottom: Float, title: String, detail: String, color: Int) {
            canvas.save()
            canvas.clipRect(left + i * column + gap, top + gap, left + (i + 1) * column - gap, bottom - gap)
            val x = left + i * column + gap + 2.5f * unit
            val w = column - 2 * gap - 5 * unit
            val next = canvas.block(title, paint(9.5f * unit, color, true), x, top + gap + 3 * unit, w, 3)
            if (detail.isNotBlank()) canvas.block(detail, paint(8 * unit, color), x, next + unit, w, 2)
            canvas.restore()
        }
        if (plans.any { day -> day.any { it !is Lesson } }) {
            val bottom = y + 48 * unit
            canvas.block("考试\n活动", small, area.left + pad, y + 12 * unit, 28 * unit, 2, true)
            plans.forEachIndexed { i, day ->
                val dated = day.filter { it !is Lesson }
                val first = dated.firstOrNull { it is Sitting } ?: dated.firstOrNull() ?: return@forEachIndexed
                cell(i, y, bottom, ink.main)
                words(i, y, bottom, (first.begin?.toString() ?: "待定") + "\n" + first.title,
                    if (dated.size > 1) "共 ${dated.size} 项" else "", ink.onMain)
            }
            y = bottom
        }
        val row = (area.bottom - pad - y) / 10
        for (n in 1..10) {
            canvas.block("$n\n${Periods.slot(n).first}", small, area.left + pad, y + (n - 1) * row + row / 2 - 10 * unit, 28 * unit, 2, true)
        }
        plans.forEachIndexed { i, day ->
            val groups = day.filterIsInstance<Lesson>().periodGroups()
            val busy = groups.flatMap { it.first..it.second }.toSet()
            for (n in 1..10) if (n !in busy) cell(i, y + (n - 1) * row, y + n * row, ink.empty)
            for ((first, last, group) in groups) {
                val lesson = group.first()
                val (back, front) = lessonTones(lesson, options.dark)
                val top = y + (first - 1) * row
                val bottom = y + last * row
                cell(i, top, bottom, back.toArgb())
                words(i, top, bottom, lesson.title + if (group.size > 1) " 等${group.size}门" else "",
                    listOfNotNull(lesson.course.room.takeIf { options.room }, lesson.course.teacher.takeIf { options.teacher })
                        .filter(String::isNotBlank).joinToString("\n"), front.toArgb())
            }
        }
    }

    /** Term review. Course names can be replaced, and no student information is ever included. */
    fun review(table: Timetable, stats: TermStats, tasksDone: Int, showNames: Boolean, options: ImageOptions): Bitmap {
        val ink = Ink(options)
        val width = 1080
        val rows = stats.courses.sortedByDescending { it.total }.take(12)
        val height = 760 + rows.size * 92 + 130
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(ink.page)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink.main }
        canvas.drawRoundRect(RectF(48f, 48f, 1032f, 330f), 48f, 48f, fill)
        canvas.block("学期回顾", paint(72f, ink.onMain, true), 100f, 100f, 880f, 1)
        canvas.block(table.term.label, paint(38f, ink.onMain), 100f, 212f, 880f, 1)
        val facts = listOf("${stats.finished}" to "已上课次", "${stats.hours}" to "学期总节数", "${stats.early}" to "早课",
            "${stats.evening}" to "晚课", "${stats.teachingDays}" to "上课天数", "$tasksDone" to "完成待办")
        facts.forEachIndexed { i, (value, label) ->
            val x = 60f + i % 3 * 330f
            val y = 370f + i / 3 * 165f
            canvas.block(value, paint(64f, ink.main, true), x, y, 300f, 1, true)
            canvas.block(label, paint(30f, ink.soft), x, y + 82f, 300f, 1, true)
        }
        val max = rows.maxOfOrNull { it.total } ?: 1
        rows.forEachIndexed { i, course ->
            val y = 730f + i * 92f
            canvas.block(if (showNames) course.name else "课程 ${i + 1}", paint(32f, ink.text, true), 72f, y, 720f, 1)
            canvas.block("${course.total} 次", paint(30f, ink.soft), 820f, y, 188f, 1)
            fill.color = ink.empty
            canvas.drawRoundRect(RectF(72f, y + 48f, 1008f, y + 62f), 7f, 7f, fill)
            fill.color = tones(i, options.dark).second.toArgb()
            canvas.drawRoundRect(RectF(72f, y + 48f, 72f + 936f * course.total / max, y + 62f), 7f, 7f, fill)
        }
        canvas.block("由东方课表在本机生成", paint(28f, ink.soft), 72f, height - 80f, 936f, 1, true)
        return bitmap
    }
}
