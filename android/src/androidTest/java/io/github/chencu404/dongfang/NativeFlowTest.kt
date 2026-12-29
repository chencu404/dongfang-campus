package io.github.chencu404.dongfang

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.*
import io.github.chencu404.dongfang.ui.DongfangTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// This fixture has neither a network client nor a reference to the production vault.
private class Fixture : CampusPortal, Vault {
    @Volatile var reads = 0
    @Volatile var signIns = 0
    @Volatile var expired = false
    @Volatile var stored: Record? = null
    override val challenge: ByteArray? = null
    override suspend fun login(student: String, password: CharArray, captcha: String): Session {
        signIns++
        if (student != "fixture1234" || !password.contentEquals("mock-only".toCharArray())) reject(Problem.LOGIN)
        return Session(listOf(SessionCookie("TEST", "local-only", "/", Long.MAX_VALUE)))
    }
    override suspend fun download(student: String, session: Session): Download {
        reads++
        if (expired) reject(Problem.EXPIRED)
        return Download(example(LocalDate.now(beijing)), session)
    }
    override suspend fun refreshChallenge() {}
    override fun abandon() {}
    override fun write(record: Record) { stored = record }
    override fun read() = stored
    override fun clear() { stored = null }
}

@RunWith(AndroidJUnit4::class)
class NativeFlowTest {
    @get:Rule val ui = createComposeRule()
    private val source = Fixture()
    private val repo = CampusRepository(source, source)
    private lateinit var vm: CampusViewModel

    @Before fun open() {
        runBlocking { repo.initialize() }
        vm = CampusViewModel(ApplicationProvider.getApplicationContext<Application>(), repo)
        ui.setContent { DongfangTheme { CampusRoot(vm) } }
    }

    private fun until(check: () -> Boolean) {
        ui.waitUntil(timeoutMillis = 15_000, condition = check)
        ui.waitForIdle()
    }
    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun signIn() {
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("mock-only")
        click("submit")
        until { repo.state.value.table != null && !vm.sending }
        ui.onNodeWithText("今日安排").assertExists()
        assertEquals(1, source.reads)
        assertEquals(1, source.signIns)
    }

    @Test fun previewIsOfflineAndOpensWeeklySchedule() {
        click("preview")
        ui.onNodeWithText("示例课表 · 仅供体验").assertIsDisplayed()
        ui.onNodeWithTag("tab1").performClick()
        ui.onNodeWithText("第 6 周").assertIsDisplayed()
        ui.onNodeWithContentDescription("下一周").performClick()
        ui.onNodeWithText("第 7 周").assertIsDisplayed()
        ui.onNodeWithText("去登录").performClick()
        ui.onNodeWithTag("submit").assertExists()
        assertEquals(0, source.reads)
        assertEquals(0, source.signIns)
        assertNull(source.stored)
    }

    @Test fun validateInputWithoutSubmittingAndClearFailedPassword() {
        click("submit")
        ui.onNodeWithText("请输入本人学号。").assertExists()
        assertEquals(0, source.signIns)
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("wrong-test")
        click("submit")
        until { vm.loginError == Problem.LOGIN && !vm.sending }
        ui.onNodeWithText(Problem.LOGIN.message).assertExists()
        ui.onNodeWithTag("password").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        )
        assertEquals(1, source.signIns)
        assertEquals(0, source.reads)
        assertNull(source.stored)
    }

    @Test fun nativeLoginSyncToggleAndSignOut() {
        signIn()
        assertTrue(repo.state.value.periodic)
        ui.onNodeWithTag("tab2").performClick()
        ui.onNodeWithText("学号 •••• 1234").assertExists()
        ui.onNode(isToggleable()).performScrollTo().performClick()
        until { !repo.state.value.periodic }
        ui.onNodeWithText("立即同步").performScrollTo().performClick()
        until { source.reads == 2 && !repo.state.value.busy }
        ui.onNodeWithText("退出并清除本机课表").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        ui.onNodeWithText("确认清除").performClick()
        until { repo.state.value.masked == null }
        ui.onNodeWithTag("student").assertExists()
        assertNull(source.stored)
        assertFalse(repo.state.value.periodic)
    }

    @Test fun sessionExpiryKeepsScheduleAndDoesNotReplayLogin() {
        signIn()
        source.expired = true
        ui.onNodeWithTag("refresh").performClick()
        until { !repo.state.value.connected && !repo.state.value.busy }
        ui.onNodeWithText(Problem.EXPIRED.message).assertExists()
        ui.onNodeWithText("今日安排").assertExists()
        ui.onNodeWithText("重新登录").performClick()
        ui.onNodeWithTag("student").assertExists()
        ui.onNodeWithText(" 返回课表").performClick()
        ui.onNodeWithTag("tab1").performClick()
        ui.onNodeWithText("第 6 周").assertExists()
        assertNull(source.stored?.session)
        assertEquals(1, source.signIns)
        assertEquals(2, source.reads)
    }
}
