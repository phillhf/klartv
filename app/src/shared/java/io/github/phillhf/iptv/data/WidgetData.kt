package io.github.phillhf.iptv.data

import org.json.JSONArray
import org.json.JSONObject

/** Ein Lieblingssender im Widget, mit dem Programm der nächsten Zeit (nur Titel und Zeiten). */
data class WidgetChannel(val key: String, val name: String, val logo: String?, val programmes: List<EpgEntry>) {
    fun now(at: Long): EpgEntry? = programmes.firstOrNull { at >= it.start && at < it.end }
}

/** Was das Widget zeigt. Liegt als Kopie auf dem Gerät, denn das Widget läuft auch, wenn die App zu ist. */
data class WidgetData(val account: String, val channels: List<WidgetChannel>) {
    /** Wann sich die Anzeige als Nächstes ändert; null, wenn kein Programm bekannt ist. */
    fun nextChange(at: Long): Long? =
        channels.flatMap { c -> c.programmes.flatMap { listOf(it.start, it.end) } }.filter { it > at }.minOrNull()

    fun toJson(): String = JSONObject().put("account", account).put(
        "channels",
        JSONArray(
            channels.map { c ->
                JSONObject().put("key", c.key).put("name", c.name).put("logo", c.logo ?: "").put(
                    "programmes",
                    JSONArray(c.programmes.map { JSONObject().put("t", it.title).put("s", it.start).put("e", it.end) }),
                )
            },
        ),
    ).toString()

    companion object {
        /** So viele Sender passen höchstens ins Widget. */
        const val MAX = 8

        fun fromJson(text: String?): WidgetData? = runCatching {
            val o = JSONObject(text ?: return null)
            val list = o.getJSONArray("channels")
            WidgetData(
                o.getString("account"),
                (0 until list.length()).map { i ->
                    val c = list.getJSONObject(i)
                    val p = c.getJSONArray("programmes")
                    WidgetChannel(
                        c.getString("key"), c.getString("name"), c.optString("logo").ifEmpty { null },
                        (0 until p.length()).map { n -> p.getJSONObject(n).let { EpgEntry(it.getString("t"), "", it.getLong("s"), it.getLong("e")) } },
                    )
                },
            )
        }.getOrNull()
    }
}
