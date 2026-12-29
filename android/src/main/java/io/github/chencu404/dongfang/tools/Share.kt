package io.github.chencu404.dongfang.tools

import io.github.chencu404.dongfang.model.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

@Serializable
internal data class ShareOptions(val names: Boolean = true, val rooms: Boolean = true, val teachers: Boolean = false)

@Serializable private data class Packed(val n: String, val t: Term, val c: List<Course>)

/** A timetable as text. It contains no account, grade, exam, note or task. */
internal object ShareCode {
    private const val PREFIX = "DFKB1:"
    private const val LIMIT = 262_144

    fun encode(name: String, table: Timetable, options: ShareOptions): String {
        val courses = table.courses.map {
            it.copy(name = if (options.names) it.name else "有课", room = if (options.rooms) it.room else "",
                teacher = if (options.teachers) it.teacher else "")
        }.distinct()
        val raw = json.encodeToString(Packed(name.trim().take(20).ifBlank { "同学" }, table.term, courses))
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(raw.toByteArray()) }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    fun decode(text: String): Friend? = runCatching {
        val body = Regex("$PREFIX([A-Za-z0-9_-]+)").find(text.take(LIMIT))!!.groupValues[1]
        val packed = GZIPInputStream(ByteArrayInputStream(Base64.getUrlDecoder().decode(body))).use { input ->
            // Bound the decompressed size as well, since the code may come from anyone.
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                bytes.write(buffer, 0, n)
                require(bytes.size() <= LIMIT)
            }
            json.decodeFromString<Packed>(bytes.toString("UTF-8"))
        }
        Friend(newId(), packed.n.take(20).ifBlank { "同学" }, Timetable(packed.t, packed.c))
    }.getOrNull()
}

@Serializable
internal data class Backup(val version: Int = 1, val settings: Settings? = null, val personal: Personal? = null)

internal object BackupCode {
    private const val LIMIT = 4_194_304
    private val pretty = Json { prettyPrint = true; ignoreUnknownKeys = true; coerceInputValues = true }

    /** Attachments and friends' timetables are left out: files are not portable, and friends did not agree to it. */
    fun encode(settings: Settings?, personal: Personal?) = pretty.encodeToString(Backup(1, settings, personal?.let { p ->
        p.copy(friends = emptyList(), tasks = p.tasks.map { it.copy(files = emptyList()) })
    }))

    fun decode(text: String): Backup? = if (text.length > LIMIT) null else runCatching {
        pretty.decodeFromString<Backup>(text).also { require(it.version == 1 && (it.settings != null || it.personal != null)) }
    }.getOrNull()

    /** Restored items replace those with the same identity. Everything else on this device is kept. */
    fun merge(current: Personal, incoming: Personal): Personal {
        fun <T, K> join(a: List<T>, b: List<T>, key: (T) -> K) = (a.associateBy(key) + b.associateBy(key)).values.toList()
        return current.copy(
            entries = join(current.entries, incoming.entries) { it.id },
            styles = current.styles + incoming.styles,
            moves = incoming.moves.fold(current) { p, m -> p.with(m) }.moves,
            rules = incoming.rules.fold(current) { p, r -> p.with(r) }.rules,
            tasks = join(current.tasks, incoming.tasks.map { t ->
                t.copy(files = current.tasks.firstOrNull { it.id == t.id }?.files.orEmpty())
            }) { it.id },
            countdowns = join(current.countdowns, incoming.countdowns) { it.id }
        )
    }
}
