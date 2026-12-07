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

        /** Ein neuerer Vorgang beim selben Anbieter läuft: dieser bekommt keine Verbindung mehr. */
        var retired = false

        /** Fürs Protokoll: wie viel VLC bekommen hat und wann zuletzt. */
        @Volatile var delivered = 0L
        @Volatile var lastData = 0L
        @Volatile var range = ""
    }

    /** Fürs Protokoll: Stand des Vorgangs hinter [address] (eine Adresse aus [url]), sonst null. */
    fun describe(address: String): String? {
        val parts = address.substringAfter("://").split('/')
        val ch = channels[parts.getOrNull(2)] ?: return null
        val idle = if (ch.lastData == 0L) "noch nichts" else "zuletzt vor ${(System.currentTimeMillis() - ch.lastData) / 1000} s"
        return "Vermittler ${ch.delivered / 1024} KB an VLC ($idle, Bereich ${ch.range.ifEmpty { "-" }})"
    }

    /** Vorgänge der letzten Aufrufe; ältere fallen weg. */
    private val channels: MutableMap<String, Channel> = Collections.synchronizedMap(object : LinkedHashMap<String, Channel>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Channel>?) = size > 50
    })

    private var socket: ServerSocket? = null

    /** Lokale Adresse, über die VLC [target] abspielt. */
    fun url(target: String): String {
        val id = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        // Der Anbieter zählt jede offene Verbindung. Ein älterer Vorgang (voriger Film, beendeter Player, doppelter
        // Start) darf ihm keine mehr belegen, sonst wartet oder scheitert der neue.
        val host = hostOf(target)
        val old = synchronized(channels) { channels.values.filter { !it.retired && hostOf(it.target) == host } }
        old.forEach { ch ->
            synchronized(ch) {
                ch.retired = true
                ch.generation++
                if (ch.upstream != null) AppLog.info("Vermittler: schließt die Verbindung des vorigen Abspielvorgangs")
                ch.upstream?.disconnect()
                ch.upstream = null
                ch.client?.let { runCatching { it.close() } }
                ch.client = null
            }
        }
        channels[id] = Channel(target)
        val name = URLEncoder.encode(target.substringBefore('?').substringAfterLast('/').ifEmpty { "video" }, "UTF-8").replace("+", "%20")
        return "http://127.0.0.1:${port()}/$token/$id/$name"
    }

    private fun hostOf(target: String) = runCatching { java.net.URI(target).let { "${it.host}:${it.port}" } }.getOrDefault(target)

    @Synchronized
    private fun port(): Int {
        socket?.takeIf { !it.isClosed }?.let { return it.localPort }
        val s = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        socket = s
        AppLog.info("Vermittler bereit auf Port ${s.localPort}")
        Thread({
            while (!s.isClosed) {
                val c = try {
                    s.accept()
                } catch (e: IOException) {
                    AppLog.info("Vermittler: Annahme fehlgeschlagen: ${e.message}")
                    Thread.sleep(200)
                    continue
                }
                Thread({
                    try {
                        serve(c)
                    } catch (e: Exception) {
                        AppLog.info("Vermittler: Fehler: $e")
                    }
                }, "vermittler").apply { isDaemon = true }.start()
            }
            AppLog.info("Vermittler beendet")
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
            if (ch.retired) {
                answer("410 Gone")
                return
            }
            ch.upstream?.disconnect()
            ch.client?.let { old -> if (old !== c) runCatching { old.close() } }
            ch.upstream = null
            ch.client = c
            ch.range = range ?: "alles"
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
        var current: HttpURLConnection = conn
        try {
            val code = conn.responseCode
            AppLog.info("Vermittler: Bereich ${range ?: "alles"} → $code nach ${System.currentTimeMillis() - started} ms")
            val contentRange = conn.getHeaderField("Content-Range")
            val length = conn.contentLengthLong
            val headers = StringBuilder("HTTP/1.1 ${if (code == 206) "206 Partial Content" else "200 OK"}\r\n")
            conn.contentType?.let { headers.append("Content-Type: $it\r\n") }
            length.takeIf { it >= 0 }?.let { headers.append("Content-Length: $it\r\n") }
            contentRange?.let { headers.append("Content-Range: $it\r\n") }
            if (code == 206 || conn.getHeaderField("Accept-Ranges").equals("bytes", true)) headers.append("Accept-Ranges: bytes\r\n")
            headers.append("Connection: close\r\n\r\n")
            out.write(headers.toString().toByteArray())
            if (method == "HEAD") return

            // Wo die Daten stehen: ab [position], bis [end] (ausschließlich)
            val first = contentRange?.let { Regex("""bytes\s+(\d+)-(\d+)""").find(it) }
            var position = first?.groupValues?.get(1)?.toLong() ?: 0L
            val end = first?.groupValues?.get(2)?.toLong()?.plus(1) ?: length.takeIf { it >= 0 }?.plus(position)
            // Ohne Bereiche lässt sich nicht an derselben Stelle weitermachen
            val resumable = code == 206 && end != null
            var sent = 0L
            var attempt = 0
            val buf = ByteArray(256 * 1024)
            while (true) {
                var failure: IOException? = null
                try {
                    current.inputStream.use { body ->
                        while (true) {
                            val n = body.read(buf)
                            if (n < 0) break
                            try {
                                out.write(buf, 0, n)
                            } catch (e: IOException) {
                                // VLC hat gespult oder aufgehört: gewollt
                                return
                            }
                            position += n
                            sent += n
                            ch.delivered += n
                            ch.lastData = System.currentTimeMillis()
                            attempt = 0
                        }
                    }
                } catch (e: IOException) {
                    failure = e
                }
                val superseded = synchronized(ch) { ch.generation != mine }
                if (superseded || end == null || position >= end) break
                // Der Anbieter hat mittendrin abgebrochen. Häufig: Er zählt die eben geschlossene Verbindung noch
                // kurz mit und kappt die neue. Kurz warten und ab derselben Stelle weiterholen; VLC merkt nichts.
                attempt++
                AppLog.info("Vermittler: Anbieter brach nach $sent Bytes ab (${failure?.message ?: "Ende zu früh"}), Versuch $attempt ab Byte $position")
                if (!resumable || attempt > 8) break
                Thread.sleep(minOf(500L * attempt, 3_000L))
                current.disconnect()
                val next = open(ch.target, "bytes=$position-") { synchronized(ch) { ch.generation != mine } } ?: break
                val nextStart = next.getHeaderField("Content-Range")?.let { Regex("""bytes\s+(\d+)-""").find(it) }?.groupValues?.get(1)?.toLong()
                if (next.responseCode != 206 || nextStart != position) {
                    AppLog.info("Vermittler: Anbieter liefert nicht ab Byte $position (${next.responseCode})")
                    next.disconnect()
                    break
                }
                synchronized(ch) {
                    if (ch.generation != mine) {
                        next.disconnect()
                        return
                    }
                    ch.upstream = next
                }
                current = next
            }
            out.flush()
        } catch (_: IOException) {
            // VLC hat gespult oder aufgehört: gewollt
        } finally {
            synchronized(ch) {
                if (ch.upstream === current) ch.upstream = null
                if (ch.client === c) ch.client = null
            }
            current.disconnect()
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
