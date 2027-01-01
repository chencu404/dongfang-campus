package io.github.chencu404.dongfang.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import io.github.chencu404.dongfang.CampusApp
import io.github.chencu404.dongfang.MainActivity
import io.github.chencu404.dongfang.R
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.ImageOptions
import io.github.chencu404.dongfang.tools.Render
import io.github.chencu404.dongfang.tools.Weather
import io.github.chencu404.dongfang.ui.paper
import io.github.chencu404.dongfang.ui.stamp
import io.github.chencu404.dongfang.ui.tones
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What the home screen may show. Seats, grades, notes and the student number are never part of it. */
internal data class WidgetData(
    val table: Timetable?, val exams: List<Sitting>, val personal: Personal, val settings: Settings,
    val weather: Weather?, val updated: Long, val now: LocalDateTime, val message: String = ""
)

internal object Widgets {
    private val providers = mapOf(WidgetKind.TODAY to TodayWidget::class.java, WidgetKind.NEXT to NextWidget::class.java,
        WidgetKind.WEEK to WeekWidget::class.java, WidgetKind.CAMPUS to CampusWidget::class.java)
    private val rows = listOf(R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5, R.id.row6)

    /** Asks the launcher to add a widget. False when it can only be added by hand. */
    fun pin(context: Context, kind: WidgetKind): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(ComponentName(context, providers.getValue(kind)), null, null)
    }

    private suspend fun load(app: CampusApp): WidgetData {
        val now = LocalDateTime.now(beijing)
        fun failed(text: String) = WidgetData(null, emptyList(), Personal(), app.settings.state.value, null, 0, now, text)
        return try {
            app.repository.initialize()
            val account = app.repository.state.value
            if (account.owner == null) return failed("登录后显示课表")
            app.personal.open(account.owner)
            WidgetData(account.table, account.report(ReportKind.EXAMS)?.exams.orEmpty().sittings(), app.personal.state.value,
                app.settings.state.value, app.weather.state.value.takeIf { app.settings.state.value.weather }, account.updated, now,
                if (account.table == null) "还没有课表，打开应用同步" else "")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { failed("请解锁设备后打开应用") }
    }

    suspend fun update(app: CampusApp) {
        val manager = AppWidgetManager.getInstance(app)
        val installed = providers.mapValues { manager.getAppWidgetIds(ComponentName(app, it.value)) }.filterValues { it.isNotEmpty() }
        if (installed.isEmpty()) return
        val data = load(app)
        for ((kind, ids) in installed) manager.updateAppWidget(ids, views(app, kind, data))
        schedule(app, data)
    }

    /** Redraws when the next class starts or ends, and shortly after midnight. Inexact, so it costs little power. */
    private fun schedule(context: Context, data: WidgetData) {
        val today = data.now.toLocalDate()
        val times = data.table?.agenda(today, data.exams, data.personal).orEmpty()
            .flatMap { listOfNotNull(it.begin, it.end) }.map(today::atTime).filter { it > data.now }
        val next = (times + today.plusDays(1).atTime(0, 1)).min()
        val intent = PendingIntent.getBroadcast(context, 1, Intent(context, WidgetTick::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        context.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.RTC, next.plusSeconds(5).atZone(beijing).toInstant().toEpochMilli(), intent)
    }

    fun views(context: Context, kind: WidgetKind, data: WidgetData): RemoteViews {
        val options = data.settings.widgets[kind] ?: WidgetOptions()
        val accent = options.accent ?: data.settings.accent
        val main = accent.tones(options.dark)[0].toArgb()
        val paper = paper(options.dark)
        val text = paper.text.toArgb()
        val soft = paper.soft.toArgb()
        val views = RemoteViews(context.packageName, when (kind) {
            WidgetKind.WEEK -> R.layout.widget_week
            WidgetKind.NEXT -> R.layout.widget_next
            else -> R.layout.widget_list
        })
        views.setInt(R.id.back, "setColorFilter", paper.card.toArgb())
        views.setTextColor(R.id.title, main)
        views.setTextColor(R.id.footer, soft)
        views.setTextViewText(R.id.footer, if (data.updated > 0) "更新于 ${stamp(data.updated)}" else "东方晓课")
        views.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        val today = data.now.toLocalDate()
        val table = data.table
        val plans = table?.agenda(today, data.exams, data.personal).orEmpty()
        /** The name keeps the text colour and everything around it is quieter, so a row needs no separators. */
        fun row(name: String, after: String = "", before: String = ""): CharSequence = SpannableStringBuilder().apply {
            if (before.isNotBlank()) append("$before  ", ForegroundColorSpan(soft), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append(name)
            if (after.isNotBlank()) append("  $after", ForegroundColorSpan(soft), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fun place(plan: Plan) = if (!options.room) "" else when (plan) {
            is Lesson -> plan.course.room
            is Sitting -> plan.exam.room
            is Event -> plan.entry.place
        }
        fun line(plan: Plan) = row("${if (plan is Sitting) "考试 " else ""}${plan.title}", place(plan), "${plan.begin ?: "待定"}")
        fun list(lines: List<CharSequence>) = rows.forEachIndexed { i, id ->
            views.setViewVisibility(id, if (i < lines.size) View.VISIBLE else View.GONE)
            views.setTextColor(id, text)
            views.setTextViewText(id, lines.getOrNull(i) ?: "")
        }
        when (kind) {
            WidgetKind.TODAY -> {
                views.setTextViewText(R.id.title, row("${today.monthValue}月${today.dayOfMonth}日 周${"一二三四五六日"[today.dayOfWeek.value - 1]}",
                    table?.let { it.weekLabel(it.term.week(today)) }.orEmpty()))
                // Finished classes give way so that the rest of the day fits.
                val left = plans.filter { plan -> plan.end?.let { today.atTime(it) > data.now } != false }
                list(when {
                    data.message.isNotEmpty() -> listOf(data.message)
                    plans.isEmpty() -> listOf("今天没有安排")
                    left.isEmpty() -> listOf("今天的安排已结束")
                    left.size > rows.size -> left.take(rows.size - 1).map(::line) + "另有 ${left.size - rows.size + 1} 项"
                    else -> left.map(::line)
                })
            }
            WidgetKind.CAMPUS -> {
                views.setTextViewText(R.id.title, "校园综合")
                val tasks = data.personal.tasks.openTasks()
                list(if (data.message.isNotEmpty()) listOf(data.message) else listOfNotNull(
                    "今天 ${plans.size} 项安排",
                    data.weather?.let { "${it.text} ${it.temperature.toInt()}°（${it.low.toInt()}° ~ ${it.high.toInt()}°）Open-Meteo" }
                ) + upcoming(today, data.personal, data.exams, table).take(2).map { row(it.title, daysText(today, it.date)) } +
                    tasks.take(2).map { row("☐ ${it.title}", it.dueText(today)) })
            }
            WidgetKind.NEXT -> {
                val current = plans.highlight(today, data.now)
                val next = current
                    ?: table?.agenda(today.plusDays(1), data.exams, data.personal)?.highlight(today.plusDays(1), data.now)
                val plan = next?.plan
                val isToday = current != null
                views.setTextColor(R.id.name, text)
                views.setTextColor(R.id.place, soft)
                views.setTextColor(R.id.timer, main)
                views.setTextViewText(R.id.title, when {
                    plan == null -> "东方晓课"
                    !isToday -> "明天首项"
                    next.active -> "正在进行"
                    else -> "下一项"
                })
                // Shares the title row, so only the time is shown while the data is from today.
                views.setTextViewText(R.id.footer, if (data.updated == 0L) "" else stamp(data.updated).let {
                    if (it.startsWith("${today.monthValue}月${today.dayOfMonth}日 ")) it.substringAfter(' ') else it.substringBefore(' ')
                } + " 更新")
                views.setTextViewText(R.id.name, plan?.title ?: data.message.ifEmpty { "今明两天没有安排" })
                views.setTextViewText(R.id.place, plan?.let {
                    "${it.begin ?: "待定"}${it.end?.let { end -> "–$end" }.orEmpty()}  ${place(it)}".trim() }.orEmpty())
                val target = if (!isToday) null else if (next?.active == true) plan?.end else plan?.begin
                val left = target?.let { Duration.between(data.now, today.atTime(it)).toMillis() } ?: 0
                val counting = options.countdown && left > 0
                views.setViewVisibility(R.id.timer, if (counting) View.VISIBLE else View.GONE)
                if (counting) views.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + left,
                    if (next?.active == true) "%s 后结束" else "%s 后开始", true)
                else views.setChronometer(R.id.timer, 0, null, false)
                views.setChronometerCountDown(R.id.timer, true)
            }
            WidgetKind.WEEK -> {
                views.setTextViewText(R.id.title, data.message)
                views.setViewVisibility(R.id.title, if (data.message.isEmpty()) View.GONE else View.VISIBLE)
                if (table != null) {
                    val days = data.exams.map { it.date } + data.personal.days()
                    val week = table.term.week(table.focus(today, days)).coerceIn(table.span(days))
                    // Kept small because the picture travels to the launcher in one transaction.
                    views.setImageViewBitmap(R.id.image, Render.week(table, week, data.exams, data.personal, ImageOptions(
                        accent, options.dark, options.room, weekend = data.settings.week.weekend), 640, 860, true))
                }
            }
        }
        return views
    }
}

abstract class DongfangWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
}

private fun BroadcastReceiver.refresh(context: Context) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try { Widgets.update(context.applicationContext as CampusApp) } finally { pending.finish() }
    }
}

class TodayWidget : DongfangWidget()
class NextWidget : DongfangWidget()
class WeekWidget : DongfangWidget()
class CampusWidget : DongfangWidget()

class WidgetTick : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = refresh(context)
}
