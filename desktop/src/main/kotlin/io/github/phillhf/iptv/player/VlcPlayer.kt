package io.github.phillhf.iptv.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import io.github.phillhf.iptv.PlayItem
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.Http
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

/** Nimmt die Bilder von VLC entgegen und reicht immer nur das neueste an die Oberfläche weiter. */
class FrameSink(private val maxWidth: Int, private val maxHeight: Int) {
    private class Buffer(val memory: Memory, val width: Int, val height: Int)

    private var buffers: List<Buffer> = emptyList()
    private var writing = -1
    private var latest = -1
    private var image: Image? = null
    private var stale = false

    /** Zählt jedes Bild; Compose zeichnet neu, sobald sich die Zahl ändert. */
    var frame by mutableLongStateOf(0L)
        private set

    @Volatile
    var count = 0L
        private set

    val lock = object : LibVlc.LockCallback {
        override fun invoke(opaque: Pointer?, planes: Pointer): Pointer? = synchronized(this@FrameSink) {
            if (buffers.isEmpty()) return null
            writing = buffers.indices.first { it != latest }
            planes.setPointer(0, buffers[writing].memory)
            Pointer(writing + 1L)
        }
    }

    val display = object : LibVlc.DisplayCallback {
        override fun invoke(opaque: Pointer?, picture: Pointer?) {
            synchronized(this@FrameSink) {
                val i = Pointer.nativeValue(picture).toInt() - 1
                if (i !in buffers.indices) return
                latest = i
                stale = true
            }
            count++
            frame = count
        }
    }

    val setup = object : LibVlc.SetupCallback {
        override fun invoke(opaque: Pointer?, chroma: Pointer, width: Pointer, height: Pointer, pitches: Pointer, lines: Pointer): Int {
            var w = width.getInt(0)
            var h = height.getInt(0)
            if (w <= 0 || h <= 0) return 0
            // Decoder runden die Höhe auf 16 auf; die Zusatzzeilen gehören nicht zum Bild
            h = when (h) {
                1088, 1090 -> 1080
                736 -> 720
                544 -> 540
                else -> h
            }
            val scale = minOf(1f, maxWidth / w.toFloat(), maxHeight / h.toFloat())
            w = ((w * scale).roundToInt() / 2 * 2).coerceAtLeast(2)
            h = ((h * scale).roundToInt() / 2 * 2).coerceAtLeast(2)
            chroma.write(0, "RV32".toByteArray(Charsets.US_ASCII), 0, 4)
            width.setInt(0, w)
            height.setInt(0, h)
            pitches.setInt(0, w * 4)
            lines.setInt(0, h)
            synchronized(this@FrameSink) {
                latest = -1
                buffers = List(3) { Buffer(Memory(w * 4L * h + 64), w, h) }
            }
            return 1
        }
    }

    val cleanup = object : LibVlc.CleanupCallback {
        override fun invoke(opaque: Pointer?) {
            // Das letzte Bild bleibt stehen, bis das nächste kommt
        }
    }

    init {
        // Ein dauerhafter Java-Faden je VLC-Faden, sonst kostet jedes Bild einen neuen
        listOf(lock, display, setup, cleanup).forEach {
            Native.setCallbackThreadInitializer(it, CallbackThreadInitializer(true, false, "vlc-bild"))
        }
    }

    fun clear() {
        synchronized(this) {
            latest = -1
            stale = false
            image?.close()
            image = null
        }
        frame = ++count
    }

    /** Das aktuelle Bild, nur vom Zeichnen aus. */
    fun current(): Image? = synchronized(this) {
        if (stale && latest in buffers.indices) {
            stale = false
            val b = buffers[latest]
            val info = ImageInfo(b.width, b.height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            val next = Image.makeFromPixmap(Pixmap.make(info, Pointer.nativeValue(b.memory), b.width * 4))
            image?.close()
            image = next
        }
        image
    }
}

/** Ein VLC-Player. Befehle laufen der Reihe nach auf einem eigenen Faden, denn VLC wartet dabei auf das Netz. */
class VlcPlayer(maxWidth: Int = 1920, maxHeight: Int = 1080) {
    interface Listener {
        fun onReady() {}
        fun onBuffering(active: Boolean) {}
        fun onPlaying(playing: Boolean) {}
        fun onEnded() {}
        fun onError() {}
    }

    var listener: Listener? = null
    val sink = FrameSink(maxWidth, maxHeight)

    /** Seitenverhältnis laut Stream, 0 = wie das Bild. */
    var aspect by mutableFloatStateOf(0f)
        private set

    private val vlc = Vlc.lib
    /** Der VLC-Player. Hängt er beim Öffnen fest, kommt ein frischer an seine Stelle (siehe [replacePlayer]). */
    @Volatile
    private var player: Pointer = vlc.libvlc_media_player_new(Vlc.instance(Vlc.options())) ?: throw IllegalStateException("libVLC")
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "vlc-befehle").apply { isDaemon = true } }

    @Volatile
    private var released = false

    @Volatile
    private var textChosen = false

    @Volatile
    private var time = 0L

    @Volatile
    private var length = 0L

    @Volatile
    private var playing = false

    /** Gegen verspätete Ereignisse des vorigen Streams. */
    @Volatile
    private var ready = false
    private var ended = false
    private var speed = 1f
    private var volume = 1f

    private val events = listOf(
        Vlc.EVENT_BUFFERING, Vlc.EVENT_PLAYING, Vlc.EVENT_PAUSED, Vlc.EVENT_STOPPED, Vlc.EVENT_END, Vlc.EVENT_ERROR,
        Vlc.EVENT_TIME, Vlc.EVENT_LENGTH, Vlc.EVENT_VOUT, Vlc.EVENT_ES_ADDED,
    )

    /** Nummer des aktuellen VLC-Players; Meldungen eines ersetzten tragen eine alte und werden übergangen. */
    @Volatile
    private var playerId = 1L

    private val callback = object : LibVlc.EventCallback {
        override fun invoke(event: Pointer, data: Pointer?) {
            if (released || Pointer.nativeValue(data) != playerId) return
            when (event.getInt(0)) {
                Vlc.EVENT_BUFFERING -> {
                    buffered = event.getFloat(16)
                    val active = event.getFloat(16) < 100f
                    ui { listener?.onBuffering(active) }
                }
                Vlc.EVENT_PLAYING -> {
                    if (!ready) AppLog.info("Läuft nach ${since()} ms")
                    playing = true
                    command {
                        vlc.libvlc_media_player_set_rate(player, speed)
                        applyVolume()
                        vlc.libvlc_audio_set_delay(player, audioDelayMs * 1000L)
                    }
                    ui {
                        listener?.onBuffering(false)
                        listener?.onPlaying(true)
                        if (!ready) {
                            ready = true
                            listener?.onReady()
                        }
                    }
                }
                Vlc.EVENT_PAUSED, Vlc.EVENT_STOPPED -> {
                    playing = false
                    ui { listener?.onPlaying(false) }
                }
                Vlc.EVENT_TIME -> time = event.getLong(16)
                Vlc.EVENT_LENGTH -> length = event.getLong(16)
                Vlc.EVENT_VOUT -> command {
                    val a = Vlc.aspect(player)
                    ui { aspect = a }
                }
                // VLC schaltet als Standard markierte Untertitel von selbst ein
                Vlc.EVENT_ES_ADDED -> if (event.getInt(16) == Vlc.TRACK_TEXT && !textChosen) {
                    command { if (!textChosen) vlc.libvlc_video_set_spu(player, -1) }
                }
                // Meldungen des alten Films beim Wechsel gehören nicht zum neuen
                Vlc.EVENT_END -> if (!switching) {
                    if (!ready) AppLog.info("Ende ohne Bild nach ${since()} ms")
                    playing = false
                    ended = true
                    ui {
                        listener?.onPlaying(false)
                        listener?.onEnded()
                    }
                }
                Vlc.EVENT_ERROR -> if (!switching) {
                    AppLog.info("VLC meldet Fehler nach ${since()} ms")
                    // MKV, das gar nicht erst aufgeht: einmal mit dem anderen Leser versuchen, bevor es einen Fehler gibt
                    val c = current
                    if (!ready && !retried && c != null && c.first.url.substringBefore('?').endsWith(".mkv", true)) {
                        Thread { retryOtherReader("MKV ließ sich nicht öffnen") }.apply { isDaemon = true }.start()
                        return
                    }
                    playing = false
                    ended = true
                    ui { listener?.onError() }
                }
            }
        }
    }

    init {
        // VLC hält nur nackte Adressen: Bis zum Freigeben darf nichts davon aufgeräumt werden
        synchronized(alive) { alive += this }
        Native.setCallbackThreadInitializer(callback, CallbackThreadInitializer(true, false, "vlc-ereignis"))
        connect(player, playerId)
    }

    private fun connect(p: Pointer, id: Long) {
        vlc.libvlc_video_set_callbacks(p, sink.lock, null, sink.display, null)
        vlc.libvlc_video_set_format_callbacks(p, sink.setup, sink.cleanup)
        val manager = vlc.libvlc_media_player_event_manager(p)
        events.forEach { vlc.libvlc_event_attach(manager, it, callback, Pointer(id)) }
    }

    /**
     * VLC hängt beim Öffnen und lässt sich dann oft lange nicht stoppen. Statt darauf zu warten: einen frischen Player
     * nehmen und den alten nebenher wegräumen. Seine Meldungen kommen nicht mehr an.
     */
    private fun replacePlayer() {
        val old = player
        val fresh = vlc.libvlc_media_player_new(Vlc.instance(Vlc.options())) ?: return
        // Nicht abmelden: Das wartet auf laufende Meldungen des hängenden Players. Seine alte Nummer reicht.
        val id = playerId + 1
        connect(fresh, id)
        playerId = id
        player = fresh
        AppLog.info("VLC hängt, neuer Player; der alte wird im Hintergrund beendet")
        Thread({
            val t = System.currentTimeMillis()
            runCatching {
                vlc.libvlc_media_player_stop(old)
                vlc.libvlc_media_player_release(old)
            }
            AppLog.info("Alter Player beendet nach ${System.currentTimeMillis() - t} ms")
        }, "vlc-aufraeumen").apply { isDaemon = true }.start()
    }

    private fun ui(block: () -> Unit) = SwingUtilities.invokeLater { if (!released) block() }

    /**
     * Führt [block] auf dem Befehlsfaden aus, nie im Aufrufer. Wichtig in VLC-Meldungen: VLC ruft sie mit gesperrten
     * Innereien auf; wer dort selbst VLC aufruft (Untertitel aus, Lautstärke), blockiert VLC für immer. Bewusst nicht
     * „run“ genannt: Im Meldungsobjekt griff sonst Kotlins run und lief sofort.
     */
    private fun command(block: () -> Unit) {
        try {
            worker.execute { if (!released) block() }
        } catch (_: RejectedExecutionException) {
        }
    }

    /** Für das Protokoll: wann der aktuelle Stream gestartet wurde. */
    @Volatile
    private var loadedAt = 0L

    @Volatile
    private var buffered = 0f

    private fun since() = System.currentTimeMillis() - loadedAt

    /** Zwischen Wechselbeginn und Stopp des alten Films: dessen Ende- und Fehlermeldungen übergehen. */
    @Volatile
    private var switching = false

    /** Adresse, die VLC gerade öffnet (bei Filmen die des Vermittlers). */
    @Volatile
    private var address = ""

    /** Was gerade läuft, für einen zweiten Versuch mit dem anderen MKV-Leser. */
    @Volatile
    private var current: Triple<PlayItem, Long, Boolean>? = null

    @Volatile
    private var retried = false

    /**
     * MKV öffnet der eigene Leser von VLC; hängt er, versucht es der von FFmpeg (siehe [retryOtherReader]). Tests
     * wählen den Leser über klartv.mkvReader (ffmpeg oder vlc).
     */
    fun load(item: PlayItem, positionMs: Long) {
        val ffmpeg = when (System.getProperty("klartv.mkvReader")) {
            "vlc" -> false
            "ffmpeg" -> true
            else -> false
        }
        retried = false
        start(item, positionMs, ffmpeg)
    }

    /** Zweiter Versuch mit dem jeweils anderen MKV-Leser, höchstens einmal je Film. */
    private fun retryOtherReader(reason: String) {
        val (item, positionMs, ffmpeg) = current ?: return
        if (retried || released) return
        retried = true
        AppLog.info("$reason, neuer Versuch mit dem ${if (ffmpeg) "MKV-Leser von VLC" else "FFmpeg-Leser"}")
        start(item, positionMs, !ffmpeg)
    }

    private fun start(item: PlayItem, positionMs: Long, ffmpeg: Boolean) {
        current = Triple(item, positionMs, ffmpeg)
        // Hängt der Player noch beim Öffnen des vorigen Films, nicht auf ihn warten
        if (!ready && loadedAt > 0 && System.currentTimeMillis() - loadedAt > 5_000 && vlc.libvlc_media_player_get_state(player) == 1) {
            replacePlayer()
        }
        // Die Verbindung des vorigen Films sofort freigeben: Der Anbieter lässt oft nur eine zu. Was VLC daraufhin
        // für den alten Film meldet (Fehler, Ende), gehört nicht zum neuen.
        switching = true
        VodRelay.close(address)
        VlcLog.reset()
        val started = System.currentTimeMillis()
        loadedAt = started
        buffered = 0f
        val ext = item.url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").take(8)
        // Mit Titel, damit man den Film im Protokoll wiederfindet
        val name = listOfNotNull(item.title.takeIf { it.isNotBlank() }, item.subtitle?.takeIf { it.isNotBlank() }).joinToString(" – ")
        AppLog.info("Abspielen ${if (item.live) "live" else "Datei"} ${ext.ifEmpty { "-" }} „$name“: ${item.url}${if (positionMs > 0) " ab ${positionMs / 1000} s" else ""}${if (ffmpeg) " mit FFmpeg-Leser" else ""}")
        // Viele Anbieter erlauben nur eine Verbindung: Läuft gerade noch ein anderer Player (Vorschau, Kachel)?
        val others = synchronized(alive) { alive.filter { it !== this && it.playing } }
        if (others.isNotEmpty()) AppLog.info("Gleichzeitig laufen noch ${others.size} andere Player")
        // Bei Filmen und Serien die ersten 60 Sekunden genau mitschreiben: welche Anfragen VLC stellt
        if (!item.live) VlcLog.detailsUntil = started + 60_000
        // Kommt nach 30 Sekunden noch kein Bild, festhalten, wie weit VLC gekommen ist
        Thread {
            Thread.sleep(30_000)
            if (loadedAt == started && !ready && !released) AppLog.info("Nach 30 s noch kein Bild, Puffer ${buffered.toInt()} %")
        }.apply { isDaemon = true }.start()
        // Filme und Folgen: in der ersten Minute alle 5 Sekunden festhalten, wie weit VLC ist (gelesen, verarbeitet, Bilder)
        val mkv = ext.equals("mkv", true)
        if (!item.live) Thread {
            for (second in 5..60 step 5) {
                Thread.sleep(5_000)
                if (loadedAt != started || released) return@Thread
                AppLog.info("Status nach $second s: ${status()}")
                // Hängt VLC nach 15 s noch beim Öffnen einer MKV-Datei: noch einmal mit dem anderen Leser
                if (second == 15 && mkv && !ready && vlc.libvlc_media_player_get_state(player) == 1) {
                    retryOtherReader("MKV hängt beim Öffnen")
                    return@Thread
                }
            }
        }.apply { isDaemon = true }.start()
        time = positionMs.coerceAtLeast(0)
        length = 0
        ready = false
        ended = false
        textChosen = AppSettings.subtitlesOn
        lastStats = PlaybackStats()
        command {
            vlc.libvlc_media_player_stop(player)
            switching = false
            ready = false
            lastStats = PlaybackStats()
            // Filme und Folgen vom Anbieter über den Vermittler: immer nur eine Verbindung (siehe VodRelay)
            val target = if (relayed(item)) VodRelay.url(item.url) else item.url
            address = target
            val media = vlc.libvlc_media_new_location(Vlc.instance(Vlc.options()), target) ?: return@command
            vlc.libvlc_media_add_option(media, ":http-user-agent=${Http.USER_AGENT}")
            if (ffmpeg) vlc.libvlc_media_add_option(media, ":demux=avformat")
            if (positionMs > 0) vlc.libvlc_media_add_option(media, ":start-time=${positionMs / 1000}")
            vlc.libvlc_media_player_set_media(player, media)
            vlc.libvlc_media_release(media)
            vlc.libvlc_media_player_play(player)
        }
    }

    /** Nicht für Live-TV und nicht für Adressen auf diesem Rechner (Aufnahmen vom Netzlaufwerk). */
    private fun relayed(item: PlayItem): Boolean {
        if (item.live) return false
        val u = item.url.lowercase()
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        val host = runCatching { java.net.URI(item.url).host.orEmpty().lowercase() }.getOrDefault("")
        // Tests spielen einen Anbieter auf 127.0.0.1 nach
        if (System.getProperty("klartv.relayLocal") == "true") return host.isNotEmpty()
        return host.isNotEmpty() && host != "127.0.0.1" && host != "localhost" && host != "[::1]"
    }

    fun play() = command {
        if (ended) {
            // Nach Ende oder Fehler muss VLC das Medium neu anfangen
            ended = false
            vlc.libvlc_media_player_stop(player)
        }
        vlc.libvlc_media_player_play(player)
    }

    fun pause() = command { vlc.libvlc_media_player_set_pause(player, 1) }

    fun stop() {
        ready = false
        command { vlc.libvlc_media_player_stop(player) }
        sink.clear()
    }

    fun seekTo(ms: Long) {
        time = ms.coerceAtLeast(0)
        command { vlc.libvlc_media_player_set_time(player, ms.coerceAtLeast(0)) }
    }

    val positionMs: Long get() = time
    val durationMs: Long get() = length.coerceAtLeast(0)
    val isPlaying: Boolean get() = playing

    fun audioTracks(): List<Track> = Vlc.descriptions(vlc.libvlc_audio_get_track_description(player), vlc.libvlc_audio_get_track(player))

    fun textTracks(): List<Track> = Vlc.descriptions(vlc.libvlc_video_get_spu_description(player), vlc.libvlc_video_get_spu(player))

    fun selectAudio(id: String) = command { vlc.libvlc_audio_set_track(player, id.toInt()) }

    fun selectText(id: String?) {
        textChosen = id != null
        command { vlc.libvlc_video_set_spu(player, id?.toInt() ?: -1) }
    }

    fun addSubtitle(uri: String) {
        textChosen = true
        command { vlc.libvlc_media_player_add_slave(player, 0, uri, 1) }
    }

    fun setSpeed(value: Float) {
        speed = value
        command { vlc.libvlc_media_player_set_rate(player, value) }
    }

    /** Tonversatz in ms, positiv = Ton später. VLC vergisst ihn bei jedem neuen Medium, deshalb auch beim Abspielen setzen. */
    @Volatile private var audioDelayMs = 0

    fun setAudioDelay(ms: Int) {
        audioDelayMs = ms
        command { vlc.libvlc_audio_set_delay(player, ms * 1000L) }
    }

    /** 0..1 */
    fun setVolume(value: Float) {
        volume = value
        command { applyVolume() }
    }

    private fun applyVolume() {
        vlc.libvlc_audio_set_volume(player, (volume * 100).roundToInt().coerceIn(0, 100))
        vlc.libvlc_audio_set_mute(player, if (volume <= 0f) 1 else 0)
    }

    @Volatile
    private var lastStats = PlaybackStats()
    private val statsBuffer = Memory(64)

    /** Für das Protokoll: Zustand und Zähler von VLC in einer Zeile. */
    private fun status(): String = runCatching {
        val state = when (vlc.libvlc_media_player_get_state(player)) {
            0 -> "nichts"
            1 -> "öffnet"
            2 -> "puffert"
            3 -> "spielt"
            4 -> "pausiert"
            5 -> "gestoppt"
            6 -> "Ende"
            7 -> "Fehler"
            else -> "?"
        }
        val counts = vlc.libvlc_media_player_get_media(player)?.let { media ->
            try {
                val m = Memory(64)
                // libvlc_media_stats_t: gelesen (0), MKV-Leser (8), entschlüsselte Bilder (24) und Töne (28), gezeigt (32)
                if (vlc.libvlc_media_get_stats(media, m) != 0) {
                    "gelesen ${m.getInt(0) / 1024} KB, verarbeitet ${m.getInt(8) / 1024} KB, Bilder ${m.getInt(24)}, Töne ${m.getInt(28)}, gezeigt ${m.getInt(32)}"
                } else {
                    "keine Zahlen"
                }
            } finally {
                vlc.libvlc_media_release(media)
            }
        } ?: "kein Medium"
        val relay = VodRelay.describe(address)?.let { ", $it" }.orEmpty()
        "$state, $counts, Puffer ${buffered.toInt()} %, Zeit ${time / 1000} s$relay"
    }.getOrElse { "unbekannt (${it.message})" }

    /** Letzte bekannte Werte; holt im Hintergrund schon die nächsten. */
    fun stats(): PlaybackStats {
        command {
            val media = vlc.libvlc_media_player_get_media(player) ?: return@command
            try {
                // libvlc_media_stats_t: lauter 4-Byte-Felder, Datenrate in Byte je Millisekunde
                if (vlc.libvlc_media_get_stats(media, statsBuffer) != 0) {
                    val bitrate = (statsBuffer.getFloat(4) * 8000).toInt()
                    lastStats = PlaybackStats(
                        dropped = statsBuffer.getInt(36).toLong(),
                        shown = statsBuffer.getInt(32).toLong(),
                        bitrateKbps = bitrate.takeIf { it > 0 } ?: -1,
                    )
                }
            } finally {
                vlc.libvlc_media_release(media)
            }
        }
        return lastStats
    }

    fun release() {
        if (released) return
        listener = null
        // Die Verbindung zum Anbieter sofort freigeben, nicht erst wenn VLC fertig gestoppt hat
        VodRelay.close(address)
        worker.execute {
            released = true
            vlc.libvlc_media_player_stop(player)
            val manager = vlc.libvlc_media_player_event_manager(player)
            events.forEach { vlc.libvlc_event_detach(manager, it, callback, Pointer(playerId)) }
            vlc.libvlc_media_player_release(player)
            synchronized(alive) { alive -= this }
            SwingUtilities.invokeLater { sink.clear() }
        }
        worker.shutdown()
    }

    private companion object {
        val alive = HashSet<VlcPlayer>()
    }
}

/** Zeichnet das aktuelle Bild eines Players. */
@Composable
fun VlcVideo(player: VlcPlayer, scale: ScaleMode, modifier: Modifier = Modifier) {
    Canvas(modifier.clipToBounds()) {
        // Lesen genügt, damit bei jedem Bild neu gezeichnet wird
        if (player.sink.frame < 0) return@Canvas
        val image = player.sink.current() ?: return@Canvas
        val ratio = player.aspect.takeIf { it > 0.1f } ?: (image.width.toFloat() / image.height)
        val box = size.width / size.height
        val (w, h) = when (scale) {
            ScaleMode.STRETCH -> size.width to size.height
            ScaleMode.FIT -> if (ratio > box) size.width to size.width / ratio else size.height * ratio to size.height
            ScaleMode.ZOOM -> if (ratio > box) size.height * ratio to size.height else size.width to size.width / ratio
        }
        val x = (size.width - w) / 2
        val y = (size.height - h) / 2
        drawIntoCanvas {
            it.nativeCanvas.drawImageRect(
                image, Rect(0f, 0f, image.width.toFloat(), image.height.toFloat()), Rect.makeXYWH(x, y, w, h), SamplingMode.LINEAR, null, true,
            )
        }
    }
}
