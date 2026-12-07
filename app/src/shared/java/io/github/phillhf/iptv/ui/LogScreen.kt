package io.github.phillhf.iptv.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Das Protokoll der App zum Lesen, neueste Einträge oben. Jede Zeile kann den Fokus bekommen, damit man am
 * Fernseher mit der Fernbedienung Zeile für Zeile blättern kann.
 */
@Composable
fun LogScreen(onBack: () -> Unit) {
    var lines by remember { mutableStateOf<List<String>?>(null) }
    var onlyProblems by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }

    fun reload() {
        scope.launch {
            lines = withContext(Dispatchers.IO) { AppLog.lines().asReversed() }
            list.scrollToItem(0)
        }
    }
    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(lines != null) { if (lines != null) runCatching { first.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitleBar(t("Protokoll"), onBack)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
            OutlinedButton(onClick = { reload() }, modifier = Modifier.focusRequester(first).focusRing(Pill)) {
                Text(t("Neu laden"), color = Klar.Text)
            }
            OutlinedButton(onClick = { onlyProblems = !onlyProblems }, modifier = Modifier.focusRing(Pill)) {
                Text(if (onlyProblems) t("Alles zeigen") else t("Nur Abbrüche und Fehler"), color = Klar.Text)
            }
            OutlinedButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { AppLog.clear() }
                    reload()
                }
            }, modifier = Modifier.focusRing(Pill)) {
                Text(t("Leeren"), color = Klar.Text)
            }
        }
        val all = lines
        when {
            all == null -> LoadingBox(t("Lade Protokoll …"))
            else -> {
                val shown = if (onlyProblems) all.filter(::isProblem) else all
                Text(
                    t("%1 Einträge, neueste oben. Zugangsdaten sind unkenntlich gemacht.", shown.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = Klar.TextDim,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (shown.isEmpty()) {
                    Text(t("Noch keine Einträge."), color = Klar.TextDim, modifier = Modifier.padding(8.dp))
                }
                LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(shown) { _, line ->
                        Text(
                            line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = lineColor(line),
                            modifier = Modifier.fillMaxWidth().focusRing().focusable().padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

private val problemWords = listOf("FEHLER", "Fehler", "Abbruch", "abgebrochen", "beendet", "Neuer Versuch", "neu aufgebaut", "nicht erreichbar")

internal fun isProblem(line: String) = problemWords.any { line.contains(it) }

private fun lineColor(line: String): Color = when {
    line.contains("FEHLER") || line.contains("Fehler") -> Klar.Live
    isProblem(line) -> Klar.Gold
    line.contains("---- ") -> Klar.Accent
    else -> Klar.Text
}
