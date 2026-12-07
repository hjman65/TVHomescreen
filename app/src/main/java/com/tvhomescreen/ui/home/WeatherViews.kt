package com.tvhomescreen.ui.home

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.ModeNight
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.weather.Weather
import com.tvhomescreen.weather.WeatherKind
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

fun Weather.icon(): ImageVector = when (kind) {
    WeatherKind.CLEAR -> if (isNight) Icons.Default.ModeNight else Icons.Default.WbSunny
    WeatherKind.PARTLY_CLOUDY -> if (isNight) Icons.Default.NightsStay else Icons.Default.WbCloudy
    WeatherKind.CLOUDY, WeatherKind.FOG -> Icons.Default.Cloud
    WeatherKind.DRIZZLE -> Icons.Default.Grain
    WeatherKind.RAIN -> Icons.Default.WaterDrop
    WeatherKind.SNOW -> Icons.Default.AcUnit
    WeatherKind.STORM -> Icons.Default.Thunderstorm
}

/** The sky behind the home screen: dark enough that white text always reads. */
fun Weather.skyBrush(): Brush {
    fun v(a: Long, b: Long, c: Long) = Brush.verticalGradient(listOf(Color(a), Color(b), Color(c)))
    return when (kind) {
        WeatherKind.CLEAR -> if (isNight) v(0xFF0D1838, 0xFF0A1128, 0xFF05070F) else v(0xFF1B5089, 0xFF123660, 0xFF0A1220)
        WeatherKind.PARTLY_CLOUDY -> if (isNight) v(0xFF141E36, 0xFF0E1426, 0xFF06080F) else v(0xFF2A4E74, 0xFF1C3552, 0xFF0B111B)
        WeatherKind.CLOUDY -> if (isNight) v(0xFF1E222A, 0xFF15181E, 0xFF08090C) else v(0xFF3A424E, 0xFF262B34, 0xFF0E1014)
        WeatherKind.FOG -> if (isNight) v(0xFF262A30, 0xFF1A1D22, 0xFF0A0B0D) else v(0xFF4A5059, 0xFF30353C, 0xFF121417)
        WeatherKind.DRIZZLE, WeatherKind.RAIN -> if (isNight) v(0xFF161C26, 0xFF10141B, 0xFF06080B) else v(0xFF2B3746, 0xFF1C2532, 0xFF0A0E14)
        WeatherKind.SNOW -> if (isNight) v(0xFF26303F, 0xFF1A212C, 0xFF0A0D12) else v(0xFF5B6B80, 0xFF3A4659, 0xFF131922)
        WeatherKind.STORM -> if (isNight) v(0xFF15121F, 0xFF0E0C16, 0xFF050408) else v(0xFF221E33, 0xFF16131F, 0xFF07060C)
    }
}

/** Icon and temperature for the top bar. */
@Composable
internal fun WeatherChip(weather: Weather, modifier: Modifier = Modifier) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        androidx.compose.animation.Crossfade(weather.icon(), animationSpec = androidx.compose.animation.core.tween(Motion.Medium), label = "wxIcon") {
            Icon(it, contentDescription = weather.description, modifier = Modifier.size(22.dp))
        }
        weather.temperature?.let { t ->
            androidx.compose.animation.AnimatedContent(t, transitionSpec = { with(Motion) { valueTransform() } }, label = "temp") {
                Text("$it°", style = barText())
            }
        }
    }
}

private class Drops(count: Int, seed: Int) {
    private val r = Random(seed)
    val x = FloatArray(count) { r.nextFloat() }
    val phase = FloatArray(count) { r.nextFloat() }
    val speed = FloatArray(count) { 0.75f + r.nextFloat() * 0.5f }
    val size = FloatArray(count) { r.nextFloat() }
}

/**
 * Rain, snow, clouds, fog, lightning, sun or stars, drawn over the background and under the rows.
 * Animates only while the home screen is showing, and stays still when the TV's animations are off.
 */
@Composable
internal fun WeatherEffects(weather: Weather, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val animate = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    var time by remember { mutableFloatStateOf(0f) }
    if (animate) {
        LaunchedEffect(Unit) {
            val start = withInfiniteAnimationFrameNanos { it }
            while (true) withInfiniteAnimationFrameNanos { time = (it - start) / 1_000_000_000f }
        }
    }
    val falling = remember(weather.kind, weather.intensity) {
        val count = when (weather.kind) {
            WeatherKind.DRIZZLE -> 45
            WeatherKind.RAIN, WeatherKind.STORM -> (70 + 110 * weather.intensity).toInt()
            WeatherKind.SNOW -> (45 + 90 * weather.intensity).toInt()
            else -> 0
        }
        Drops(count, 7)
    }
    val starField = remember { Drops(70, 11) }
    val cloudField = remember { Drops(6, 3) }

    Canvas(modifier.fillMaxSize()) {
        val t = time
        val night = weather.isNight
        when (weather.kind) {
            WeatherKind.CLEAR -> if (night) { stars(starField, t); glow(0.82f, 0.12f, 0.32f, Color(0xFFCFE0FF), 0.12f) }
                else glow(0.82f, 0.06f, 0.55f, Color(0xFFFFD27A), 0.20f + 0.04f * sin(t * 0.6f))
            WeatherKind.PARTLY_CLOUDY -> {
                if (night) { stars(starField, t, 0.5f); glow(0.82f, 0.12f, 0.28f, Color(0xFFCFE0FF), 0.10f) }
                else glow(0.82f, 0.06f, 0.45f, Color(0xFFFFD27A), 0.16f)
                clouds(cloudField, t, 3, if (night) 0.06f else 0.10f)
            }
            WeatherKind.CLOUDY -> clouds(cloudField, t, 6, if (night) 0.08f else 0.13f)
            WeatherKind.FOG -> { clouds(cloudField, t, 4, 0.10f); fog(t) }
            WeatherKind.DRIZZLE -> { clouds(cloudField, t, 4, 0.08f); rain(falling, t, len = 10f, width = 1f, speed = 0.9f, alpha = 0.22f) }
            WeatherKind.RAIN -> { clouds(cloudField, t, 5, 0.09f); rain(falling, t, len = 22f, width = 1.5f, speed = 1.5f, alpha = 0.28f) }
            WeatherKind.SNOW -> { clouds(cloudField, t, 3, 0.07f); snow(falling, t) }
            WeatherKind.STORM -> {
                clouds(cloudField, t, 6, 0.07f)
                rain(falling, t, len = 26f, width = 1.5f, speed = 1.8f, alpha = 0.30f)
                lightning(t)
            }
        }
    }
}

private fun DrawScope.glow(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
    val c = Offset(size.width * cx, size.height * cy)
    val r = size.height * radius
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), c, r), r, c)
}

private fun DrawScope.stars(s: Drops, t: Float, amount: Float = 1f) {
    val n = (s.x.size * amount).toInt()
    for (i in 0 until n) {
        val a = 0.25f + 0.5f * (0.5f + 0.5f * sin(t * (0.6f + s.speed[i]) + s.phase[i] * 2f * PI.toFloat()))
        drawCircle(Color.White.copy(alpha = a), (0.6f + s.size[i]).dp.toPx(), Offset(s.x[i] * size.width, s.phase[i] * size.height * 0.6f))
    }
}

/** Soft clouds drifting right, each made of three overlapping glows. */
private fun DrawScope.clouds(s: Drops, t: Float, count: Int, alpha: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until minOf(count, s.x.size)) {
        val r = h * (0.22f + 0.14f * s.size[i])
        val span = w + 4 * r
        val x = ((s.x[i] * span + t * w * 0.006f * s.speed[i]) % span) - 2 * r
        val y = h * (0.05f + 0.35f * s.phase[i])
        for (k in -1..1) {
            val c = Offset(x + k * r * 0.9f, y + (if (k == 0) -r * 0.25f else 0f))
            val rr = r * if (k == 0) 1f else 0.75f
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = alpha), Color.Transparent), c, rr), rr, c)
        }
    }
}

private fun DrawScope.fog(t: Float) {
    val w = size.width
    val h = size.height
    for (k in 0..2) {
        // A band of soft glows, so the fog has no hard edges.
        val y = h * (0.45f + 0.18f * k)
        val r = h * 0.22f
        val shift = sin(t * 0.05f + k * 2f) * w * 0.12f + (if (k % 2 == 0) 0f else w * 0.1f)
        for (j in 0..5) {
            val c = Offset(w * j / 5f + shift, y)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), c, r), r, c)
        }
    }
}

private fun DrawScope.rain(s: Drops, t: Float, len: Float, width: Float, speed: Float, alpha: Float) {
    val h = size.height
    val l = len.dp.toPx()
    val slant = 0.18f
    val color = Color(0xFFCFDDF0)
    for (i in s.x.indices) {
        val travel = h + l
        val y = ((s.phase[i] + t * speed * s.speed[i]) % 1f) * travel - l
        val x = s.x[i] * (size.width + h * slant) - y * slant
        val dl = l * (0.7f + 0.6f * s.size[i])
        drawLine(
            color.copy(alpha = alpha * (0.6f + 0.4f * s.size[i])),
            Offset(x, y), Offset(x + dl * slant, y + dl),
            strokeWidth = width.dp.toPx(), cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.snow(s: Drops, t: Float) {
    val h = size.height
    for (i in s.x.indices) {
        val y = ((s.phase[i] + t * 0.06f * s.speed[i]) % 1f) * (h + 20f) - 10f
        val x = s.x[i] * size.width + sin(t * 0.8f * s.speed[i] + s.phase[i] * 6f) * 14.dp.toPx()
        drawCircle(Color.White.copy(alpha = 0.25f + 0.35f * s.size[i]), (1.2f + 2.6f * s.size[i]).dp.toPx(), Offset(x, y))
    }
}

/** A double flash every 7–11 seconds. */
private fun DrawScope.lightning(t: Float) {
    val period = 9f
    val n = floor(t / period)
    val local = t - n * period - 2f * Random(n.toInt()).nextFloat()
    val a = when {
        local in 0f..0.12f -> 0.30f * (1f - local / 0.12f)
        local in 0.22f..0.40f -> 0.22f * (1f - (local - 0.22f) / 0.18f)
        else -> 0f
    }
    if (a > 0f) drawRect(Color.White.copy(alpha = a))
}
