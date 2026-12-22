package io.github.phillhf.iptv

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.phillhf.iptv.data.WidgetChannel
import io.github.phillhf.iptv.data.WidgetData
import io.github.phillhf.iptv.ui.clockTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.thread

/** Widget mit den Lieblingssendern und dem, was dort gerade läuft. Ein Tipp öffnet den Sender. */
class ChannelWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action !in setOf(TICK, AppWidgetManager.ACTION_APPWIDGET_UPDATE, AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED)) return
        val pending: PendingResult? = goAsync()
        thread(name = "widget") {
            try {
                refresh(context.applicationContext)
            } finally {
                pending?.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tick(context))
    }

    companion object {
        private const val TICK = "io.github.phillhf.iptv.WIDGET_TICK"
        private const val OPEN = "io.github.phillhf.iptv.WIDGET_OPEN"
        private const val HEADER_DP = 56
        private const val ROW_DP = 52

        private fun ids(context: Context): IntArray =
            runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, ChannelWidget::class.java)) }.getOrNull() ?: IntArray(0)

        fun placed(context: Context): Boolean = ids(context).isNotEmpty()

        private fun prefs(context: Context) = context.getSharedPreferences("widget", Context.MODE_PRIVATE)

        fun load(context: Context): WidgetData? = WidgetData.fromJson(prefs(context).getString("data", null))

        /** Neuer Stand aus der App; null = kein Anbieter mehr. Nicht im Hauptthread aufrufen. */
        fun publish(context: Context, data: WidgetData?) {
            val text = data?.toJson()
            if (text == prefs(context).getString("data", null)) return
            prefs(context).edit().putString("data", text).commit()
            refresh(context)
        }

        /** So viele Sender passen bei dieser Höhe. */
        fun rows(heightDp: Int): Int = ((heightDp - HEADER_DP) / ROW_DP).coerceIn(1, WidgetData.MAX)

        @Synchronized
        fun refresh(context: Context) {
            val ids = ids(context)
            if (ids.isEmpty()) return
            val data = load(context)
            val logos = logos(context, data?.channels.orEmpty())
            val manager = AppWidgetManager.getInstance(context)
            ids.forEach { id ->
                val o: Bundle = manager.getAppWidgetOptions(id)
                // Hochkant gilt die größte, quer die kleinste gemeldete Höhe
                val high = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 220
                val low = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0).takeIf { it > 0 } ?: high
                val portrait = views(context, data, logos, rows(high))
                val both = if (rows(low) == rows(high)) portrait else RemoteViews(views(context, data, logos, rows(low)), portrait)
                runCatching { manager.updateAppWidget(id, both) }
            }
            // Ohne das Gerät zu wecken: Bei dunklem Bildschirm schaut niemand aufs Widget
            val now = System.currentTimeMillis()
            data?.nextChange(now)?.let { next ->
                context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, maxOf(next + 5_000, now + 5 * 60_000), tick(context))
            }
        }

        internal fun views(context: Context, data: WidgetData?, logos: Map<String, Bitmap>, rows: Int): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_channels)
            v.setTextViewText(R.id.widget_title, t("Lieblingssender"))
            v.setOnClickPendingIntent(R.id.widget_root, open(context, 0) { })
            v.removeAllViews(R.id.widget_rows)
            val channels = data?.channels.orEmpty().take(rows)
            v.setViewVisibility(R.id.widget_empty, if (channels.isEmpty()) View.VISIBLE else View.GONE)
            v.setTextViewText(R.id.widget_empty, t("Markiere Sender in Klar TV mit dem Stern, dann stehen sie hier."))
            val now = System.currentTimeMillis()
            channels.forEachIndexed { i, c ->
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                row.setTextViewText(R.id.widget_name, c.name)
                val programme = c.now(now)
                row.setViewVisibility(R.id.widget_programme, if (programme == null) View.GONE else View.VISIBLE)
                programme?.let { row.setTextViewText(R.id.widget_programme, "${clockTime(it.start)}–${clockTime(it.end)}  ${it.title}") }
                val logo = logos[c.key]
                if (logo != null) row.setImageViewBitmap(R.id.widget_logo, logo) else row.setImageViewResource(R.id.widget_logo, R.drawable.ic_widget_channel)
                row.setOnClickPendingIntent(
                    R.id.widget_row,
                    open(context, i + 1) { it.putExtra(MainActivity.ACCOUNT, data!!.account).putExtra(MainActivity.CHANNEL, c.key) },
                )
                v.addView(R.id.widget_rows, row)
            }
            return v
        }

        private fun open(context: Context, code: Int, extras: (Intent) -> Unit): PendingIntent = PendingIntent.getActivity(
            context,
            code,
            Intent(context, MainActivity::class.java).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).also(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun tick(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ChannelWidget::class.java).setAction(TICK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Senderlogos, klein; meist schon im Zwischenspeicher. Was nicht rechtzeitig kommt, fehlt eben. */
        private fun logos(context: Context, channels: List<WidgetChannel>): Map<String, Bitmap> = runBlocking(Dispatchers.IO) {
            val loader = SingletonImageLoader.get(context)
            channels.map { c ->
                async {
                    val url = c.logo ?: return@async null
                    val image = withTimeoutOrNull(5_000) {
                        runCatching { loader.execute(ImageRequest.Builder(context).data(url).size(LOGO_PX).allowHardware(false).build()).image }.getOrNull()
                    }
                    image?.let { runCatching { c.key to it.small() }.getOrNull() }
                }
            }.awaitAll().filterNotNull().toMap()
        }

        private const val LOGO_PX = 96

        /** Bilder im Widget reisen durch einen engen Kanal: nie größer als nötig. */
        private fun coil3.Image.small(): Bitmap {
            val scale = minOf(1f, LOGO_PX.toFloat() / maxOf(width, height, 1))
            return toBitmap((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
        }
    }
}
