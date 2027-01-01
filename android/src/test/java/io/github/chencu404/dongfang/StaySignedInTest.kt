package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.*
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** The school ends every session after a while. Numbers in cookies tell the sessions of this fake apart. */
class StaySignedInTest {
    private class Keeper : Store<SavedLogin> {
        var value: SavedLogin? = null
        var broken = false
        override fun read() = if (broken) error("keystore test") else value
        override fun write(value: SavedLogin) { if (broken) error("keystore test"); this.value = value }
        override fun clear() { value = null }
    }

    private class Box : Vault {
        var value: Record? = null
        override fun read() = value
        override fun write(record: Record) { value = record }
        override fun clear() { value = null }
    }

    private class School : CampusPortal {
        var password = "right-one"
        val tried = mutableListOf<String>()
        val codes = mutableListOf<String>()
        var loginProblem: Exception? = null
        var wantsCode = false
        var valid = 0
        /** The session ends before this query of the next sync, counted from 1. */
        var endsAt = 0
        var neverAccepts = false
        var abandoned = 0
        private var queries = 0
        override var challenge: ByteArray? = null
        override suspend fun login(student: String, password: CharArray, captcha: String): Session {
            loginProblem?.let { throw it }
            if (wantsCode && captcha.isBlank()) { challenge = byteArrayOf(1); reject(Problem.CAPTCHA) }
            codes += captcha
            tried += String(password)
            password.fill('\u0000')
            if (tried.last() != this.password) reject(Problem.LOGIN)
            valid++
            return Session(listOf(SessionCookie("id", "$valid", "/", Long.MAX_VALUE)))
        }
        private fun check(session: Session) {
            if (++queries == endsAt) valid++
            if (neverAccepts || session.cookies.single().value != "$valid") reject(Problem.EXPIRED)
        }
        fun endAt(query: Int) { queries = 0; endsAt = query }
        override suspend fun download(student: String, session: Session): Download {
            check(session)
            return Download(example(LocalDate.parse("2026-10-20")), session)
        }
        override suspend fun report(student: String, session: Session, kind: ReportKind, term: StudyTerm): ReportDownload {
            check(session)
            return ReportDownload(if (kind == ReportKind.GRADES) Report(kind, term, grades = listOf(Grade("测试", "优秀")))
                else Report(kind, term, exams = listOf(Exam("测试", "2027-01-01 09:00-10:30"))), session)
        }
        override suspend fun rooms(session: Session, query: RoomQuery): Pair<RoomResult, Session> {
            check(session)
            return RoomResult(emptyList(), emptyList()) to session
        }
        override suspend fun refreshChallenge() {}
        override fun abandon() { abandoned++; challenge = null }
    }

    private var now = 100_000_000L
    private val box = Box()
    private val keeper = Keeper()
    private val school = School()
    private val dispatcher = StandardTestDispatcher()
    private fun open() = CampusRepository(box, school, dispatcher, keeper) { now }
    private val repo = open()
    private val state get() = repo.state.value
    private fun test(body: suspend () -> Unit) = runTest(dispatcher) { body() }
    private suspend fun enter(keep: Boolean = true) =
        repo.signIn("fixture1234", "right-one".toCharArray(), "", automatic = true, keep = keep)
    private fun expire() { school.valid++ }
    private fun later() { now += 1_800_000 }

    @Test fun nothingIsSavedOrRenewedUnlessAsked() = test {
        enter(keep = false)
        assertNull(keeper.value)
        assertFalse(state.kept)
        expire()
        assertEquals(Problem.EXPIRED, repo.sync(manual = true))
        assertFalse(state.connected)
        later()
        assertEquals(Problem.EXPIRED, repo.sync(background = true))
        assertEquals(1, school.tried.size)
    }

    @Test fun backgroundSyncRenewsAnExpiredSessionEvenAfterARestart() = test {
        enter()
        assertTrue(state.kept)
        expire(); later()
        val fresh = open()
        fresh.initialize()
        assertNull(fresh.sync(background = true))
        assertEquals(2, school.tried.size)
        assertTrue(fresh.state.value.connected && fresh.state.value.periodic)
        assertNull(fresh.state.value.issue)
        assertEquals(now, fresh.state.value.updated)
        assertFalse(fresh.state.value.incomplete)
        // A session that is still valid is used as it is.
        later()
        assertNull(fresh.sync(background = true))
        assertEquals(2, school.tried.size)
    }

    @Test fun sessionEndingAtAnyQueryOfASyncIsRenewedOnce() = test {
        enter()
        for (query in 1..3) {
            val before = school.tried.size
            school.endAt(query)
            now += 1000
            assertNull("query $query", repo.sync(manual = true))
            assertEquals(before + 1, school.tried.size)
            assertNull(state.issue)
            for (kind in ReportKind.entries) assertEquals(now, state.report(kind)!!.updated)
        }
    }

    @Test fun rejectedPasswordIsSentOnceThenDeleted() = test {
        enter()
        val table = state.table
        school.password = "changed-elsewhere"
        expire(); later()
        assertEquals(Problem.SAVED_LOGIN, repo.sync(background = true))
        assertNull(keeper.value)
        assertFalse(state.kept || state.connected || state.periodic)
        assertEquals(Problem.SAVED_LOGIN, state.issue)
        assertEquals(table, state.table)
        repeat(3) { later(); repo.sync(manual = true) }
        assertEquals(listOf("right-one", "right-one"), school.tried)
    }

    @Test fun networkFailureKeepsThePasswordForTheNextSync() = test {
        enter()
        expire(); later()
        for (failure in listOf(IOException(), CampusException(Problem.SERVER), CampusException(Problem.BUSY))) {
            school.loginProblem = failure
            assertEquals(failure.problem(), repo.sync(background = true))
            assertTrue(state.kept && state.connected && state.periodic)
            later()
        }
        school.loginProblem = null
        assertNull(repo.sync(background = true))
        assertNull(state.issue)
        assertEquals(2, school.tried.size)
    }

    @Test fun failedRenewalIsSpacedLikeAnyOtherSync() = test {
        enter()
        expire(); later()
        school.loginProblem = CampusException(Problem.SERVER)
        repo.sync()
        school.loginProblem = null
        now += 60_000
        assertEquals(Problem.SERVER, repo.sync())
        assertEquals(1, school.tried.size)
        later()
        assertNull(repo.sync())
    }

    @Test fun anythingThatNeedsAPersonStopsFurtherAttempts() = test {
        for (problem in listOf(Problem.SECOND_FACTOR, Problem.ACCOUNT_LOCKED, Problem.AUTH_FORMAT)) {
            enter()
            val before = school.tried.size
            expire(); later()
            school.loginProblem = CampusException(problem)
            assertEquals(problem, repo.sync(background = true))
            school.loginProblem = null
            assertTrue(state.kept)
            assertFalse(state.connected || state.periodic)
            later()
            repo.sync(background = true)
            assertEquals(before, school.tried.size)
            repo.signInSaved("")
            assertTrue(state.connected)
            assertEquals(before + 1, school.tried.size)
        }
    }

    @Test fun codeIsAskedForWithoutThePassword() = test {
        enter()
        expire(); later()
        school.wantsCode = true
        assertEquals(Problem.CAPTCHA, repo.sync(background = true))
        // An old picture would belong to a session the school has dropped by the time somebody looks.
        assertNull(repo.challenge)
        assertEquals(Problem.CAPTCHA, (runCatching { repo.signInSaved("") }.exceptionOrNull() as CampusException).problem)
        assertNotNull(repo.challenge)
        assertEquals(1, school.tried.size)
        val dropped = school.abandoned
        repo.signInSaved("ab12")
        assertEquals(dropped, school.abandoned)
        assertEquals("ab12", school.codes.last())
        assertTrue(state.connected && state.periodic)
        assertNull(state.issue)
    }

    @Test fun schoolRefusingFreshSessionsCausesNoLoop() = test {
        enter()
        school.neverAccepts = true
        assertEquals(Problem.EXPIRED, repo.sync(manual = true))
        assertEquals(2, school.tried.size)
        assertTrue(runCatching { enter() }.isSuccess)
        assertEquals(3, school.tried.size)
    }

    @Test fun singleQueriesAreRenewedToo() = test {
        enter()
        expire()
        assertNull(repo.syncReport(ReportKind.GRADES, state.currentTerm!!, refresh = true))
        expire()
        repo.rooms(RoomQuery(state.currentTerm!!, 1, 1, 1, 2))
        assertEquals(3, school.tried.size)
        assertTrue(state.connected)
        school.password = "changed-elsewhere"
        expire()
        val error = runCatching { repo.rooms(RoomQuery(state.currentTerm!!, 1, 1, 1, 2)) }.exceptionOrNull()
        assertEquals(Problem.SAVED_LOGIN, (error as CampusException).problem)
        assertFalse(state.busy || state.kept)
    }

    @Test fun switchingOffSigningOutAndSigningInWithoutItDeleteThePassword() = test {
        enter()
        repo.forgetLogin()
        assertNull(keeper.value)
        assertTrue(state.connected)
        assertFalse(state.kept)
        enter()
        enter(keep = false)
        assertNull(keeper.value)
        enter()
        repo.logout()
        assertNull(keeper.value)
    }

    @Test fun unreadableOrForeignPasswordIsIgnored() = test {
        enter()
        keeper.broken = true
        val fresh = open()
        fresh.initialize()
        assertFalse(fresh.state.value.kept || fresh.state.value.locked)
        assertTrue(fresh.state.value.connected)
        fresh.signIn("fixture1234", "right-one".toCharArray(), "", automatic = true, keep = true)
        assertTrue(fresh.state.value.connected)
        assertFalse(fresh.state.value.kept)
        keeper.broken = false
        keeper.value = SavedLogin("someone-else", "x")
        open().initialize()
        assertNull(keeper.value)
    }

    @Test fun theSnapshotNeverHoldsThePassword() = test {
        enter()
        assertFalse(kotlinx.serialization.json.Json.encodeToString(Record.serializer(), box.value!!).contains("right-one"))
        assertFalse(keeper.value.toString().contains("right-one"))
    }
}
