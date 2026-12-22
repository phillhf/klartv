package io.github.phillhf.iptv.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.t

/**
 * Hält „Nur Ton“ am Leben, wenn der Bildschirm aus ist oder eine andere App offen. Abgespielt wird weiter im Player;
 * der Dienst zeigt die Benachrichtigung und hält Prozessor und WLAN wach, solange wirklich etwas läuft.
 */
class PlaybackService : Service() {
    /** Der Player, zu dem die Benachrichtigung gehört. */
    interface Host {
        val playing: Boolean
        fun notification(): Notification
        fun command(action: String)

        /** Android hat den Dienst beendet, etwa weil die App weggewischt wurde. */
        fun gone()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    // Kurze Aussetzer und neue Versuche sollen nicht am schlafenden Gerät scheitern
    private val release = Runnable {
        runCatching { cpu?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, t("Wiedergabe"), NotificationManager.IMPORTANCE_LOW))
        cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "klartv:ton").apply { setReferenceCounted(false) }
        @Suppress("DEPRECATION")
        wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "klartv:ton")?.apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val h = host
        if (h == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val action = intent?.action
        if (action != null) {
            h.command(action)
            return START_NOT_STICKY
        }
        try {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            ServiceCompat.startForeground(this, ID, h.notification(), type)
        } catch (e: RuntimeException) {
            AppLog.error("Nur Ton: Dienst nicht erlaubt", e)
            stopSelf()
            return START_NOT_STICKY
        }
        locks(h.playing)
        return START_NOT_STICKY
    }

    private fun locks(playing: Boolean) {
        handler.removeCallbacks(release)
        if (playing) {
            runCatching { cpu?.acquire(12 * 3_600_000L) }
            runCatching { wifi?.acquire() }
        } else {
            handler.postDelayed(release, 60_000)
        }
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        release.run()
        host?.gone()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "playback"
        private const val ID = 71
        const val TOGGLE = "io.github.phillhf.iptv.TOGGLE"
        const val NEXT = "io.github.phillhf.iptv.NEXT"
        const val PREVIOUS = "io.github.phillhf.iptv.PREVIOUS"
        const val STOP = "io.github.phillhf.iptv.STOP"

        private var instance: PlaybackService? = null
        private var host: Host? = null
        val running: Boolean get() = instance != null

        /** Nur aufrufen, solange der Player zu sehen ist: Im Hintergrund verbietet Android den Start. */
        fun start(context: Context, host: Host) {
            this.host = host
            runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
                .onFailure { AppLog.error("Nur Ton: Dienst nicht gestartet", it) }
        }

        fun update() {
            val s = instance ?: return
            val h = host ?: return
            runCatching { s.getSystemService(NotificationManager::class.java).notify(ID, h.notification()) }
            s.locks(h.playing)
        }

        fun stop(context: Context) {
            host = null
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }
}
