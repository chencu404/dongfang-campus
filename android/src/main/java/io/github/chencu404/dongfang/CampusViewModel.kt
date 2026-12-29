package io.github.chencu404.dongfang

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.chencu404.dongfang.data.CampusRepository
import io.github.chencu404.dongfang.model.Problem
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
                if (account.value.issue == null) messages.send("课表同步完成")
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
            if (problem == null) messages.send("已同步最新课表")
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

    fun logout() = action {
        repo.logout()
        cancelLogin()
    }
}
