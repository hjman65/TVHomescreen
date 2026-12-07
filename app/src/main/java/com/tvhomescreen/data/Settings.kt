package com.tvhomescreen.data

import kotlinx.serialization.Serializable

@Serializable
enum class LayoutStyle(val title: String, val description: String) {
    SHELF("Shelf", "Apple TV-inspired. A featured shelf up top that folds away as you scroll."),
    CINEMATIC("Cinematic", "Full-screen artwork that follows whatever you highlight."),
    MINIMAL("Minimal", "Just a clock and your apps on a calm gradient."),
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
) {
    val isConfigured: Boolean get() = url.isNotBlank() && token.isNotBlank()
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
) {
    /** Sections in saved order, plus any section types added in newer versions. */
    val orderedSections: List<SectionConfig>
        get() = sections + SectionType.entries
            .filter { t -> sections.none { it.type == t } }
            .map { SectionConfig(it) }
}
