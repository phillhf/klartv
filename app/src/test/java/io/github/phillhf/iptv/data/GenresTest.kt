package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenresTest {
    private fun film(id: Int, genre: String?) =
        Stream(Kind.MOVIE, "$id", "Film $id", null, "netflix", "", genre = genre)

    @Test
    fun splitsAndNormalizes() {
        assertEquals(listOf("Action", "Adventure"), Genres.split("action & Adventure"))
        assertEquals(listOf("Drama", "Thriller"), Genres.split("Drama / Thriller, drama"))
        assertEquals(emptyList<String>(), Genres.split(null))
    }

    @Test
    fun personalFirstThenGenresBySize() {
        val films = (1..5).map { film(it, "Drama") } + (6..8).map { film(it, "Komödie, Drama") } + film(9, "Western") + film(10, null)
        val view = Genres.build(
            films,
            listOf(Genres.Personal("*foryou", "Für dich", films.take(2)), Genres.Personal("*similar", "Weil …", emptyList())),
            allName = "Alle",
            otherName = "Weitere",
        )
        assertEquals(listOf("Für dich", "Alle", "Drama", "Komödie", "Weitere"), view.categories.map { it.name })
        assertEquals(8, view.items("g:drama").size)
        assertEquals(3, view.items("g:komödie").size)
        // Western ist zu klein für eine eigene Gruppe, ohne Genre landet auch unter „Weitere“
        assertEquals(listOf("9", "10"), view.items(Genres.OTHER).map { it.id })
        assertEquals(10, view.items(Catalog.ALL).size)
        assertTrue(view.hasGenres)
    }

    @Test
    fun withoutGenresTheViewIsUseless() {
        val view = Genres.build((1..20).map { film(it, null) }, emptyList(), "Alle", "Weitere")
        assertFalse(view.hasGenres)
    }

    @Test
    fun genreFromCategoryNameAndSynonyms() {
        val action = (1..3).map { Stream(Kind.MOVIE, "a$it", "A $it", null, "7", "") }
        val comedy = (1..3).map { Stream(Kind.MOVIE, "c$it", "C $it", null, "netflix", "", genre = "Comedy") }
        val view = Genres.build(action + comedy, emptyList(), "Alle", "Weitere", mapOf("7" to "DE | Actionfilme", "netflix" to "DE | Netflix"))
        assertEquals(listOf("Alle", "Action", "Komödie"), view.categories.map { it.name })
        assertEquals(listOf("Science-Fiction"), Genres.known("|DE| Sci-Fi"))
        assertEquals(emptyList<String>(), Genres.known("Warner Bros"))
    }
}
