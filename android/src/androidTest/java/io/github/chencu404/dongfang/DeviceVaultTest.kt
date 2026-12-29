package io.github.chencu404.dongfang

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chencu404.dongfang.data.*
import io.github.chencu404.dongfang.model.example
import io.github.chencu404.dongfang.portal.Session
import io.github.chencu404.dongfang.portal.SessionCookie
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceVaultTest {
    @Test fun encryptedSnapshotCanBeReopenedAndCleared() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "instrumentation-fixture"
        val vault = DeviceVault(context, name)
        val file = File(context.noBackupFilesDir, "$name-v1.bin")
        val record = Record("fixture-id-unique", Session(listOf(
            SessionCookie("TEST", "fixture-session-secret", "/", Long.MAX_VALUE)
        )), true, example(LocalDate.of(2026, 12, 23)))
        try {
            vault.write(record)
            val bytes = file.readBytes()
            for (value in listOf(record.student, "fixture-session-secret", "高等数学")) {
                assertFalse(bytes.toString(Charsets.UTF_8).contains(value))
            }
            val another = DeviceVault(context, name)
            val restored = checkNotNull(another.read())
            assertEquals(record.student, restored.student)
            assertEquals(record.table, restored.table)
            assertEquals("fixture-session-secret", restored.session?.cookies?.single()?.value)
            another.write(record)
            assertFalse(file.readBytes().contentEquals(bytes))
        } finally {
            vault.clear()
        }
        assertFalse(file.exists())
        assertNull(vault.read())
    }
}
