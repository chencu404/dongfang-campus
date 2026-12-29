package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.SchoolPortal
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

    companion object {
        private val keyJson by lazy {
            val public = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public as RSAPublicKey
            fun encoded(n: BigInteger) = Base64.getEncoder().encodeToString(n.toByteArray())
            """{"modulus":"${encoded(public.modulus)}","exponent":"${encoded(public.publicExponent)}"}"""
        }
    }
}
