package io.github.phillhf.iptv

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.ui.KlarTheme
import io.github.phillhf.iptv.ui.PlayerScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Player randlos: Knöpfe bleiben neben dem Kameraloch, große Displays bleiben frei drehbar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h360dp-land-mdpi")
class PlayerWindowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun controlsStayClearOfTheCutout() {
        val app = RuntimeEnvironment.getApplication()
        AppSettings.language = "de"
        I18n.init(app)
        val ui = PlayerUi().apply {
            items = listOf(PlayItem("VOD:m1", "Sternenstaub", "", live = false))
            buffering = false
            controls = true
        }
        val actions = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlayerActions::class.java)) { _, _, _ -> null } as PlayerActions
        // mdpi: 1 Pixel = 1 dp
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(100, 0, 0, 0)).build()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) { KlarTheme { PlayerScreen(ui, actions) } }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val back = compose.onNodeWithContentDescription("Zurück").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Zurück beginnt bei ${back.left}", back.left >= 100.dp)
    }

    private fun orientation(vararg live: Int): List<Int> {
        AppSettings.init(RuntimeEnvironment.getApplication())
        PlaybackQueue.items = listOf(PlayItem("VOD:m1", "Sternenstaub", "http://127.0.0.1:9/x.mp4", live = false))
        PlaybackQueue.startIndex = 0
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create()
        val seen = mutableListOf(c.get().requestedOrientation)
        live.forEach { width ->
            c.get().onConfigurationChanged(android.content.res.Configuration(c.get().resources.configuration).apply { smallestScreenWidthDp = width })
            seen += c.get().requestedOrientation
        }
        return seen
    }

    @Test
    fun foldableTurnsFreelyOnceUnfolded() {
        val landscape = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        assertEquals(listOf(landscape, ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, landscape), orientation(700, 360))
    }

    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-mdpi")
    fun tabletIsNeverLocked() = assertEquals(listOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED), orientation())
}
