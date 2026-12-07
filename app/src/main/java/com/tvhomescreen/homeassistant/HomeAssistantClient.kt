package com.tvhomescreen.homeassistant

import com.tvhomescreen.data.AppJson
import com.tvhomescreen.data.HomeAssistantConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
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
    fun attrNumber(key: String): Double? = attr(key)?.toDoubleOrNull()
    fun attrList(key: String): List<String> =
        runCatching { (attributes[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } }.getOrNull().orEmpty()

    /** Lights that can dim (anything beyond plain on/off). */
    val isDimmable: Boolean
        get() = domain == "light" && attrList("supported_color_modes").any { it != "onoff" }

    /** Brightness 0..100, or null when off or unknown. */
    val brightnessPercent: Int?
        get() = attrNumber("brightness")?.let { (it / 255.0 * 100).toInt().coerceIn(1, 100) }

    /** Entities that open a control panel instead of (or as well as) toggling. */
    val hasControls: Boolean get() = isDimmable || domain == "climate"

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
        /** What can be picked for movie mode. */
        val SceneDomains = setOf("scene", "script")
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

    /** Calls any service on one entity, with extra fields such as brightness_pct. */
    suspend fun call(cfg: HomeAssistantConfig, domain: String, service: String, entityId: String, extra: JsonObject = JsonObject(emptyMap())) {
        val payload = JsonObject(mapOf("entity_id" to JsonPrimitive(entityId)) + extra).toString()
        execute(cfg, "/api/services/$domain/$service", payload)
    }

    /** Runs a scene or script by entity id. */
    suspend fun runScene(cfg: HomeAssistantConfig, entityId: String) {
        val domain = entityId.substringBefore('.')
        call(cfg, domain, if (domain == "button" || domain == "input_button") "press" else "turn_on", entityId)
    }

    suspend fun setBrightness(cfg: HomeAssistantConfig, entityId: String, percent: Int) {
        if (percent <= 0) call(cfg, "light", "turn_off", entityId)
        else call(cfg, "light", "turn_on", entityId, buildJsonObject { put("brightness_pct", percent.coerceIn(1, 100)) })
    }

    suspend fun setTemperature(cfg: HomeAssistantConfig, entityId: String, temperature: Double) =
        call(cfg, "climate", "set_temperature", entityId, buildJsonObject { put("temperature", temperature) })

    suspend fun setHvacMode(cfg: HomeAssistantConfig, entityId: String, mode: String) =
        call(cfg, "climate", "set_hvac_mode", entityId, buildJsonObject { put("hvac_mode", mode) })

    /**
     * Forecast entries from weather.get_forecasts (Home Assistant 2023.9+).
     * [type] is "hourly" or "daily".
     */
    suspend fun forecast(cfg: HomeAssistantConfig, entityId: String, type: String): List<JsonObject> {
        val payload = buildJsonObject { put("entity_id", entityId); put("type", type) }.toString()
        val body = AppJson.parseToJsonElement(execute(cfg, "/api/services/weather/get_forecasts?return_response", payload)).jsonObject
        val responses = (body["service_response"] ?: body).jsonObject
        val forEntity = responses[entityId]?.jsonObject ?: return emptyList()
        return (forEntity["forecast"] as? JsonArray)?.map { it.jsonObject }.orEmpty()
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
