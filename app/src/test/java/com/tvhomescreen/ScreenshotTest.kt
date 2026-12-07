package com.tvhomescreen

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tvhomescreen.data.AppArt
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.AppRepository
import com.tvhomescreen.data.HomeAssistantConfig
import com.tvhomescreen.data.JellyfinConfig
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.LayoutStyle
import com.tvhomescreen.data.Wallpaper
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.ui.home.HomeActions
import com.tvhomescreen.ui.home.HomeScreen
import com.tvhomescreen.ui.settings.SettingsPanel
import com.tvhomescreen.ui.theme.LauncherTheme
import com.tvhomescreen.weather.Weather
import com.tvhomescreen.weather.WeatherClient
import com.tvhomescreen.weather.WeatherKind
import com.tvhomescreen.data.AppJson
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the real home screen with sample data so the layouts can be reviewed without a TV.
 * Run: ./gradlew recordRoborazziDebug   → images land in app/build/outputs/roborazzi/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx get() = ApplicationProvider.getApplicationContext<LauncherApp>()
    private val outDir = File("build/outputs/roborazzi").apply { mkdirs() }
    private val artDir = File("build/tmp/sample-art").apply { mkdirs() }
    private lateinit var repo: AppRepository

    private val sampleApps = listOf(
        "Wholphin" to (0xFF6A3DE8 to 0xFF2B145E),
        "YouTube" to (0xFFE53935 to 0xFF5E0F0F),
        "Plex" to (0xFFE5A00D to 0xFF3D2A04),
        "Spotify" to (0xFF1DB954 to 0xFF0A3D1C),
        "Disney+" to (0xFF1A3C8F to 0xFF0A1433),
        "Twitch" to (0xFF9146FF to 0xFF2E1166),
        "Photos" to (0xFF4285F4 to 0xFF102A55),
        "Settings" to (0xFF5F6368 to 0xFF202124),
        "Kodi" to (0xFF17B2E7 to 0xFF07384A),
        "Files" to (0xFF7CB342 to 0xFF233510),
        "Browser" to (0xFFFF7043 to 0xFF4A1A0C),
        "Weather" to (0xFF26C6DA to 0xFF0A3D44),
        "Music" to (0xFFEC407A to 0xFF4A0C22),
    ).map { (label, colors) ->
        val pkg = "sample." + label.lowercase().filter { it.isLetter() }
        AppInfo(pkg, label, ComponentName(pkg, "$pkg.Main"), isTvApp = true) to colors
    }

    @Before
    fun setUp() {
        repo = ctx.appRepository
        sampleApps.forEach { (app, colors) ->
            repo.seedArt(app.packageName, AppArt(banner(app.label, colors.first, colors.second).asImageBitmap(), null, Color.DarkGray))
        }
        // Load sample artwork synchronously so it's on screen when captured.
        Coil.setImageLoader(
            ImageLoader.Builder(ctx)
                .dispatcher(Dispatchers.Unconfined)
                .crossfade(false)
                .build()
        )
    }

    private fun banner(text: String, c1: Long, c2: Long): Bitmap {
        val bmp = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawRect(0f, 0f, 320f, 180f, Paint().apply {
            shader = LinearGradient(0f, 0f, 320f, 180f, c1.toInt(), c2.toInt(), Shader.TileMode.CLAMP)
        })
        canvas.drawText(text, 160f, 102f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        })
        return bmp
    }

    /** Procedural "poster art": soft glowing blobs on a gradient, saved as a file URL. */
    private fun art(name: String, c1: Long, c2: Long, glow: Long, w: Int = 1280, h: Int = 720): String {
        val file = File(artDir, "$name-$w.png")
        if (!file.exists()) {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
                shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1.toInt(), c2.toInt(), Shader.TileMode.CLAMP)
            })
            val seed = name.hashCode()
            repeat(4) { i ->
                val cx = w * (0.35f + 0.6f * (((seed shr (i * 3)) and 7) / 7f))
                val cy = h * (0.15f + 0.7f * (((seed shr (i * 5)) and 7) / 7f))
                val r = h * (0.25f + 0.1f * i)
                canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(cx, cy, r, glow.toInt(), 0x00000000, Shader.TileMode.CLAMP)
                })
            }
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return "file://" + file.absolutePath
    }

    private fun media(id: String, title: String, sub: String, meta: String, overview: String, colors: Triple<Long, Long, Long>, progress: Float? = null) =
        MediaItem(
            id = id, type = "Movie", title = title, subtitle = sub, overview = overview, meta = meta,
            cardImage = art(id, colors.first, colors.second, colors.third, 640, 360),
            backdrop = art(id, colors.first, colors.second, colors.third),
            logo = null, progress = progress, positionMs = 1_000,
        )

    private fun sampleData(weather: Weather? = null): HomeData {
        val cw = listOf(
            media("m1", "The Long Orbit", "S2 E4 · Perihelion", "S2 E4 · Perihelion   52m   TV-14   ★ 8.4",
                "A salvage crew drifting past Neptune picks up a signal that shouldn't exist, and has to decide whether answering it is worth the fuel to get home.",
                Triple(0xFF0E2A47, 0xFF04070F, 0x88FF8A3D), 0.62f),
            media("m2", "Harbor Lights", "2023", "2023   1h 48m   PG-13   ★ 7.6",
                "A lighthouse keeper's daughter returns to the coastal town she left a decade ago.",
                Triple(0xFF3B1D2E, 0xFF0A0610, 0x99FFC46B), 0.25f),
            media("m3", "Northern Line", "S1 E7 · Last Train", "S1 E7   44m   TV-MA   ★ 8.1",
                "Night shift on the city's oldest subway line.", Triple(0xFF0B3B3A, 0xFF031110, 0x8857E3C8), 0.8f),
            media("m4", "Paper Kingdoms", "2021", "2021   2h 6m   PG   ★ 7.2",
                "Two rival origami artists.", Triple(0xFF4A2C0E, 0xFF120803, 0x88FFD08A), 0.4f),
            media("m5", "Static Bloom", "S3 E1", "S3 E1   38m", "Pirate radio in 1979.", Triple(0xFF2A1250, 0xFF08041A, 0x88D17BFF), 0.1f),
        )
        val latest = listOf(
            media("l1", "Glass Valley", "2024", "2024   1h 57m", "", Triple(0xFF173A1B, 0xFF040A05, 0x88B7FF7A)),
            media("l2", "Undertow", "2024", "2024   1h 41m", "", Triple(0xFF0A2540, 0xFF020812, 0x884FC3FF)),
            media("l3", "The Cartographer", "2023", "2023", "", Triple(0xFF40220A, 0xFF100803, 0x88FF9F4F)),
            media("l4", "Low Tide", "2022", "2022", "", Triple(0xFF2D2D35, 0xFF0A0A0D, 0x88FFFFFF)),
            media("l5", "Ember & Ash", "2024", "2024", "", Triple(0xFF4A0E0E, 0xFF120303, 0x88FF5A3D)),
        )
        fun entity(id: String, state: String, name: String, extra: Map<String, String> = emptyMap()) =
            HaEntity(id, state, JsonObject((mapOf("friendly_name" to name) + extra).mapValues { JsonPrimitive(it.value) }))
        return HomeData(
            apps = sampleApps.map { it.first },
            appsLoaded = true,
            continueWatching = cw,
            nextUp = cw.drop(2),
            recentlyAdded = latest,
            featured = listOf(cw[0]),
            haStates = listOf(
                entity("light.living_room", "on", "Living room"),
                entity("light.kitchen", "off", "Kitchen"),
                entity("scene.movie_time", "unknown", "Movie time"),
                entity("cover.blinds", "closed", "Blinds"),
                entity("sensor.temp", "21.5", "Temperature", mapOf("unit_of_measurement" to "°C")),
            ).associateBy { it.entityId },
            weather = weather,
        )
    }

    private fun sampleSettings(layout: LayoutStyle, wallpaper: Wallpaper = Wallpaper.MIDNIGHT) = LauncherSettings(
        layout = layout,
        wallpaper = wallpaper,
        favorites = sampleApps.take(7).map { it.first.packageName },
        favoritesInitialized = true,
        jellyfin = JellyfinConfig(serverUrl = "http://jf", userId = "u", accessToken = "t", userName = "Sam", serverName = "Home"),
        homeAssistant = HomeAssistantConfig(
            url = "http://ha", token = "t",
            entities = listOf("light.living_room", "light.kitchen", "scene.movie_time", "cover.blinds", "sensor.temp"),
        ),
    )

    private val noActions = object : HomeActions {
        override fun launchApp(app: AppInfo) {}
        override fun showAppMenu(app: AppInfo) {}
        override fun openMedia(item: MediaItem, play: Boolean) {}
        override fun showMediaMenu(item: MediaItem) {}
        override fun activateEntity(entity: HaEntity) {}
        override fun moveFavorite(pkg: String, delta: Int) {}
        override fun openSettings() {}
        override fun openAllApps(pickFavorites: Boolean) {}
    }

    @Composable
    private fun Home(settings: LauncherSettings) {
        LauncherTheme(settings.accent) {
            HomeScreen(settings, sampleData(), repo, null, {}, emptyFlow(), noActions)
        }
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun down(times: Int) {
        repeat(times) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            rule.mainClock.advanceTimeBy(600)
        }
    }

    @Test fun shelf_apps() {
        rule.setContent { Home(sampleSettings(LayoutStyle.SHELF)) }
        settle()
        rule.onRoot().captureRoboImage(File(outDir, "1_shelf_apps.png").path)
    }

    @Test fun shelf_scrolled() {
        rule.setContent { Home(sampleSettings(LayoutStyle.SHELF)) }
        settle(); down(1); settle()
        rule.onRoot().captureRoboImage(File(outDir, "2_shelf_continue_watching.png").path)
    }

    @Test fun home_assistant_row() {
        rule.setContent { Home(sampleSettings(LayoutStyle.SHELF, Wallpaper.OCEAN)) }
        settle(); down(4); settle()
        rule.onRoot().captureRoboImage(File(outDir, "5_home_assistant.png").path)
    }

    private fun press(key: Key, times: Int = 1) {
        repeat(times) {
            rule.onRoot().performKeyInput { pressKey(key) }
            rule.mainClock.advanceTimeBy(600)
        }
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    @Test fun spotlight() {
        rule.setContent { Home(sampleSettings(LayoutStyle.SPOTLIGHT, Wallpaper.OCEAN)) }
        settle(); press(Key.DirectionRight); settle(); shot("14_spotlight_apps")
        press(Key.DirectionDown); settle(); press(Key.DirectionRight); settle(); shot("15_spotlight_watch")
        press(Key.DirectionDown); settle(); shot("16_spotlight_home")
    }

    @Test fun editorial() {
        rule.setContent { Home(sampleSettings(LayoutStyle.EDITORIAL)) }
        settle(); shot("17_editorial")
        press(Key.DirectionLeft); settle(); shot("18_editorial_lead")
    }

    private fun weatherShot(name: String, weather: Weather, backdrops: Boolean) {
        val settings = sampleSettings(LayoutStyle.SHELF).copy(mediaBackdrops = backdrops)
        rule.setContent {
            LauncherTheme(settings.accent) {
                HomeScreen(settings, sampleData(weather), repo, null, {}, emptyFlow(), noActions)
            }
        }
        settle(); shot(name)
    }

    @Test fun weather_rain_night() = weatherShot("21_weather_rain", WeatherClient.fromWmo(63, isNight = true, temperature = 9), backdrops = false)
    @Test fun weather_snow() = weatherShot("22_weather_snow", WeatherClient.fromWmo(73, isNight = false, temperature = -3), backdrops = false)
    @Test fun weather_clear_artwork() = weatherShot("23_weather_clear_artwork", WeatherClient.fromWmo(0, isNight = false, temperature = 24), backdrops = true)

    @Test fun settings_panel() {
        val vm = LauncherViewModel(ctx)
        val settings = sampleSettings(LayoutStyle.SHELF)
        rule.setContent {
            LauncherTheme(settings.accent) {
                HomeScreen(settings, sampleData(), repo, null, {}, emptyFlow(), noActions)
                SettingsPanel(vm, settings, sampleData(), onClose = {}, onPickFavorites = {})
            }
        }
        settle()
        captureScreenRoboImage(File(outDir, "6_settings.png").path)
    }

    @Test fun ambient_screen() {
        val settings = sampleSettings(LayoutStyle.SHELF)
        val data = sampleData(WeatherClient.fromWmo(2, isNight = true, temperature = 7))
        rule.setContent {
            LauncherTheme(settings.accent) {
                com.tvhomescreen.ambient.AmbientScreen(settings, data.weather, emptyList(), androidx.compose.ui.Modifier.fillMaxSize())
            }
        }
        settle(); shot("24_ambient")
    }

    private val sampleForecast = run {
        val now = java.time.LocalDateTime.now().withMinute(0).withSecond(0).withNano(0)
        val kinds = listOf(WeatherKind.RAIN, WeatherKind.RAIN, WeatherKind.CLOUDY, WeatherKind.PARTLY_CLOUDY, WeatherKind.CLEAR, WeatherKind.CLEAR)
        com.tvhomescreen.weather.Forecast(
            hours = kinds.mapIndexed { i, k ->
                com.tvhomescreen.weather.HourForecast(now.plusHours(i * 2L), k, isNight = false, temperature = 8 + i, precipitation = listOf(80, 60, 20, 0, 0, 0)[i])
            },
            days = listOf(
                Triple(WeatherKind.RAIN, 4 to 12, 80), Triple(WeatherKind.CLOUDY, 2 to 9, 20),
                Triple(WeatherKind.SNOW, -3 to 3, 60), Triple(WeatherKind.CLEAR, -1 to 7, 0),
            ).mapIndexed { i, (k, t, p) ->
                com.tvhomescreen.weather.DayForecast(java.time.LocalDate.now().plusDays(i.toLong()), k, t.second, t.first, p)
            },
        )
    }

    @Test fun forecast_dialog() {
        val settings = sampleSettings(LayoutStyle.SHELF)
        val weather = WeatherClient.fromWmo(61, isNight = false, temperature = 9).copy(place = "Springfield")
        rule.setContent {
            LauncherTheme(settings.accent) {
                HomeScreen(settings, sampleData(weather), repo, null, {}, emptyFlow(), noActions)
                com.tvhomescreen.ui.home.ForecastDialog(weather, "Springfield", { Result.success(sampleForecast) }, {})
            }
        }
        settle()
        captureScreenRoboImage(File(outDir, "25_forecast.png").path)
    }

    private fun controlShot(name: String, entity: HaEntity) {
        val settings = sampleSettings(LayoutStyle.SHELF)
        rule.setContent {
            LauncherTheme(settings.accent) {
                HomeScreen(settings, sampleData(), repo, null, {}, emptyFlow(), noActions)
                com.tvhomescreen.ui.home.EntityControlDialog(entity, {}, {}, {}, {})
            }
        }
        settle()
        captureScreenRoboImage(File(outDir, "$name.png").path)
    }

    @Test fun light_control() = controlShot("26_light", AppJson.decodeFromString(
        """{"entity_id":"light.living_room","state":"on","attributes":{"friendly_name":"Living room","brightness":166,"supported_color_modes":["brightness"]}}""",
    ))

    @Test fun thermostat_control() = controlShot("27_thermostat", AppJson.decodeFromString(
        """{"entity_id":"climate.hallway","state":"heat","attributes":{"friendly_name":"Hallway","temperature":21,"current_temperature":19.5,
           "target_temp_step":0.5,"min_temp":7,"max_temp":30,"hvac_action":"heating","hvac_modes":["off","heat","cool","auto"]}}""",
    ))

    private fun withProfiles(s: LauncherSettings) = s.withDefaultProfile("p1").let { one ->
        one.copy(profiles = one.profiles.map { it.copy(name = "Alex") } + listOf(
            com.tvhomescreen.data.Profile("p2", "Sam", 1),
            com.tvhomescreen.data.Profile("p3", "Kids", 2, icon = com.tvhomescreen.data.ProfileIcon.CHILD),
        ))
    }

    @Test fun profile_picker() {
        val settings = withProfiles(sampleSettings(LayoutStyle.SHELF))
        rule.setContent {
            LauncherTheme(settings.accent) {
                com.tvhomescreen.ui.home.ProfilePicker(settings, {}, {})
            }
        }
        settle()
        captureScreenRoboImage(File(outDir, "28_profiles.png").path)
    }

    @Test fun drawer() {
        val settings = withProfiles(sampleSettings(LayoutStyle.SHELF))
        var settingsOpened = 0
        val actions = object : HomeActions by noActions {
            override val profileAvatar get() = com.tvhomescreen.ui.home.Avatar("Alex", 0, null)
            override val updateAvailable get() = true
            override fun openSettings() { settingsOpened++ }
        }
        rule.setContent {
            LauncherTheme(settings.accent) {
                HomeScreen(settings, sampleData(WeatherClient.fromWmo(2, isNight = false, temperature = 14)), repo, null, {}, emptyFlow(), actions)
            }
        }
        settle(); shot("29_top_bar")
        // Left from the first app: nothing further left, so the drawer opens.
        press(Key.DirectionLeft); settle(); shot("29b_drawer")
        // Right closes it and the first app is highlighted again.
        press(Key.DirectionRight); settle(); shot("29c_drawer_closed")
        // Open again, go down to Settings and pick it.
        press(Key.DirectionLeft); press(Key.DirectionDown, 2); press(Key.DirectionCenter); settle()
        org.junit.Assert.assertEquals(1, settingsOpened)
    }

    private fun setupShot(name: String, keys: List<Key> = emptyList(), fresh: Boolean = false) {
        val vm = LauncherViewModel(ctx)
        val settings = if (fresh) sampleSettings(LayoutStyle.SHELF).copy(setupDone = false)
            else withProfiles(sampleSettings(LayoutStyle.SHELF)).copy(setupDone = false)
        rule.setContent {
            LauncherTheme(settings.accent) { com.tvhomescreen.ui.setup.SetupScreen(vm, settings, onSignInJellyfin = {}) }
        }
        settle()
        keys.forEach { press(it); settle() }
        shot(name)
    }

    @Test fun setup_welcome() = setupShot("30_setup_welcome")
    @Test fun setup_fresh_people() = setupShot("30b_setup_fresh_people", listOf(Key.Enter), fresh = true)
    @Test fun setup_people() = setupShot("31_setup_people", listOf(Key.Enter))
    @Test fun setup_edit_person() = setupShot("32_setup_edit_person", listOf(Key.Enter, Key.DirectionDown, Key.Enter))
    @Test fun setup_admin() = setupShot("33_setup_admin", listOf(Key.Enter, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.Enter))

    private fun settingsShot(name: String, keys: List<Key>) {
        val vm = LauncherViewModel(ctx)
        val settings = withProfiles(sampleSettings(LayoutStyle.SHELF)).copy(adminPin = "1234")
        rule.setContent {
            LauncherTheme(settings.accent) {
                HomeScreen(settings, sampleData(), repo, null, {}, emptyFlow(), noActions)
                SettingsPanel(vm, settings, sampleData(), onClose = {}, onPickFavorites = {})
            }
        }
        settle()
        keys.forEach { k -> rule.onAllNodes(androidx.compose.ui.test.isRoot())[1].performKeyInput { pressKey(k) }; rule.mainClock.advanceTimeBy(600); settle() }
        captureScreenRoboImage(File(outDir, "$name.png").path)
    }

    private val down8 = List(8) { Key.DirectionDown }
    @Test fun settings_main_profiles() = settingsShot("34_settings_profiles", down8)
    @Test fun settings_admin() = settingsShot("35_settings_admin", down8 + Key.Enter)
    @Test fun settings_edit_profile() = settingsShot("36_settings_edit_profile", listOf(Key.Enter))
}
