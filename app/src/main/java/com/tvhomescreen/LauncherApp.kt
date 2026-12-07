package com.tvhomescreen

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tvhomescreen.data.AppRepository
import com.tvhomescreen.data.SettingsStore
import com.tvhomescreen.homeassistant.HomeAssistantClient
import com.tvhomescreen.jellyfin.JellyfinClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class LauncherApp : Application(), ImageLoaderFactory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val settingsStore by lazy { SettingsStore(this, appScope) }
    val appRepository by lazy { AppRepository(this) }
    val jellyfin by lazy { JellyfinClient(http) }
    val homeAssistant by lazy { HomeAssistantClient(http) }
    val weather by lazy { com.tvhomescreen.weather.WeatherClient(http) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("artwork"))
                .maxSizeBytes(200L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()
}
