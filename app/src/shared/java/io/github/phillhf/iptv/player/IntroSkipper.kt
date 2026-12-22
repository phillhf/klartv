package io.github.phillhf.iptv.player

import io.github.phillhf.iptv.PlayerUi
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.EpisodeRef
import io.github.phillhf.iptv.data.SkipIntro
import io.github.phillhf.iptv.data.SkipMark
import io.github.phillhf.iptv.data.SkipMarks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Zeigt während des Intros den Knopf zum Überspringen oder springt auf Wunsch von selbst. Gilt für beide Player. */
class IntroSkipper(
    private val ui: PlayerUi,
    private val scope: CoroutineScope,
    private val find: (EpisodeRef, Long) -> List<SkipMark> = SkipMarks::load,
    /** Von selbst gesprungen wird hierüber, damit der Player es melden kann. */
    private val onAuto: (Long) -> Unit,
) {
    private var job: Job? = null
    private var asked = false
    private var marks: List<SkipMark> = emptyList()

    /** Schon übersprungen: Wer zurückspult, will das Intro sehen. */
    private val done = HashSet<SkipMark>()

    /** Neuer Eintrag im Player. */
    fun reset() {
        job?.cancel()
        asked = false
        marks = emptyList()
        done.clear()
        ui.skipTo = null
    }

    /** Alle halbe Sekunde, nachdem Position und Länge aktualisiert sind. */
    fun tick() {
        val ref = ui.item?.episode
        val mode = AppSettings.skipIntro
        if (ref == null || mode == SkipIntro.OFF) {
            ui.skipTo = null
            return
        }
        // Erst mit bekannter Länge fragen, sie entscheidet über die Schnittfassung
        if (!asked && ui.duration > 0) {
            asked = true
            val duration = ui.duration
            val known = ui.item?.intro.orEmpty().filter { it.end < duration }
            if (known.isNotEmpty()) marks = known else job = scope.launch { marks = withContext(Dispatchers.IO) { find(ref, duration) } }
        }
        // Kurz vor Schluss lohnt der Sprung nicht mehr; so blitzt der Knopf nach dem Springen auch nicht noch einmal auf
        val mark = marks.firstOrNull { ui.position >= it.start && ui.position < it.end - TAIL_MS }
        if (mark != null && mode == SkipIntro.AUTO && ui.playing && !ui.buffering && done.add(mark)) {
            ui.skipTo = null
            onAuto(mark.end)
            return
        }
        ui.skipTo = mark?.end
    }

    private companion object {
        const val TAIL_MS = 2_000L
    }
}
