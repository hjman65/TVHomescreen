package com.tvhomescreen.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.common.MenuRow
import com.tvhomescreen.ui.common.dialogMotion
import com.tvhomescreen.ui.common.ignoreHeldOk
import com.tvhomescreen.ui.common.rememberDialogMotion
import com.tvhomescreen.ui.theme.Surface1
import com.tvhomescreen.ui.theme.TextSecondary

enum class AppAction { OPEN, TOGGLE_FAVORITE, MOVE, TOGGLE_HIDDEN, INFO, UNINSTALL }

@Composable
internal fun MenuDialog(title: String, subtitle: String?, onDismiss: () -> Unit, content: @Composable (FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    val motion = rememberDialogMotion(onDismiss)
    Dialog(onDismissRequest = motion::dismiss) {
        Column(
            Modifier
                .width(340.dp)
                .ignoreHeldOk()
                .dialogMotion(motion)
                .clip(RoundedCornerShape(24.dp))
                .background(Surface1)
                .padding(16.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp),
                )
            }
            Column(Modifier.padding(top = 12.dp)) { content(first) }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
fun AppMenuDialog(
    app: AppInfo,
    isFavorite: Boolean,
    isHidden: Boolean,
    onAction: (AppAction) -> Unit,
    onDismiss: () -> Unit,
) {
    MenuDialog(app.label, app.packageName, onDismiss) { first ->
        MenuRow("Open", { onAction(AppAction.OPEN) }, Modifier.focusRequester(first), icon = Icons.AutoMirrored.Filled.OpenInNew)
        MenuRow(
            if (isFavorite) "Remove from favorites" else "Add to favorites",
            { onAction(AppAction.TOGGLE_FAVORITE) },
            icon = if (isFavorite) Icons.Default.StarBorder else Icons.Default.Star,
        )
        if (isFavorite) MenuRow("Move", { onAction(AppAction.MOVE) }, icon = Icons.Default.SwapHoriz)
        MenuRow(
            if (isHidden) "Show in All apps" else "Hide",
            { onAction(AppAction.TOGGLE_HIDDEN) },
            icon = if (isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
        )
        MenuRow("App info", { onAction(AppAction.INFO) }, icon = Icons.Default.Info)
        MenuRow("Uninstall", { onAction(AppAction.UNINSTALL) }, icon = Icons.Default.Delete)
    }
}

@Composable
fun MediaMenuDialog(
    item: MediaItem,
    playerName: String,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    MenuDialog(item.title, item.subtitle, onDismiss) { first ->
        MenuRow(
            if (item.positionMs > 0) "Resume in $playerName" else "Play in $playerName",
            onPlay,
            Modifier.focusRequester(first),
            icon = Icons.Default.PlayArrow,
        )
        MenuRow("Show details", onDetails, icon = Icons.Default.Info)
    }
}

/** Holding OK on a smart-home tile. */
@Composable
fun EntityMenuDialog(entity: HaEntity, onAdjust: () -> Unit, onMove: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    MenuDialog(entity.name, entity.displayState, onDismiss) { first ->
        if (entity.hasControls) {
            MenuRow(
                if (entity.domain == "climate") "Temperature and mode" else "Brightness",
                onAdjust, Modifier.focusRequester(first), icon = Icons.Default.Tune,
            )
        }
        MenuRow("Move", onMove, if (entity.hasControls) Modifier else Modifier.focusRequester(first), icon = Icons.Default.SwapHoriz)
        MenuRow("Remove from home screen", onRemove, icon = Icons.Default.VisibilityOff,
            subtitle = "Add it back in Settings → Home Assistant")
    }
}
