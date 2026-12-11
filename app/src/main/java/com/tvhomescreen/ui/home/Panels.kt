package com.tvhomescreen.ui.home

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.ui.common.MenuRow
import com.tvhomescreen.ui.common.dialogMotion
import com.tvhomescreen.ui.common.ignoreHeldOk
import com.tvhomescreen.ui.common.rememberDialogMotion
import com.tvhomescreen.ui.theme.LocalAccent
import com.tvhomescreen.ui.theme.Surface1
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary
import com.tvhomescreen.ui.theme.onAccent
import com.tvhomescreen.weather.DayForecast
import com.tvhomescreen.weather.Forecast
import com.tvhomescreen.weather.HourForecast
import com.tvhomescreen.weather.Weather
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

@Composable
private fun PanelDialog(onDismiss: () -> Unit, width: Dp, content: @Composable () -> Unit) {
    val motion = rememberDialogMotion(onDismiss)
    Dialog(onDismissRequest = motion::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(width)
                .ignoreHeldOk()
                .dialogMotion(motion, fromScale = 0.9f)
                .clip(RoundedCornerShape(28.dp))
                .background(Surface1)
                .padding(28.dp),
        ) { content() }
    }
}

private val Amber = Color(0xFFFFC857)
private fun accentOrBlue(accent: Color) = if (accent == Color.White) Color(0xFF4C8DFF) else accent

// ---------------- Forecast ----------------

/** The week ahead, opened by selecting the weather in the top bar. Selecting a day shows it hour by hour. */
@Composable
fun ForecastDialog(weather: Weather?, place: String, load: suspend () -> Result<Forecast>, onDismiss: () -> Unit) {
    var result by remember { mutableStateOf<Result<Forecast>?>(null) }
    LaunchedEffect(Unit) { result = load() }
    var openDay by remember { mutableStateOf<DayForecast?>(null) }
    var lastDay by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val close = remember { FocusRequester() }

    PanelDialog(onDismiss, 720.dp) {
        BackHandler(openDay != null) { openDay = null }
        val day = openDay
        if (day == null) CurrentWeather(weather, place) else DayHeader(day)
        Spacer(Modifier.height(18.dp))
        val forecast = result?.getOrNull()
        when {
            result == null -> Text("Loading the forecast…", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            forecast == null -> Text(
                result?.exceptionOrNull()?.message ?: "The forecast isn't available right now.",
                style = MaterialTheme.typography.bodyMedium, color = TextSecondary,
            )
            // Both views are as tall as the week, so the panel doesn't jump between them.
            else -> Box(Modifier.fillMaxWidth().height(DayRowHeight * forecast.days.size.coerceAtLeast(5)), contentAlignment = Alignment.CenterStart) {
                if (day == null) {
                    val temps = forecast.days.flatMap { listOfNotNull(it.low, it.high) }
                    Column(Modifier.align(Alignment.TopStart)) {
                        forecast.days.forEachIndexed { i, d ->
                            DayRow(
                                d, rangeLow = temps.minOrNull() ?: 0, rangeHigh = temps.maxOrNull() ?: 1,
                                onClick = { lastDay = i; openDay = d },
                                modifier = if (i == lastDay) Modifier.focusRequester(focus) else Modifier,
                            )
                        }
                    }
                } else {
                    val hours = forecast.hoursOn(day.date)
                    if (hours.isNotEmpty()) HourStrip(hours, focus)
                    else Text("There's no hour-by-hour forecast for this day yet.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (day == null) MenuRow("Close", onDismiss, Modifier.focusRequester(close))
        else MenuRow("Back to the week", { openDay = null }, Modifier.focusRequester(close))
        LaunchedEffect(day, forecast != null) {
            withFrameNanos { }
            // The day or hour if there is one to highlight, otherwise the button.
            val list = forecast != null && if (day == null) forecast.days.isNotEmpty() else forecast.hoursOn(day.date).isNotEmpty()
            runCatching { (if (list) focus else close).requestFocus() }
        }
    }
}

private val DayRowHeight = 42.dp

@Composable
private fun CurrentWeather(weather: Weather?, place: String) {
    Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (weather != null) {
            Icon(weather.icon(), null, tint = TextPrimary, modifier = Modifier.size(44.dp))
            Spacer(Modifier.width(16.dp))
            weather.temperature?.let {
                Text("$it°", style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.SemiBold), color = TextPrimary)
                Spacer(Modifier.width(18.dp))
            }
        }
        Column {
            Text(weather?.description ?: "Forecast", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            if (place.isNotBlank()) Text(place, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}

@Composable
private fun DayHeader(day: DayForecast) {
    Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Weather(day.kind, false, null, "").icon(), null, tint = TextPrimary, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                if (day.date == LocalDate.now()) "Next 24 hours" else day.date.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.getDefault()),
                style = MaterialTheme.typography.titleLarge, color = TextPrimary,
            )
            val range = listOfNotNull(day.high?.let { "High $it°" }, day.low?.let { "Low $it°" }, day.precipitation?.takeIf { it >= 10 }?.let { "$it% chance of rain or snow" })
            Text(range.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}

/** One day's hours side by side, with a bar for each temperature. */
@Composable
private fun HourStrip(hours: List<HourForecast>, focus: FocusRequester) {
    // Today starts now; other days start in the morning, with the night before a few steps to the left.
    val start = remember(hours) { hours.indexOfFirst { it.time.hour >= 8 }.takeIf { hours.first().time.hour == 0 && it > 0 && hours.first().time.toLocalDate() != LocalDate.now() } ?: 0 }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    val temps = hours.mapNotNull { it.temperature }
    val low = temps.minOrNull() ?: 0
    val span = ((temps.maxOrNull() ?: 1) - low).coerceAtLeast(1).toFloat()
    LazyRow(Modifier.fillMaxWidth(), state = state) {
        itemsIndexed(hours) { i, h ->
            HourCell(h, level = h.temperature?.let { (it - low) / span }, modifier = if (i == start) Modifier.focusRequester(focus) else Modifier)
        }
    }
}

@Composable
private fun HourCell(h: HourForecast, level: Float?, modifier: Modifier) {
    val context = LocalContext.current
    val now = LocalDateTime.now()
    val isNow = h.time.hour == now.hour && h.time.toLocalDate() == now.toLocalDate()
    val label = if (isNow) "Now"
        else h.time.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h a", Locale.getDefault()))
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .width(60.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .focusable()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (focused) TextPrimary else TextSecondary, maxLines = 1)
        Spacer(Modifier.height(10.dp))
        Icon(Weather(h.kind, h.isNight, null, "").icon(), null, tint = TextPrimary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(4.dp))
        Rain(h.precipitation)
        Column(Modifier.height(112.dp), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(h.temperature?.let { "$it°" } ?: "–", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            if (level != null) {
                Box(
                    Modifier
                        .width(8.dp)
                        .height(14.dp + 60.dp * level)
                        .clip(CircleShape)
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(Color(0xFF7FB8FF), Amber, level), Color(0xFF7FB8FF)))),
                )
            }
        }
    }
}

@Composable
private fun Rain(percent: Int?) {
    Row(Modifier.height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        if (percent != null && percent >= 10) {
            Icon(Icons.Default.WaterDrop, null, tint = Color(0xFF7FB8FF), modifier = Modifier.size(12.dp))
            Text(" $percent%", style = MaterialTheme.typography.bodySmall, color = Color(0xFF9CC8FF))
        }
    }
}

@Composable
private fun DayRow(d: DayForecast, rangeLow: Int, rangeHigh: Int, onClick: () -> Unit, modifier: Modifier) {
    val label = if (d.date == LocalDate.now()) "Today" else d.date.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.getDefault())
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(DayRowHeight),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = TextPrimary,
            focusedContainerColor = Color.White.copy(alpha = 0.14f), focusedContentColor = TextPrimary,
        ),
    ) { Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = TextPrimary, modifier = Modifier.width(90.dp))
        Icon(Weather(d.kind, false, null, "").icon(), null, tint = TextPrimary, modifier = Modifier.size(24.dp))
        Box(Modifier.width(70.dp).padding(start = 12.dp)) { Rain(d.precipitation) }
        Text(d.low?.let { "$it°" } ?: "", style = MaterialTheme.typography.titleSmall, color = TextSecondary,
            modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        // Bar showing this day's low to high against the whole forecast's range.
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 14.dp).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))) {
            val span = (rangeHigh - rangeLow).coerceAtLeast(1).toFloat()
            val from = ((d.low ?: d.high ?: rangeLow) - rangeLow) / span
            val to = ((d.high ?: d.low ?: rangeHigh) - rangeLow) / span
            Box(
                Modifier
                    .offset(x = maxWidth * from)
                    .width(maxWidth * (to - from).coerceAtLeast(0.04f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF7FB8FF), Amber))),
            )
        }
        Text(d.high?.let { "$it°" } ?: "", style = MaterialTheme.typography.titleSmall, color = TextPrimary, modifier = Modifier.width(40.dp))
        Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
    } }
}

// ---------------- Home Assistant controls ----------------

/** Brightness for a dimmable light, or temperature and mode for a thermostat. */
@Composable
fun EntityControlDialog(
    entity: HaEntity,
    onBrightness: (Int) -> Unit,
    onTemperature: (Double) -> Unit,
    onMode: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    PanelDialog(onDismiss, 560.dp) {
        Text(entity.name, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        Spacer(Modifier.height(18.dp))
        if (entity.domain == "climate") ThermostatControls(entity, onTemperature, onMode)
        else LightControls(entity, onBrightness)
        Spacer(Modifier.height(10.dp))
        MenuRow("Done", onDismiss)
    }
}

/** A row that changes a value with ◀ ▶ while highlighted. */
@Composable
private fun Stepper(
    value: String,
    caption: String,
    onStep: (Int) -> Unit,
    onPress: (() -> Unit)?,
    focus: FocusRequester,
    bar: Float? = null,
    barColor: Color = Amber,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (focused) 0.12f else 0.05f))
            .border(BorderStroke(2.dp, if (focused) Color.White else Color.Transparent), RoundedCornerShape(18.dp))
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                when (e.key) {
                    Key.DirectionLeft -> { if (e.type == KeyEventType.KeyDown) onStep(-1); true }
                    Key.DirectionRight -> { if (e.type == KeyEventType.KeyDown) onStep(1); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (onPress == null) false else { if (e.type == KeyEventType.KeyUp) onPress(); true }
                    }
                    else -> false
                }
            }
            .focusable()
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.ChevronLeft, null, tint = TextSecondary, modifier = Modifier.size(30.dp))
            Text(
                value,
                style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = TextPrimary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(30.dp))
        }
        if (bar != null) {
            val shown by animateFloatAsState(bar, label = "bar")
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(shown.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(barColor))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(caption, style = MaterialTheme.typography.bodySmall, color = TextTertiary, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun LightControls(entity: HaEntity, onBrightness: (Int) -> Unit) {
    val focus = remember { FocusRequester() }
    var percent by remember { mutableIntStateOf(if (entity.isOn) entity.brightnessPercent ?: 100 else 0) }
    var lastOn by remember { mutableIntStateOf(percent.takeIf { it > 0 } ?: 100) }
    var changed by remember { mutableStateOf(false) }
    LaunchedEffect(percent, changed) {
        if (!changed) return@LaunchedEffect
        delay(300) // wait for the remote to settle before telling Home Assistant
        onBrightness(percent)
    }
    fun set(p: Int) { percent = p.coerceIn(0, 100); if (percent > 0) lastOn = percent; changed = true }
    Stepper(
        value = if (percent == 0) "Off" else "$percent%",
        caption = "◀ ▶ dim or brighten  ·  OK turns it ${if (percent == 0) "on" else "off"}",
        onStep = { d -> set(if (percent == 0 && d > 0) 10 else percent + d * 10) },
        onPress = { set(if (percent > 0) 0 else lastOn) },
        focus = focus,
        bar = percent / 100f,
    )
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

private val HvacNames = mapOf(
    "off" to "Off", "heat" to "Heat", "cool" to "Cool", "heat_cool" to "Auto", "auto" to "Auto", "dry" to "Dry", "fan_only" to "Fan",
)

@Composable
private fun ThermostatControls(entity: HaEntity, onTemperature: (Double) -> Unit, onMode: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val step = entity.attrNumber("target_temp_step") ?: 0.5
    val min = entity.attrNumber("min_temp") ?: 7.0
    val max = entity.attrNumber("max_temp") ?: 35.0
    var target by remember { mutableDoubleStateOf(entity.attrNumber("temperature") ?: entity.attrNumber("current_temperature") ?: 20.0) }
    var mode by remember { mutableStateOf(entity.state) }
    var changed by remember { mutableStateOf(false) }
    LaunchedEffect(target, changed) {
        if (!changed) return@LaunchedEffect
        delay(500)
        onTemperature(target)
    }
    fun fmt(t: Double) = if (step < 1.0) "%.1f°".format(Locale.getDefault(), t) else "${t.toInt()}°"
    val current = entity.attrNumber("current_temperature")
    val action = entity.attr("hvac_action")?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }

    Stepper(
        value = fmt(target),
        caption = listOfNotNull(current?.let { "Now ${fmt(it)}" }, action, "◀ ▶ change the target").joinToString("  ·  "),
        onStep = { d -> target = (target + d * step).coerceIn(min, max); changed = true },
        onPress = null,
        focus = focus,
    )
    val modes = entity.attrList("hvac_modes")
    if (modes.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        val accent = accentOrBlue(LocalAccent.current)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            modes.forEach { m ->
                val selected = m == mode
                Surface(
                    onClick = { mode = m; onMode(m) },
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (selected) accent else Color.White.copy(alpha = 0.08f),
                        contentColor = if (selected) accent.onAccent() else Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Text(
                        HvacNames[m] ?: m.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
