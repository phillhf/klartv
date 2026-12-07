package io.github.phillhf.iptv

import com.sun.net.httpserver.HttpServer
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.player.VlcPlayer
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * Spielt jede MKV-Datei aus -Dklartv.mkvDir über einen lokalen Anbieter ab und hält fest, ob ein Bild kommt. Hängt
 * eine, stehen die Java-Fäden im Ergebnis. Nur von Hand, zum Eingrenzen.
 */
class MkvVariantsTest {
    @Test
    fun variants() {
        val dir = System.getProperty("klartv.mkvDir")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        val files = dir!!.listFiles { f -> f.name.endsWith(".mkv") }!!.sortedBy { it.name }
        val log = File.createTempFile("protokoll", ".txt").apply { delete() }
        AppLog.start(log, "Varianten")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 10)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { ex ->
            try {
                val film = File(dir, ex.requestURI.path.substringAfterLast('/'))
                val size = film.length()
                val range = ex.requestHeaders.getFirst("Range")
                val from = range?.let { Regex("bytes=(\\d+)-").find(it)?.groupValues?.get(1)?.toLong() } ?: 0L
                ex.responseHeaders["Content-Type"] = "video/x-matroska"
                ex.responseHeaders["Accept-Ranges"] = "bytes"
                if (range != null) ex.responseHeaders["Content-Range"] = "bytes $from-${size - 1}/$size"
                ex.sendResponseHeaders(if (range != null) 206 else 200, size - from)
                RandomAccessFile(film, "r").use { f ->
                    f.seek(from)
                    val buf = ByteArray(64 * 1024)
                    ex.responseBody.use { out ->
                        while (true) {
                            val n = f.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                ex.close()
            }
        }
        server.start()
        System.setProperty("klartv.relayLocal", "true")
        val results = ArrayList<String>()
        try {
            for (reader in (System.getProperty("klartv.readers") ?: "ffmpeg,vlc").split(',')) {
                System.setProperty("klartv.mkvReader", reader)
                for (f in files) {
                    val before = log.readText().length
                    val player = VlcPlayer()
                    try {
                        player.load(PlayItem("MOVIE:${f.name}", f.name, "http://127.0.0.1:${server.address.port}/movie/u/p/${f.name}", live = false), 0)
                        val until = System.currentTimeMillis() + 20_000
                        fun now() = log.readText().substring(before)
                        while (System.currentTimeMillis() < until && !now().contains("Läuft nach")) Thread.sleep(200)
                        val ok = now().contains("Läuft nach")
                        if (ok) Thread.sleep(1500)
                        val tracks = if (ok) ", Ton ${player.audioTracks().map { it.label + if (it.selected) "*" else "" }}, Untertitel ${player.textTracks().map { it.label + if (it.selected) "*" else "" }}" else ""
                        results += "$reader ${f.name}: ${if (ok) "läuft" else "HÄNGT"}$tracks"
                        if (!ok) {
                            val dump = Thread.getAllStackTraces().filter { (t, _) -> t.name.startsWith("vlc") || t.name.startsWith("Thread-") || t.name.contains("AWT") }
                                .map { (t, st) -> "  ${t.name} ${t.state}\n" + st.take(12).joinToString("\n") { "      at $it" } }
                            results += dump.joinToString("\n")
                        }
                    } finally {
                        player.release()
                    }
                    Thread.sleep(1500)
                }
            }
        } finally {
            System.clearProperty("klartv.mkvReader")
            System.clearProperty("klartv.relayLocal")
            server.stop(0)
        }
        println("---- Ergebnis:\n" + results.joinToString("\n"))
        println("---- Protokoll:\n" + log.readText().lines().filter { "VLC" in it || "Läuft" in it || "Abspielen" in it }.joinToString("\n"))
    }
}
