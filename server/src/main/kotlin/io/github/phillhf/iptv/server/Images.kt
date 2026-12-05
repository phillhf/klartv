package io.github.phillhf.iptv.server

import io.github.phillhf.iptv.data.Http
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest

/**
 * Holt Senderlogos und Cover für den Browser. Die Seite läuft über HTTPS, viele Anbieter liefern Bilder nur über
 * HTTP – das würde der Browser sperren. Bilder bleiben eine Woche auf der Platte, insgesamt höchstens 300 MB.
 */
class Images(private val dir: File, private val allowLocal: Boolean = false, private val trustedHosts: () -> Set<String> = { emptySet() }) {
    init {
        dir.mkdirs()
    }

    class Image(val bytes: ByteArray, val type: String)

    @Volatile private var lastCleanup = 0L

    fun get(address: String): Image {
        val uri = runCatching { URI(address) }.getOrNull() ?: throw IOException("Ungültige Adresse")
        check(uri.scheme, uri.host)
        val name = MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).joinToString("") { "%02x".format(it) }
        val file = File(dir, name)
        val meta = File(dir, "$name.type")
        if (file.exists() && meta.exists() && System.currentTimeMillis() - file.lastModified() < 7 * 86_400_000L) {
            return Image(file.readBytes(), meta.readText())
        }
        val conn = Http.open(address) { u -> check(u.protocol, u.host) }
        val (bytes, type) = try {
            val type = conn.contentType?.substringBefore(';')?.trim().orEmpty()
            if (!type.startsWith("image/")) throw IOException("Kein Bild")
            val len = conn.contentLengthLong
            if (len > 8_000_000) throw IOException("Bild zu groß")
            val b = conn.inputStream.use { it.readNBytes(8_000_001) }
            if (b.size > 8_000_000) throw IOException("Bild zu groß")
            b to type
        } finally {
            conn.disconnect()
        }
        runCatching {
            file.writeBytes(bytes)
            meta.writeText(type)
        }
        cleanup()
        return Image(bytes, type)
    }

    /**
     * Nicht als Umweg zu Diensten auf diesem Rechner oder im Heimnetz (Router, NAS …). Ausnahme: die Rechner der
     * eingetragenen Anbieter, etwa ein Tvheadend im eigenen Netz.
     */
    private fun check(scheme: String?, host: String?) {
        if (scheme != "http" && scheme != "https") throw IOException("Ungültige Adresse")
        if (host.isNullOrBlank()) throw IOException("Ungültige Adresse")
        if (allowLocal || host.lowercase() in trustedHosts()) return
        val addresses = runCatching { InetAddress.getAllByName(host).toList() }.getOrElse { throw IOException("Server nicht gefunden") }
        if (host.equals("localhost", true) || addresses.any { internal(it) }) throw IOException("Ungültige Adresse")
    }

    private fun internal(a: InetAddress): Boolean {
        val b = a.address
        return a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress ||
            // IPv6 im eigenen Netz (fc00::/7) und Carrier-NAT 100.64.0.0/10
            (b.size == 16 && (b[0].toInt() and 0xfe) == 0xfc) ||
            (b.size == 4 && b[0].toInt() == 100 && (b[1].toInt() and 0xc0) == 64)
    }

    private fun cleanup() {
        val now = System.currentTimeMillis()
        if (now - lastCleanup < 3_600_000L) return
        lastCleanup = now
        Thread {
            val files = dir.listFiles()?.filter { !it.name.endsWith(".type") }?.sortedByDescending { it.lastModified() } ?: return@Thread
            var total = 0L
            files.forEach { f ->
                total += f.length()
                if (total > 300_000_000L || now - f.lastModified() > 14 * 86_400_000L) {
                    f.delete()
                    File(f.path + ".type").delete()
                }
            }
        }.apply { isDaemon = true }.start()
    }
}
