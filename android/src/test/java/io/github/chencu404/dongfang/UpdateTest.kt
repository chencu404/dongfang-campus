package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.tools.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class UpdateTest {
    private val server = MockWebServer()
    private var clock = 1_000_000_000L
    private var saved: String? = null
    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun source(current: String = "1.1.0") = UpdateSource({ saved }, { saved = it }, current, server.url("/latest"), server.url("/page"), now = { clock })
    private fun release(tag: String, link: String = "https://github.com/chencu404/dongfang-campus/releases/download/$tag/a.apk") =
        MockResponse().setBody("""{"tag_name":"$tag","body":"简介\n\n## 更新内容\n\n- **新增** [说明](https://example.invalid)\n- 修复 `问题`\n\n## 校验\n- 其他",
            "assets":[{"name":"notes.txt","browser_download_url":"https://github.com/chencu404/x"},{"name":"a.apk","size":9100000,"browser_download_url":"$link"}]}""")

    @Test fun onlyAHigherVersionCounts() {
        for ((new, old) in listOf("1.1.1" to "1.1.0", "1.10.0" to "1.9.9", "v2.0.0" to "1.9.9", "1.1.0" to "1.1.0-rc.2"))
            assertTrue("$new > $old", UpdateState.newer(new, old))
        for ((new, old) in listOf("1.1.0" to "1.1.0", "1.0.9" to "1.1.0", "1.1.0-rc.1" to "1.1.0", "latest" to "1.0.0",
            "1.2" to "1.1.0", "99999999999.0.0" to "1.0.0", "1.2.0" to "")) assertFalse("$new > $old", UpdateState.newer(new, old))
    }

    @Test fun newVersionIsReadOnceADayUntilSkippedOrInstalled() = runBlocking {
        server.enqueue(release("v1.2.0"))
        val updates = source()
        assertTrue(updates.refresh())
        val found = updates.state.value.news!!
        assertEquals("1.2.0", found.version)
        assertEquals(listOf("新增 说明", "修复 问题"), found.notes)
        assertEquals(9_100_000L, found.size)
        assertTrue(found.link.endsWith("/v1.2.0/a.apk"))
        clock += 86_399_999
        assertTrue(updates.refresh())
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertNull(request.getHeader("Cookie"))
        assertFalse(request.headers.toString().contains("1.1.0"))
        assertEquals("okhttp", request.getHeader("User-Agent"))
        updates.skip("1.2.0")
        assertNull(updates.state.value.news)
        assertNotNull(source().state.value.available)
        server.enqueue(release("v1.3.0"))
        clock += 1
        updates.refresh()
        assertEquals("1.3.0", updates.state.value.news!!.version)
        // The stored answer does not prompt again once that version runs.
        assertNull(source("1.3.0").state.value.available)
    }

    @Test fun failuresWaitAnHourAndKeepTheLastAnswer() = runBlocking {
        server.enqueue(release("v1.2.0"))
        val updates = source()
        updates.refresh()
        clock += 86_400_000
        for (bad in listOf(MockResponse().setResponseCode(403), MockResponse().setBody("<html>"), release("nightly"),
            MockResponse().setBody("x".repeat(262_145)))) {
            server.enqueue(bad)
            server.enqueue(MockResponse().setResponseCode(404))
            val before = server.requestCount
            assertFalse(updates.refresh())
            assertTrue(updates.refresh())
            assertEquals(before + 2, server.requestCount)
            assertEquals("1.2.0", updates.state.value.news!!.version)
            clock += 3_600_000
        }
        server.enqueue(release("v1.2.1"))
        assertTrue(updates.refresh(force = true))
        assertEquals("1.2.1", updates.state.value.news!!.version)
    }

    private fun moved(target: String) = MockResponse().setResponseCode(302).setHeader("Location", target).setHeader("Set-Cookie", "_octo=1")
    private val tags = "https://github.com/chencu404/dongfang-campus/releases/tag/"

    @Test fun theReleasePageTellsTheVersionWhenTheInterfaceIsUsedUp() = runBlocking {
        val updates = source()
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(moved("${tags}v1.2.0"))
        assertTrue(updates.refresh())
        assertEquals(Release("1.2.0", emptyList(), RELEASES), updates.state.value.news)
        assertEquals("/latest", server.takeRequest().path)
        val request = server.takeRequest()
        assertEquals("HEAD /page HTTP/1.1", request.requestLine)
        assertNull(request.getHeader("Cookie"))
        assertTrue(updates.refresh())
        assertEquals(2, server.requestCount)
        // The notes come back with the next full answer and are then kept.
        server.enqueue(release("v1.2.0"))
        updates.refresh(force = true)
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(moved("${tags}v1.2.0"))
        assertTrue(updates.refresh(force = true))
        assertEquals(listOf("新增 说明", "修复 问题"), updates.state.value.news!!.notes)
    }

    @Test fun onlyAPlainVersionOfThisProjectIsTakenFromThePage() = runBlocking {
        val updates = source()
        for (target in listOf("https://github.com/chencu404/dongfang-campus/releases", "https://example.invalid/releases/tag/v9.0.0",
            "https://github.com/someone/dongfang-campus/releases/tag/v9.0.0", "${tags}nightly", "${tags}v9.0.0/../../x", "")) {
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(moved(target))
            assertFalse(target, updates.refresh(force = true))
            assertNull(updates.state.value.news)
        }
    }

    @Test fun aForeignDownloadAddressIsReplacedByTheReleasePage() = runBlocking {
        server.enqueue(release("v1.2.0", "https://example.invalid/a.apk"))
        val updates = source()
        updates.refresh()
        assertEquals(RELEASES, updates.state.value.news!!.link)
        assertEquals(0L, updates.state.value.news!!.size)
    }

    @Test fun withoutTheHeadingOnlyTheFirstListIsShown() {
        assertEquals(listOf("一", "二"), UpdateSource.notes("## 下载\n文字\n- 一\n- 二\n\n## 其他\n- 三"))
        assertTrue(UpdateSource.notes("只有文字").isEmpty())
    }
}
