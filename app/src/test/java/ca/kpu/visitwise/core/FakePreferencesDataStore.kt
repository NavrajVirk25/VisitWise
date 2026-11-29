package ca.kpu.visitwise.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import java.io.IOException

/**
 * Keeps preferences in memory instead of a file, so ProfileRepository and SettingsRepository can
 * be tested without a device.
 *
 * @property writeError Thrown by the next writes while set, to test a full or broken disk.
 * @property readError Thrown when the data is read while set, to test an unreadable file.
 * @property writeCount How many writes finished, to check that a save is one atomic write.
 */
class FakePreferencesDataStore : DataStore<Preferences> {

    var writeError: IOException? = null

    var readError: IOException? = null

    var writeCount = 0
        private set

    private val preferences = MutableStateFlow(emptyPreferences())

    override val data: Flow<Preferences> = flow {
        readError?.let { throw it }
        preferences.collect { emit(it) }
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        writeError?.let { throw it }
        val updated = transform(preferences.value)
        preferences.value = updated
        writeCount++
        return updated
    }
}
