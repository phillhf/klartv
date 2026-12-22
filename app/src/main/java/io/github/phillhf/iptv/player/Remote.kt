package io.github.phillhf.iptv.player

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import io.github.phillhf.iptv.PlayerActivity
import io.github.phillhf.iptv.R
import io.github.phillhf.iptv.t

/**
 * Meldet Android, was gerade läuft. Dadurch wirken Kopfhörertasten, Sperrbildschirm, Uhr und die Knöpfe im kleinen
 * Bild-in-Bild-Fenster. Unabhängig von der Engine, deshalb die Sitzung von Android selbst statt der von Media3.
 */
class Remote(private val context: Context, private val control: Control) {
    interface Control {
        fun play()
        fun pause()
        fun next()
        fun previous()
        fun seek(ms: Long)
        fun stop()
    }

    data class State(
        val title: String,
        val subtitle: String?,
        val playing: Boolean,
        val buffering: Boolean,
        /** 0 bei Live-TV. */
        val duration: Long,
        val position: Long,
        val speed: Float,
        val hasPrevious: Boolean,
        val hasNext: Boolean,
    )

    private var state = State("", null, false, true, 0, 0, 1f, false, false)
    private var shown: List<Any?> = emptyList()
    var art: Bitmap? = null

    private val session = MediaSession(context, "KlarTV").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = control.play()
            override fun onPause() = control.pause()
            override fun onSkipToNext() = control.next()
            override fun onSkipToPrevious() = control.previous()
            override fun onSeekTo(pos: Long) = control.seek(pos)
            override fun onFastForward() = control.seek(state.position + 30_000)
            override fun onRewind() = control.seek(state.position - 10_000)
            override fun onStop() = control.stop()
        })
        setSessionActivity(back())
        isActive = true
    }

    /** Zurück zum laufenden Player, ohne ihn neu zu laden. */
    private fun back(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, PlayerActivity::class.java).setAction(PlayerActivity.RETURN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun update(s: State) {
        state = s
        val meta = listOf(s.title, s.subtitle, s.duration, art)
        if (meta != shown) {
            shown = meta
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, s.subtitle)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, if (s.duration > 0) s.duration else -1)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                    .build(),
            )
        }
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        if (s.hasPrevious) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (s.hasNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (s.duration > 0) actions = actions or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
        val what = when {
            s.playing -> PlaybackState.STATE_PLAYING
            s.buffering -> PlaybackState.STATE_BUFFERING
            else -> PlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(
            PlaybackState.Builder().setActions(actions)
                .setState(what, if (s.duration > 0) s.position else PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (s.playing) s.speed else 0f)
                .build(),
        )
    }

    fun notification(): Notification {
        val buttons = buildList {
            if (state.hasPrevious) add(button(android.R.drawable.ic_media_previous, t("Vorheriger"), PlaybackService.PREVIOUS))
            add(
                if (state.playing) button(android.R.drawable.ic_media_pause, t("Pause"), PlaybackService.TOGGLE)
                else button(android.R.drawable.ic_media_play, t("Abspielen"), PlaybackService.TOGGLE),
            )
            if (state.hasNext) add(button(android.R.drawable.ic_media_next, t("Nächster"), PlaybackService.NEXT))
        }
        return Notification.Builder(context, PlaybackService.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(state.title)
            .setContentText(state.subtitle)
            .setLargeIcon(art)
            .setContentIntent(back())
            .setDeleteIntent(command(PlaybackService.STOP))
            .setOngoing(state.playing)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setActions(*buttons.toTypedArray())
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(*buttons.indices.toList().toIntArray()))
            .build()
    }

    private fun button(icon: Int, label: String, action: String): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(context, icon), label, command(action)).build()

    private fun command(action: String): PendingIntent = PendingIntent.getService(
        context, 0, Intent(context, PlaybackService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun release() {
        session.isActive = false
        session.release()
    }
}
