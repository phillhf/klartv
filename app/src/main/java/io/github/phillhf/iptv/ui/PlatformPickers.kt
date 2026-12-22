package io.github.phillhf.iptv.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.data.readLimited
import io.github.phillhf.iptv.sync.MAX_DATA
import io.github.phillhf.iptv.t
import java.io.IOException
import java.util.Locale

/**
 * Fragt nach einem Speicherort. [onResult] bekommt eine Funktion zum Schreiben oder null bei Abbruch.
 * Der Aufruf gibt false zurück, wenn das Gerät keine Dateiauswahl hat (manche Fernseher).
 */
@Composable
fun rememberSaveFile(onResult: (((ByteArray) -> Unit)?) -> Unit): (String) -> Boolean {
    val resolver = LocalContext.current.contentResolver
    val result by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        result(
            uri?.let { u ->
                { data -> (resolver.openOutputStream(u, "wt") ?: throw IOException(t("Die Datei lässt sich nicht schreiben."))).use { it.write(data) } }
            },
        )
    }
    return { name -> runCatching { launcher.launch(name) }.isSuccess }
}

/** Lässt eine Datei auswählen; sonst wie [rememberSaveFile]. */
@Composable
fun rememberOpenFile(onResult: ((() -> ByteArray)?) -> Unit): () -> Boolean {
    val resolver = LocalContext.current.contentResolver
    val result by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        result(
            uri?.let { u ->
                { (resolver.openInputStream(u) ?: throw IOException(t("Die Datei lässt sich nicht lesen."))).use { it.readLimited(MAX_DATA) } }
            },
        )
    }
    return { runCatching { launcher.launch(arrayOf("*/*")) }.isSuccess }
}

/**
 * Spracheingabe über die Spracherkennung des Geräts; die App selbst braucht dafür keinen Zugriff aufs Mikrofon.
 * null, wenn das Gerät keine hat.
 */
@Composable
fun rememberVoiceSearch(onText: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val result by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.trimEnd('.')
        if (r.resultCode == Activity.RESULT_OK && !text.isNullOrEmpty()) result(text)
    }
    val available = remember {
        runCatching { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null }.getOrDefault(false)
    }
    if (!available) return null
    return {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, AppSettings.language.ifEmpty { Locale.getDefault().toLanguageTag() })
            .putExtra(RecognizerIntent.EXTRA_PROMPT, t("Sender, Film oder Serie sagen"))
        runCatching { launcher.launch(intent) }
    }
}
