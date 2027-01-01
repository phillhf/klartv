package io.github.phillhf.iptv

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import io.github.phillhf.iptv.player.LoadMeter
import io.github.phillhf.iptv.player.MeteredDataSource
import io.github.phillhf.iptv.player.PatientLoadControl
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Vorrat nach Aussetzern und gemessenes Ladetempo. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoadingTest {
    private val id = PlayerId("test")
    private val timeline = SinglePeriodTimeline(1_200_000_000L, true, false, false, null, MediaItem.fromUri("http://x/film.mkv"))

    private fun state(bufferedMs: Long, rebuffering: Boolean, speed: Float = 1f) = LoadControl.Parameters(
        id, timeline, MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)), 0L, bufferedMs * 1000, speed,
        true, rebuffering, C.TIME_UNSET, C.TIME_UNSET,
    )

    private fun control(patient: Boolean) = PatientLoadControl().also {
        it.patient = patient
        it.onPrepared(id)
    }

    private fun PatientLoadControl.starts(bufferedMs: Long, rebuffering: Boolean, speed: Float = 1f): Boolean {
        val s = state(bufferedMs, rebuffering, speed)
        shouldContinueLoading(s)
        return shouldStartPlayback(s)
    }

    @Test
    fun filmWaitsForMoreAfterStall() {
        val c = control(patient = true)
        assertFalse(c.starts(2_100, rebuffering = true))
        assertFalse(c.starts(11_900, rebuffering = true))
        assertTrue(c.starts(12_000, rebuffering = true))
        // Doppeltes Tempo verbraucht den Vorrat doppelt so schnell
        assertFalse(c.starts(12_000, rebuffering = true, speed = 2f))
    }

    /** Stockt es bald wieder, wird der Vorrat größer; nach ruhiger Zeit geht es wieder mit 12 s los. */
    @Test
    fun repeatedStallsWaitLonger() {
        var now = 1_000_000L
        val c = PatientLoadControl(clock = { now }).also {
            it.patient = true
            it.onPrepared(id)
        }
        for (needed in listOf(12_000L, 24_000L, 40_000L, 40_000L)) {
            repeat(5) { assertFalse(c.starts(needed - 100, rebuffering = true)) }
            assertTrue(c.starts(needed, rebuffering = true))
            now += 60_000
        }
        now += 16 * 60_000
        assertTrue(c.starts(12_000, rebuffering = true))
    }

    @Test
    fun bufferFitsIntoMemory() {
        val mb = 1024L * 1024
        // Fernseher mit 192 MB: höchstens 57 MB statt 144 MB
        assertEquals(192 * mb * 3 / 10, PatientLoadControl.bufferLimit(192 * mb).toLong())
        assertEquals(24 * mb, PatientLoadControl.bufferLimit(48 * mb).toLong())
        assertEquals(144_310_272, PatientLoadControl.bufferLimit(2048 * mb))
        val c = object { val control = PatientLoadControl(maxBytes = (30 * mb).toInt()).also { it.onPrepared(id) } }.control
        c.onTracksSelected(state(0, false), androidx.media3.exoplayer.source.TrackGroupArray.EMPTY, arrayOf(videoSelection()))
        val allocator = c.getAllocator(id)
        var n = 0
        while (c.shouldContinueLoading(state(5_000, false)) && n < 10_000) {
            allocator.allocate()
            n++
        }
        assertEquals(30 * mb, n * 65_536L)
    }

    private fun videoSelection(): androidx.media3.exoplayer.trackselection.ExoTrackSelection {
        val format = androidx.media3.common.Format.Builder().setSampleMimeType("video/hevc").build()
        return androidx.media3.exoplayer.trackselection.FixedTrackSelection(androidx.media3.common.TrackGroup(format), 0)
    }

    @Test
    fun startAndSeekStayFast() {
        val c = control(patient = true)
        assertFalse(c.starts(900, rebuffering = false))
        assertTrue(c.starts(1_100, rebuffering = false))
    }

    @Test
    fun liveStaysAsBefore() {
        assertTrue(control(patient = false).starts(2_100, rebuffering = true))
    }

    @Test
    fun fullMemoryNeverHangs() {
        val c = control(patient = true)
        // Speicher füllen, bis der Player nicht mehr weiterlädt
        val allocator = c.getAllocator(id)
        val s = state(5_000, rebuffering = true)
        var n = 0
        while (c.shouldContinueLoading(s) && n < 10_000) {
            allocator.allocate()
            n++
        }
        assertTrue("Speichergrenze nie erreicht", n < 10_000)
        assertTrue(c.shouldStartPlayback(s))
    }

    @Test
    fun meterCountsOnlyReadingTime() {
        var now = 0L
        val m = LoadMeter { now }
        assertEquals(-1, m.kbps())
        // 1 MB je Sekunde = 8 Mbit/s, dazwischen lange Pausen bei vollem Puffer
        repeat(4) {
            m.begin(); now += 1_000_000_000L; m.end(1_000_000)
            now += 20_000_000_000L
        }
        assertEquals(8_000, m.kbps())
        // Leitung wird langsamer: nach gut fünf Sekunden zählt nur noch das neue Tempo
        repeat(12) { m.begin(); now += 500_000_000L; m.end(125_000) }
        assertEquals(2_000, m.kbps())
        // Eine hängende Anfrage drückt das Tempo sofort
        m.begin(); now += 15_000_000_000L
        assertTrue(m.kbps() < 600)
        m.end(-1)
        m.reset()
        assertEquals(-1, m.kbps())
    }

    @Test
    fun meteredSourcePassesDataThrough() {
        val data = ByteArray(5_000) { it.toByte() }
        var now = 0L
        val meter = LoadMeter { now += 100_000_000L; now }
        val source = MeteredDataSource(ByteArrayDataSource(data), meter)
        assertEquals(5_000L, source.open(DataSpec(Uri.parse("http://x/film.mkv"))))
        val out = ByteArray(5_000)
        var at = 0
        while (at < out.size) at += source.read(out, at, 1_000)
        assertArrayEquals(data, out)
        assertEquals(80, meter.kbps())
        source.close()
    }
}
