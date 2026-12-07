package com.tvhomescreen.ambient

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvhomescreen.ui.common.FadingBackground
import com.tvhomescreen.ui.common.entrance
import com.tvhomescreen.HomeData
import com.tvhomescreen.LauncherApp
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.home.WeatherEffects
import com.tvhomescreen.ui.home.icon
import com.tvhomescreen.ui.home.rememberNow
import com.tvhomescreen.ui.home.skyBrush
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.brush
import com.tvhomescreen.weather.Weather
import com.tvhomescreen.weather.WeatherClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.util.Date

private const val SlideMillis = 20_000

/** Movies and shows with a backdrop, for the screensaver slideshow. */
fun HomeData.ambientBackdrops(): List<MediaItem> =
    (featured + continueWatching + recentlyAdded).filter { it.backdrop != null }.distinctBy { it.id }

/**
 * The screensaver: Jellyfin backdrops drifting slowly over the weather sky, with a large clock.
 * Used on the home screen after a while idle, and as the TV's system screen saver.
 */
@Composable
fun AmbientScreen(settings: LauncherSettings, weather: Weather?, backdrops: List<MediaItem>, modifier: Modifier = Modifier) {
    val slides = if (settings.ambient.artwork) backdrops else emptyList()
    val sky = weather?.takeIf { settings.weather.background }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(slides.size) {
        while (slides.size > 1) {
            delay(SlideMillis.toLong())
            index = (index + 1) % slides.size
        }
    }
    val current = slides.getOrNull(index % slides.size.coerceAtLeast(1))

    Box(modifier.fillMaxSize().background(Color.Black)) {
        FadingBackground(sky?.skyBrush() ?: settings.wallpaper.brush(), Modifier.fillMaxSize(), durationMs = 1_500)
        Crossfade(targetState = current, animationSpec = tween(1_500), label = "slide") { item ->
            if (item != null) {
                // A slow push-in on each picture (the "Ken Burns" effect).
                val zoom = remember(item.id) { Animatable(1f) }
                LaunchedEffect(item.id) { zoom.animateTo(1.08f, tween(SlideMillis + 1_500, easing = LinearEasing)) }
                AsyncImage(
                    model = item.backdrop,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value },
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.10f), 0.55f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0.80f))
            )
        )
        if (sky != null) WeatherEffects(sky)

        val now = rememberNow()
        // Move the text a few pixels every minute so nothing stays in one place on OLED screens.
        val minute = (now / 60_000).toInt()
        val shiftX = ((minute * 7) % 9 - 4) * 3
        val shiftY = ((minute * 5) % 7 - 3) * 3
        val context = LocalContext.current
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 56.dp).offset(shiftX.dp, shiftY.dp)
                .entrance(500, rise = 32f),
        ) {
            Text(
                DateFormat.getTimeFormat(context).format(Date(now)),
                style = TextStyle(fontSize = 96.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp, fontFeatureSettings = "tnum"),
                color = TextPrimary,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(DateFormat.format("EEEE, MMMM d", Date(now)).toString(), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                if (weather != null && settings.weather.show) {
                    Text("·", style = MaterialTheme.typography.titleLarge, color = TextSecondary)
                    Icon(weather.icon(), contentDescription = null, tint = TextPrimary, modifier = Modifier.size(24.dp))
                    Text(
                        listOfNotNull(weather.temperature?.let { "$it°" }, weather.description).joinToString("  "),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                }
            }
        }
        if (current != null) {
            Text(
                current.title,
                style = MaterialTheme.typography.titleSmall,
                color = TextSecondary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 64.dp, bottom = 60.dp).offset(shiftX.dp, shiftY.dp)
                    .entrance(900, rise = 0f, shiftX = 24f),
            )
        }
    }
}

/** What the system screen saver shows, loaded without the home screen running. */
data class AmbientContent(val settings: LauncherSettings, val weather: Weather?, val backdrops: List<MediaItem>)

object AmbientLoader {
    suspend fun load(app: LauncherApp): AmbientContent = coroutineScope {
        val s = app.settingsStore.settings.filterNotNull().first()
        val media = async {
            if (!s.ambient.artwork || !s.jellyfin.isSignedIn) emptyList()
            else listOf(
                async { runCatching { app.jellyfin.featured(s.jellyfin) }.getOrDefault(emptyList()) },
                async { runCatching { app.jellyfin.continueWatching(s.jellyfin) }.getOrDefault(emptyList()) },
                async { runCatching { app.jellyfin.recentlyAdded(s.jellyfin) }.getOrDefault(emptyList()) },
            ).flatMap { it.await() }.filter { it.backdrop != null }.distinctBy { it.id }
        }
        val weather = async {
            val w = s.weather
            when {
                !w.show && !w.background -> null
                w.latitude != null && w.longitude != null ->
                    runCatching { app.weather.current(w.latitude, w.longitude, w.unit).copy(place = w.placeName) }.getOrNull()
                s.homeAssistant.isConfigured -> runCatching {
                    WeatherClient.fromHomeAssistant(app.homeAssistant.states(s.homeAssistant).associateBy { it.entityId })
                }.getOrNull()
                else -> null
            }
        }
        AmbientContent(s, weather.await(), media.await())
    }
}
