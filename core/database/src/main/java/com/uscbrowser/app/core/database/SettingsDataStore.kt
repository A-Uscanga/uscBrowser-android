package com.uscbrowser.app.core.database

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "uscbrowser_settings")

/**
 * Thin key/value persistence wrapper — the equivalent of UscBrowser desktop's
 * SettingsService (SQLite-backed). Feature modules define their own typed settings model on top
 * of this; this class only knows about raw preference keys.
 */
@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val store = context.dataStore

    companion object {
        val USER_AGENT = stringPreferencesKey("user_agent")
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val VISUALIZER_ENABLED = booleanPreferencesKey("visualizer_enabled")
        val NOW_PLAYING_BAR_ENABLED = booleanPreferencesKey("now_playing_bar_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent")
        val TOP_BAR_HIDDEN = booleanPreferencesKey("top_bar_hidden")
        val VISUALIZER_SHOWN = booleanPreferencesKey("visualizer_shown")
        val SESSION = stringPreferencesKey("last_session")
    }

    fun stringFlow(key: androidx.datastore.preferences.core.Preferences.Key<String>, default: String): Flow<String> =
        store.data.map { it[key] ?: default }

    fun booleanFlow(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>, default: Boolean): Flow<Boolean> =
        store.data.map { it[key] ?: default }

    suspend fun setString(key: androidx.datastore.preferences.core.Preferences.Key<String>, value: String) {
        store.edit { it[key] = value }
    }

    suspend fun setBoolean(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>, value: Boolean) {
        store.edit { it[key] = value }
    }
}
