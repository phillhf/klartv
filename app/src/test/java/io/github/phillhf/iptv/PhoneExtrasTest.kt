package io.github.phillhf.iptv

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.phillhf.iptv.data.Account
import io.github.phillhf.iptv.data.AccountStore
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.EpgEntry
import io.github.phillhf.iptv.data.Library
import io.github.phillhf.iptv.data.SourceType
import io.github.phillhf.iptv.data.WidgetChannel
import io.github.phillhf.iptv.data.WidgetData
import io.github.phillhf.iptv.sync.Backup
import io.github.phillhf.iptv.sync.SyncData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Widget und Schnellzugriff. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xhdpi")
class PhoneExtrasTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Before
    fun german() {
        AppSettings.init(app)
        AppSettings.language = "de"
        I18n.init(app)
    }

    private fun data(count: Int): WidgetData {
        val now = System.currentTimeMillis()
        return WidgetData(
            "acc",
            (1..count).map { i ->
                val list = if (i == 2) emptyList() else listOf(EpgEntry("Sendung $i", "", now - 600_000, now + 1_200_000))
                WidgetChannel("LIVE:$i", "Sender $i", null, list)
            },
        )
    }

    private fun inflate(data: WidgetData?, rows: Int): View =
        ChannelWidget.views(app, data, emptyMap(), rows).apply(app, FrameLayout(app))

    /** Einmal ganz: sichern, alles ändern, zurückholen. */
    @Test
    fun backupRestoresProvidersFavoritesAndSettings() {
        val accounts = AccountStore(app)
        accounts.save(listOf(Account("a1", "Mein Anbieter", SourceType.XTREAM, "http://demo.invalid", "nutzer", "geheim")))
        Library(app, "a1").toggleFavorite("LIVE:5")
        AppSettings.language = "fr"
        val file = Backup.create(app, "Altes Handy", "sicheres Passwort")

        accounts.save(emptyList())
        Library(app, "a1").toggleFavorite("LIVE:5")
        AppSettings.language = "de"
        val content = Backup.open(file, "sicheres Passwort")
        assertEquals("Altes Handy", content.device)
        SyncData.import(app, content.data)

        assertEquals(listOf("nutzer" to "geheim"), AccountStore(app).all().map { it.username to it.password })
        assertTrue("LIVE:5" in Library(app, "a1").favorites())
        AppSettings.reload()
        assertEquals("fr", AppSettings.language)
    }

    @Test
    fun widgetShowsChannelsAndProgramme() {
        val v = inflate(data(5), 3)
        val rows = v.findViewById<LinearLayout>(R.id.widget_rows)
        assertEquals(3, rows.childCount)
        assertEquals("Sender 1", rows.getChildAt(0).findViewById<TextView>(R.id.widget_name).text)
        assertTrue(rows.getChildAt(0).findViewById<TextView>(R.id.widget_programme).text.endsWith("Sendung 1"))
        assertEquals("ohne Programm keine leere Zeile", View.GONE, rows.getChildAt(1).findViewById<View>(R.id.widget_programme).visibility)
        assertEquals(View.GONE, v.findViewById<View>(R.id.widget_empty).visibility)
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(v, FrameLayout.LayoutParams(640, 440))
        v.captureRoboImage("build/screenshots/widget.png")
        rows.getChildAt(1).performClick()
        val open = shadowOf(app).nextStartedActivity
        assertEquals("acc", open.getStringExtra(MainActivity.ACCOUNT))
        assertEquals("LIVE:2", open.getStringExtra(MainActivity.CHANNEL))
    }

    @Test
    fun emptyWidgetExplainsItself() {
        assertEquals(View.VISIBLE, inflate(null, 3).findViewById<View>(R.id.widget_empty).visibility)
        assertEquals(listOf(1, 1, 3, 8), listOf(0, 110, 220, 2000).map { ChannelWidget.rows(it) })
    }

    @Test
    fun widgetIsRegisteredAndRefreshes() {
        val provider = ComponentName(app, ChannelWidget::class.java)
        assertNotNull(app.packageManager.getReceiverInfo(provider, 0))
        assertFalse(ChannelWidget.placed(app))
        ChannelWidget.publish(app, data(2))
        assertEquals(2, ChannelWidget.load(app)?.channels?.size)
        val id = shadowOf(AppWidgetManager.getInstance(app)).createWidget(ChannelWidget::class.java, R.layout.widget_channels)
        assertTrue(ChannelWidget.placed(app))
        ChannelWidget.refresh(app)
        val shown = shadowOf(AppWidgetManager.getInstance(app)).getViewFor(id)
        assertEquals(2, shown.findViewById<LinearLayout>(R.id.widget_rows).childCount)
    }

    @Test
    fun shortcutsAreInTheChosenLanguage() {
        Shortcuts.update(app)
        val manager = app.getSystemService(android.content.pm.ShortcutManager::class.java)
        assertEquals(setOf("Letzter Sender", "Favoriten", "Suche"), manager.dynamicShortcuts.map { it.shortLabel.toString() }.toSet())
        assertEquals(setOf("last", "favorites", "search"), manager.dynamicShortcuts.mapNotNull { it.intent?.getStringExtra(MainActivity.OPEN) }.toSet())
    }
}
