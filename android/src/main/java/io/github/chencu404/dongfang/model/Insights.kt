package io.github.chencu404.dongfang.model

import java.time.LocalDate
import java.time.LocalDateTime

internal data class CourseProgress(val name: String, val total: Int, val finished: Int) {
    val left get() = total - finished
}

internal data class TermStats(
    val courses: List<CourseProgress>, val early: Int, val evening: Int, val hours: Int,
    val busiest: Int?, val teachingDays: Int
) {
    val total get() = courses.sumOf { it.total }
    val finished get() = courses.sumOf { it.finished }
}

/** Counts real sessions after holidays, make-up days, single moves and hidden courses. */
internal fun Timetable.stats(personal: Personal, now: LocalDateTime): TermStats {
    val first = term.date(1, 1)
    val days = (0L until weeks * 7L).map(first::plusDays) + personal.days().filter { term.week(it) !in 1..weeks }
    val sessions = days.distinct().flatMap { day -> lessons(day, personal)
        .filter { it.entry == null || it.entry.kind == EntryKind.COURSE }.map { day to it } }
    return TermStats(
        sessions.groupBy { it.second.title }.map { (name, all) ->
            CourseProgress(name, all.size, all.count { (day, lesson) -> day.atTime(lesson.end) <= now })
        }.sortedWith(compareByDescending<CourseProgress> { it.left }.thenBy { it.name }),
        early = sessions.count { it.second.course.first == 1 },
        evening = sessions.count { it.second.course.last >= 9 },
        hours = sessions.sumOf { (_, lesson) -> lesson.course.last - lesson.course.first + 1 },
        busiest = sessions.groupingBy { it.first.dayOfWeek.value }.eachCount().maxByOrNull { it.value }?.key,
        teachingDays = sessions.map { it.first }.distinct().size
    )
}

internal data class Holiday(val name: String, val from: LocalDate, val to: LocalDate, val workdays: List<LocalDate>) {
    val days get() = generateSequence(from) { it.plusDays(1).takeIf { next -> next <= to } }.toList()
}

/**
 * State Council notice 国办发明电〔2026〕10号. The university publishes its own arrangements, so these are
 * suggestions and never cancel a class unless the user applies them.
 */
internal val holidays: List<Holiday> = run {
    fun h(name: String, from: String, to: String, vararg work: String) =
        Holiday(name, LocalDate.parse("2027-$from"), LocalDate.parse("2027-$to"), work.map { LocalDate.parse("2027-$it") })
    listOf(h("元旦", "01-01", "01-03"), h("春节", "02-05", "02-13", "01-31", "02-14"), h("清明节", "04-03", "04-05"),
        h("劳动节", "05-01", "05-05", "05-08"), h("端午节", "06-09", "06-09"), h("中秋节", "09-15", "09-15"),
        h("国庆节", "10-01", "10-07", "09-26", "10-09"))
}

internal data class Upcoming(val title: String, val date: LocalDate, val id: String? = null)

/** Personal countdowns, exams, the next public holiday and the end of term, nearest first. */
internal fun upcoming(today: LocalDate, personal: Personal, exams: List<Sitting>, table: Timetable?): List<Upcoming> =
    (personal.countdowns.map { Upcoming(it.title, LocalDate.parse(it.date), it.id) } +
        listOfNotNull(exams.filter { it.date >= today }.minByOrNull { it.date }?.let { Upcoming("${it.title}考试", it.date) },
            holidays.firstOrNull { it.from >= today }?.let { Upcoming("${it.name}放假", it.from) },
            table?.let { Upcoming("学期结束", it.term.date(it.weeks, 7)) }))
        .filter { it.date >= today }.sortedBy { it.date }

internal fun daysText(today: LocalDate, date: LocalDate) = when (val days = date.toEpochDay() - today.toEpochDay()) {
    0L -> "今天"
    1L -> "明天"
    else -> "还有 $days 天"
}

/** Short daily summary, most useful first. Empty when there is nothing worth saying. */
internal fun briefing(now: LocalDateTime, plans: List<Plan>, exams: List<Sitting>, tasks: List<Task>, warning: String? = null): List<String> {
    val today = now.toLocalDate()
    val classes = plans.filterIsInstance<Lesson>()
    val due = tasks.filter { !it.done && it.dueDate == today }
    val late = tasks.count { it.overdue(today) }
    val exam = exams.filter { it.date >= today }.minWithOrNull(compareBy({ it.date }, { it.begin }))
    return listOfNotNull(
        if (classes.isEmpty()) null else "今天 ${classes.size} 节课，${classes.first().begin} 开始，${classes.maxOf { it.end }} 结束",
        exam?.takeIf { it.date <= today.plusDays(14) }?.let {
            "${it.title}考试${daysText(today, it.date).let { d -> if (d.startsWith("还")) "$d" else "就在$d" }}"
        },
        if (due.isEmpty()) null else "今天截止：${due.take(2).joinToString("、") { it.title }}${if (due.size > 2) " 等 ${due.size} 项" else ""}",
        if (late == 0) null else "有 $late 项待办已逾期",
        warning
    )
}

/** Sections in which nobody has class during [week], by weekday. */
internal fun commonFree(tables: List<Timetable>, monday: LocalDate): Map<Int, List<Int>> = (1..7).associateWith { day ->
    val date = monday.plusDays(day - 1L)
    val busy = tables.flatMap { it.on(date) }.flatMap { it.first..it.last }.toSet()
    (1..10).filter { it !in busy }
}

internal fun sectionRanges(sections: List<Int>): String {
    if (sections.isEmpty()) return "无"
    val out = mutableListOf<IntRange>()
    for (n in sections) if (out.lastOrNull()?.last == n - 1) out[out.lastIndex] = out.last().first..n else out += n..n
    return out.joinToString("、") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" } + " 节"
}

internal enum class HitKind(val title: String) {
    COURSE("课程"), GRADE("成绩"), EXAM("考试"), TASK("待办"), CALENDAR("校历"), SETTING("功能")
}
internal data class Hit(val kind: HitKind, val title: String, val detail: String, val target: String = "")

internal fun search(
    query: String, table: Timetable?, personal: Personal, reports: List<Report>, pages: List<Pair<String, String>>
): List<Hit> {
    val key = query.trim()
    if (key.isEmpty()) return emptyList()
    fun match(vararg text: String) = text.any { it.contains(key, ignoreCase = true) }
    fun words(vararg text: String) = text.filter(String::isNotBlank).joinToString("，")
    val courses = table?.courses.orEmpty().filter {
        match(it.name, it.teacher, it.room, personal.styles[it.name]?.alias.orEmpty(), personal.styles[it.name]?.note.orEmpty())
    }.map { Hit(HitKind.COURSE, it.name, words("${it.weekday} ${it.sections}", it.room.ifBlank { "地点待定" }, it.teacher), it.name) }
    val own = personal.entries.filter { match(it.name, it.place, it.note) }
        .map { Hit(HitKind.COURSE, it.name, words(it.kind.title, it.date ?: it.course?.weekday.orEmpty(), it.place), it.id) }
    val grades = reports.filter { it.kind == ReportKind.GRADES }.flatMap { r ->
        // Scores stay on the grade page, where the hide switch applies.
        r.grades.filter { match(it.name, it.code, it.teacher) }.map { Hit(HitKind.GRADE, it.name, r.term.label) }
    }
    val exams = reports.filter { it.kind == ReportKind.EXAMS }.flatMap { r ->
        r.exams.filter { match(it.name, it.room, it.code) }.map { Hit(HitKind.EXAM, it.name, it.rawTime.ifBlank { "时间待通知" }) }
    }
    val tasks = personal.tasks.filter { match(it.title, it.note, it.course) }
        .map { Hit(HitKind.TASK, it.title, if (it.done) "已完成" else it.due ?: "无截止日期", it.id) }
    val calendar = holidays.filter { match(it.name) }.map { Hit(HitKind.CALENDAR, it.name, "${it.from} 至 ${it.to}") } +
        personal.countdowns.filter { match(it.title) }.map { Hit(HitKind.CALENDAR, it.title, it.date) }
    val settings = pages.filter { match(it.first) }.map { Hit(HitKind.SETTING, it.first, "打开", it.second) }
    return (courses + own + exams + tasks + grades + calendar + settings).distinct().take(200)
}
