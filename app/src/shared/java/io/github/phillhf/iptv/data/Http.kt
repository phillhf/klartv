package io.github.phillhf.iptv.data

import io.github.phillhf.iptv.t
import org.json.JSONException
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object Http {
    private const val DEFAULT_AGENT = "KlarTV/1.0 (Android)"

    /** Kennung gegenüber dem Anbieter; manche Anbieter lassen nur bestimmte Player zu. */
    val USER_AGENT: String get() = AppSettings.userAgent.trim().ifEmpty { DEFAULT_AGENT }

    /** Lädt Text. Folgt Weiterleitungen auch von http zu https, was HttpURLConnection allein nicht tut. */
    fun get(address: String, headers: Map<String, String> = emptyMap(), limit: Int = MAX_TEXT): String {
        val conn = open(address, headers)
        try {
            if (conn.contentLengthLong > limit) throw IOException(t("Die Antwort des Servers ist zu groß."))
            // Ohne Obergrenze könnte eine endlose Antwort den ganzen Speicher füllen
            val out = StringBuilder()
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                val buf = CharArray(64 * 1024)
                while (true) {
                    val n = r.read(buf)
                    if (n < 0) break
                    if (out.length + n > limit) throw IOException(t("Die Antwort des Servers ist zu groß."))
                    out.appendRange(buf, 0, n)
                }
            }
            return out.toString()
        } finally {
            conn.disconnect()
        }
    }

    /** Größte Senderliste, die geladen wird (Zeichen). Reicht für Anbieter mit über 200.000 Filmen. */
    const val MAX_TEXT = 200_000_000

    /** Öffnet eine Verbindung und folgt Weiterleitungen. Der Aufrufer schließt sie. */
    fun open(address: String, headers: Map<String, String> = emptyMap(), check: (URL) -> Unit = {}): HttpURLConnection {
        var url = URL(address)
        repeat(6) {
            // Vor jeder Verbindung, auch nach Weiterleitungen
            check(url)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            var keep = false
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: throw IOException(t("Weiterleitung ohne Ziel."))
                    url = URL(url, location)
                    return@repeat
                }
                // 511/512: so melden manche Xtream-Server fehlende oder falsche Zugangsdaten
                if (code == 401 || code == 403 || code == 511 || code == 512) {
                    throw HttpStatusException(code, t("Zugang verweigert (Fehler %1). Zugangsdaten prüfen.", code))
                }
                // 520–527: Cloudflare erreicht den eigentlichen Server dahinter nicht
                if (code in 520..527) throw HttpStatusException(code, t("Der Server hinter dieser Adresse ist nicht erreichbar (Fehler %1).", code))
                if (code !in 200..299) throw HttpStatusException(code, t("Der Server meldet Fehler %1.", code))
                keep = true
                return conn
            } finally {
                if (!keep) conn.disconnect()
            }
        }
        throw IOException(t("Zu viele Weiterleitungen."))
    }
}

/** Der Server hat mit einem Fehlercode geantwortet. */
class HttpStatusException(val code: Int, message: String) : IOException(message)

fun friendlyError(e: Throwable): String = when (e) {
    is UnknownHostException -> t("Server nicht gefunden. Adresse und Internetverbindung prüfen.")
    is SocketTimeoutException -> t("Der Server antwortet nicht (Zeitüberschreitung).")
    is ConnectException -> t("Keine Verbindung zum Server.")
    is SSLException -> t("Sichere Verbindung fehlgeschlagen.")
    is JSONException -> t("Unerwartete Antwort vom Server.")
    is OutOfMemoryError -> t("Die Liste ist zu groß für dieses Gerät.")
    else -> e.message ?: e.javaClass.simpleName
}

/** Antwort größer als erlaubt. */
class TooBigException(message: String) : IOException(message)

/** Liest höchstens [limit] Bytes, sonst [TooBigException]. Wie readNBytes, das Android erst ab Version 13 kennt. */
fun java.io.InputStream.readLimited(limit: Int, tooBig: () -> String = { t("Die Antwort des Servers ist zu groß.") }): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        if (out.size() + n > limit) throw TooBigException(tooBig())
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
