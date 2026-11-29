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
 * The one place to read and change the app's own settings, such as the app lock.
 *
 * Settings are kept in their own file rather than with the profile, because Remove data clears
 * the profile but should not turn the app lock off.
 *
 * @param dataStore The file the settings are stored in. Created once, in AppContainer, because two
 * DataStores on the same file would throw.
 */
class SettingsRepository(private val dataStore: DataStore<Preferences>) {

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

    private companion object {
        val KEY_APP_LOCK = booleanPreferencesKey("app_lock")
    }
}
