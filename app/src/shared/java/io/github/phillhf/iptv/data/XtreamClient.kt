package io.github.phillhf.iptv.data

import io.github.phillhf.iptv.t
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.time.ZoneId
import java.time.ZoneOffset

internal fun JSONObject.optStringOrNull(name: String): String? =
    if (isNull(name)) null else optString(name).trim().takeIf { it.isNotEmpty() }

/** backdrop_path ist je nach Server eine Liste von Adressen oder eine einzelne Adresse. */
internal fun JSONObject.backdrop(): String? = when (val b = opt("backdrop_path")) {
    is JSONArray -> (0 until b.length()).map { b.optString(it).trim() }.firstOrNull { it.startsWith("http") }
    is String -> b.trim().takeIf { it.startsWith("http") }
    else -> null
}

/** Nur die Jahreszahl aus Angaben wie „2021-05-14“. */
internal fun yearOf(value: String?): String? = value?.let { Regex("(19|20)\\d\\d").find(it)?.value }

/** Zugriff auf Anbieter mit Xtream-Codes-Schnittstelle (player_api.php). */
class XtreamClient(server: String, private val username: String, private val password: String) {
    /** Adresse des Servers. Kann von https auf http wechseln, siehe [api]. */
    @Volatile
    var base = normalizeServer(server).let { b -> if (b.lowercase() in plainHttp) "http://" + b.substringAfter("://") else b }
        private set
    @Volatile private var zone: ZoneId? = null

    val epgUrl: String get() = "$base/xmltv.php?username=${queryPart(username)}&password=${queryPart(password)}"

    private fun api(params: String = ""): Any {
        val text = try {
            get(base, params)
        } catch (e: IOException) {
            // Manche Anbieter geben eine https-Adresse aus, ihr Server spricht aber nur http (hinter Cloudflare: Fehler
            // 522). Dann einmal dieselbe Adresse mit http versuchen und dabei bleiben.
            if (!base.startsWith("https://", true) || !unreachable(e)) throw e
            val plain = "http://" + base.substringAfter("://")
            val text = runCatching { get(plain, params) }.getOrElse { throw e }
            AppLog.info("Server per https nicht erreichbar (${e.message}), nutze http")
            plainHttp += base.lowercase()
            base = plain
            text
        }
        if (text.isEmpty()) return JSONArray()
        return JSONTokener(text).nextValue()
    }

    private fun get(server: String, params: String) =
        Http.get("$server/player_api.php?username=${queryPart(username)}&password=${queryPart(password)}$params").trim()

    /** Fehler, bei denen der Server unter https gar nicht erreichbar ist (nicht: falsche Zugangsdaten). */
    private fun unreachable(e: IOException) = when (e) {
        is HttpStatusException -> e.code in 520..527
        is java.net.ConnectException, is java.net.SocketTimeoutException, is javax.net.ssl.SSLException -> true
        else -> false
    }

    private companion object {
        /** https-Adressen, die sich in dieser Sitzung als nur-http erwiesen haben. */
        val plainHttp: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    }

    fun login(): AccountStatus {
        val root = api() as? JSONObject ?: throw IOException(t("Unerwartete Antwort vom Server. Ist die Adresse richtig?"))
        val info = root.optJSONObject("user_info") ?: throw IOException(t("Unerwartete Antwort vom Server. Ist die Adresse richtig?"))
        if (info.optInt("auth", 0) != 1) throw IOException(t("Benutzername oder Passwort falsch."))
        val status = info.optStringOrNull("status")
        if (status != null && !status.equals("Active", ignoreCase = true)) {
            throw IOException(t("Das Konto ist nicht aktiv (Status: %1).", status))
        }
        return AccountStatus(
            status = status,
            expires = info.optStringOrNull("exp_date")?.toLongOrNull()?.times(1000),
            maxConnections = info.optStringOrNull("max_connections"),
            activeConnections = info.optStringOrNull("active_cons"),
            timezone = root.optJSONObject("server_info")?.optStringOrNull("timezone"),
        ).also { zone = it.timezone?.let { tz -> runCatching { ZoneId.of(tz) }.getOrNull() } ?: ZoneOffset.UTC }
    }

    fun categories(kind: Kind): List<Category> {
        val action = when (kind) {
            Kind.LIVE -> "get_live_categories"
            Kind.MOVIE -> "get_vod_categories"
            Kind.SERIES -> "get_series_categories"
        }
        val arr = api("&action=$action") as? JSONArray ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { o ->
            Category(o.optStringOrNull("category_id") ?: "", o.optStringOrNull("category_name") ?: "Ohne Namen")
        }
    }

    fun streams(kind: Kind, liveFormat: String): List<Stream> {
        val action = when (kind) {
            Kind.LIVE -> "get_live_streams"
            Kind.MOVIE -> "get_vod_streams"
            Kind.SERIES -> "get_series"
        }
        val arr = api("&action=$action") as? JSONArray ?: return emptyList()
        val out = ArrayList<Stream>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optStringOrNull("name") ?: continue
            val category = o.optStringOrNull("category_id") ?: ""
            val stream = when (kind) {
                Kind.LIVE -> {
                    val id = o.optStringOrNull("stream_id") ?: continue
                    Stream(
                        kind, id, name, o.optStringOrNull("stream_icon"), category,
                        url = streamUrl("live", id, liveFormat),
                        epgId = o.optStringOrNull("epg_channel_id"),
                        number = o.optInt("num", i + 1),
                        archiveDays = if (o.optInt("tv_archive", 0) == 1) o.optInt("tv_archive_duration", 1).coerceAtLeast(1) else 0,
                    )
                }
                Kind.MOVIE -> {
                    val id = o.optStringOrNull("stream_id") ?: continue
                    Stream(
                        kind, id, name, o.optStringOrNull("stream_icon"), category,
                        url = streamUrl("movie", id, o.optStringOrNull("container_extension") ?: "mp4"),
                        rating = o.optStringOrNull("rating")?.takeIf { it != "0" },
                        year = yearOf(o.optStringOrNull("year") ?: o.optStringOrNull("releasedate")),
                        // Manche Anbieter liefern das Genre schon in der Liste, das hilft den Vorschlägen
                        genre = o.optStringOrNull("genre"),
                        added = o.optStringOrNull("added")?.toLongOrNull() ?: 0,
                    )
                }
                Kind.SERIES -> {
                    val id = o.optStringOrNull("series_id") ?: continue
                    Stream(
                        kind, id, name, o.optStringOrNull("cover"), category,
                        url = "",
                        plot = o.optStringOrNull("plot"),
                        rating = o.optStringOrNull("rating")?.takeIf { it != "0" },
                        backdrop = o.backdrop(),
                        genre = o.optStringOrNull("genre"),
                        year = yearOf(o.optStringOrNull("releaseDate") ?: o.optStringOrNull("release_date") ?: o.optStringOrNull("year")),
                        added = o.optStringOrNull("last_modified")?.toLongOrNull() ?: 0,
                    )
                }
            }
            out += stream
        }
        return out
    }

    fun vodInfo(id: String): VodInfo {
        val root = api("&action=get_vod_info&vod_id=${queryPart(id)}") as? JSONObject ?: return VodInfo()
        val info = root.optJSONObject("info") ?: return VodInfo()
        return VodInfo(
            plot = info.optStringOrNull("plot") ?: info.optStringOrNull("description"),
            genre = info.optStringOrNull("genre"),
            year = yearOf(info.optStringOrNull("releasedate") ?: info.optStringOrNull("year")),
            duration = info.optStringOrNull("duration"),
            cover = info.optStringOrNull("movie_image") ?: info.optStringOrNull("cover_big"),
            backdrop = info.backdrop(),
            cast = info.optStringOrNull("cast") ?: info.optStringOrNull("actors"),
            director = info.optStringOrNull("director"),
            rating = info.optStringOrNull("rating")?.takeIf { it != "0" },
            trailer = info.optStringOrNull("youtube_trailer"),
            tmdbId = info.optStringOrNull("tmdb_id"),
        )
    }

    fun seriesInfo(seriesId: String): SeriesInfo {
        val root = api("&action=get_series_info&series_id=${queryPart(seriesId)}") as? JSONObject
            ?: throw IOException(t("Serie nicht gefunden."))
        val info = root.optJSONObject("info")
        val seasons = sortedMapOf<Int, MutableList<Episode>>()

        fun add(seasonKey: Int, e: JSONObject) {
            val id = e.optStringOrNull("id") ?: return
            val season = e.optStringOrNull("season")?.toIntOrNull() ?: seasonKey
            val details = e.optJSONObject("info")
            seasons.getOrPut(season) { mutableListOf() } += Episode(
                id = id,
                season = season,
                number = e.optStringOrNull("episode_num")?.toIntOrNull() ?: 0,
                title = e.optStringOrNull("title") ?: "Folge",
                url = streamUrl("series", id, e.optStringOrNull("container_extension") ?: "mp4"),
                plot = details?.optStringOrNull("plot"),
                image = details?.optStringOrNull("movie_image"),
                duration = details?.optStringOrNull("duration"),
            )
        }

        // Je nach Server ein Objekt {"1": [...]} oder eine Liste von Listen
        when (val episodes = root.opt("episodes")) {
            is JSONObject -> for (key in episodes.keys()) {
                val arr = episodes.optJSONArray(key) ?: continue
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(key.toIntOrNull() ?: 0, it) }
            }
            is JSONArray -> for (i in 0 until episodes.length()) {
                when (val inner = episodes.opt(i)) {
                    is JSONArray -> for (j in 0 until inner.length()) inner.optJSONObject(j)?.let { add(0, it) }
                    is JSONObject -> add(0, inner)
                }
            }
        }
        return SeriesInfo(
            plot = info?.optStringOrNull("plot"),
            cover = info?.optStringOrNull("cover"),
            seasons = seasons.mapValues { (_, list) -> list.sortedBy { it.number } },
            backdrop = info?.backdrop(),
            genre = info?.optStringOrNull("genre"),
            cast = info?.optStringOrNull("cast"),
            director = info?.optStringOrNull("director"),
            year = yearOf(info?.optStringOrNull("releaseDate") ?: info?.optStringOrNull("release_date")),
            trailer = info?.optStringOrNull("youtube_trailer"),
            tmdbId = info?.optStringOrNull("tmdb_id") ?: info?.optStringOrNull("tmdb"),
        )
    }

    fun shortEpg(streamId: String): List<EpgEntry> = epg("get_short_epg", streamId, "&limit=8")

    /** Ganzes Programm eines Senders samt vergangener Sendungen. */
    fun fullEpg(streamId: String): List<EpgEntry> = epg("get_simple_data_table", streamId, "")

    fun catchupUrl(streamId: String, start: Long, end: Long): String {
        val z = zone ?: runCatching { login() }.let { zone } ?: ZoneOffset.UTC
        return "$base/timeshift/${pathPart(username)}/${pathPart(password)}/${Catchup.xtreamPath(start, end, z)}/$streamId.ts"
    }

    private fun epg(action: String, streamId: String, extra: String): List<EpgEntry> {
        val root = api("&action=$action&stream_id=${queryPart(streamId)}$extra") as? JSONObject ?: return emptyList()
        val arr = root.optJSONArray("epg_listings") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val start = o.optStringOrNull("start_timestamp")?.toLongOrNull() ?: return@mapNotNull null
            val end = o.optStringOrNull("stop_timestamp")?.toLongOrNull() ?: start
            EpgEntry(
                title = decodeMaybeBase64(o.optString("title")),
                description = decodeMaybeBase64(o.optString("description")),
                start = start * 1000,
                end = end * 1000,
            )
        }.sortedBy { it.start }
    }

    private fun streamUrl(type: String, id: String, ext: String) =
        "$base/$type/${pathPart(username)}/${pathPart(password)}/$id.$ext"
}
