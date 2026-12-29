package io.github.chencu404.dongfang.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

@Serializable
internal enum class ReportKind(val title: String) {
    GRADES("成绩"), EXAMS("考试");

    val formatIssue get() = if (this == GRADES) Problem.GRADE_FORMAT else Problem.EXAM_FORMAT
}

@Serializable
internal data class StudyTerm(val year: Int, val semester: Int) {
    init { require(year in 2000..2099 && semester in 1..2) }
    val code get() = if (semester == 1) "3" else "12"
    val label get() = "$year–${year + 1} 学年 · 第${if (semester == 1) "一" else "二"}学期"
    val key get() = "$year-$semester"
    fun previous() = if (semester == 2) copy(semester = 1) else StudyTerm(year - 1, 2)
    fun choices(): List<StudyTerm> = generateSequence(this) {
        if (it.year == 2000 && it.semester == 1) null else it.previous()
    }.take(12).toList()
}

internal val Term.studyTerm get() = StudyTerm(year, semester)

@Serializable
internal data class Grade(
    val name: String,
    val score: String,
    val credit: String = "",
    val point: String = "",
    val code: String = "",
    val category: String = "",
    val assessment: String = "",
    val teacher: String = "",
    val note: String = ""
) {
    val published get() = score !in listOf("", "-", "--", "暂无", "待录入", "未录入", "待公布", "未公布", "未发布")
    override fun toString() = "Grade(<redacted>)"
}

@Serializable
internal data class Exam(
    val name: String,
    val rawTime: String,
    val room: String = "",
    val seat: String = "",
    val campus: String = "",
    val mode: String = "",
    val batch: String = "",
    val note: String = "",
    val code: String = ""
) {
    val slot: ExamSlot get() = ExamSlot.parse(rawTime)
    override fun toString() = "Exam(<redacted>)"
}

internal enum class ExamPhase { UPCOMING, ONGOING, PAST, UNDATED }

internal data class ExamSlot(val date: LocalDate?, val start: LocalTime?, val end: LocalTime?) {
    fun phase(now: LocalDateTime): ExamPhase = when {
        date == null -> ExamPhase.UNDATED
        date < now.toLocalDate() -> ExamPhase.PAST
        date > now.toLocalDate() -> ExamPhase.UPCOMING
        end != null && now.toLocalTime() >= end -> ExamPhase.PAST
        start != null && end != null && now.toLocalTime() >= start -> ExamPhase.ONGOING
        else -> ExamPhase.UPCOMING
    }

    fun relative(now: LocalDateTime): String {
        if (date == null) return "时间待核对"
        if (phase(now) == ExamPhase.ONGOING) return "进行中"
        if (phase(now) == ExamPhase.PAST) return "已结束"
        val days = ChronoUnit.DAYS.between(now.toLocalDate(), date)
        return when (days) {
            0L -> "今天"
            1L -> "明天"
            else -> "${days} 天后"
        }
    }

    companion object {
        private val day = Regex("""(?<!\d)(20\d{2})\s*[年./-]\s*(\d{1,2})\s*[月./-]\s*(\d{1,2})(?!\d)""")
        private val clock = Regex("""(?<!\d)([01]?\d|2[0-3])\s*[:：]\s*([0-5]\d)(?!\d)""")

        // Keep the original school text, including nonstandard times and tentative rows.
        fun parse(text: String): ExamSlot {
            val unknown = ExamSlot(null, null, null)
            val dates = day.findAll(text).toList()
            val match = dates.firstOrNull() ?: return unknown
            fun date(m: MatchResult) = runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()
            val value = date(match) ?: return unknown
            if (dates.drop(1).any { date(it) != value }) return unknown
            val times = clock.findAll(text).map {
                LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt())
            }.toList()
            if (times.size > 2) return ExamSlot(value, null, null)
            val first = times.firstOrNull()
            val last = times.getOrNull(1)?.takeIf { first != null && it > first }
            return ExamSlot(value, first, last)
        }
    }
}

/** One independent cache entry per type and semester. Zero updated means no complete response yet. */
@Serializable
internal data class Report(
    val kind: ReportKind,
    val term: StudyTerm,
    val grades: List<Grade> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val updated: Long = 0,
    val attempted: Long = 0,
    val issue: Problem? = null
) {
    init {
        require(if (kind == ReportKind.GRADES) exams.isEmpty() else grades.isEmpty())
        require(grades.size + exams.size <= 1000)
    }
    val empty get() = grades.isEmpty() && exams.isEmpty()
    override fun toString() = "Report($kind, ${term.key}, <redacted>)"
}

internal fun List<Report>.forTerm(kind: ReportKind, term: StudyTerm?) =
    firstOrNull { it.kind == kind && it.term == term }

internal fun exampleReport(kind: ReportKind, current: StudyTerm, term: StudyTerm, today: LocalDate): Report {
    val active = term == current
    if (kind == ReportKind.GRADES) return Report(kind, term, grades = if (active) listOf(
        Grade("数据结构", "92", "4.0", "4.2", "CS206", "专业必修", "正常考试", "赵老师"),
        Grade("大学英语", "优秀", "2.0", "4.0", "EN110", "公共必修", "期末考查", "陈老师"),
        Grade("高等数学", "86", "4.0", "3.6", "MA106", "公共必修", "正常考试", "林老师"),
        Grade("大学体育", "合格", "1.0", "", "PE102", "公共必修", "期末考查", "徐老师"),
        Grade("数字电路", "", "3.0", code = "EE204", category = "专业必修")
    ) else listOf(
        Grade("程序设计", "88", "3.0", "3.8", "CS101", "专业必修"),
        Grade("计算机导论", "良好", "2.0", "3.5", "CS103", "专业必修")
    ))
    val base = if (active) today else today.minusMonths(6)
    return Report(kind, term, exams = listOf(
        Exam("高等数学", "${base.plusDays(1)} 08:30–10:30", "主楼 A302", "18", "主校区", "闭卷", "期末考试"),
        Exam("数据结构", "${base.plusDays(3)} 13:30–15:30", "二教 E401", "06", "主校区", "笔试", "期末考试"),
        Exam("大学英语", "${base.minusDays(1)} 09:00–11:00", "一教 C205", "23", "主校区", "闭卷"),
        Exam("数字电路", "待教务处通知", mode = "机考")
    ))
}
