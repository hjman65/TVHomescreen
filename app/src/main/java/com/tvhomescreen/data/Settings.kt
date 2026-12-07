package com.tvhomescreen.data

import kotlinx.serialization.Serializable

@Serializable
enum class LayoutStyle(val title: String, val description: String) {
    SHELF("Shelf", "Apple TV-inspired. A featured shelf up top that folds away as you scroll."),
    CINEMATIC("Cinematic", "Full-screen artwork that follows whatever you highlight."),
    MINIMAL("Minimal", "Just a clock and your apps on a calm gradient."),
    DOCK("Glass dock", "Full-screen artwork with your apps on a frosted dock along the bottom."),
    SIDEBAR("Sidebar", "A navigation rail on the left: Home, Watch, Smart home and Apps."),
    TILES("Tiles", "A mosaic: a big resume tile beside a block of your apps."),
    SPOTLIGHT("Spotlight", "One big carousel in the middle. Up and down switch between Apps, Watch and Home."),
    EDITORIAL("Editorial", "A newspaper front page: your show is the headline, apps are a typeset list."),
    GUIDE("Guide", "A cable-TV channel guide: each row is a channel, shows are blocks sized by time left."),
}

@Serializable
enum class Wallpaper(val title: String) {
    MIDNIGHT("Midnight"),
    AURORA("Aurora"),
    SUNSET("Sunset"),
    OCEAN("Ocean"),
    GRAPHITE("Graphite"),
    BLACK("Pure black"),
}

@Serializable
enum class Accent(val title: String, val argb: Long) {
    WHITE("White", 0xFFFFFFFF),
    BLUE("Blue", 0xFF4C8DFF),
    PURPLE("Purple", 0xFFA77BFF),
    TEAL("Teal", 0xFF2DD4BF),
    AMBER("Amber", 0xFFFFB547),
    PINK("Pink", 0xFFFF6B9A),
}

@Serializable
enum class TileSize(val title: String, val widthDp: Int) {
    SMALL("Small", 140),
    MEDIUM("Medium", 168),
    LARGE("Large", 204),
}

@Serializable
enum class LabelMode(val title: String) {
    ON_FOCUS("When highlighted"),
    ALWAYS("Always"),
    NEVER("Never"),
}

@Serializable
enum class SectionType(val title: String) {
    FAVORITES("Favorite apps"),
    CONTINUE_WATCHING("Continue watching"),
    NEXT_UP("Next up"),
    RECENTLY_ADDED("Recently added"),
    HOME_ASSISTANT("Home Assistant"),
    ALL_APPS("All apps"),
}

@Serializable
data class SectionConfig(val type: SectionType, val enabled: Boolean = true)

@Serializable
enum class MediaPlayer(val title: String, val packageName: String) {
    WHOLPHIN("Wholphin", "com.github.damontecres.wholphin"),
    JELLYFIN("Jellyfin for Android TV", "org.jellyfin.androidtv"),
}

@Serializable
data class JellyfinConfig(
    val serverUrl: String = "",
    val serverName: String = "",
    val serverId: String = "",
    val userId: String = "",
    val userName: String = "",
    val accessToken: String = "",
    val deviceId: String = "",
    val player: MediaPlayer = MediaPlayer.WHOLPHIN,
) {
    val isSignedIn: Boolean get() = serverUrl.isNotBlank() && accessToken.isNotBlank() && userId.isNotBlank()
}

@Serializable
data class HomeAssistantConfig(
    val url: String = "",
    val token: String = "",
    val entities: List<String> = emptyList(),
    /** Scene or script to run when playback starts from the home screen ("" = none). */
    val playScene: String = "",
    /** Scene or script to run when you come back to the home screen after playing something. */
    val homeScene: String = "",
) {
    val isConfigured: Boolean get() = url.isNotBlank() && token.isNotBlank()
}

/** The screensaver shown on the home screen after a while without remote presses. */
@Serializable
data class AmbientConfig(
    /** 0 turns it off. */
    val idleMinutes: Int = 5,
    val artwork: Boolean = true,
) {
    companion object {
        val IdleChoices = listOf(2, 5, 10, 15, 30, 0)
    }
}

@Serializable
enum class TempUnit(val title: String) {
    AUTO("Automatic"),
    CELSIUS("Celsius (°C)"),
    FAHRENHEIT("Fahrenheit (°F)"),
}

/**
 * Weather in the top bar and, optionally, as the background.
 * With no place set, the weather comes from a Home Assistant weather entity if there is one.
 */
@Serializable
data class WeatherConfig(
    val show: Boolean = true,
    val background: Boolean = true,
    val placeName: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val unit: TempUnit = TempUnit.AUTO,
) {
    val hasPlace: Boolean get() = latitude != null && longitude != null
}

val DefaultSections = listOf(
    SectionConfig(SectionType.FAVORITES),
    SectionConfig(SectionType.CONTINUE_WATCHING),
    SectionConfig(SectionType.NEXT_UP),
    SectionConfig(SectionType.RECENTLY_ADDED),
    SectionConfig(SectionType.HOME_ASSISTANT),
    SectionConfig(SectionType.ALL_APPS),
)

@Serializable
data class LauncherSettings(
    val layout: LayoutStyle = LayoutStyle.SHELF,
    val wallpaper: Wallpaper = Wallpaper.MIDNIGHT,
    val mediaBackdrops: Boolean = true,
    val accent: Accent = Accent.WHITE,
    val tileSize: TileSize = TileSize.MEDIUM,
    val labels: LabelMode = LabelMode.ON_FOCUS,
    val showClock: Boolean = true,
    val sections: List<SectionConfig> = DefaultSections,
    val favorites: List<String> = emptyList(),
    val favoritesInitialized: Boolean = false,
    val hidden: Set<String> = emptySet(),
    val jellyfin: JellyfinConfig = JellyfinConfig(),
    val homeAssistant: HomeAssistantConfig = HomeAssistantConfig(),
    val weather: WeatherConfig = WeatherConfig(),
    val ambient: AmbientConfig = AmbientConfig(),
    /** Everyone who uses this TV. The active profile's own settings live in the fields above. */
    val profiles: List<Profile> = emptyList(),
    val activeProfileId: String = "",
    /** Show "Who's watching?" when the TV wakes up (with more than one profile). */
    val askProfileOnWake: Boolean = true,
) {
    val activeProfile: Profile? get() = profiles.firstOrNull { it.id == activeProfileId }

    /** What belongs to the active profile, as it is right now. */
    fun snapshot() = ProfileData(layout, wallpaper, mediaBackdrops, accent, tileSize, labels, showClock, sections,
        favorites, favoritesInitialized, hidden, jellyfin)

    /** A profile's settings, current even for the active one. */
    fun dataOf(p: Profile): ProfileData = if (p.id == activeProfileId) snapshot() else p.data

    private fun load(d: ProfileData) = copy(layout = d.layout, wallpaper = d.wallpaper, mediaBackdrops = d.mediaBackdrops,
        accent = d.accent, tileSize = d.tileSize, labels = d.labels, showClock = d.showClock, sections = d.sections,
        favorites = d.favorites, favoritesInitialized = d.favoritesInitialized, hidden = d.hidden, jellyfin = d.jellyfin)

    /** Saves the active profile's settings into its entry and loads [id]'s. */
    fun switchTo(id: String): LauncherSettings {
        val target = profiles.firstOrNull { it.id == id } ?: return this
        if (id == activeProfileId) return this
        val saved = profiles.map { if (it.id == activeProfileId) it.copy(data = snapshot()) else it }
        return copy(profiles = saved, activeProfileId = id).load(target.data)
    }

    /** Settings saved before profiles existed become the first profile. */
    fun withDefaultProfile(id: String): LauncherSettings =
        if (profiles.isNotEmpty() && activeProfile != null) this
        else copy(
            profiles = listOf(Profile(id, jellyfin.userName.ifBlank { "Me" }, 0, snapshot())),
            activeProfileId = id,
        )

    /** Sections in saved order, plus any section types added in newer versions. */
    val orderedSections: List<SectionConfig>
        get() = sections + SectionType.entries
            .filter { t -> sections.none { it.type == t } }
            .map { SectionConfig(it) }
}

/** Everything that differs between the people using the TV. */
@Serializable
data class ProfileData(
    val layout: LayoutStyle = LayoutStyle.SHELF,
    val wallpaper: Wallpaper = Wallpaper.MIDNIGHT,
    val mediaBackdrops: Boolean = true,
    val accent: Accent = Accent.WHITE,
    val tileSize: TileSize = TileSize.MEDIUM,
    val labels: LabelMode = LabelMode.ON_FOCUS,
    val showClock: Boolean = true,
    val sections: List<SectionConfig> = DefaultSections,
    val favorites: List<String> = emptyList(),
    val favoritesInitialized: Boolean = false,
    val hidden: Set<String> = emptySet(),
    val jellyfin: JellyfinConfig = JellyfinConfig(),
)

@Serializable
data class Profile(
    val id: String,
    val name: String,
    /** Index into [ProfileColors]. */
    val color: Int = 0,
    /** This profile's settings while another profile is active; stale while it is active. */
    val data: ProfileData = ProfileData(),
)

val ProfileColors = listOf(0xFF4C8DFF, 0xFFFF6B9A, 0xFF2DD4BF, 0xFFFFB547, 0xFFA77BFF, 0xFFFF7A45)
