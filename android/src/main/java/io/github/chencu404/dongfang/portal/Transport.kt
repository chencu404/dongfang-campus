package io.github.chencu404.dongfang.portal

import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.reject
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Student identifiers and cookies must never appear in logs or WorkManager input.
@Serializable
class SessionCookie(val name: String, val value: String, val path: String, val until: Long) {
    override fun toString() = "SessionCookie(<redacted>)"
}

internal class SchoolCookies(private val base: HttpUrl, saved: List<SessionCookie>) : CookieJar {
    private val jar = mutableListOf<Cookie>()

    init {
        for (value in saved) {
            val cookie = Cookie.Builder().hostOnlyDomain(base.host).secure().httpOnly()
                .name(value.name).value(value.value).path(value.path).expiresAt(value.until).build()
            jar += cookie
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!base.sameOrigin(url)) return emptyList()
        val now = System.currentTimeMillis()
        jar.removeAll { it.expiresAt <= now }
        return jar.filter { it.matches(url) }.sortedByDescending { it.path.length }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!base.sameOrigin(url)) return
        for (cookie in cookies) {
            jar.removeAll { it.name == cookie.name && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis() && jar.size < 64) jar += cookie
        }
    }

    @Synchronized
    fun snapshot() = jar.filter { it.expiresAt > System.currentTimeMillis() }
        .map { SessionCookie(it.name, it.value, it.path, it.expiresAt) }
}

private fun HttpUrl.sameOrigin(other: HttpUrl) =
    isHttps && other.isHttps && other.host == host && other.port == port &&
        other.username.isEmpty() && other.password.isEmpty()

// Credentials must not be transparently replayed after a timeout, redirect, or 503.
private class SingleSend(private val form: FormBody) : RequestBody() {
    override fun contentType() = form.contentType()
    override fun contentLength() = form.contentLength()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) = form.writeTo(sink)
}

internal class Reply(val url: HttpUrl, val bytes: ByteArray, val type: String?) {
    val text get() = bytes.toString(Charsets.UTF_8)
}

private class Packet(val reply: Reply, val next: String?, val status: Int)

internal class Transport(
    private val base: HttpUrl,
    cookies: List<SessionCookie>,
    prototype: OkHttpClient
) {
    private val jar = SchoolCookies(base, cookies)
    private val http = prototype.newBuilder()
        .cookieJar(jar)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(24, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .build()

    fun snapshot() = jar.snapshot()

    private fun checked(url: HttpUrl?): HttpUrl {
        if (url == null || !base.sameOrigin(url) || !url.encodedPath.startsWith(base.encodedPath)) {
            reject(Problem.SECOND_FACTOR)
        }
        return url
    }

    suspend fun request(
        path: String,
        form: FormBody? = null,
        referer: String? = null,
        ajax: Boolean = false,
        limit: Long = 2L * 1024 * 1024,
        forbidden: Problem = Problem.SECOND_FACTOR
    ): Reply {
        var url = checked(base.resolve(path))
        var body = form
        repeat(5) {
            val req = Request.Builder().url(url)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Cache-Control", "no-store")
                .header("Accept", if (ajax) "application/json, text/javascript, */*; q=0.01" else "*/*")
            if (ajax) req.header("X-Requested-With", "XMLHttpRequest")
            if (referer != null) req.header("Referer", checked(base.resolve(referer)).toString())
            if (body != null) {
                req.header("Origin", base.resolve("/")!!.toString().trimEnd('/'))
                req.post(SingleSend(body!!))
            }
            val packet = http.newCall(req.build()).receive(limit)
            when (packet.status) {
                in 200..299 -> return packet.reply
                301, 302, 303, 307, 308 -> {
                    // Redirects may continue by GET only. Never forward a credential-bearing body.
                    if (body != null && packet.status in listOf(307, 308)) reject(Problem.SECOND_FACTOR)
                    url = checked(packet.next?.let(url::resolve))
                    body = null
                }
                401 -> reject(Problem.EXPIRED)
                403 -> reject(forbidden)
                429 -> reject(Problem.BUSY)
                else -> reject(Problem.SERVER)
            }
        }
        reject(Problem.SECOND_FACTOR)
    }
}

private suspend fun Call.receive(limit: Long): Packet = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val packet = response.use {
                    val body = it.body
                    // Limit the decompressed body as well as Content-Length.
                    val bytes = if (it.isSuccessful && body != null) {
                        if (body.contentLength() > limit || body.source().request(limit + 1)) reject(Problem.SERVER)
                        body.bytes()
                    } else ByteArray(0)
                    Packet(Reply(it.request.url, bytes, it.header("Content-Type")), it.header("Location"), it.code)
                }
                continuation.resume(packet)
            } catch (e: Exception) {
                continuation.resumeWithException(e)
            }
        }
    })
}
