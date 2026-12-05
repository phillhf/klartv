package io.github.phillhf.iptv

import com.sun.net.httpserver.HttpServer
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.player.VlcPlayer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress

/** Was VLC beim Abspielen meldet, landet im Protokoll, ohne Zugangsdaten. */
class VlcLogTest {
    @Test
    fun vlcMessagesReachTheLog() {
        val log = File.createTempFile("protokoll", ".txt").apply { delete() }
        AppLog.start(log, "Test")
        // Anbieter, der Filme verweigert, wie bei gesperrten Zugängen
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 5)
        server.createContext("/") { ex -> ex.sendResponseHeaders(403, -1); ex.close() }
        server.start()
        val player = VlcPlayer()
        try {
            val url = "http://127.0.0.1:${server.address.port}/movie/meinname/geheimpass/123.mkv"
            player.load(PlayItem("MOVIE:123", "Film", url, live = false), 0)
            val until = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < until && !log.readText().contains("VLC meldet Fehler")) Thread.sleep(200)
        } finally {
            player.release()
            server.stop(0)
        }
        val text = log.readText()
        println(text)
        assertTrue(text, text.contains("Abspielen Datei mkv"))
        assertTrue("VLC-Meldungen fehlen: $text", text.contains("VLC Fehler") || text.contains("VLC Warnung"))
        assertTrue(text, text.contains("VLC meldet Fehler nach"))
        assertFalse("Zugangsdaten im Protokoll", text.contains("geheimpass") || text.contains("meinname"))
    }
}
