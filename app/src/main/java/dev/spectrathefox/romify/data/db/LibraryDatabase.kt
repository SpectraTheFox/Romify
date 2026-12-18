package dev.spectrathefox.romify.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "platforms", primaryKeys = ["serverId", "id"])
data class PlatformEntity(
    val serverId: String,
    val id: Int,
    val slug: String,
    val fsSlug: String,
    val name: String,
    val romCount: Int,
    val logoUrl: String?,
)

@Entity(
    tableName = "roms",
    primaryKeys = ["serverId", "id"],
    indices = [Index(value = ["serverId", "platformId"])],
)
data class RomEntity(
    val serverId: String,
    val id: Int,
    val platformId: Int,
    val name: String,
    val fsName: String,
    val fsNameNoExt: String,
    val fsExtension: String,
    val sizeBytes: Long,
    val coverSmall: String?,
    val coverLarge: String?,
    val urlCover: String?,
    val multi: Boolean,
    val summary: String?,
    val createdAt: String?,
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM platforms WHERE serverId = :serverId ORDER BY name COLLATE NOCASE")
    fun observePlatforms(serverId: String): Flow<List<PlatformEntity>>

    @Query("SELECT * FROM roms WHERE serverId = :serverId ORDER BY name COLLATE NOCASE")
    fun observeRoms(serverId: String): Flow<List<RomEntity>>

    @Query("SELECT * FROM roms WHERE serverId = :serverId AND platformId = :platformId")
    suspend fun romsFor(serverId: String, platformId: Int): List<RomEntity>

    @Query("SELECT * FROM roms WHERE serverId = :serverId AND id = :id")
    suspend fun rom(serverId: String, id: Int): RomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlatforms(items: List<PlatformEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoms(items: List<RomEntity>)

    @Query("DELETE FROM platforms WHERE serverId = :serverId")
    suspend fun deletePlatforms(serverId: String)

    @Query("DELETE FROM roms WHERE serverId = :serverId AND platformId = :platformId")
    suspend fun deleteRomsFor(serverId: String, platformId: Int)

    @Query("DELETE FROM roms WHERE serverId = :serverId AND platformId NOT IN (:keep)")
    suspend fun deleteRomsNotIn(serverId: String, keep: List<Int>)

    @Query("DELETE FROM roms WHERE serverId = :serverId")
    suspend fun deleteAllRoms(serverId: String)

    @Transaction
    suspend fun replacePlatforms(serverId: String, items: List<PlatformEntity>) {
        deletePlatforms(serverId)
        insertPlatforms(items)
        if (items.isEmpty()) deleteAllRoms(serverId) else deleteRomsNotIn(serverId, items.map { it.id })
    }

    @Transaction
    suspend fun replaceRoms(serverId: String, platformId: Int, items: List<RomEntity>) {
        deleteRomsFor(serverId, platformId)
        insertRoms(items)
    }

    @Transaction
    suspend fun deleteServer(serverId: String) {
        deletePlatforms(serverId)
        deleteAllRoms(serverId)
    }
}

@Database(entities = [PlatformEntity::class, RomEntity::class], version = 1, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        fun create(context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
