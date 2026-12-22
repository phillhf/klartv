package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenSearchTest {
    private val list = listOf("RTL2 HD", "RTL HD", "Star Wars: Andor", "Star Trek", "Das Erste", "Die große Reise", "Spider-Man")
        .mapIndexed { i, n -> Stream(id = "$i", kind = Kind.MOVIE, name = n, url = "", logo = null, categoryId = "c") }

    private fun find(text: String, limit: Int = 60) = SpokenSearch.filter(list, text, limit).map { it.name }

    @Test
    fun ignoresPunctuationAndSpaces() {
        assertEquals(listOf("RTL2 HD"), find("rtl 2"))
        assertEquals(listOf("Star Wars: Andor"), find("Star Wars Andor"))
        assertEquals(listOf("Spider-Man"), find("spiderman"))
        assertEquals(listOf("Spider-Man"), find("Spider Man"))
        assertEquals(listOf("Die große Reise"), find("grosse reise"))
    }

    @Test
    fun everyWordCounts() {
        assertEquals(emptyList<String>(), find("Star Wars Trek"))
        assertEquals(emptyList<String>(), find(" - "))
        assertEquals(1, find("star", limit = 1).size)
    }
}
