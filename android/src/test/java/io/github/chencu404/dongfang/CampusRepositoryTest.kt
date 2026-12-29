package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.*
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

private class MemoryVault : Vault {
    var bytes: String? = null
    var failWrite = false
    override fun read(): Record? = bytes?.let { Json.decodeFromString<Record>(it) }
    override fun write(record: Record) {
        if (failWrite) error("storage test")
        bytes = Json.encodeToString(record)
    }
    override fun clear() { bytes = null }
}

private class TestPortal : CampusPortal {
    var authentications = 0
    var reads = 0
    val reportReads = mutableListOf<Pair<ReportKind, StudyTerm>>()
    var reportError: Pair<ReportKind, Problem>? = null
    var emptyReports = false
    var failure: Exception? = null
    var sample = example(LocalDate.parse("2026-10-20"))
    override val challenge = null
    override suspend fun login(student: String, password: CharArray, captcha: String): Session {
        authentications++
        return Session(listOf(SessionCookie("cookie", "fictional", "/", Long.MAX_VALUE)))
    }
    override suspend fun download(student: String, session: Session): Download {
        reads++
        delay(50)
        failure?.let { throw it }
        return Download(sample, session)
    }
    override suspend fun report(
        student: String, session: Session, kind: ReportKind, term: StudyTerm
    ): ReportDownload {
        reportReads += kind to term
        delay(10)
        reportError?.takeIf { it.first == kind }?.let { reject(it.second) }
        val report = when {
            emptyReports -> Report(kind, term)
            kind == ReportKind.GRADES -> Report(kind, term, grades = listOf(Grade("课程-${term.key}", "优秀")))
            else -> Report(kind, term, exams = listOf(Exam("考试-${term.key}", "2027-01-01 09:00-10:30")))
        }
        return ReportDownload(report, session)
    }
    var previewError: Problem? = null
    override suspend fun preview(student: String, session: Session, term: StudyTerm): Download {
        previewError?.let { reject(it) }
        return Download(Timetable(Term.defaultFor(term.year, term.semester), sample.courses.take(1)), session)
    }
    override suspend fun refreshChallenge() {}
    override fun abandon() {}
}

class CampusRepositoryTest {
    private var now = 100000000L
    private val vault = MemoryVault()
    private val portal = TestPortal()
    private val dispatcher = StandardTestDispatcher()
    private fun newRepo() = CampusRepository(vault, portal, dispatcher) { now }
    private val repo = newRepo()
    private suspend fun enter(auto: Boolean = true) {
        repo.signIn("fixture1234", "test-private-value".toCharArray(), "", auto)
    }

    @Test fun initialDownloadAndColdStartNeverStoreThePassword() = runTest(dispatcher) {
        enter()
        assertEquals(1, portal.reads)
        assertEquals("•••• 1234", repo.state.value.masked)
        assertTrue(repo.state.value.periodic)
        assertFalse(vault.bytes!!.contains("test-private-value"))
        val fresh = newRepo()
        fresh.initialize()
        assertEquals(portal.sample, fresh.state.value.table)
        fresh.sync()
        assertEquals(1, portal.reads)
        now += 1800000L
        fresh.sync()
        assertEquals(2, portal.reads)
        assertEquals(1, portal.authentications)
    }

    @Test fun failuresAndEmptyResponsesPreserveLastGoodSnapshot() = runTest(dispatcher) {
        enter()
        val good = repo.state.value
        now += 1000
        portal.failure = IOException()
        assertEquals(Problem.NETWORK, repo.sync(manual = true))
        assertEquals(good.table, repo.state.value.table)
        assertEquals(good.updated, repo.state.value.updated)
        portal.failure = null
        portal.sample = portal.sample.copy(courses = emptyList())
        assertEquals(Problem.EMPTY, repo.sync(manual = true))
        assertEquals(good.table, vault.read()!!.table)
        assertEquals(good.updated, vault.read()!!.updated)
        portal.sample = good.table!!.copy(courses = good.table.courses.drop(1))
        assertNull(repo.sync(manual = true))
        assertEquals(good.table.courses.size - 1, vault.read()!!.table!!.courses.size)
        assertEquals("移除", vault.read()!!.changes.single().items.single().tags.single())
    }

    private suspend fun shrink(keep: Int): Timetable {
        val full = portal.sample
        portal.sample = full.copy(courses = full.courses.take(keep))
        assertEquals(Problem.REDUCED, repo.sync(manual = true))
        return full
    }

    @Test fun reducedTimetableWaitsForConfirmationAcrossRestart() = runTest(dispatcher) {
        enter()
        val synced = now
        now += 5000
        val full = shrink(2)
        assertEquals(full, repo.state.value.table)
        assertEquals(synced, repo.state.value.updated)
        assertNull(repo.state.value.issue)
        assertTrue(repo.state.value.changes.isEmpty())
        // Grades and exams are still refreshed, and the diagnostic shows that a review is due.
        assertEquals(now, repo.state.value.report(ReportKind.EXAMS)!!.updated)
        assertEquals("CampusSync READY timetable=REDUCED grades=OK exams=OK", repo.state.value.syncHealth())
        val fresh = newRepo()
        fresh.initialize()
        val pending = checkNotNull(fresh.state.value.pending)
        assertEquals(full, fresh.state.value.table)
        assertTrue(fresh.resolvePending(pending, accept = true))
        assertEquals(2, vault.read()!!.table!!.courses.size)
        assertNull(vault.read()!!.pending)
        assertTrue(vault.read()!!.changes.single().seen)
        assertFalse(fresh.resolvePending(pending, accept = true))
    }

    @Test fun decliningKeepsOldTimetableQuietUntilTheResultDiffers() = runTest(dispatcher) {
        enter()
        val full = shrink(3)
        val first = checkNotNull(repo.state.value.pending)
        assertTrue(repo.resolvePending(first, accept = false))
        assertEquals(full, repo.state.value.table)
        now += 1_800_000
        assertEquals(Problem.REDUCED, repo.sync())
        assertTrue(repo.state.value.pending!!.declined)
        portal.sample = full.copy(courses = full.courses.take(2))
        now += 1_800_000
        repo.sync()
        assertFalse(repo.state.value.pending!!.declined)
        // A dialog opened for the earlier result must not apply the later one.
        assertFalse(repo.resolvePending(first, accept = true))
        assertEquals(full, repo.state.value.table)
        portal.failure = IOException()
        repo.sync(manual = true)
        assertNotNull(repo.state.value.pending)
        portal.failure = null
        portal.sample = full
        assertNull(repo.sync(manual = true))
        assertNull(repo.state.value.pending)
        assertTrue(repo.state.value.changes.isEmpty())
    }

    @Test fun roomChangeAppliesAtOnceAndIsReportedUntilSeen() = runTest(dispatcher) {
        enter()
        val full = portal.sample
        portal.sample = full.copy(courses = listOf(full.courses.first().copy(room = "主楼 B999")) + full.courses.drop(1))
        now += 1000
        assertNull(repo.sync(manual = true))
        assertEquals(portal.sample, repo.state.value.table)
        val log = repo.state.value.changes.single()
        assertEquals(listOf("换教室"), log.items.single().tags)
        assertFalse(log.seen)
        repo.markChangesSeen(log.at)
        assertTrue(vault.read()!!.changes.single().seen)
        repo.sync(manual = true)
        assertEquals(1, repo.state.value.changes.size)
    }

    @Test fun newSemesterReplacesTimetableWithoutReviewAndStartsAFreshLog() = runTest(dispatcher) {
        enter()
        val full = portal.sample
        portal.sample = full.copy(courses = full.courses.drop(1))
        repo.sync(manual = true)
        assertEquals(1, repo.state.value.changes.size)
        portal.sample = Timetable(Term.defaultFor(2026, 2), full.courses.take(1))
        assertNull(repo.sync(manual = true))
        assertEquals(portal.sample, repo.state.value.table)
        assertNull(repo.state.value.pending)
        assertTrue(repo.state.value.changes.isEmpty())
        // The finished semester is archived with its own calendar and can be read offline.
        val archived = repo.state.value.terms.single()
        assertEquals(full.term, archived.term)
        assertEquals(full.courses.size - 1, archived.courses.size)
    }

    @Test fun previewsNeverReplaceTheCurrentTimetable() = runTest(dispatcher) {
        enter()
        val current = repo.state.value
        val past = current.currentTerm!!.previous()
        repo.previewTerm(past)
        assertEquals(current.table, repo.state.value.table)
        assertEquals(current.updated, repo.state.value.updated)
        assertEquals(past, vault.read()!!.terms.single().term.studyTerm)
        portal.previewError = Problem.RESTRICTED
        assertTrue(runCatching { repo.previewTerm(past.previous()) }.isFailure)
        assertTrue(repo.state.value.connected)
        assertNull(repo.state.value.issue)
        assertFalse(repo.state.value.busy)
        assertTrue(runCatching { repo.previewTerm(current.currentTerm!!) }.isFailure)
        portal.previewError = Problem.EXPIRED
        assertTrue(runCatching { repo.previewTerm(past.previous()) }.isFailure)
        assertFalse(repo.state.value.connected)
        assertEquals(current.table, repo.state.value.table)
        assertEquals(1, repo.state.value.terms.size)
        repo.clearCache(CampusRepository.Cache.TERMS)
        assertTrue(vault.read()!!.terms.isEmpty())
        assertEquals(current.table, vault.read()!!.table)
    }

    @Test fun syncLogDistinguishesBackgroundRuns() = runTest(dispatcher) {
        enter()
        now += 1_800_000
        portal.failure = IOException()
        repo.sync(background = true)
        val log = vault.read()!!.log
        assertEquals(listOf(SyncEvent(now, true, Problem.NETWORK), SyncEvent(now - 1_800_000, false)), log)
        repo.sync(background = true)
        assertEquals(2, vault.read()!!.log.size)
    }

    @Test fun sessionExpiryDisablesBackgroundAndAllowsSameUserReauthentication() = runTest(dispatcher) {
        enter()
        val local = repo.state.value.table
        portal.failure = CampusException(Problem.EXPIRED)
        assertEquals(Problem.EXPIRED, repo.sync(true))
        assertNull(vault.read()!!.session)
        assertFalse(repo.state.value.connected)
        assertEquals(local, repo.state.value.table)
        assertEquals(Problem.EXPIRED, repo.sync())
        assertEquals(2, portal.reads)
        assertEquals(1, portal.authentications)
        val bad = runCatching { repo.signIn("different", charArrayOf('a'), "", true) }.exceptionOrNull()
        assertEquals(Problem.ACCOUNT, (bad as CampusException).problem)
        assertEquals(1, portal.authentications)
        portal.failure = null
        enter()
        assertNull(repo.state.value.issue)
        assertTrue(repo.state.value.connected)
        repo.logout()
        assertNull(vault.bytes)
        assertNull(repo.state.value.table)
        assertFalse(repo.state.value.periodic)
    }

    @Test fun noBackgroundAfterOptOutAndNoClobberOnDiskFailure() = runTest(dispatcher) {
        enter(false)
        now += 20000000L
        repo.sync()
        assertEquals(1, portal.reads)
        val previous = repo.state.value
        vault.failWrite = true
        val failure = runCatching { repo.sync(true) }.exceptionOrNull()
        assertEquals(Problem.LOCAL, (failure as CampusException).problem)
        assertEquals(previous, repo.state.value)
        vault.failWrite = false
        repo.setAuto(true)
        assertTrue(repo.state.value.periodic)
    }

    @Test fun overlappingRefreshAndLogoutAreSerialized() = runTest(dispatcher) {
        enter()
        now += 20000000L
        val a = async { repo.sync() }
        val b = async { repo.sync() }
        val c = async { repo.logout() }
        a.await(); b.await(); c.await()
        assertEquals(2, portal.reads)
        assertNull(vault.bytes)
        assertNull(repo.state.value.table)
    }

    @Test fun concurrentManualTapsShareOneDownloadEvenWithinOneMillisecond() = runTest(dispatcher) {
        enter()
        val first = async { repo.sync(manual = true) }
        val second = async { repo.sync(manual = true) }
        assertNull(first.await())
        assertNull(second.await())
        assertEquals(2, portal.reads)
        // Once a previous download has finished a deliberate refresh is allowed.
        repo.sync(manual = true)
        assertEquals(3, portal.reads)
    }

    @Test fun offlineOpenCanRecoverAfterANetworkChange() = runTest(dispatcher) {
        enter()
        now += 1_800_000
        portal.failure = IOException()
        assertEquals(Problem.NETWORK, repo.sync())
        portal.failure = null
        now += 59_999
        assertEquals(Problem.NETWORK, repo.sync())
        assertEquals(2, portal.reads)
        now++
        assertNull(repo.sync())
        assertEquals(3, portal.reads)
        assertEquals(1, portal.authentications)
    }

    @Test fun failedLoginSyncKeepsARecoverableSession() = runTest(dispatcher) {
        portal.failure = CampusException(Problem.TABLE_FORMAT)
        enter()
        assertTrue(repo.state.value.connected)
        assertNull(repo.state.value.table)
        assertEquals(Problem.TABLE_FORMAT, repo.state.value.issue)
        portal.failure = null
        repo.sync(true)
        assertNotNull(repo.state.value.table)
        assertEquals(1, portal.authentications)
    }

    @Test fun upgradeReadsVersionTwoCacheWithoutPasswordAndBackfillsBothReports() = runTest(dispatcher) {
        enter()
        val old = checkNotNull(vault.read()).copy(reports = emptyList(), activeTerm = null)
        vault.write(old)
        assertFalse(vault.bytes!!.contains("reports"))
        val upgraded = newRepo()
        upgraded.initialize()
        assertEquals(old.table, upgraded.state.value.table)
        assertTrue(upgraded.state.value.connected)
        portal.reportReads.clear()
        assertNull(upgraded.sync())
        assertEquals(1, portal.authentications)
        assertEquals(2, portal.reportReads.size)
        assertEquals(listOf(ReportKind.GRADES, ReportKind.EXAMS), portal.reportReads.map { it.first })
        val reread = newRepo()
        reread.initialize()
        assertEquals("优秀", reread.state.value.report(ReportKind.GRADES)!!.grades.single().score)
        assertEquals(1, reread.state.value.report(ReportKind.EXAMS)!!.exams.size)
        assertFalse(vault.bytes!!.contains("test-private-value"))
    }

    @Test fun reportFailureAndSubsequentBlankResponseKeepGradesWithoutBlockingExams() = runTest(dispatcher) {
        enter()
        val grade = checkNotNull(repo.state.value.report(ReportKind.GRADES))
        val oldTime = now
        now += 2500
        portal.reportError = ReportKind.GRADES to Problem.RESTRICTED
        assertEquals(Problem.RESTRICTED, repo.sync(true))
        val state = repo.state.value
        assertTrue(state.connected)
        assertNull(state.issue)
        assertEquals(oldTime, state.report(ReportKind.GRADES)!!.updated)
        assertEquals(grade.grades, state.report(ReportKind.GRADES)!!.grades)
        assertEquals(Problem.RESTRICTED, state.report(ReportKind.GRADES)!!.issue)
        assertEquals(now, state.report(ReportKind.EXAMS)!!.updated)
        portal.reportError = null
        portal.emptyReports = true
        val term = grade.term
        assertEquals(Problem.REPORT_EMPTY, repo.syncReport(ReportKind.GRADES, term, true))
        assertEquals(grade.grades, repo.state.value.report(ReportKind.GRADES)!!.grades)
        assertNull(repo.syncReport(ReportKind.GRADES, term.previous(), true))
        assertTrue(repo.state.value.report(ReportKind.GRADES, term.previous())!!.empty)
    }

    @Test fun historyIsIsolatedAndManualRefreshWorksWhenPeriodicSyncIsDisabled() = runTest(dispatcher) {
        enter(false)
        val original = checkNotNull(repo.state.value.report(ReportKind.GRADES))
        val past = original.term.previous()
        portal.reportReads.clear()
        now += 42_000_000
        repo.sync()
        assertTrue(portal.reportReads.isEmpty())
        assertNull(repo.syncReport(ReportKind.GRADES, past, false))
        assertEquals(original, repo.state.value.report(ReportKind.GRADES))
        assertEquals("课程-${past.key}", repo.state.value.report(ReportKind.GRADES, past)!!.grades.single().name)
        repo.syncReport(ReportKind.GRADES, past, false)
        assertEquals(1, portal.reportReads.size)
        repo.syncReport(ReportKind.GRADES, past, true)
        assertEquals(2, portal.reportReads.size)
        assertEquals(Problem.CALENDAR, repo.syncReport(ReportKind.EXAMS, StudyTerm(2098, 2), true))
        assertEquals(2, portal.reportReads.size)
        repo.logout()
        assertTrue(repo.state.value.reports.isEmpty())
        assertNull(vault.read())
    }

    @Test fun expiredReportStopsRequestsAndClearsOnlySession() = runTest(dispatcher) {
        enter()
        val cached = repo.state.value
        portal.reportError = ReportKind.GRADES to Problem.EXPIRED
        portal.reportReads.clear()
        now += 1_800_000
        assertEquals(Problem.EXPIRED, repo.sync())
        assertEquals(1, portal.reportReads.size)
        assertFalse(repo.state.value.connected)
        assertNull(vault.read()!!.session)
        assertEquals(cached.report(ReportKind.EXAMS), repo.state.value.report(ReportKind.EXAMS))
        assertEquals(cached.table, repo.state.value.table)
        assertEquals(Problem.EXPIRED, repo.sync())
        assertEquals(1, portal.authentications)
        portal.reportError = null
        enter()
        assertNull(repo.state.value.report(ReportKind.GRADES)!!.issue)
    }

    @Test fun previewHealthCheckOnlyContainsFixedTechnicalCodes() = runTest(dispatcher) {
        enter()
        assertEquals("CampusSync READY timetable=OK grades=OK exams=OK", repo.state.value.syncHealth())
        portal.reportError = ReportKind.EXAMS to Problem.RESTRICTED
        repo.sync(true)
        assertEquals("CampusSync READY timetable=OK grades=OK exams=RESTRICTED", repo.state.value.syncHealth())
        repo.logout()
        portal.emptyReports = true
        portal.reportError = null
        enter()
        assertEquals("CampusSync READY timetable=OK grades=EMPTY exams=EMPTY", repo.state.value.syncHealth())
    }
}
