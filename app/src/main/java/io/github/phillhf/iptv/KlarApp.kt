package io.github.phillhf.iptv

import android.app.Application
import io.github.phillhf.iptv.data.AppLog
import io.github.phillhf.iptv.data.AppSettings
import io.github.phillhf.iptv.platform.appVersion
import io.github.phillhf.iptv.platform.isTv
import io.github.phillhf.iptv.data.Reminders
import io.github.phillhf.iptv.transfer.Transfers
import io.github.phillhf.iptv.ui.installImageLoader

class KlarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Protokoll für die Fehlersuche, lesbar unter Einstellungen → Protokoll
        AppLog.start(
            java.io.File(filesDir, "protokoll.txt"),
            "Klar TV $appVersion, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}" +
                (if (runCatching { isTv(this) }.getOrDefault(false)) ", Fernseher" else "") + ", ${AppLog.memory()}",
        )
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            AppLog.error("Absturz in ${thread.name}", e)
            previous?.uncaughtException(thread, e)
        }
        AppSettings.init(this)
        I18n.init(this)
        Transfers.init(this)
        Reminders.init(this)
        installImageLoader()
    }
}
