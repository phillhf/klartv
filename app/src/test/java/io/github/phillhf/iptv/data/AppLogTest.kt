package io.github.phillhf.iptv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLogTest {
    @Test
    fun zugangsdatenWerdenUnkenntlich() {
        assertEquals(
            "http://host:8080/player_api.php?username=***&password=***&action=get_vod_streams",
            AppLog.clean("http://host:8080/player_api.php?username=max&password=geheim1&action=get_vod_streams"),
        )
        assertEquals("http://host/movie/***/***/123.mkv", AppLog.clean("http://host/movie/max/geheim1/123.mkv"))
        // So schreibt VLC die Adresse als Windows-Pfad
        assertEquals("""file='\\host:8080\movie\***\***\123.mkv'""", AppLog.clean("""file='\\host:8080\movie\max\geheim1\123.mkv'"""))
        assertEquals("http://***:***@host/list.m3u", AppLog.clean("http://max:geheim1@host/list.m3u"))
    }
}
