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
