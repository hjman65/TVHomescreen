package com.tvhomescreen.ui.home

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.common.entrance
import com.tvhomescreen.ui.theme.Surface1
import com.tvhomescreen.ui.theme.TextTertiary

/** What the side drawer offers: who's using the TV, All apps and Settings. */
private class DrawerEntry(
    val title: String,
    val subtitle: String?,
    val icon: ImageVector?,
    val avatar: Avatar?,
    val badge: Boolean,
    val onClick: () -> Unit,
)

private val DrawerWidth = 212.dp

/**
 * The home screen with a menu tucked away on the left, like the Apple TV's side menu. Pressing
 * Left when nothing is further left opens it; Right or Back closes it. Only the weather and clock
 * stay at the top of the screen.
 *
 * Focus never leaves the home screen while the drawer is open: the drawer keeps its own highlight
 * and answers the remote itself, so closing it puts you back exactly where you were.
 */
@Composable
fun HomeWithDrawer(actions: HomeActions, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    val focusManager = LocalFocusManager.current

    val entries = buildList {
        actions.profileAvatar?.let { add(DrawerEntry(it.name, "Switch profile", null, it, false, actions::openProfiles)) }
        add(DrawerEntry("All apps", null, Icons.Default.Apps, null, false) { actions.openAllApps(false) })
        add(DrawerEntry("Settings", if (actions.updateAvailable) "Update available" else null, Icons.Default.Settings, null, actions.updateAvailable, actions::openSettings))
    }

    fun openDrawer() { selected = 0; open = true }

    BackHandler(enabled = open) { open = false }

    // One value drives the whole drawer: the glass panel sliding in, the home screen easing aside
    // and the dimming. It goes out a little quicker than it comes in.
    val reveal by animateFloatAsState(
        if (open) 1f else 0f,
        if (open) tween(Motion.Page, easing = Motion.MoveEasing) else tween(Motion.Medium, easing = Motion.ExitEasing),
        label = "drawer",
    )
    // The home screen is drawn into this layer too, so the glass can show a blurred copy of what is behind it.
    val backdrop = rememberGraphicsLayer()

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (!open) return@onPreviewKeyEvent false
                val down = e.type == KeyEventType.KeyDown
                when (e.key) {
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (down) selected = (selected + if (e.key == Key.DirectionUp) -1 else 1).coerceIn(0, entries.lastIndex)
                        true
                    }
                    Key.DirectionRight -> { if (down) open = false; true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        // Act on release so the key-up doesn't land on whatever opens next.
                        if (e.type == KeyEventType.KeyUp) { open = false; entries.getOrNull(selected)?.onClick?.invoke() }
                        true
                    }
                    Key.Back, Key.Escape -> false // BackHandler closes it
                    else -> true // Left and everything else stay in the drawer
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = reveal * HomeShift.toPx() }
                .drawWithContent {
                    if (reveal > 0f) {
                        backdrop.record { this@drawWithContent.drawContent() }
                        drawLayer(backdrop)
                    } else drawContent()
                }
                .onKeyEvent { e ->
                    // Left with nothing further left: open the drawer instead.
                    if (open || e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft) return@onKeyEvent false
                    if (!focusManager.moveFocus(FocusDirection.Left)) openDrawer()
                    true
                },
        ) { content() }

        // A small handle on the left edge hints that there's something there.
        AnimatedVisibility(!open, Modifier.align(Alignment.CenterStart), enter = fadeIn(tween(Motion.Medium)), exit = fadeOut(tween(Motion.Short))) {
            Box(Modifier.padding(start = 6.dp)) {
                Box(Modifier.width(4.dp).height(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f)))
                if (actions.updateAvailable) {
                    Box(Modifier.offset(x = 6.dp, y = (-4).dp).size(8.dp).clip(CircleShape).background(Color(0xFF4CD964)))
                }
            }
        }

        if (open || reveal > 0f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = reveal }.background(Color.Black.copy(alpha = 0.32f)))
            GlassPanel(reveal, backdrop) {
                entries.forEachIndexed { i, entry ->
                    DrawerRow(entry, selected == i, Modifier.entrance(80 + i * Motion.Stagger, rise = 0f, shiftX = -32f))
                    // The profile sits apart from the rest.
                    if (entry.avatar != null) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Right or Back to close",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 12.dp).entrance(300, rise = 0f),
                )
            }
        }
    }
}

private val HomeShift = 36.dp
internal val PanelMargin = 18.dp
internal val PanelShape = RoundedCornerShape(28.dp)

/**
 * A floating pane of frosted glass: a blurred, slightly brightened copy of the home screen behind
 * it, a soft white tint, a sheen in the top corner and a thin bright rim that catches the light.
 */
@Composable
private fun GlassPanel(reveal: Float, backdrop: GraphicsLayer, content: @Composable ColumnScope.() -> Unit) {
    // Where the panel sits: fully off screen at 0, resting just inside the left edge at 1.
    fun Density.panelX() = (reveal - 1f) * (DrawerWidth + PanelMargin * 2).toPx()
    Box(
        Modifier
            .padding(PanelMargin)
            .width(DrawerWidth)
            .fillMaxHeight()
            .graphicsLayer {
                translationX = panelX()
                shadowElevation = 28.dp.toPx() * reveal
                shape = PanelShape
                clip = true
            },
    ) {
        // What is behind the glass, blurred. Blur needs Android 12; older TVs get a stronger tint instead.
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val r = 36.dp.toPx()
                    renderEffect = BlurEffect(r, r, TileMode.Clamp)
                }
                .drawBehind {
                    translate(left = -PanelMargin.toPx() - panelX() + reveal * HomeShift.toPx(), top = -PanelMargin.toPx()) {
                        drawLayer(backdrop)
                    }
                },
        )
        val strongTint = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        Box(Modifier.matchParentSize().background(Color(0xFF14141C).copy(alpha = if (strongTint) 0.95f else 0.30f)))
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.09f))),
            ),
        )
        // Light catching the top corner.
        Box(
            Modifier.matchParentSize().background(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), center = Offset.Zero, radius = 900f),
            ),
        )
        // The rim: brightest where the light hits, top left and bottom right.
        Box(
            Modifier.matchParentSize().panelRim(),
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

/** The thin bright edge of the floating panels: the side menu and Settings. */
internal fun Modifier.panelRim(): Modifier = border(
    1.5.dp,
    Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.60f),
        0.35f to Color.White.copy(alpha = 0.10f),
        0.7f to Color.White.copy(alpha = 0.06f),
        1f to Color.White.copy(alpha = 0.32f),
    ),
    PanelShape,
)

@Composable
private fun DrawerRow(entry: DrawerEntry, selected: Boolean, modifier: Modifier) {
    val bg by animateColorAsState(if (selected) Color.White.copy(alpha = 0.94f) else Color.Transparent, tween(Motion.Short), label = "drawerRowBg")
    val fg by animateColorAsState(if (selected) Color.Black else Color.White, tween(Motion.Short), label = "drawerRowFg")
    val scale by animateFloatAsState(if (selected) 1.03f else 1f, tween(Motion.Short, easing = Motion.MoveEasing), label = "drawerRowScale")
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides fg) {
        Row(
            modifier
                .fillMaxWidth()
                .scale(scale)
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .padding(horizontal = 12.dp, vertical = if (entry.avatar != null) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                entry.avatar != null -> ProfileAvatar(entry.avatar, 36.dp)
                entry.icon != null -> Box {
                    Icon(entry.icon, contentDescription = null, modifier = Modifier.size(22.dp))
                    if (entry.badge) {
                        Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).size(9.dp).clip(CircleShape).background(Color(0xFF4CD964)))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    entry.title,
                    style = if (entry.avatar != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle != null) {
                    Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.65f))
                }
            }
        }
    }
}
