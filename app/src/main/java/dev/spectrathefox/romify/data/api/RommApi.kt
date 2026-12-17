package dev.spectrathefox.romify.data.api

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * RomM REST API. Requests are made against [ServerUrls.PLACEHOLDER_BASE]; [HostRewriteInterceptor]
 * points them at whichever address (local or external) the session resolved.
 */
interface RommApi {
    @GET("api/heartbeat")
    suspend fun heartbeat(): HeartbeatDto

    @GET("api/platforms")
    suspend fun platforms(): List<PlatformDto>

    @GET("api/roms")
    suspend fun roms(
        @Query("platform_ids") platformIds: Int,
        // RomM 3.x used the singular name; extra query params are ignored by newer servers.
        @Query("platform_id") platformId: Int = platformIds,
        @Query("limit") limit: Int = 500,
        @Query("offset") offset: Int = 0,
        @Query("order_by") orderBy: String = "name",
        @Query("order_dir") orderDir: String = "asc",
        @Query("with_provider_metadata") withProviderMetadata: Boolean = false,
        @Query("with_char_index") withCharIndex: Boolean = false,
        @Query("with_rom_id_index") withRomIdIndex: Boolean = false,
    ): RomPage

    @GET("api/roms/{id}")
    suspend fun rom(@Path("id") id: Int): RomDto
}
