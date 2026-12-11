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
                        // All apps and Settings live in the side drawer; All apps only shows here when there are no favourites.
                        count = favorites.size.coerceAtLeast(1), itemWidth = 300.dp, focus = carouselFocus,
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
                            else -> IconTile(
                                Icons.Default.Apps, "All apps", 300.dp, { actions.openAllApps(false) }, mod,
                                unfocusedScale = unfocused, focusedScale = 1f,
                                onFocused = { onFocus(); caption = "All apps" to "Every app on this TV" },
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
                    SpotCategory.HOME -> SpotCarousel(entities.size, 220.dp, carouselFocus, { entities[it].entityId }) { i, mod, unfocused, onFocus ->
                        val e = entities[i]
                        SpotHaCard(
                            e, unfocused,
                            onClick = { actions.tapEntity(e) },
                            onLongClick = { actions.holdEntity(e) },
                            onFocused = { onFocus(); caption = e.name to e.displayState },
                            moving = e.entityId == movingPackage,
                            modifier = mod.moveKeys(e.entityId == movingPackage, { actions.moveEntity(e.entityId, it) }, onMovingDone),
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
private fun SpotHaCard(entity: HaEntity, unfocusedScale: Float, onClick: () -> Unit, onLongClick: () -> Unit, onFocused: () -> Unit, moving: Boolean, modifier: Modifier) {
    val on = entity.isOn && entity.isActionable
    val glow = if (entity.domain == "light") Color(0xFFFFC857) else accentOr(LocalAccent.current, Color(0xFF4C8DFF))
    val shape = RoundedCornerShape(28.dp)
    Surface(
        onClick = onClick, onLongClick = onLongClick,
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
            if (moving) {
                Text("◀ ▶  OK when done", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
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
    itemKey: ((Int) -> Any)? = null,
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
            items(count, key = itemKey) { i ->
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
                        modifier = Modifier.animateItem().maybeFocus(firstFocus, i == 0).moveKeys(moving, app.packageName, actions, onMovingDone),
                    )
                }
                // All apps and Settings live in the side drawer; All apps only shows here when there are no favourites.
                if (favorites.isEmpty()) {
                    item { InkRow(null, "All apps", "", "›", { actions.openAllApps(false) }, null, modifier = Modifier.maybeFocus(firstFocus, true)) }
                }
                if (entities.isNotEmpty()) {
                    item { ColumnHeading("At home") }
                    itemsIndexed(entities, key = { _, e -> e.entityId }) { _, e ->
                        val moving = e.entityId == movingPackage
                        InkRow(null, e.name, "", if (moving) "◀ ▶" else e.displayState, { if (!moving) actions.tapEntity(e) }, { if (!moving) actions.holdEntity(e) },
                            modifier = Modifier.animateItem().moveKeys(moving, { actions.moveEntity(e.entityId, it) }, onMovingDone),
                            trailingColor = if (e.isOn && e.isActionable) accent else null)
                    }
                }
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

