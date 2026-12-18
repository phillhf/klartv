package io.github.phillhf.iptv.data

/**
 * Bildqualität aus dem Namen: Anbieter schreiben sie meist dazu („Das Erste HD“, „Sky Cinema 4K“).
 * Für unterwegs im Mobilfunk: 4K erkennen und von einem Sender die kleinste Fassung finden.
 */
object Quality {
    private val UHD = Regex("(?i)(\\b4k\\b|\\buhd\\b|\\b2160[pi]?\\b|ultra[ -]?hd|ᵁᴴᴰ|⁴ᴷ)")
    private val FHD = Regex("(?i)(\\bfhd\\b|\\bfull[ -]?hd\\b|\\b1080[pi]?\\b|ᶠᴴᴰ)")
    private val HD = Regex("(?i)(\\bhd\\b|\\b720[pi]?\\b|ᴴᴰ|\\bhq\\b)")
    private val SD = Regex("(?i)(\\bsd\\b|\\b576[pi]?\\b|\\b480[pi]?\\b|\\blq\\b)")
    private val EXTRA = Regex("(?i)(\\bhevc\\b|\\bh\\.?26[45]\\b|\\b[56]0 ?fps\\b|\\braw\\b)")

    /** Sieht nach 4K aus: im Namen oder in der Kategorie. */
    fun isUhd(vararg texts: String?): Boolean = texts.any { it != null && UHD.containsMatchIn(it) }

    /** 1 = SD, 2 = ohne Angabe, 3 = HD, 4 = Full HD, 5 = 4K. */
    fun rank(name: String): Int = when {
        UHD.containsMatchIn(name) -> 5
        FHD.containsMatchIn(name) -> 4
        HD.containsMatchIn(name) -> 3
        SD.containsMatchIn(name) -> 1
        else -> 2
    }

    /** Name ohne Qualitätsangaben: Gleiches gehört zu einem Sender. Länderkürzel bleiben, AT und DE sind verschiedene Sender. */
    fun family(name: String): String {
        var n = name
        for (r in listOf(UHD, FHD, HD, SD, EXTRA)) n = r.replace(n, " ")
        return n.lowercase()
            .replace(Regex("[\\[(][^\\])]*[\\])]"), " ")
            .replace(Regex("[^\\p{L}\\p{N}+]+"), " ")
            .trim()
    }

    /** Für jeden Sender alle Fassungen, nach Name ohne Qualität. Nur Familien mit mehr als einer Fassung. */
    fun families(channels: List<Stream>): Map<String, List<Stream>> =
        channels.groupBy { family(it.name) }.filter { (k, v) -> k.isNotEmpty() && v.size > 1 }

    /** Die kleinste Fassung von [s], oder [s] selbst, wenn es keine kleinere gibt. */
    fun smallest(s: Stream, families: Map<String, List<Stream>>): Stream {
        val variants = families[family(s.name)] ?: return s
        val own = rank(s.name)
        val best = variants.minByOrNull { rank(it.name) } ?: return s
        return if (rank(best.name) < own) best else s
    }
}
