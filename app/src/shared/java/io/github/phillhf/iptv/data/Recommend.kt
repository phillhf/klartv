package io.github.phillhf.iptv.data

/** Genre, Besetzung und Regie eines Titels, soweit bekannt. */
data class TasteMeta(val genre: String? = null, val cast: String? = null, val director: String? = null) {
    val isEmpty: Boolean get() = genre.isNullOrBlank() && cast.isNullOrBlank() && director.isNullOrBlank()
}

/**
 * Vorschläge aus dem eigenen Verlauf des Profils. Alles wird auf dem Gerät berechnet: aus Kategorien,
 * Genres, Besetzung und Bewertung dessen, was geschaut, angefangen oder gemerkt wurde.
 */
object Recommend {
    /** Kategorie „Für dich“ bei Filmen und Serien. */
    const val FOR_YOU = "*foryou"

    data class Signals(
        /** Film- oder Serienschlüssel → wie sehr gemocht. */
        val liked: Map<String, Double>,
        /** Zuletzt Geschautes zuerst, für „Weil du … geschaut hast“. */
        val recentOrder: List<String>,
        /** Nicht vorschlagen: schon gesehen, angefangen oder gemerkt. */
        val exclude: Set<String>,
    ) {
        val isEmpty: Boolean get() = liked.isEmpty()
    }

    data class Result(
        val forYou: Map<Kind, List<Stream>> = emptyMap(),
        /** false = noch kein Verlauf, dann stehen in [forYou] gut bewertete Titel. */
        val basedOnHistory: Boolean = false,
        val seed: Stream? = null,
        val similar: List<Stream> = emptyList(),
        val person: String? = null,
        val withPerson: List<Stream> = emptyList(),
    ) {
        /** Filme und Serien abwechselnd, für die Startseite. */
        fun mixed(count: Int = 30): List<Stream> {
            val a = forYou[Kind.MOVIE].orEmpty()
            val b = forYou[Kind.SERIES].orEmpty()
            val out = ArrayList<Stream>()
            var i = 0
            while (out.size < count && (i < a.size || i < b.size)) {
                if (i < a.size) out += a[i]
                if (i < b.size && out.size < count) out += b[i]
                i++
            }
            return out
        }

        companion object {
            val EMPTY = Result()
        }
    }

    private val MEDIA = listOf(Kind.MOVIE, Kind.SERIES)

    /** Was das Profil mag, aus Favoriten, Gesehenem, Angefangenem und zuletzt Geschautem. */
    fun signals(
        favorites: List<String>,
        recent: List<String>,
        watched: Collection<String>,
        continued: List<ContinueEntry>,
        seriesEpisodes: Map<String, List<String>>,
    ): Signals {
        val liked = LinkedHashMap<String, Double>()
        fun add(key: String, w: Double) {
            if (key.startsWith("MOVIE:") || key.startsWith("SERIES:")) liked[key] = (liked[key] ?: 0.0) + w
        }
        val media = recent.filter { it.startsWith("MOVIE:") || it.startsWith("SERIES:") }
        media.forEachIndexed { i, k -> add(k, (1.0 - i / 50.0).coerceAtLeast(0.3)) }
        continued.forEach { add(it.parentKey, 1.0) }
        favorites.forEach { add(it, 2.0) }
        watched.filter { it.startsWith("MOVIE:") }.takeLast(200).forEach { add(it, 1.5) }
        val seen = watched.toHashSet()
        seriesEpisodes.forEach { (series, eps) ->
            val n = eps.count { it in seen }
            if (n > 0) add(series, 1.0 + minOf(n, 10) * 0.1)
        }
        val order = (media + continued.map { it.parentKey }).distinct()
        val exclude = HashSet<String>(liked.keys)
        watched.filterTo(exclude) { it.startsWith("MOVIE:") }
        return Signals(liked, order, exclude)
    }

    fun tokens(text: String?): List<String> = text.orEmpty()
        .split(',', '/', '|', '&', ';')
        .map { it.trim().lowercase() }
        .filter { it.length > 1 }
        .distinct()

    fun people(meta: TasteMeta?): List<String> {
        meta ?: return emptyList()
        fun list(text: String?, n: Int) = text.orEmpty().split(',').map { it.trim() }.filter { it.length > 2 }.take(n)
        return (list(meta.cast, 6) + list(meta.director, 2)).distinct()
    }

    /** Titel zum Vergleichen: ohne Zusätze wie „DE |“ oder „(2021)“, nur Buchstaben und Ziffern. */
    fun normTitle(name: String): String = searchTitle(name).lowercase().filter { it.isLetterOrDigit() }

    /** Bewertung 0..1; Anbieter liefern mal 7.3, mal 73, mal „7,3“. */
    fun rating(s: Stream): Double {
        val r = s.rating?.replace(',', '.')?.toDoubleOrNull() ?: return 0.0
        val ten = if (r > 10) r / 10 else r
        return (ten / 10).coerceIn(0.0, 1.0)
    }

    /** Zuletzt Geschautes, das im Angebot noch vorhanden ist. */
    fun seeds(catalogs: Map<Kind, Catalog>, signals: Signals): List<Stream> =
        signals.recentOrder.mapNotNull { key -> MEDIA.firstNotNullOfOrNull { catalogs[it]?.byKey?.get(key) } }

    /** Die Person, die in mindestens zwei gemochten Titeln vorkommt, am stärksten gewichtet. */
    fun topPerson(catalogs: Map<Kind, Catalog>, signals: Signals, meta: (Stream) -> TasteMeta?): String? {
        val count = HashMap<String, Int>()
        val weight = HashMap<String, Double>()
        signals.liked.forEach { (key, w) ->
            val s = MEDIA.firstNotNullOfOrNull { catalogs[it]?.byKey?.get(key) } ?: return@forEach
            people(meta(s)).forEach { p ->
                count[p] = (count[p] ?: 0) + 1
                weight[p] = (weight[p] ?: 0.0) + w
            }
        }
        return weight.filterKeys { (count[it] ?: 0) >= 2 }.maxByOrNull { it.value }?.key
    }

    fun compute(
        catalogs: Map<Kind, Catalog>,
        signals: Signals,
        meta: (Stream) -> TasteMeta?,
        seed: Stream? = null,
        similarTitles: Set<String> = emptySet(),
        person: String? = null,
        personTitles: Set<String> = emptySet(),
        count: Int = 30,
    ): Result {
        if (catalogs.values.all { it.streams.isEmpty() }) return Result.EMPTY
        if (signals.isEmpty) {
            return Result(forYou = MEDIA.associateWith { k -> topRated(catalogs[k], count) }.filterValues { it.isNotEmpty() })
        }
        // Geschmack aufbauen
        val catWeight = HashMap<Kind, HashMap<String, Double>>()
        val genreWeight = HashMap<String, Double>()
        val personWeight = HashMap<String, Double>()
        signals.liked.forEach { (key, w) ->
            val kind = MEDIA.firstOrNull { catalogs[it]?.byKey?.containsKey(key) == true } ?: return@forEach
            val s = catalogs[kind]!!.byKey[key]!!
            val m = meta(s)
            catWeight.getOrPut(kind) { HashMap() }.merge(s.categoryId, w, Double::plus)
            tokens(m?.genre ?: s.genre).forEach { genreWeight.merge(it, w, Double::plus) }
            people(m).forEach { personWeight.merge(it, w, Double::plus) }
        }
        val maxGenre = genreWeight.values.maxOrNull() ?: 1.0
        val maxPerson = personWeight.values.maxOrNull() ?: 1.0

        val forYou = HashMap<Kind, List<Stream>>()
        for (kind in MEDIA) {
            val catalog = catalogs[kind] ?: continue
            val cats = catWeight[kind].orEmpty()
            val maxCat = cats.values.maxOrNull() ?: 1.0
            val newest = catalog.streams.maxOfOrNull { it.added } ?: 0L
            val scored = ArrayList<Pair<Double, Stream>>()
            for (s in catalog.streams) {
                if (s.key in signals.exclude) continue
                val m = meta(s)
                val cat = (cats[s.categoryId] ?: 0.0) / maxCat
                val genre = (tokens(m?.genre ?: s.genre).sumOf { genreWeight[it] ?: 0.0 } / maxGenre).coerceAtMost(1.5)
                val ppl = if (personWeight.isEmpty()) 0.0 else (people(m).sumOf { personWeight[it] ?: 0.0 } / maxPerson).coerceAtMost(1.0)
                if (cat + genre + ppl <= 0.0) continue
                val fresh = if (newest > 0 && s.added > 0 && newest - s.added < 90L * 86_400) 0.3 else 0.0
                scored += (3 * cat + 2.5 * genre + 1.5 * ppl + 0.8 * rating(s) + fresh) to s
            }
            scored.sortByDescending { it.first }
            forYou[kind] = spread(scored.map { it.second }, count)
        }
        // Wer noch kaum etwas einer Art geschaut hat, bekommt dort gut Bewertetes
        MEDIA.forEach { k -> if (forYou[k].isNullOrEmpty()) forYou[k] = topRated(catalogs[k], count, signals.exclude) }

        val similar = seed?.let { similar(catalogs[it.kind], it, signals.exclude, meta, similarTitles, count) }.orEmpty()
        val withPerson = person?.let { p ->
            MEDIA.flatMap { k -> catalogs[k]?.streams.orEmpty() }
                .filter { it.key !in signals.exclude && (normTitle(it.name) in personTitles || p in people(meta(it))) }
                .sortedByDescending { rating(it) }
                .take(count)
        }.orEmpty()
        return Result(
            forYou = forYou.filterValues { it.isNotEmpty() },
            basedOnHistory = true,
            seed = seed.takeIf { similar.size >= 4 },
            similar = if (similar.size >= 4) similar else emptyList(),
            person = person.takeIf { withPerson.size >= 4 },
            withPerson = if (withPerson.size >= 4) withPerson else emptyList(),
        )
    }

    /** Titel, die [seed] ähneln: gleiche Kategorie, gleiche Genres, gleiche Leute, von TMDB empfohlen. */
    fun similar(catalog: Catalog?, seed: Stream, exclude: Set<String>, meta: (Stream) -> TasteMeta?, titles: Set<String>, count: Int): List<Stream> {
        catalog ?: return emptyList()
        val seedMeta = meta(seed)
        val seedGenres = tokens(seedMeta?.genre ?: seed.genre).toSet()
        val seedPeople = people(seedMeta).toSet()
        val scored = ArrayList<Pair<Double, Stream>>()
        for (s in catalog.streams) {
            if (s.key == seed.key || s.key in exclude) continue
            val m = meta(s)
            var score = 0.0
            if (titles.isNotEmpty() && normTitle(s.name) in titles) score += 6.0
            if (s.categoryId == seed.categoryId) score += 2.0
            if (seedGenres.isNotEmpty()) {
                val g = tokens(m?.genre ?: s.genre).toSet()
                if (g.isNotEmpty()) score += 3.0 * g.intersect(seedGenres).size / (g union seedGenres).size
            }
            if (seedPeople.isNotEmpty()) score += 1.5 * minOf(2, people(m).count { it in seedPeople })
            if (score <= 0.0) continue
            scored += (score + 0.5 * rating(s)) to s
        }
        scored.sortByDescending { it.first }
        return spread(scored.map { it.second }, count)
    }

    private fun topRated(catalog: Catalog?, count: Int, exclude: Set<String> = emptySet()): List<Stream> {
        catalog ?: return emptyList()
        val list = catalog.streams.filter { it.key !in exclude && rating(it) >= 0.65 }
            .sortedWith(compareByDescending<Stream> { rating(it) }.thenByDescending { it.added })
        return spread(list, count)
    }

    /** Höchstens 40 % aus einer Kategorie, damit nicht eine einzige alles füllt. */
    private fun spread(list: List<Stream>, count: Int): List<Stream> {
        val cap = maxOf(4, (count * 0.4).toInt())
        val per = HashMap<String, Int>()
        val out = ArrayList<Stream>()
        val rest = ArrayList<Stream>()
        for (s in list) {
            if (out.size >= count) break
            val n = per[s.categoryId] ?: 0
            if (n < cap) {
                out += s
                per[s.categoryId] = n + 1
            } else if (rest.size < count) {
                rest += s
            }
        }
        // Gibt es nicht genug Vielfalt, lieber auffüllen als leer lassen
        if (out.size < count) out += rest.take(count - out.size)
        return out
    }
}
