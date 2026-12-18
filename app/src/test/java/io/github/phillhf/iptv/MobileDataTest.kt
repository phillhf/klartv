package io.github.phillhf.iptv

import io.github.phillhf.iptv.data.Account
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.Backend
import io.github.phillhf.iptv.data.Catalog
import io.github.phillhf.iptv.data.Category
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.data.Load
import io.github.phillhf.iptv.data.SourceType
import io.github.phillhf.iptv.data.Stream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Im Mobilfunk: Sender in der kleinsten Fassung, vor 4K eine Rückfrage. Im WLAN bleibt alles, wie es ist. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MobileDataTest {
    private class Variants(private val demo: DemoBackend = DemoBackend()) : Backend by demo {
        override fun catalog(kind: Kind, liveFormat: String): Catalog = when (kind) {
            Kind.LIVE -> Catalog.build(
                listOf(Category("1", "Deutschland"), Category("2", "DE 4K")),
                listOf(
                    Stream(Kind.LIVE, "1", "DE: Das Erste HD", null, "1", "http://x/1.ts"),
                    Stream(Kind.LIVE, "2", "DE: Das Erste", null, "1", "http://x/2.ts"),
                    Stream(Kind.LIVE, "3", "DE: Das Erste 4K", null, "2", "http://x/3.ts"),
                    Stream(Kind.LIVE, "4", "DE: ZDF HD", null, "1", "http://x/4.ts"),
                ),
            )
            Kind.MOVIE -> Catalog.build(
                listOf(Category("10", "Filme"), Category("11", "UHD Kino")),
                listOf(
                    Stream(Kind.MOVIE, "m1", "Kleiner Film", null, "10", "http://x/m1.mkv"),
                    Stream(Kind.MOVIE, "m2", "Großer Film", null, "11", "http://x/m2.mkv"),
                ),
            )
            else -> demo.catalog(kind, liveFormat)
        }
    }

    private fun vm(metered: Boolean): AppViewModel {
        val app = RuntimeEnvironment.getApplication()
        AppSettings.suggestHintDone = true
        AppSettings.mobileSaver = true
        AppSettings.clearPin()
        val vm = AppViewModel(app)
        vm.backendFor = { Variants() }
        vm.meteredCheck = { metered }
        runBlocking { vm.addAccount(Account("demo", "Demo", SourceType.XTREAM, "http://demo.invalid", "demo", "demo")) }
        Kind.entries.forEach { vm.ensureLoaded(it) }
        val until = System.currentTimeMillis() + 20_000
        while (!Kind.entries.all { vm.catalog(it) is Load.Ready<*> }) {
            check(System.currentTimeMillis() < until) { "Listen nicht geladen" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        return vm
    }

    /** Der Player startet als eigene Activity, das geht nur aus einer Activity heraus. */
    private fun activity() = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()

    private fun AppViewModel.channel(id: String) = readyCatalog(Kind.LIVE)!!.byKey.getValue("LIVE:$id")
    private fun AppViewModel.movie(id: String) = readyCatalog(Kind.MOVIE)!!.byKey.getValue("MOVIE:$id")

    @Test
    fun mobileTakesSmallestChannel() {
        val vm = vm(metered = true)
        val app = activity()
        val list = listOf(vm.channel("3"), vm.channel("1"), vm.channel("4"))
        vm.openStream(app, vm.channel("1"), list)
        assertEquals(listOf("DE: Das Erste", "DE: Das Erste", "DE: ZDF HD"), PlaybackQueue.items.map { it.title })
        assertEquals(1, PlaybackQueue.startIndex)
    }

    @Test
    fun wifiChangesNothing() {
        val vm = vm(metered = false)
        val app = activity()
        vm.openStream(app, vm.channel("3"), listOf(vm.channel("3")))
        assertEquals(listOf("DE: Das Erste 4K"), PlaybackQueue.items.map { it.title })
        vm.playMovie(app, vm.movie("m2"), fromStart = true)
        assertNull(vm.dataWarning)
    }

    @Test
    fun mobileAsksBeforeUhdMovie() {
        val vm = vm(metered = true)
        val app = activity()
        PlaybackQueue.items = emptyList()
        vm.playMovie(app, vm.movie("m2"), fromStart = true)
        assertNotNull(vm.dataWarning)
        val warning = vm.dataWarning!!
        assertEquals("Großer Film", warning.first)
        assertEquals(emptyList<PlayItem>(), PlaybackQueue.items)
        warning.second()
        assertEquals(listOf("Großer Film"), PlaybackQueue.items.map { it.title })
        // Ein gewöhnlicher Film startet ohne Rückfrage
        vm.dataWarning = null
        vm.playMovie(app, vm.movie("m1"), fromStart = true)
        assertNull(vm.dataWarning)
        assertEquals(listOf("Kleiner Film"), PlaybackQueue.items.map { it.title })
    }
}
