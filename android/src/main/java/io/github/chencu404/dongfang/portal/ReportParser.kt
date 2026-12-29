package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.*
import kotlinx.serialization.json.*
import org.jsoup.Jsoup

internal data class ReportPage(
    val grades: List<Grade>, val exams: List<Exam>, val pages: Int?, val count: Int?, val pageSize: Int
) {
    val size get() = grades.size + exams.size
    override fun toString() = "ReportPage($size, <redacted>)"
}

internal object ReportParser {
    const val PAGE_SIZE = 100
    const val MAX_PAGES = 20
    private val loginHint = Regex("登录|登陆|会话失效|会话过期|未认证|session.{0,6}(?:expired|timeout)", RegexOption.IGNORE_CASE)
    private val denied = Regex("无权|权限|评教|未开放|尚未开放|不允许|信息确认|暂不开放|未到查询时间")
    private val markup = Regex("""</?[a-zA-Z][^>]*>""")

    fun checkPage(html: String, problem: Problem) {
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("#yhm, #hidMm, input[name=yhm], form[action*=login_slogin]") != null ||
            html.contains("login_slogin.html") || loginHint.containsMatchIn(doc.title()) ||
            doc.text().contains("重新登录")) reject(Problem.EXPIRED)
        if (denied.containsMatchIn(doc.text())) reject(Problem.RESTRICTED)
        reject(problem)
    }

    fun parse(raw: String, kind: ReportKind, term: StudyTerm, student: String, expectedPage: Int): ReportPage {
        val text = raw.removePrefix("\uFEFF").trim()
        val problem = kind.formatIssue
        if (text.startsWith("<")) checkPage(text, problem)
        val root = try {
            Json.parseToJsonElement(text) as? JsonObject ?: reject(problem)
        } catch (_: IllegalArgumentException) {
            reject(problem)
        }
        fun verifyPayload(obj: JsonObject) {
            val hint = obj.field("message", "msg", "errorMessage", "error").orEmpty()
            val code = obj.field("status", "code")
            if (loginHint.containsMatchIn(hint) || code == "401" || obj.field("sessionTimeout") == "true") {
                reject(Problem.EXPIRED)
            }
            if (code == "403" || denied.containsMatchIn(hint)) reject(Problem.RESTRICTED)
            if (obj.field("success") == "false" || code in setOf("500", "404", "-1") ||
                obj.field("error")?.let { it !in listOf("false", "0") } == true) reject(problem)
            verify(obj, student, term)
            (obj["xsxx"] as? JsonObject)?.let { verify(it, student, term) }
        }
        verifyPayload(root)
        val data = root["data"] as? JsonObject ?: root
        if (data !== root) verifyPayload(data)
        val rows = data["items"] as? JsonArray ?: data["rows"] as? JsonArray ?: reject(problem)
        if (rows.size > 1000) reject(problem)

        fun number(vararg keys: String): Int? {
            val rawValue = data.field(*keys) ?: root.field(*keys) ?: return null
            return rawValue.toIntOrNull()?.takeIf { it >= 0 } ?: reject(problem)
        }
        val pages = number("totalPage", "totalPages") ?: if ("rows" in data) number("total") else null
        val count = number("totalResult", "records", "totalCount")
        val pageSize = number("showCount", "pageSize")?.takeIf { it in 1..1000 } ?: PAGE_SIZE
        val index = number("currentPage", "page")
        if (index != null && index != expectedPage && !(index == 0 && expectedPage == 1 && rows.isEmpty())) {
            reject(problem)
        }
        if (pages != null && (pages > MAX_PAGES || (pages < expectedPage && rows.isNotEmpty()))) reject(problem)
        if (count != null && (count > 1000 || count < rows.size || count > 0 && rows.isEmpty())) reject(problem)
        if (rows.isEmpty() && pages != null && pages > expectedPage) reject(problem)

        val grades = mutableListOf<Grade>()
        val exams = mutableListOf<Exam>()
        for (element in rows) {
            val row = element as? JsonObject ?: reject(problem)
            verify(row, student, term)
            fun read(vararg names: String): String {
                val original = row.field(*names).orEmpty()
                if (original.length > 2048) reject(problem)
                val value = if (markup.containsMatchIn(original) || "&nbsp;" in original)
                    Jsoup.parseBodyFragment(original).text().trim() else original.trim()
                if (value.length > 512) reject(problem)
                return value.takeUnless { it.equals("null", true) || it == "undefined" }.orEmpty()
            }
            val name = read("kcmc", "KCMC", "kcmc_zh").ifBlank { reject(problem) }
            val code = read("kch", "KCH", "kcdm")
            when (kind) {
                ReportKind.GRADES -> {
                    if (listOf("cj", "CJ", "cjmc", "zpcj", "bfzcj", "jd", "cjbz", "cjbzmc")
                            .none { it in row }) reject(problem)
                    val score = read("cj", "CJ", "cjmc", "zpcj", "bfzcj")
                    grades += Grade(name, score, read("xf", "XF"), read("jd", "JD"), code,
                        read("kcxzmc", "kclbmc"), read("ksxzmc", "ksxz"), read("jsxm", "jsmc"),
                        read("cjbzmc", "cjbz", "bz"))
                }
                ReportKind.EXAMS -> {
                    if (listOf("kssj", "KSSJ", "ksrq", "ksmc", "ksdd", "cdmc", "zwh", "kcmc_ks",
                            "kscdmc", "ksfs", "ksfs_mc", "kssjks").none { it in row }) reject(problem)
                    val day = read("ksrq", "ksrqmc")
                    val time = read("kssj", "KSSJ", "kssjmc").ifBlank {
                        listOf(read("kssjks", "kssjs"), read("kssjjs", "jssj")).filter(String::isNotBlank)
                            .joinToString("–")
                    }
                    val full = if (day.isNotBlank() && !time.contains(day) && ExamSlot.parse(time).date == null)
                        "$day $time".trim() else time
                    exams += Exam(name, full, read("cdmc", "ksdd", "kscdmc", "kscd"),
                        read("zwh", "kszwh", "zwhmc"), read("cdxqmc", "xqmc", "ksxqmc"),
                        read("ksfsmc", "ksfs_mc", "ksfs", "ksxs"), read("ksmc", "kspcmc"),
                        read("bz1", "bz", "ksbz"), code)
                }
            }
        }
        return ReportPage(grades, exams, pages, count, pageSize)
    }

    private fun verify(obj: JsonObject, student: String, term: StudyTerm) {
        for (key in listOf("xh", "XH")) {
            val id = obj.field(key)
            if (id != null && !id.equals(student, ignoreCase = true)) reject(Problem.ACCOUNT)
        }
        val year = obj.field("xnm", "XNM", "xnmmc")
        if (year != null && year.removeSuffix("学年").trim() !in listOf(term.year.toString(),
                "${term.year}-${term.year + 1}", "${term.year}–${term.year + 1}")) reject(Problem.TERM_MISMATCH)
        val semester = obj.field("xqm", "XQM", "xqmmc") ?: return
        val value = semester.removePrefix("第").removeSuffix("学期").trim()
        if (value !in listOf(term.code, term.semester.toString(), if (term.semester == 1) "一" else "二")) {
            reject(Problem.TERM_MISMATCH)
        }
    }
}
