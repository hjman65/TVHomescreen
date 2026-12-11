package com.tvhomescreen.weather

import com.tvhomescreen.data.AppJson
import com.tvhomescreen.data.TempUnit
import com.tvhomescreen.homeassistant.HaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

/** The handful of skies the home screen knows how to draw. */
enum class WeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

data class Weather(
    val kind: WeatherKind,
    val isNight: Boolean,
    val temperature: Int?,
    val description: String,
    /** 0..1: how heavy the rain or snow is, for the background. */
    val intensity: Float = 0.6f,
    val place: String = "",
)

/** A place found by name, for the weather location setting. */
data class Place(val name: String, val latitude: Double, val longitude: Double)

class WeatherClient(private val http: OkHttpClient) {

    private suspend fun get(url: okhttp3.HttpUrl): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Weather service returned ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    /** Looks up a town or city by name (Open-Meteo geocoding, no account needed). */
    suspend fun findPlace(query: String): Place? {
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", query.trim())
            .addQueryParameter("count", "1")
            .addQueryParameter("language", Locale.getDefault().language.ifBlank { "en" })
            .addQueryParameter("format", "json")
            .build()
        val hit = AppJson.decodeFromString<GeoResponse>(get(url)).results.firstOrNull() ?: return null
        val name = listOfNotNull(hit.name, hit.admin1?.takeIf { it != hit.name }, hit.countryCode).joinToString(", ")
        return Place(name, hit.latitude, hit.longitude)
    }

    /** Current conditions from Open-Meteo. */
    suspend fun current(latitude: Double, longitude: Double, unit: TempUnit): Weather {
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", latitude.toString())
            .addQueryParameter("longitude", longitude.toString())
            .addQueryParameter("current", "temperature_2m,weather_code,is_day")
            .addQueryParameter("temperature_unit", if (useFahrenheit(unit)) "fahrenheit" else "celsius")
            .build()
        val c = AppJson.decodeFromString<ForecastResponse>(get(url)).current
            ?: throw IOException("No current weather in the response")
        return fromWmo(c.weatherCode, isNight = c.isDay == 0, temperature = c.temperature?.roundToInt())
    }

    companion object {
        private val FahrenheitCountries = setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW", "FM", "MH")

        fun useFahrenheit(unit: TempUnit): Boolean = when (unit) {
            TempUnit.CELSIUS -> false
            TempUnit.FAHRENHEIT -> true
            TempUnit.AUTO -> Locale.getDefault().country in FahrenheitCountries
        }

        /** WMO weather interpretation codes, as Open-Meteo reports them. */
        fun fromWmo(code: Int, isNight: Boolean, temperature: Int?): Weather {
            val (kind, text, intensity) = when (code) {
                0 -> Triple(WeatherKind.CLEAR, "Clear", 0f)
                1 -> Triple(WeatherKind.CLEAR, "Mostly clear", 0f)
                2 -> Triple(WeatherKind.PARTLY_CLOUDY, "Partly cloudy", 0f)
                3 -> Triple(WeatherKind.CLOUDY, "Cloudy", 0f)
                45, 48 -> Triple(WeatherKind.FOG, "Fog", 0f)
                51, 53, 56 -> Triple(WeatherKind.DRIZZLE, "Drizzle", 0.3f)
                55, 57 -> Triple(WeatherKind.DRIZZLE, "Drizzle", 0.5f)
                61, 80 -> Triple(WeatherKind.RAIN, "Light rain", 0.4f)
                63, 66, 81 -> Triple(WeatherKind.RAIN, "Rain", 0.65f)
                65, 67, 82 -> Triple(WeatherKind.RAIN, "Heavy rain", 1f)
                71, 85 -> Triple(WeatherKind.SNOW, "Light snow", 0.4f)
                73, 77 -> Triple(WeatherKind.SNOW, "Snow", 0.65f)
                75, 86 -> Triple(WeatherKind.SNOW, "Heavy snow", 1f)
                95 -> Triple(WeatherKind.STORM, "Thunderstorm", 0.8f)
                96, 99 -> Triple(WeatherKind.STORM, "Thunderstorm with hail", 1f)
                else -> Triple(WeatherKind.CLOUDY, "Cloudy", 0f)
            }
            return Weather(kind, isNight, temperature, text, intensity)
        }

        /**
         * Reads a Home Assistant weather entity (weather.forecast_home is the default one).
         * Night comes from the sun.sun entity when there is one.
         */
        /** The weather entity to read: weather.forecast_home if present, else the first one. */
        fun haWeatherEntity(states: Map<String, HaEntity>): HaEntity? =
            states["weather.forecast_home"] ?: states.values.filter { it.domain == "weather" }.minByOrNull { it.entityId }

        /** Home Assistant's condition names; null for unavailable/unknown. */
        fun haCondition(condition: String): Triple<WeatherKind, String, Float>? = when (condition) {
            "sunny" -> Triple(WeatherKind.CLEAR, "Sunny", 0f)
            "clear-night" -> Triple(WeatherKind.CLEAR, "Clear", 0f)
            "partlycloudy" -> Triple(WeatherKind.PARTLY_CLOUDY, "Partly cloudy", 0f)
            "cloudy" -> Triple(WeatherKind.CLOUDY, "Cloudy", 0f)
            "fog" -> Triple(WeatherKind.FOG, "Fog", 0f)
            "rainy" -> Triple(WeatherKind.RAIN, "Rain", 0.6f)
            "pouring" -> Triple(WeatherKind.RAIN, "Heavy rain", 1f)
            "lightning" -> Triple(WeatherKind.STORM, "Thunderstorm", 0.3f)
            "lightning-rainy" -> Triple(WeatherKind.STORM, "Thunderstorm", 0.8f)
            "snowy" -> Triple(WeatherKind.SNOW, "Snow", 0.65f)
            "snowy-rainy" -> Triple(WeatherKind.SNOW, "Sleet", 0.5f)
            "hail" -> Triple(WeatherKind.RAIN, "Hail", 0.8f)
            "windy", "windy-variant" -> Triple(WeatherKind.CLOUDY, "Windy", 0f)
            "unavailable", "unknown", "" -> null
            else -> Triple(WeatherKind.CLOUDY, condition.replace('-', ' ').replaceFirstChar { it.uppercase() }, 0f)
        }

        /**
         * Reads a Home Assistant weather entity (weather.forecast_home is the default one).
         * Night comes from the sun.sun entity when there is one.
         */
        fun fromHomeAssistant(states: Map<String, HaEntity>): Weather? {
            val entity = haWeatherEntity(states) ?: return null
            val sunDown = states["sun.sun"]?.state == "below_horizon"
            val temperature = entity.attr("temperature")?.toDoubleOrNull()?.roundToInt()
            val (kind, text, intensity) = haCondition(entity.state) ?: return null
            return Weather(kind, isNight = entity.state == "clear-night" || sunDown, temperature, text, intensity)
        }

        /** Builds a forecast from weather.get_forecasts responses. */
        fun forecastFromHomeAssistant(hourly: List<JsonObject>, daily: List<JsonObject>, now: LocalDateTime = LocalDateTime.now()): Forecast {
            fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
            fun JsonObject.num(k: String) = str(k)?.toDoubleOrNull()
            fun JsonObject.time(): LocalDateTime? = str("datetime")?.let { s ->
                runCatching { OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() }
                    .getOrElse { runCatching { LocalDateTime.parse(s) }.getOrNull() }
            }
            val hours = hourly.mapNotNull { h ->
                val t = h.time() ?: return@mapNotNull null
                val c = h.str("condition").orEmpty()
                val kind = haCondition(c)?.first ?: return@mapNotNull null
                HourForecast(t, kind, c == "clear-night" || t.hour < 6 || t.hour >= 20, h.num("temperature")?.roundToInt(), h.num("precipitation_probability")?.roundToInt())
            }.filter { !it.time.isBefore(now.withMinute(0).withSecond(0).withNano(0)) }
            val days = daily.mapNotNull { d ->
                val t = d.time() ?: return@mapNotNull null
                val kind = haCondition(d.str("condition").orEmpty())?.first ?: return@mapNotNull null
                DayForecast(t.toLocalDate(), kind, d.num("temperature")?.roundToInt(), d.num("templow")?.roundToInt(), d.num("precipitation_probability")?.roundToInt())
            }.filter { !it.date.isBefore(now.toLocalDate()) }
            return Forecast(hours, days.take(ForecastDays))
        }

        const val ForecastDays = 7
    }

    /** Hourly and daily forecast from Open-Meteo, in the place's own time zone. */
    suspend fun forecast(latitude: Double, longitude: Double, unit: TempUnit): Forecast {
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", latitude.toString())
            .addQueryParameter("longitude", longitude.toString())
            .addQueryParameter("hourly", "temperature_2m,weather_code,precipitation_probability,is_day")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
            .addQueryParameter("forecast_days", ForecastDays.toString())
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("temperature_unit", if (useFahrenheit(unit)) "fahrenheit" else "celsius")
            .build()
        return parseOpenMeteoForecast(get(url))
    }
}

data class HourForecast(val time: LocalDateTime, val kind: WeatherKind, val isNight: Boolean, val temperature: Int?, val precipitation: Int?)
data class DayForecast(val date: LocalDate, val kind: WeatherKind, val high: Int?, val low: Int?, val precipitation: Int?)
data class Forecast(val hours: List<HourForecast>, val days: List<DayForecast>) {
    /**
     * [date] hour by hour. The day that has already started runs on for 24 hours from now, so there is
     * something to see late in the evening. Empty when the source doesn't look that far ahead by the hour.
     */
    fun hoursOn(date: LocalDate): List<HourForecast> =
        if (date == hours.firstOrNull()?.time?.toLocalDate()) hours.take(24) else hours.filter { it.time.toLocalDate() == date }
}

/** Parses Open-Meteo's column-style hourly/daily arrays. */
internal fun parseOpenMeteoForecast(json: String, now: LocalDateTime? = null): Forecast {
    val root = AppJson.parseToJsonElement(json).jsonObject
    fun JsonObject.col(k: String): List<String?> = (this[k] as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    val utcOffset = (root["utc_offset_seconds"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    // "Now" in the forecast place's zone, so the hourly list starts at the current hour there.
    val nowThere = now ?: utcOffset?.let { LocalDateTime.now(java.time.ZoneOffset.ofTotalSeconds(it)) } ?: LocalDateTime.now()
    val h = root["hourly"]?.jsonObject
    val hours = if (h == null) emptyList() else {
        val time = h.col("time"); val temp = h.col("temperature_2m"); val code = h.col("weather_code")
        val rain = h.col("precipitation_probability"); val day = h.col("is_day")
        time.indices.mapNotNull { i ->
            val t = time[i]?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return@mapNotNull null
            val w = WeatherClient.fromWmo(code.getOrNull(i)?.toDoubleOrNull()?.toInt() ?: 3, day.getOrNull(i) == "0", null)
            HourForecast(t, w.kind, w.isNight, temp.getOrNull(i)?.toDoubleOrNull()?.roundToInt(), rain.getOrNull(i)?.toDoubleOrNull()?.roundToInt())
        }.filter { !it.time.isBefore(nowThere.withMinute(0).withSecond(0).withNano(0)) }
    }
    val d = root["daily"]?.jsonObject
    val days = if (d == null) emptyList() else {
        val time = d.col("time"); val code = d.col("weather_code"); val hi = d.col("temperature_2m_max")
        val lo = d.col("temperature_2m_min"); val rain = d.col("precipitation_probability_max")
        time.indices.mapNotNull { i ->
            val date = time[i]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            DayForecast(
                date, WeatherClient.fromWmo(code.getOrNull(i)?.toDoubleOrNull()?.toInt() ?: 3, false, null).kind,
                hi.getOrNull(i)?.toDoubleOrNull()?.roundToInt(), lo.getOrNull(i)?.toDoubleOrNull()?.roundToInt(),
                rain.getOrNull(i)?.toDoubleOrNull()?.roundToInt(),
            )
        }
    }
    return Forecast(hours, days.take(WeatherClient.ForecastDays))
}

@Serializable
private data class GeoResponse(val results: List<GeoResult> = emptyList())

@Serializable
private data class GeoResult(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val admin1: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
)

@Serializable
private data class ForecastResponse(val current: Current? = null)

@Serializable
private data class Current(
    @SerialName("temperature_2m") val temperature: Double? = null,
    @SerialName("weather_code") val weatherCode: Int = 3,
    @SerialName("is_day") val isDay: Int = 1,
)
