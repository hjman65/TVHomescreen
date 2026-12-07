package com.tvhomescreen.jellyfin

import android.os.Build
import com.tvhomescreen.BuildConfig
import com.tvhomescreen.data.AppJson
import com.tvhomescreen.data.JellyfinConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class JellyfinException(message: String) : IOException(message)

/** Minimal Jellyfin REST client covering sign-in and the home-screen rows. */
class JellyfinClient(private val http: OkHttpClient) {

    private val jsonType = "application/json".toMediaType()

    private fun authHeader(deviceId: String, token: String?): String {
        val device = Build.MODEL.orEmpty().replace(Regex("[^A-Za-z0-9 ._-]"), "").ifBlank { "Android TV" }
        return buildString {
            append("MediaBrowser Client=\"TV Homescreen\", Device=\"$device\", ")
            append("DeviceId=\"$deviceId\", Version=\"${BuildConfig.VERSION_NAME}\"")
            if (token != null) append(", Token=\"$token\"")
        }
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw JellyfinException(
                    when (response.code) {
                        401 -> "Wrong username or password"
                        404 -> "Not found (${request.url.encodedPath})"
                        else -> "Server returned ${response.code}"
                    }
                )
            }
            body
        }
    }

    private fun get(server: String, path: String, deviceId: String, token: String?, query: Map<String, String> = emptyMap()): Request {
        val url = "$server$path".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return Request.Builder().url(url).header("Authorization", authHeader(deviceId, token)).get().build()
    }

    private fun post(server: String, path: String, deviceId: String, token: String?, body: String): Request =
        Request.Builder()
            .url("$server$path")
            .header("Authorization", authHeader(deviceId, token))
            .post(body.toRequestBody(jsonType))
            .build()

    suspend fun publicInfo(server: String): PublicSystemInfo {
        val body = execute(Request.Builder().url("$server/System/Info/Public").build())
        return AppJson.decodeFromString(body)
    }

    suspend fun authenticate(server: String, deviceId: String, username: String, password: String): AuthResult {
        val payload = buildJsonObject {
            put("Username", username)
            put("Pw", password)
        }.toString()
        return AppJson.decodeFromString(execute(post(server, "/Users/AuthenticateByName", deviceId, null, payload)))
    }

    suspend fun quickConnectEnabled(server: String, deviceId: String): Boolean =
        runCatching { execute(get(server, "/QuickConnect/Enabled", deviceId, null)).trim() == "true" }.getOrDefault(false)

    suspend fun quickConnectInitiate(server: String, deviceId: String): QuickConnectResult {
        // Jellyfin 10.9+ uses POST; older servers used GET.
        val body = runCatching { execute(post(server, "/QuickConnect/Initiate", deviceId, null, "")) }
            .getOrElse { execute(get(server, "/QuickConnect/Initiate", deviceId, null)) }
        return AppJson.decodeFromString(body)
    }

    suspend fun quickConnectState(server: String, deviceId: String, secret: String): QuickConnectResult =
        AppJson.decodeFromString(execute(get(server, "/QuickConnect/Connect", deviceId, null, mapOf("Secret" to secret))))

    suspend fun authenticateQuickConnect(server: String, deviceId: String, secret: String): AuthResult {
        val payload = buildJsonObject { put("Secret", secret) }.toString()
        return AppJson.decodeFromString(execute(post(server, "/Users/AuthenticateWithQuickConnect", deviceId, null, payload)))
    }

    private val itemFields = mapOf(
        "Fields" to "Overview",
        "EnableImageTypes" to "Primary,Backdrop,Thumb,Logo",
        "ImageTypeLimit" to "1",
        "EnableUserData" to "true",
    )

    /** Tries the current endpoint, then the legacy /Users/{id}/... one for older servers. */
    private suspend fun getWithFallback(cfg: JellyfinConfig, path: String, legacyPath: String, query: Map<String, String>): String =
        runCatching {
            execute(get(cfg.serverUrl, path, cfg.deviceId, cfg.accessToken, query + ("userId" to cfg.userId)))
        }.getOrElse { first ->
            if (first is JellyfinException && first.message?.startsWith("Not found") == true) {
                execute(get(cfg.serverUrl, legacyPath, cfg.deviceId, cfg.accessToken, query))
            } else {
                throw first
            }
        }

    suspend fun continueWatching(cfg: JellyfinConfig): List<MediaItem> {
        val body = getWithFallback(
            cfg, "/UserItems/Resume", "/Users/${cfg.userId}/Items/Resume",
            itemFields + mapOf("Limit" to "24", "MediaTypes" to "Video"),
        )
        return AppJson.decodeFromString<ItemsResult>(body).items.map { it.toMediaItem(cfg.serverUrl) }
    }

    suspend fun nextUp(cfg: JellyfinConfig): List<MediaItem> {
        val body = execute(
            get(
                cfg.serverUrl, "/Shows/NextUp", cfg.deviceId, cfg.accessToken,
                itemFields + mapOf("userId" to cfg.userId, "Limit" to "24", "EnableResumable" to "false"),
            )
        )
        return AppJson.decodeFromString<ItemsResult>(body).items.map { it.toMediaItem(cfg.serverUrl) }
    }

    suspend fun recentlyAdded(cfg: JellyfinConfig): List<MediaItem> {
        val body = getWithFallback(
            cfg, "/Items/Latest", "/Users/${cfg.userId}/Items/Latest",
            itemFields + mapOf("Limit" to "24", "IncludeItemTypes" to "Movie,Series,Episode"),
        )
        return AppJson.decodeFromString<List<BaseItem>>(body).map { it.toMediaItem(cfg.serverUrl) }
    }

    /** Random movies and shows with artwork, used for the featured shelf. */
    suspend fun featured(cfg: JellyfinConfig): List<MediaItem> {
        val body = execute(
            get(
                cfg.serverUrl, "/Items", cfg.deviceId, cfg.accessToken,
                itemFields + mapOf(
                    "userId" to cfg.userId,
                    "IncludeItemTypes" to "Movie,Series",
                    "Recursive" to "true",
                    "SortBy" to "Random",
                    "ImageTypes" to "Backdrop",
                    "Limit" to "12",
                ),
            )
        )
        return AppJson.decodeFromString<ItemsResult>(body).items.map { it.toMediaItem(cfg.serverUrl) }
            .filter { it.backdrop != null }
    }

    companion object {
        fun normalizeUrl(input: String): String {
            var url = input.trim().trimEnd('/')
            if (url.isEmpty()) return url
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                // Bare host: Jellyfin's default HTTP port is 8096.
                val hasPort = Regex(":\\d+$").containsMatchIn(url.substringBefore('/'))
                url = "http://" + url + if (hasPort || url.contains('/')) "" else ":8096"
            }
            return url
        }
    }
}
