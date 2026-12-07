package com.tvhomescreen.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.tvhomescreen.ui.common.MenuRow
import com.tvhomescreen.ui.theme.TextPrimary
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary

/** What a profile looks like: a colored circle with an initial, or the Jellyfin user picture. */
data class Avatar(val name: String, val color: Int, val imageUrl: String?)

fun ProfileData.jellyfinPicture(): String? =
    jellyfin.takeIf { it.isSignedIn }?.let { "${it.serverUrl}/UserImage?userId=${it.userId}&fillHeight=264&quality=90" }

fun LauncherSettings.avatarOf(p: Profile) = Avatar(p.name, p.color, dataOf(p).jellyfinPicture())

const val MaxProfiles = 6

@Composable
fun ProfileAvatar(avatar: Avatar, size: Dp, modifier: Modifier = Modifier) {
    val base = Color(ProfileColors[avatar.color.mod(ProfileColors.size)])
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(base, base.copy(red = base.red * 0.55f, green = base.green * 0.55f, blue = base.blue * 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            avatar.name.trim().take(1).uppercase(),
            style = TextStyle(fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold),
            color = Color.White,
        )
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

/**
 * "Who's watching?": shown when the TV wakes up, and from the profile button in the top bar.
 * Back keeps the current profile.
 */
@Composable
fun ProfilePicker(
    settings: LauncherSettings,
    onPick: (String) -> Unit,
    onAdd: () -> Unit,
    onManage: (Profile) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF15182A), Color(0xFF07070B)))),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Who's watching?",
                    style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                )
                Spacer(Modifier.height(48.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    settings.profiles.forEach { p ->
                        ProfileChoice(
                            label = p.name,
                            onClick = { onPick(p.id) },
                            onLongClick = { onManage(p) },
                            modifier = if (p.id == settings.activeProfileId) Modifier.focusRequester(current) else Modifier,
                        ) { ProfileAvatar(settings.avatarOf(p), it) }
                    }
                    if (settings.profiles.size < MaxProfiles) {
                        ProfileChoice("Add profile", onClick = onAdd, onLongClick = null) { size ->
                            Box(
                                Modifier.size(size).clip(CircleShape).border(BorderStroke(2.dp, Color.White.copy(alpha = 0.35f)), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Default.Add, null, tint = TextSecondary, modifier = Modifier.size(52.dp)) }
                        }
                    }
                }
                Spacer(Modifier.height(56.dp))
                Text(
                    "Hold OK on a profile to rename it, change its color or remove it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                )
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { current.requestFocus() } }
}

@Composable
private fun ProfileChoice(
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    picture: @Composable (Dp) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.1f else 1f, label = "grow")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(150.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = androidx.tv.material3.Border(BorderStroke(4.dp, Color.White), shape = CircleShape),
            ),
        ) { picture(132.dp) }
        Spacer(Modifier.height(20.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = if (focused) TextPrimary else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.scale(grow),
        )
    }
}

/** Rename, recolor or remove a profile. */
@Composable
fun ProfileMenuDialog(
    profile: Profile,
    isActive: Boolean,
    onRename: () -> Unit,
    onColor: (Int) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    MenuDialog(profile.name, if (isActive) "Using now" else null, onDismiss) { first ->
        MenuRow("Rename", onRename, Modifier.focusRequester(first))
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileColors.forEachIndexed { i, c ->
                Surface(
                    onClick = { onColor(i) },
                    modifier = Modifier.size(36.dp),
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.2f),
                    colors = ClickableSurfaceDefaults.colors(containerColor = Color(c), focusedContainerColor = Color(c)),
                    border = ClickableSurfaceDefaults.border(
                        focusedBorder = androidx.tv.material3.Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
                    ),
                ) {
                    if (profile.color == i) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Check, "Current color", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        MenuRow(
            if (confirm) "Select again to remove ${profile.name}" else "Remove profile",
            { if (confirm) onRemove() else confirm = true },
            enabled = !isActive,
            subtitle = if (isActive) "Switch to another profile first" else "Its favorites and Jellyfin sign-in are removed from this TV",
        )
    }
}
