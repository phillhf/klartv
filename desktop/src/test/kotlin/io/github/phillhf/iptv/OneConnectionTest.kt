package io.github.phillhf.iptv

import com.sun.net.httpserver.HttpServer
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.player.VlcPlayer
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Nachbau von IPTV-Anbietern, die nur eine Verbindung je Zugang zulassen. Prüft, ob VLC einen MKV-Film über den
 * Vermittler trotzdem abspielt, von vorn und beim Fortsetzen. Film per -Dklartv.testMkv=…
 */
class OneConnectionTest {
    private enum class Provider {
        /** Hält eine zweite Verbindung fest, bis die erste zu ist. */
        HOLD,

        /**
         * Wie der Anbieter des Nutzers: Antwortet „206“, kappt die Verbindung aber sofort ohne Daten, solange die
         * vorige noch offen ist oder erst seit Kurzem zu ist.
         */
        KICK,
    }

    @Test
    fun providerHoldsSecondConnection() = run(Provider.HOLD)

    @Test
    fun providerKicksNewConnection() = run(Provider.KICK)

    /** Der zweite Versuch der App: MKV mit dem eigenen Leser von VLC statt dem von FFmpeg. */
    @Test
    fun vlcReaderWithKickingProvider() {
        System.setProperty("klartv.mkvReader", "vlc")
        try {
            run(Provider.KICK)
        } finally {
            System.clearProperty("klartv.mkvReader")
        }
    }

    private fun run(mode: Provider) {
        val film = System.getProperty("klartv.testMkv")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue(film != null && film.exists())
        val log = File.createTempFile("protokoll", ".txt").apply { delete() }
        AppLog.start(log, "Test $mode")
        val open = AtomicInteger()
        val lastClosed = AtomicLong(0)
        val requests = java.util.Collections.synchronizedList(ArrayList<String>())
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 10)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            val now = open.incrementAndGet()
            requests += "${ex.requestMethod} Range=$range gleichzeitig=$now"
            try {
                val size = film!!.length()
                val from = range?.let { Regex("bytes=(\\d+)-").find(it)?.groupValues?.get(1)?.toLong() } ?: 0L
                ex.responseHeaders["Content-Type"] = "video/x-matroska"
                ex.responseHeaders["Accept-Ranges"] = "bytes"
                if (range != null) ex.responseHeaders["Content-Range"] = "bytes $from-${size - 1}/$size"
                if (mode == Provider.HOLD && now > 1) {
                    val until = System.currentTimeMillis() + 45_000
                    while (open.get() > 1 && System.currentTimeMillis() < until) Thread.sleep(100)
                    requests += "  … freigegeben nach Warten"
                }
                val kick = mode == Provider.KICK && (now > 1 || System.currentTimeMillis() - lastClosed.get() < 1_500)
                ex.sendResponseHeaders(if (range != null) 206 else 200, size - from)
                if (kick) {
                    requests += "  … gekappt nach den Kopfzeilen"
                    return@createContext
                }
                RandomAccessFile(film, "r").use { f ->
                    f.seek(from)
                    val buf = ByteArray(64 * 1024)
                    ex.responseBody.use { out ->
                        while (true) {
                            val n = f.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            // Etwa 8 MBit/s wie ein echter Anbieter
                            Thread.sleep(50)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                open.decrementAndGet()
                lastClosed.set(System.currentTimeMillis())
                ex.close()
            }
        }
        server.start()
        System.setProperty("klartv.relayLocal", "true")
        val url = "http://127.0.0.1:${server.address.port}/movie/u/p/1.mkv"
        val results = ArrayList<String>()
        try {
            // Von vorn und „Fortsetzen“ mitten im Film
            for (at in listOf(0L, 90_000L)) {
                Thread.sleep(2_000)
                val before = log.readText().length
                val player = VlcPlayer()
                try {
                    player.load(PlayItem("MOVIE:1", "Film", url, live = false), at)
                    val until = System.currentTimeMillis() + 40_000
                    fun now() = log.readText().substring(before)
                    while (System.currentTimeMillis() < until && !now().let { it.contains("Läuft nach") || it.contains("meldet Fehler") }) Thread.sleep(300)
                    Thread.sleep(4000)
                    results += "ab ${at / 1000} s: ${if (now().contains("Läuft nach")) "läuft" else "HÄNGT"}, Position ${player.positionMs / 1000} s"
                } finally {
                    player.release()
                }
            }
        } finally {
            System.clearProperty("klartv.relayLocal")
            server.stop(0)
        }
        println("---- $mode, Anfragen an den Anbieter:\n" + requests.joinToString("\n"))
        println("---- Ergebnis:\n" + results.joinToString("\n"))
        println("---- Protokoll:\n" + log.readText().lines().filter { "Vermittler" in it || "Läuft" in it || "Abspielen" in it || "Nach 30" in it || "Status nach" in it || "connection failed" in it || "demux module" in it }.joinToString("\n"))
        assertTrue(results.toString(), results.all { it.contains("läuft") })
        // Fortsetzen bei 90 s: Das Bild muss auch dort stehen, nicht wieder bei 0
        assertTrue(results.toString(), results[1].substringAfter("Position ").substringBefore(" s").toLong() >= 85)
    }
}
