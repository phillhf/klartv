package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetDataTest {
    private val data = WidgetData(
        "acc",
        listOf(
            WidgetChannel("LIVE:1", "Das Erste", "http://x/1.png", listOf(EpgEntry("Tagesschau", "", 1000, 2000), EpgEntry("Tatort", "", 2000, 5000))),
            WidgetChannel("LIVE:2", "ZDF", null, listOf(EpgEntry("heute", "", 500, 1500))),
            WidgetChannel("LIVE:3", "Ohne Programm", null, emptyList()),
        ),
    )

    @Test
    fun survivesStorage() {
        assertEquals(data, WidgetData.fromJson(data.toJson()))
        assertNull(WidgetData.fromJson(null))
        assertNull(WidgetData.fromJson("kaputt"))
    }

    @Test
    fun knowsWhatRunsAndWhenItChanges() {
        assertEquals("Tagesschau", data.channels[0].now(1999)?.title)
        assertEquals("Tatort", data.channels[0].now(2000)?.title)
        assertNull(data.channels[1].now(1500))
        assertEquals(1500L, data.nextChange(1000))
        assertEquals(5000L, data.nextChange(2000))
        assertNull(data.nextChange(5000))
    }
}
