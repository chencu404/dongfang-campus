package io.github.chencu404.dongfang

import io.github.chencu404.dongfang.ui.paragraphs
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class LicenseTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle").exists() }
    private fun read(path: String) = File(root, path).readText().replace("\r\n", "\n")

    @Test fun appShowsTheLicenseOfTheRepository() {
        assertEquals(read("LICENSE"), read("android/res/raw/license_gpl.txt"))
        val text = paragraphs(read("LICENSE"))
        assertEquals("GNU GENERAL PUBLIC LICENSE Version 3, 29 June 2007", text.first())
        assertTrue(text.any { it.startsWith("15. Disclaimer of Warranty.") })
        assertTrue(text.none { '\n' in it || it.isBlank() })
    }

    /** A new library has to be named in NOTICE.md and on the page before it can be shipped. */
    @Test fun everyLibraryIsNamed() {
        val known = setOf("androidx.compose", "androidx.activity", "androidx.lifecycle", "androidx.compose.ui", "androidx.compose.foundation",
            "androidx.compose.material3", "androidx.compose.material", "androidx.work", "org.jetbrains.kotlinx", "com.squareup.okhttp3",
            "org.jsoup", "com.google.zxing")
        val used = Regex("""^\s*implementation '([^:']+):""", RegexOption.MULTILINE).findAll(read("android/build.gradle")).map { it.groupValues[1] }.toSet()
        assertTrue(used.isNotEmpty())
        assertEquals(emptySet<String>(), used - known)
    }
}
