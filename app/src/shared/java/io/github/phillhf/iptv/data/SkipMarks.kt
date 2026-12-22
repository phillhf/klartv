package io.github.phillhf.iptv.data

import org.json.JSONObject

enum class SkipIntro { OFF, BUTTON, AUTO }

/** Eine Folge so beschrieben, wie öffentliche Datenbanken sie kennen. */
data class EpisodeRef(val series: String, val year: String?, val tmdbId: String?, val season: Int, val number: Int)

/** Intro einer Folge, in ms ab Anfang der Datei. */
data class SkipMark(val start: Long, val end: Long)

/**
 * Wann das Intro läuft, aus zwei offenen Gemeinschafts-Datenbanken. Gesendet werden nur die Nummer der Serie, Staffel,
 * Folge und Länge. Zuerst TheIntroDB (kennt TMDB-Nummern, die viele Anbieter mitliefern), dann IntroDB, das
 * IMDb-Nummern braucht und deshalb nur mit eigenem TMDB-Schlüssel gefragt werden kann.
 */
object SkipMarks {
    private const val TIDB = "https://api.theintrodb.org/v3/media"
    private const val INTRODB = "https://api.introdb.app/segments"
    private const val MAX_ANSWER = 200_000

    // Kürzer lohnt kein Sprung, länger ist kein Intro, sondern ein falscher Eintrag
    private const val MIN_MS = 5_000L
    private const val MAX_MS = 6 * 60_000L

    /** Folge aus einem Titel wie „Die Akte Nord – S1E3“, für Downloads aus älteren Versionen. */
    fun refFromTitle(title: String): EpisodeRef? =
        Regex("^(.+) – S(\\d+)E(\\d+)$").find(title)?.destructured?.let { (name, season, number) ->
            EpisodeRef(name, null, null, season.toIntOrNull() ?: return null, number.toIntOrNull() ?: return null)
        }

    /** Beim Herunterladen ist die Länge noch unbekannt, dann 0. Nicht im Hauptthread aufrufen. Leer, wenn niemand das Intro eingetragen hat oder die Serie unbekannt ist. */
    fun load(ref: EpisodeRef, durationMs: Long): List<SkipMark> {
        if (ref.season < 1 || ref.number < 1) return emptyList()
        val tmdb = ref.tmdbId?.toLongOrNull()?.takeIf { it > 0 }
            ?: quiet { Tmdb.seriesId(ref.series, ref.year) }
            ?: return emptyList()
        val length = if (durationMs > 0) "&duration_ms=$durationMs" else ""
        val first = quiet {
            // Mit der Länge sucht der Dienst die passende Schnittfassung heraus
            parseTheIntroDb(Http.get("$TIDB?tmdb_id=$tmdb&season=${ref.season}&episode=${ref.number}$length", limit = MAX_ANSWER), durationMs)
        }
        if (!first.isNullOrEmpty()) return first
        val imdb = quiet { Tmdb.imdbId(tmdb) } ?: return emptyList()
        return quiet {
            parseIntroDb(Http.get("$INTRODB?imdb_id=$imdb&season=${ref.season}&episode=${ref.number}", limit = MAX_ANSWER), durationMs)
        }.orEmpty()
    }

    /** Ohne Intro-Marken läuft die Folge einfach normal: Fehler und „nicht gefunden“ sind hier dasselbe. */
    private fun <T> quiet(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        null
    }

    fun parseTheIntroDb(json: String, durationMs: Long): List<SkipMark> {
        val list = JSONObject(json).optJSONArray("intro") ?: return emptyList()
        return (0 until list.length()).mapNotNull { mark(list.optJSONObject(it), durationMs) }.sortedBy { it.start }
    }

    fun parseIntroDb(json: String, durationMs: Long): List<SkipMark> =
        listOfNotNull(mark(JSONObject(json).optJSONObject("intro"), durationMs))

    private fun mark(o: JSONObject?, durationMs: Long): SkipMark? {
        if (o == null || o.isNull("end_ms")) return null
        // Ein fehlender Anfang heißt: von Beginn an
        val start = if (o.isNull("start_ms")) 0L else o.optLong("start_ms", -1)
        val end = o.optLong("end_ms", -1)
        return SkipMark(start, end).takeIf { start >= 0 && end - start in MIN_MS..MAX_MS && (durationMs <= 0 || end < durationMs) }
    }
}
