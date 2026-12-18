package dev.spectrathefox.romify.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val RommJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
}

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("expires") val expiresIn: Long? = null,
)

@Serializable
data class PlatformDto(
    val id: Int,
    val slug: String = "",
    @SerialName("fs_slug") val fsSlug: String = "",
    val name: String = "",
    @SerialName("custom_name") val customName: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("rom_count") val romCount: Int = 0,
    @SerialName("url_logo") val urlLogo: String? = null,
) {
    val label: String get() = displayName?.takeIf { it.isNotBlank() } ?: customName?.takeIf { it.isNotBlank() } ?: name
}

@Serializable
data class RomFileDto(
    val id: Int = 0,
    @SerialName("file_name") val fileName: String = "",
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0,
)

@Serializable
data class RomDto(
    val id: Int,
    val name: String? = null,
    @SerialName("fs_name") val fsName: String = "",
    @SerialName("fs_name_no_ext") val fsNameNoExt: String = "",
    @SerialName("fs_extension") val fsExtension: String = "",
    @SerialName("fs_size_bytes") val fsSizeBytes: Long = 0,
    @SerialName("platform_id") val platformId: Int = 0,
    @SerialName("path_cover_small") val pathCoverSmall: String? = null,
    @SerialName("path_cover_large") val pathCoverLarge: String? = null,
    @SerialName("url_cover") val urlCover: String? = null,
    /** RomM 4.x */
    @SerialName("has_multiple_files") val hasMultipleFiles: Boolean = false,
    /** RomM 3.x */
    val multi: Boolean = false,
    val summary: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val files: List<RomFileDto> = emptyList(),
) {
    val isMulti: Boolean get() = hasMultipleFiles || multi
}

@Serializable
data class SaveDto(
    val id: Int,
    @SerialName("rom_id") val romId: Int,
    @SerialName("file_name") val fileName: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    /** MD5 of the file, as RomM computed it. */
    @SerialName("content_hash") val contentHash: String? = null,
    val emulator: String? = null,
    val slot: String? = null,
)

@Serializable
data class RomPage(
    val items: List<RomDto> = emptyList(),
    val total: Int = 0,
    val limit: Int? = null,
    val offset: Int? = null,
)

@Serializable
data class HeartbeatDto(
    @SerialName("SYSTEM") val system: SystemDto? = null,
) {
    @Serializable
    data class SystemDto(@SerialName("VERSION") val version: String? = null)
}
