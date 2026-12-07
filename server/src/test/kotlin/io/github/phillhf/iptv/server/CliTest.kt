package io.github.phillhf.iptv.server

import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.platform.AppContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.StringReader
import java.nio.file.Files

/** Einrichtung im Terminal (Linux-Server: klartv-server einrichten), Antworten wie aus einer Pipe. */
class CliTest {
    private val dir: File = Files.createTempDirectory("klartv-cli").toFile()
    private val context = AppContext(dir).also { AppSettings.init(it) }

    private fun run(vararg args: String, answers: String = ""): Int =
        Cli.run(args.toList(), context, dir, BufferedReader(StringReader(answers)))

    @Test
    fun userIsSetWithRepeatedPassword() {
        // Erst zu kurz, dann ungleiche Wiederholung, dann richtig
        assertEquals(0, run("benutzer", answers = "chef\nkurz\nGeheim-123\nanders12\nGeheim-123\nGeheim-123\n"))
        val auth = Auth(context)
        assertTrue(auth.check("chef", "Geheim-123"))
        assertFalse(auth.check("chef", "anders12"))
    }

    @Test
    fun endOfInputIsAnErrorNotALoop() {
        assertEquals(1, run("benutzer", answers = "chef\nkurz\n"))
        assertFalse(Auth(context).isSetUp)
    }

    @Test
    fun portIsCheckedAndSaved() {
        assertEquals(1, run("port", "80"))
        assertEquals(1, run("port", "abc"))
        assertEquals(0, run("port", "8096"))
        assertEquals(8096, Config(File(dir, "server.properties")).port)
        // Ohne Zahl wird gefragt, leere Antwort behält den Wert
        assertEquals(0, run("port", answers = "\n"))
        assertEquals(8096, Config(File(dir, "server.properties")).port)
    }

    @Test
    fun unknownCommandFails() {
        assertEquals(1, run("gibtsnicht"))
    }

    @Test
    fun emptyProviderListAndStatus() {
        assertEquals(0, run("anbieter-liste"))
        assertEquals(0, run("status"))
        // Ungültige Art: kein Anbieter, Fehler
        assertEquals(1, run("anbieter", answers = "7\n"))
    }
}
