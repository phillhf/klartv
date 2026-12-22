package io.github.phillhf.iptv

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** App-Symbol lange drücken: direkt zum letzten Sender, zu den Favoriten oder zur Suche. */
object Shortcuts {
    const val LAST = "last"
    const val FAVORITES = "favorites"
    const val SEARCH = "search"

    /** Hier statt in einer XML-Datei, damit die Namen der in der App gewählten Sprache folgen. */
    fun update(context: Context) {
        fun shortcut(id: String, rank: Int, label: String, icon: Int) = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label)
            .setIcon(IconCompat.createWithResource(context, icon))
            .setRank(rank)
            .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(MainActivity.OPEN, id))
            .build()
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(
                context,
                listOf(
                    shortcut(LAST, 0, t("Letzter Sender"), R.drawable.ic_shortcut_last),
                    shortcut(FAVORITES, 1, t("Favoriten"), R.drawable.ic_shortcut_favorites),
                    shortcut(SEARCH, 2, t("Suche"), R.drawable.ic_shortcut_search),
                ),
            )
        }
    }
}
