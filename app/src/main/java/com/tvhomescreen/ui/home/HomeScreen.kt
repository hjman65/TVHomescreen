package com.tvhomescreen.ui.home

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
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

/** Holding OK on a dimmable light or thermostat opens its controls. */
internal fun HomeActions.holdEntity(e: HaEntity) {
    if (e.hasControls) controlEntity(e)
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
    when (settings.layout) {
        LayoutStyle.DOCK -> return DockHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        LayoutStyle.SIDEBAR -> return SidebarHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        LayoutStyle.TILES -> return TilesHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        LayoutStyle.SPOTLIGHT -> return SpotlightHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        LayoutStyle.EDITORIAL -> return EditorialHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        LayoutStyle.GUIDE -> return GuideHome(settings, data, repo, movingPackage, onMovingDone, resetEvents, actions)
        else -> Unit
    }
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    var focusedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var focusedMediaSection by remember { mutableStateOf<SectionType?>(null) }
    var focusedRow by remember { mutableIntStateOf(0) }

    val appsByPkg = remember(data.apps) { data.apps.associateBy { it.packageName } }
    val favorites = remember(settings.favorites, appsByPkg) { settings.favorites.mapNotNull { appsByPkg[it] } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenH = maxHeight
        val gridColumns = ((maxWidth - EdgePadding * 2 + TileGap) / (settings.tileSize.widthDp.dp + TileGap)).toInt().coerceAtLeast(3)

        val rows = remember(settings, data, favorites, gridColumns) {
            buildRows(settings, data, favorites, gridColumns)
        }

        // Featured shelf rotation when nothing from Jellyfin is highlighted.
        var featuredIndex by remember { mutableIntStateOf(0) }
        LaunchedEffect(data.featured, focusedMedia == null) {
            while (focusedMedia == null && data.featured.size > 1) {
                delay(9_000)
                featuredIndex = (featuredIndex + 1) % data.featured.size
            }
        }
        val heroItem = focusedMedia ?: data.featured.getOrNull(featuredIndex % data.featured.size.coerceAtLeast(1))
        val heroLabel = if (focusedMedia != null) focusedMediaSection?.title else if (heroItem != null) "Featured" else null

        // Avoid flashing artwork while scrolling quickly through a row.
        var backdrop by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(heroItem?.backdrop) {
            delay(220)
            backdrop = heroItem?.backdrop
        }

        HomeBackground(settings, backdrop, data.weather)

        val atTop = focusedRow == 0
        val heroHeight by animateDpAsState(
            targetValue = when (settings.layout) {
                LayoutStyle.SHELF -> if (atTop) screenH * 0.47f else screenH * 0.24f
                LayoutStyle.MINIMAL -> screenH * 0.36f
                else -> screenH * 0.46f
            },
            animationSpec = tween(350),
            label = "hero",
        )

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(heroHeight)) {
                if (settings.layout == LayoutStyle.MINIMAL) {
                    MinimalHeader(settings.showClock, Modifier.align(Alignment.BottomStart))
                } else {
                    Hero(
                        item = heroItem,
                        label = heroLabel,
                        expanded = settings.layout == LayoutStyle.CINEMATIC || atTop,
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                }
                TopBar(
                    showClock = settings.showClock && settings.layout != LayoutStyle.MINIMAL,
                    onAllApps = { actions.openAllApps(false) },
                    onSettings = actions::openSettings,
                    modifier = Modifier.align(Alignment.TopEnd),
                    weather = data.weather?.takeIf { settings.weather.show },
                    actions = actions,
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 64.dp),
            ) {
                itemsIndexed(rows, key = { _, r -> r.key }) { index, row ->
                    val onRowFocused: (MediaItem?, SectionType?) -> Unit = { media, section ->
                        focusedRow = index
                        focusedMedia = media
                        focusedMediaSection = section
                    }
                    val requester = if (index == 0) firstFocus else null
                    when (row) {
                        is HomeRow.Favorites -> FavoritesRow(
                            apps = row.apps,
                            settings = settings,
                            repo = repo,
                            movingPackage = movingPackage,
                            firstFocus = requester,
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
                        is HomeRow.Message -> RowTitle(row.type.title, row.text)
                        is HomeRow.Home -> HomeAssistantRow(
                            entities = row.entities,
                            firstFocus = requester,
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
                    }
                }
            }
        }

        fun resetToTop() {
            focusedMedia = null
            focusedRow = 0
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

        // Snap the focused row to the top of the list so rows never sit half-hidden under the hero.
        LaunchedEffect(focusedRow) {
            runCatching { listState.animateScrollToItem(focusedRow) }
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
                rest.chunked(gridColumns).forEachIndexed { i, chunk -> rows += HomeRow.AppGrid(i, chunk, showTitle = i == 0) }
            }
        }
    }
    return rows
}

@Composable
internal fun HomeBackground(settings: LauncherSettings, backdrop: String?, weather: Weather? = null) {
    val sky = weather?.takeIf { settings.weather.background }
    Box(Modifier.fillMaxSize().background(sky?.skyBrush() ?: settings.wallpaper.brush())) {
        if (settings.mediaBackdrops && settings.layout != LayoutStyle.MINIMAL && settings.layout != LayoutStyle.TILES) {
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
                                0f to Color.Black.copy(alpha = 0.15f),
                                0.38f to Color.Black.copy(alpha = 0.25f),
                                0.62f to Background.copy(alpha = 0.92f),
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
                .padding(start = EdgePadding, end = EdgePadding, bottom = 20.dp)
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
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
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

@Composable
internal fun MinimalHeader(showClock: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow()
    Column(modifier.padding(start = EdgePadding, bottom = 24.dp)) {
        if (showClock) {
            Text(
                DateFormat.getTimeFormat(context).format(Date(now)),
                style = MaterialTheme.typography.displayMedium.copy(fontSize = MaterialTheme.typography.displayMedium.fontSize * 1.6f),
                color = TextPrimary,
            )
        }
        Text(
            greetingFor(now) + " · " + DateFormat.format("EEEE, MMMM d", Date(now)),
            style = MaterialTheme.typography.titleMedium,
            color = TextSecondary,
        )
    }
}

@Composable
internal fun TopBar(
    showClock: Boolean,
    onAllApps: () -> Unit,
    onSettings: () -> Unit,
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
            // Weather and time share one glass pill, split by a thin divider.
            // With weather showing it can be selected to open the forecast.
            Surface(
                onClick = { actions?.openForecast() },
                enabled = weather != null && actions != null,
                modifier = Modifier.height(BarHeight),
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = GlassFill,
                    contentColor = Color.White,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                    disabledContainerColor = GlassFill,
                    disabledContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, GlassEdge), shape = CircleShape),
                    focusedBorder = androidx.tv.material3.Border.None,
                    disabledBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, GlassEdge), shape = CircleShape),
                ),
            ) {
                Row(Modifier.fillMaxHeight().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (weather != null) WeatherChip(weather)
                    if (weather != null && showClock) {
                        Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(18.dp).background(LocalContentColor.current.copy(alpha = 0.25f)))
                    }
                    if (showClock) {
                        Text(DateFormat.getTimeFormat(context).format(Date(now)), style = BarText)
                    }
                }
            }
        }
        actions?.profileAvatar?.let { avatar -> ProfileButton(avatar) { actions.openProfiles() } }
        BarButton(Icons.Default.Apps, "All apps", onAllApps)
        BarButton(Icons.Default.Settings, if (actions?.updateAvailable == true) "Settings, update available" else "Settings", onSettings, badge = actions?.updateAvailable == true)
    }
}

private val BarHeight = 44.dp
private val GlassFill = Color.Black.copy(alpha = 0.30f)
private val GlassEdge = Color.White.copy(alpha = 0.14f)
internal val BarText = androidx.compose.ui.text.TextStyle(
    fontSize = 18.sp,
    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
)

/** The current profile's picture; selecting it opens "Who's watching?". */
@Composable
internal fun ProfileButton(avatar: Avatar, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(BarHeight),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors = ClickableSurfaceDefaults.colors(containerColor = GlassFill, focusedContainerColor = Color.White),
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, GlassEdge), shape = CircleShape),
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), shape = CircleShape),
        ),
    ) {
        ProfileAvatar(avatar, BarHeight, Modifier.semantics { contentDescription = "Profile: ${avatar.name}. Switch profile" })
    }
}

/** Round glass button that turns solid white when highlighted. */
@Composable
internal fun BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, badge: Boolean = false) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(BarHeight),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassFill,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, GlassEdge), shape = CircleShape),
            focusedBorder = androidx.tv.material3.Border.None,
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp))
            if (badge) {
                // Small dot: an update is waiting in Settings › About.
                Box(Modifier.align(Alignment.TopEnd).offset(x = (-7).dp, y = 7.dp).size(10.dp).clip(CircleShape).background(Color(0xFF4CD964)))
            }
        }
    }
}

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
) {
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
                onFocused = onFocused,
                modifier = Modifier
                    .maybeFocus(firstFocus, index == 0)
                    .moveKeys(moving, app.packageName, actions, onMovingDone),
            )
        }
        item(key = "add") {
            AddTile(
                width = width,
                onClick = { actions.openAllApps(true) },
                onFocused = onFocused,
                modifier = Modifier.maybeFocus(firstFocus, apps.isEmpty()),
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

@Composable
internal fun HomeAssistantRow(entities: List<HaEntity>, firstFocus: FocusRequester?, actions: HomeActions, onFocused: () -> Unit) {
    Column {
        RowTitle(SectionType.HOME_ASSISTANT.title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = EdgePadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(entities, key = { _, e -> e.entityId }) { index, entity ->
                HaTile(
                    entity = entity,
                    onClick = { actions.tapEntity(entity) },
                    onLongClick = { actions.holdEntity(entity) },
                    onFocused = onFocused,
                    modifier = Modifier.maybeFocus(firstFocus, index == 0),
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
    onPreviewKeyEvent { ev ->
        if (!moving) return@onPreviewKeyEvent false
        when (ev.key) {
            Key.DirectionLeft -> if (ev.type == KeyEventType.KeyDown) actions.moveFavorite(pkg, -1)
            Key.DirectionRight -> if (ev.type == KeyEventType.KeyDown) actions.moveFavorite(pkg, 1)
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
        when (row) {
            is HomeRow.Favorites -> FavoritesRow(
                apps = row.apps, settings = settings, repo = repo, movingPackage = movingPackage,
                firstFocus = requester, actions = actions, onMovingDone = onMovingDone,
                onFocused = { onRowFocused(index, null, null) },
            )
            is HomeRow.Media -> MediaRow(row, requester, actions, cardWidth) { onRowFocused(index, it, row.type) }
            is HomeRow.Message -> RowTitle(row.type.title, row.text)
            is HomeRow.Home -> HomeAssistantRow(row.entities, requester, actions) { onRowFocused(index, null, null) }
            is HomeRow.AppGrid -> AppGridRow(row, settings, repo, requester, actions) { onRowFocused(index, null, null) }
        }
    }
}
