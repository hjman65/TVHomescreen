package com.tvhomescreen.homeassistant

import com.tvhomescreen.data.AppJson
import com.tvhomescreen.data.HomeAssistantConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class HaEntity(
    @SerialName("entity_id") val entityId: String,
    val state: String = "unknown",
    val attributes: JsonObject = JsonObject(emptyMap()),
) {
    val domain: String get() = entityId.substringBefore('.')
    val name: String get() = attr("friendly_name") ?: entityId.substringAfter('.').replace('_', ' ')
    fun attr(key: String): String? = runCatching { attributes[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    val isOn: Boolean get() = state in setOf("on", "open", "opening", "unlocked", "playing", "home", "heat", "cool", "auto")
    val isActionable: Boolean get() = domain in ActionDomains

    val displayState: String
        get() {
            val unit = attr("unit_of_measurement")
            return when {
                domain == "climate" -> attr("current_temperature")?.let { "$it° · $state" } ?: state
                unit != null -> "$state $unit"
                domain in setOf("scene", "script", "button", "input_button") -> "Run"
                else -> state.replace('_', ' ').replaceFirstChar { it.uppercase() }
            }
        }

    companion object {
        val ActionDomains = setOf(
            "light", "switch", "fan", "input_boolean", "automation", "siren", "humidifier",
            "scene", "script", "button", "input_button", "cover", "lock", "media_player",
        )
        val SupportedDomains = ActionDomains + setOf("sensor", "binary_sensor", "climate", "weather")
    }
}

class HomeAssistantClient(private val http: OkHttpClient) {
    private val jsonType = "application/json".toMediaType()

    private suspend fun execute(cfg: HomeAssistantConfig, path: String, body: String? = null): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url(cfg.url.trimEnd('/') + path)
                .header("Authorization", "Bearer ${cfg.token}")
            if (body != null) builder.post(body.toRequestBody(jsonType)) else builder.get()
            http.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException(
                        when (response.code) {
                            401 -> "Token was rejected"
                            else -> "Home Assistant returned ${response.code}"
                        }
                    )
                }
                response.body?.string().orEmpty()
            }
        }

    suspend fun states(cfg: HomeAssistantConfig): List<HaEntity> =
        AppJson.decodeFromString(execute(cfg, "/api/states"))

    /** Performs the natural "press" action for an entity (toggle, run, play/pause...). */
    suspend fun activate(cfg: HomeAssistantConfig, entity: HaEntity) {
        val (domain, service) = when (entity.domain) {
            "scene", "script" -> entity.domain to "turn_on"
            "button", "input_button" -> entity.domain to "press"
            "lock" -> "lock" to if (entity.state == "locked") "unlock" else "lock"
            "media_player" -> "media_player" to "media_play_pause"
            "cover" -> "cover" to "toggle"
            else -> entity.domain to "toggle"
        }
        val payload = buildJsonObject { put("entity_id", entity.entityId) }.toString()
        execute(cfg, "/api/services/$domain/$service", payload)
    }

    companion object {
        fun normalizeUrl(input: String): String {
            var url = input.trim().trimEnd('/')
            if (url.isEmpty()) return url
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                val hasPort = Regex(":\\d+$").containsMatchIn(url.substringBefore('/'))
                url = "http://" + url + if (hasPort) "" else ":8123"
            }
            return url
        }
    }
}
