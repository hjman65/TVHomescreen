package com.tvhomescreen.jellyfin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PublicSystemInfo(
    @SerialName("ServerName") val serverName: String? = null,
    @SerialName("Version") val version: String? = null,
    @SerialName("Id") val id: String? = null,
)

@Serializable
data class JfUser(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
)

@Serializable
data class AuthResult(
    @SerialName("User") val user: JfUser,
    @SerialName("AccessToken") val accessToken: String,
    @SerialName("ServerId") val serverId: String? = null,
)

@Serializable
data class QuickConnectResult(
    @SerialName("Secret") val secret: String,
    @SerialName("Code") val code: String? = null,
    @SerialName("Authenticated") val authenticated: Boolean = false,
)

@Serializable
data class UserData(
    @SerialName("PlaybackPositionTicks") val positionTicks: Long = 0,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
    @SerialName("Played") val played: Boolean = false,
)

@Serializable
data class BaseItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("ParentIndexNumber") val seasonNumber: Int? = null,
    @SerialName("IndexNumber") val episodeNumber: Int? = null,
    @SerialName("ProductionYear") val year: Int? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("CommunityRating") val communityRating: Double? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String>? = null,
    @SerialName("BackdropImageTags") val backdropTags: List<String>? = null,
    @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropTags: List<String>? = null,
    @SerialName("ParentThumbItemId") val parentThumbItemId: String? = null,
    @SerialName("ParentThumbImageTag") val parentThumbTag: String? = null,
    @SerialName("ParentLogoItemId") val parentLogoItemId: String? = null,
    @SerialName("ParentLogoImageTag") val parentLogoTag: String? = null,
    @SerialName("SeriesPrimaryImageTag") val seriesPrimaryTag: String? = null,
    @SerialName("UserData") val userData: UserData? = null,
)

@Serializable
data class ItemsResult(
    @SerialName("Items") val items: List<BaseItem> = emptyList(),
)

/** UI-ready media entry with resolved image URLs. */
data class MediaItem(
    val id: String,
    val type: String,
    val title: String,
    val subtitle: String?,
    val overview: String?,
    val meta: String,
    val cardImage: String?,
    val backdrop: String?,
    val logo: String?,
    val progress: Float?,
    val positionMs: Long,
)

/** Jellyfin can list the same item twice (for example one that is in two libraries); rows need each one once. */
fun List<BaseItem>.toMediaItems(server: String): List<MediaItem> = distinctBy { it.id }.map { it.toMediaItem(server) }

fun BaseItem.toMediaItem(server: String): MediaItem {
    fun img(itemId: String, type: String, tag: String?, width: Int) =
        "$server/Items/$itemId/Images/$type?maxWidth=$width&quality=90" + (tag?.let { "&tag=$it" } ?: "")

    val isEpisode = type == "Episode"
    val tags = imageTags.orEmpty()

    val card = when {
        tags["Thumb"] != null -> img(id, "Thumb", tags["Thumb"], 640)
        parentThumbItemId != null -> img(parentThumbItemId, "Thumb", parentThumbTag, 640)
        isEpisode && tags["Primary"] != null -> img(id, "Primary", tags["Primary"], 640)
        !backdropTags.isNullOrEmpty() -> img(id, "Backdrop", backdropTags.first(), 640)
        parentBackdropItemId != null && !parentBackdropTags.isNullOrEmpty() ->
            img(parentBackdropItemId, "Backdrop", parentBackdropTags.first(), 640)
        tags["Primary"] != null -> img(id, "Primary", tags["Primary"], 640)
        else -> null
    }
    val backdrop = when {
        !backdropTags.isNullOrEmpty() -> img(id, "Backdrop", backdropTags.first(), 1920)
        parentBackdropItemId != null && !parentBackdropTags.isNullOrEmpty() ->
            img(parentBackdropItemId, "Backdrop", parentBackdropTags.first(), 1920)
        else -> null
    }
    val logo = when {
        tags["Logo"] != null -> img(id, "Logo", tags["Logo"], 800)
        parentLogoItemId != null -> img(parentLogoItemId, "Logo", parentLogoTag, 800)
        else -> null
    }

    val title = if (isEpisode) seriesName ?: name.orEmpty() else name.orEmpty()
    val subtitle = if (isEpisode) {
        val se = listOfNotNull(seasonNumber?.let { "S$it" }, episodeNumber?.let { "E$it" }).joinToString(" ")
        listOf(se, name.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    } else {
        year?.toString()
    }

    val runtime = runTimeTicks?.let { ticks ->
        val minutes = ticks / 600_000_000L
        if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
    }
    val meta = listOfNotNull(
        if (isEpisode) subtitle else year?.toString(),
        runtime,
        officialRating,
        communityRating?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) },
    ).joinToString("   ")

    val pct = userData?.playedPercentage
    return MediaItem(
        id = id,
        type = type.orEmpty(),
        title = title,
        subtitle = subtitle,
        overview = overview,
        meta = meta,
        cardImage = card,
        backdrop = backdrop,
        logo = logo,
        progress = pct?.takeIf { it > 0 }?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) },
        positionMs = (userData?.positionTicks ?: 0L) / 10_000L,
    )
}
