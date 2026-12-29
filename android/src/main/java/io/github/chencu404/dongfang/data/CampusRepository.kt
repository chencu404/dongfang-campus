package io.github.chencu404.dongfang.data

import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.Timetable
import io.github.chencu404.dongfang.model.problem
import io.github.chencu404.dongfang.model.reject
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
    val issue: Problem? = null
) {
    override fun toString() = "Record(<redacted>)"
}

internal interface Vault {
    fun read(): Record?
    fun write(record: Record)
    fun clear()
}

internal enum class Stage { IDLE, LOGIN, SYNC }

internal data class AccountView(
    val loaded: Boolean = false,
    val locked: Boolean = false,
    val masked: String? = null,
    val connected: Boolean = false,
    val automatic: Boolean = true,
    val table: Timetable? = null,
    val updated: Long = 0,
    val attempted: Long = 0,
    val issue: Problem? = null,
    val stage: Stage = Stage.IDLE
) {
    val periodic get() = connected && automatic
    val busy get() = stage != Stage.IDLE
}

internal class CampusRepository(
    private val vault: Vault,
    private val portal: CampusPortal,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis
) {
    // Serialize foreground refresh, interactive login, logout and WorkManager in this process.
    private val lock = Mutex()
    private var record: Record? = null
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
            connected = user.session != null,
            automatic = user.automatic,
            table = user.table,
            updated = user.updated,
            attempted = user.attempted,
            issue = user.issue,
            stage = stage
        )
    }

    private fun load() {
        if (!mutable.value.loaded) {
            try {
                record = vault.read()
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

    suspend fun abandon() = withContext(io) { lock.withLock { portal.abandon() } }

    suspend fun refreshChallenge() = withContext(io) {
        lock.withLock { portal.refreshChallenge() }
    }

    suspend fun signIn(student: String, password: CharArray, captcha: String, automatic: Boolean) {
        try {
            withContext(io) {
                lock.withLock {
                    load()
                    val previous = record
                    if (previous != null && previous.student != student) reject(Problem.ACCOUNT)
                    publish(Stage.LOGIN)
                    try {
                        val session = portal.login(student, password, captcha)
                        val user = Record(student, session, automatic, table = previous?.table,
                            updated = previous?.updated ?: 0L)
                        persist(user)
                        syncLocked(user)
                    } finally {
                        publish()
                    }
                }
            }
        } finally {
            password.fill('\u0000')
        }
    }

    suspend fun sync(manual: Boolean = false): Problem? = withContext(io) {
        val generation = completedSync
        lock.withLock {
            load()
            val user = record ?: return@withLock null
            if (user.session == null) return@withLock Problem.EXPIRED
            if (!manual && !user.automatic) return@withLock null
            // Avoid a second fetch when e.g. onStart and a scheduled run arrive together.
            if (completedSync != generation) return@withLock user.issue
            val delta = now() - user.attempted
            // An offline launch should not postpone a later online refresh for the full half hour.
            val spacing = if (user.issue == Problem.NETWORK) 60_000L else 1_800_000L
            if (!manual && user.attempted > 0 && delta >= -120_000L && delta < spacing) {
                return@withLock user.issue
            }
            try {
                syncLocked(user)
            } finally {
                publish()
            }
        }
    }

    private suspend fun syncLocked(user: Record): Problem? {
        publish(Stage.SYNC)
        return downloadAndStore(user).also { completedSync++ }
    }

    private suspend fun downloadAndStore(user: Record): Problem? {
        val session = user.session ?: return Problem.EXPIRED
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

        val table = download.timetable.preservingCalendar(user.table)
        if (table.courses.isEmpty() && !user.table?.courses.isNullOrEmpty()) {
            persist(user.copy(session = download.session, attempted = now(), issue = Problem.EMPTY))
            return Problem.EMPTY
        }
        val finished = now()
        persist(user.copy(session = download.session, table = table, updated = finished,
            attempted = finished, issue = null))
        return null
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
