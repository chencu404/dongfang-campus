package io.github.chencu404.dongfang

import android.app.Application
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.chencu404.dongfang.data.AccountView
import io.github.chencu404.dongfang.data.CampusRepository
import io.github.chencu404.dongfang.data.DeviceVault
import io.github.chencu404.dongfang.model.CampusException
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.portal.SchoolPortal
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class CampusApp : Application() {
    internal val repository by lazy { CampusRepository(DeviceVault(this), SchoolPortal()) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            observePeriodicSync(repository.state, WorkManager.getInstance(this@CampusApp), WORK)
        }
    }

    companion object { const val WORK = "school.timetable.sync" }
}

internal suspend fun observePeriodicSync(state: Flow<AccountView>, work: WorkManager, name: String) {
    state.filter { it.loaded && !it.busy && !it.locked }
        .map { it.periodic }.distinctUntilChanged()
        .collect { enabled ->
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<TimetableWorker>(6, TimeUnit.HOURS)
                    .setInitialDelay(6, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                work.cancelUniqueWork(name)
            }
        }
}

class TimetableWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as CampusApp).repository
        return try {
            repo.initialize()
            // A rejected/expired login is never retried here. Only a human can sign in.
            repo.sync()
            Result.success()
        } catch (e: CampusException) {
            if (e.problem == Problem.LOCAL && runAttemptCount == 0) Result.retry() else Result.success()
        }
    }
}
