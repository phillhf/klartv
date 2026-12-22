package io.github.phillhf.iptv

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.LocalAsyncImagePreviewHandler
import io.github.phillhf.iptv.data.Account
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.Backend
import io.github.phillhf.iptv.data.Catalog
import io.github.phillhf.iptv.data.Category
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.data.ListCache
import io.github.phillhf.iptv.data.Load
import io.github.phillhf.iptv.data.SourceType
import io.github.phillhf.iptv.data.Stream
import io.github.phillhf.iptv.ui.KlarTheme
import io.github.phillhf.iptv.ui.Tab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.UnknownHostException

/** Ohne Internet bleiben Listen, Favoriten und vor allem das Heruntergeladene erreichbar. */
@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-xhdpi")
class OfflineTest {
    @get:Rule
    val compose = createComposeRule()

    /** Demo-Anbieter, dem man das Internet abdrehen kann. */
    private class Switchable(private val demo: DemoBackend = DemoBackend()) : Backend by demo {
        @Volatile var online = true

        override fun catalog(kind: Kind, liveFormat: String): Catalog =
            if (online) demo.catalog(kind, liveFormat) else throw UnknownHostException("demo.invalid")
    }

    private val account = Account("demo", "Demo", SourceType.XTREAM, "http://demo.invalid", "demo", "demo")

    private fun vm(backend: Backend): AppViewModel {
        val app = RuntimeEnvironment.getApplication()
        AppSettings.suggestHintDone = true
        AppSettings.language = "de"
        AppSettings.clearPin()
        I18n.init(app)
        return AppViewModel(app).also { vm ->
            vm.backendFor = { backend }
            runBlocking { vm.addAccount(account) }
        }
    }

    private fun show(vm: AppViewModel) = compose.setContent {
        CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides FakeImages) {
            KlarTheme { App(vm) }
        }
    }

    @Test
    fun listFileKeepsEverything() {
        val odd = Stream(
            Kind.MOVIE, "7", "Tab\tund\nZeile \\ Ende", null, "c1", "http://x/7.mkv",
            plot = "Zeile 1\r\nZeile 2", genre = "Drama", added = 1700000000, archiveDays = 3,
        )
        val catalog = Catalog(listOf(Category(Catalog.ALL, "Alle"), Category("c1", "Netflix\tDE")), listOf(odd))
        val out = ByteArrayOutputStream()
        ListCache.write(out, catalog, 1234L)
        val back = ListCache.read(ByteArrayInputStream(out.toByteArray()))!!
        assertEquals(1234L, back.savedAt)
        assertEquals(catalog.categories, back.catalog.categories)
        assertEquals(listOf(odd), back.catalog.streams)
        assertNull(ListCache.read(ByteArrayInputStream("kaputt".toByteArray())))
    }

    /** Wartet und lässt dabei den Hauptthread arbeiten (ohne Oberfläche, die nie zur Ruhe kommt). */
    private fun waitFor(what: String, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 20_000
        while (!condition()) {
            if (System.currentTimeMillis() > until) throw AssertionError("Nicht erreicht: $what")
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }

    @Test
    fun savedListsWithoutInternet() {
        val backend = Switchable()
        val vm = vm(backend)
        Kind.entries.forEach { vm.ensureLoaded(it) }
        waitFor("Listen geladen") { Kind.entries.all { vm.catalog(it) is Load.Ready<*> } }
        val sizes = Kind.entries.map { vm.readyCatalog(it)!!.streams.size }
        val folder = File(RuntimeEnvironment.getApplication().noBackupFilesDir, "listen")
        waitFor("Listen gespeichert") { (folder.listFiles()?.count { it.name.endsWith(".gz") } ?: 0) == 3 }

        // Ohne Internet: die gespeicherten Listen statt einer Fehlermeldung
        backend.online = false
        Kind.entries.forEach { vm.ensureLoaded(it, force = true) }
        waitFor("gespeicherte Listen") { vm.offlineLists.size == 3 && Kind.entries.all { vm.catalog(it) is Load.Ready<*> } }
        assertEquals(sizes, Kind.entries.map { vm.readyCatalog(it)!!.streams.size })
        show(vm)
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasText("Kein Internet", substring = true)).fetchSemanticsNodes().isNotEmpty())

        // Neuer Versuch ohne Verbindung: die Listen bleiben stehen
        compose.runOnUiThread { vm.retryOnline() }
        compose.waitForIdle()
        assertTrue(Kind.entries.all { vm.catalog(it) is Load.Ready<*> })

        // Verbindung wieder da: der Hinweis verschwindet
        backend.online = true
        compose.runOnUiThread { vm.retryOnline() }
        waitFor("wieder online") { vm.offlineLists.isEmpty() }
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasText("Kein Internet", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    /** Erster Start ganz ohne gespeicherte Listen: Auf dem Handy führt trotzdem ein Weg in die Mediathek. */
    @Test
    @Config(qualifiers = "w400dp-h800dp-port-xhdpi")
    fun phoneReachesMediathekWithoutAnyList() {
        val backend = Switchable().apply { online = false }
        val vm = vm(backend)
        show(vm)
        waitFor("Fehler gemeldet") { Kind.entries.all { vm.catalog(it) is Load.Error } }
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription("Mediathek") or hasText("Mediathek")).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(Tab.MEDIA, vm.tab)
    }
}
