package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendTest {
    private fun movie(id: String, name: String, cat: String, genre: String? = null, rating: String? = null) =
        Stream(Kind.MOVIE, id, name, null, cat, "", genre = genre, rating = rating)

    private fun series(id: String, name: String, cat: String, genre: String? = null, rating: String? = null) =
        Stream(Kind.SERIES, id, name, null, cat, "", genre = genre, rating = rating)

    private val movies = Catalog.build(
        listOf(Category("krimi", "Krimi"), Category("kids", "Kinder"), Category("doku", "Doku")),
        listOf(
            movie("1", "Der stille Zeuge", "krimi", "Krimi, Thriller", "7.5"),
            movie("2", "Nachtschicht", "krimi", "Krimi", "6.9"),
            movie("3", "Tatort Hafen", "krimi", "Krimi, Drama", "8.1"),
            movie("4", "Kalte Spur", "doku", "Thriller", "7.0"),
            movie("5", "Bärenbande", "kids", "Animation", "9.5"),
            movie("6", "Die Schneekönigin", "kids", "Animation", "9.0"),
            movie("7", "Wale im Eis", "doku", "Dokumentation", "8.8"),
        ),
    )
    private val shows = Catalog.build(
        listOf(Category("s-krimi", "Krimiserien"), Category("s-kids", "Kinderserien")),
        listOf(
            series("a", "Die Akte Nord", "s-krimi", "Krimi", "8.0"),
            series("b", "Kommissar Berg", "s-krimi", "Krimi, Drama", "7.2"),
            series("c", "Pip und Pop", "s-kids", "Animation", "9.9"),
        ),
    )
    private val catalogs = mapOf(Kind.MOVIE to movies, Kind.SERIES to shows)

    @Test
    fun krimiFanBekommtKrimisUndNichtsSchonGesehenes() {
        val signals = Recommend.signals(
            favorites = listOf("MOVIE:1"),
            recent = listOf("MOVIE:1", "SERIES:a"),
            watched = listOf("MOVIE:2"),
            continued = emptyList(),
            seriesEpisodes = emptyMap(),
        )
        val r = Recommend.compute(catalogs, signals, { null })
        assertTrue(r.basedOnHistory)
        val films = r.forYou[Kind.MOVIE].orEmpty().map { it.id }
        assertEquals("3", films.first())
        assertFalse("Gesehenes taucht nicht auf", "1" in films || "2" in films)
        // Thriller passt zum Genre, auch aus einer anderen Kategorie; Kinderfilme kommen nicht vor
        assertTrue("4" in films)
        assertFalse("5" in films || "6" in films)
        assertEquals(listOf("b"), r.forYou[Kind.SERIES].orEmpty().map { it.id })
        assertTrue(r.mixed().isNotEmpty())
    }

    @Test
    fun ohneVerlaufGibtEsGutBewertetes() {
        val r = Recommend.compute(catalogs, Recommend.signals(emptyList(), emptyList(), emptyList(), emptyList(), emptyMap()), { null })
        assertFalse(r.basedOnHistory)
        assertEquals("5", r.forYou[Kind.MOVIE]!!.first().id)
        assertEquals("c", r.forYou[Kind.SERIES]!!.first().id)
    }

    @Test
    fun weilDuGeschautHastNutztGenresUndTmdbTitel() {
        val signals = Recommend.signals(emptyList(), listOf("MOVIE:1"), emptyList(), emptyList(), emptyMap())
        val seed = Recommend.seeds(catalogs, signals).first()
        assertEquals("1", seed.id)
        val titles = setOf(Recommend.normTitle("Wale im Eis"))
        val r = Recommend.compute(catalogs, signals, { null }, seed = seed, similarTitles = titles)
        assertEquals(seed, r.seed)
        assertEquals("Von TMDB empfohlen steht vorn", "7", r.similar.first().id)
        assertTrue(r.similar.map { it.id }.containsAll(listOf("2", "3", "4")))
    }

    @Test
    fun mehrMitSchauspielerBrauchtZweiGemochteTitel() {
        val meta = mapOf(
            "MOVIE:1" to TasteMeta("Krimi", "Anna Berg, Max Ott"),
            "MOVIE:3" to TasteMeta("Krimi", "Anna Berg"),
            "MOVIE:4" to TasteMeta("Thriller", "Anna Berg"),
            "MOVIE:2" to TasteMeta("Krimi", "Anna Berg"),
            "SERIES:b" to TasteMeta("Krimi", "Anna Berg"),
            "MOVIE:7" to TasteMeta("Doku", "Anna Berg"),
        )
        val signals = Recommend.signals(emptyList(), listOf("MOVIE:1", "MOVIE:3"), emptyList(), emptyList(), emptyMap())
        val person = Recommend.topPerson(catalogs, signals) { meta[it.key] }
        assertEquals("Anna Berg", person)
        val r = Recommend.compute(catalogs, signals, { meta[it.key] }, person = person)
        assertEquals("Anna Berg", r.person)
        assertEquals(setOf("4", "2", "b", "7"), r.withPerson.map { it.id }.toSet())

        val one = Recommend.signals(emptyList(), listOf("MOVIE:4"), emptyList(), emptyList(), emptyMap())
        assertEquals(null, Recommend.topPerson(catalogs, one) { meta[it.key] })
    }

    @Test
    fun angefangeneSerieMitGesehenenFolgenZaehltAlsGemocht() {
        val signals = Recommend.signals(
            emptyList(), emptyList(), listOf("EP:a1"),
            listOf(ContinueEntry("EP:a2", "SERIES:a", "Die Akte Nord", null, null, "", 10, 100)),
            mapOf("SERIES:a" to listOf("EP:a1", "EP:a2")),
        )
        assertTrue("SERIES:a" in signals.liked)
        assertTrue("SERIES:a" in signals.exclude)
        assertEquals(listOf("SERIES:a"), signals.recentOrder)
    }

    @Test
    fun bewertungUndTitelVergleich() {
        assertEquals(0.73, Recommend.rating(movie("x", "x", "c", rating = "73")), 0.001)
        assertEquals(0.73, Recommend.rating(movie("x", "x", "c", rating = "7,3")), 0.001)
        assertEquals(Recommend.normTitle("Der Pate"), Recommend.normTitle("DE | Der Pate (1972) 4K"))
        assertEquals(listOf("krimi", "drama"), Recommend.tokens("Krimi / Drama, krimi"))
    }
}
