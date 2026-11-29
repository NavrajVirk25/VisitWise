package ca.kpu.visitwise.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * The one place to read and change the app's settings, such as whether dose reminders are on.
 *
 * Kept in its own DataStore file, apart from the profile, because a setting is not a detail
 * about the patient. Like the profile, it is a handful of values, so DataStore Preferences
 * suits it better than Room.
 *
 * @param dataStore The file the settings are stored in. Created once, in AppContainer, because
 * two DataStores on the same file would throw.
 */
class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    /**
     * Whether dose reminders are on, emitted again after every change. Off until the patient
     * turns them on.
     *
     * If the file cannot be read, reminders count as off instead of crashing: a reminder the
     * patient cannot see the switch for would be worse than none.
     */
    fun observeRemindersEnabled(): Flow<Boolean> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { preferences -> preferences[KEY_REMINDERS_ENABLED] ?: false }

    /** Turns dose reminders on or off. */
    suspend fun setRemindersEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[KEY_REMINDERS_ENABLED] = enabled }
    }

    /** Puts every setting back to its default, for Remove data. */
    suspend fun clear() {
        dataStore.edit { preferences -> preferences.clear() }
    }

    private companion object {
        val KEY_REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
    }
}
