package io.github.phillhf.iptv

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.LocalAsyncImagePreviewHandler
import io.github.phillhf.iptv.data.Account
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.ContinueEntry
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.data.Library
import io.github.phillhf.iptv.data.Load
import io.github.phillhf.iptv.data.SourceType
import io.github.phillhf.iptv.ui.KlarTheme
import io.github.phillhf.iptv.ui.Tab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Jede Seite muss sich allein mit den Pfeiltasten der Fernbedienung bedienen lassen. */
@OptIn(ExperimentalCoilApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-xhdpi")
class FocusTest {
    @get:Rule
    val compose = createComposeRule()

    private val path = ArrayList<String>()

    private fun start(tab: Tab): AppViewModel {
        val app = RuntimeEnvironment.getApplication()
        AppSettings.theme = "NIGHT"
        AppSettings.suggestHintDone = true
        AppSettings.language = "de"
        AppSettings.clearPin()
        I18n.init(app)
        val vm = AppViewModel(app)
        vm.backendFor = { DemoBackend() }
        runBlocking { vm.addAccount(Account("demo", "Demo", SourceType.XTREAM, "http://demo.invalid", "demo", "demo")) }
        Kind.entries.forEach { vm.ensureLoaded(it) }
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides FakeImages) {
                val inputMode = LocalInputModeManager.current
                SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
                KlarTheme { App(vm) }
            }
        }
        compose.waitUntil(20_000) { Kind.entries.all { vm.catalog(it) is Load.Ready<*> } }
        compose.runOnUiThread { vm.tab = tab }
        compose.waitForIdle()
        Thread.sleep(800)
        compose.waitForIdle()
        return vm
    }

    private fun focused(): String {
        val nodes = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        return nodes.joinToString(" + ") { n ->
            (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())
                .joinToString(" ").ifEmpty { "?" }
        }
    }

    private fun press(k: Key) {
        compose.onRoot().performKeyInput { pressKey(k) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300)
        path += "$k -> ${focused()}"
    }

    /** Drückt [key], bis der Fokus auf [text] steht. */
    private fun until(key: Key, text: String, limit: Int) {
        repeat(limit) {
            if (focused().contains(text)) return
            press(key)
        }
        File("build/screenshots").mkdirs()
        File("build/screenshots/fokus_${text.filter { it.isLetterOrDigit() }}.txt").writeText(path.joinToString("\n"))
        assertTrue("Nicht erreicht: $text\n${path.joinToString("\n")}", focused().contains(text))
    }

    @Test
    fun live() {
        start(Tab.LIVE)
        press(Key.DirectionDown)
        until(Key.DirectionRight, "Alpha HD", 4)
        until(Key.DirectionDown, "Doku Welt", 8)
        until(Key.DirectionRight, "Favoriten", 2)
        until(Key.DirectionLeft, "Doku Welt", 2)
        until(Key.DirectionLeft, "Kinder", 2)
        until(Key.DirectionLeft, "Serien", 2)
    }

    @Test
    fun guide() {
        start(Tab.GUIDE)
        press(Key.DirectionDown)
        until(Key.DirectionRight, "Unterhaltung", 4)
        until(Key.DirectionDown, "Nord Eins", 4)
        until(Key.DirectionRight, " – ", 3)
        until(Key.DirectionDown, " – ", 2)
    }

    @Test
    fun movies() {
        start(Tab.MOVIES)
        press(Key.DirectionDown)
        until(Key.DirectionRight, "Sternenstaub", 4)
        until(Key.DirectionDown, "Das Erbe der Wölfe", 2)
        until(Key.DirectionLeft, "Familie", 2)
        until(Key.DirectionUp, "Alle", 6)
    }

    @Test
    fun startPage() {
        start(Tab.START)
        press(Key.DirectionDown)
        until(Key.DirectionRight, "Sternenstaub", 4)
        until(Key.DirectionDown, "Wolkenkratzer", 8)
    }

    /** Lange OK auf „Weiterschauen“ öffnet das Menü; nach dem Entfernen bleibt der Fokus in der Reihe. */
    @Test
    fun removeContinue() {
        Library(RuntimeEnvironment.getApplication(), "demo").apply {
            updateContinue(ContinueEntry("MOVIE:m4", "MOVIE:m4", "Das Erbe der Wölfe", null, null, "", 2_400_000, 6_300_000))
            updateContinue(ContinueEntry("MOVIE:m7", "MOVIE:m7", "Der stille Zeuge", null, null, "", 600_000, 5_900_000))
            savePosition("MOVIE:m7", 600_000)
        }
        val vm = start(Tab.START)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        removeFocused()
        assertEquals(path.toString(), listOf("MOVIE:m4"), vm.continueList.map { it.key })
        assertEquals(0L, vm.position("MOVIE:m7"))
        assertTrue(path.toString(), focused().isNotEmpty())
        // Der letzte Eintrag: Die Reihe verschwindet, der Fokus geht auf die nächste
        removeFocused()
        assertTrue(path.toString(), vm.continueList.isEmpty())
        val before = focused()
        press(Key.DirectionRight)
        assertTrue(path.toString(), focused().isNotEmpty() && focused() != before)
    }

    private fun removeFocused() {
        compose.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(1_000)
            keyUp(Key.DirectionCenter)
        }
        compose.waitForIdle()
        path += "lange -> ${focused()}"
        compose.onNodeWithText("Aus „Weiterschauen“ entfernen").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        path += "entfernt -> ${focused()}"
    }

    @Test
    fun settings() {
        start(Tab.SETTINGS)
        press(Key.DirectionDown)
        until(Key.DirectionRight, "Demo", 4)
        until(Key.DirectionDown, "PIN festlegen", 60)
        until(Key.DirectionDown, "OpenSubtitles", 8)
    }

    private fun keyboardOpen(): Boolean {
        val imm = RuntimeEnvironment.getApplication().getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        return org.robolectric.Shadows.shadowOf(imm).isSoftInputVisible
    }

    private fun onTextField() = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        .any { it.config.getOrNull(SemanticsProperties.EditableText) != null }

    /** Am Fernseher: über Textfelder hinweglaufen, ohne dass die Tastatur aufgeht; erst OK öffnet sie. */
    @Test
    fun textFieldsDoNotTrapTheRemote() {
        org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager)
            .setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        AppSettings.userAgent = ""
        start(Tab.SETTINGS)
        press(Key.DirectionDown)
        until(Key.DirectionRight, "Demo", 4)
        var fields = 0
        repeat(80) {
            press(Key.DirectionDown)
            if (onTextField()) fields++
            assertTrue("Tastatur ging von allein auf\n${path.joinToString("\n")}", !keyboardOpen())
        }
        assertTrue("Nur $fields Textfelder\n${path.joinToString("\n")}", fields >= 3)
        var up = 0
        while (!focused().contains("User-Agent") && up++ < 80) press(Key.DirectionUp)
        assertTrue(path.joinToString("\n"), onTextField() && !keyboardOpen())

        press(Key.DirectionCenter)
        assertTrue("OK öffnet die Tastatur nicht", keyboardOpen())
        compose.onNode(isFocused()).performTextInput("Test/1")
        compose.waitForIdle()
        compose.onNode(isFocused()).performImeAction()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        assertEquals("Test/1", AppSettings.userAgent)
        assertTrue("Tastatur bleibt nach Fertig offen", !keyboardOpen())
        AppSettings.userAgent = ""

        val before = focused()
        press(Key.DirectionDown)
        assertTrue(path.joinToString("\n"), focused() != before && !keyboardOpen())
    }

    /** Film mit Fernbedienung: von der Spulleiste muss es mit hoch und runter weitergehen (Fire TV). */
    @Test
    fun playerSeekBar() {
        val app = RuntimeEnvironment.getApplication()
        AppSettings.language = "de"
        I18n.init(app)
        val ui = PlayerUi().apply {
            items = listOf(PlayItem("VOD:m1", "Sternenstaub", "", live = false))
            duration = 5_400_000L
            position = 600_000L
            playing = true
            buffering = false
            seeking = true
            controls = true
        }
        val actions = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlayerActions::class.java)) { _, _, _ -> null } as PlayerActions
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                val inputMode = LocalInputModeManager.current
                SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
                KlarTheme { io.github.phillhf.iptv.ui.PlayerScreen(ui, actions) }
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        val bar = focused()
        path += "Start -> $bar"
        until(Key.DirectionDown, "Pause", 1)
        press(Key.DirectionUp)
        assertEquals(path.toString(), bar, focused())
        press(Key.DirectionUp)
        assertTrue(path.toString(), focused().isNotEmpty() && focused() != bar)
    }

    /** Treffer öffnen und zurück: Suchbegriff, Treffer und Fokus sind noch da. */
    @Test
    fun searchSurvivesOpeningAHit() {
        val vm = start(Tab.SEARCH)
        compose.runOnUiThread { vm.search("Der") }
        compose.waitForIdle()
        // Aus der Seitenleiste ins Suchfeld, dann hinunter zu den Treffern
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        until(Key.DirectionDown, "Der Uhrmacher", 4)
        press(Key.DirectionRight)
        val pick = focused()
        assertTrue(path.toString(), pick.startsWith("Der ") && !pick.contains("Uhrmacher"))
        press(Key.DirectionCenter)
        compose.waitForIdle()
        assertTrue(path.toString(), vm.stack.last() is Screen.Movie)
        compose.runOnUiThread { vm.back() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        path += "zurück -> ${focused()}"
        assertEquals("Der", vm.searchQuery)
        assertEquals(path.toString(), pick, focused())
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("Der Uhrmacher")).fetchSemanticsNodes().isNotEmpty())
    }

    /** In der Besetzung ein Bild wählen: Es öffnet die Seite mit allem, was der Anbieter von der Person hat. */
    @Test
    fun actorFromCast() {
        val vm = start(Tab.MOVIES)
        val film = vm.readyCatalog(io.github.phillhf.iptv.data.Kind.MOVIE)!!.streams.first()
        val person = io.github.phillhf.iptv.data.Person("Sara Lindqvist", "Kommissarin", null)
        compose.runOnUiThread {
            vm.tmdb[film.key] = io.github.phillhf.iptv.data.Tmdb.Details(listOf(person), null, null, null)
            vm.actorTitles[person.name] = Load.Ready(listOf(film))
            vm.open(Screen.Movie(film))
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        until(Key.DirectionDown, "Sara Lindqvist", 12)
        press(Key.DirectionCenter)
        compose.waitForIdle()
        assertTrue(path.toString(), vm.stack.last() is Screen.Actor)
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue(path.toString(), compose.onAllNodes(androidx.compose.ui.test.hasText("1 Film oder Serie zum Abspielen")).fetchSemanticsNodes().isNotEmpty())
    }
}
