package com.neartok.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.neartok.app.core.di.ApplicationScope
import com.neartok.app.presentation.customization.CustomizationConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore by preferencesDataStore(name = "neartok_settings")

@Singleton
class CustomizationStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    @ApplicationScope scope: CoroutineScope,
) {
    private val configKey = stringPreferencesKey("customization_config")

    val config: StateFlow<CustomizationConfig> = context.settingsDataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs -> decode(prefs[configKey]) }
        .stateIn(scope, SharingStarted.Eagerly, CustomizationConfig())

    suspend fun update(transform: (CustomizationConfig) -> CustomizationConfig) {
        context.settingsDataStore.edit { prefs ->
            val current = decode(prefs[configKey])
            prefs[configKey] = json.encodeToString(
                CustomizationConfig.serializer(),
                transform(current),
            )
        }
    }

    suspend fun reset() {
        context.settingsDataStore.edit { prefs -> prefs.remove(configKey) }
    }

    private fun decode(raw: String?): CustomizationConfig {
        if (raw.isNullOrBlank()) return CustomizationConfig()
        return runCatching {
            json.decodeFromString(CustomizationConfig.serializer(), raw)
        }.getOrDefault(CustomizationConfig())
    }
}
