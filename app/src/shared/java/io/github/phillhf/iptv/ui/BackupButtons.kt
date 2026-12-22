package io.github.phillhf.iptv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.phillhf.iptv.AppViewModel
import io.github.phillhf.iptv.data.friendlyError
import io.github.phillhf.iptv.platform.LocalAppContext
import io.github.phillhf.iptv.platform.deviceName
import io.github.phillhf.iptv.sync.Backup
import io.github.phillhf.iptv.sync.SyncData
import io.github.phillhf.iptv.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stand als Datei sichern und zurückholen. [canSave] = false auf der Anmeldeseite, dort gibt es noch nichts zu sichern. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupButtons(vm: AppViewModel, canSave: Boolean = true) {
    val context = LocalAppContext.current
    val scope = rememberCoroutineScope()
    var newPassword by remember { mutableStateOf(false) }
    // Nur im Arbeitsspeicher, bis die Datei geschrieben ist
    var password by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<ByteArray?>(null) }
    var content by remember { mutableStateOf<Backup.Content?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    fun work(block: suspend () -> Unit) {
        busy = true
        message = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = friendlyError(e) to true
            } finally {
                busy = false
            }
        }
    }

    val save = rememberSaveFile { write ->
        val secret = password
        password = null
        when {
            write == null -> Unit
            secret == null -> message = t("Nicht gespeichert. Bitte noch einmal versuchen.") to true
            else -> work {
                withContext(Dispatchers.IO) { write(Backup.create(context, deviceName(context), secret)) }
                message = t("Sicherung gespeichert. Ohne das Passwort lässt sie sich nicht öffnen.") to false
            }
        }
    }
    val open = rememberOpenFile { read ->
        if (read != null) {
            work {
                val bytes = withContext(Dispatchers.IO) { read() }
                if (Backup.isBackup(bytes)) file = bytes else message = t("Das ist keine Sicherung von Klar TV.") to true
            }
        }
    }

    // Wie die Knöpfe daneben: in den Einstellungen hell, auf der Anmeldeseite in der Standardfarbe
    val colors = if (canSave) ButtonDefaults.outlinedButtonColors(contentColor = Klar.Text) else ButtonDefaults.outlinedButtonColors()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canSave) {
                OutlinedButton(onClick = { newPassword = true }, enabled = !busy, colors = colors, modifier = Modifier.focusRing(Pill)) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Text(t("Sicherung speichern"), modifier = Modifier.padding(start = 8.dp))
                }
            }
            OutlinedButton(
                onClick = {
                    message = null
                    if (!open()) message = t("Auf diesem Gerät gibt es keine Dateiauswahl.") to true
                },
                enabled = !busy,
                colors = colors,
                modifier = Modifier.focusRing(Pill),
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null)
                Text(t("Aus Sicherung wiederherstellen"), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (busy) Text(t("Einen Moment …"), style = MaterialTheme.typography.bodySmall, color = Klar.TextDim)
        message?.let { (text, problem) ->
            Text(text, style = MaterialTheme.typography.bodySmall, color = if (problem) MaterialTheme.colorScheme.error else Klar.Accent)
        }
    }

    if (newPassword) {
        PasswordDialog(
            title = t("Passwort für die Sicherung"),
            text = t("In der Datei stehen deine Zugangsdaten, darum ist sie verschlüsselt. Merk dir das Passwort gut: Ohne es kommt niemand mehr an die Sicherung."),
            repeat = true,
            confirm = t("Weiter"),
            onDismiss = { newPassword = false },
        ) { secret ->
            newPassword = false
            message = null
            password = secret
            val name = "KlarTV-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()) + "." + Backup.EXTENSION
            if (!save(name)) {
                password = null
                message = t("Auf diesem Gerät gibt es keine Dateiauswahl.") to true
            }
        }
    }
    file?.let { bytes ->
        PasswordDialog(
            title = t("Passwort der Sicherung"),
            text = t("Das Passwort, das beim Speichern festgelegt wurde."),
            repeat = false,
            confirm = t("Öffnen"),
            onDismiss = { file = null },
        ) { secret ->
            file = null
            work { content = withContext(Dispatchers.Default) { Backup.open(bytes, secret) } }
        }
    }
    content?.let { c ->
        AlertDialog(
            onDismissRequest = { content = null },
            containerColor = Klar.Surface,
            title = { Text(t("Sicherung wiederherstellen?")) },
            text = {
                val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(c.time))
                Text(t("Sicherung von „%1“ vom %2.", c.device, time) + " " + t("Anbieter, Favoriten, Verlauf und Einstellungen auf diesem Gerät werden dabei ersetzt."))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        content = null
                        work {
                            withContext(Dispatchers.IO) { SyncData.import(context, c.data) }
                            message = t("Sicherung wiederhergestellt.") to false
                            vm.reloadStored()
                        }
                    },
                    modifier = Modifier.focusRing(Pill),
                ) { Text(t("Wiederherstellen")) }
            },
            dismissButton = { TextButton(onClick = { content = null }, modifier = Modifier.focusRing(Pill)) { Text(t("Abbrechen")) } },
        )
    }
}

@Composable
private fun PasswordDialog(title: String, text: String, repeat: Boolean, confirm: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val problem = when {
        !repeat || first.isEmpty() -> null
        first.length < Backup.MIN_PASSWORD -> t("Mindestens %1 Zeichen.", Backup.MIN_PASSWORD)
        second.isNotEmpty() && first != second -> t("Die Passwörter sind verschieden.")
        else -> null
    }
    val ready = if (repeat) first.length >= Backup.MIN_PASSWORD && first == second else first.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Klar.Surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text)
                PasswordField(first, t("Passwort")) { first = it }
                if (repeat) PasswordField(second, t("Passwort wiederholen")) { second = it }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(first) }, enabled = ready, modifier = Modifier.focusRing(Pill)) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing(Pill)) { Text(t("Abbrechen")) } },
    )
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth().leaveWithArrows(),
    )
}
