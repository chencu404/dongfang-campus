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
import io.github.chencu404.dongfang.data.DevicePersonalStores
import io.github.chencu404.dongfang.data.DeviceVault
import io.github.chencu404.dongfang.data.PersonalRepository
import io.github.chencu404.dongfang.data.SettingsRepository
import io.github.chencu404.dongfang.data.deviceLogin
import io.github.chencu404.dongfang.data.devicePower
import io.github.chencu404.dongfang.model.CampusException
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.portal.SchoolPortal
import io.github.chencu404.dongfang.tools.PowerSource
import io.github.chencu404.dongfang.tools.UpdateSource
import io.github.chencu404.dongfang.tools.WeatherSource
import io.github.chencu404.dongfang.widget.Widgets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class CampusApp : Application() {
    internal val repository by lazy { CampusRepository(DeviceVault(this), SchoolPortal(), saved = deviceLogin(this)) }
    internal val personal by lazy { PersonalRepository(DevicePersonalStores(this)) }
    internal val settings by lazy { SettingsRepository(this) }
    internal val weather by lazy {
        val prefs = getSharedPreferences("weather", Context.MODE_PRIVATE)
        WeatherSource({ prefs.getString("json", null) }, { prefs.edit().putString("json", it).apply() })
    }
    internal val updates by lazy {
        val prefs = getSharedPreferences("updates", Context.MODE_PRIVATE)
        UpdateSource({ prefs.getString("json", null) }, { prefs.edit().putString("json", it).apply() }, BuildConfig.VERSION_NAME)
    }
    internal val power by lazy { PowerSource(devicePower(this)) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            observePeriodicSync(repository.state, WorkManager.getInstance(this@CampusApp), WORK)
        }
        scope.launch {
            // Any change the widgets show, once things have settled.
            combine(repository.state.filter { it.loaded && !it.busy }, personal.state, settings.state, weather.state) { all -> all.toList() }
                .debounce(1500).collect { Widgets.update(this@CampusApp) }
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
        val app = applicationContext as CampusApp
        val repo = app.repository
        // Does nothing before a room was chosen. A failure waits for the next time.
        app.power.refresh()
        return try {
            repo.initialize()
            // An expired session is renewed at most once, and only with a password the student chose to keep.
            // A rejected password is deleted at once, so it is never tried again.
            repo.sync(background = true)
            Result.success()
        } catch (e: CampusException) {
            if (e.problem == Problem.LOCAL && runAttemptCount == 0) Result.retry() else Result.success()
        }
    }
}
