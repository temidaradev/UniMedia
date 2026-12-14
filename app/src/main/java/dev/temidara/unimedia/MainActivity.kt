package dev.temidara.unimedia

import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.core.graphics.drawable.toBitmap
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    private var access by mutableStateOf(false)

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(this)
                else dynamicLightColorScheme(this)
            MaterialExpressiveTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize()) {
                    Setup(access, ::notificationSettings, ::pin)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        access = hasAccess()
        MediaWidget.refresh(this)
    }

    private fun notificationSettings() {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(this, SessionListener::class.java).flattenToString())
        for (intent in listOf(detail, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) {
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Some OEMs only expose the top-level list.
            }
        }
        Toast.makeText(this, R.string.no_settings, Toast.LENGTH_LONG).show()
    }

    private fun pin() {
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, MediaWidget::class.java)
        if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(provider, null, null)) {
            Toast.makeText(this, R.string.manual, Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun Setup(access: Boolean, settings: () -> Unit, pin: () -> Unit) {
    val context = LocalContext.current
    val live by SessionListener.track.collectAsState()
    var wide by rememberSaveable { mutableStateOf(false) }
    var artwork by remember { mutableStateOf(context.artworkColors) }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp)
                Spacer(Modifier.weight(1f))
                Icon(painterResource(R.drawable.brand), null, Modifier.size(56.dp), tint = colors.primary)
            }
            Spacer(Modifier.height(14.dp))
            Preview(wide, artwork, if (access) live else null)
            Spacer(Modifier.height(16.dp))
            Options(R.string.square, R.string.wide, wide) { wide = it }
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.palette), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Options(R.string.artwork, R.string.system, !artwork) {
                artwork = !it
                context.artworkColors = artwork
            }
            Spacer(Modifier.height(26.dp))
            if (!access) {
                Text(stringResource(R.string.connect), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.explain), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = if (access) pin else settings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                Text(stringResource(if (access) R.string.pin else R.string.settings),
                    style = MaterialTheme.typography.titleMedium)
            }
            if (access) {
                TextButton(onClick = settings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.enabled))
                }
            }
        }
    }
}

@Composable
private fun Options(left: Int, right: Int, second: Boolean, change: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(left, right).forEachIndexed { index, label ->
            val selected = (index == 1) == second
            val corner by animateDpAsState(if (selected) 28.dp else 6.dp)
            val shape = if (index == 0) RoundedCornerShape(28.dp, corner, corner, 28.dp)
                else RoundedCornerShape(corner, 28.dp, 28.dp, corner)
            Surface(selected = selected, onClick = { change(index == 1) }, shape = shape,
                color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun Preview(wide: Boolean, artwork: Boolean, live: Track?) {
    val context = LocalContext.current
    var index by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(true) }
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val track = live ?: remember(index, playing, resources) {
        val (title, artist, cover) = when (index) {
            0 -> Triple(R.string.demo_title, R.string.demo_artist, R.drawable.cover)
            1 -> Triple(R.string.demo_title_blue, R.string.demo_artist_blue, R.drawable.orbits)
            else -> Triple(R.string.demo_title_green, R.string.demo_artist_green, R.drawable.bloom)
        }
        Track(resources.getString(title), resources.getString(artist),
            resources.getDrawable(cover, null).toBitmap(480, 480), playing, Control.entries.toSet())
    }
    val style = remember(track.cover, artwork, colors) { Style(context, track, artwork) }
    val views = remember(track, wide, style) {
        playerViews(context, track, wide, style, preview = live == null)
    }
    Box(
        Modifier.fillMaxWidth().height(272.dp).clip(RoundedCornerShape(34.dp))
            .background(colors.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            repeat(11) { index ->
                drawCircle(colors.primary.copy(alpha = 0.11f),
                    radius = (104 + index * 10).dp.toPx(), style = Stroke(1.dp.toPx()))
            }
        }
        val width by animateDpAsState(if (wide) 352.dp else 194.dp)
        val height by animateDpAsState(if (wide) 150.dp else 194.dp)
        AndroidView(
            factory = { FrameLayout(it) },
            modifier = Modifier.padding(horizontal = 12.dp).width(width).height(height),
            update = { host ->
                if (host.tag !== views) {
                    host.removeAllViews()
                    val card = views.apply(context, host)
                    if (live == null) {
                        card.findViewById<View>(R.id.toggle).setOnClickListener { playing = !playing }
                        card.findViewById<View>(R.id.next).setOnClickListener { index = (index + 1) % 3 }
                        card.findViewById<View>(R.id.previous).setOnClickListener { index = (index + 2) % 3 }
                    }
                    host.addView(card)
                    host.tag = views
                }
            }
        )
        Text(stringResource(if (live == null) R.string.preview else R.string.live),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
}
