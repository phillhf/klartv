package io.github.phillhf.iptv.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Sicherung als Datei: kommt unverändert zurück, verrät nichts und nennt bei Fehlern den Grund. */
class BackupTest {
    private val data = """{"version":1,"device":"Handy","time":1770000000000,"prefs":{"accounts":"geheim-geheim-geheim"}}""".toByteArray()

    private fun problem(file: ByteArray, password: String): String =
        try {
            Backup.open(file, password)
            "geöffnet"
        } catch (e: IOException) {
            e.message.orEmpty()
        }

    @Test
    fun comesBackUnchanged() {
        val file = Backup.seal(data, "richtig langes Passwort ä")
        assertTrue(Backup.isBackup(file))
        assertFalse("Zugangsdaten stehen lesbar in der Datei", String(file, Charsets.ISO_8859_1).contains("geheim"))
        val back = Backup.open(file, "richtig langes Passwort ä")
        assertEquals("Handy", back.device)
        assertEquals(1770000000000, back.time)
        assertArrayEquals(data, back.data)
    }

    @Test
    fun wrongPasswordAndDamageAreReported() {
        val file = Backup.seal(data, "passwort1")
        val expected = "Das Passwort passt nicht, oder die Datei ist beschädigt."
        assertEquals(expected, problem(file, "passwort2"))
        assertEquals(expected, problem(file.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() }, "passwort1"))
        assertEquals(expected, problem(file.copyOf(file.size - 40), "passwort1"))
        assertEquals("Das ist keine Sicherung von Klar TV.", problem("irgendwas".toByteArray(), "passwort1"))
        assertEquals("Das ist keine Sicherung von Klar TV.", problem(ByteArray(0), "passwort1"))
    }

    @Test
    fun everyFileLooksDifferent() = assertFalse(Backup.seal(data, "passwort1").contentEquals(Backup.seal(data, "passwort1")))
}
