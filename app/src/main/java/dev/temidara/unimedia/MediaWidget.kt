package dev.temidara.unimedia

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.media.session.MediaSession
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette

var Context.artworkColors: Boolean
    get() = getSharedPreferences("widget", Context.MODE_PRIVATE).getBoolean("artwork", true)
    set(value) {
        getSharedPreferences("widget", Context.MODE_PRIVATE).edit { putBoolean("artwork", value) }
        MediaWidget.refresh(this)
    }

private const val COMMAND = "dev.temidara.unimedia.TRANSPORT"

class MediaWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != COMMAND) return super.onReceive(context, intent)
        val action = Control.entries.find { it.name == intent.getStringExtra("button") } ?: return
        @Suppress("DEPRECATION")
        val token = intent.getParcelableExtra<MediaSession.Token>("session") ?: return
        SessionListener.control(action, token)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, MediaWidget::class.java)
            if (manager.getAppWidgetIds(provider).isEmpty()) return
            val access = context.hasAccess()
            val track = if (access) SessionListener.track.value else null
            val style = Style(context, track, context.artworkColors)
            val views = RemoteViews(mapOf(
                SizeF(110f, 110f) to playerViews(context, track, false, style, access),
                SizeF(265f, 110f) to playerViews(context, track, true, style, access),
            ))
            manager.updateAppWidget(provider, views)
        }
    }
}

private fun Bitmap.forWidget(): Bitmap {
    val ratio = minOf(1f, 480f / maxOf(width, height))
    val shrunk = scale(
        (width * ratio).toInt().coerceAtLeast(1), (height * ratio).toInt().coerceAtLeast(1), true
    )
    return if (shrunk.config == Bitmap.Config.HARDWARE) shrunk.copy(Bitmap.Config.ARGB_8888, false) else shrunk
}

class Style(context: Context, track: Track?, artwork: Boolean) {
    val bitmap = track?.cover?.takeUnless { it.isRecycled }?.forWidget()
    val accent: Int

    init {
        val system = context.getColor(android.R.color.system_accent1_200)
        val seed = when {
            !artwork -> system
            bitmap == null -> 0xFFFF9365.toInt()
            else -> Palette.from(bitmap).resizeBitmapArea(4096).maximumColorCount(8)
                .generate().run { getVibrantColor(getDominantColor(system)) }
        }
        accent = ColorUtils.blendARGB(seed, Color.WHITE, 0.34f)
    }
}

private fun command(context: Context, track: Track, action: Control): PendingIntent {
    val intent = Intent(context, MediaWidget::class.java).apply {
        this.action = COMMAND
        identifier = track.session.hashCode().toString()
        putExtra("button", action.name)
        putExtra("session", track.session)
    }
    return PendingIntent.getBroadcast(
        context, action.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}

/** The setup screen uses this same RemoteViews tree, with a sample track before first play. */
fun playerViews(
    context: Context,
    track: Track?,
    wide: Boolean,
    style: Style,
    access: Boolean = true,
    preview: Boolean = false,
): RemoteViews = RemoteViews(context.packageName, if (wide) R.layout.widget_wide else R.layout.widget).apply {
    val setup = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )
    if (!preview) setOnClickPendingIntent(R.id.card, track?.openPlayer ?: setup)
    if (style.bitmap != null) setImageViewBitmap(R.id.cover, style.bitmap)
    else setImageViewResource(R.id.cover, R.drawable.cover)

    if (wide) {
        val tone = ColorUtils.blendARGB(0xFF100F16.toInt(), style.accent, 0.13f)
        setColorStateList(R.id.card, "setBackgroundTintList", ColorStateList.valueOf(tone))
    }
    val title = track?.title ?: context.getString(if (access) R.string.idle else R.string.enable)
    val artist = track?.artist ?: context.getString(if (access) R.string.start else R.string.access)
    setTextViewText(R.id.title, title.take(180))
    setTextViewText(R.id.artist, artist.take(180))
    setViewVisibility(R.id.controls, if (track == null) View.GONE else View.VISIBLE)
    val inset = (16 * context.resources.displayMetrics.density).toInt()
    setViewPadding(R.id.artist, inset, 0, inset, if (track == null) inset else 0)
    if (track == null) return@apply
    setImageViewResource(R.id.toggle, if (track.playing) R.drawable.pause else R.drawable.play)
    setContentDescription(R.id.toggle, context.getString(if (track.playing) R.string.pause else R.string.play))
    setInt(R.id.toggle, "setBackgroundResource", if (track.playing) R.drawable.playing else R.drawable.pill)
    setColorStateList(R.id.toggle, "setBackgroundTintList", ColorStateList.valueOf(style.accent))
    for ((id, action) in listOf(
        R.id.previous to Control.PREVIOUS, R.id.toggle to Control.TOGGLE, R.id.next to Control.NEXT
    )) {
        val enabled = action in track.actions
        setBoolean(id, "setEnabled", enabled)
        setInt(id, "setImageAlpha", if (enabled) 255 else 85)
        if (!preview) setOnClickPendingIntent(id, if (enabled) command(context, track, action) else null)
    }
}
