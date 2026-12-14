package dev.temidara.unimedia

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @Test fun bothLayoutsInflateAndRespectPlaybackActions() {
        val image = Bitmap.createBitmap(1080, 1080, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.BLUE)
        val track = Track("First track", "Artist", image, true, setOf(Control.TOGGLE))
        val style = Style(context, track, true)
        assertEquals(480, style.bitmap?.width)
        instrumentation.runOnMainSync {
            for (wide in listOf(false, true)) {
                val view = playerViews(context, track, wide, style).apply(context, FrameLayout(context))
                assertEquals("First track", view.findViewById<TextView>(R.id.title).text)
                assertFalse(view.findViewById<android.view.View>(R.id.next).isEnabled)
                val idle = playerViews(context, null, wide, Style(context, null, true), false)
                idle.reapply(context, view)
                assertEquals(context.getString(R.string.enable), view.findViewById<TextView>(R.id.title).text)
            }
        }
    }

    @Test fun followsTwoSessionsAndRoutesOnlyCurrentControls() {
        assumeTrue("Enable notification access on an isolated emulator", context.hasAccess())
        // Instrumentation stops the app process. Allow Android to rebind the listener.
        android.service.notification.NotificationListenerService.requestRebind(
            android.content.ComponentName(context, SessionListener::class.java)
        )
        val a = MediaSession(context, "player-a")
        val b = MediaSession(context, "player-b")
        val next = AtomicInteger()
        try {
            a.publish("First", PlaybackState.STATE_PLAYING)
            await { SessionListener.track.value?.session == a.sessionToken }
            b.setCallback(object : MediaSession.Callback() {
                override fun onPause() = b.publish("Second", PlaybackState.STATE_PAUSED)
                override fun onPlay() = b.publish("Second", PlaybackState.STATE_PLAYING)
                override fun onSkipToNext() { next.incrementAndGet() }
            }, Handler(Looper.getMainLooper()))
            a.publish("First", PlaybackState.STATE_PAUSED)
            b.publish("Second", PlaybackState.STATE_PLAYING)
            await { SessionListener.track.value?.title == "Second" }
            instrumentation.runOnMainSync {
                val track = requireNotNull(SessionListener.track.value)
                val view = playerViews(context, track, false, Style(context, track, true))
                    .apply(context, FrameLayout(context))
                view.findViewById<android.view.View>(R.id.next).performClick()
                view.findViewById<android.view.View>(R.id.toggle).performClick()
            }
            await { next.get() == 1 && SessionListener.track.value?.playing == false }
            instrumentation.runOnMainSync { SessionListener.control(Control.TOGGLE, b.sessionToken) }
            await { SessionListener.track.value?.playing == true }
            a.publish("First again", PlaybackState.STATE_PLAYING)
            await { SessionListener.track.value?.title == "First again" }
            instrumentation.runOnMainSync { SessionListener.control(Control.NEXT, b.sessionToken) }
            instrumentation.waitForIdleSync()
            assertEquals(1, next.get())
        } finally {
            a.release()
            b.release()
        }
        await { SessionListener.track.value == null }
    }

    private fun MediaSession.publish(name: String, state: Int) {
        setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, name).build())
        setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT)
            .setState(state, 0, 1f).build())
        isActive = true
    }

    private fun await(check: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 16000
        while (!check() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
        assertTrue(check())
    }
}
