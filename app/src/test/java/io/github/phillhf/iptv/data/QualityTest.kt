package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityTest {
    private fun ch(id: String, name: String) = Stream(Kind.LIVE, id, name, null, "1", "http://x/$id.ts")

    @Test
    fun recognizesUhd() {
        assertTrue(Quality.isUhd("Avatar 4K"))
        assertTrue(Quality.isUhd("Film", "DE | UHD Filme"))
        assertTrue(Quality.isUhd("Dune (2160p)"))
        assertFalse(Quality.isUhd("Die 4 Kinder", "Kinder"))
        assertFalse(Quality.isUhd("Fantastic 4", null))
    }

    @Test
    fun picksSmallestVariantOfTheSameChannel() {
        val sd = ch("1", "DE: Das Erste SD")
        val hd = ch("2", "DE: Das Erste HD")
        val uhd = ch("3", "DE: Das Erste 4K")
        val at = ch("4", "AT: ORF 1 HD")
        val atPlain = ch("5", "AT: ORF 1")
        val other = ch("6", "DE: ZDF HD")
        val families = Quality.families(listOf(sd, hd, uhd, at, atPlain, other))
        assertSame(sd, Quality.smallest(uhd, families))
        assertSame(sd, Quality.smallest(hd, families))
        assertSame(sd, Quality.smallest(sd, families))
        assertSame(atPlain, Quality.smallest(at, families))
        // Nur eine Fassung: bleibt
        assertSame(other, Quality.smallest(other, families))
        assertEquals("de das erste", Quality.family("DE: Das Erste ᴴᴰ"))
    }
}
