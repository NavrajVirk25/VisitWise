package ca.kpu.visitwise.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * The one place to read and change the app's settings: dose reminders and the app lock.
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

    /**
     * Whether the app lock is on, emitted again after every change. Off until the patient turns
     * it on.
     *
     * If the file cannot be read the lock counts as off. Locking the patient out of their own
     * data because of a broken file would be worse than an unlocked app on a phone that is
     * itself locked.
     */
    fun observeAppLockEnabled(): Flow<Boolean> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { preferences -> preferences[KEY_APP_LOCK] ?: false }
            .distinctUntilChanged()

    /** Turns the app lock on or off. */
    suspend fun setAppLockEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[KEY_APP_LOCK] = enabled }
    }

    /**
     * Puts the settings back to their defaults, for Remove data and loading the demo data. The
     * app lock is kept: whoever is holding the phone should not be able to turn it off by
     * removing the data.
     */
    suspend fun clear() {
        dataStore.edit { preferences ->
            val appLock = preferences[KEY_APP_LOCK]
            preferences.clear()
            if (appLock != null) preferences[KEY_APP_LOCK] = appLock
        }
    }

    private companion object {
        val KEY_REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val KEY_APP_LOCK = booleanPreferencesKey("app_lock")
    }
}
