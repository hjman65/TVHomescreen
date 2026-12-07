package com.tvhomescreen.ui.home

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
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
import com.tvhomescreen.data.SectionType
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Date

// ---------------------------------------------------------------- shared

internal class HeroState(val item: MediaItem?, val label: String?, val backdrop: String?)

/** What the hero area shows: the highlighted item, or a rotating featured pick. */
@Composable
internal fun rememberHero(data: HomeData, focusedMedia: MediaItem?, focusedSection: SectionType?): HeroState {
    var featuredIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(data.featured, focusedMedia == null) {
        while (focusedMedia == null && data.featured.size > 1) {
            delay(9_000)
            featuredIndex = (featuredIndex + 1) % data.featured.size
        }
    }
    val item = focusedMedia ?: data.featured.getOrNull(featuredIndex % data.featured.size.coerceAtLeast(1))
    val label = if (focusedMedia != null) focusedSection?.title else if (item != null) "Featured" else null
    var backdrop by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(item?.backdrop) {
        delay(220)
        backdrop = item?.backdrop
    }
    return HeroState(item, label, backdrop)
}

@Composable
internal fun rememberFavorites(settings: LauncherSettings, data: HomeData): List<AppInfo> {
    val byPkg = remember(data.apps) { data.apps.associateBy { it.packageName } }
    return remember(settings.favorites, byPkg) { settings.favorites.mapNotNull { byPkg[it] } }
}

@Composable
internal fun ClockText(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow()
    Text(
        DateFormat.getTimeFormat(context).format(Date(now)),
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary,
        modifier = modifier,
    )
}

@Composable
internal fun FocusOnStart(requester: FocusRequester, ready: Boolean) {
    LaunchedEffect(ready) {
        if (ready) {
            delay(50)
            runCatching { requester.requestFocus() }
        }
    }
}

// ---------------------------------------------------------------- Glass dock

/**
 * Full-bleed artwork, one content row at a time in the middle, and the favorite apps on a
 * frosted dock pinned to the bottom of the screen.
 */
@Composable
internal fun DockHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val firstFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var focusedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var focusedSection by remember { mutableStateOf<SectionType?>(null) }
    var focusedRow by remember { mutableIntStateOf(0) }
    val favorites = rememberFavorites(settings, data)
    val hero = rememberHero(data, focusedMedia, focusedSection)
    val rows = remember(settings, data, favorites) {
        buildRows(settings, data, favorites, 5) { it != SectionType.FAVORITES && it != SectionType.ALL_APPS }
    }

    Box(Modifier.fillMaxSize()) {
        HomeBackground(settings, hero.backdrop, data.weather)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Hero(hero.item, hero.label, expanded = true, modifier = Modifier.align(Alignment.BottomStart))
                TopBar(settings.showClock, { actions.openAllApps(false) }, actions::openSettings, Modifier.align(Alignment.TopEnd), data.weather?.takeIf { settings.weather.show }, actions)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().height(214.dp),
            ) {
                homeRows(rows, settings, repo, movingPackage, onMovingDone, actions, null, cardWidth = 200.dp) { i, m, s ->
                    focusedRow = i
                    focusedMedia = m
                    focusedSection = s
                }
            }
            Box(
                Modifier
                    .padding(start = 36.dp, end = 36.dp, bottom = 18.dp, top = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(30.dp)),
            ) {
                FavoritesRow(
                    apps = favorites,
                    settings = settings,
                    repo = repo,
                    movingPackage = movingPackage,
                    firstFocus = firstFocus,
                    actions = actions,
                    onMovingDone = onMovingDone,
                    onFocused = { focusedMedia = null },
                    width = 132.dp,
                    labels = LabelMode.NEVER,
                    horizontalPadding = 20.dp,
                    verticalPadding = 14.dp,
                )
            }
        }
    }

    LaunchedEffect(focusedRow) { runCatching { listState.animateScrollToItem(focusedRow) } }
    FocusOnStart(firstFocus, data.appsLoaded)
    LaunchedEffect(resetEvents) {
        resetEvents.collect {
            focusedMedia = null
            scope.launch {
                runCatching { listState.scrollToItem(0) }
                runCatching { firstFocus.requestFocus() }
            }
        }
    }
}

// ---------------------------------------------------------------- Sidebar

private enum class SideTab(val title: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    WATCH("Watch", Icons.Default.Movie),
    SMART("Smart home", Icons.Default.Lightbulb),
    APPS("Apps", Icons.Default.Apps),
}

/** A left navigation rail (expands when focused) with one page of content per tab. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SidebarHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val firstFocus = remember { FocusRequester() }
    var tab by remember { mutableStateOf(SideTab.HOME) }
    var railFocused by remember { mutableStateOf(false) }
    var focusedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var focusedSection by remember { mutableStateOf<SectionType?>(null) }
    val favorites = rememberFavorites(settings, data)
    val hero = rememberHero(data, focusedMedia, focusedSection)
    val tabFocus = remember { SideTab.entries.associateWith { FocusRequester() } }
    val railWidth by animateDpAsState(if (railFocused) 220.dp else 84.dp, label = "rail")

    Box(Modifier.fillMaxSize()) {
        HomeBackground(settings, if (tab == SideTab.WATCH) hero.backdrop else null, data.weather)
        Row(Modifier.fillMaxSize()) {
            // Rail
            Column(
                Modifier
                    .width(railWidth)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Black.copy(alpha = 0.25f))))
                    .onFocusChanged { railFocused = it.hasFocus }
                    .focusProperties { enter = { tabFocus.getValue(tab) } }
                    .focusGroup()
                    .padding(horizontal = 14.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.height(60.dp))
                SideTab.entries.forEach { t ->
                    RailItem(
                        t.title, t.icon, selected = tab == t, expanded = railFocused,
                        onFocused = { tab = t }, onClick = { tab = t },
                        modifier = Modifier.focusRequester(tabFocus.getValue(t)),
                    )
                }
                Spacer(Modifier.weight(1f))
                RailItem("Settings", Icons.Default.Settings, selected = false, expanded = railFocused, onFocused = {}, onClick = actions::openSettings)
            }

            // Content
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val contentH = maxHeight
                val contentW = maxWidth
                val columns = ((maxWidth - EdgePadding * 2 + TileGap) / (settings.tileSize.widthDp.dp + TileGap)).toInt().coerceAtLeast(3)
                if (settings.showClock) ClockText(Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = EdgePadding))
                when (tab) {
                    SideTab.HOME -> {
                        val rows = remember(settings, data, favorites, columns) {
                            buildRows(settings, data, favorites, columns) {
                                it == SectionType.FAVORITES || it == SectionType.CONTINUE_WATCHING || it == SectionType.HOME_ASSISTANT
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(top = 28.dp, bottom = 48.dp)) {
                            item(key = "greeting") {
                                Column(Modifier.padding(start = EdgePadding, top = 40.dp, bottom = 12.dp)) { Greeting() }
                            }
                            homeRows(rows, settings, repo, movingPackage, onMovingDone, actions, firstFocus) { _, m, s ->
                                focusedMedia = m
                                focusedSection = s
                            }
                        }
                    }
                    SideTab.WATCH -> {
                        val rows = remember(settings, data, favorites, columns) {
                            buildRows(settings, data, favorites, columns) {
                                it == SectionType.CONTINUE_WATCHING || it == SectionType.NEXT_UP || it == SectionType.RECENTLY_ADDED
                            }
                        }
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxWidth().height(contentH * 0.42f)) {
                                Hero(hero.item, hero.label, expanded = true, modifier = Modifier.align(Alignment.BottomStart))
                            }
                            if (rows.isEmpty()) RowTitle("Watch", "Connect Jellyfin in Settings to see your library here.")
                            val listState = rememberLazyListState()
                            var focusedRow by remember { mutableIntStateOf(0) }
                            LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 48.dp)) {
                                homeRows(rows, settings, repo, movingPackage, onMovingDone, actions, null) { i, m, s ->
                                    focusedRow = i
                                    focusedMedia = m
                                    focusedSection = s
                                }
                            }
                            LaunchedEffect(focusedRow) { runCatching { listState.animateScrollToItem(focusedRow) } }
                        }
                    }
                    SideTab.SMART -> {
                        val entities = settings.homeAssistant.entities.mapNotNull { data.haStates[it] }
                        LazyColumn(contentPadding = PaddingValues(top = 68.dp, bottom = 48.dp)) {
                            item { PageTitle("Smart home") }
                            if (entities.isEmpty()) {
                                item { RowTitle("", data.haError ?: "Connect Home Assistant and pick devices in Settings.") }
                            }
                            val perRow = ((contentW - EdgePadding * 2 + 16.dp) / (232.dp + 16.dp)).toInt().coerceAtLeast(1)
                            entities.chunked(perRow).forEach { chunk ->
                                item {
                                    Row(
                                        Modifier.padding(horizontal = EdgePadding, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        chunk.forEach { e -> HaTile(e, onClick = { actions.tapEntity(e) }, onLongClick = { actions.holdEntity(e) }) }
                                    }
                                }
                            }
                        }
                    }
                    SideTab.APPS -> {
                        val apps = data.apps.filter { it.packageName !in settings.hidden }
                        LazyColumn(contentPadding = PaddingValues(top = 68.dp, bottom = 48.dp)) {
                            item { PageTitle("Apps") }
                            homeRows(
                                apps.chunked(columns).mapIndexed { i, c -> HomeRow.AppGrid(i, c, showTitle = false) },
                                settings, repo, movingPackage, onMovingDone, actions, null,
                            ) { _, _, _ -> }
                        }
                    }
                }
            }
        }
    }

    FocusOnStart(firstFocus, data.appsLoaded)
    LaunchedEffect(resetEvents) {
        resetEvents.collect {
            tab = SideTab.HOME
            focusedMedia = null
            delay(50)
            runCatching { firstFocus.requestFocus() }
        }
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.displaySmall,
        color = TextPrimary,
        modifier = Modifier.padding(start = EdgePadding, bottom = 12.dp),
    )
}

@Composable
private fun RailItem(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    expanded: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(48.dp).onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(24.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
            contentColor = if (selected) Color.White else TextSecondary,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = title, modifier = Modifier.size(24.dp))
            AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Tiles

/**
 * A mosaic at the top: a block of favorite apps, a large "resume" tile and a column of
 * smart-home toggles. Everything else continues as rows below.
 */
@Composable
internal fun TilesHome(
    settings: LauncherSettings,
    data: HomeData,
    repo: AppRepository,
    movingPackage: String?,
    onMovingDone: () -> Unit,
    resetEvents: Flow<Unit>,
    actions: HomeActions,
) {
    val firstFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val favorites = rememberFavorites(settings, data)
    val gridCols = if (favorites.size > 6) 4 else 3
    val resume = data.continueWatching.firstOrNull() ?: data.nextUp.firstOrNull()
    val haQuick = settings.homeAssistant.entities.mapNotNull { data.haStates[it] }.take(3)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val columns = ((maxWidth - EdgePadding * 2 + TileGap) / (settings.tileSize.widthDp.dp + TileGap)).toInt().coerceAtLeast(3)
        val rows = remember(settings, data, favorites, columns, resume) {
            val base = buildRows(settings, data, favorites, columns) { it != SectionType.FAVORITES }
            val adjusted = base.mapNotNull { r ->
                if (r is HomeRow.Media && r.items.firstOrNull()?.id == resume?.id) {
                    r.copy(items = r.items.drop(1)).takeIf { it.items.isNotEmpty() }
                } else r
            }
            adjusted
        }

        HomeBackground(settings, null, data.weather)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().padding(start = EdgePadding, top = 30.dp, bottom = 8.dp)) {
                Column(Modifier.align(Alignment.BottomStart)) { Greeting() }
                TopBar(settings.showClock, { actions.openAllApps(false) }, actions::openSettings, Modifier.align(Alignment.TopEnd), data.weather?.takeIf { settings.weather.show }, actions)
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 48.dp)) {
                item(key = "mosaic") {
                    val contentW = screenW - EdgePadding * 2
                    val haW = if (haQuick.isNotEmpty()) contentW * 0.2f else 0.dp
                    val resumeW = if (resume != null) contentW * 0.34f else 0.dp
                    val gaps = TileGap * ((if (haQuick.isNotEmpty()) 1 else 0) + (if (resume != null) 1 else 0))
                    val appsW = contentW - haW - resumeW - gaps
                    val tileW = (appsW - 16.dp * (gridCols - 1)) / gridCols
                    val blockH = tileW * 9f / 16f * 2 + 16.dp
                    Row(
                        Modifier.padding(horizontal = EdgePadding, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(TileGap),
                    ) {
                        Column(Modifier.width(appsW), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            // Every favorite, then an "add" tile; null marks the add tile.
                            (favorites + listOf<AppInfo?>(null)).chunked(gridCols).forEachIndexed { r, chunk ->
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    chunk.forEachIndexed { c, app ->
                                        if (app == null) {
                                            AddTile(tileW, onClick = { actions.openAllApps(true) }, modifier = Modifier.maybeFocus(firstFocus, favorites.isEmpty()))
                                            return@forEachIndexed
                                        }
                                        val moving = app.packageName == movingPackage
                                        AppTile(
                                            app = app, repo = repo, width = tileW, labels = LabelMode.NEVER, moving = moving,
                                            onClick = { if (!moving) actions.launchApp(app) },
                                            onLongClick = { if (!moving) actions.showAppMenu(app) },
                                            onFocused = { scope.launch { listState.animateScrollToItem(0) } },
                                            modifier = Modifier
                                                .maybeFocus(firstFocus, r == 0 && c == 0)
                                                .moveKeys(moving, app.packageName, actions, onMovingDone),
                                        )
                                    }
                                }
                            }
                        }
                        if (resume != null) {
                            ResumeTile(resume, resumeW, blockH, onClick = { actions.openMedia(resume, true) }, onLongClick = { actions.showMediaMenu(resume) })
                        }
                        if (haQuick.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                // Only as many as fit at a readable height (at least 68dp each).
                                val count = ((blockH + 10.dp) / (68.dp + 10.dp)).toInt().coerceIn(1, haQuick.size)
                                val h = (blockH - 10.dp * (count - 1)) / count
                                haQuick.take(count).forEach { e ->
                                    HaTile(e, onClick = { actions.tapEntity(e) }, onLongClick = { actions.holdEntity(e) }, width = haW, height = h)
                                }
                            }
                        }
                    }
                }
                homeRows(rows, settings, repo, movingPackage, onMovingDone, actions, null) { i, _, _ ->
                    scope.launch { listState.animateScrollToItem(i + 1) }
                }
            }
        }
    }

    FocusOnStart(firstFocus, data.appsLoaded)
    LaunchedEffect(resetEvents) {
        resetEvents.collect {
            scope.launch {
                runCatching { listState.scrollToItem(0) }
                runCatching { firstFocus.requestFocus() }
            }
        }
    }
}

@Composable
private fun ResumeTile(item: MediaItem, width: Dp, height: Dp, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.width(width).height(height),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape)),
        glow = CardDefaults.glow(focusedGlow = Glow(Color.Black.copy(alpha = 0.7f), 18.dp)),
        colors = CardDefaults.colors(containerColor = Color(0xFF1E1E25)),
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.backdrop ?: item.cardImage,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(
                    if (item.positionMs > 0) "RESUME" else "UP NEXT",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Text(item.title, style = MaterialTheme.typography.titleLarge, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                item.progress?.let { p ->
                    Box(
                        Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.3f)),
                    ) {
                        Box(Modifier.fillMaxWidth(p).height(4.dp).clip(CircleShape).background(Color.White))
                    }
                }
            }
        }
    }
}

