package dev.temidara.unimedia

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Track(
    val title: String,
    val artist: String,
    val cover: Bitmap?,
    val playing: Boolean,
    val actions: Set<Control>,
    val openPlayer: PendingIntent? = null,
    val session: MediaSession.Token? = null,
)

fun Context.hasAccess(): Boolean =
    getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(this, SessionListener::class.java))

private fun PlaybackState?.transport() = when (this?.state) {
    PlaybackState.STATE_PLAYING, PlaybackState.STATE_FAST_FORWARDING,
    PlaybackState.STATE_REWINDING -> Transport.PLAYING
    PlaybackState.STATE_CONNECTING, PlaybackState.STATE_BUFFERING,
    PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
    PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> Transport.BUFFERING
    PlaybackState.STATE_PAUSED -> Transport.PAUSED
    else -> Transport.INACTIVE
}

private fun PlaybackState.controls(): Set<Control> = buildSet {
    val toggle = if (transport() == Transport.PAUSED) PlaybackState.ACTION_PLAY else PlaybackState.ACTION_PAUSE
    if (actions and (toggle or PlaybackState.ACTION_PLAY_PAUSE) != 0L) add(Control.TOGGLE)
    if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) add(Control.NEXT)
    if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) add(Control.PREVIOUS)
}

private fun MediaController.toTrack(context: Context, state: PlaybackState): Track {
    val info = metadata?.description
    val source = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        context.getString(R.string.media)
    }
    return Track(
        title = info?.title?.toString()?.takeIf(String::isNotBlank) ?: source,
        artist = info?.subtitle?.toString()?.takeIf(String::isNotBlank) ?: source,
        cover = info?.iconBitmap,
        playing = state.transport() != Transport.PAUSED,
        actions = state.controls(),
        openPlayer = sessionActivity,
        session = sessionToken,
    )
}

/** Only the bound service owns controllers. No notification content is needed. */
class SessionListener : NotificationListenerService() {
    private val manager by lazy { getSystemService(MediaSessionManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val callbacks = mutableMapOf<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var order = emptyList<MediaSession.Token>()
    private var selected: MediaSession.Token? = null
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { replace(it.orEmpty()) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val component = ComponentName(this, SessionListener::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, component, handler)
            connected = this
            replace(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Access can be revoked while Android is binding us.
            detach()
        }
    }

    private fun replace(sessions: List<MediaController>) {
        if (connected !== this) return
        order = sessions.map { it.sessionToken }
        for (token in callbacks.keys - order.toSet()) {
            callbacks.remove(token)?.let { (player, callback) -> player.unregisterCallback(callback) }
        }
        for (player in sessions) {
            val token = player.sessionToken
            if (token in callbacks) continue
            val callback = object : MediaController.Callback() {
                private var last = player.playbackState.transport()

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    val next = state.transport()
                    if (next == Transport.PLAYING && last != next) selected = token
                    last = next
                    publish()
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) = publish()

                override fun onSessionDestroyed() {
                    order = order - token
                    callbacks.remove(token)?.first?.unregisterCallback(this)
                    publish()
                }
            }
            callbacks[token] = player to callback
            player.registerCallback(callback, handler)
        }
        publish()
    }

    private fun publish() {
        if (connected !== this) return
        val states = order.associateWith { callbacks[it]?.first?.playbackState }
        selected = choosePlayer(order, selected) { states[it].transport() }
        val track = states[selected]?.let { callbacks[selected]?.first?.toTrack(this, it) }
        if (current.value != track) {
            current.value = track
            MediaWidget.refresh(this)
        }
    }

    private fun dispatch(action: Control, token: MediaSession.Token) {
        // Never send a stale widget tap to another player after a handoff.
        if (token != selected || !hasAccess()) return
        val player = callbacks[token]?.first ?: return
        val state = player.playbackState ?: return
        if (action !in state.controls()) return
        with(player.transportControls) {
            when (action) {
                Control.PREVIOUS -> skipToPrevious()
                Control.NEXT -> skipToNext()
                Control.TOGGLE -> if (state.transport() == Transport.PAUSED) play() else pause()
            }
        }
    }

    private fun detach() {
        manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        callbacks.values.forEach { (player, callback) -> player.unregisterCallback(callback) }
        callbacks.clear()
        if (connected !== this) return
        connected = null
        selected = null
        current.value = null
        MediaWidget.refresh(this)
    }

    override fun onListenerDisconnected() {
        detach()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }

    companion object {
        private var connected: SessionListener? = null
        private val current = MutableStateFlow<Track?>(null)
        val track = current.asStateFlow()

        fun control(action: Control, token: MediaSession.Token) {
            connected?.dispatch(action, token)
        }
    }
}
