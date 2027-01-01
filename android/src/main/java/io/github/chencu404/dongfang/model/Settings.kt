package io.github.chencu404.dongfang.model

import java.time.LocalTime
import kotlinx.serialization.Serializable

@Serializable internal enum class ThemeMode(val title: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }
@Serializable internal enum class Accent(val title: String) { EMBLEM("校徽蓝"), SUNSET("暖阳"), LAKE("湖蓝"), PINE("松绿"), PLUM("梅紫") }
@Serializable internal enum class PeriodPlan(val title: String) { SCHOOL("学校作息"), WINTER("冬季"), SUMMER("夏季") }

@Serializable
internal enum class Module(val title: String) {
    HERO("当前课程"), CALENDAR("日期选择"), BRIEF("每日简报"), AGENDA("当天安排"),
    TOMORROW("明日概览"), TASKS("近期待办"), COUNTDOWN("倒计时"), POWER("宿舍用电"), WEATHER("天气"), PET("雪团")
}

@Serializable
internal data class WeekOptions(
    val weekend: Boolean = true, val room: Boolean = true, val teacher: Boolean = false,
    val note: Boolean = false, val opacity: Int = 100
) { init { require(opacity in 30..100) } }

@Serializable
internal enum class WidgetKind(val title: String) {
    TODAY("今日课表"), NEXT("下一节课"), WEEK("完整周表"), CAMPUS("校园综合")
}

@Serializable
internal data class WidgetOptions(
    val accent: Accent? = null, val dark: Boolean = false, val room: Boolean = true, val countdown: Boolean = true
)

/** Preferences only. Nothing here identifies the student, so it can be exported and moved. */
@Serializable
internal data class Settings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.EMBLEM,
    val background: Boolean = false,
    val motion: Boolean = true,
    val order: List<Module> = Module.entries,
    val hidden: Set<Module> = setOf(Module.WEATHER, Module.PET),
    val week: WeekOptions = WeekOptions(),
    val plan: PeriodPlan = PeriodPlan.SCHOOL,
    val winter: List<ClassTime> = schoolTimes,
    val summer: List<ClassTime> = schoolTimes,
    val widgets: Map<WidgetKind, WidgetOptions> = emptyMap(),
    val rooms: Set<String> = emptySet(),
    /** Look for a new version of the app once a day. */
    val updates: Boolean = true
) {
    init { require(valid(winter) && valid(summer)) }
    val weather get() = Module.WEATHER !in hidden
    /** Also covers modules added by a later version than the one that saved the order. */
    val modules get() = (order.distinct() + Module.entries.filter { it !in order }).filter { it !in hidden }
    val times: List<ClassTime>? get() = when (plan) {
        PeriodPlan.SCHOOL -> null
        PeriodPlan.WINTER -> winter
        PeriodPlan.SUMMER -> summer
    }
    fun move(module: Module, by: Int): Settings {
        val all = (order.distinct() + Module.entries.filter { it !in order }).toMutableList()
        val from = all.indexOf(module)
        val to = (from + by).coerceIn(all.indices)
        all.add(to, all.removeAt(from))
        return copy(order = all)
    }

    companion object {
        fun valid(times: List<ClassTime>) = times.size == 10 &&
            times.all { it.start < it.stop } && times.zipWithNext().all { (a, b) -> a.stop <= b.start }
    }
}

@Serializable
internal data class ClassTime(val begin: String, val end: String) {
    val start: LocalTime get() = LocalTime.parse(begin)
    val stop: LocalTime get() = LocalTime.parse(end)
}

internal val schoolTimes: List<ClassTime> = (1..10).map { Periods.school(it).let { (a, b) -> ClassTime(a, b) } }
