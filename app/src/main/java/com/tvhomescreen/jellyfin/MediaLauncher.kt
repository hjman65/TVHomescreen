package com.tvhomescreen.jellyfin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.tvhomescreen.data.JellyfinConfig
import com.tvhomescreen.data.MediaPlayer

/**
 * Hands a Jellyfin item off to the chosen player app.
 *
 * Wholphin documents its intents in Intents.md:
 *  - wholphin://view?itemId=…            opens the item's detail page (ACTION_VIEW)
 *  - action com.github.damontecres.wholphin.PLAYBACK with itemId / position(ms) starts playback
 *  - serverId + userId switch Wholphin to the matching user
 * The official Jellyfin app has no public deep links, so it is simply opened.
 */
object MediaLauncher {
    private const val WHOLPHIN_PLAYBACK = "com.github.damontecres.wholphin.PLAYBACK"

    fun open(context: Context, cfg: JellyfinConfig, item: MediaItem, play: Boolean) {
        val intent = when (cfg.player) {
            MediaPlayer.WHOLPHIN -> wholphinIntent(cfg, item, play)
            MediaPlayer.JELLYFIN -> context.packageManager.getLeanbackLaunchIntentForPackage(cfg.player.packageName)
                ?: context.packageManager.getLaunchIntentForPackage(cfg.player.packageName)
        }
        if (intent == null) {
            Toast.makeText(context, "${cfg.player.title} isn't installed", Toast.LENGTH_LONG).show()
            return
        }
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "${cfg.player.title} isn't installed", Toast.LENGTH_LONG).show()
        }
    }

    private fun wholphinIntent(cfg: JellyfinConfig, item: MediaItem, play: Boolean): Intent {
        val ids = buildString {
            append("itemId=").append(Uri.encode(item.id))
            if (cfg.serverId.isNotBlank()) append("&serverId=").append(Uri.encode(cfg.serverId))
            if (cfg.userId.isNotBlank()) append("&userId=").append(Uri.encode(cfg.userId))
        }
        return if (play) {
            // Wholphin reads the action before the URI host, so PLAYBACK must be the action.
            Intent(WHOLPHIN_PLAYBACK, Uri.parse("wholphin://play?$ids")).apply {
                setPackage(MediaPlayer.WHOLPHIN.packageName)
                putExtra("itemId", item.id)
                if (item.positionMs > 0) putExtra("position", item.positionMs)
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("wholphin://view?$ids")).apply {
                setPackage(MediaPlayer.WHOLPHIN.packageName)
            }
        }
    }
}
