package com.tvhomescreen.ui.home

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.Profile
import com.tvhomescreen.data.ProfileColors
import com.tvhomescreen.data.ProfileData
import com.tvhomescreen.data.ProfileIcon
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.common.dialogMotion
import com.tvhomescreen.ui.common.entrance
import com.tvhomescreen.ui.common.rememberDialogMotion

/** What a profile looks like: a colored circle with an initial or a picture, or the Jellyfin user picture. */
data class Avatar(val name: String, val color: Int, val imageUrl: String?, val icon: ProfileIcon = ProfileIcon.INITIAL)

fun ProfileData.jellyfinPicture(): String? =
    jellyfin.takeIf { it.isSignedIn }?.let { "${it.serverUrl}/UserImage?userId=${it.userId}&fillHeight=264&quality=90" }

/** A chosen picture wins over the Jellyfin one; the plain initial gives way to it. */
fun LauncherSettings.avatarOf(p: Profile) =
    Avatar(p.name, p.color, dataOf(p).jellyfinPicture().takeIf { p.icon == ProfileIcon.INITIAL }, p.icon)

fun Profile.avatar() = Avatar(name, color, null, icon)

fun profileColor(index: Int) = Color(ProfileColors[index.mod(ProfileColors.size)])

val ProfileIcon.vector: ImageVector?
    get() = when (this) {
        ProfileIcon.INITIAL -> null
        ProfileIcon.STAR -> Icons.Default.Star
        ProfileIcon.HEART -> Icons.Default.Favorite
        ProfileIcon.SMILE -> Icons.Default.Mood
        ProfileIcon.PET -> Icons.Default.Pets
        ProfileIcon.GAMES -> Icons.Default.SportsEsports
        ProfileIcon.SPORTS -> Icons.Default.SportsSoccer
        ProfileIcon.MUSIC -> Icons.Default.MusicNote
        ProfileIcon.MOVIE -> Icons.Default.Movie
        ProfileIcon.ROCKET -> Icons.Default.RocketLaunch
        ProfileIcon.NATURE -> Icons.Default.Eco
        ProfileIcon.CHILD -> Icons.Default.ChildCare
    }

@Composable
fun ProfileAvatar(avatar: Avatar, size: Dp, modifier: Modifier = Modifier) {
    val base = profileColor(avatar.color)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(base, base.copy(red = base.red * 0.55f, green = base.green * 0.55f, blue = base.blue * 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        val icon = avatar.icon.vector
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
        } else {
            Text(
                avatar.name.trim().take(1).uppercase(),
                style = TextStyle(fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold),
                color = Color.White,
            )
        }
        // The Jellyfin picture covers the initial when there is one; on any error the initial stays.
        if (avatar.imageUrl != null) {
            AsyncImage(
                model = avatar.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** Lets something drawn over the home screen, in the same window, take the remote for itself. */
class KeyCapture {
    var handler: ((KeyEvent) -> Boolean)? = null
}

/**
 * "Who's watching?": shown when the TV wakes up, and from the profile button in the top bar.
 * Back keeps the current profile. Profiles are added and changed in Settings, not here.
 *
 * It is drawn over the home screen rather than in a Dialog: a dialog is a second full-screen
 * window with screen buffers of its own. Focus stays on the home screen underneath, as with the
 * side menu; [keys] brings the remote here.
 */
@Composable
fun ProfilePicker(
    settings: LauncherSettings,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    keys: KeyCapture = remember { KeyCapture() },
) {
    val profiles = settings.profiles
    var selected by remember { mutableIntStateOf(profiles.indexOfFirst { it.id == settings.activeProfileId }.coerceAtLeast(0)) }
    val motion = rememberDialogMotion(onDismiss)
    val currentProfiles by rememberUpdatedState(profiles)
    val pick by rememberUpdatedState(onPick)

    BackHandler { motion.dismiss() }
    DisposableEffect(keys) {
        // Only a press that also started here counts, so the button that opened this doesn't choose too.
        var pressed = -1
        val handler = { e: KeyEvent ->
            if (e.action == KeyEvent.ACTION_DOWN) {
                if (e.repeatCount == 0) pressed = e.keyCode
                when (e.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> selected = (selected - 1).coerceAtLeast(0)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> selected = (selected + 1).coerceIn(0, currentProfiles.lastIndex.coerceAtLeast(0))
                }
            } else if (e.action == KeyEvent.ACTION_UP && pressed == e.keyCode) {
                pressed = -1
                when (e.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A ->
                        if (!e.isCanceled) currentProfiles.getOrNull(selected)?.let { pick(it.id) }
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> if (!e.isCanceled) motion.dismiss()
                }
            }
            true
        }
        keys.handler = handler
        onDispose { if (keys.handler === handler) keys.handler = null }
    }

    Box(
        Modifier
            .fillMaxSize()
            .dialogMotion(motion, fromScale = 1.04f)
            .background(Brush.verticalGradient(listOf(Color(0xFF15182A), Color(0xFF07070B)))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Who's watching?",
                style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                modifier = Modifier.entrance(rise = 16f),
            )
            Spacer(Modifier.height(48.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                profiles.forEachIndexed { i, p ->
                    val locked = p.id == settings.adminProfileId && settings.adminPin.isNotEmpty() && p.id != settings.activeProfileId
                    ProfileChoice(
                        label = p.name,
                        locked = locked,
                        focused = i == selected,
                        onClick = { onPick(p.id) },
                        modifier = Modifier.entrance(120 + i * Motion.Stagger * 2, fromScale = 0.85f),
                    ) { ProfileAvatar(settings.avatarOf(p), it) }
                }
            }
            Spacer(Modifier.height(56.dp))
            Text(
                "${settings.adminProfile?.name ?: "The admin"} can add and change profiles in Settings",
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
                modifier = Modifier.entrance(300 + profiles.size * Motion.Stagger * 2, rise = 8f),
            )
        }
    }
}

@Composable
private fun ProfileChoice(
    label: String,
    locked: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable (Dp) -> Unit,
) {
    val grow by animateFloatAsState(if (focused) 1.1f else 1f, label = "grow")
    val click by rememberUpdatedState(onClick)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.width(150.dp)) {
        Box(
            Modifier
                .scale(grow)
                .then(if (focused) Modifier.border(4.dp, Color.White, CircleShape) else Modifier)
                .pointerInput(Unit) { detectTapGestures { click() } }
                .semantics {
                    contentDescription = if (locked) "$label, needs a PIN" else label
                    selected = focused
                    onClick { click(); true }
                },
        ) { picture(132.dp) }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.scale(grow)) {
            if (locked) {
                Icon(Icons.Default.Lock, null, tint = TextTertiary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = if (focused) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Round, focusable swatches in rows of six. */
@Composable
fun ProfileColorPicker(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, first: FocusRequester? = null) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileColors.indices.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { i ->
                    val c = profileColor(i)
                    Surface(
                        onClick = { onSelect(i) },
                        modifier = Modifier
                            .size(40.dp)
                            .then(if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier)
                            .semantics { contentDescription = "Color ${i + 1}" + if (i == selected) ", chosen" else "" },
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.2f),
                        colors = ClickableSurfaceDefaults.colors(containerColor = c, focusedContainerColor = c),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = androidx.tv.material3.Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
                        ),
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            i == selected,
                            Modifier.fillMaxSize(),
                            enter = scaleIn(Motion.soft(), initialScale = 0.3f) + fadeIn(Motion.enter(Motion.Short)),
                            exit = scaleOut(Motion.exit(), targetScale = 0.3f) + fadeOut(Motion.exit()),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Every picture a profile can use, drawn in the profile's color. */
@Composable
fun ProfileIconPicker(name: String, color: Int, selected: ProfileIcon, onSelect: (ProfileIcon) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileIcon.entries.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { icon ->
                    val ring by animateDpAsState(if (icon == selected) 3.dp else 0.dp, Motion.soft(), label = "ring")
                    Surface(
                        onClick = { onSelect(icon) },
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = icon.title + if (icon == selected) ", chosen" else ""
                        },
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
                        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
                        border = ClickableSurfaceDefaults.border(
                            border = androidx.tv.material3.Border(
                                BorderStroke(ring, Color.White.copy(alpha = 0.85f)), shape = CircleShape,
                            ),
                            focusedBorder = androidx.tv.material3.Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
                        ),
                    ) {
                        ProfileAvatar(Avatar(name.ifBlank { "?" }, color, null, icon), 48.dp)
                    }
                }
            }
        }
    }
}
