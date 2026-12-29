package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.*
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import org.jsoup.Jsoup

@Serializable
internal enum class GradePage(val path: String) {
    PERSONAL("cjcx/cjcx_cxXsgrcj.html"),
    INDIVIDUAL("cjcx/cjcx_cxDgXscj.html")
}

/** Store menu choices, never an arbitrary URL, script, student identifier or page body. */
@Serializable
internal data class StudentRoutes(
    val gradePage: GradePage = GradePage.PERSONAL,
    val gradeMenu: String = "N305005",
    val examMenu: String = "N358105"
) {
    init {
        require(gradeMenu.matches(Regex("N30[0-9]{2,8}")))
        require(examMenu.matches(Regex("N35[0-9]{2,8}")))
    }

    fun path(kind: ReportKind) = if (kind == ReportKind.GRADES) gradePage.path else EXAMS
    fun menu(kind: ReportKind) = if (kind == ReportKind.GRADES) gradeMenu else examMenu

    companion object {
        const val EXAMS = "kwgl/kscx_cxXsksxxIndex.html"

        fun fromPage(html: String): StudentRoutes? {
            val raw = html.replace("\\/", "/")
            val grade = GradePage.entries.firstOrNull { raw.contains(it.path) }
            if (grade == null && !raw.contains(EXAMS)) return null
            val doc = Jsoup.parse(raw)
            fun menuFor(path: String, family: String, fallback: String): String {
                val node = doc.select("a,li,button,[data-url]").firstOrNull { el ->
                    el.attributes().any { it.value.contains(path) }
                } ?: return fallback
                val code = Regex("""(?<![a-zA-Z0-9])($family[0-9]{2,8})(?![a-zA-Z0-9])""")
                return code.find(node.attributes().toString())?.groupValues?.get(1) ?: fallback
            }
            val page = grade ?: GradePage.PERSONAL
            return StudentRoutes(page, menuFor(page.path, "N30", "N305005"),
                menuFor(EXAMS, "N35", "N358105"))
        }
    }
}

internal class ReportDownload(val report: Report, val session: Session)

internal class ReportClient(private val wire: Transport) {
    suspend fun fetch(student: String, session: Session, kind: ReportKind, term: StudyTerm): ReportDownload {
        val routes = session.routes ?: menus()
        val path = routes.path(kind)
        val menu = routes.menu(kind)
        val index = "$path?gnmkdm=$menu&layout=default"
        val query = "$path?doType=query&gnmkdm=$menu"
        val grades = mutableListOf<Grade>()
        val exams = mutableListOf<Exam>()
        val pages = mutableSetOf<ReportPage>()
        val problem = kind.formatIssue
        var total: Int? = null
        var pageCount: Int? = null
        var current = 1
        while (true) {
            if (current > ReportParser.MAX_PAGES) reject(problem)
            val form = FormBody.Builder()
                .add("xnm", term.year.toString())
                .add("xqm", term.code)
                .add("_search", "false")
                .add("nd", System.currentTimeMillis().toString())
                .add("queryModel.showCount", ReportParser.PAGE_SIZE.toString())
                .add("queryModel.currentPage", current.toString())
                .add("queryModel.sortName", "")
                .add("queryModel.sortOrder", "asc")
                .add("time", (current - 1).toString())
                .build()
            val response = wire.request(query, form, index, ajax = true, forbidden = Problem.RESTRICTED)
            if (response.url.encodedPath.endsWith("/xtgl/login_slogin.html")) reject(Problem.EXPIRED)
            val page = ReportParser.parse(response.text, kind, term, student, current)
            if (!pages.add(page)) reject(problem)
            if (total != null && page.count != null && total != page.count) reject(problem)
            if (pageCount != null && page.pages != null && pageCount != page.pages) reject(problem)
            total = total ?: page.count
            pageCount = pageCount ?: page.pages
            grades += page.grades
            exams += page.exams
            val size = grades.size + exams.size
            if (size > 1000 || total != null && size > total) reject(problem)
            val hasMore = when {
                pageCount != null -> current < pageCount
                total != null -> size < total
                else -> page.size >= page.pageSize
            }
            if (!hasMore) {
                if (total != null && total != size) reject(problem)
                break
            }
            if (page.size == 0 || total == size) reject(problem)
            current++
        }
        val saved = wire.snapshot()
        if (saved.isEmpty()) reject(Problem.EXPIRED)
        return ReportDownload(Report(kind, term, grades, exams), Session(saved, session.homeTerm, routes))
    }

    private suspend fun menus(): StudentRoutes {
        // Existing installations may have a valid 0.2.0 session without stored menu choices.
        val reply = wire.request("xtgl/index_initMenu.html?jsdm=xs&echarts=1")
        if (reply.url.encodedPath.endsWith("/xtgl/login_slogin.html") ||
            Jsoup.parse(reply.text).selectFirst("form input[name=yhm],#hidMm") != null) reject(Problem.EXPIRED)
        return StudentRoutes.fromPage(reply.text) ?: StudentRoutes()
    }
}
