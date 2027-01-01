package io.github.chencu404.dongfang.tools

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

const val RELEASES = "https://github.com/chencu404/dongfang-campus/releases/latest"

/** A published version. [link] is opened in the browser, so the system installs it with its own signature check. */
@Serializable
internal data class Release(val version: String, val notes: List<String>, val link: String, val size: Long = 0)

@Serializable
internal data class UpdateState(
    val checked: Long = 0, val tried: Long = 0, val latest: Release? = null, val skipped: String? = null,
    /** The version that runs now. */
    val current: String = ""
) {
    val available get() = latest?.takeIf { newer(it.version, current) }
    /** What to mention without being asked. */
    val news get() = available?.takeIf { it.version != skipped }

    companion object {
        private val pattern = Regex("""v?(\d{1,5})\.(\d{1,5})\.(\d{1,5})(-.+)?""")

        /** False for anything that is not a plain version, so a strange tag never causes a prompt. */
        fun newer(candidate: String, than: String): Boolean {
            val new = pattern.matchEntire(candidate)?.groupValues ?: return false
            val old = pattern.matchEntire(than)?.groupValues ?: return false
            for (i in 1..3) if (new[i].toInt() != old[i].toInt()) return new[i].toInt() > old[i].toInt()
            return new[4].isEmpty() && old[4].isNotEmpty()
        }
    }
}

/**
 * Asks GitHub for the latest public release. The request holds no account, device, version or cookie.
 * The interface answers only 60 times an hour for everyone behind one address, which a campus network uses up quickly.
 * The release page has no such limit, but tells only the version.
 */
internal class UpdateSource(
    load: () -> String?, private val save: (String) -> Unit, current: String,
    private val url: HttpUrl = "https://api.github.com/repos/chencu404/dongfang-campus/releases/latest".toHttpUrl(),
    private val page: HttpUrl = RELEASES.toHttpUrl(),
    client: OkHttpClient = OkHttpClient(), private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val http = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS).build()
    private val direct = http.newBuilder().followRedirects(false).build()
    private val lock = Mutex()
    private val mutable = MutableStateFlow((load()?.let { runCatching { Json.decodeFromString<UpdateState>(it) }.getOrNull() }
        ?: UpdateState()).copy(current = current))
    val state = mutable.asStateFlow()

    private fun put(value: UpdateState) {
        save(Json.encodeToString(value))
        mutable.value = value
    }

    /** Without [force] at most once a day, and an hour after a failure. Returns false when GitHub could not be asked. */
    suspend fun refresh(force: Boolean = false): Boolean = lock.withLock {
        val old = state.value
        if (!force && (now() - old.checked in 0 until DAY || now() - old.tried in 0 until HOUR)) return true
        try {
            val release = try { runInterruptible(io) { fetch() } } catch (e: Exception) {
                if (e is CancellationException) throw e
                val version = runInterruptible(io) { version() }
                // What is already known about this version says more.
                old.latest?.takeIf { it.version == version } ?: Release(version, emptyList(), RELEASES)
            }
            put(state.value.copy(checked = now(), tried = now(), latest = release))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            put(state.value.copy(tried = now()))
            false
        }
    }

    fun skip(version: String) = put(state.value.copy(skipped = version))

    private fun fetch(): Release {
        val request = Request.Builder().url(url).header("User-Agent", "okhttp").header("Accept", "application/vnd.github+json")
        http.newCall(request.build()).execute().use { reply ->
            check(reply.isSuccessful)
            val source = checkNotNull(reply.body).source()
            check(!source.request(LIMIT + 1))
            return parse(source.readUtf8())
        }
    }

    /** The page of the latest release is a redirect to the page of its tag. */
    private fun version(): String {
        direct.newCall(Request.Builder().url(page).head().header("User-Agent", "okhttp").build()).execute().use { reply ->
            check(reply.isRedirect)
            val target = reply.header("Location").orEmpty()
            check(target.startsWith(TAG))
            return plain(target.removePrefix(TAG))
        }
    }

    companion object {
        private const val HOUR = 3_600_000L
        private const val DAY = 24 * HOUR
        private const val LIMIT = 262_144L
        private const val OWNER = "https://github.com/chencu404/"
        private const val TAG = "${OWNER}dongfang-campus/releases/tag/"

        private fun plain(tag: String) = tag.removePrefix("v").also { check(Regex("""\d{1,5}\.\d{1,5}\.\d{1,5}""").matches(it)) }

        fun parse(raw: String): Release {
            val root = Json.parseToJsonElement(raw).jsonObject
            fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull
            val version = plain(checkNotNull(root.text("tag_name")))
            val file = (root["assets"] as? JsonArray).orEmpty().map { it.jsonObject }.firstOrNull {
                it.text("name")?.endsWith(".apk") == true && it.text("browser_download_url")?.startsWith(OWNER) == true
            }
            return Release(version, notes(root.text("body").orEmpty()), file?.text("browser_download_url") ?: RELEASES,
                file?.text("size")?.toLongOrNull() ?: 0)
        }

        /** The list under “更新内容”, or the first list when a release has no such heading. Shown as plain text. */
        fun notes(body: String): List<String> {
            val lines = body.lines().map { it.trim() }
            val start = lines.indexOfFirst { it.startsWith("#") && it.contains("更新内容") }
            val part = lines.drop(start + 1).let { rest -> if (start < 0) rest else rest.takeWhile { !it.startsWith("#") } }
            return part.dropWhile { !it.isItem }.let { rest -> if (start < 0) rest.takeWhile { it.isItem } else rest.filter { it.isItem } }
                .map { it.drop(2).replace(Regex("""\[([^]]*)]\([^)]*\)"""), "$1").replace("**", "").replace("`", "").trim().take(160) }
                .filter { it.isNotEmpty() }.take(12)
        }

        private val String.isItem get() = startsWith("- ") || startsWith("* ")
    }
}
