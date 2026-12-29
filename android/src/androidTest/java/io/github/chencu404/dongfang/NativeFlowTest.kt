package io.github.chencu404.dongfang

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.*
import io.github.chencu404.dongfang.tools.WeatherSource
import io.github.chencu404.dongfang.ui.DongfangTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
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
    @Volatile var exams: List<Exam>? = null
    @Volatile var edit: (List<Course>) -> List<Course> = { it }
    override val challenge: ByteArray? = null
    override suspend fun login(student: String, password: CharArray, captcha: String): Session {
        signIns++
        if (student != "fixture1234" || !password.contentEquals("mock-only".toCharArray())) reject(Problem.LOGIN)
        return Session(listOf(SessionCookie("TEST", "local-only", "/", Long.MAX_VALUE)))
    }
    override suspend fun download(student: String, session: Session): Download {
        reads++
        if (expired) reject(Problem.EXPIRED)
        val table = example(LocalDate.now(beijing))
        return Download(table.copy(courses = edit(table.courses)), session)
    }
    override suspend fun report(
        student: String, session: Session, kind: ReportKind, term: StudyTerm
    ): ReportDownload {
        reportReads++
        if (restricted && kind == ReportKind.GRADES) reject(Problem.RESTRICTED)
        val today = LocalDate.now(beijing)
        val custom = exams
        if (kind == ReportKind.EXAMS && custom != null) return ReportDownload(Report(kind, term, exams = custom), session)
        return ReportDownload(exampleReport(kind, example(today).term.studyTerm, term, today), session)
    }
    override suspend fun refreshChallenge() {}
    override fun abandon() {}
    override fun write(record: Record) { stored = record }
    override fun read() = stored
    override fun clear() { stored = null }
}

private class FixtureStores : PersonalStores {
    val saved = mutableMapOf<String, Personal>()
    override fun open(owner: String) = object : Store<Personal> {
        override fun read() = saved[owner]
        override fun write(value: Personal) { saved[owner] = value }
        override fun clear() { saved -= owner }
    }
    override fun clearAll() = saved.clear()
}

@RunWith(AndroidJUnit4::class)
class NativeFlowTest {
    @get:Rule val ui = createComposeRule()
    private val source = Fixture()
    private val repo = CampusRepository(source, source)
    private lateinit var vm: CampusViewModel
    private val stores = FixtureStores()
    private var preferences: String? = null

    @After fun restoreSchoolTimes() { Periods.custom = null }

    @Before fun open() {
        runBlocking { repo.initialize() }
        vm = CampusViewModel(ApplicationProvider.getApplicationContext<Application>(), repo,
            PersonalRepository(stores), SettingsRepository({ preferences }, { preferences = it }),
            WeatherSource({ null }, {}))
        ui.setContent {
            val settings by vm.settings.collectAsState()
            DongfangTheme(settings) { CampusRoot(vm) }
        }
    }

    private fun until(check: () -> Boolean) {
        try {
            ui.waitUntil(timeoutMillis = 15_000, condition = check)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val state = repo.state.value
            throw AssertionError("reads=${source.reads} reports=${source.reportReads} busy=${state.busy} " +
                "issue=${state.issue} edits=${stores.saved.values}", e)
        }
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

    @Test fun examsAppearInDayAndWeekAndStayReachableAfterTerm() {
        val today = LocalDate.now(beijing)
        val table = example(today)
        val late = table.term.date(table.weeks + 2, 3)
        source.exams = listOf(
            Exam("测试考试甲", "$today 08:30-10:30", "主楼 A101", "31"),
            Exam("测试考试乙", "$today 13:30-15:30", "主楼 A102", "32"),
            Exam("测试考试丙", "另行通知"),
            Exam("测试考试丁", "$late 09:00-11:00", "主楼 A103", "33")
        )
        signIn()
        ui.onNode(hasText("主楼 A101 · 座位 31") and hasAnyAncestor(hasTestTag("plan1")), useUnmergedTree = true)
            .assertExists()
        ui.onAllNodesWithText("测试考试丙").assertCountEquals(0)
        click("plan1")
        ui.onNodeWithText("座位号").assertExists()
        ui.onNodeWithText("关闭").performClick()

        ui.onNodeWithTag("tab1").performClick()
        val cell = "weekExam${today.dayOfWeek.value}"
        ui.onNode(hasTestTag(cell) and hasText("2 场")).assertExists()
        click(cell)
        ui.onNodeWithText("当天考试 · 2 场").assertExists()
        ui.onNodeWithText("测试考试乙").assertExists()
        ui.onNodeWithText("关闭").performClick()

        repeat(table.weeks + 2 - table.term.week(today)) {
            ui.onNodeWithContentDescription("下一周").performClick()
        }
        ui.onNodeWithText("教学周已结束").assertExists()
        ui.onNodeWithContentDescription("下一周").assertIsNotEnabled()
        ui.onNode(hasTestTag("weekExam3") and hasText("测试考试丁")).assertExists()
        ui.onNodeWithTag("tab3").performClick()
        ui.onNodeWithText("测试考试丙").assertExists()
    }

    @Test fun reducedTimetableIsReviewedBeforeReplacing() {
        signIn()
        val full = checkNotNull(repo.state.value.table)
        source.edit = { it.take(2) }
        ui.onNodeWithTag("refresh").performClick()
        until { repo.state.value.pending != null && !repo.state.value.busy }
        assertEquals(full, repo.state.value.table)
        ui.onNodeWithText("核对").performClick()
        ui.onNodeWithText("核对课表变动").assertExists()
        ui.onAllNodesWithText("移除").onFirst().assertExists()
        ui.onNodeWithText("保留旧课表").performClick()
        until { repo.state.value.pending?.declined == true }
        ui.onNodeWithText("核对").assertDoesNotExist()
        assertEquals(full, source.stored?.table)

        ui.onNodeWithTag("tab4").performClick()
        ui.onNodeWithText(" 核对未采用的新课表").performScrollTo().performClick()
        ui.onNodeWithText("使用新课表").performClick()
        until { repo.state.value.pending == null }
        assertEquals(2, source.stored?.table?.courses?.size)
        ui.onNodeWithText(" 核对未采用的新课表").assertDoesNotExist()
        ui.onNodeWithText(" 查看课表变动记录").performScrollTo().assertExists()
    }

    @Test fun roomChangeIsAppliedAndAnnouncedOnce() {
        signIn()
        val first = checkNotNull(repo.state.value.table).courses.first()
        source.edit = { it.map { c -> if (c == first) c.copy(room = "主楼 B999") else c } }
        ui.onNodeWithTag("refresh").performClick()
        until { source.reads == 2 && !repo.state.value.busy }
        assertNull(repo.state.value.pending)
        ui.onNodeWithText("课表有 1 处变动，已更新。").assertExists()
        ui.onNodeWithText("查看").performClick()
        ui.onNodeWithText("换教室").assertExists()
        ui.onNodeWithText("主楼 B999", substring = true).assertExists()
        ui.onNodeWithText("知道了").performClick()
        until { source.stored?.changes?.single()?.seen == true }
        ui.onNodeWithText("课表有 1 处变动，已更新。").assertDoesNotExist()
    }

    private val mine get() = stores.saved.values.single()

    @Test fun personalCourseSurvivesResyncAndCanBeHiddenMovedAndUndone() {
        signIn()
        click("addEntry")
        ui.onNodeWithTag("entryName").performTextInput("测试选修")
        ui.onNodeWithTag("save").performClick()
        until { stores.saved.isNotEmpty() && mine.entries.size == 1 }
        click("refresh") // The header scrolls with the page.
        until { source.reads == 2 && !repo.state.value.busy }
        assertEquals("测试选修", mine.entries.single().name)

        // Move one session of the first class today by a long press in the week view.
        val today = LocalDate.now(beijing)
        ui.onNodeWithTag("tab1").performClick()
        ui.onNodeWithTag("cell${today.dayOfWeek.value}-5").performScrollTo().performTouchInput { longClick() }
        ui.onNodeWithText("调整本次上课").assertExists()
        repeat(4) { ui.onNodeWithContentDescription("开始节次 增加").performScrollTo().performClick() }
        ui.onNodeWithTag("save").performClick()
        until { mine.moves.size == 1 }
        // performScrollTo only moves the nearest scroller, which is the horizontal one here.
        ui.onRoot().performTouchInput { swipe(center, topCenter) }
        ui.onNodeWithTag("cell${today.dayOfWeek.value}-9").assertIsDisplayed().performClick()
        ui.onNodeWithText("撤销调课").performScrollTo().performClick()
        until { mine.moves.isEmpty() }
        ui.onRoot().performTouchInput { swipe(center, bottomCenter) }
        ui.onNodeWithTag("cell${today.dayOfWeek.value}-5").assertExists()

        ui.onNodeWithTag("cell${today.dayOfWeek.value}-5").performScrollTo().performClick()
        ui.onNodeWithTag("editCourse0").performScrollTo().performClick()
        ui.onNodeWithTag("note").performScrollTo().performTextInput("带电脑")
        ui.onNodeWithTag("hide").performScrollTo().performClick()
        ui.onNodeWithTag("save").performClick()
        until { mine.styles.size == 1 }
        ui.onNodeWithTag("cell${today.dayOfWeek.value}-5").assertDoesNotExist()
        ui.onNodeWithTag("tab4").performClick()
        click("pageADJUST")
        ui.onNodeWithText("恢复显示").performScrollTo().performClick()
        until { mine.styles.values.single().let { !it.hidden && it.note == "带电脑" } }
        assertEquals(source.stored?.table, repo.state.value.table)
    }

    @Test fun taskFlowSearchAndToolPages() {
        signIn()
        ui.onNodeWithTag("tab4").performClick()
        click("pageTASKS")
        click("addTask")
        ui.onNodeWithTag("taskTitle").performTextInput("实验报告")
        ui.onNodeWithTag("save").performClick()
        until { stores.saved.isNotEmpty() && mine.tasks.size == 1 }
        ui.onNodeWithContentDescription("完成 实验报告").performScrollTo().performClick()
        until { mine.tasks.single().done }

        ui.onNodeWithTag("tab0").performClick()
        click("search")
        ui.onNodeWithTag("searchField").performTextInput("数据结构")
        ui.onNodeWithTag("hitCOURSE0").assertExists()
        // The score is not part of a search result, so hiding grades still works.
        ui.onNodeWithText("92").assertDoesNotExist()
        ui.onNodeWithTag("searchField").performTextClearance()
        ui.onNodeWithTag("searchField").performTextInput("实验报告")
        click("hitTASK0")
        ui.onNodeWithTag("addTask").assertExists()

        for (page in io.github.chencu404.dongfang.ui.Page.entries) {
            ui.onNodeWithTag("tab4").performClick()
            click("page${page.name}")
            ui.onNodeWithTag("back").assertExists()
            ui.waitForIdle()
        }
        assertFalse(ui.onNodeWithTag("report").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.Text).toString().contains("1234"))
        ui.onNodeWithTag("tab4").performClick()
        click("pageEXPORT")
        until { ui.onAllNodes(hasContentDescription("课表 预览")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("shareIcs").performScrollTo().assertIsEnabled()
    }

    @Test fun customTimesHomeLayoutAndWeekendSetting() {
        signIn()
        ui.onNodeWithTag("tab4").performClick()
        click("pagePERIODS")
        ui.onNodeWithText("冬季").performScrollTo().performClick()
        ui.onNodeWithText("推迟 10 分").performScrollTo().performClick()
        until { vm.settings.value.winter.first().begin == "08:10" }
        ui.onNodeWithTag("showWeekend").performScrollTo().performClick()
        ui.onNodeWithTag("tab1").performClick()
        ui.onNodeWithText("08:10").assertExists()
        ui.onNodeWithText("周六").assertDoesNotExist()
        ui.onNodeWithTag("tab4").performClick()
        click("pageSTYLE")
        click("moduleTOMORROW")
        ui.onNodeWithTag("tab0").performClick()
        ui.onNodeWithTag("tomorrow").assertDoesNotExist()
        assertTrue(preferences!!.contains("TOMORROW"))
        assertFalse(preferences!!.contains("1234"))
    }

    @Test fun switchingAccountsHidesEditsButKeepsThemForTheirOwner() {
        signIn()
        vm.edit { it.copy(countdowns = listOf(Countdown("c", "我的倒计时", "2099-01-01"))) }
        until { stores.saved.isNotEmpty() }
        ui.onNodeWithTag("tab4").performClick()
        ui.onNodeWithText("更换教务账号").performScrollTo().performClick()
        ui.onNodeWithText("退出并更换").performClick()
        until { repo.state.value.masked == null }
        assertNull(source.stored)
        until { vm.personal.value.empty }
        assertEquals(1, mine.countdowns.size)
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("mock-only")
        ui.onNodeWithTag("password").performImeAction()
        until { vm.personal.value.countdowns.size == 1 }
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
