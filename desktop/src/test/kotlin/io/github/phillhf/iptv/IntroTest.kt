package io.github.phillhf.iptv

import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.EpisodeRef
import io.github.phillhf.iptv.data.SkipIntro
import io.github.phillhf.iptv.data.SkipMark
import io.github.phillhf.iptv.data.SkipMarks
import io.github.phillhf.iptv.player.IntroSkipper
import io.github.phillhf.iptv.transfer.Transfer
import io.github.phillhf.iptv.transfer.TransferState
import io.github.phillhf.iptv.transfer.TransferType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** „Intro überspringen“: Antworten der Datenbanken (echte Beispiele) und Verhalten im Player. */
class IntroTest {
    private val length = 2_900_000L
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val ref = EpisodeRef("Serie", "2008", "1396", 1, 2)
    private val ui = PlayerUi().apply {
        items = listOf(PlayItem("EP:1", "Serie – S1E2", "", live = false, episode = ref))
        playing = true
        buffering = false
    }
    private val jumps = mutableListOf<Long>()
    private var questions = 0

    @After
    fun clean() {
        scope.cancel()
        AppSettings.skipIntro = SkipIntro.BUTTON
    }

    private fun skipper() = IntroSkipper(ui, scope, { _, _ -> questions++; listOf(SkipMark(60_000, 95_000)) }) {
        jumps += it
        ui.position = it
    }

    /** Die Abfrage läuft nebenher; danach muss die Marke da sein. */
    private fun IntroSkipper.at(ms: Long): Long? {
        ui.position = ms
        tick()
        val end = System.currentTimeMillis() + 3_000
        while (questions == 0 && ui.duration > 0 && System.currentTimeMillis() < end) Thread.sleep(5)
        Thread.sleep(50)
        ui.position = ms
        tick()
        return ui.skipTo
    }

    @Test
    fun readsTheIntroDb() {
        val json = """{"tmdb_id":1396,"type":"tv","season":1,"episode":2,"intro":[{"start_ms":314499,"end_ms":331126}],"credits":[{"start_ms":2848809,"end_ms":null}]}"""
        assertEquals(listOf(SkipMark(314499, 331126)), SkipMarks.parseTheIntroDb(json, length))
        assertEquals(listOf(SkipMark(0, 40000)), SkipMarks.parseTheIntroDb("""{"intro":[{"start_ms":null,"end_ms":40000}]}""", length))
        assertEquals(emptyList<SkipMark>(), SkipMarks.parseTheIntroDb("""{"credits":[]}""", length))
    }

    @Test
    fun ignoresNonsense() {
        // leer, rückwärts, zu lang, hinter dem Ende
        for ((a, b) in listOf(0 to 0, 9000 to 8000, 0 to 900_000, 2_890_000 to 2_950_000)) {
            assertEquals(emptyList<SkipMark>(), SkipMarks.parseTheIntroDb("""{"intro":[{"start_ms":$a,"end_ms":$b}]}""", length))
        }
    }

    @Test
    fun readsIntroDb() {
        assertEquals(listOf(SkipMark(6000, 105000)), SkipMarks.parseIntroDb("""{"intro":{"start_ms":6000,"end_ms":105000,"confidence":1},"recap":null}""", length))
        assertEquals(emptyList<SkipMark>(), SkipMarks.parseIntroDb("""{"intro":null}""", length))
    }

    @Test
    fun buttonOnlyDuringTheIntro() {
        val s = skipper()
        assertNull("ohne Länge keine Frage", s.at(70_000))
        assertEquals(0, questions)
        ui.duration = length
        assertNull(s.at(10_000))
        assertEquals(95_000L, s.at(60_000))
        assertNull(s.at(94_000))
        assertEquals("nur einmal gefragt", 1, questions)
        assertEquals("nie von selbst", emptyList<Long>(), jumps)
        s.reset()
        assertNull(ui.skipTo)
    }

    @Test
    fun automaticJumpsOnceAndRespectsRewinding() {
        AppSettings.skipIntro = SkipIntro.AUTO
        ui.duration = length
        val s = skipper()
        s.at(61_000)
        assertEquals(listOf(95_000L), jumps)
        assertEquals("nach dem Zurückspulen nur der Knopf", 95_000L, s.at(65_000))
        assertEquals(1, jumps.size)
    }

    /** Heruntergeladen: Die mitgebrachten Zeiten gelten, gefragt wird niemand (geht also ohne Internet). */
    @Test
    fun downloadsBringTheirOwnTimes() {
        ui.items = listOf(PlayItem("FILE:1", "Serie – S1E2", "", live = false, local = true, episode = ref, intro = listOf(SkipMark(20_000, 50_000))))
        ui.duration = length
        val s = skipper()
        s.tick()
        ui.position = 30_000
        s.tick()
        assertEquals(50_000L, ui.skipTo)
        assertEquals(0, questions)
    }

    @Test
    fun downloadRemembersEpisodeAndTimes() {
        val x = Transfer(
            "id", TransferType.DOWNLOAD, "EP:1", "Serie – S1E2", null, null, "http://x/1.mkv", "/f.mkv", TransferState.DONE,
            episode = ref, intro = listOf(SkipMark(20_000, 50_000)),
        )
        val back = Transfer.fromJson(JSONObject(x.toJson().toString()))
        assertEquals(x, back)
        // Einträge älterer Versionen kennen beides nicht
        val old = Transfer.fromJson(JSONObject(x.copy(episode = null, intro = emptyList()).toJson().toString()))
        assertNull(old.episode)
        assertEquals(EpisodeRef("Die Akte Nord", null, null, 1, 3), SkipMarks.refFromTitle("Die Akte Nord – S1E3"))
        assertNull(SkipMarks.refFromTitle("Sternenstaub"))
    }

    @Test
    fun offAsksNobody() {
        AppSettings.skipIntro = SkipIntro.OFF
        ui.duration = length
        val s = skipper()
        ui.position = 61_000
        s.tick()
        Thread.sleep(100)
        assertNull(ui.skipTo)
        assertEquals(0, questions)
    }
}
