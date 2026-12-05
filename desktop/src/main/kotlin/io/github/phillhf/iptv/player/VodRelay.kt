package io.github.phillhf.iptv.player

import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.data.Http
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Collections

/**
 * Vermittler zwischen VLC und dem Anbieter für Filme und Serienfolgen, nur auf diesem Rechner (127.0.0.1).
 *
 * Viele Anbieter erlauben je Zugang nur eine Verbindung. VLC öffnet bei MKV-Dateien zum Lesen des Inhaltsverzeichnisses
 * am Dateiende eine zweite Verbindung, während die erste noch läuft. Mancher Anbieter hält die dann fest, und VLC
 * wartet endlos („Puffer 0 %“). Hier ist immer nur eine Verbindung zum Anbieter offen: Will VLC an eine andere Stelle,
 * wird die bisherige erst geschlossen.
 */
object VodRelay {
    private val random = SecureRandom()
    private val token = ByteArray(16).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /**
     * Ein Abspielvorgang: seine Adresse und die eine Verbindung zum Anbieter. Mehrere Player (Mehrfachansicht)
     * haben je einen eigenen und stören sich nicht.
     */
    private class Channel(val target: String) {
        var generation = 0L
        var upstream: HttpURLConnection? = null
        var client: Socket? = null
    }

    /** Vorgänge der letzten Aufrufe; ältere fallen weg. */
    private val channels: MutableMap<String, Channel> = Collections.synchronizedMap(object : LinkedHashMap<String, Channel>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Channel>?) = size > 50
    })

    private var socket: ServerSocket? = null

    /** Lokale Adresse, über die VLC [target] abspielt. */
    fun url(target: String): String {
        val id = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        channels[id] = Channel(target)
        val name = URLEncoder.encode(target.substringBefore('?').substringAfterLast('/').ifEmpty { "video" }, "UTF-8").replace("+", "%20")
        return "http://127.0.0.1:${port()}/$token/$id/$name"
    }

    @Synchronized
    private fun port(): Int {
        socket?.let { return it.localPort }
        val s = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        socket = s
        Thread({
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: continue
                Thread({ runCatching { serve(c) } }, "vermittler").apply { isDaemon = true }.start()
            }
        }, "vermittler-annahme").apply { isDaemon = true }.start()
        return s.localPort
    }

    private fun serve(c: Socket) = c.use {
        c.soTimeout = 30_000
        val input = BufferedInputStream(c.getInputStream())
        val head = readHead(input)
        val request = head.firstOrNull().orEmpty().split(' ')
        val method = request.getOrNull(0).orEmpty()
        val range = head.firstNotNullOfOrNull { l -> l.takeIf { it.startsWith("Range:", true) }?.substringAfter(':')?.trim() }
        val out = c.getOutputStream()
        fun answer(status: String) = out.write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        val parts = request.getOrNull(1).orEmpty().split('/')
        val ch = if (parts.getOrNull(1) == token) channels[parts.getOrNull(2)] else null
        if (ch == null || (method != "GET" && method != "HEAD")) return answer("404 Not Found")

        // Nur eine Verbindung zum Anbieter je Abspielvorgang: die bisherige zuerst schließen
        val mine: Long
        synchronized(ch) {
            ch.upstream?.disconnect()
            ch.client?.let { old -> if (old !== c) runCatching { old.close() } }
            ch.upstream = null
            ch.client = c
            mine = ++ch.generation
        }
        val started = System.currentTimeMillis()
        val conn = open(ch.target, range) { synchronized(ch) { ch.generation != mine } }
        if (conn == null) {
            AppLog.info("Vermittler: Anbieter nicht erreichbar (Bereich ${range ?: "alles"})")
            return answer("502 Bad Gateway")
        }
        synchronized(ch) {
            if (ch.generation != mine) {
                conn.disconnect()
                return
            }
            ch.upstream = conn
        }
        try {
            val code = conn.responseCode
            AppLog.info("Vermittler: Bereich ${range ?: "alles"} → $code nach ${System.currentTimeMillis() - started} ms")
            val headers = StringBuilder("HTTP/1.1 ${if (code == 206) "206 Partial Content" else "200 OK"}\r\n")
            conn.contentType?.let { headers.append("Content-Type: $it\r\n") }
            conn.contentLengthLong.takeIf { it >= 0 }?.let { headers.append("Content-Length: $it\r\n") }
            conn.getHeaderField("Content-Range")?.let { headers.append("Content-Range: $it\r\n") }
            if (code == 206 || conn.getHeaderField("Accept-Ranges").equals("bytes", true)) headers.append("Accept-Ranges: bytes\r\n")
            headers.append("Connection: close\r\n\r\n")
            out.write(headers.toString().toByteArray())
            if (method == "HEAD") return
            conn.inputStream.use { body ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = body.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
            out.flush()
        } catch (_: IOException) {
            // VLC hat gespult oder aufgehört: gewollt
        } finally {
            synchronized(ch) {
                if (ch.upstream === conn) ch.upstream = null
                if (ch.client === c) ch.client = null
            }
            conn.disconnect()
        }
    }

    /**
     * Öffnet die Verbindung zum Anbieter. Gerade geschlossene Verbindungen zählt mancher Anbieter noch kurz mit:
     * dann ein paar Mal kurz warten. [superseded] = VLC will inzwischen schon etwas anderes.
     */
    private fun open(target: String, range: String?, superseded: () -> Boolean): HttpURLConnection? {
        val headers = buildMap {
            put("Connection", "close")
            if (range != null) put("Range", range)
        }
        for (attempt in 0..3) {
            if (superseded()) return null
            try {
                return Http.open(target, headers)
            } catch (e: IOException) {
                AppLog.info("Vermittler: Versuch ${attempt + 1} fehlgeschlagen: ${e.message}")
                if (attempt < 3) Thread.sleep(500L shl attempt)
            }
        }
        return null
    }

    private fun readHead(input: InputStream): List<String> {
        val lines = ArrayList<String>()
        val line = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) break
            if (b == '\n'.code) {
                val s = line.toString().trimEnd('\r')
                if (s.isEmpty()) break
                lines += s
                line.setLength(0)
                if (lines.size > 100) break
            } else {
                line.append(b.toChar())
                if (line.length > 8192) break
            }
        }
        return lines
    }
}
