package io.github.chencu404.dongfang

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.chencu404.dongfang.data.CampusRepository
import io.github.chencu404.dongfang.data.PersonalRepository
import io.github.chencu404.dongfang.data.SettingsRepository
import io.github.chencu404.dongfang.model.Pending
import io.github.chencu404.dongfang.model.Personal
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.ReportKind
import io.github.chencu404.dongfang.model.RoomQuery
import io.github.chencu404.dongfang.model.RoomResult
import io.github.chencu404.dongfang.model.Settings
import io.github.chencu404.dongfang.model.StudyTerm
import io.github.chencu404.dongfang.model.Task
import io.github.chencu404.dongfang.model.Timetable
import io.github.chencu404.dongfang.model.problem
import io.github.chencu404.dongfang.tools.Files
import io.github.chencu404.dongfang.tools.WeatherSource
import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class CampusViewModel(
    application: Application, private val repo: CampusRepository,
    private val mine: PersonalRepository, private val preferences: SettingsRepository, val weather: WeatherSource
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, (application as CampusApp).repository,
        application.personal, application.settings, application.weather)

    val account = repo.state
    val settings = preferences.state
    // Edits made in the sample timetable are for trying things out and are never stored.
    private val trial = MutableStateFlow(Personal())
    private val showSample = MutableStateFlow(false)
    val personal = combine(mine.state, trial, showSample) { real, sample, on -> if (on) sample else real }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Personal())
    /** Text or a file shared from another app, waiting to become a task. */
    var draft by mutableStateOf<Task?>(null)
    var rooms by mutableStateOf<RoomResult?>(null)
        private set
    private val messages = Channel<String>(Channel.BUFFERED)
    val notifications = messages.receiveAsFlow()
    private var sampleState by mutableStateOf(false)
    var sample: Boolean
        get() = sampleState
        private set(value) {
            if (value && !sampleState) trial.value = Personal()
            sampleState = value
            showSample.value = value
        }
    var loggingIn by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<Problem?>(null)
        private set
    var challenge by mutableStateOf<ByteArray?>(null)
        private set
    var sending by mutableStateOf(false)
        private set
    var updatingCode by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            account.map { it.owner }.distinctUntilChanged().collect { owner ->
                try { mine.open(owner) } catch (e: Exception) { messages.send(e.problem().message) }
            }
        }
    }

    fun notify(message: String) { viewModelScope.launch { messages.send(message) } }

    /** [after] runs only once the change is stored. */
    fun edit(message: String? = null, after: () -> Unit = {}, change: (Personal) -> Personal) {
        if (sample) {
            trial.value = change(trial.value)
            after()
            message?.let(::notify)
        } else action {
            mine.edit(change)
            after()
            message?.let { messages.send(it) }
        }
    }

    fun configure(change: (Settings) -> Settings) = preferences.edit(change)

    fun openTerm(term: StudyTerm, done: (Timetable) -> Unit) = action { done(repo.previewTerm(term)) }

    fun findRooms(query: RoomQuery) = action { rooms = null; rooms = repo.rooms(query) }

    fun clearCache(kind: CampusRepository.Cache) = action {
        repo.clearCache(kind)
        messages.send("已清理")
    }

    fun refreshWeather(force: Boolean = false) {
        if (!settings.value.weather) return
        viewModelScope.launch {
            if (!weather.refresh(force) && force) messages.send("暂时无法获取天气")
        }
    }

    fun resume() {
        viewModelScope.launch {
            try {
                repo.initialize()
                if (!loggingIn && !sending && account.value.periodic) repo.sync()
            } catch (e: Exception) {
                messages.send(e.problem().message)
            }
        }
    }

    fun showLogin() {
        loginError = null
        loggingIn = true
        sample = false
    }

    fun cancelLogin(preview: Boolean = false) {
        if (sending || updatingCode) return
        loggingIn = false
        loginError = null
        challenge = null
        sample = preview
        viewModelScope.launch { repo.abandon() }
    }

    fun login(id: String, password: CharArray, captcha: String, automatic: Boolean) {
        if (sending || updatingCode) {
            password.fill('\u0000')
            return
        }
        sending = true
        loggingIn = true
        loginError = null
        viewModelScope.launch {
            try {
                repo.signIn(id.trim(), password, captcha.trim(), automatic)
                loggingIn = false
                challenge = null
                if (account.value.pending != null) messages.send("成绩和考试已同步，课表变动请先核对")
                else if (account.value.issue == null) messages.send(if (account.value.incomplete)
                    "课表已同步，请查看成绩和考试页的提示" else "课表、成绩和考试已同步")
            } catch (e: Exception) {
                loginError = e.problem()
                challenge = repo.challenge
            } finally {
                password.fill('\u0000')
                sending = false
            }
        }
    }

    fun refreshCode() {
        if (updatingCode || sending) return
        updatingCode = true
        viewModelScope.launch {
            try {
                repo.refreshChallenge()
                challenge = repo.challenge
                loginError = null
            } catch (e: Exception) {
                loginError = e.problem()
            } finally {
                updatingCode = false
            }
        }
    }

    private fun action(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                messages.send(e.problem().message)
            }
        }
    }

    fun sync() {
        if (!account.value.connected) return showLogin()
        if (!account.value.busy) action {
            val problem = repo.sync(manual = true)
            val pending = account.value.pending
            if (problem == null) messages.send("教务数据已同步")
            else if (problem == Problem.REDUCED) {
                if (pending?.declined == true) messages.send("学校返回的课程仍然较少，继续使用旧课表")
            }
            else if (account.value.issue == null) messages.send("部分数据未更新，请查看成绩或考试页")
        }
    }

    fun syncReport(kind: ReportKind, term: StudyTerm, refresh: Boolean = true) {
        if (account.value.busy) return
        if (!account.value.connected) {
            if (refresh) showLogin()
            return
        }
        action {
            val issue = repo.syncReport(kind, term, refresh)
            if (refresh && issue == null) messages.send("${kind.title}已更新")
            if (issue == Problem.CALENDAR) messages.send(issue.message)
        }
    }

    fun automatic(enabled: Boolean) = action {
        repo.setAuto(enabled)
        if (enabled) repo.sync()
    }

    fun chooseStart(day: LocalDate) = action {
        repo.adjustStart(day)
        messages.send("第一教学周已更新")
    }

    fun decide(reviewed: Pending, accept: Boolean) = action {
        messages.send(when {
            !repo.resolvePending(reviewed, accept) -> "教务结果已更新，请重新核对"
            accept -> "已换成新课表"
            else -> "已保留旧课表，可在「我的」重新核对"
        })
    }

    fun changesSeen(until: Long) = action { repo.markChangesSeen(until) }

    /** [keepEdits] is used to switch accounts: the encrypted edits return when the same student signs in again. */
    fun logout(keepEdits: Boolean = false) = action {
        repo.logout()
        if (keepEdits) mine.open(null) else mine.clearAll()
        Files.clearShared(getApplication())
        rooms = null
        cancelLogin()
    }
}
