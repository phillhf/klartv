package io.github.phillhf.iptv.data

/**
 * Gesprochenes passt selten Zeichen für Zeichen: „RTL 2“ statt „RTL2“, „Star Wars Andor“ statt „Star Wars: Andor“.
 * Deshalb zählt hier nur, dass jedes gesagte Wort im Namen steckt, ohne Satzzeichen und Leerzeichen.
 */
object SpokenSearch {
    fun filter(streams: List<Stream>, spoken: String, limit: Int): List<Stream> {
        val words = spoken.split(' ', '-', ':', '.', ',').map { squeeze(it) }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val out = ArrayList<Stream>()
        for (s in streams) {
            val name = squeeze(s.name)
            if (words.all { name.contains(it) }) out += s
            if (out.size >= limit) break
        }
        return out
    }

    private fun squeeze(text: String): String = buildString(text.length) {
        for (c in text) if (c.isLetterOrDigit()) if (c == 'ß') append("ss") else append(c.lowercaseChar())
    }
}
