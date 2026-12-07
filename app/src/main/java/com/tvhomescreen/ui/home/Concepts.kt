package com.tvhomescreen.ui.home

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvhomescreen.HomeData
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.AppRepository
import com.tvhomescreen.data.LabelMode
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.theme.LocalAccent
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Date

private fun accentOr(accent: Color, fallback: Color) = if (accent == Color.White) fallback else accent

// ================================================================ Spotlight

private enum class SpotCategory(val title: String) { APPS("Apps"), WATCH("Watch"), HOME("Home") }

/**
 * One carousel in the middle of the screen. The highlighted item is large and centred, its
 * neighbours shrink and fade. Up/Down switches between Apps, Watch and Home.
 */
@Composable
internal fun SpotlightHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val favorites = rememberFavorites(settings, data)
    val media = remember(data) {
        (data.continueWatching.map { it to true } + data.nextUp.map { it to true } + data.recentlyAdded.map { it to false })
            .distinctBy { it.first.id }
    }
    val entities = settings.homeAssistant.entities.mapNotNull { data.haStates[it] }
    val categories = buildList {
        add(SpotCategory.APPS)
        if (media.isNotEmpty()) add(SpotCategory.WATCH)
        if (entities.isNotEmpty()) add(SpotCategory.HOME)
    }
    var catIndex by remember { mutableIntStateOf(0) }
    val category = categories[catIndex.coerceIn(0, categories.lastIndex)]
    var focusedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var caption by remember { mutableStateOf("" to "") }
    val hero = rememberHero(data, focusedMedia, null)
    val carouselFocus = remember { FocusRequester() }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || movingPackage != null) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionUp -> if (catIndex > 0) { catIndex--; true } else false
                    Key.DirectionDown -> if (catIndex < categories.lastIndex) { catIndex++; true } else false
                    else -> false
                }
            },
    ) {
        HomeBackground(settings, if (category == SpotCategory.WATCH) hero.backdrop else null, data.weather)
        if (category != SpotCategory.WATCH) {
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent))))
        }
        if (settings.showClock) ClockText(Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 48.dp))

        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(36.dp))
            // Category switcher: the current one is bright, the others are hints of what's above and below.
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                categories.forEach { c ->
                    val on = c == category
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            c.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = if (on) 22.sp else 18.sp),
                            color = if (on) TextPrimary else TextTertiary,
                        )
                        Box(
                            Modifier.padding(top = 6.dp).size(width = if (on) 22.dp else 0.dp, height = 3.dp)
                                .clip(CircleShape).background(accentOr(LocalAccent.current, Color.White)),
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            key(category) {
                when (category) {
                    SpotCategory.APPS -> SpotCarousel(
                        count = favorites.size + 2, itemWidth = 300.dp, focus = carouselFocus,
                    ) { i, mod, unfocused, onFocus ->
                        when {
                            i < favorites.size -> {
                                val app = favorites[i]
                                val moving = app.packageName == movingPackage
                                AppTile(
                                    app = app, repo = repo, width = 300.dp, labels = LabelMode.NEVER, moving = moving,
                                    onClick = { if (!moving) actions.launchApp(app) },
                                    onLongClick = { if (!moving) actions.showAppMenu(app) },
                                    onFocused = { onFocus(); focusedMedia = null; caption = app.label to "" },
                                    unfocusedScale = unfocused, focusedScale = 1f,
                                    modifier = mod.moveKeys(moving, app.packageName, actions, onMovingDone),
                                )
                            }
                            i == favorites.size -> IconTile(
                                Icons.Default.Apps, "All apps", 300.dp, { actions.openAllApps(false) }, mod,
                                unfocusedScale = unfocused, focusedScale = 1f,
                                onFocused = { onFocus(); caption = "All apps" to "Every app on this TV" },
                            )
                            else -> IconTile(
                                Icons.Default.Settings, "Settings", 300.dp, actions::openSettings, mod,
                                unfocusedScale = unfocused, focusedScale = 1f,
                                onFocused = { onFocus(); caption = "Settings" to "Layout, Jellyfin, Home Assistant" },
                            )
                        }
                    }
                    SpotCategory.WATCH -> SpotCarousel(media.size, 340.dp, carouselFocus) { i, mod, unfocused, onFocus ->
                        val (item, play) = media[i]
                        MediaCard(
                            item = item, width = 340.dp,
                            onClick = { actions.openMedia(item, play) }, onLongClick = { actions.showMediaMenu(item) },
                            onFocused = { onFocus(); focusedMedia = item; caption = item.title to item.meta },
                            unfocusedScale = unfocused, focusedScale = 1f, modifier = mod,
                        )
                    }
                    SpotCategory.HOME -> SpotCarousel(entities.size, 220.dp, carouselFocus) { i, mod, unfocused, onFocus ->
                        val e = entities[i]
                        SpotHaCard(
                            e, unfocused,
                            onClick = { actions.tapEntity(e) },
                            onFocused = { onFocus(); caption = e.name to e.displayState },
                            modifier = mod,
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            AnimatedContent(caption, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "caption") { (title, sub) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = MaterialTheme.typography.displaySmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sub, style = MaterialTheme.typography.titleMedium, color = TextSecondary, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "▲ ▼ switch rows  ·  hold OK for options",
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary,
                modifier = Modifier.padding(bottom = 28.dp),
            )
        }
    }

    LaunchedEffect(category, data.appsLoaded) {
        delay(60)
        runCatching { carouselFocus.requestFocus() }
    }
    LaunchedEffect(resetEvents) { resetEvents.collect { catIndex = 0; runCatching { carouselFocus.requestFocus() } } }
}

/** Square smart-home card for the Spotlight carousel: big icon, glows when the device is on. */
@Composable
private fun SpotHaCard(entity: HaEntity, unfocusedScale: Float, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier) {
    val on = entity.isOn && entity.isActionable
    val glow = if (entity.domain == "light") Color(0xFFFFC857) else accentOr(LocalAccent.current, Color(0xFF4C8DFF))
    val shape = RoundedCornerShape(28.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(220.dp).onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(scale = unfocusedScale, focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            focusedContainerColor = Color.White.copy(alpha = 0.16f),
            contentColor = TextPrimary, focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = shape),
        ),
    ) {
        Box(
            Modifier.fillMaxSize().background(
                if (on) Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent)) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(96.dp).clip(CircleShape).background(if (on) glow else Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(haIcon(entity), contentDescription = null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(48.dp))
            }
        }
    }
}

/** Horizontal carousel that keeps the focused item centred and shrinks the rest. */
@Composable
private fun SpotCarousel(
    count: Int,
    itemWidth: Dp,
    focus: FocusRequester,
    item: @Composable (index: Int, modifier: Modifier, unfocusedScale: Float, onFocus: () -> Unit) -> Unit,
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = ((maxWidth - itemWidth) / 2).coerceAtLeast(0.dp)
        LazyRow(
            state = state,
            contentPadding = PaddingValues(start = side, end = side, top = 24.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy((-18).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(count) { i ->
                var focused by remember { mutableStateOf(false) }
                val a by animateFloatAsState(if (focused) 1f else 0.45f, label = "a")
                Box(Modifier.alpha(a).onFocusChanged { focused = it.hasFocus }) {
                    item(
                        i,
                        if (i == 0) Modifier.maybeFocus(focus, true) else Modifier,
                        0.78f,
                    ) { scope.launch { state.animateScrollToItem(i) } }
                }
            }
        }
    }
}

// ================================================================ Editorial

private val Serif = FontFamily.Serif
private val Paper = Color(0xFF141311)
private val Ink = Color(0xFFEFE9DD)
private val InkSoft = Color(0xFFB9B2A4)
private val Rule = Color(0xFF3A3731)

/**
 * A front page: the show you're watching is the headline, everything else is typeset lists.
 * No tiles, no artwork walls.
 */
@Composable
internal fun EditorialHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val context = LocalContext.current
    val now = rememberNow()
    val favorites = rememberFavorites(settings, data)
    val lead = data.continueWatching.firstOrNull() ?: data.nextUp.firstOrNull() ?: data.featured.firstOrNull()
    val upNext = (data.continueWatching + data.nextUp).filter { it.id != lead?.id }.distinctBy { it.id }.take(5)
    val fresh = data.recentlyAdded.take(5)
    val entities = settings.homeAssistant.entities.mapNotNull { data.haStates[it] }
    val firstFocus = remember { FocusRequester() }
    val accent = accentOr(LocalAccent.current, Color(0xFFE0533D))

    Column(Modifier.fillMaxSize().background(Paper).padding(horizontal = 56.dp)) {
        // Masthead
        Row(Modifier.fillMaxWidth().padding(top = 30.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                greetingFor(now).substringAfter("Good ").replaceFirstChar { it.uppercase() } + " Edition",
                style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Black, fontSize = 34.sp, color = Ink),
            )
            Spacer(Modifier.weight(1f))
            Text(
                DateFormat.format("EEEE, MMMM d", Date(now)).toString() +
                    if (settings.showClock) "  ·  " + DateFormat.getTimeFormat(context).format(Date(now)) else "",
                style = TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 17.sp, color = InkSoft),
            )
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Ink))
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(1.dp).background(Ink))

        Row(Modifier.fillMaxSize().padding(top = 22.dp)) {
            // Lead story + lists
            LazyColumn(Modifier.weight(0.6f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 40.dp, end = 32.dp)) {
                if (lead != null) {
                    item {
                        Text(
                            (if (lead.positionMs > 0) "Continue watching" else "Tonight").uppercase(),
                            style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.6.sp, color = accent),
                        )
                        Text(
                            lead.title,
                            style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 52.sp, lineHeight = 54.sp, color = Ink),
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            lead.meta,
                            style = TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 18.sp, color = InkSoft),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        lead.overview?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                it, style = TextStyle(fontFamily = Serif, fontSize = 18.sp, lineHeight = 27.sp, color = Ink.copy(alpha = 0.9f)),
                                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).widthIn(max = 640.dp),
                            )
                        }
                        Row(Modifier.padding(top = 18.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            InkButton(if (lead.positionMs > 0) "Resume ▸" else "Play ▸", filled = true) { actions.openMedia(lead, true) }
                            InkButton("Details", filled = false) { actions.openMedia(lead, false) }
                        }
                    }
                }
                if (upNext.isNotEmpty()) {
                    item { ColumnHeading("Up next") }
                    itemsIndexed(upNext, key = { _, m -> "n" + m.id }) { i, m ->
                        InkRow(
                            number = "%02d".format(i + 1), title = m.title, detail = m.subtitle.orEmpty(),
                            trailing = m.progress?.let { "${(it * 100).toInt()}%" } ?: "",
                            onClick = { actions.openMedia(m, true) }, onLongClick = { actions.showMediaMenu(m) },
                        )
                    }
                }
                if (fresh.isNotEmpty()) {
                    item { ColumnHeading("New in the library") }
                    itemsIndexed(fresh, key = { _, m -> "r" + m.id }) { i, m ->
                        InkRow(
                            number = "%02d".format(i + 1), title = m.title, detail = m.subtitle.orEmpty(), trailing = "",
                            onClick = { actions.openMedia(m, false) }, onLongClick = { actions.showMediaMenu(m) },
                        )
                    }
                }
            }
            Box(Modifier.fillMaxHeight().width(1.dp).background(Rule))
            // Apps + home, as a table of contents
            LazyColumn(Modifier.weight(0.4f).fillMaxHeight(), contentPadding = PaddingValues(start = 32.dp, bottom = 40.dp)) {
                item { ColumnHeading("Apps", top = 0.dp) }
                itemsIndexed(favorites, key = { _, a -> a.packageName }) { i, app ->
                    val moving = app.packageName == movingPackage
                    AppLine(
                        app, repo, moving,
                        onClick = { if (!moving) actions.launchApp(app) },
                        onLongClick = { if (!moving) actions.showAppMenu(app) },
                        modifier = Modifier.maybeFocus(firstFocus, i == 0).moveKeys(moving, app.packageName, actions, onMovingDone),
                    )
                }
                item {
                    InkRow(null, "All apps", "", "›", { actions.openAllApps(false) }, null,
                        modifier = Modifier.maybeFocus(firstFocus, favorites.isEmpty()))
                }
                if (entities.isNotEmpty()) {
                    item { ColumnHeading("At home") }
                    itemsIndexed(entities, key = { _, e -> e.entityId }) { _, e ->
                        InkRow(null, e.name, "", e.displayState, { actions.tapEntity(e) }, null,
                            trailingColor = if (e.isOn && e.isActionable) accent else null)
                    }
                }
                item { ColumnHeading("") }
                item { InkRow(null, "Settings", "", "›", actions::openSettings, null) }
            }
        }
    }

    FocusOnStart(firstFocus, data.appsLoaded)
    LaunchedEffect(resetEvents) { resetEvents.collect { runCatching { firstFocus.requestFocus() } } }
}

@Composable
private fun ColumnHeading(text: String, top: Dp = 18.dp) {
    if (text.isEmpty()) { Spacer(Modifier.height(top)); return }
    Column(Modifier.padding(top = top, bottom = 6.dp)) {
        Text(text, style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ink))
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(1.dp).background(Rule))
    }
}

@Composable
private fun inkColors() = ClickableSurfaceDefaults.colors(
    containerColor = Color.Transparent, contentColor = Ink,
    focusedContainerColor = Ink, focusedContentColor = Paper,
)

@Composable
private fun InkButton(text: String, filled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (filled) Ink.copy(alpha = 0.14f) else Color.Transparent,
            contentColor = Ink, focusedContainerColor = Ink, focusedContentColor = Paper,
        ),
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, InkSoft), shape = RoundedCornerShape(4.dp)),
        ),
    ) {
        Text(text, style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
    }
}

@Composable
private fun InkRow(
    number: String?,
    title: String,
    detail: String,
    trailing: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailingColor: Color? = null,
) {
    Surface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = inkColors(),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (number != null) {
                Text(number, style = TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 16.sp),
                    modifier = Modifier.width(36.dp).alpha(0.6f))
            }
            Text(title, style = TextStyle(fontFamily = Serif, fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            if (detail.isNotBlank()) {
                Text("  —  $detail", style = TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 16.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).alpha(0.7f))
            }
            Spacer(Modifier.weight(0.001f))
            if (trailing.isNotBlank()) {
                Text(trailing, style = TextStyle(fontFamily = Serif, fontSize = 16.sp, color = trailingColor ?: Color.Unspecified),
                    modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

@Composable
private fun AppLine(app: AppInfo, repo: AppRepository, moving: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier) {
    val art = rememberAppArt(repo, app)
    Surface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = inkColors(),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            val bmp = art?.icon ?: art?.banner
            Box(Modifier.size(width = 44.dp, height = 26.dp).clip(RoundedCornerShape(4.dp)).background(art?.tint ?: Rule)) {
                if (bmp != null) Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Text(
                if (moving) "${app.label}   ◀ ▶" else app.label,
                style = TextStyle(fontFamily = Serif, fontSize = 21.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 14.dp),
            )
        }
    }
}

// ================================================================ Guide

private val GuideBg = Color(0xFF0B1424)
private val GuideCell = Color(0xFF172742)
private val GuideChannel = Color(0xFF101C31)
private val GuideLine = Color(0xFF233656)
private const val MinuteDp = 5f

private sealed interface GuidePreview {
    data class App(val app: AppInfo) : GuidePreview
    data class Media(val item: MediaItem, val channel: String) : GuidePreview
    data class Entity(val entity: HaEntity) : GuidePreview
    data class Shortcut(val title: String, val text: String) : GuidePreview
}

/**
 * A cable-guide grid. Each row is a "channel"; a show's block is as wide as the time you have
 * left to watch. A preview pane at the top describes whatever is highlighted.
 */
@Composable
internal fun GuideHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val favorites = rememberFavorites(settings, data)
    val others = data.apps.filter { it.packageName !in settings.favorites && it.packageName !in settings.hidden }
    val entities = settings.homeAssistant.entities.mapNotNull { data.haStates[it] }
    var preview by remember { mutableStateOf<GuidePreview?>(null) }
    val firstFocus = remember { FocusRequester() }
    val highlight = accentOr(LocalAccent.current, Color(0xFFF5C542))
    val context = LocalContext.current
    val now = rememberNow()

    Column(Modifier.fillMaxSize().background(GuideBg)) {
        // Preview pane
        Row(Modifier.fillMaxWidth().height(200.dp).padding(start = 40.dp, end = 40.dp, top = 26.dp, bottom = 14.dp)) {
            Box(
                Modifier.fillMaxHeight().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(GuideCell),
                contentAlignment = Alignment.Center,
            ) {
                when (val p = preview) {
                    is GuidePreview.Media -> AsyncImage(p.item.cardImage, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    is GuidePreview.App -> {
                        val art = rememberAppArt(repo, p.app)
                        Box(Modifier.fillMaxSize().background(art?.tint ?: GuideCell), contentAlignment = Alignment.Center) {
                            art?.banner?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                ?: art?.icon?.let { Image(it, null, modifier = Modifier.size(56.dp)) }
                        }
                    }
                    is GuidePreview.Entity -> Icon(haIcon(p.entity), null, tint = Color.White, modifier = Modifier.size(48.dp))
                    else -> Icon(Icons.Default.Apps, null, tint = Color.White, modifier = Modifier.size(48.dp))
                }
            }
            Column(Modifier.weight(1f).padding(start = 24.dp)) {
                val (kicker, title, line, body) = when (val p = preview) {
                    is GuidePreview.Media -> listOf(p.channel, p.item.title, p.item.meta, p.item.overview.orEmpty())
                    is GuidePreview.App -> listOf("App", p.app.label, "Press OK to open · hold for options", "")
                    is GuidePreview.Entity -> listOf("Home", p.entity.name, p.entity.displayState,
                        if (p.entity.isActionable) "Press OK to switch" else "")
                    is GuidePreview.Shortcut -> listOf("Shortcut", p.title, p.text, "")
                    null -> listOf("", "", "", "")
                }
                Text(kicker.uppercase(), style = MaterialTheme.typography.labelSmall, color = highlight)
                Text(title, style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp), color = TextPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Text(line, style = MaterialTheme.typography.titleMedium, color = TextSecondary, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp).widthIn(max = 620.dp))
            }
            if (settings.showClock) {
                Text(DateFormat.getTimeFormat(context).format(Date(now)), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }
        }

        // Time ruler
        Row(Modifier.fillMaxWidth().background(GuideChannel).padding(vertical = 6.dp)) {
            Text("Channel", style = MaterialTheme.typography.labelMedium, color = TextTertiary,
                modifier = Modifier.width(170.dp).padding(start = 40.dp))
            listOf("Now", "+30 min", "+1 hr", "+1 hr 30", "+2 hr").forEach {
                Text(it, style = MaterialTheme.typography.labelMedium, color = TextTertiary,
                    modifier = Modifier.width((30 * MinuteDp).dp).padding(start = 8.dp))
            }
        }

        val rows = buildList<Pair<String, List<@Composable (Modifier) -> Unit>>> {
            add("Apps" to favorites.mapIndexed { i, app ->
                @Composable { m: Modifier ->
                    val moving = app.packageName == movingPackage
                    GuideBlock(app.label, "App", 150.dp, highlight,
                        onClick = { if (!moving) actions.launchApp(app) }, onLongClick = { if (!moving) actions.showAppMenu(app) },
                        onFocused = { preview = GuidePreview.App(app) },
                        modifier = m.maybeFocus(firstFocus, i == 0).moveKeys(moving, app.packageName, actions, onMovingDone),
                        leading = { AppDot(app, repo) })
                }
            } + listOf(
                @Composable { m: Modifier ->
                    GuideBlock("All apps", "Everything installed", 150.dp, highlight, { actions.openAllApps(false) }, null,
                        { preview = GuidePreview.Shortcut("All apps", "Every app on this TV") }, m)
                },
                @Composable { m: Modifier ->
                    GuideBlock("Settings", "Layout & accounts", 150.dp, highlight, actions::openSettings, null,
                        { preview = GuidePreview.Shortcut("Settings", "Layout, Jellyfin, Home Assistant") }, m)
                },
            ))
            fun mediaChannel(name: String, items: List<MediaItem>, play: Boolean) {
                if (items.isEmpty()) return
                add(name to items.map { item ->
                    @Composable { m: Modifier ->
                        GuideBlock(item.title, item.subtitle.orEmpty(), blockWidth(item), highlight,
                            { actions.openMedia(item, play) }, { actions.showMediaMenu(item) },
                            { preview = GuidePreview.Media(item, name) }, m, progress = item.progress)
                    }
                })
            }
            mediaChannel("Continue", data.continueWatching, true)
            mediaChannel("Next up", data.nextUp, true)
            mediaChannel("New", data.recentlyAdded, false)
            if (entities.isNotEmpty()) add("Home" to entities.map { e ->
                @Composable { m: Modifier ->
                    GuideBlock(e.name, e.displayState, 150.dp, highlight, { actions.tapEntity(e) }, null,
                        { preview = GuidePreview.Entity(e) }, m, lit = e.isOn && e.isActionable)
                }
            })
            if (others.isNotEmpty()) add("More apps" to others.map { app ->
                @Composable { m: Modifier ->
                    GuideBlock(app.label, "App", 150.dp, highlight, { actions.launchApp(app) }, { actions.showAppMenu(app) },
                        { preview = GuidePreview.App(app) }, m, leading = { AppDot(app, repo) })
                }
            })
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
            itemsIndexed(rows, key = { _, r -> r.first }) { i, (name, blocks) ->
                Row(Modifier.fillMaxWidth().height(70.dp)) {
                    Column(
                        Modifier.width(170.dp).fillMaxHeight().background(GuideChannel).padding(start = 40.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("%02d".format(i + 1), style = MaterialTheme.typography.labelMedium, color = TextTertiary)
                        Text(name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
                    }
                    LazyRow(
                        Modifier.fillMaxHeight(),
                        contentPadding = PaddingValues(start = 6.dp, end = 40.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(blocks.size) { b -> blocks[b](Modifier) }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(GuideLine))
            }
        }
    }

    FocusOnStart(firstFocus, data.appsLoaded)
    LaunchedEffect(resetEvents) { resetEvents.collect { runCatching { firstFocus.requestFocus() } } }
}

/** Remaining watch time, drawn to scale (5dp per minute), within sensible limits. */
private fun blockWidth(item: MediaItem): Dp {
    val minutes = Regex("(?:(\\d+)h )?(\\d+)m").find(item.meta)?.let { m ->
        (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
    } ?: 45
    val left = (minutes * (1f - (item.progress ?: 0f))).coerceIn(30f, 110f)
    return (left * MinuteDp).dp
}

@Composable
private fun AppDot(app: AppInfo, repo: AppRepository) {
    val art = rememberAppArt(repo, app)
    Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(art?.tint ?: GuideLine)) {
        (art?.icon ?: art?.banner)?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun GuideBlock(
    title: String,
    sub: String,
    width: Dp,
    highlight: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onFocused: () -> Unit,
    modifier: Modifier,
    progress: Float? = null,
    lit: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.width(width).height(58.dp).onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (lit) highlight.copy(alpha = 0.22f) else GuideCell, contentColor = TextPrimary,
            focusedContainerColor = highlight, focusedContentColor = Color.Black,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) { leading(); Spacer(Modifier.width(10.dp)) }
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (sub.isNotBlank()) {
                        Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.alpha(0.7f), textAlign = TextAlign.Start)
                    }
                }
            }
            if (progress != null) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(highlight.copy(alpha = 0.9f)))
            }
        }
    }
}
