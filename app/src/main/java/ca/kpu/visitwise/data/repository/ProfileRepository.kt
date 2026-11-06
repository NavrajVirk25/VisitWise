package ca.kpu.visitwise.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.SortedSet

/**
 * The patient's profile. Every detail is optional, so a value is null until it is set.
 *
 * @property firstName Used to greet the patient on Home.
 * @property birthYear Used to show an approximate age.
 * @property heightCm Height in whole centimetres, used to work out BMI.
 * @property allergies Allergies in alphabetical order, ignoring case.
 */
data class Profile(
    val firstName: String? = null,
    val birthYear: Int? = null,
    val heightCm: Int? = null,
    val allergies: SortedSet<String> = sortedSetOf(String.CASE_INSENSITIVE_ORDER),
)

/**
 * The one place ViewModels go to read and change the profile.
 *
 * The profile is a handful of values rather than rows that are searched or joined, so it lives
 * in DataStore Preferences and not in Room. DataStore replaces SharedPreferences: it reads and
 * writes off the main thread, and each edit is atomic.
 *
 * @param dataStore The file the profile is stored in. Created once, in AppContainer, because two
 * DataStores on the same file would throw.
 */
class ProfileRepository(private val dataStore: DataStore<Preferences>) {

    /**
     * The profile, emitted again after every change.
     *
     * If the file cannot be read the screens get an empty profile instead of a crash. The name
     * and height are conveniences, so the app stays usable without them.
     */
    fun observeProfile(): Flow<Profile> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map(::toProfile)

    /**
     * Saves the three details in one atomic write, so a failure can never leave some of them
     * saved and others not. A null removes that detail. The allergies are not touched.
     */
    suspend fun saveDetails(firstName: String?, birthYear: Int?, heightCm: Int?) {
        dataStore.edit { preferences -> preferences.setDetails(firstName, birthYear, heightCm) }
    }

    /** Replaces the whole stored profile with [profile], allergies included, in one atomic write. */
    suspend fun replace(profile: Profile) {
        dataStore.edit { preferences ->
            preferences.clear()
            preferences.setDetails(profile.firstName, profile.birthYear, profile.heightCm)
            preferences[KEY_ALLERGIES] = profile.allergies
        }
    }

    /** Adds [allergy] to the saved allergies. */
    suspend fun addAllergy(allergy: String) {
        dataStore.edit { preferences ->
            preferences[KEY_ALLERGIES] = preferences[KEY_ALLERGIES].orEmpty() + allergy
        }
    }

    /** Removes [allergy] from the saved allergies. */
    suspend fun removeAllergy(allergy: String) {
        dataStore.edit { preferences ->
            preferences[KEY_ALLERGIES] = preferences[KEY_ALLERGIES].orEmpty() - allergy
        }
    }

    /** Removes the whole profile. */
    suspend fun clear() {
        dataStore.edit { preferences -> preferences.clear() }
    }

    private fun MutablePreferences.setDetails(firstName: String?, birthYear: Int?, heightCm: Int?) {
        setOrRemove(KEY_FIRST_NAME, firstName)
        setOrRemove(KEY_BIRTH_YEAR, birthYear)
        setOrRemove(KEY_HEIGHT_CM, heightCm)
    }

    private fun <T : Any> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else this[key] = value
    }

    private fun toProfile(preferences: Preferences): Profile =
        Profile(
            firstName = preferences[KEY_FIRST_NAME],
            birthYear = preferences[KEY_BIRTH_YEAR],
            heightCm = preferences[KEY_HEIGHT_CM],
            allergies = preferences[KEY_ALLERGIES].orEmpty().toSortedSet(String.CASE_INSENSITIVE_ORDER),
        )

    private companion object {
        val KEY_FIRST_NAME = stringPreferencesKey("first_name")
        val KEY_BIRTH_YEAR = intPreferencesKey("birth_year")
        val KEY_HEIGHT_CM = intPreferencesKey("height_cm")
        val KEY_ALLERGIES = stringSetPreferencesKey("allergies")
    }
}
