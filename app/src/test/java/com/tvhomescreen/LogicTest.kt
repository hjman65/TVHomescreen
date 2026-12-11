package com.tvhomescreen

import com.tvhomescreen.data.AppJson
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.LayoutStyle
import com.tvhomescreen.data.SectionType
import com.tvhomescreen.home.HomeButtonService
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.homeassistant.HomeAssistantClient
import com.tvhomescreen.jellyfin.BaseItem
import com.tvhomescreen.jellyfin.ItemsResult
import com.tvhomescreen.jellyfin.JellyfinClient
import com.tvhomescreen.jellyfin.toMediaItem
import com.tvhomescreen.jellyfin.toMediaItems
import com.tvhomescreen.weather.WeatherClient
import com.tvhomescreen.weather.WeatherKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    @Test fun jellyfinUrlsAreNormalized() {
        assertEquals("http://192.168.1.10:8096", JellyfinClient.normalizeUrl("192.168.1.10"))
        assertEquals("http://nas:9000", JellyfinClient.normalizeUrl("nas:9000/"))
        assertEquals("https://jf.example.com", JellyfinClient.normalizeUrl(" https://jf.example.com/ "))
        assertEquals("http://homeassistant.local:8123", HomeAssistantClient.normalizeUrl("homeassistant.local"))
    }

    @Test fun episodeFromResumeIsMapped() {
        val json = """
        {"Items":[{"Id":"ep1","Name":"Perihelion","Type":"Episode","SeriesName":"The Long Orbit","SeriesId":"s1",
          "ParentIndexNumber":2,"IndexNumber":4,"RunTimeTicks":31200000000,"OfficialRating":"TV-14",
          "ImageTags":{"Primary":"p1"},"ParentThumbItemId":"s1","ParentThumbImageTag":"t1",
          "ParentBackdropItemId":"s1","ParentBackdropImageTags":["b1"],"ParentLogoItemId":"s1","ParentLogoImageTag":"l1",
          "UserData":{"PlaybackPositionTicks":12000000000,"PlayedPercentage":38.5,"Played":false},
          "SomethingNew":{"nested":true}}]}
        """.trimIndent()
        val item = AppJson.decodeFromString<ItemsResult>(json).items.single().toMediaItem("http://jf")
        assertEquals("The Long Orbit", item.title)
        assertEquals("S2 E4 · Perihelion", item.subtitle)
        assertEquals("http://jf/Items/s1/Images/Thumb?maxWidth=640&quality=90&tag=t1", item.cardImage)
        assertEquals("http://jf/Items/s1/Images/Backdrop?maxWidth=1920&quality=90&tag=b1", item.backdrop)
        assertEquals("http://jf/Items/s1/Images/Logo?maxWidth=800&quality=90&tag=l1", item.logo)
        assertEquals(1_200_000L, item.positionMs)
        assertEquals(0.385f, item.progress!!, 0.001f)
        assertTrue(item.meta.contains("52m"))
    }

    @Test fun latestIsAPlainArray() {
        val json = """[{"Id":"m1","Name":"Harbor Lights","Type":"Movie","ProductionYear":2023,"BackdropImageTags":["b"]}]"""
        val item = AppJson.decodeFromString<List<BaseItem>>(json).single().toMediaItem("http://jf")
        assertEquals("2023", item.subtitle)
        assertEquals(null, item.progress)
        assertTrue(item.cardImage!!.contains("/Images/Backdrop"))
    }

    @Test fun settingsSurviveRoundTripAndUnknownFields() {
        val s = LauncherSettings(layout = LayoutStyle.SPOTLIGHT, favorites = listOf("a", "b"), hidden = setOf("c"))
        val back = AppJson.decodeFromString<LauncherSettings>(AppJson.encodeToString(LauncherSettings.serializer(), s))
        assertEquals(s, back)
        // Older saved settings missing newer sections still show every row type.
        val old = AppJson.decodeFromString<LauncherSettings>("""{"sections":[{"type":"FAVORITES"}],"futureField":1}""")
        assertEquals(SectionType.entries.toList(), old.orderedSections.map { it.type })
    }

    @Test fun homeAssistantEntities() {
        val json = """{"entity_id":"light.kitchen","state":"on","attributes":{"friendly_name":"Kitchen","brightness":200}}"""
        val e = AppJson.decodeFromString<HaEntity>(json)
        assertEquals("Kitchen", e.name)
        assertTrue(e.isOn && e.isActionable)
        val sensor = AppJson.decodeFromString<HaEntity>(
            """{"entity_id":"sensor.temp","state":"21.5","attributes":{"unit_of_measurement":"°C"}}"""
        )
        assertEquals("21.5 °C", sensor.displayState)
        assertFalse(sensor.isActionable)
    }

    @Test fun weatherCodesMapToSkies() {
        assertEquals(WeatherKind.CLEAR, WeatherClient.fromWmo(0, isNight = false, temperature = 20).kind)
        assertEquals(WeatherKind.FOG, WeatherClient.fromWmo(45, false, null).kind)
        val heavy = WeatherClient.fromWmo(65, isNight = true, temperature = 9)
        assertEquals(WeatherKind.RAIN, heavy.kind)
        assertEquals("Heavy rain", heavy.description)
        assertTrue(heavy.isNight && heavy.intensity == 1f)
        assertEquals(WeatherKind.SNOW, WeatherClient.fromWmo(73, false, -2).kind)
        assertEquals(WeatherKind.STORM, WeatherClient.fromWmo(95, false, 18).kind)
    }

    @Test fun weatherFromHomeAssistant() {
        fun e(json: String) = AppJson.decodeFromString<HaEntity>(json)
        val states = listOf(
            e("""{"entity_id":"weather.forecast_home","state":"rainy","attributes":{"temperature":11.6}}"""),
            e("""{"entity_id":"sun.sun","state":"below_horizon"}"""),
        ).associateBy { it.entityId }
        val w = WeatherClient.fromHomeAssistant(states)!!
        assertEquals(WeatherKind.RAIN, w.kind)
        assertEquals(12, w.temperature)
        assertTrue(w.isNight)
        assertEquals(null, WeatherClient.fromHomeAssistant(emptyMap()))
        // Settings saved before weather existed still load, with weather on.
        assertTrue(AppJson.decodeFromString<LauncherSettings>("""{"layout":"SHELF"}""").weather.show)
    }

    @Test fun openMeteoForecast() {
        val json = """{"utc_offset_seconds":0,
            "hourly":{"time":["2026-12-06T09:00","2026-12-06T10:00","2026-12-06T11:00","2026-12-06T12:00","2026-12-06T13:00"],
              "temperature_2m":[1.2,2.6,3.4,4.5,5.0],"weather_code":[61,61,3,0,0],"precipitation_probability":[80,70,20,0,0],"is_day":[1,1,1,1,1]},
            "daily":{"time":["2026-12-06","2026-12-07"],"weather_code":[61,71],"temperature_2m_max":[5.4,1.0],"temperature_2m_min":[-1.6,-4.2],
              "precipitation_probability_max":[80,60]}}"""
        val f = com.tvhomescreen.weather.parseOpenMeteoForecast(json, java.time.LocalDateTime.parse("2026-12-06T10:20"))
        // Past hours are dropped.
        assertEquals(listOf(10, 11, 12, 13), f.hours.map { it.time.hour })
        assertEquals(4, f.hoursOn(java.time.LocalDate.parse("2026-12-06")).size)
        assertEquals(0, f.hoursOn(java.time.LocalDate.parse("2026-12-07")).size)
        assertEquals(WeatherKind.RAIN, f.hours[0].kind)
        assertEquals(3, f.hours[0].temperature)
        assertEquals(2, f.days.size)
        assertEquals(WeatherKind.SNOW, f.days[1].kind)
        assertEquals(-2, f.days[0].low)
        assertEquals(60, f.days[1].precipitation)
    }

    @Test fun todayRunsOnForADayAndLaterDaysAreWholeDays() {
        val start = java.time.LocalDateTime.parse("2026-12-06T23:00")
        val hours = (0L until 72L).map { com.tvhomescreen.weather.HourForecast(start.plusHours(it), WeatherKind.CLEAR, true, 1, 0) }
        val f = com.tvhomescreen.weather.Forecast(hours, emptyList())
        assertEquals(24, f.hoursOn(start.toLocalDate()).size)
        assertEquals((0..23).toList(), f.hoursOn(start.toLocalDate().plusDays(1)).map { it.time.hour })
    }

    @Test fun releaseTagsGiveVersionCodes() {
        assertEquals(42, com.tvhomescreen.update.Updater.versionCodeOf("v0.2.42"))
        assertEquals(7, com.tvhomescreen.update.Updater.versionCodeOf("0.2.7"))
        assertEquals(null, com.tvhomescreen.update.Updater.versionCodeOf("latest"))
    }

    @Test fun entityControls() {
        fun e(json: String) = AppJson.decodeFromString<HaEntity>(json)
        val dim = e("""{"entity_id":"light.lamp","state":"on","attributes":{"brightness":128,"supported_color_modes":["brightness"]}}""")
        val plain = e("""{"entity_id":"light.strip","state":"on","attributes":{"supported_color_modes":["onoff"]}}""")
        val thermostat = e("""{"entity_id":"climate.hall","state":"heat","attributes":{"hvac_modes":["off","heat"]}}""")
        assertTrue(dim.hasControls)
        assertEquals(50, dim.brightnessPercent)
        assertFalse(plain.hasControls)
        assertTrue(thermostat.hasControls)
        assertEquals(listOf("off", "heat"), thermostat.attrList("hvac_modes"))
    }

    @Test fun profilesKeepTheirOwnSettings() {
        val jf = com.tvhomescreen.data.JellyfinConfig(serverUrl = "http://jf", userId = "alex", accessToken = "t1", userName = "Alex")
        // Settings saved before profiles existed become the first profile, named after the Jellyfin user.
        val old = LauncherSettings(favorites = listOf("a.app"), favoritesInitialized = true, jellyfin = jf, layout = LayoutStyle.EDITORIAL)
        val one = old.withDefaultProfile("p1")
        assertEquals("Alex", one.activeProfile!!.name)
        assertEquals(one, one.withDefaultProfile("other")) // only once

        val sam = com.tvhomescreen.data.Profile("p2", "Sam", 1, data = com.tvhomescreen.data.ProfileData(
            jellyfin = jf.copy(userId = "sam", accessToken = "t2", userName = "Sam"), favorites = listOf("b.app")))
        val onSam = one.copy(profiles = one.profiles + sam).switchTo("p2")
        assertEquals("sam", onSam.jellyfin.userId)
        assertEquals(listOf("b.app"), onSam.favorites)
        assertEquals(LayoutStyle.SHELF, onSam.layout)

        // Changes made while Sam is active stay with Sam; Alex comes back exactly as left.
        val back = onSam.copy(favorites = listOf("b.app", "c.app")).switchTo("p1")
        assertEquals("alex", back.jellyfin.userId)
        assertEquals(listOf("a.app"), back.favorites)
        assertEquals(LayoutStyle.EDITORIAL, back.layout)
        assertEquals(listOf("b.app", "c.app"), back.dataOf(back.profiles[1]).favorites)
        // Shared settings don't move.
        assertEquals(back.homeAssistant, one.homeAssistant)
        assertEquals(back, back.switchTo("missing"))
    }

    @Test fun adminAndFirstLaunchSetup() {
        // Settings saved by older versions count as set up; the first profile becomes the admin.
        val old = AppJson.decodeFromString<LauncherSettings>("""{"layout":"MINIMAL"}""")
        assertTrue(old.setupDone)
        val one = old.withDefaultProfile("p1")
        assertEquals("p1", one.adminProfileId)
        assertTrue(one.isAdmin)

        val two = one.copy(profiles = one.profiles + com.tvhomescreen.data.Profile("p2", "Sam", 1, canChangeSettings = false))
        val onSam = two.switchTo("p2")
        assertFalse(onSam.isAdmin)
        assertFalse(onSam.canChangeSettings)
        assertTrue(onSam.switchTo("p1").canChangeSettings)
        // An admin that was removed somehow falls back to the first profile.
        assertEquals("p1", two.copy(adminProfileId = "gone").withDefaultProfile("x").adminProfileId)
    }

    @Test fun weatherDisplayAndScreensaverArePerProfile() {
        val base = LauncherSettings(weather = com.tvhomescreen.data.WeatherConfig(placeName = "Oslo", latitude = 59.9, longitude = 10.7))
            .withDefaultProfile("p1")
        val two = base.copy(profiles = base.profiles + com.tvhomescreen.data.Profile("p2", "Sam", 2, data = com.tvhomescreen.data.ProfileData(
            weatherBackground = false, tempUnit = com.tvhomescreen.data.TempUnit.FAHRENHEIT,
            ambient = com.tvhomescreen.data.AmbientConfig(idleMinutes = 0))))
        val onSam = two.switchTo("p2")
        assertFalse(onSam.weather.background)
        assertEquals(com.tvhomescreen.data.TempUnit.FAHRENHEIT, onSam.weather.unit)
        assertEquals(0, onSam.ambient.idleMinutes)
        assertEquals("Oslo", onSam.weather.placeName) // the place is shared
        val back = onSam.switchTo("p1")
        assertTrue(back.weather.background)
        assertEquals(5, back.ambient.idleMinutes)

        // The admin can change another profile's settings without switching to it.
        val edited = back.updateData("p2") { it.copy(showClock = false) }
        assertTrue(edited.showClock)
        assertFalse(edited.switchTo("p2").showClock)
    }

    @Test fun removedLayoutsFallBackToShelf() {
        val s = AppJson.decodeFromString<LauncherSettings>(
            """{"layout":"DOCK","profiles":[{"id":"p1","name":"Alex","data":{"layout":"GUIDE"}}],"activeProfileId":"p1"}""")
        assertEquals(LayoutStyle.SHELF, s.layout)
        assertEquals(LayoutStyle.SHELF, s.profiles[0].data.layout)
    }

    @Test fun homeButtonServiceOnlyReactsToTheStockHomeScreen() {
        val pkg = "com.google.android.apps.tv.launcherx"
        val home = "$pkg.home.HomeActivity"
        assertTrue(HomeButtonService.isStockHome(pkg, home, pkg, home))
        assertFalse(HomeButtonService.isStockHome(pkg, home, pkg, "$pkg.dashboard.DashboardActivity"))
        assertFalse(HomeButtonService.isStockHome(null, null, pkg, home)) // this app is the real home app
        assertFalse(HomeButtonService.isStockHome("android", "R", "android", "R")) // Android asking which one to use
    }

    @Test fun homeButtonServiceIsFoundInTheEnabledList() {
        val cls = "com.tvhomescreen.home.HomeButtonService"
        fun on(list: String?) = HomeButtonService.listsService(list, "com.tvhomescreen", cls)
        assertTrue(on("flar2.homebutton/a.i:com.tvhomescreen/$cls"))
        assertTrue(on("com.tvhomescreen/.home.HomeButtonService"))
        assertFalse(on("flar2.homebutton/a.i"))
        assertFalse(on(""))
        assertFalse(on(null))
    }

    @Test fun itemsJellyfinListsTwiceAppearOnce() {
        val items = listOf(BaseItem("a", "One"), BaseItem("b", "Two"), BaseItem("a", "One")).toMediaItems("http://jf")
        assertEquals(listOf("a", "b"), items.map { it.id })
    }

    @Test fun movingATileSkipsOnesThatAreNotShown() {
        val list = listOf("a", "gone", "b", "c")
        val shown = setOf("a", "b", "c")
        assertEquals(listOf("gone", "b", "a", "c"), movedAmong(list, "a", 1, shown))
        assertEquals(listOf("b", "a", "gone", "c"), movedAmong(list, "b", -1, shown))
        assertEquals(list, movedAmong(list, "a", -1, shown)) // already first
        assertEquals(list, movedAmong(list, "c", 1, shown)) // already last
    }
}
