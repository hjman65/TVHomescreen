package com.tvhomescreen.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.common.FadingBackground
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.AppRepository
import com.tvhomescreen.data.LabelMode
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.ui.home.AppTile
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.brush

/**
 * Every installed app in a grid. In [pickFavorites] mode, selecting an app adds or removes it
 * from the favorites row instead of opening it.
 */
@Composable
fun AllAppsScreen(
    settings: LauncherSettings,
    apps: List<AppInfo>,
    repo: AppRepository,
    pickFavorites: Boolean,
    onLaunch: (AppInfo) -> Unit,
    onToggleFavorite: (AppInfo) -> Unit,
    onLongClick: (AppInfo) -> Unit,
) {
    val first = remember { FocusRequester() }
    // Hidden apps only show up here, dimmed, so they can be found again.
    val sorted = remember(apps, settings.hidden) { apps.sortedBy { it.packageName in settings.hidden } }

    Box(Modifier.fillMaxSize()) {
        FadingBackground(settings.wallpaper.brush(), Modifier.matchParentSize())
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 56.dp, top = 36.dp, bottom = 8.dp)) {
                Text(
                    if (pickFavorites) "Choose favorites" else "All apps",
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    if (pickFavorites) "Select apps to pin them to your home screen. Press Back when you're done."
                    else "Hold OK on an app for more options.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = (settings.tileSize.widthDp + 20).dp),
                contentPadding = PaddingValues(horizontal = 56.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(sorted, key = { _, a -> a.packageName }) { index, app ->
                    val isFavorite = app.packageName in settings.favorites
                    val hidden = app.packageName in settings.hidden
                    val fade by animateFloatAsState(if (hidden && !pickFavorites) 0.45f else 1f, Motion.move(), label = "hidden")
                    Box(Modifier.animateItem().alpha(fade)) {
                        AppTile(
                            app = app,
                            repo = repo,
                            width = settings.tileSize.widthDp.dp,
                            labels = if (settings.labels == LabelMode.NEVER) LabelMode.ON_FOCUS else LabelMode.ALWAYS,
                            onClick = { if (pickFavorites) onToggleFavorite(app) else onLaunch(app) },
                            onLongClick = { onLongClick(app) },
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            pickFavorites && isFavorite,
                            Modifier.align(Alignment.TopEnd),
                            enter = scaleIn(Motion.soft()) + fadeIn(Motion.enter(Motion.Short)),
                            exit = scaleOut(Motion.exit()) + fadeOut(Motion.exit()),
                        ) {
                            Row(Modifier.padding(8.dp)) {
                                Box(
                                    Modifier.size(26.dp).clip(CircleShape).background(Color.White),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = "Favorite", tint = Color.Black, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(sorted.isNotEmpty()) { runCatching { first.requestFocus() } }
}
