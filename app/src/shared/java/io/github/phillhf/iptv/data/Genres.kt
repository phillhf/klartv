package io.github.phillhf.iptv.data

/**
 * Filme und Serien nach Genre statt nach den Kategorien des Anbieters (die oft nach Streamingdienst
 * sortiert sind). Vorne stehen die persönlichen Vorschläge, dann „Alle“, dann die Genres nach Größe.
 * Ein Titel mit mehreren Genres steht in jedem davon.
 */
object Genres {
    const val SIMILAR = "*similar"
    const val PERSON = "*person"
    const val PREFIX = "g:"
    const val OTHER = "g:*"

    /** Kleinere Genres lohnen keine eigene Zeile, ihre Titel stehen unter „Weitere“. */
    const val MIN_SIZE = 3

    class View(val categories: List<Category>, private val lists: Map<String, List<Stream>>) {
        fun items(id: String): List<Stream> = lists[id].orEmpty()

        /** Ohne mindestens zwei Genres taugt die Ansicht nichts (z. B. bei M3U-Listen ohne Genre). */
        val hasGenres: Boolean get() = categories.count { it.id.startsWith(PREFIX) && it.id != OTHER } >= 2
    }

    /** Ein Eintrag der vorderen, persönlichen Gruppen: Kennung, Name und Titel. */
    data class Personal(val id: String, val name: String, val items: List<Stream>)

    /**
     * [categoryNames]: Namen der Anbieter-Kategorien. Heißt eine Kategorie nach einem Genre
     * („DE | Action“, „Horrorfilme“), gilt das für alles darin, auch wenn die Liste selbst kein Genre nennt.
     */
    fun build(
        streams: List<Stream>,
        personal: List<Personal>,
        allName: String,
        otherName: String,
        categoryNames: Map<String, String> = emptyMap(),
    ): View {
        val names = LinkedHashMap<String, String>()
        val members = HashMap<String, MutableList<Stream>>()
        val tagsOf = HashMap<String, List<String>>()
        val fromCategory = HashMap<String, List<String>>()
        for (s in streams) {
            val inName = fromCategory.getOrPut(s.categoryId) { known(categoryNames[s.categoryId]) }
            val tags = (split(s.genre).map { known(it).singleOrNull() ?: it } + inName).distinctBy { it.lowercase() }
            tagsOf[s.key] = tags.map { it.lowercase() }
            for (tag in tags) {
                val id = tag.lowercase()
                names.getOrPut(id) { tag }
                members.getOrPut(id) { ArrayList() } += s
            }
        }
        val big = members.filterValues { it.size >= MIN_SIZE }.keys
        val ordered = big.sortedWith(compareByDescending<String> { members[it]!!.size }.thenBy { names[it]!!.lowercase() })

        val categories = ArrayList<Category>()
        val lists = HashMap<String, List<Stream>>()
        personal.filter { it.items.isNotEmpty() }.forEach {
            categories += Category(it.id, it.name)
            lists[it.id] = it.items
        }
        categories += Category(Catalog.ALL, allName)
        lists[Catalog.ALL] = streams
        ordered.forEach { id ->
            categories += Category(PREFIX + id, names[id]!!)
            lists[PREFIX + id] = members[id]!!
        }
        val rest = streams.filter { s -> tagsOf[s.key].orEmpty().none { it in big } }
        if (rest.isNotEmpty()) {
            categories += Category(OTHER, otherName)
            lists[OTHER] = rest
        }
        return View(categories, lists)
    }

    /** Bekannte Genres unter einheitlichem (deutschem) Namen; angezeigt wird die Übersetzung. */
    private val KNOWN: List<Pair<String, List<String>>> = listOf(
        "Action" to listOf("action"),
        "Abenteuer" to listOf("abenteuer", "adventure"),
        "Animation" to listOf("animation", "anime", "zeichentrick", "animiert", "animated"),
        "Komödie" to listOf("komödie", "komoedie", "komodie", "comedy", "komödien"),
        "Krimi" to listOf("krimi", "crime"),
        "Drama" to listOf("drama", "dramen"),
        "Dokumentation" to listOf("doku", "dokus", "dokumentation", "dokumentarfilm", "documentary", "documentaries"),
        "Familie" to listOf("familie", "familien", "family"),
        "Fantasy" to listOf("fantasy"),
        "Historie" to listOf("historie", "history", "historisch", "historienfilm"),
        "Horror" to listOf("horror"),
        "Kinder" to listOf("kinder", "kids", "kinderfilme"),
        "Musik" to listOf("musik", "music", "musical"),
        "Mystery" to listOf("mystery"),
        "Liebesfilm" to listOf("romanze", "romance", "romantik", "romantisch", "liebesfilm", "liebesfilme"),
        "Science-Fiction" to listOf("science", "sci", "scifi", "science-fiction"),
        "Thriller" to listOf("thriller"),
        "Krieg" to listOf("krieg", "kriegsfilm", "kriegsfilme", "war"),
        "Western" to listOf("western"),
        "Sport" to listOf("sport", "sports"),
        "Biografie" to listOf("biografie", "biographie", "biography", "biopic"),
        "Reality" to listOf("reality"),
        "Weihnachten" to listOf("weihnachten", "weihnachts", "weihnachtsfilme", "christmas", "xmas"),
    )

    /** Genres, die in einem Namen stecken: „DE | Action & Abenteuer“ → Action, Abenteuer. */
    fun known(text: String?): List<String> {
        val words = text.orEmpty().lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return KNOWN.filter { (_, keys) ->
            words.any { w -> keys.any { k -> w == k || (k.length >= 5 && w.startsWith(k)) } }
        }.map { it.first }
    }

    /** „Action, Abenteuer“, „Drama / Thriller“, „Action & Adventure“ → einzelne Genres, schön geschrieben. */
    fun split(text: String?): List<String> = text.orEmpty()
        .split(',', '/', '|', '&', ';')
        .map { it.trim().trim('-', '.', '·').trim() }
        .filter { it.length > 1 && it.any(Char::isLetter) }
        .map { it.replaceFirstChar(Char::uppercaseChar) }
        .distinctBy { it.lowercase() }
}
