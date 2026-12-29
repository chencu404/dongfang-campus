package io.github.chencu404.dongfang

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chencu404.dongfang.model.CampusException
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.portal.SchoolPortal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

// Explicit opt-in. GET public login materials only. Never submit a form or access a student record.
@RunWith(AndroidJUnit4::class)
class PublicLoginTest {
    @Test fun schoolFormAndKeyAreCompatible() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("campusProbe") == "true")
        val portal = SchoolPortal()
        try {
            runBlocking { portal.checkPublicForm() }
        } catch (e: CampusException) {
            if (e.problem != Problem.CAPTCHA) throw e
            assertTrue(portal.challenge?.isNotEmpty() == true)
        } finally {
            portal.abandon()
        }
    }
}
