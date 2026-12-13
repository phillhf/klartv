package io.github.phillhf.iptv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import io.github.phillhf.iptv.AppViewModel
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.Kind
import io.github.phillhf.iptv.t

/**
 * Einmaliger Hinweis, sobald Filme oder Serien da sind: Die App schlägt Titel vor, und mit einem
 * eigenen TMDB-Schlüssel werden die Vorschläge besser. Erscheint nicht, wenn schon ein Schlüssel da ist.
 */
@Composable
fun SuggestHint(vm: AppViewModel) {
    if (AppSettings.suggestHintDone || AppSettings.tmdbKey.isNotBlank() || vm.active == null || vm.choosingProfile) return
    if (vm.readyCatalog(Kind.MOVIE)?.streams.isNullOrEmpty() && vm.readyCatalog(Kind.SERIES)?.streams.isNullOrEmpty()) return
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun done() {
        AppSettings.suggestHintDone = true
    }
    AlertDialog(
        onDismissRequest = { done() },
        modifier = Modifier.ignoreHeldKey(),
        containerColor = Klar.Surface,
        title = { Text(t("Vorschläge für dich")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Klar TV schlägt dir Filme und Serien vor, die zu dem passen, was du schaust. Das berechnet die App nur auf diesem Gerät."))
                Text(
                    t("Bessere Vorschläge gibt es mit einem kostenlosen TMDB-Schlüssel: Dann kennt die App Genres, Schauspieler und ähnliche Titel. Dafür schickt sie die Titel, die du schaust, an TMDB."),
                )
                Text(
                    t("Den Schlüssel bekommst du nach einer kostenlosen Anmeldung auf themoviedb.org unter Einstellungen → API. Eintragen kannst du ihn jederzeit in den Einstellungen unter „Zusatzdienste“."),
                    color = Klar.TextDim,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    done()
                    vm.tab = Tab.SETTINGS
                },
                modifier = Modifier.focusRing(Pill).focusRequester(focus),
            ) { Text(t("Zu den Einstellungen")) }
        },
        dismissButton = {
            TextButton(onClick = { done() }, modifier = Modifier.focusRing(Pill)) { Text(t("Ohne Schlüssel weiter")) }
        },
    )
}
