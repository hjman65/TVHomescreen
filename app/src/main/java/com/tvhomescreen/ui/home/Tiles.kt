package com.tvhomescreen.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Window
import androidx.compose.material.icons.filled.Air
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvhomescreen.data.AppArt
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.AppRepository
import com.tvhomescreen.data.LabelMode
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.theme.LocalAccent
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary

private val TileShape = RoundedCornerShape(14.dp)

@Composable
private fun tileBorder(color: Color = Color.White) = CardDefaults.border(
    focusedBorder = Border(BorderStroke(3.dp, color), shape = TileShape),
)

@Composable
private fun tileGlow() = CardDefaults.glow(
    focusedGlow = Glow(elevationColor = Color.Black.copy(alpha = 0.7f), elevation = 18.dp),
)

@Composable
fun rememberAppArt(repo: AppRepository, app: AppInfo): AppArt? {
    var art by remember(app.packageName) { mutableStateOf(repo.cachedArt(app)) }
    LaunchedEffect(app.packageName) {
        if (art == null) art = repo.loadArt(app)
    }
    return art
}

@Composable
fun AppTile(
    app: AppInfo,
    repo: AppRepository,
    width: Dp,
    labels: LabelMode,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    moving: Boolean = false,
    onFocused: () -> Unit = {},
    unfocusedScale: Float = 1f,
    focusedScale: Float = 1.1f,
) {
    val art = rememberAppArt(repo, app)
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Column(modifier = Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                },
            shape = CardDefaults.shape(TileShape),
            scale = CardDefaults.scale(scale = unfocusedScale, focusedScale = focusedScale),
            border = tileBorder(if (moving) accent else Color.White),
            glow = tileGlow(),
            colors = CardDefaults.colors(containerColor = art?.tint ?: Color(0xFF24242B)),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    art?.banner != null -> Image(
                        bitmap = art.banner,
                        contentDescription = app.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    art?.icon != null -> Image(
                        bitmap = art.icon,
                        contentDescription = app.label,
                        modifier = Modifier.fillMaxHeight(0.55f).aspectRatio(1f),
                    )
                    else -> Text(app.label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                }
                if (moving) {
                    Row(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Icon(Icons.Default.ChevronLeft, null, tint = Color.White, modifier = Modifier.size(36.dp))
                        Icon(Icons.Default.ChevronRight, null, tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
            }
        }
        val labelAlpha by animateFloatAsState(
            when (labels) {
                LabelMode.ALWAYS -> if (focused) 1f else 0.75f
                LabelMode.ON_FOCUS -> if (focused || moving) 1f else 0f
                LabelMode.NEVER -> 0f
            },
            label = "label",
        )
        if (labels != LabelMode.NEVER) {
            Text(
                text = if (moving) "Move with ◀ ▶ · OK when done" else app.label,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 14.dp).alpha(labelAlpha),
            )
        }
    }
}

@Composable
fun AddTile(width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    Column(modifier = Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Card(
            onClick = onClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { if (it.isFocused) onFocused() },
            shape = CardDefaults.shape(TileShape),
            scale = CardDefaults.scale(focusedScale = 1.1f),
            border = CardDefaults.border(
                border = Border(BorderStroke(1.5.dp, Color.White.copy(alpha = 0.18f)), shape = TileShape),
                focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = TileShape),
            ),
            glow = tileGlow(),
            colors = CardDefaults.colors(containerColor = Color.White.copy(alpha = 0.06f)),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, contentDescription = "Add apps", tint = TextSecondary, modifier = Modifier.size(40.dp))
            }
        }
    }
}

@Composable
fun MediaCard(
    item: MediaItem,
    width: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    unfocusedScale: Float = 1f,
    focusedScale: Float = 1.08f,
) {
    Column(modifier = Modifier.width(width)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { if (it.isFocused) onFocused() },
            shape = CardDefaults.shape(TileShape),
            scale = CardDefaults.scale(scale = unfocusedScale, focusedScale = focusedScale),
            border = tileBorder(),
            glow = tileGlow(),
            colors = CardDefaults.colors(containerColor = Color(0xFF1E1E25)),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (item.cardImage != null) {
                    AsyncImage(
                        model = item.cardImage,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.Center).padding(12.dp),
                        textAlign = TextAlign.Center,
                    )
                }
                item.progress?.let { p ->
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)),
                        ) {
                            Box(Modifier.fillMaxWidth(p).height(4.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(item.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.subtitle?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun haIcon(entity: HaEntity): ImageVector = when (entity.domain) {
    "light" -> Icons.Default.Lightbulb
    "switch", "input_boolean", "automation" -> Icons.Default.ToggleOn
    "fan" -> Icons.Default.Air
    "scene" -> Icons.Default.AutoAwesome
    "script", "button", "input_button" -> Icons.Default.PlayArrow
    "cover" -> Icons.Default.Window
    "lock" -> if (entity.state == "locked") Icons.Default.Lock else Icons.Default.LockOpen
    "media_player" -> Icons.Default.Tv
    "climate" -> Icons.Default.Thermostat
    "sensor", "binary_sensor" -> Icons.Default.Sensors
    "siren", "humidifier" -> Icons.Default.PowerSettingsNew
    else -> Icons.Default.Home
}

@Composable
fun HaTile(
    entity: HaEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 232.dp,
    height: Dp = 88.dp,
    onFocused: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    moving: Boolean = false,
) {
    val accent = LocalAccent.current
    val activeColor = if (entity.domain == "light") Color(0xFFFFC857) else if (accent == Color.White) Color(0xFF4C8DFF) else accent
    val on = entity.isOn && entity.isActionable
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .width(width)
            .height(height)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(18.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (on) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.10f),
            contentColor = if (on) Color.Black else TextPrimary,
            focusedContainerColor = if (on) Color.White else Color.White.copy(alpha = 0.22f),
            focusedContentColor = if (on) Color.Black else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = RoundedCornerShape(18.dp)),
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (on) activeColor else Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(haIcon(entity), contentDescription = null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(entity.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (moving) "◀ ▶ move · OK when done" else entity.displayState,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    modifier = Modifier.alpha(0.7f),
                )
            }
        }
    }
}

/** A 16:9 tile with an icon and a label, for shortcuts such as All apps or Settings. */
@Composable
fun IconTile(
    icon: ImageVector,
    label: String,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    unfocusedScale: Float = 1f,
    focusedScale: Float = 1.1f,
    onFocused: () -> Unit = {},
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .width(width)
            .aspectRatio(16f / 9f)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = CardDefaults.shape(TileShape),
        scale = CardDefaults.scale(scale = unfocusedScale, focusedScale = focusedScale),
        border = tileBorder(),
        glow = tileGlow(),
        colors = CardDefaults.colors(containerColor = Color.White.copy(alpha = 0.10f)),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
