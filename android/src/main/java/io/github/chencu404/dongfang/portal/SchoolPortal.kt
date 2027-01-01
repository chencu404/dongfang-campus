package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.CampusException
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.ReportKind
import io.github.chencu404.dongfang.model.RoomQuery
import io.github.chencu404.dongfang.model.RoomResult
import io.github.chencu404.dongfang.model.StudyTerm
import io.github.chencu404.dongfang.model.Term
import io.github.chencu404.dongfang.model.Timetable
import io.github.chencu404.dongfang.model.reject
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.security.PublicKey
import java.util.concurrent.CancellationException

const val SCHOOL_LOGIN = "https://jw.hljeu.edu.cn/jwglxt/xtgl/login_slogin.html"
private const val LOGIN = "xtgl/login_slogin.html"
private const val TABLE_PAGE = "kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N2151&layout=default"

@Serializable
internal class Session(
    val cookies: List<SessionCookie>,
    val homeTerm: Term? = null,
    val routes: StudentRoutes? = null
) {
    init { require(cookies.isNotEmpty()) }
    override fun toString() = "Session(<redacted>)"
}

internal class Download(val timetable: Timetable, val session: Session)

internal interface CampusPortal {
    suspend fun login(student: String, password: CharArray, captcha: String): Session
    suspend fun download(student: String, session: Session): Download
    suspend fun report(student: String, session: Session, kind: ReportKind, term: StudyTerm): ReportDownload
    /** Reads another semester. Implementations must prove that the reply belongs to [term]. */
    suspend fun preview(student: String, session: Session, term: StudyTerm): Download = reject(Problem.RESTRICTED)
    suspend fun rooms(session: Session, query: RoomQuery): Pair<RoomResult, Session> = reject(Problem.RESTRICTED)
    val challenge: ByteArray?
    suspend fun refreshChallenge()
    fun abandon()
}

private class Pending(
    val wire: Transport,
    val form: LoginForm,
    val key: PublicKey,
    var image: ByteArray? = null
)

/** All interactive state is scoped to one sign-in attempt. Sync uses a separate, read-only API. */
internal class SchoolPortal(
    private val base: HttpUrl = "https://jw.hljeu.edu.cn/jwglxt/".toHttpUrl(),
    private val http: OkHttpClient = OkHttpClient()
) : CampusPortal {
    private var pending: Pending? = null
    override val challenge get() = pending?.image

    override fun abandon() {
        pending = null
    }

    private suspend fun prepare(wire: Transport, page: Document, captcha: Boolean = false): Pending {
        val form = LoginForm.from(page, captcha)
        val reply = wire.request("xtgl/login_getPublicKey.html?time=${System.currentTimeMillis()}",
            referer = LOGIN, ajax = true, limit = 32_768)
        val key = LoginForm.publicKey(reply.text)
        val state = Pending(wire, form, key)
        if (form.captcha) {
            state.image = captchaImage(wire)
            pending = state
            reject(Problem.CAPTCHA)
        }
        return state
    }

    private suspend fun openForm(): Pending {
        val wire = Transport(base, emptyList(), http)
        val reply = wire.request(LOGIN)
        if (!reply.url.encodedPath.endsWith("/$LOGIN")) reject(Problem.SECOND_FACTOR)
        return prepare(wire, Jsoup.parse(reply.text))
    }

    // Used by the opt-in installation smoke test. It makes no submission and receives no user input.
    internal suspend fun checkPublicForm() {
        openForm()
    }

    private suspend fun captchaImage(wire: Transport): ByteArray {
        val response = wire.request("kaptcha?time=${System.currentTimeMillis()}", referer = LOGIN, limit = 262_144)
        if (response.type?.startsWith("image/") != true || response.bytes.isEmpty()) reject(Problem.SECOND_FACTOR)
        return response.bytes
    }

    override suspend fun refreshChallenge() {
        val attempt = pending ?: reject(Problem.EXPIRED)
        attempt.image = captchaImage(attempt.wire)
    }

    override suspend fun login(student: String, password: CharArray, captcha: String): Session {
        try {
            if (student.isBlank() || student.length > 50 || password.isEmpty()) reject(Problem.LOGIN)
            val state = pending ?: openForm()
            if (state.form.captcha && captcha.isBlank()) reject(Problem.CAPTCHA)
            pending = null
            val form = state.form.body(student, password, captcha, state.key)
            password.fill('\u0000')
            // Respect the information-confirmation gate used by the official form.
            val confirmation = state.wire.request("xtgl/yhgl_cxXxqrCheck.html",
                FormBody.Builder().add("yhm", student).build(), LOGIN, ajax = true, limit = 32_768)
            if (confirmation.text.trim() !in setOf("false", "0", "null", "\"\"")) reject(Problem.SECOND_FACTOR)
            val response = state.wire.request(LOGIN, form, LOGIN)
            val doc = Jsoup.parse(response.text)
            val message = doc.select("#tips, .alert-danger, .has-error, #errorMessage").text()
            if (listOf("锁定", "次数过多", "超过最大", "秒后再").any(message::contains)) reject(Problem.ACCOUNT_LOCKED)
            if (doc.selectFirst("input[name=yhm], #hidMm") != null) {
                val code = message.contains("验证码")
                // Once a code is required, a wrong password must still be reported as such.
                val wrong = message.contains("密码") && !code
                if (code || doc.selectFirst("input[name=yzm]") != null) try {
                    prepare(state.wire, doc, code)
                } catch (e: Exception) {
                    if (e is CancellationException || !wrong) throw e
                }
                reject(Problem.LOGIN)
            }
            val recognized = response.url.encodedPath.endsWith("/xtgl/index_initMenu.html") ||
                doc.selectFirst("#yhxxIndex, .yhxxIndex, #kbDiv, #wdyy_szbtn") != null ||
                response.text.contains("index_initMenu.html")
            if (!recognized || doc.selectFirst("input[type=password]") != null && message.isNotBlank()) {
                reject(Problem.SECOND_FACTOR)
            }
            val cookies = state.wire.snapshot()
            if (cookies.isEmpty()) reject(Problem.LOGIN)
            return Session(cookies, ScheduleParser.calendarTerm(doc), StudentRoutes.fromPage(response.text))
        } finally {
            password.fill('\u0000')
        }
    }

    override suspend fun download(student: String, session: Session): Download {
        val wire = Transport(base, session.cookies, http)
        if (wire.snapshot().isEmpty()) reject(Problem.EXPIRED)
        val response = wire.request(TABLE_PAGE)
        if (response.url.encodedPath.endsWith("/$LOGIN") || response.text.contains("login_slogin.html") &&
            !response.text.contains("xqm")) reject(Problem.EXPIRED)
        val doc = Jsoup.parse(response.text)
        val selected = ScheduleParser.selection(doc, session.homeTerm)
        val form = FormBody.Builder()
            .add("xnm", selected.term.year.toString())
            .add("xqm", selected.semesterCode)
            .build()
        val reply = wire.request("${selected.queryPath}?gnmkdm=N2151", form, TABLE_PAGE, ajax = true)
        if (reply.url.encodedPath.endsWith("/$LOGIN")) reject(Problem.EXPIRED)
        val timetable = ScheduleParser.parse(reply.text, selected, student)
        val cookies = wire.snapshot()
        if (cookies.isEmpty()) reject(Problem.EXPIRED)
        return Download(timetable, Session(cookies, selected.term, session.routes))
    }

    override suspend fun preview(student: String, session: Session, term: StudyTerm): Download {
        val wire = Transport(base, session.cookies, http)
        if (wire.snapshot().isEmpty()) reject(Problem.EXPIRED)
        val page = wire.request(TABLE_PAGE, forbidden = Problem.RESTRICTED)
        if (page.url.encodedPath.endsWith("/$LOGIN")) reject(Problem.EXPIRED)
        val own = ScheduleParser.selection(Jsoup.parse(page.text), session.homeTerm)
        val selected = own.copy(term = Term.defaultFor(term.year, term.semester), semesterCode = term.code)
        val form = FormBody.Builder().add("xnm", term.year.toString()).add("xqm", term.code).build()
        val reply = wire.request("${selected.queryPath}?gnmkdm=N2151", form, TABLE_PAGE, ajax = true,
            forbidden = Problem.RESTRICTED)
        if (reply.url.encodedPath.endsWith("/$LOGIN")) reject(Problem.EXPIRED)
        val table = try {
            ScheduleParser.parse(reply.text, selected, student)
        } catch (e: CampusException) {
            reject(if (e.problem == Problem.CALENDAR) Problem.TERM_MISMATCH else e.problem)
        }
        if (table.courses.isEmpty()) reject(Problem.TERM_EMPTY)
        // A server that ignores the choice would silently return the current semester instead.
        if (!ScheduleParser.confirmsTerm(reply.text, term)) reject(Problem.TERM_MISMATCH)
        val cookies = wire.snapshot()
        if (cookies.isEmpty()) reject(Problem.EXPIRED)
        return Download(table, Session(cookies, session.homeTerm, session.routes))
    }

    override suspend fun rooms(session: Session, query: RoomQuery): Pair<RoomResult, Session> {
        val wire = Transport(base, session.cookies, http)
        if (wire.snapshot().isEmpty()) reject(Problem.EXPIRED)
        val result = RoomClient(wire).fetch(query)
        val cookies = wire.snapshot()
        if (cookies.isEmpty()) reject(Problem.EXPIRED)
        return result to Session(cookies, session.homeTerm, session.routes)
    }

    override suspend fun report(
        student: String, session: Session, kind: ReportKind, term: StudyTerm
    ): ReportDownload {
        val wire = Transport(base, session.cookies, http)
        if (wire.snapshot().isEmpty()) reject(Problem.EXPIRED)
        return ReportClient(wire).fetch(student, session, kind, term)
    }
}
