package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.core.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Checks how [SettingsRepository] reads, changes and clears the reminders setting. */
class SettingsRepositoryTest {

    private val dataStore = FakePreferencesDataStore()
    private val repository = SettingsRepository(dataStore)

    @Test
    fun nothingSaved_remindersAreOff() = runTest {
        assertFalse(remindersEnabled())
    }

    @Test
    fun setRemindersEnabled_isSaved() = runTest {
        repository.setRemindersEnabled(true)

        assertTrue(remindersEnabled())
    }

    @Test
    fun clear_turnsRemindersOff() = runTest {
        repository.setRemindersEnabled(true)

        repository.clear()

        assertFalse(remindersEnabled())
    }

    @Test
    fun unreadableFile_remindersAreOff() = runTest {
        repository.setRemindersEnabled(true)
        dataStore.readError = IOException("corrupt")

        assertFalse(remindersEnabled())
    }

    private suspend fun remindersEnabled(): Boolean = repository.observeRemindersEnabled().first()
}
