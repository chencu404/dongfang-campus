package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.*
import java.math.BigInteger
import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SchoolPortalTest {
    private lateinit var server: MockWebServer
    private lateinit var portal: SchoolPortal
    private val page = """
        <input id="mmsfjm" value= 1><input id="dxsyrz" value= 0>
        <form method="post" action="/jwglxt/xtgl/login_slogin.html">
        <input name=csrftoken value="fake-csrf"><input name=language value="zh_CN">
        <input name=ydType value=""><input name=yhm><input name=mm type=password>
        <input name=mm></form>
    """.trimIndent()

    @Before fun start() {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("127.0.0.1").build()
        val serverChain = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientChain = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        server = MockWebServer()
        server.useHttps(serverChain.sslSocketFactory(), false)
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        val http = OkHttpClient.Builder()
            .sslSocketFactory(clientChain.sslSocketFactory(), clientChain.trustManager).build()
        portal = SchoolPortal(server.url("/jwglxt/").newBuilder().host("127.0.0.1").build(), http)
    }
    @After fun stop() { server.shutdown() }

    private fun response(text: String) = MockResponse().setBody(text)
    private fun startForm(html: String = page) {
        server.enqueue(response(html).addHeader("Set-Cookie", "JSESSIONID=test-only; Path=/jwglxt; HttpOnly"))
        server.enqueue(response(keyJson))
    }
    private fun success() {
        server.enqueue(response("false"))
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/jwglxt/xtgl/index_initMenu.html"))
        server.enqueue(response("2026-2027学年1学期(2026-08-24至2027-01-03)"))
    }

    @Test fun nativeFormAndSubsequentSync() = runBlocking {
        startForm()
        success()
        server.enqueue(response("""<select id=xnm><option selected value=2026></option></select>
            <select id=xqm><option selected value=3></option></select>"""))
        server.enqueue(response("""{"kbList":[{"kcmc":"测试课","xqj":1,"jcs":"1-2","zcd":"1-8周"}]}""")
            .addHeader("Set-Cookie", "JSESSIONID=rotated; Path=/jwglxt; HttpOnly"))
        val secret = "OnlyALocalFixture".toCharArray()
        val session = portal.login("student", secret, "")
        assertTrue(secret.all { it == '\u0000' })
        val received = portal.download("student", session)
        assertEquals("测试课", received.timetable.courses.single().name)
        assertEquals("rotated", received.session.cookies.single().value)
        val requests = List(server.requestCount) { server.takeRequest() }
        assertEquals(7, requests.size)
        assertTrue(requests.drop(1).all { it.getHeader("Cookie") == "JSESSIONID=test-only" })
        val post = requests[3]
        assertEquals("POST", post.method)
        assertEquals("/jwglxt/xtgl/login_slogin.html", post.path)
        val values = URLDecoder.decode(post.body.readUtf8(), "UTF-8").split("&")
        assertTrue("csrftoken=fake-csrf" in values && "yhm=student" in values)
        assertEquals(2, values.count { it.startsWith("mm=") })
        assertFalse(values.any { it.contains("OnlyALocalFixture") })
        assertEquals("xnm=2026&xqm=3", requests.last().body.readUtf8())
        assertEquals("/jwglxt/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151", requests.last().path)
    }

    @Test fun waitsForHumanCaptcha() = runBlocking {
        startForm(page.replace("</form>", "<input name=yzm></form>"))
        server.enqueue(response("sample").addHeader("Content-Type", "image/png"))
        val error = runCatching { portal.login("student", charArrayOf('a'), "") }.exceptionOrNull()
        assertEquals(Problem.CAPTCHA, (error as CampusException).problem)
        assertEquals(3, server.requestCount)
        assertEquals("sample", portal.challenge!!.decodeToString())
        success()
        portal.login("student", charArrayOf('a'), "1234")
        val post = List(server.requestCount) { server.takeRequest() }[4]
        assertTrue(post.body.readUtf8().contains("yzm=1234"))
        assertNull(portal.challenge)
    }

    @Test fun wrongPasswordIsNamedEvenWhenTheSchoolAlsoWantsACode() = runBlocking {
        val withCode = page.replace("</form>", "<input name=yzm></form>")
        for ((tip, expected) in listOf("用户名或密码不正确，请重新输入！" to Problem.LOGIN, "验证码输入错误！" to Problem.CAPTCHA)) {
            portal.abandon()
            startForm()
            server.enqueue(response("false"))
            server.enqueue(response("<p id=tips>$tip</p>$withCode"))
            server.enqueue(response(keyJson))
            server.enqueue(response("sample").addHeader("Content-Type", "image/png"))
            val error = runCatching { portal.login("student", charArrayOf('a'), "") }.exceptionOrNull()
            assertEquals(expected, (error as CampusException).problem)
            assertNotNull(portal.challenge)
        }
    }

    @Test fun identityConfirmationStopsBeforePassword() = runBlocking {
        startForm()
        server.enqueue(response("true"))
        val error = runCatching { portal.login("student", charArrayOf('a'), "") }.exceptionOrNull()
        assertEquals(Problem.SECOND_FACTOR, (error as CampusException).problem)
        assertEquals(3, server.requestCount)
    }

    @Test fun noPasswordOnUnknownActionOrMandatorySms() = runBlocking {
        for ((html, expected) in listOf(
            page.replace("login_slogin", "different") to Problem.AUTH_FORMAT,
            page.replace("dxsyrz\" value= 0", "dxsyrz\" value= 1") to Problem.SECOND_FACTOR,
            page.replace("mmsfjm\" value= 1", "mmsfjm\" value= 0") to Problem.AUTH_FORMAT
        )) {
            server.enqueue(response(html))
            val error = runCatching { portal.login("student", charArrayOf('a'), "") }.exceptionOrNull()
            assertEquals(expected, (error as CampusException).problem)
        }
        assertEquals(3, server.requestCount)
    }

    @Test fun credentialsAreNotRetriedOrForwarded() = runBlocking {
        startForm()
        server.enqueue(response("false"))
        server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "https://example.invalid/"))
        val error = runCatching { portal.login("student", charArrayOf('a'), "") }.exceptionOrNull()
        assertEquals(Problem.SECOND_FACTOR, (error as CampusException).problem)
        assertEquals(4, server.requestCount)
    }

    @Test fun expiresRatherThanSigningInAgain() = runBlocking {
        startForm()
        success()
        val session = portal.login("student", charArrayOf('a'), "")
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/jwglxt/xtgl/login_slogin.html"))
        server.enqueue(response(page))
        val error = runCatching { portal.download("student", session) }.exceptionOrNull()
        assertEquals(Problem.EXPIRED, (error as CampusException).problem)
        assertEquals(7, server.requestCount)
    }

    private fun reportSession(routes: StudentRoutes? = StudentRoutes()) = Session(
        listOf(SessionCookie("JSESSIONID", "fake-session", "/jwglxt", Long.MAX_VALUE)), routes = routes
    )

    @Test fun upgradeReadsStudentMenuAndPaginatesWhileRotatingSession() = runBlocking {
        server.enqueue(response("""<a id="N305005" data-url="/jwglxt/cjcx/cjcx_cxDgXscj.html">成绩</a>
            <a id="N358105" data-url="/jwglxt/kwgl/kscx_cxXsksxxIndex.html">考试</a>"""))
        server.enqueue(response("""{"currentPage":1,"totalPage":2,"totalResult":2,
            "items":[{"xh":"fixture","kcmc":"课程一","cj":"合格"}]}""")
            .addHeader("Set-Cookie", "JSESSIONID=fresh; Path=/jwglxt; HttpOnly"))
        server.enqueue(response("""{"currentPage":2,"totalPage":2,"totalResult":2,
            "items":[{"xh":"fixture","kcmc":"课程二","cj":"90"}]}"""))
        server.enqueue(response("""{"totalResult":1,"items":[{"kcmc":"课程二","kssj":"待定"}]}"""))
        val term = StudyTerm(2025, 2)
        val grades = portal.report("fixture", reportSession(null), ReportKind.GRADES, term)
        assertEquals(listOf("课程一", "课程二"), grades.report.grades.map { it.name })
        val exams = portal.report("fixture", grades.session, ReportKind.EXAMS, term)
        assertEquals("待定", exams.report.exams.single().rawTime)
        assertEquals(4, server.requestCount)
        assertEquals("GET", server.takeRequest().method)
        val first = server.takeRequest()
        assertEquals("/jwglxt/cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=N305005", first.path)
        val body = first.body.readUtf8()
        assertTrue(body.contains("xnm=2025&xqm=12"))
        assertFalse(body.contains("fixture"))
        assertFalse(body.contains("mm="))
        assertTrue(body.contains("queryModel.currentPage=1"))
        val second = server.takeRequest()
        assertEquals("JSESSIONID=fresh", second.getHeader("Cookie"))
        assertTrue(second.body.readUtf8().contains("queryModel.currentPage=2"))
        val last = server.takeRequest()
        assertEquals("/jwglxt/kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105", last.path)
        assertEquals("JSESSIONID=fresh", last.getHeader("Cookie"))
    }

    @Test fun partialDataOrExpiredSecondPageIsNotPublished() = runBlocking {
        val head = """{"currentPage":1,"totalPage":2,"totalResult":2,"items":[{"kcmc":"课程","cj":"60"}]}"""
        for ((other, issue) in listOf(
            head to Problem.GRADE_FORMAT,
            """{"currentPage":2,"totalResult":2,"items":[]}""" to Problem.GRADE_FORMAT,
            """{"currentPage":2,"totalResult":1,"items":[{"kcmc":"B","cj":"80"}]}""" to Problem.GRADE_FORMAT,
            """<input id="yhm">""" to Problem.EXPIRED
        )) {
            server.enqueue(response(head))
            server.enqueue(response(other))
            val failure = runCatching {
                portal.report("fixture", reportSession(), ReportKind.GRADES, StudyTerm(2026,1))
            }.exceptionOrNull()
            assertEquals(issue, (failure as CampusException).problem)
        }
        assertEquals(8, server.requestCount)
    }

    @Test fun permissionDenialDoesNotTryOtherRoutesOrLogInAgain() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        val failure = runCatching {
            portal.report("fixture", reportSession(), ReportKind.GRADES, StudyTerm(2026,1))
        }.exceptionOrNull()
        assertEquals(Problem.RESTRICTED, (failure as CampusException).problem)
        assertEquals(1, server.requestCount)
        assertEquals("/jwglxt/cjcx/cjcx_cxXsgrcj.html?doType=query&gnmkdm=N305005", server.takeRequest().path)
    }

    private val choice = """<select id=xnm><option selected value=2026></option></select>
        <select id=xqm><option selected value=3></option></select>"""

    @Test fun previewRequiresProofOfTheChosenSemester() = runBlocking {
        val row = """"kcmc":"旧课","xqj":1,"jcs":"1-2","zcd":"1-8周""""
        server.enqueue(response(choice))
        server.enqueue(response("""{"kbList":[{$row,"xnm":"2025","xqm":"12"}]}"""))
        val table = portal.preview("fixture", reportSession(), StudyTerm(2025, 2)).timetable
        assertEquals(StudyTerm(2025, 2), table.term.studyTerm)
        assertEquals("旧课", table.courses.single().name)
        server.takeRequest()
        assertEquals("xnm=2025&xqm=12", server.takeRequest().body.readUtf8())
        for ((body, issue) in listOf(
            """{"kbList":[{$row}]}""" to Problem.TERM_MISMATCH,
            """{"kbList":[{$row,"xnm":"2026","xqm":"3"}]}""" to Problem.TERM_MISMATCH,
            """{"kbList":[]}""" to Problem.TERM_EMPTY
        )) {
            server.enqueue(response(choice))
            server.enqueue(response(body))
            val failure = runCatching { portal.preview("fixture", reportSession(), StudyTerm(2025, 2)) }.exceptionOrNull()
            assertEquals(body, issue, (failure as CampusException).problem)
        }
    }

    @Test fun freeRoomsArePagedAndNeverBooked() = runBlocking {
        val page = """<select id="xqh_id"><option value="1" selected>主校区</option><option value="2">南区</option></select>"""
        server.enqueue(response(page))
        server.enqueue(response("""{"totalResult":2,"items":[{"cdmc":"主楼101","jxlmc":"主楼","lch":"1","zws":"60"}]}"""))
        server.enqueue(response("""{"totalResult":2,"items":[{"cdmc":"主楼201","jxlmc":"主楼","lch":"2"}]}"""))
        val query = RoomQuery(StudyTerm(2026, 1), 5, 2, 5, 6)
        val (result, _) = portal.rooms(reportSession(), query)
        assertEquals(listOf("主楼101", "主楼201"), result.rooms.map { it.name })
        assertEquals(60, result.rooms.first().seats)
        assertEquals(2, result.campuses.size)
        val requests = List(3) { server.takeRequest() }
        assertTrue(requests.drop(1).all { it.path == "/jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=N2155" })
        val body = requests[1].body.readUtf8()
        assertTrue(body.contains("xqh_id=1") && body.contains("zcd=16&xqj=2&jcd=48"))
        for ((html, issue) in listOf("<p>无权限</p>" to Problem.RESTRICTED, "<p>x</p>" to Problem.RESTRICTED,
            page.replace("option value", "option data") to Problem.ROOM_FORMAT)) {
            server.enqueue(response(html))
            val failure = runCatching { portal.rooms(reportSession(), query) }.exceptionOrNull()
            assertEquals(html, issue, (failure as CampusException).problem)
        }
    }

    companion object {
        private val keyJson by lazy {
            val public = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public as RSAPublicKey
            fun encoded(n: BigInteger) = Base64.getEncoder().encodeToString(n.toByteArray())
            """{"modulus":"${encoded(public.modulus)}","exponent":"${encoded(public.publicExponent)}"}"""
        }
    }
}
