package io.github.phillhf.iptv

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.phillhf.iptv.sync.SyncLink
import io.github.phillhf.iptv.transfer.Transfers
import io.github.phillhf.iptv.ui.KlarTheme
import io.github.phillhf.iptv.ui.Tab

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Randlos auch vor Android 15. Durchsichtige Leisten und Kameraloch stehen im Theme: enableEdgeToEdge() setzt sie
        // über Aufrufe, die seit Android 15 veraltet sind und die die Play Console bemängelt.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState == null) Transfers.resumePending()
        setContent {
            val vm: AppViewModel = viewModel()
            LaunchedEffect(Unit) { openFrom(intent, vm) }
            KlarTheme {
                App(vm)
                // Einmal beim ersten Start: wofür Benachrichtigungen gebraucht werden
                io.github.phillhf.iptv.ui.NotificationIntro()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        androidx.lifecycle.ViewModelProvider(this)[AppViewModel::class.java].refreshWidget()
    }

    override fun onStop() {
        super.onStop()
        // Erst beim Verlassen: Die Sprache kann sich inzwischen geändert haben
        Shortcuts.update(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent, androidx.lifecycle.ViewModelProvider(this)[AppViewModel::class.java])
    }

    /** Aus einer Erinnerung, vom Startbildschirm oder beim Einschalten: den Sender öffnen. Aus der Kamera-App: abgleichen. */
    private fun openFrom(intent: Intent?, vm: AppViewModel) {
        intent?.data?.toString()?.let { SyncLink.parse(it) }?.let { link ->
            intent.data = null
            vm.syncFromLink = true
            vm.openSync(link)
            return
        }
        // Aus der Benachrichtigung eines Downloads: Mediathek zeigen
        if (intent?.getBooleanExtra(OPEN_MEDIA, false) == true) {
            intent.removeExtra(OPEN_MEDIA)
            vm.showMedia()
            return
        }
        // Schnellzugriff vom App-Symbol
        intent?.getStringExtra(OPEN)?.let { what ->
            intent.removeExtra(OPEN)
            when (what) {
                Shortcuts.LAST -> vm.watchLastChannel()
                Shortcuts.FAVORITES -> vm.showTab(Tab.FAVORITES)
                Shortcuts.SEARCH -> vm.showTab(Tab.SEARCH)
            }
            return
        }
        val account = intent?.getStringExtra(ACCOUNT) ?: return
        // Vom Startbildschirm des Fernsehers: weiterschauen
        intent.getStringExtra(TvHome.CONTINUE)?.let { key ->
            intent.removeExtra(TvHome.CONTINUE)
            vm.playFromHome(this, account, key)
            return
        }
        val channel = intent.getStringExtra(CHANNEL) ?: return
        intent.removeExtra(CHANNEL)
        vm.watchChannel(account, channel)
    }

    companion object {
        const val CHANNEL = "reminder_channel"
        const val ACCOUNT = "reminder_account"
        const val OPEN_MEDIA = "open_media"
        const val OPEN = "open"
    }
}

private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** Liegt der Server im eigenen Netz (z. B. Tvheadend), verlangt neues Android dafür eine Erlaubnis. */
@Composable
internal fun LocalNetworkPermission(server: String?) {
    if (Build.VERSION.SDK_INT < 37 || server.isNullOrBlank() || LocalInspectionMode.current) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(server) {
        val missing = ContextCompat.checkSelfPermission(context, LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        if (missing && isLocalHost(server)) runCatching { launcher.launch(LOCAL_NETWORK) }
    }
}
