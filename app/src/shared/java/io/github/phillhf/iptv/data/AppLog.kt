package io.github.phillhf.iptv.data

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Kleines Fehlerprotokoll. Schreibt nur, wenn eine Plattform eine Datei vorgibt (bisher Windows).
 * Zugangsdaten werden vor dem Schreiben unkenntlich gemacht.
 */
object AppLog {
    @Volatile private var file: File? = null
    private val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private const val MAX_BYTES = 512 * 1024L

    fun start(target: File, header: String) {
        file = target
        // Alte Einträge bleiben in einer Datei daneben, damit es nicht wächst
        if (target.length() > MAX_BYTES) target.renameTo(File(target.parentFile, target.nameWithoutExtension + "-alt.txt").also { it.delete() })
        write("---- Start: $header")
    }

    fun info(message: String) = write(message)

    fun error(message: String, e: Throwable) {
        val trace = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
        write("FEHLER $message: $trace")
    }

    fun memory(): String {
        val r = Runtime.getRuntime()
        val mb = 1024 * 1024
        return "Speicher ${(r.totalMemory() - r.freeMemory()) / mb} von ${r.maxMemory() / mb} MB"
    }

    /** Benutzername und Passwort stecken bei Xtream in jeder Adresse. */
    fun clean(text: String): String = text
        .replace(Regex("(username|password)=[^&\\s\"']*", RegexOption.IGNORE_CASE), "$1=***")
        .replace(Regex("/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/"), "/$1/***/***/")
        // VLC schreibt dieselbe Adresse auch als Windows-Pfad mit Rückstrichen
        .replace(Regex("""\\(live|movie|series|timeshift)\\[^\\\s]+\\[^\\\s]+\\"""), """\\$1\\***\\***\\""")
        .replace(Regex("//[^/\\s:@]+:[^/\\s@]+@"), "//***:***@")

    @Synchronized
    private fun write(line: String) {
        val f = file ?: return
        runCatching {
            if (f.length() > MAX_BYTES * 2) return
            f.appendText("${LocalDateTime.now().format(time)}  ${clean(line)}\n")
        }
    }
}
