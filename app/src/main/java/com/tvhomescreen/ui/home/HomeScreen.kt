package com.tvhomescreen.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.luminance
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.common.FadingBackground
import com.tvhomescreen.HomeData
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.AppRepository
import com.tvhomescreen.data.LabelMode
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.LayoutStyle
import com.tvhomescreen.data.SectionType
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.theme.Background
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.brush
import com.tvhomescreen.weather.Weather
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date

internal val EdgePadding = 48.dp
internal val TileGap = 22.dp
internal val MediaCardWidth = 248.dp

/** Everything the home screen can ask its host to do. */
interface HomeActions {
    fun launchApp(app: AppInfo)
    fun showAppMenu(app: AppInfo)
    fun openMedia(item: MediaItem, play: Boolean)
    fun showMediaMenu(item: MediaItem)
    fun activateEntity(entity: HaEntity)
    fun moveFavorite(pkg: String, delta: Int)
    fun openSettings()
    fun openAllApps(pickFavorites: Boolean)
    /** Brightness, temperature or mode for a light or thermostat. */
    fun controlEntity(entity: HaEntity) {}
    /** May this profile arrange the smart-home tiles? They are shared, so only the admin does. */
    val canArrangeEntities: Boolean get() = false
    fun showEntityMenu(entity: HaEntity) {}
    fun moveEntity(entityId: String, delta: Int) {}
    fun openForecast() {}
    /** The current profile, shown in the top bar when there is more than one. */
    val profileAvatar: Avatar? get() = null
    fun openProfiles() {}
    val updateAvailable: Boolean get() = false
}

/** OK on a tile: thermostats open their controls, everything else toggles. */
internal fun HomeActions.tapEntity(e: HaEntity) {
    when {
        e.domain == "climate" -> controlEntity(e)
        e.isActionable -> activateEntity(e)
    }
}

/** Holding OK offers moving and removing the tile; a profile that can't do that goes straight to its controls. */
internal fun HomeActions.holdEntity(e: HaEntity) {
    if (canArrangeEntities) showEntityMenu(e) else if (e.hasControls) controlEntity(e)
}

internal sealed interface HomeRow {
    val key: String
    data class Favorites(val apps: List<AppInfo>) : HomeRow { override val key = "favorites" }
    data class Media(val type: SectionType, val items: List<MediaItem>, val play: Boolean) : HomeRow { override val key = type.name }
    data class Message(val type: SectionType, val text: String) : HomeRow { override val key = "msg-" + type.name }
    data class Home(val entities: List<HaEntity>) : HomeRow { override val key = "ha" }
    data class AppGrid(val index: Int, val apps: List<AppInfo>, val showTitle: Boolean) : HomeRow { override val key = "grid-$index" }
}

@Composable
fun HomeScreen(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    HomeWithDrawer(actions) {
        when (settings.layout) {
            LayoutStyle.SPOTLIGHT -> SpotlightHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
            LayoutStyle.EDITORIAL -> EditorialHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
            else -> ShelfHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        }
    }
}

/** The window the rows turn through, taller than any row, and the space left under it. */
private val RowWindow = 320.dp
private val RowBottomGap = 22.dp

/** Never scrolls by itself to show what is highlighted; the layout decides. */
@OptIn(ExperimentalFoundationApi::class)
private val StayPut = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    var focusedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var focusedMediaSection by remember { mutableStateOf<SectionType?>(null) }
    // By key, not position: rows that load later can land above the one you are on.
    var focusedKey by remember { mutableStateOf<String?>(null) }

    val appsByPkg = remember(data.apps) { data.apps.associateBy { it.packageName } }
    val favorites = remember(settings.favorites, appsByPkg) { settings.favorites.mapNotNull { appsByPkg[it] } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gridColumns = ((maxWidth - EdgePadding * 2 + TileGap) / (settings.tileSize.widthDp.dp + TileGap)).toInt().coerceAtLeast(3)

        val rows = remember(settings, data, favorites, gridColumns) {
            buildRows(settings, data, favorites, gridColumns)
        }
        val focusedRow = rows.indexOfFirst { it.key == focusedKey }.coerceAtLeast(0)

        // Featured shelf rotation when nothing from Jellyfin is highlighted.
        var featuredIndex by remember { mutableIntStateOf(0) }
        // The featured item while its buttons are highlighted: it stays put until you leave them.
        var heldFeature by remember { mutableStateOf<MediaItem?>(null) }
        LaunchedEffect(data.featured, focusedMedia == null, heldFeature == null) {
            while (focusedMedia == null && heldFeature == null && data.featured.size > 1) {
                delay(9_000)
                featuredIndex = (featuredIndex + 1) % data.featured.size
            }
        }
        val featuredItem = heldFeature ?: data.featured.getOrNull(featuredIndex % data.featured.size.coerceAtLeast(1))
        val heroItem = focusedMedia ?: featuredItem
        val heroLabel = if (focusedMedia != null) focusedMediaSection?.title else if (heroItem != null) "Featured" else null

        // Avoid flashing artwork while scrolling quickly through a row.
        var backdrop by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(heroItem?.backdrop) {
            delay(220)
            backdrop = heroItem?.backdrop
        }

        HomeBackground(settings, backdrop, data.weather)

        val atTop = focusedRow == 0
        val heroFocus = remember { FocusRequester() }
        val returnFocus = remember { FocusRequester() }
        // A highlighted card is opened by pressing OK on it, so only a featured item needs buttons.
        val playable = featuredItem?.takeIf { atTop && focusedMedia == null }

        Box(Modifier.fillMaxSize()) {
            // The title and its buttons at the top, the row at the bottom, and the picture in between.
            Column(Modifier.align(Alignment.TopStart).padding(top = 30.dp)) {
                Hero(item = heroItem, label = heroLabel, expanded = true)
                if (playable != null) {
                    HeroButtons(
                        item = playable,
                        actions = actions,
                        firstFocus = heroFocus,
                        modifier = Modifier
                            .padding(start = EdgePadding, top = 14.dp)
                            .onPreviewKeyEvent { e ->
                                // Back down to the app you came from.
                                if (e.type != KeyEventType.KeyDown || e.key != Key.DirectionDown) return@onPreviewKeyEvent false
                                runCatching { returnFocus.requestFocus() }.isSuccess || runCatching { firstFocus.requestFocus() }.isSuccess
                            }
                            .onFocusChanged { heldFeature = if (it.hasFocus) heldFeature ?: playable else null },
                    )
                }
            }
            TopBar(
                showClock = settings.showClock,
                modifier = Modifier.align(Alignment.TopEnd),
                weather = data.weather?.takeIf { settings.weather.show },
                actions = actions,
            )

            // One row at a time: every row is a page as tall as this window, resting on its bottom edge, and
            // the list turns to the highlighted row below. Android TV would also nudge the list on every step
            // along a row, which pulled its neighbours into view.
            val rowScrolling = LocalBringIntoViewSpec.current
            CompositionLocalProvider(LocalBringIntoViewSpec provides StayPut) { LazyColumn(
                state = listState,
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = RowBottomGap).fillMaxWidth().height(RowWindow).onPreviewKeyEvent { e ->
                    // Up from the top row goes to the featured item, wherever along the row you are.
                    val up = e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp
                    if (!up || playable == null || movingPackage != null) return@onPreviewKeyEvent false
                    runCatching { heroFocus.requestFocus() }.isSuccess
                },
            ) {
                itemsIndexed(rows, key = { _, r -> r.key }) { index, row ->
                    val onRowFocused: (MediaItem?, SectionType?) -> Unit = { media, section ->
                        focusedKey = row.key
                        focusedMedia = media
                        focusedMediaSection = section
                    }
                    val requester = if (index == 0) firstFocus else null
                    val shown by animateFloatAsState(if (index == focusedRow) 1f else 0f, tween(260), label = "row")
                    Box(Modifier.fillMaxWidth().height(RowWindow).graphicsLayer { alpha = shown }, contentAlignment = Alignment.BottomStart) { CompositionLocalProvider(LocalBringIntoViewSpec provides rowScrolling) { when (row) {
                        is HomeRow.Favorites -> FavoritesRow(
                            apps = row.apps,
                            settings = settings,
                            repo = repo,
                            movingPackage = movingPackage,
                            firstFocus = requester,
                            returnFocus = returnFocus.takeIf { index == 0 },
                            actions = actions,
                            onMovingDone = onMovingDone,
                            onFocused = { onRowFocused(null, null) },
                        )
                        is HomeRow.Media -> MediaRow(
                            row = row,
                            firstFocus = requester,
                            actions = actions,
                            onFocused = { onRowFocused(it, row.type) },
                        )
                        is HomeRow.Message -> MessageRow(
                            row = row,
                            firstFocus = requester,
                            onClick = actions::openSettings,
                            onFocused = { onRowFocused(null, null) },
                        )
                        is HomeRow.Home -> HomeAssistantRow(
                            entities = row.entities,
                            firstFocus = requester,
                            movingId = movingPackage,
                            onMovingDone = onMovingDone,
                            actions = actions,
                            onFocused = { onRowFocused(null, null) },
                        )
                        is HomeRow.AppGrid -> AppGridRow(
                            row = row,
                            settings = settings,
                            repo = repo,
                            firstFocus = requester,
                            actions = actions,
                            onFocused = { onRowFocused(null, null) },
                        )
                    } } }
                }
            } }
        }

        fun resetToTop() {
            focusedMedia = null
            focusedKey = null
            scope.launch {
                runCatching { listState.scrollToItem(0) }
                runCatching { firstFocus.requestFocus() }
            }
        }

        LaunchedEffect(rows.isNotEmpty()) {
            if (rows.isNotEmpty()) {
                delay(50)
                runCatching { firstFocus.requestFocus() }
            }
        }
        LaunchedEffect(resetEvents) { resetEvents.collect { resetToTop() } }

        LaunchedEffect(focusedRow) {
            runCatching { listState.animateScrollToItem(focusedRow) }
        }
        // The row you were on is gone (its last item was watched, or it was turned off): start from the top.
        LaunchedEffect(rows) {
            if (focusedKey != null && rows.none { it.key == focusedKey }) resetToTop()
        }
    }
}

internal fun buildRows(
    settings: LauncherSettings,
    data: HomeData,
    favorites: List<AppInfo>,
    gridColumns: Int,
    include: (SectionType) -> Boolean = { true },
): List<HomeRow> {
    val rows = mutableListOf<HomeRow>()
    val jfSignedIn = settings.jellyfin.isSignedIn
    for (section in settings.orderedSections.filter { it.enabled && include(it.type) }) {
        when (section.type) {
            SectionType.FAVORITES -> rows += HomeRow.Favorites(favorites)
            SectionType.CONTINUE_WATCHING -> {
                if (data.continueWatching.isNotEmpty()) rows += HomeRow.Media(section.type, data.continueWatching, play = true)
                else if (jfSignedIn && data.jellyfinError != null) rows += HomeRow.Message(section.type, "Jellyfin: ${data.jellyfinError}")
            }
            SectionType.NEXT_UP -> if (data.nextUp.isNotEmpty()) rows += HomeRow.Media(section.type, data.nextUp, play = true)
            SectionType.RECENTLY_ADDED -> if (data.recentlyAdded.isNotEmpty()) rows += HomeRow.Media(section.type, data.recentlyAdded, play = false)
            SectionType.HOME_ASSISTANT -> {
                val ha = settings.homeAssistant
                if (ha.isConfigured) {
                    val entities = ha.entities.mapNotNull { data.haStates[it] }
                    when {
                        data.haError != null && entities.isEmpty() -> rows += HomeRow.Message(section.type, data.haError)
                        ha.entities.isEmpty() -> rows += HomeRow.Message(section.type, "Pick devices to show in Settings → Home Assistant.")
                        entities.isNotEmpty() -> rows += HomeRow.Home(entities)
                    }
                }
            }
            SectionType.ALL_APPS -> {
                val rest = data.apps.filter { it.packageName !in settings.favorites && it.packageName !in settings.hidden }
                rest.chunked(gridColumns).forEachIndexed { i, chunk -> rows += HomeRow.AppGrid(i, chunk, showTitle = true) }
            }
        }
    }
    return rows
}

@Composable
internal fun HomeBackground(settings: LauncherSettings, backdrop: String?, weather: Weather? = null) {
    val sky = weather?.takeIf { settings.weather.background }
    Box(Modifier.fillMaxSize()) {
        FadingBackground(sky?.skyBrush() ?: settings.wallpaper.brush(), Modifier.matchParentSize())
        if (settings.mediaBackdrops) {
            Crossfade(targetState = backdrop, animationSpec = tween(700), label = "backdrop") { url ->
                if (url != null) {
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            when (settings.layout) {
                LayoutStyle.SHELF -> {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.3f),
                                0.45f to Color.Black.copy(alpha = 0.22f),
                                0.8f to Background.copy(alpha = 0.86f),
                                1f to Background,
                            )
                        )
                    )
                }
                else -> {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.10f),
                                0.45f to Color.Black.copy(alpha = 0.30f),
                                1f to Color.Black.copy(alpha = 0.92f),
                            )
                        )
                    )
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.75f),
                        0.55f to Color.Transparent,
                    )
                )
            )
        }
        if (sky != null) WeatherEffects(sky)
    }
}

@Composable
internal fun Hero(item: MediaItem?, label: String?, expanded: Boolean, modifier: Modifier = Modifier) {
    Crossfade(targetState = item, animationSpec = tween(400), label = "hero", modifier = modifier) { current ->
        Column(
            Modifier
                .padding(horizontal = EdgePadding)
                .widthIn(max = 560.dp),
        ) {
            if (current == null) {
                Greeting()
                return@Column
            }
            if (label != null) {
                Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
            }
            var logoFailed by remember(current.id) { mutableStateOf(false) }
            if (current.logo != null && !logoFailed) {
                AsyncImage(
                    model = current.logo,
                    contentDescription = current.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.height(if (expanded) 84.dp else 52.dp).widthIn(max = 380.dp),
                )
            } else {
                Text(
                    current.title,
                    style = if (expanded) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (current.meta.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(current.meta, style = MaterialTheme.typography.labelLarge, color = TextSecondary, maxLines = 1)
            }
            AnimatedVisibility(visible = expanded && !current.overview.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
                Text(
                    current.overview.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

/**
 * Opens the featured movie or show. A movie can start right away; a show opens its page, where you
 * pick the episode. Hold OK for the same menu as on the cards.
 */
@Composable
private fun HeroButtons(item: MediaItem, actions: HomeActions, firstFocus: FocusRequester, modifier: Modifier = Modifier) {
    val show = item.type == "Series"
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HeroButton(
            when { show -> "Open show"; item.positionMs > 0 -> "Resume"; else -> "Play" },
            if (show) Icons.Default.Tv else Icons.Default.PlayArrow,
            onClick = { actions.openMedia(item, play = !show) },
            onLongClick = { actions.showMediaMenu(item) },
            modifier = Modifier.focusRequester(firstFocus),
        )
        if (!show) {
            HeroButton("Details", Icons.Default.Info, { actions.openMedia(item, play = false) }, { actions.showMediaMenu(item) })
        }
    }
}

@Composable
private fun HeroButton(label: String, icon: ImageVector, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.16f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.fillMaxHeight().padding(start = 14.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
internal fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000 - value % 60_000 + 50)
        }
    }
    return now
}

internal fun greetingFor(now: Long): String {
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good night"
    }
}

@Composable
internal fun Greeting() {
    val now = rememberNow()
    Text(greetingFor(now), style = MaterialTheme.typography.displaySmall, color = TextPrimary)
    Text(
        DateFormat.format("EEEE, MMMM d", Date(now)).toString(),
        style = MaterialTheme.typography.titleMedium,
        color = TextSecondary,
        modifier = Modifier.padding(top = 6.dp),
    )
}

/** The weather and clock, top right. Everything else lives in the side drawer (Drawer.kt). */
@Composable
internal fun TopBar(
    showClock: Boolean,
    modifier: Modifier = Modifier,
    weather: Weather? = null,
    actions: HomeActions? = null,
) {
    val context = LocalContext.current
    val now = rememberNow()
    Row(
        modifier.padding(top = 24.dp, end = EdgePadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showClock || weather != null) {
            // Weather and time sit on their own, split by a thin divider. With weather showing they can
            // be selected to open the forecast, and only then a white pill appears around them.
            Surface(
                onClick = { actions?.openForecast() },
                enabled = weather != null && actions != null,
                modifier = Modifier.height(BarHeight),
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    contentColor = Color.White,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                    disabledContainerColor = Color.Transparent,
                    disabledContentColor = Color.White,
                ),
            ) {
                Row(Modifier.fillMaxHeight().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (weather != null) WeatherChip(weather)
                    if (weather != null && showClock) {
                        Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(18.dp).background(LocalContentColor.current.copy(alpha = 0.4f)))
                    }
                    if (showClock) {
                        Text(DateFormat.getTimeFormat(context).format(Date(now)), style = barText())
                    }
                }
            }
        }
    }
}

private val BarHeight = 44.dp
internal val BarText = androidx.compose.ui.text.TextStyle(
    fontSize = 18.sp,
    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
)
private val BarTextOnImage = BarText.copy(
    shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(0f, 1f), 10f),
)

/** The weather and clock text. White text straight on the background gets a soft shadow so it reads on any picture. */
@Composable
internal fun barText() = if (LocalContentColor.current.luminance() > 0.5f) BarTextOnImage else BarText

@Composable
internal fun RowTitle(title: String, message: String? = null) {
    Column(Modifier.padding(start = EdgePadding, end = EdgePadding, top = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextSecondary)
        if (message != null) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = TextSecondary.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
        }
    }
}

internal fun Modifier.maybeFocus(requester: FocusRequester?, apply: Boolean): Modifier =
    if (requester != null && apply) this.focusRequester(requester) else this

@Composable
internal fun FavoritesRow(
    apps: List<AppInfo>,
    settings: LauncherSettings,
    repo: AppRepository,
    movingPackage: String?,
    firstFocus: FocusRequester?,
    actions: HomeActions,
    onMovingDone: () -> Unit,
    onFocused: () -> Unit,
    width: Dp = settings.tileSize.widthDp.dp,
    labels: LabelMode = settings.labels,
    horizontalPadding: Dp = EdgePadding,
    verticalPadding: Dp = 14.dp,
    returnFocus: FocusRequester? = null,
) {
    var last by rememberSaveable { mutableIntStateOf(0) }
    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        itemsIndexed(apps, key = { _, a -> a.packageName }) { index, app ->
            val moving = app.packageName == movingPackage
            AppTile(
                app = app,
                repo = repo,
                width = width,
                labels = labels,
                moving = moving,
                onClick = { if (!moving) actions.launchApp(app) },
                onLongClick = { if (!moving) actions.showAppMenu(app) },
                onFocused = { last = index; onFocused() },
                modifier = Modifier
                    .animateItem()
                    .maybeFocus(firstFocus, index == 0)
                    .maybeFocus(returnFocus, index == last)
                    .moveKeys(moving, app.packageName, actions, onMovingDone),
            )
        }
        item(key = "add") {
            AddTile(
                width = width,
                onClick = { actions.openAllApps(true) },
                onFocused = { last = apps.size; onFocused() },
                modifier = Modifier.maybeFocus(firstFocus, apps.isEmpty()).maybeFocus(returnFocus, last >= apps.size),
            )
        }
    }
    // Keep the tile being moved on screen.
    LaunchedEffect(movingPackage, apps) {
        val idx = apps.indexOfFirst { it.packageName == movingPackage }
        if (idx >= 0) {
            val visible = rowState.layoutInfo.visibleItemsInfo.map { it.index }
            if (idx !in visible.drop(1).dropLast(1)) rowState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }
}

@Composable
internal fun MediaRow(
    row: HomeRow.Media,
    firstFocus: FocusRequester?,
    actions: HomeActions,
    cardWidth: Dp = MediaCardWidth,
    onFocused: (MediaItem) -> Unit,
) {
    Column {
        RowTitle(row.type.title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = EdgePadding, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            itemsIndexed(row.items, key = { _, m -> m.id }) { index, item ->
                MediaCard(
                    item = item,
                    width = cardWidth,
                    onClick = { actions.openMedia(item, row.play) },
                    onLongClick = { actions.showMediaMenu(item) },
                    onFocused = { onFocused(item) },
                    modifier = Modifier.maybeFocus(firstFocus, index == 0),
                )
            }
        }
    }
}

/** A row with something to say instead of tiles. It can be highlighted, or you could never move to it. */
@Composable
private fun MessageRow(row: HomeRow.Message, firstFocus: FocusRequester?, onClick: () -> Unit, onFocused: () -> Unit) {
    Column {
        RowTitle(row.type.title)
        Surface(
            onClick = onClick,
            modifier = Modifier
                .padding(horizontal = EdgePadding, vertical = 14.dp)
                .widthIn(max = 560.dp)
                .maybeFocus(firstFocus, true)
                .onFocusChanged { if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(18.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.10f), contentColor = TextPrimary,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            ),
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text(row.text, style = MaterialTheme.typography.bodyMedium)
                Text("Open Settings", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
internal fun HomeAssistantRow(
    entities: List<HaEntity>,
    firstFocus: FocusRequester?,
    actions: HomeActions,
    movingId: String? = null,
    onMovingDone: () -> Unit = {},
    onFocused: () -> Unit,
) {
    val rowState = rememberLazyListState()
    // Keep the tile being moved on screen.
    LaunchedEffect(movingId, entities.map { it.entityId }) {
        val idx = entities.indexOfFirst { it.entityId == movingId }
        if (idx >= 0) {
            val visible = rowState.layoutInfo.visibleItemsInfo.map { it.index }
            if (idx !in visible.drop(1).dropLast(1)) rowState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }
    Column {
        RowTitle(SectionType.HOME_ASSISTANT.title)
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = EdgePadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(entities, key = { _, e -> e.entityId }) { index, entity ->
                val moving = entity.entityId == movingId
                HaTile(
                    entity = entity,
                    moving = moving,
                    onClick = { if (!moving) actions.tapEntity(entity) },
                    onLongClick = { if (!moving) actions.holdEntity(entity) },
                    onFocused = onFocused,
                    modifier = Modifier
                        .animateItem()
                        .maybeFocus(firstFocus, index == 0)
                        .moveKeys(moving, { actions.moveEntity(entity.entityId, it) }, onMovingDone),
                )
            }
        }
    }
}

@Composable
internal fun AppGridRow(
    row: HomeRow.AppGrid,
    settings: LauncherSettings,
    repo: AppRepository,
    firstFocus: FocusRequester?,
    actions: HomeActions,
    onFocused: () -> Unit,
) {
    Column {
        if (row.showTitle) RowTitle(SectionType.ALL_APPS.title)
        Row(
            Modifier.padding(horizontal = EdgePadding, vertical = 10.dp).heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            row.apps.forEachIndexed { index, app ->
                AppTile(
                    app = app,
                    repo = repo,
                    width = settings.tileSize.widthDp.dp,
                    labels = settings.labels,
                    onClick = { actions.launchApp(app) },
                    onLongClick = { actions.showAppMenu(app) },
                    onFocused = onFocused,
                    modifier = Modifier.maybeFocus(firstFocus, index == 0),
                )
            }
        }
    }
}


/** While an app is being moved, Left/Right reorder it and OK/Back finish. */
internal fun Modifier.moveKeys(moving: Boolean, pkg: String, actions: HomeActions, onDone: () -> Unit): Modifier =
    moveKeys(moving, { actions.moveFavorite(pkg, it) }, onDone)

internal fun Modifier.moveKeys(moving: Boolean, onMove: (Int) -> Unit, onDone: () -> Unit): Modifier =
    onPreviewKeyEvent { ev ->
        if (!moving) return@onPreviewKeyEvent false
        when (ev.key) {
            Key.DirectionLeft -> if (ev.type == KeyEventType.KeyDown) onMove(-1)
            Key.DirectionRight -> if (ev.type == KeyEventType.KeyDown) onMove(1)
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Escape ->
                if (ev.type == KeyEventType.KeyUp) onDone()
            else -> Unit
        }
        true
    }

/** Renders a list of home rows; shared by the layouts that use a vertical list of rows. */
internal fun LazyListScope.homeRows(
    rows: List<HomeRow>,
    settings: LauncherSettings,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    actions: HomeActions,
    firstFocus: FocusRequester?,
    cardWidth: Dp = MediaCardWidth,
    onRowFocused: (index: Int, media: MediaItem?, section: SectionType?) -> Unit,
) {
    itemsIndexed(rows, key = { _, r -> r.key }) { index, row ->
        val requester = if (index == 0) firstFocus else null
        Box(Modifier.animateItem()) { when (row) {
            is HomeRow.Favorites -> FavoritesRow(
                apps = row.apps, settings = settings, repo = repo, movingPackage = movingPackage,
                firstFocus = requester, actions = actions, onMovingDone = onMovingDone,
                onFocused = { onRowFocused(index, null, null) },
            )
            is HomeRow.Media -> MediaRow(row, requester, actions, cardWidth) { onRowFocused(index, it, row.type) }
            is HomeRow.Message -> RowTitle(row.type.title, row.text)
            is HomeRow.Home -> HomeAssistantRow(row.entities, requester, actions, movingPackage, onMovingDone) { onRowFocused(index, null, null) }
            is HomeRow.AppGrid -> AppGridRow(row, settings, repo, requester, actions) { onRowFocused(index, null, null) }
        } }
    }
}
