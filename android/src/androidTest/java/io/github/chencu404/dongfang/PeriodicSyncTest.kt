package io.github.chencu404.dongfang

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.data.Stage
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PeriodicSyncTest {
    @Test fun oneConstrainedPeriodicTaskOnlyDuringOptedInSession() = runBlocking {
        val name = "test-schedule-" + UUID.randomUUID()
        val work = WorkManager.getInstance(ApplicationProvider.getApplicationContext<Context>())
        val state = MutableStateFlow(AccountView())
        val observer = launch(Dispatchers.Default) { observePeriodicSync(state, work, name) }
        suspend fun awaitTask(): WorkInfo = withTimeout(12_000L) {
            work.getWorkInfosForUniqueWorkFlow(name)
                .first { list -> list.any { !it.state.isFinished } }
                .single { !it.state.isFinished }
        }
        suspend fun awaitStop() = withTimeout(12_000L) {
            work.getWorkInfosForUniqueWorkFlow(name).first { list -> list.all { it.state.isFinished } }
        }
        try {
            val enabled = AccountView(loaded = true, connected = true, automatic = true)
            state.value = enabled
            val job = awaitTask()
            assertTrue(TimetableWorker::class.java.name in job.tags)
            assertEquals(NetworkType.CONNECTED, job.constraints.requiredNetworkType)
            assertEquals(TimeUnit.HOURS.toMillis(6), job.periodicityInfo?.repeatIntervalMillis)
            assertEquals(TimeUnit.HOURS.toMillis(6), job.initialDelayMillis)
            state.value = enabled.copy(stage = Stage.SYNC)
            state.value = enabled.copy(updated = 1234L)
            assertEquals(job.id, awaitTask().id)
            state.value = enabled.copy(automatic = false)
            awaitStop()
            state.value = enabled
            assertNotEquals(job.id, awaitTask().id)
            state.value = enabled.copy(connected = false)
            awaitStop()
            state.value = enabled
            awaitTask()
            state.value = AccountView(loaded = true)
            awaitStop()
            Unit
        } finally {
            observer.cancelAndJoin()
            work.cancelUniqueWork(name).result.get(10, TimeUnit.SECONDS)
        }
    }
}
