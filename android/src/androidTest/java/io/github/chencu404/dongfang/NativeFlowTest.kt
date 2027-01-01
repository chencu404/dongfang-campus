package io.github.chencu404.dongfang

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.portal.*
import io.github.chencu404.dongfang.tools.Backup
import io.github.chencu404.dongfang.tools.PowerSource
import io.github.chencu404.dongfang.tools.UpdateSource
import io.github.chencu404.dongfang.tools.WeatherSource
import io.github.chencu404.dongfang.ui.DongfangTheme
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
    override var challenge: ByteArray? = null
    @Volatile var password = "mock-only"
    @Volatile var wantsCode = false
    override suspend fun login(student: String, password: CharArray, captcha: String): Session {
        if (wantsCode && captcha.isBlank()) {
            challenge = byteArrayOf(0)
            reject(Problem.CAPTCHA)
        }
        signIns++
        expired = false
        challenge = null
        if (student != "fixture1234" || !password.contentEquals(this.password.toCharArray())) reject(Problem.LOGIN)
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
    override fun abandon() { challenge = null }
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
    private val keeper = object : Store<SavedLogin> {
        @Volatile var value: SavedLogin? = null
        override fun read() = value
        override fun write(value: SavedLogin) { this.value = value }
        override fun clear() { value = null }
    }
    private val repo = CampusRepository(source, source, saved = keeper)
    private lateinit var vm: CampusViewModel
    private val stores = FixtureStores()
    private var preferences: String? = null
    /** What GitHub answers. Without it the request fails before anything leaves the device. */
    @Volatile private var published: String? = null
    /** Where the release page leads while the interface refuses to answer. */
    @Volatile private var moved: String? = null
    private val updates = UpdateSource({ null }, {}, "1.1.0", client = OkHttpClient.Builder().addInterceptor { chain ->
        val target = moved
        if (target != null && chain.request().url.host == "github.com") return@addInterceptor Response.Builder().request(chain.request())
            .protocol(Protocol.HTTP_1_1).code(302).message("Found").header("Location", target).body("".toResponseBody()).build()
        val body = published ?: throw IOException("offline test")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody()).build()
    }.build())

    private val meters = object : Store<Power> {
        @Volatile var value: Power? = null
        override fun read() = value
        override fun write(value: Power) { this.value = value }
        override fun clear() { value = null }
    }
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    /** Invented answers of the electricity site. Nothing leaves the device. */
    @Volatile private var left: String? = "8.5"
    private val power = PowerSource(meters, client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        asked += url.encodedPath.substringAfterLast('/') + (url.queryParameter("rId")?.let { ":$it" } ?: "")
        val amount = left ?: throw IOException("offline test")
        val body = when (url.pathSegments.last()) {
            "campus.htm" -> """{"data":{"regions":[{"buildings":[{"buildingName":"示例二公寓","rooms":[{"roomName":"2-305","rId":7},{"roomName":"2-306","rId":8}]},
                {"buildingName":"示例一公寓","rooms":[{"roomName":"1-1001","rId":9}]}]}]}}"""
            "dormInf.htm" -> """{"status":"正常","currAmt":{"history":{"monthAmt":90},"monthAmt":5,"totalAmt":900,"surplusMny":4.4,"lastSurplusAmt":$amount}}"""
            "history.htm" -> """{"data":[{"balanceMonth":"2026-11","monthAmt":80.5},{"balanceMonth":"2026-12","monthAmt":90}]}"""
            else -> """{"data":[{"payTime":"2026-12-20 10:00:00","money":50,"payMode":"线上"}]}"""
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
    }.build())

    @After fun restoreSchoolTimes() { Periods.custom = null }

    @Before fun open() {
        runBlocking { repo.initialize() }
        vm = CampusViewModel(ApplicationProvider.getApplicationContext<Application>(), repo,
            PersonalRepository(stores), SettingsRepository({ preferences }, { preferences = it }),
            WeatherSource({ null }, {}), updates, power)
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
    /** Scrolls first when the node is part of something that scrolls. Bars and titles are not. */
    private fun click(tag: String) {
        clearMessage()
        val moving = hasTestTag(tag) and hasAnyAncestor(hasScrollAction())
        if (ui.onAllNodes(moving).fetchSemanticsNodes().isNotEmpty()) ui.onNodeWithTag(tag).performScrollTo()
        ui.onNodeWithTag(tag).performClick()
    }
    /** Leaves any page above the tabs and opens a tab at its beginning. */
    private fun tab(index: Int) {
        while (ui.onAllNodesWithTag("back").fetchSemanticsNodes().isNotEmpty()) ui.onNodeWithTag("back").performClick()
        repeat(2) { ui.onNodeWithTag("tab$index").performClick() }
        ui.waitForIdle()
    }
    private fun close() = ui.onNodeWithContentDescription("关闭").performClick()
    private fun press(text: String) {
        clearMessage()
        ui.onNodeWithText(text).performScrollTo().performClick()
    }
    /** A message covers the lowest rows for a few seconds, so it is closed before anything there is tapped. */
    private fun clearMessage() {
        ui.waitForIdle()
        val shown = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss) and hasAnyAncestor(hasTestTag("messages")))
        repeat(shown.fetchSemanticsNodes().size) { shown[it].performSemanticsAction(SemanticsActions.Dismiss) }
        ui.waitForIdle()
    }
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
        ui.onNodeWithText("示例课表，仅供体验").assertIsDisplayed()
        ui.onNodeWithTag("tab1").performClick()
        ui.onNodeWithText("第 6 周").assertIsDisplayed()
        ui.onNodeWithTag("weekPager").performTouchInput { swipeLeft() }
        ui.onNodeWithText("第 7 周").assertIsDisplayed()
        click("thisWeek")
        ui.onNodeWithText("第 6 周").assertIsDisplayed()
        click("weekTitle")
        click("pick12")
        ui.onNodeWithText("第 12 周").assertIsDisplayed()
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
        clearMessage()
        click("accountSync")
        until { !repo.state.value.periodic }
        press("立即同步")
        until { source.reads == 2 && !repo.state.value.busy }
        ui.onNodeWithText("退出并清除本机数据").performScrollTo().assertIsDisplayed().assertIsEnabled()
        press("退出并清除本机数据")
        ui.onNodeWithText("确认清除").performClick()
        until { repo.state.value.masked == null }
        ui.onNodeWithTag("student").assertExists()
        assertNull(source.stored)
        assertFalse(repo.state.value.periodic)
    }

    @Test fun sessionExpiryKeepsScheduleAndDoesNotReplayLogin() {
        signIn()
        source.expired = true
        click("refresh")
        until { !repo.state.value.connected && !repo.state.value.busy }
        tab(0)
        ui.onNodeWithText(Problem.EXPIRED.message).assertExists()
        ui.onNodeWithText("今日安排").assertExists()
        ui.onNodeWithText("重新登录").performClick()
        ui.onNodeWithTag("student").assertExists()
        ui.onNodeWithContentDescription("返回课表").performClick()
        ui.onNodeWithTag("tab1").performClick()
        ui.onNodeWithText("第 6 周").assertExists()
        assertNull(source.stored?.session)
        assertEquals(1, source.signIns)
        assertEquals(2, source.reads)
    }

    @Test fun stayingSignedInRenewsQuietlyAndAsksOnlyForTheCode() {
        click("keep")
        signIn()
        assertEquals("mock-only", keeper.value?.password)
        source.expired = true
        click("refresh")
        until { source.signIns == 2 && !repo.state.value.busy }
        ui.onNodeWithText("重新登录").assertDoesNotExist()
        assertNull(repo.state.value.issue)
        // The school now wants a code: the page shows neither field again.
        source.expired = true
        source.wantsCode = true
        click("refresh")
        until { !repo.state.value.connected && !repo.state.value.busy }
        tab(0)
        ui.onNodeWithText("教务要求填写验证码，请继续登录。").assertExists()
        ui.onNodeWithText("重新登录").performClick()
        until { vm.challenge != null && !vm.sending }
        ui.onNodeWithTag("password").assertDoesNotExist()
        ui.onNodeWithTag("captcha").performTextInput("ab12")
        click("submit")
        until { repo.state.value.connected && !vm.sending }
        ui.onNodeWithText("今日安排").assertExists()
        assertEquals(3, source.signIns)
    }

    @Test fun changedPasswordIsDeletedAndStayingSignedInCanBeTurnedOnLater() {
        signIn()
        assertNull(keeper.value)
        tab(4)
        click("accountKeep")
        ui.onNodeWithTag("keep").assertIsOn()
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("mock-only")
        click("submit")
        until { repo.state.value.kept && !vm.sending }
        source.password = "changed"
        source.expired = true
        tab(4)
        press("立即同步")
        until { !repo.state.value.kept && !repo.state.value.busy }
        assertNull(keeper.value)
        assertEquals(3, source.signIns)
        tab(0)
        ui.onNodeWithText(Problem.SAVED_LOGIN.message).assertExists()
        ui.onNodeWithText("重新登录").performClick()
        ui.onNodeWithTag("password").assertExists()
        ui.onNodeWithTag("keep").assertIsOn()
        assertEquals(3, source.signIns)
    }

    @Test fun newVersionIsOfferedOnceAndStaysAvailableInSettings() {
        signIn()
        // A silent check that fails says nothing. One that was asked for does.
        ui.runOnUiThread { vm.checkUpdate(force = false) }
        until { !vm.checkingUpdate }
        assertFalse(vm.updateFailed)
        tab(4)
        click("checkUpdate")
        until { vm.updateFailed }
        ui.onNodeWithText("暂时连不上 GitHub，请换个网络或稍后再试。").assertExists()
        moved = "https://github.com/chencu404/dongfang-campus/releases/tag/v8.0.0"
        ui.onNodeWithText("重试").performClick()
        until { vm.updates.state.value.news != null }
        ui.onNodeWithText("新版本 8.0.0").assertExists()
        ui.onNodeWithText("这次没有读到更新内容，可以在下载页查看。").assertExists()
        ui.onNodeWithText("打开下载页").assertExists()
        published = """{"tag_name":"v9.0.0","body":"- 虚构的新功能","assets":[]}"""
        ui.runOnUiThread { vm.checkUpdate(force = true) }
        until { vm.updates.state.value.news?.version == "9.0.0" }
        close()
        tab(0)
        ui.onNodeWithText("新版本 9.0.0 可以下载了。").assertExists()
        ui.onNodeWithText("查看").performClick()
        ui.onNodeWithText("虚构的新功能").assertExists()
        ui.onNodeWithTag("download").assertExists()
        ui.onNodeWithTag("skip").performClick()
        until { ui.onAllNodesWithText("新版本 9.0.0 可以下载了。").fetchSemanticsNodes().isEmpty() }
        tab(4)
        click("checkUpdate")
        ui.onNodeWithTag("download").assertExists()
        ui.onNodeWithTag("skip").assertDoesNotExist()
        ui.onNodeWithTag("autoUpdate").performScrollTo().performClick()
        until { !vm.settings.value.updates }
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
        close()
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
        ui.onNode(hasText("18") and hasAnyAncestor(hasTestTag("examDetails"))).assertExists()
        close()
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
        ui.onNode(hasText("座位 31") and hasAnyAncestor(hasTestTag("plan1")), useUnmergedTree = true)
            .assertExists()
        ui.onAllNodesWithText("测试考试丙").assertCountEquals(0)
        click("plan1")
        ui.onNodeWithText("座位号").assertExists()
        close()

        ui.onNodeWithTag("tab1").performClick()
        val cell = "weekExam${today.dayOfWeek.value}"
        ui.onNode(hasTestTag(cell) and hasText("2 场")).assertExists()
        click(cell)
        ui.onNodeWithText("当天有 2 场考试").assertExists()
        ui.onNodeWithText("测试考试乙").assertExists()
        close()

        click("weekTitle")
        click("pick${table.weeks + 2}")
        ui.onNodeWithText("教学周已结束").assertExists()
        ui.onNodeWithTag("weekPager").performTouchInput { swipeLeft() }
        ui.onNodeWithText("教学周已结束").assertExists()
        ui.onNode(hasTestTag("weekExam3") and hasText("测试考试丁")).assertExists()
        ui.onNodeWithTag("tab3").performClick()
        ui.onNodeWithText("测试考试丙").assertExists()
    }

    @Test fun reducedTimetableIsReviewedBeforeReplacing() {
        signIn()
        val full = checkNotNull(repo.state.value.table)
        source.edit = { it.take(2) }
        click("refresh")
        until { repo.state.value.pending != null && !repo.state.value.busy }
        tab(0)
        assertEquals(full, repo.state.value.table)
        ui.onNodeWithText("核对").performClick()
        ui.onNodeWithText("核对课表变动").assertExists()
        ui.onAllNodesWithText("移除").onFirst().assertExists()
        ui.onNodeWithText("保留旧课表").performClick()
        until { repo.state.value.pending?.declined == true }
        ui.onNodeWithText("核对").assertDoesNotExist()
        assertEquals(full, source.stored?.table)

        ui.onNodeWithTag("tab4").performClick()
        press("核对未采用的新课表")
        ui.onNodeWithText("使用新课表").performClick()
        until { repo.state.value.pending == null }
        assertEquals(2, source.stored?.table?.courses?.size)
        ui.onNodeWithText("核对未采用的新课表").assertDoesNotExist()
        ui.onNodeWithText("查看课表变动记录").performScrollTo().assertExists()
    }

    @Test fun roomChangeIsAppliedAndAnnouncedOnce() {
        signIn()
        val first = checkNotNull(repo.state.value.table).courses.first()
        source.edit = { it.map { c -> if (c == first) c.copy(room = "主楼 B999") else c } }
        click("refresh")
        until { source.reads == 2 && !repo.state.value.busy }
        tab(0)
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
        click("refresh")
        until { source.reads == 2 && !repo.state.value.busy }
        assertEquals("测试选修", mine.entries.single().name)

        // Move one session of the first class today by a long press in the week view.
        val today = LocalDate.now(beijing)
        ui.onNodeWithTag("tab1").performClick()
        clearMessage()
        ui.onNodeWithTag("cell${today.dayOfWeek.value}-5").performScrollTo().performTouchInput { longClick() }
        ui.onNodeWithText("调整本次上课").assertExists()
        click("period9")
        ui.onNodeWithTag("save").performClick()
        until { mine.moves.size == 1 }
        click("cell${today.dayOfWeek.value}-9")
        press("撤销调课")
        until { mine.moves.isEmpty() }

        click("cell${today.dayOfWeek.value}-5")
        click("editCourse0")
        ui.onNodeWithTag("note").performScrollTo().performTextInput("带电脑")
        click("hide")
        ui.onNodeWithTag("save").performClick()
        until { mine.styles.size == 1 }
        ui.onNodeWithTag("cell${today.dayOfWeek.value}-5").assertDoesNotExist()
        tab(4)
        click("pageADJUST")
        press("恢复显示")
        until { mine.styles.values.single().let { !it.hidden && it.note == "带电脑" } }
        assertEquals(source.stored?.table, repo.state.value.table)
    }

    @Test fun freeCellBecomesACourseAndEveryRemovalCanBeUndone() {
        signIn()
        val day = LocalDate.now(beijing).dayOfWeek.value
        tab(1)
        // Every day of the example ends with the sixth period, so the cell below it is free.
        clearMessage()
        ui.onNodeWithTag("cell$day-5").performScrollTo().performTouchInput { click(bottomCenter + Offset(0f, height * .2f)) }
        click("ghost")
        ui.onNodeWithTag("entryName").performTextInput("晚自习")
        ui.onNodeWithTag("save").performClick()
        until { stores.saved.isNotEmpty() && mine.entries.size == 1 }
        val course = checkNotNull(mine.entries.single().course)
        assertEquals(listOf(day, 7, 8), listOf(course.day, course.first, course.last))
        click("cell$day-7")
        click("editCourse0")
        click("delete")
        until { mine.entries.isEmpty() }
        ui.onNodeWithTag("cell$day-7").assertDoesNotExist()
        ui.onNodeWithText("撤销").performClick()
        until { mine.entries.size == 1 }
        ui.onNodeWithTag("cell$day-7").assertExists()

        vm.edit { it.with(Task("t", "交实验报告")) }
        tab(4)
        click("pageTASKS")
        ui.onNodeWithText("交实验报告").performTouchInput { swipeLeft() }
        until { mine.tasks.isEmpty() }
        ui.onNodeWithText("撤销").performClick()
        until { mine.tasks.size == 1 }
        ui.onNodeWithText("交实验报告").assertExists()
    }

    @Test fun unsavedFormAsksBeforeClosing() {
        signIn()
        tab(0)
        click("add")
        click("newTask")
        ui.onNodeWithTag("taskTitle").performTextInput("写到一半")
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithText("继续编辑").performClick()
        ui.onNodeWithTag("taskTitle").assertExists()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithText("放弃").performClick()
        ui.onNodeWithTag("taskTitle").assertDoesNotExist()
        assertTrue(stores.saved.values.all { it.tasks.isEmpty() })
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

        tab(0)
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
            tab(4)
            click("page${page.name}")
            ui.onNodeWithTag("back").assertExists()
            ui.waitForIdle()
        }
        tab(4)
        click("pageDIAGNOSTICS")
        assertFalse(ui.onNodeWithTag("report").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.Text).toString().contains("1234"))
        tab(4)
        click("pageEXPORT")
        until { ui.onAllNodes(hasContentDescription("课表 预览")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("shareIcs").performScrollTo().assertIsEnabled()
    }

    @Test fun customTimesHomeLayoutAndWeekendSetting() {
        signIn()
        ui.onNodeWithTag("tab4").performClick()
        click("pagePERIODS")
        press("冬季")
        press("推迟 10 分")
        until { vm.settings.value.winter.first().begin == "08:10" }
        click("showWeekend")
        tab(1)
        ui.onNodeWithText("08:10").assertExists()
        ui.onNodeWithText("周六").assertDoesNotExist()
        tab(4)
        click("pageSTYLE")
        click("moduleTOMORROW")
        tab(0)
        ui.onNodeWithTag("tomorrow").assertDoesNotExist()
        assertTrue(preferences!!.contains("TOMORROW"))
        assertFalse(preferences!!.contains("1234"))
    }

    @Test fun everyDragMovesAHomeModuleWithTheFinger() {
        click("preview")
        tab(4)
        click("pageSTYLE")
        ui.onNodeWithTag("moduleTASKS").performScrollTo()
        fun top(name: String) = ui.onNodeWithTag("module$name").fetchSemanticsNode().boundsInRoot.top
        val first = top("CALENDAR")
        val row = top("BRIEF") - first
        for ((turn, passed) in listOf("BRIEF", "AGENDA").withIndex()) {
            val handle = ui.onNodeWithTag("dragCALENDAR")
            handle.performTouchInput {
                down(center)
                repeat(8) { moveBy(Offset(0f, (row + viewConfiguration.touchSlop) / 8)) }
            }
            // The other row makes room while the finger is still down, not only once it is lifted.
            assertEquals(first + turn * row, top(passed), 1f)
            handle.performTouchInput { up() }
            ui.waitForIdle()
        }
        assertEquals(listOf(Module.HERO, Module.BRIEF, Module.AGENDA, Module.CALENDAR), vm.settings.value.order.take(4))
    }

    @Test fun filterOfAVanishedCourseDoesNotHideOtherTasks() {
        signIn()
        vm.edit { it.with(Task("a", "交习题册", course = "高等数学")).with(Task("b", "还图书馆的书")) }
        tab(4)
        click("pageTASKS")
        ui.onNode(hasText("高等数学") and isSelectable()).performClick()
        ui.onNodeWithText("还图书馆的书").assertDoesNotExist()
        ui.onNodeWithText("交习题册").performTouchInput { swipeLeft() }
        until { mine.tasks.size == 1 }
        ui.onNodeWithText("还图书馆的书").assertExists()
    }

    @Test fun undoneRestoreTakesBackSettingsAndContent() {
        signIn()
        tab(4)
        val before = vm.settings.value
        vm.restore(Backup(settings = before.copy(accent = Accent.PINE), personal = Personal(tasks = listOf(Task("t", "备份里的待办")))))
        until { stores.saved.isNotEmpty() && mine.tasks.size == 1 }
        assertEquals(Accent.PINE, vm.settings.value.accent)
        ui.onNodeWithText("撤销").performClick()
        until { mine.tasks.isEmpty() }
        assertEquals(before, vm.settings.value)
    }

    @Test fun switchingAccountsHidesEditsButKeepsThemForTheirOwner() {
        signIn()
        vm.edit { it.copy(countdowns = listOf(Countdown("c", "我的倒计时", "2099-01-01"))) }
        until { stores.saved.isNotEmpty() }
        ui.onNodeWithTag("tab4").performClick()
        press("更换教务账号")
        ui.onNodeWithText("退出并更换").performClick()
        until { repo.state.value.masked == null }
        assertNull(source.stored)
        until { vm.personal.value.empty }
        assertEquals(1, mine.countdowns.size)
        until { ui.onAllNodesWithTag("student").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("mock-only")
        ui.onNodeWithTag("password").performImeAction()
        until { vm.personal.value.countdowns.size == 1 }
    }

    @Test fun explicitButtonSubmitsExactlyOnce() {
        ui.onNodeWithTag("student").performTextInput("fixture1234")
        ui.onNodeWithTag("password").performTextInput("mock-only")
        ui.onNodeWithTag("submit").performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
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

    @Test fun dormPowerIsReadOnlyAfterChoosingARoomAndLeavesWithTheAccount() {
        signIn()
        ui.onNodeWithTag("powerCard").assertDoesNotExist()
        vm.refreshPower(force = true)
        ui.waitForIdle()
        assertTrue(asked.isEmpty())
        tab(4)
        click("pagePOWER")
        press("选择宿舍")
        until { ui.onAllNodesWithText("示例二公寓").fetchSemanticsNodes().isNotEmpty() }
        press("示例二公寓")
        press("3 层")
        press("2-306")
        until { power.state.value.months.isNotEmpty() && !vm.readingPower }
        ui.onNodeWithTag("powerLeft").assertTextEquals("8.5")
        ui.onNodeWithTag("powerMonth").assertTextEquals("2026年12月 90 度")
        ui.onNodeWithContentDescription("2026年11月 80.5 度").performScrollTo().performClick()
        ui.onNodeWithTag("powerMonth").assertTextEquals("2026年11月 80.5 度")
        ui.onNodeWithText("50 元").assertExists()
        assertEquals(listOf("campus.htm", "dormInf.htm:8", "history.htm:8", "payList.htm:8"), asked.toList())
        tab(0)
        ui.onNodeWithText("宿舍电量只剩 8.5 度，记得充值").assertExists()
        click("powerCard")
        press("关闭")
        until { power.state.value.alarm == 0 }
        left = null
        ui.onNodeWithTag("powerRefresh").performClick()
        until { power.state.value.failed && !vm.readingPower }
        ui.onNodeWithText("暂时连不上用电查询网站，显示上次记录。").assertExists()
        ui.onNodeWithTag("powerLeft").assertTextEquals("8.5")
        tab(0)
        ui.onNodeWithText("宿舍电量只剩 8.5 度，记得充值").assertDoesNotExist()
        vm.logout(keepEdits = true)
        until { repo.state.value.table == null }
        until { meters.value == null && power.state.value.room == null }
    }

    @Test fun dormPowerInTheSampleIsInventedAndOffline() {
        vm.cancelLogin(preview = true)
        ui.waitForIdle()
        click("powerCard")
        ui.onNodeWithTag("powerLeft").assertTextEquals("46.8")
        ui.onNodeWithTag("dormChange").assertDoesNotExist()
        ui.onNodeWithTag("powerRefresh").assertDoesNotExist()
        assertTrue(asked.isEmpty())
        assertNull(meters.value)
    }

    @Test fun licensesCanBeReadInTheApp() {
        vm.cancelLogin(preview = true)
        ui.waitForIdle()
        tab(4)
        click("pageLICENSES")
        click("licenseGPL")
        ui.onNodeWithText("GNU GENERAL PUBLIC LICENSE Version 3, 29 June 2007").assertExists()
        ui.onNodeWithTag("licenseText").performScrollToNode(hasText("15. Disclaimer of Warranty.", substring = true))
        ui.onNodeWithTag("back").performClick()
        click("licensejsoup")
        ui.onNodeWithText("Copyright (c) 2009-2025 Jonathan Hedley <https://jsoup.org/>").assertExists()
        ui.onNodeWithTag("back").performClick()
        ui.onNodeWithText("使用的开源组件").assertExists()
    }
}
