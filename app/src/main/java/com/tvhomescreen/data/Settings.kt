package com.tvhomescreen.data

import kotlinx.serialization.Serializable

/**
 * The home screen layouts. Settings saved with a layout that has since been removed load as
 * SHELF (the JSON decoder coerces unknown values to the default).
 */
@Serializable
enum class LayoutStyle(val title: String, val description: String) {
    SHELF("Shelf", "Apple TV-inspired. The featured movie or show on top, and one row at a time below."),
    SPOTLIGHT("Spotlight", "One big carousel in the middle. Up and down switch between Apps, Watch and Home."),
    EDITORIAL("Editorial", "A newspaper front page: your show is the headline, apps are a typeset list."),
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
    /**
     * False only on a brand-new install (see SettingsStore) until the first-launch setup finishes.
     * Settings saved by older versions don't have it, so they count as set up.
     */
    val setupDone: Boolean = true,
    /** The profile that manages the TV: adds and removes profiles and changes shared settings. */
    val adminProfileId: String = "",
    /** Asked before switching to the admin profile ("" = none). Keeps kids out; it isn't real security. */
    val adminPin: String = "",
) {
    val activeProfile: Profile? get() = profiles.firstOrNull { it.id == activeProfileId }

    val adminProfile: Profile? get() = profiles.firstOrNull { it.id == adminProfileId }

    /** Whether the profile in use manages profiles and shared settings. */
    val isAdmin: Boolean get() = adminProfile == null || activeProfileId == adminProfileId

    /** Whether the profile in use may change its own settings. */
    val canChangeSettings: Boolean get() = isAdmin || activeProfile?.canChangeSettings != false

    /** What belongs to the active profile, as it is right now. */
    fun snapshot() = ProfileData(layout, wallpaper, mediaBackdrops, accent, tileSize, labels, showClock, sections,
        favorites, favoritesInitialized, hidden, jellyfin, weather.show, weather.background, weather.unit, ambient)

    /** A profile's settings, current even for the active one. */
    fun dataOf(p: Profile): ProfileData = if (p.id == activeProfileId) snapshot() else p.data

    private fun load(d: ProfileData) = copy(layout = d.layout, wallpaper = d.wallpaper, mediaBackdrops = d.mediaBackdrops,
        accent = d.accent, tileSize = d.tileSize, labels = d.labels, showClock = d.showClock, sections = d.sections,
        favorites = d.favorites, favoritesInitialized = d.favoritesInitialized, hidden = d.hidden, jellyfin = d.jellyfin,
        weather = weather.copy(show = d.weatherShow, background = d.weatherBackground, unit = d.tempUnit), ambient = d.ambient)

    /** Changes one profile's settings, whether or not it is the one in use. */
    fun updateData(id: String, transform: (ProfileData) -> ProfileData): LauncherSettings =
        if (id == activeProfileId) load(transform(snapshot()))
        else copy(profiles = profiles.map { if (it.id == id) it.copy(data = transform(it.data)) else it })

    fun updateProfile(id: String, transform: (Profile) -> Profile): LauncherSettings =
        copy(profiles = profiles.map { if (it.id == id) transform(it) else it })

    /** Saves the active profile's settings into its entry and loads [id]'s. */
    fun switchTo(id: String): LauncherSettings {
        val target = profiles.firstOrNull { it.id == id } ?: return this
        if (id == activeProfileId) return this
        val saved = profiles.map { if (it.id == activeProfileId) it.copy(data = snapshot()) else it }
        return copy(profiles = saved, activeProfileId = id).load(target.data)
    }

    /**
     * Settings saved before profiles existed become the first profile, and settings saved
     * before there was an admin make the first profile the admin.
     */
    fun withDefaultProfile(id: String): LauncherSettings {
        val withProfile = if (profiles.isNotEmpty() && activeProfile != null) this
        else copy(
            profiles = listOf(Profile(id, jellyfin.userName.ifBlank { "Me" }, 0, data = snapshot())),
            activeProfileId = id,
        )
        return if (withProfile.adminProfile != null) withProfile
        else withProfile.copy(adminProfileId = withProfile.profiles.first().id)
    }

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
    // Where the weather comes from is shared; how each person likes to see it isn't.
    val weatherShow: Boolean = true,
    val weatherBackground: Boolean = true,
    val tempUnit: TempUnit = TempUnit.AUTO,
    val ambient: AmbientConfig = AmbientConfig(),
)

/** The picture on a profile's avatar. */
@Serializable
enum class ProfileIcon(val title: String) {
    /** The first letter of the name, replaced by the Jellyfin user picture when there is one. */
    INITIAL("Initial"),
    STAR("Star"),
    HEART("Heart"),
    SMILE("Smile"),
    PET("Paw"),
    GAMES("Games"),
    SPORTS("Ball"),
    MUSIC("Music"),
    MOVIE("Film"),
    ROCKET("Rocket"),
    NATURE("Leaf"),
    CHILD("Little one"),
}

@Serializable
data class Profile(
    val id: String,
    val name: String,
    /** Index into [ProfileColors]. */
    val color: Int = 0,
    val icon: ProfileIcon = ProfileIcon.INITIAL,
    /** Set by the admin: off keeps this profile out of the settings, for example for kids. */
    val canChangeSettings: Boolean = true,
    /** This profile's settings while another profile is active; stale while it is active. */
    val data: ProfileData = ProfileData(),
)

const val MaxProfiles = 6

val ProfileColors = listOf(
    0xFF4C8DFF, 0xFFFF6B9A, 0xFF2DD4BF, 0xFFFFB547, 0xFFA77BFF, 0xFFFF7A45,
    0xFF34C759, 0xFFFF453A, 0xFF5AC8FA, 0xFFFFD60A, 0xFFBF5AF2, 0xFF8E8E93,
)

/** The starting look and household choices made in the first-launch setup. */
data class SetupLook(
    val layout: LayoutStyle = LayoutStyle.SHELF,
    val wallpaper: Wallpaper = Wallpaper.MIDNIGHT,
    val accent: Accent = Accent.WHITE,
    val unit: TempUnit = TempUnit.AUTO,
    val clock: Boolean = true,
    val idleMinutes: Int = 5,
)
