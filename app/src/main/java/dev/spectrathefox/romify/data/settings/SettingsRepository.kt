package dev.spectrathefox.romify.data.settings

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

private val settingsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
}

private object AppSettingsSerializer : Serializer<AppSettings> {
    override val defaultValue = AppSettings()

    override suspend fun readFrom(input: InputStream): AppSettings = try {
        settingsJson.decodeFromString(AppSettings.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Settings are unreadable", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Settings are unreadable", e)
    }

    override suspend fun writeTo(t: AppSettings, output: OutputStream) {
        output.write(settingsJson.encodeToString(AppSettings.serializer(), t).encodeToByteArray())
    }
}

class SettingsRepository(context: Context, scope: CoroutineScope) {
    private val store: DataStore<AppSettings> = DataStoreFactory.create(
        serializer = AppSettingsSerializer,
        corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { AppSettings() },
        scope = scope,
        produceFile = { File(context.filesDir, "datastore/settings.json") },
    )

    /** Read once synchronously at start-up so the first frame already has the user's look. */
    private val initial: AppSettings = runBlocking { runCatching { store.data.first() }.getOrDefault(AppSettings()) }

    val settings: StateFlow<AppSettings> = store.data.stateIn(scope, SharingStarted.Eagerly, initial)

    val current: AppSettings get() = settings.value

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.updateData(transform)
    }
}
