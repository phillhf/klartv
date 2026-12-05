package io.github.phillhf.iptv

import io.github.phillhf.iptv.platform.AppContext
import io.github.phillhf.iptv.platform.Prefs
import io.github.phillhf.iptv.platform.openPrefs
import io.github.phillhf.iptv.platform.prefsFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/** Einstellungen mit Zugangsdaten: unter Windows verschlüsselt, unter Linux nur für den eigenen Benutzer lesbar. */
class SecureFileTest {
    private val linux = System.getProperty("os.name").lowercase().contains("linux")

    @Test
    fun savesAndReadsBack() {
        val dir = Files.createTempDirectory("klartv").toFile()
        AppContext(dir).openPrefs("accounts").edit().putString("password", "geheim123").apply()
        // Neu eingelesen, wie nach einem Neustart
        assertEquals("geheim123", Prefs(prefsFile(dir, "accounts")).getString("password", null))
        val file = prefsFile(dir, "accounts")
        if (linux) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.toPath())))
        } else {
            assertFalse("Unter Windows nicht im Klartext", String(file.readBytes(), Charsets.ISO_8859_1).contains("geheim123"))
        }
    }

    @Test
    fun namesNeverBecomePaths() {
        val dir = Files.createTempDirectory("klartv").toFile()
        for (bad in listOf("library_../../x", "../x", "a/b", "a\\b", "", "library_x@..")) {
            assertTrue(bad, runCatching { prefsFile(dir, bad) }.isFailure)
        }
        prefsFile(dir, "library_1b2c3d4e-0000-4000-8000-123456789abc@ab12cd34")
    }
}
