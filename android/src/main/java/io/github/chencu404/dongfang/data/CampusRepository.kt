package io.github.chencu404.dongfang.data

import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.CampusPortal
import io.github.chencu404.dongfang.portal.Session
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
internal data class Record(
    val student: String,
    val session: Session?,
    val automatic: Boolean,
    val table: Timetable? = null,
    val updated: Long = 0,
    val attempted: Long = 0,
    val issue: Problem? = null,
    val reports: List<Report> = emptyList(),
    val activeTerm: StudyTerm? = null,
    val pending: Pending? = null,
    val changes: List<ChangeLog> = emptyList(),
    val terms: List<Timetable> = emptyList(),
    val log: List<SyncEvent> = emptyList()
) {
    val currentTerm get() = activeTerm ?: table?.term?.studyTerm ?: session?.homeTerm?.studyTerm
    override fun toString() = "Record(<redacted>)"
}

/** Outcome of one sync attempt. It holds no course, score, account or server text. */
@Serializable
internal data class SyncEvent(val at: Long, val background: Boolean, val problem: Problem? = null)

internal interface Vault {
    fun read(): Record?
    fun write(record: Record)
    fun clear()
}

internal enum class Stage { IDLE, LOGIN, SYNC, GRADES, EXAMS }

internal data class AccountView(
    val loaded: Boolean = false,
    val locked: Boolean = false,
    val masked: String? = null,
    /** Queries can run, possibly after signing in again with the saved password. */
    val connected: Boolean = false,
    /** The password is saved on this device. */
    val kept: Boolean = false,
    val automatic: Boolean = true,
    val table: Timetable? = null,
    val updated: Long = 0,
    val attempted: Long = 0,
    val issue: Problem? = null,
    val currentTerm: StudyTerm? = null,
    val reports: List<Report> = emptyList(),
    val pending: Pending? = null,
    val changes: List<ChangeLog> = emptyList(),
    /** Read-only copies of other semesters, newest first. */
    val terms: List<Timetable> = emptyList(),
    val log: List<SyncEvent> = emptyList(),
    val owner: String? = null,
    val stage: Stage = Stage.IDLE
) {
    val periodic get() = connected && automatic
    val busy get() = stage != Stage.IDLE
    fun report(kind: ReportKind, term: StudyTerm? = currentTerm) = reports.forTerm(kind, term)
    val incomplete get() = ReportKind.entries.any { report(it)?.updated == null || report(it)?.issue != null }
    override fun toString() = "AccountView(<redacted>)"
}

internal class CampusRepository(
    private val vault: Vault,
    private val portal: CampusPortal,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val saved: Store<SavedLogin> = NoLogin,
    private val now: () -> Long = System::currentTimeMillis
) {
    // Serialize foreground refresh, interactive login, logout and WorkManager in this process.
    private val lock = Mutex()
    private var record: Record? = null
    private var login: SavedLogin? = null
    @Volatile private var completedSync = 0L
    private val mutable = MutableStateFlow(AccountView())
    val state = mutable.asStateFlow()
    val challenge: ByteArray? get() = portal.challenge

    private fun publish(stage: Stage = Stage.IDLE) {
        val user = record
        mutable.value = if (user == null) AccountView(loaded = true, stage = stage)
        else AccountView(
            loaded = true,
            masked = "•••• " + user.student.takeLast(4),
            connected = user.session != null || user.renewable,
            kept = login != null,
            automatic = user.automatic,
            table = user.table,
            updated = user.updated,
            attempted = user.attempted,
            issue = user.issue,
            currentTerm = user.currentTerm,
            reports = user.reports,
            pending = user.pending,
            changes = user.changes,
            terms = user.terms,
            log = user.log,
            owner = ownerKey(user.student),
            stage = stage
        )
    }

    private val Record.renewable get() = login != null && issue?.needsPerson != true

    private fun load() {
        if (!mutable.value.loaded) {
            try {
                record = vault.read()
                // Without a readable password the student simply signs in by hand, as before.
                login = runCatching { saved.read() }.getOrNull()
                if (login != null && login?.student != record?.student) {
                    login = null
                    runCatching { saved.clear() }
                }
                publish()
            } catch (_: Exception) {
                mutable.value = AccountView(loaded = true, locked = true, issue = Problem.LOCAL)
            }
        }
        if (mutable.value.locked) reject(Problem.LOCAL)
    }

    suspend fun initialize() = withContext(io) {
        lock.withLock {
            if (mutable.value.locked) mutable.value = AccountView()
            load()
        }
    }

    private fun persist(next: Record) {
        try {
            vault.write(next)
        } catch (_: Exception) {
            reject(Problem.LOCAL)
        }
        record = next
    }

    private fun forget() {
        login = null
        try { saved.clear() } catch (_: Exception) { reject(Problem.LOCAL) }
    }

    suspend fun abandon() = withContext(io) { lock.withLock { portal.abandon() } }

    suspend fun refreshChallenge() = withContext(io) {
        lock.withLock { portal.refreshChallenge() }
    }

    suspend fun signIn(student: String, password: CharArray, captcha: String, automatic: Boolean, keep: Boolean = false) {
        try {
            withContext(io) {
                lock.withLock {
                    load()
                    val previous = record
                    if (previous != null && previous.student != student) reject(Problem.ACCOUNT)
                    publish(Stage.LOGIN)
                    val copy = if (keep) SavedLogin(student, String(password)) else null
                    try {
                        val session = portal.login(student, password, captcha)
                        val user = previous?.copy(session = session, automatic = automatic,
                            attempted = 0, issue = null) ?: Record(student, session, automatic)
                        persist(user)
                        // Staying signed in is a convenience: without it the sign-in itself is still good.
                        runCatching { forget() }
                        if (copy != null && runCatching { saved.write(copy) }.isSuccess) login = copy
                        syncLocked(fresh = true)
                    } finally {
                        publish()
                    }
                }
            }
        } finally {
            password.fill('\u0000')
        }
    }

    /** The student asks to go on with the saved password, with the code from the school's picture if there is one. */
    suspend fun signInSaved(captcha: String) = withContext(io) {
        lock.withLock {
            load()
            try {
                renew(captcha)?.let { reject(it) }
                syncLocked(fresh = true)
            } finally {
                publish()
            }
        }
    }

    /** Deletes the saved password. The current session stays valid until the school ends it. */
    suspend fun forgetLogin() = withContext(io) {
        lock.withLock {
            load()
            forget()
            val user = record
            if (user != null && user.session == null) persist(user.copy(issue = Problem.EXPIRED))
            publish()
        }
    }

    /**
     * One sign-in with the saved password. [captcha] is null when nobody is there to read a code. A rejected password
     * is deleted at once and is never sent twice, because the school locks an account after a few failures.
     */
    private suspend fun renew(captcha: String? = null): Problem? {
        val user = record ?: return Problem.EXPIRED
        val own = login ?: return Problem.EXPIRED
        publish(Stage.LOGIN)
        // The form must be a new one: a code that was shown earlier is no longer valid.
        if (captcha == null) portal.abandon()
        try {
            val session = portal.login(own.student, own.password.toCharArray(), captcha.orEmpty())
            persist(user.copy(session = session, issue = null))
            return null
        } catch (error: Exception) {
            var issue = error.problem()
            if (issue == Problem.LOCAL) throw error
            if (captcha == null) portal.abandon()
            if (issue == Problem.LOGIN) issue = Problem.SAVED_LOGIN
            // Written first: it stops further attempts even if the password could not be deleted.
            persist(user.copy(session = null, attempted = now(), issue = issue,
                reports = user.reports.map { if (it.issue == Problem.EXPIRED) it.copy(issue = issue) else it }))
            if (issue == Problem.SAVED_LOGIN) forget()
            return issue
        }
    }

    /** Lets one operation sign in again at most once, before its first query or when the school ended the session. */
    private inner class Renewal(private var used: Boolean = false) {
        suspend fun run(block: suspend (Record) -> Problem?): Problem? {
            if (record?.session == null) again()?.let { return it }
            val issue = block(record ?: return Problem.EXPIRED)
            if (issue != Problem.EXPIRED || used || login == null) return issue
            again()?.let { return it }
            return block(record ?: return Problem.EXPIRED)
        }

        private suspend fun again(): Problem? {
            if (used || record?.renewable != true) return Problem.EXPIRED
            used = true
            return renew()
        }
    }

    suspend fun sync(manual: Boolean = false, background: Boolean = false): Problem? = withContext(io) {
        val generation = completedSync
        lock.withLock {
            load()
            val user = record ?: return@withLock null
            if (user.session == null && !user.renewable) return@withLock Problem.EXPIRED
            if (!manual && !user.automatic) return@withLock null
            // Avoid a second fetch when e.g. onStart and a scheduled run arrive together.
            if (completedSync != generation) return@withLock user.issue
            val delta = now() - user.attempted
            // An offline launch should not postpone a later online refresh for the full half hour.
            val networkFailure = user.issue == Problem.NETWORK || user.reports.any {
                it.term == user.currentTerm && it.issue == Problem.NETWORK
            }
            val spacing = if (networkFailure) 60_000L else 1_800_000L
            val migrating = user.reports.isEmpty() && user.issue == null && user.currentTerm != null
            if (!manual && !migrating && user.attempted > 0 && delta >= -120_000L && delta < spacing) {
                return@withLock user.issue
            }
            try {
                syncLocked(background)
            } finally {
                publish()
            }
        }
    }

    private suspend fun syncLocked(background: Boolean = false, fresh: Boolean = false): Problem? {
        val renewal = Renewal(fresh)
        var firstIssue = renewal.run(::downloadAndStore)
        val term = record?.currentTerm
        if (term != null && !shouldStop(firstIssue)) {
            for (kind in ReportKind.entries) {
                val current = record ?: break
                if (current.session == null) break
                val issue = renewal.run { fetchReport(it, kind, term) }
                firstIssue = firstIssue ?: issue
                if (shouldStop(issue)) break
            }
        }
        completedSync++
        record?.let { persist(it.copy(log = (listOf(SyncEvent(now(), background, firstIssue)) + it.log).take(40))) }
        return firstIssue
    }

    private fun shouldStop(issue: Problem?) = issue?.invalidatesSession == true ||
        issue == Problem.NETWORK || issue == Problem.TLS || issue == Problem.BUSY

    /** Explicit semester selection and per-page refresh share the same session lock as the worker. */
    suspend fun syncReport(kind: ReportKind, term: StudyTerm, refresh: Boolean): Problem? = withContext(io) {
        val before = state.value.report(kind, term)
        lock.withLock {
            load()
            val user = record ?: return@withLock Problem.EXPIRED
            if (user.session == null && !user.renewable) return@withLock Problem.EXPIRED
            if (user.currentTerm?.choices()?.contains(term) != true) return@withLock Problem.CALENDAR
            val existing = user.reports.forTerm(kind, term)
            if (existing != before || (!refresh && existing?.updated != null && existing.updated > 0)) {
                return@withLock existing?.issue
            }
            try {
                Renewal().run { fetchReport(it, kind, term) }
            } finally {
                publish()
            }
        }
    }

    private suspend fun fetchReport(user: Record, kind: ReportKind, term: StudyTerm): Problem? {
        val session = user.session ?: return Problem.EXPIRED
        val previous = user.reports.forTerm(kind, term)
        publish(if (kind == ReportKind.GRADES) Stage.GRADES else Stage.EXAMS)
        val other = user.reports.filterNot { it.kind == kind && it.term == term }
        fun store(result: Report, newSession: Session?) {
            // Bound disk use while retaining both kinds for the most recent twelve semesters.
            val all = (other + result).filter { it.term in (user.currentTerm ?: term).choices() }
            persist(user.copy(session = newSession, reports = all,
                issue = if (newSession == null) result.issue else user.issue))
        }
        val download = try {
            portal.report(user.student, session, kind, term).also {
                if (it.report.kind != kind || it.report.term != term) reject(Problem.TERM_MISMATCH)
            }
        } catch (failure: Exception) {
            val issue = failure.problem()
            val kept = (previous ?: Report(kind, term)).copy(issue = issue, attempted = now())
            store(kept, if (issue.invalidatesSession) null else session)
            return issue
        }
        val finished = now()
        if (download.report.empty && previous != null && !previous.empty) {
            store(previous.copy(issue = Problem.REPORT_EMPTY, attempted = finished), download.session)
            return Problem.REPORT_EMPTY
        }
        store(download.report.copy(updated = finished, attempted = finished, issue = null), download.session)
        return null
    }

    private suspend fun downloadAndStore(user: Record): Problem? {
        val session = user.session ?: return Problem.EXPIRED
        publish(Stage.SYNC)
        val download = try {
            portal.download(user.student, session)
        } catch (error: Exception) {
            val issue = error.problem()
            persist(user.copy(
                session = if (issue.invalidatesSession) null else session,
                attempted = now(), issue = issue
            ))
            return issue
        }

        val old = user.table
        val table = download.timetable.preservingCalendar(old)
        if (table.courses.isEmpty() && !old?.courses.isNullOrEmpty()) {
            // An earlier partial result is outdated by now and must not be offered any more.
            persist(user.copy(session = download.session, attempted = now(), issue = Problem.EMPTY,
                activeTerm = table.term.studyTerm, pending = null))
            return Problem.EMPTY
        }
        val finished = now()
        val base = old?.takeIf { it.term.sameAs(table.term) }
        if (base != null && table.shrunkFrom(base)) {
            // Asking again about a result the user already turned down would only be noise.
            val declined = user.pending?.let { it.declined && it.sameCourses(table) } == true
            persist(user.copy(session = download.session, attempted = finished, issue = null,
                activeTerm = table.term.studyTerm, pending = Pending(table, finished, declined)))
            return Problem.REDUCED
        }
        persist(user.copy(session = download.session, table = table, updated = finished,
            attempted = finished, issue = null, activeTerm = table.term.studyTerm, pending = null,
            // The previous semester stays available offline with its own calendar.
            terms = if (old != null && base == null && old.courses.isNotEmpty()) user.terms.with(old)
                else user.terms.filterNot { it.term.sameAs(table.term) },
            changes = if (base == null) emptyList() else user.changes.plusLog(finished, table.changesFrom(base))))
        return null
    }

    private fun List<Timetable>.with(table: Timetable) = (filterNot { it.term.sameAs(table.term) } + table)
        .sortedWith(compareByDescending<Timetable> { it.term.year }.thenByDescending { it.term.semester }).take(12)

    /** Runs one extra read-only query. A failure never touches the current timetable or reports. */
    private suspend fun <T> query(block: suspend (Record, Session) -> Pair<T, Session>): Pair<Record, T> {
        load()
        var result: Pair<Record, T>? = null
        var failure: Exception? = null
        val issue = Renewal().run { user ->
            val session = user.session ?: reject(Problem.EXPIRED)
            publish(Stage.SYNC)
            try {
                val (value, next) = block(user, session)
                val updated = user.copy(session = next)
                persist(updated)
                result = updated to value
                null
            } catch (e: Exception) {
                failure = e
                e.problem().also { if (it.invalidatesSession) persist(user.copy(session = null, issue = it)) }
            }
        }
        result?.let { return it }
        throw failure?.takeIf { it.problem() == issue } ?: CampusException(issue ?: Problem.UNKNOWN)
    }

    suspend fun previewTerm(term: StudyTerm): Timetable = withContext(io) {
        lock.withLock {
            try {
                val (user, table) = query { user, session ->
                    if (user.currentTerm?.choices()?.contains(term) != true) reject(Problem.CALENDAR)
                    if (term == user.table?.term?.studyTerm) reject(Problem.TERM_MISMATCH)
                    val result = portal.preview(user.student, session, term)
                    if (result.timetable.term.studyTerm != term) reject(Problem.TERM_MISMATCH)
                    result.timetable.preservingCalendar(user.terms.firstOrNull { it.term.studyTerm == term }) to
                        result.session
                }
                persist(user.copy(terms = user.terms.with(table)))
                table
            } finally {
                publish()
            }
        }
    }

    suspend fun rooms(query: RoomQuery): RoomResult = withContext(io) {
        lock.withLock {
            try { query { _, session -> portal.rooms(session, query) }.second } finally { publish() }
        }
    }

    enum class Cache { REPORTS, TERMS, HISTORY }

    suspend fun clearCache(kind: Cache) = withContext(io) {
        lock.withLock {
            load()
            val user = record ?: return@withLock
            persist(when (kind) {
                Cache.REPORTS -> user.copy(reports = user.reports.filter { it.term == user.currentTerm })
                Cache.TERMS -> user.copy(terms = emptyList())
                Cache.HISTORY -> user.copy(changes = emptyList(), log = emptyList())
            })
            publish()
        }
    }

    /** Returns false when a newer result arrived after [reviewed] was shown, so nothing is applied unseen. */
    suspend fun resolvePending(reviewed: Pending, accept: Boolean): Boolean = withContext(io) {
        lock.withLock {
            load()
            val user = record ?: return@withLock false
            val pending = user.pending ?: return@withLock false
            val old = user.table ?: return@withLock false
            if (!pending.sameCourses(reviewed.table)) return@withLock false
            persist(if (accept) {
                val table = pending.table.preservingCalendar(old)
                user.copy(table = table, updated = pending.at, pending = null,
                    changes = user.changes.plusLog(now(), table.changesFrom(old), seen = true))
            } else user.copy(pending = pending.copy(declined = true)))
            publish()
            true
        }
    }

    suspend fun markChangesSeen(until: Long) = withContext(io) {
        lock.withLock {
            load()
            val user = record ?: return@withLock
            if (user.changes.none { !it.seen && it.at <= until }) return@withLock
            persist(user.copy(changes = user.changes.map { if (it.at <= until) it.copy(seen = true) else it }))
            publish()
        }
    }

    suspend fun setAuto(enabled: Boolean) = withContext(io) {
        lock.withLock {
            load()
            val user = record ?: return@withLock
            persist(user.copy(automatic = enabled))
            publish()
        }
    }

    suspend fun adjustStart(start: LocalDate) = withContext(io) {
        lock.withLock {
            load()
            val user = record ?: return@withLock
            val table = user.table ?: return@withLock
            if (start.year !in table.term.year..table.term.year + 1) reject(Problem.CALENDAR)
            persist(user.copy(table = table.copy(term = table.term.manual(start))))
            publish()
        }
    }

    suspend fun logout() = withContext(io) {
        lock.withLock {
            portal.abandon()
            forget()
            try {
                vault.clear()
            } catch (_: Exception) {
                reject(Problem.LOCAL)
            }
            record = null
            publish()
        }
    }
}
