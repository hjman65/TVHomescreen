package com.tvhomescreen.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppInfo(
    val packageName: String,
    val label: String,
    val component: ComponentName,
    val isTvApp: Boolean,
) {
    fun launchIntent(): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(if (isTvApp) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}

/** Artwork for an app tile: a 16:9 TV banner when the app has one, otherwise its icon on a tinted tile. */
data class AppArt(val banner: ImageBitmap?, val icon: ImageBitmap?, val tint: Color)

/** Apps that make sense as default favorites, in priority order. */
private val PreferredFavorites = listOf(
    MediaPlayer.WHOLPHIN.packageName,
    "com.google.android.youtube.tv",
    "com.netflix.ninja",
    "com.plexapp.android",
    "com.disney.disneyplus",
    "com.amazon.amazonvideo.livingroom",
    "com.wbd.stream",
    "com.hulu.livingroomplus",
    "com.apple.atve.androidtv.appletv",
    "com.spotify.tv.android",
    MediaPlayer.JELLYFIN.packageName,
    "org.xbmc.kodi",
)

class AppRepository(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val artCache = LruCache<String, AppArt>(256)

    suspend fun loadApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        val byPackage = LinkedHashMap<String, AppInfo>()
        fun query(category: String, tv: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            pm.queryIntentActivities(intent, 0).forEach { ri ->
                val ai = ri.activityInfo ?: return@forEach
                if (ai.packageName == context.packageName) return@forEach
                if (byPackage.containsKey(ai.packageName)) return@forEach
                byPackage[ai.packageName] = AppInfo(
                    packageName = ai.packageName,
                    label = ri.loadLabel(pm).toString(),
                    component = ComponentName(ai.packageName, ai.name),
                    isTvApp = tv,
                )
            }
        }
        // TV apps first so their leanback entry point wins over the phone one.
        query(Intent.CATEGORY_LEANBACK_LAUNCHER, tv = true)
        query(Intent.CATEGORY_LAUNCHER, tv = false)
        byPackage.values.sortedBy { it.label.lowercase() }
    }

    fun defaultFavorites(apps: List<AppInfo>): List<String> {
        val installed = apps.map { it.packageName }.toSet()
        val picks = PreferredFavorites.filter { it in installed }.toMutableList()
        apps.filter { it.isTvApp && it.packageName !in picks && !it.packageName.startsWith("com.android") }
            .take((7 - picks.size).coerceAtLeast(0))
            .forEach { picks += it.packageName }
        return picks.take(10)
    }

    fun invalidateArt(packageName: String? = null) {
        if (packageName == null) artCache.evictAll() else artCache.remove(packageName)
    }

    fun cachedArt(app: AppInfo): AppArt? = artCache.get(app.packageName)

    /** Pre-fills artwork, e.g. for screenshot tests where the apps aren't really installed. */
    fun seedArt(packageName: String, art: AppArt) {
        artCache.put(packageName, art)
    }

    suspend fun loadArt(app: AppInfo): AppArt = withContext(Dispatchers.IO) {
        artCache.get(app.packageName)?.let { return@withContext it }
        val banner: Drawable? = runCatching { pm.getActivityBanner(app.component) }.getOrNull()
            ?: runCatching { pm.getApplicationBanner(app.packageName) }.getOrNull()
        val icon: Drawable? = runCatching { pm.getActivityIcon(app.component) }.getOrNull()
            ?: runCatching { pm.getApplicationIcon(app.packageName) }.getOrNull()

        val bannerBmp = banner?.let { runCatching { it.toBitmap(320, 180, Bitmap.Config.ARGB_8888) }.getOrNull() }
        val iconBmp = icon?.let { runCatching { it.toBitmap(192, 192, Bitmap.Config.ARGB_8888) }.getOrNull() }

        val tint = iconBmp?.let { bmp ->
            runCatching {
                val p = Palette.from(bmp).clearFilters().generate()
                val rgb = p.darkVibrantSwatch?.rgb ?: p.dominantSwatch?.rgb ?: p.darkMutedSwatch?.rgb
                rgb?.let { Color(it).darken() }
            }.getOrNull()
        } ?: Color(0xFF2A2A31)

        AppArt(bannerBmp?.asImageBitmap(), iconBmp?.asImageBitmap(), tint).also {
            artCache.put(app.packageName, it)
        }
    }
}

/** Keeps tile colors deep enough that a white icon or label stays readable. */
private fun Color.darken(): Color {
    val max = maxOf(red, green, blue)
    val factor = if (max > 0.45f) 0.45f / max else 1f
    return Color(red * factor, green * factor, blue * factor, 1f)
}
