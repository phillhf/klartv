package io.github.phillhf.iptv.data

import java.io.BufferedReader
import java.io.InputStream
import java.io.OutputStream

/**
 * Die zuletzt geladenen Listen eines Kontos, damit die App ohne Internet nicht leer ist.
 * Eine Zeile je Eintrag, Felder durch Tabulator getrennt: Das lässt sich Zeile für Zeile lesen und
 * schreiben, auch bei Zehntausenden Sendern, ohne alles auf einmal im Speicher zu halten.
 */
object ListCache {
    private const val HEADER = "klartv-liste 1"
    private const val NULL = "\\0"

    class Saved(val catalog: Catalog, val savedAt: Long)

    fun write(out: OutputStream, catalog: Catalog, savedAt: Long) {
        val w = out.bufferedWriter(Charsets.UTF_8)
        w.write(HEADER); w.write("\n")
        w.write(savedAt.toString()); w.write("\n")
        val categories = catalog.categories.filter { it.id != Catalog.ALL }
        w.write(categories.size.toString()); w.write("\n")
        categories.forEach { w.write(line(it.id, it.name)) }
        catalog.streams.forEach { s ->
            w.write(
                line(
                    s.kind.name, s.id, s.name, s.logo, s.categoryId, s.url, s.epgId, s.number.toString(), s.plot, s.rating,
                    s.backdrop, s.genre, s.year, s.added.toString(), s.archiveDays.toString(), s.catchupType, s.catchupSource,
                ),
            )
        }
        w.flush()
    }

    /** null, wenn die Datei fehlt, kaputt ist oder aus einer anderen Version stammt. */
    fun read(input: InputStream): Saved? = runCatching {
        input.bufferedReader(Charsets.UTF_8).use { r -> parse(r) }
    }.getOrNull()

    private fun parse(r: BufferedReader): Saved? {
        if (r.readLine() != HEADER) return null
        val savedAt = r.readLine()?.toLongOrNull() ?: return null
        val count = r.readLine()?.toIntOrNull() ?: return null
        val categories = ArrayList<Category>(count + 1)
        categories += Category(Catalog.ALL, "Alle")
        repeat(count) {
            val f = fields(r.readLine() ?: return null)
            categories += Category(f[0] ?: return null, f.getOrNull(1) ?: "")
        }
        val streams = ArrayList<Stream>()
        while (true) {
            val text = r.readLine() ?: break
            if (text.isEmpty()) continue
            val f = fields(text)
            if (f.size < 17) return null
            streams += Stream(
                kind = Kind.valueOf(f[0] ?: return null),
                id = f[1] ?: return null,
                name = f[2].orEmpty(),
                logo = f[3],
                categoryId = f[4].orEmpty(),
                url = f[5].orEmpty(),
                epgId = f[6],
                number = f[7]?.toIntOrNull() ?: 0,
                plot = f[8],
                rating = f[9],
                backdrop = f[10],
                genre = f[11],
                year = f[12],
                added = f[13]?.toLongOrNull() ?: 0,
                archiveDays = f[14]?.toIntOrNull() ?: 0,
                catchupType = f[15],
                catchupSource = f[16],
            )
        }
        return Saved(Catalog(categories, streams), savedAt)
    }

    private fun line(vararg values: String?): String {
        val b = StringBuilder()
        values.forEachIndexed { i, v ->
            if (i > 0) b.append('\t')
            if (v == null) {
                b.append(NULL)
            } else {
                for (c in v) {
                    when (c) {
                        '\\' -> b.append("\\\\")
                        '\t' -> b.append("\\t")
                        '\n' -> b.append("\\n")
                        '\r' -> b.append("\\r")
                        else -> b.append(c)
                    }
                }
            }
        }
        return b.append('\n').toString()
    }

    private fun fields(text: String): List<String?> {
        val out = ArrayList<String?>()
        val b = StringBuilder()
        var escaped = false
        var isNull = false
        for (c in text) {
            if (escaped) {
                when (c) {
                    't' -> b.append('\t')
                    'n' -> b.append('\n')
                    'r' -> b.append('\r')
                    '0' -> isNull = true
                    else -> b.append(c)
                }
                escaped = false
            } else if (c == '\\') {
                escaped = true
            } else if (c == '\t') {
                out += if (isNull) null else b.toString()
                b.setLength(0)
                isNull = false
            } else {
                b.append(c)
            }
        }
        out += if (isNull) null else b.toString()
        return out
    }

    /** Dateiname je Konto und Art, nur harmlose Zeichen. */
    fun name(accountId: String, kind: Kind): String =
        "liste_" + accountId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(60) + "_" + kind.name.lowercase()
}
