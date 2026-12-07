package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AppLogTest {
    @Test
    fun zugangsdatenWerdenUnkenntlich() {
        assertEquals(
            "http://host:8080/player_api.php?username=***&password=***&action=get_vod_streams",
            AppLog.clean("http://host:8080/player_api.php?username=max&password=geheim1&action=get_vod_streams"),
        )
        assertEquals("http://host/movie/***/***/123.mkv", AppLog.clean("http://host/movie/max/geheim1/123.mkv"))
        // So schreibt VLC die Adresse als Windows-Pfad
        assertEquals("""file='\\host:8080\movie\***\***\123.mkv'""", AppLog.clean("""file='\\host:8080\movie\max\geheim1\123.mkv'"""))
        assertEquals("http://***:***@host/list.m3u", AppLog.clean("http://max:geheim1@host/list.m3u"))
    }

    @Test
    fun protokollLesenLeerenUndWeiterschreiben() {
        val dir = Files.createTempDirectory("klartv-log").toFile()
        AppLog.start(java.io.File(dir, "protokoll.txt"), "Test")
        AppLog.info("Abspielen http://host/live/max/geheim1/1.ts")
        val lines = AppLog.lines()
        assertTrue(lines.first().contains("---- Start: Test"))
        assertTrue(lines.last().endsWith("Abspielen http://host/live/***/***/1.ts"))
        assertFalse(lines.any { it.contains("geheim1") })

        AppLog.clear()
        assertEquals(1, AppLog.lines().size)

        // Läuft die Datei voll, schreibt das Protokoll weiter und behält die alten Einträge daneben
        val long = "x".repeat(2000)
        repeat(600) { AppLog.info("Zeile $it $long") }
        AppLog.info("Letzte Zeile")
        assertTrue(AppLog.lines().last().endsWith("Letzte Zeile"))
        assertTrue(java.io.File(dir, "protokoll-alt.txt").exists())
        assertTrue(java.io.File(dir, "protokoll.txt").length() < 2 * 512 * 1024L)
    }
}
