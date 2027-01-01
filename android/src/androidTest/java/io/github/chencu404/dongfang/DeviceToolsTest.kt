package io.github.chencu404.dongfang

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.*
import io.github.chencu404.dongfang.tools.*
import io.github.chencu404.dongfang.widget.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.of(2026, 10, 20)
    private val table = example(today)

    @Test fun qrCodeCarriesATimetable() {
        val code = ShareCode.encode("小明", table, ShareOptions(teachers = true))
        val image = checkNotNull(Qr.encode(code))
        val read = checkNotNull(ShareCode.decode(checkNotNull(Qr.decode(image))))
        assertEquals("小明", read.name)
        assertEquals(table.courses.toSet(), read.table.courses.toSet())
        assertNull(Qr.decode(Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888)))
        assertNull(Qr.encode("x".repeat(5000)))
    }

    @Test fun personalFilesAreEncryptedPerAccountAndRemovedTogether() {
        val stores = DevicePersonalStores(context)
        val name = ownerKey("instrumentation-only")
        val store = stores.open(name)
        try {
            store.write(Personal(countdowns = listOf(Countdown("c", "只在本机的内容", "2027-01-01"))))
            val file = context.noBackupFilesDir.listFiles()!!.single { it.name.contains(name) }
            assertFalse(file.readText().contains("只在本机的内容"))
            assertEquals("只在本机的内容", stores.open(name).read()!!.countdowns.single().title)
        } finally {
            store.clear()
        }
        assertTrue(context.noBackupFilesDir.list()!!.none { it.contains(name) })
    }

    @Test fun picturesAreDrawnForEveryStyle() {
        val exams = listOf(Exam("高等数学", "$today 08:30–10:30", "主楼", "18")).sittings()
        for (dark in listOf(false, true)) for (weekend in listOf(false, true)) {
            val image = Render.week(table, 6, exams, Personal(), ImageOptions(dark = dark, weekend = weekend, teacher = true), 540, 780)
            assertTrue((0 until 540 step 9).map { image.getPixel(it, 200) }.distinct().size > 2)
        }
        for (dark in listOf(false, true)) {
            val wallpaper = Render.wallpaper(context.resources, table, 6, exams, Personal(), ImageOptions(dark = dark), 720, 1600)
            assertEquals(1600, wallpaper.height)
            // The campus stands below the table, in many more colours than sky and snow have.
            assertTrue((0 until 720 step 3).map { wallpaper.getPixel(it, 1510) }.distinct().size > 60)
        }
        Render.review(table, table.stats(Personal(), today.atTime(12, 0)), 3, false, ImageOptions())
    }

    @Test fun widgetsShowPlansWithoutSeatsAndCopeWithNoData() {
        val exams = listOf(Exam("高等数学", "$today 15:30–17:30", "主楼 A302", "座位机密18")).sittings()
        val data = WidgetData(table, exams, Personal(tasks = listOf(Task("t", "交作业", due = "$today"))), Settings(),
            null, today.atTime(7, 30).atZone(beijing).toInstant().toEpochMilli(), today.atTime(9, 45))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            fun text(kind: WidgetKind, value: WidgetData): String {
                val out = StringBuilder()
                fun walk(view: View) {
                    if (view is TextView && view.visibility == View.VISIBLE) out.append(view.text).append('\n')
                    if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
                }
                walk(Widgets.views(context, kind, value).apply(context, FrameLayout(context)))
                return out.toString()
            }
            val all = WidgetKind.entries.associateWith { text(it, data) }
            assertTrue(all.values.none { it.contains("机密") })
            assertTrue(all.getValue(WidgetKind.TODAY), all.getValue(WidgetKind.TODAY).contains("考试 高等数学"))
            assertFalse(all.getValue(WidgetKind.TODAY).contains("08:00"))
            assertTrue(all.getValue(WidgetKind.NEXT), all.getValue(WidgetKind.NEXT).contains("后开始"))
            assertTrue(all.getValue(WidgetKind.CAMPUS), all.getValue(WidgetKind.CAMPUS).contains("交作业"))
            for (kind in WidgetKind.entries) {
                assertTrue(text(kind, data.copy(table = null, exams = emptyList(), message = "登录后显示课表")).contains("登录后显示课表"))
            }
        }
    }

    @Test fun unusedAttachmentsNeverIncludeFilesOfAnotherAccount() {
        val stores = DevicePersonalStores(context)
        val first = ownerKey("attachment-first")
        val second = ownerKey("attachment-second")
        val dir = attachmentDir(context).apply { mkdirs() }
        val files = listOf("used-test", "unused-test").map { java.io.File(dir, it).apply { writeText("x") } }
        val mine = Personal(tasks = listOf(Task("t", "作业", files = listOf(Attachment("used-test", "a", "text/plain")))))
        try {
            stores.open(first).write(mine)
            fun names(personal: Personal, owner: String?) = Files.orphans(context, personal, owner).map { it.name }
            assertEquals(listOf("unused-test"), names(mine, first))
            // The second account has no file of its own yet, but the first one still needs its attachment.
            assertTrue(names(Personal(), second).isEmpty())
            assertTrue(names(Personal(), null).isEmpty())
        } finally {
            stores.open(first).clear()
            files.forEach { it.delete() }
        }
    }

    @Test fun sharedCopiesStayInTheirFolder() {
        val file = Files.prepare(context, "../../奇怪:名字?.txt") { it.writeText("x") }
        assertEquals("share", file.parentFile!!.name)
        assertFalse(file.name.contains("/"))
        file.delete()
    }

    @Test fun onlyTheElectricitySiteMayBeReadWithoutEncryption() {
        val policy = android.security.NetworkSecurityPolicy.getInstance()
        assertTrue(policy.isCleartextTrafficPermitted("dfxydk.hrbydzn.cn"))
        for (host in listOf("jw.hljeu.edu.cn", "hrbydzn.cn", "a.dfxydk.hrbydzn.cn", "api.github.com", "jf.dfxy.net"))
            assertFalse(host, policy.isCleartextTrafficPermitted(host))
    }
}
