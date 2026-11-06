package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.core.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Checks how [ProfileRepository] reads, changes and clears the profile. */
class ProfileRepositoryTest {

    private val dataStore = FakePreferencesDataStore()
    private val repository = ProfileRepository(dataStore)

    @Test
    fun nothingSaved_givesEmptyProfile() = runTest {
        assertEquals(Profile(), profile())
    }

    @Test
    fun saveDetails_savesAllThreeInOneWrite() = runTest {
        repository.saveDetails(firstName = "Jordan", birthYear = 1985, heightCm = 175)

        assertEquals(Profile("Jordan", 1985, 175), profile())
        assertEquals(1, dataStore.writeCount)
    }

    @Test
    fun saveDetails_nullRemovesThatDetail() = runTest {
        repository.saveDetails(firstName = "Jordan", birthYear = 1985, heightCm = 175)

        repository.saveDetails(firstName = "Jordan", birthYear = null, heightCm = null)

        assertEquals(Profile(firstName = "Jordan"), profile())
    }

    @Test
    fun saveDetails_keepsTheAllergies() = runTest {
        repository.addAllergy("Latex")

        repository.saveDetails(firstName = "Jordan", birthYear = null, heightCm = null)

        assertEquals(listOf("Latex"), profile().allergies.toList())
    }

    @Test
    fun saveDetails_failedWrite_changesNothing() = runTest {
        repository.saveDetails(firstName = "Jordan", birthYear = 1985, heightCm = 175)
        dataStore.writeError = IOException("disk full")

        assertThrows(IOException::class.java) {
            runBlocking { repository.saveDetails(firstName = "Sam", birthYear = 1990, heightCm = 160) }
        }

        assertEquals(Profile("Jordan", 1985, 175), profile())
    }

    @Test
    fun replace_savesTheWholeProfileInOneWrite() = runTest {
        val replacement = Profile(
            firstName = "Jordan",
            birthYear = 1985,
            heightCm = 175,
            allergies = sortedSetOf(String.CASE_INSENSITIVE_ORDER, "Penicillin", "aspirin"),
        )

        repository.replace(replacement)

        assertEquals(replacement, profile())
        assertEquals(listOf("aspirin", "Penicillin"), profile().allergies.toList())
        assertEquals(1, dataStore.writeCount)
    }

    @Test
    fun replace_removesWhatTheNewProfileDoesNotHave() = runTest {
        repository.saveDetails(firstName = "Sam", birthYear = 1990, heightCm = 160)
        repository.addAllergy("Latex")

        repository.replace(Profile(firstName = "Jordan"))

        val profile = profile()
        assertEquals(Profile(firstName = "Jordan"), profile)
        assertTrue(profile.allergies.isEmpty())
    }

    @Test
    fun allergies_areSortedIgnoringCase() = runTest {
        repository.addAllergy("penicillin")
        repository.addAllergy("Aspirin")
        repository.addAllergy("latex")

        assertEquals(listOf("Aspirin", "latex", "penicillin"), profile().allergies.toList())
    }

    @Test
    fun removeAllergy_keepsTheOthers() = runTest {
        repository.addAllergy("Aspirin")
        repository.addAllergy("Latex")

        repository.removeAllergy("Aspirin")

        assertEquals(listOf("Latex"), profile().allergies.toList())
    }

    @Test
    fun clear_removesEverything() = runTest {
        repository.saveDetails(firstName = "Jordan", birthYear = null, heightCm = null)
        repository.addAllergy("Latex")

        repository.clear()

        assertEquals(Profile(), profile())
    }

    @Test
    fun unreadableFile_givesEmptyProfile() = runTest {
        dataStore.readError = IOException("disk error")

        val profile = profile()

        assertNull(profile.firstName)
        assertTrue(profile.allergies.isEmpty())
    }

    private suspend fun profile(): Profile = repository.observeProfile().first()
}
