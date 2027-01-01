package io.github.phillhf.iptv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.trackselection.ExoTrackSelection

/**
 * Sammelt bei Filmen und Folgen nach einem Aussetzer mehr Vorrat, bevor es weitergeht. ExoPlayer spielt sonst
 * schon mit 2 s weiter und stockt bei zu langsamer Leitung alle paar Sekunden wieder. Stockt es bald erneut, sammelt
 * er jedes Mal mehr. Start und Spulen bleiben schnell.
 *
 * Außerdem bleibt der Vorrat unter [maxBytes]: ExoPlayer nimmt sich sonst bis zu 144 MB, auch wenn Android der App
 * insgesamt nur 192 MB gibt. Dann räumt Android ständig auf, das Laden stockt oder die Wiedergabe bricht ab.
 */
@OptIn(UnstableApi::class)
class PatientLoadControl(
    private val maxBytes: Int = bufferLimit(Runtime.getRuntime().maxMemory()),
    private val clock: () -> Long = System::currentTimeMillis,
) : DefaultLoadControl() {
    /** Für Filme und Folgen einschalten; bei Live würde das Bild mit jedem Aussetzer weiter zurückfallen. */
    @Volatile var patient = false

    @Volatile private var loading = true

    private val stalls = ArrayDeque<Long>()
    private var stalled = false

    @Deprecated("Ruft ExoPlayer je nach Fassung noch auf")
    override fun calculateTargetBufferBytes(trackSelectionArray: Array<out ExoTrackSelection?>): Int =
        @Suppress("DEPRECATION") super.calculateTargetBufferBytes(trackSelectionArray).coerceAtMost(maxBytes)

    override fun calculateTargetBufferBytes(parameters: LoadControl.Parameters, trackSelectionArray: Array<out ExoTrackSelection?>): Int =
        super.calculateTargetBufferBytes(parameters, trackSelectionArray).coerceAtMost(maxBytes)

    /** So viel Vorrat muss nach dem laufenden Aussetzer da sein. */
    private fun neededUs(): Long {
        val now = clock()
        if (!stalled) {
            stalled = true
            stalls.addLast(now)
        }
        while (stalls.isNotEmpty() && now - stalls.first() > STALL_WINDOW_MS) stalls.removeFirst()
        return AFTER_STALL_US[(stalls.size - 1).coerceIn(AFTER_STALL_US.indices)]
    }

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        super.shouldContinueLoading(parameters).also { loading = it }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (!parameters.rebuffering) stalled = false
        val needed = if (patient && parameters.rebuffering) neededUs() else 0L
        if (!super.shouldStartPlayback(parameters)) return false
        // Lädt der Player nicht weiter (Speicher voll), würde Warten nie enden
        val enough = !loading || Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed) >= needed
        if (enough) stalled = false
        return enough
    }

    companion object {
        /** Erster, zweiter und jeder weitere Aussetzer innerhalb von [STALL_WINDOW_MS]. */
        val AFTER_STALL_US = longArrayOf(12_000_000L, 24_000_000L, 40_000_000L)
        const val STALL_WINDOW_MS = 15 * 60_000L

        /** Höchstens 30 % des Speichers, den Android der App gibt; der Rest gehört Listen und Bildern. */
        fun bufferLimit(heapBytes: Long): Int =
            (heapBytes * 3 / 10).coerceIn(MIN_BYTES, DEFAULT_MUXED_BUFFER_SIZE.toLong()).toInt()

        private const val MIN_BYTES = 24L * 1024 * 1024
    }
}

/**
 * Misst, wie schnell Daten aus dem Netz kommen. Es zählt nur die Zeit, in der wirklich gelesen wird:
 * Bei vollem Puffer macht der Player Pausen, die sonst wie eine langsame Leitung aussähen.
 */
class LoadMeter(private val nanos: () -> Long = System::nanoTime) {
    private class Slice(var time: Long = 0, var bytes: Long = 0)

    private val slices = ArrayDeque<Slice>()
    private var time = 0L
    private var bytes = 0L
    private var reading = 0
    private var mark = 0L

    @Synchronized
    fun begin() {
        if (reading++ == 0) mark = nanos()
    }

    @Synchronized
    fun end(count: Int) {
        val now = nanos()
        val took = now - mark
        mark = now
        reading--
        val slice = slices.lastOrNull()?.takeIf { it.time < SLICE_NS } ?: Slice().also { slices.addLast(it) }
        slice.time += took
        slice.bytes += count.coerceAtLeast(0)
        time += took
        bytes += count.coerceAtLeast(0)
        while (slices.size > 1 && time - slices.first().time >= WINDOW_NS) {
            val old = slices.removeFirst()
            time -= old.time
            bytes -= old.bytes
        }
    }

    @Synchronized
    fun reset() {
        slices.clear()
        time = 0
        bytes = 0
        if (reading > 0) mark = nanos()
    }

    /** Tempo der letzten rund fünf Sekunden Ladezeit in kbit/s, -1 = noch nichts Brauchbares gemessen. */
    @Synchronized
    fun kbps(): Int {
        // Eine gerade hängende Leseanfrage zählt mit, sonst sähe eine stehende Leitung schnell aus
        val t = time + if (reading > 0) nanos() - mark else 0L
        return if (t < MIN_NS) -1 else (bytes * 8_000_000.0 / t).toInt()
    }

    private companion object {
        const val SLICE_NS = 500_000_000L
        const val WINDOW_NS = 5_000_000_000L
        const val MIN_NS = 100_000_000L
    }
}

/** Reicht alles an [inner] weiter und misst dabei das Tempo. */
@OptIn(UnstableApi::class)
class MeteredDataSource(private val inner: DataSource, private val meter: LoadMeter) : DataSource {
    class Factory(private val inner: DataSource.Factory, private val meter: LoadMeter) : DataSource.Factory {
        override fun createDataSource(): DataSource = MeteredDataSource(inner.createDataSource(), meter)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        meter.begin()
        var n = 0
        try {
            n = inner.read(buffer, offset, length)
            return n
        } finally {
            meter.end(n)
        }
    }

    override fun open(dataSpec: DataSpec): Long = inner.open(dataSpec)

    override fun addTransferListener(transferListener: TransferListener) = inner.addTransferListener(transferListener)

    override fun getUri(): Uri? = inner.uri

    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders

    override fun close() = inner.close()
}
