package io.github.phillhf.iptv

import com.sun.net.httpserver.HttpServer
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.player.VlcPlayer
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress

/**
 * Film mit Untertitelspur, Untertitel aus: VLC meldet die Spur, die App schaltet sie ab. Das lief einmal direkt in VLCs
 * Meldung und blockierte VLC für immer (MKV-Filme vom Anbieter hingen unter Windows). Testdatei: Testbild, Sinustöne,
 * zwei Tonspuren (deutsch, englisch), eine Untertitelspur.
 */
class SubtitleTrackTest {
    @Test
    fun mkvWithSubtitlesPlays() {
        val film = javaClass.getResourceAsStream("/untertitel.mkv")!!.use { it.readBytes() }
        val log = File.createTempFile("protokoll", ".txt").apply { delete() }
        AppLog.start(log, "Untertitel")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 5)
        server.createContext("/") { ex ->
            try {
                val range = ex.requestHeaders.getFirst("Range")
                val from = range?.let { Regex("bytes=(\\d+)-").find(it)?.groupValues?.get(1)?.toInt() } ?: 0
                ex.responseHeaders["Content-Type"] = "video/x-matroska"
                ex.responseHeaders["Accept-Ranges"] = "bytes"
                if (range != null) ex.responseHeaders["Content-Range"] = "bytes $from-${film.size - 1}/${film.size}"
                ex.sendResponseHeaders(if (range != null) 206 else 200, (film.size - from).toLong())
                ex.responseBody.use { it.write(film, from, film.size - from) }
            } catch (_: Exception) {
            } finally {
                ex.close()
            }
        }
        server.start()
        // Über den Vermittler wie beim Anbieter
        System.setProperty("klartv.relayLocal", "true")
        val player = VlcPlayer()
        try {
            player.load(PlayItem("MOVIE:1", "Film", "http://127.0.0.1:${server.address.port}/movie/u/p/1.mkv", live = false), 0)
            val until = System.currentTimeMillis() + 15_000
            while (System.currentTimeMillis() < until && !log.readText().contains("Läuft nach")) Thread.sleep(200)
            assertTrue(log.readText().lines().filter { "Abspielen" in it || "Läuft" in it || "hängt" in it }.joinToString("\n"), log.readText().contains("Läuft nach"))
            Thread.sleep(1_000)
            // Deutsche Tonspur gewählt, Untertitel aus
            assertTrue(player.textTracks().toString(), player.textTracks().none { it.selected })
        } finally {
            player.release()
            System.clearProperty("klartv.relayLocal")
            server.stop(0)
        }
    }
}
