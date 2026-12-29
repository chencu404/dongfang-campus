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
        portal.sample = good.table!!.copy(courses = good.table.courses.take(2))
        assertNull(repo.sync(manual = true))
        assertEquals(2, vault.read()!!.table!!.courses.size)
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
}
