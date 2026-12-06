package com.pdfshelf.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("library_settings")

data class LibrarySettings(
    val sortKey: SortKey = SortKey.DATE_MODIFIED,
    val viewMode: ViewMode = ViewMode.GRID,
)

class LibraryPrefs(private val context: Context) {

    private object Keys {
        val SORT = stringPreferencesKey("sort_key")
        val VIEW = stringPreferencesKey("view_mode")
        val LAST_SYNC = longPreferencesKey("last_sync_at")
        val ONBOARDED = booleanPreferencesKey("setup_complete")
    }

    val settings: Flow<LibrarySettings> = context.dataStore.data.map { prefs ->
        LibrarySettings(
            sortKey = prefs[Keys.SORT]?.let { stored ->
                SortKey.entries.firstOrNull { it.name == stored }
            } ?: SortKey.DATE_MODIFIED,
            viewMode = prefs[Keys.VIEW]?.let { stored ->
                ViewMode.entries.firstOrNull { it.name == stored }
            } ?: ViewMode.GRID,
        )
    }

    suspend fun setSortKey(key: SortKey) {
        context.dataStore.edit { it[Keys.SORT] = key.name }
    }

    suspend fun setViewMode(mode: ViewMode) {
        context.dataStore.edit { it[Keys.VIEW] = mode.name }
    }

    /** When the granted folders were last walked, in millis. */
    suspend fun lastSyncAt(): Long =
        context.dataStore.data.map { it[Keys.LAST_SYNC] ?: 0L }.first()

    suspend fun markSynced() {
        context.dataStore.edit { it[Keys.LAST_SYNC] = System.currentTimeMillis() }
    }

    /** False until the user has either picked a folder or explicitly skipped setup. */
    val setupComplete: Flow<Boolean> = context.dataStore.data.map { it[Keys.ONBOARDED] ?: false }

    suspend fun markSetupComplete() {
        context.dataStore.edit { it[Keys.ONBOARDED] = true }
    }
}
