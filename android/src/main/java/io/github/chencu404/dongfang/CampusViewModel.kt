package io.github.chencu404.dongfang

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.chencu404.dongfang.data.CampusRepository
import io.github.chencu404.dongfang.model.Pending
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.ReportKind
import io.github.chencu404.dongfang.model.StudyTerm
import io.github.chencu404.dongfang.model.problem
import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal class CampusViewModel(application: Application, private val repo: CampusRepository) :
    AndroidViewModel(application) {
    constructor(application: Application) : this(application, (application as CampusApp).repository)

    val account = repo.state
    private val messages = Channel<String>(Channel.BUFFERED)
    val notifications = messages.receiveAsFlow()
    var sample by mutableStateOf(false)
        private set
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

    fun logout() = action {
        repo.logout()
        cancelLogin()
    }
}
