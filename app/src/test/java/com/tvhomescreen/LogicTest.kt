package com.tvhomescreen

import com.tvhomescreen.data.AppJson
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.LayoutStyle
import com.tvhomescreen.data.SectionType
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.homeassistant.HomeAssistantClient
import com.tvhomescreen.jellyfin.BaseItem
import com.tvhomescreen.jellyfin.ItemsResult
import com.tvhomescreen.jellyfin.JellyfinClient
import com.tvhomescreen.jellyfin.toMediaItem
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
        val s = LauncherSettings(layout = LayoutStyle.CINEMATIC, favorites = listOf("a", "b"), hidden = setOf("c"))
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
}
