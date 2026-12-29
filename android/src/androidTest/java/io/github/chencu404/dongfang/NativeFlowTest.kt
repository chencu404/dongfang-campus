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
    @Volatile var reportReads = 0
    @Volatile var restricted = false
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
    override suspend fun report(
        student: String, session: Session, kind: ReportKind, term: StudyTerm
    ): ReportDownload {
        reportReads++
        if (restricted && kind == ReportKind.GRADES) reject(Problem.RESTRICTED)
        val today = LocalDate.now(beijing)
        return ReportDownload(exampleReport(kind, example(today).term.studyTerm, term, today), session)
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
        // IME insets can still be moving on a cold boot. Exercise the real keyboard Done action.
        ui.onNodeWithTag("password").performImeAction()
        until { (repo.state.value.table != null || vm.loginError != null) && !vm.sending }
        assertNull(vm.loginError)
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
        ui.onNodeWithTag("tab4").performClick()
        ui.onNodeWithText("学号 •••• 1234").assertExists()
        ui.onNode(isToggleable()).performScrollTo().performClick()
        until { !repo.state.value.periodic }
        ui.onNodeWithText("立即同步").performScrollTo().performClick()
        until { source.reads == 2 && !repo.state.value.busy }
        ui.onNodeWithText("退出并清除本机数据").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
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

    @Test fun inspectGradesSearchAndKeepPrivacyWhileSwitchingTerms() {
        signIn()
        assertEquals(2, source.reportReads)
        ui.onNodeWithTag("tab2").performClick()
        ui.onNodeWithText("成绩查询").assertIsDisplayed()
        ui.onNodeWithText("92").assertExists()
        click("maskGrades")
        ui.onNodeWithText("92").assertDoesNotExist()
        ui.onNodeWithTag("tab3").performClick()
        ui.onNodeWithTag("tab2").performClick()
        ui.onNodeWithText("92").assertDoesNotExist()
        click("termPicker")
        ui.onNodeWithTag("term1").performClick()
        until { source.reportReads == 3 && !repo.state.value.busy }
        ui.onNodeWithText("程序设计").assertExists()
        ui.onNodeWithText("88").assertDoesNotExist()
        click("maskGrades")
        ui.onNodeWithText("88").assertExists()
        ui.onNodeWithTag("gradeSearch").performTextInput("CS101")
        ui.onNodeWithTag("gradeSearch").performImeAction()
        ui.onNodeWithText("计算机导论").assertDoesNotExist()
        click("grade0")
        ui.onNodeWithText("课程号").assertExists()
        ui.onNodeWithText("关闭").performClick()
        click("termPicker")
        ui.onNodeWithTag("term0").performClick()
        ui.onNodeWithText("92").assertExists()
        assertEquals(3, source.reportReads)
    }

    @Test fun examDetailsSeatUnknownAndPastEntries() {
        signIn()
        ui.onNodeWithTag("tab3").performClick()
        ui.onNodeWithText("考试安排").assertIsDisplayed()
        ui.onNodeWithText("明天").assertExists()
        click("nextExam")
        ui.onNodeWithText("座位号").assertExists()
        ui.onNodeWithText("18").assertExists()
        ui.onNodeWithText("关闭").performClick()
        ui.onNodeWithText("待教务处通知").assertExists()
        ui.onNodeWithTag("past0").assertDoesNotExist()
        click("togglePast")
        ui.onNodeWithTag("past0").assertExists()
        assertEquals(2, source.reportReads)
        assertEquals(1, source.signIns)
    }

    @Test fun explicitButtonSubmitsExactlyOnce() {
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("mock-only")
        ui.onNodeWithTag("submit").performScrollTo().assertIsEnabled()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        until { repo.state.value.table != null && !vm.sending }
        assertEquals(1, source.signIns)
        assertEquals(2, source.reportReads)
    }

    @Test fun modulePermissionDoesNotDisableTheOtherTwoPages() {
        source.restricted = true
        signIn()
        ui.onNodeWithTag("tab2").performClick()
        ui.onNodeWithText(Problem.RESTRICTED.message).assertExists()
        ui.onNodeWithTag("tab3").performClick()
        ui.onNodeWithTag("nextExam").assertExists()
        assertTrue(repo.state.value.connected)
        source.restricted = false
        ui.onNodeWithTag("tab2").performClick()
        until { repo.state.value.report(ReportKind.GRADES)?.issue == null && !repo.state.value.busy }
        ui.onNodeWithText("92").assertExists()
        assertEquals(1, source.signIns)
    }
}
