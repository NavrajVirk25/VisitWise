package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.core.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Checks how [SettingsRepository] reads, changes and clears the reminders and app lock settings. */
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

    @Test
    fun nothingSaved_lockIsOff() = runTest {
        assertFalse(appLockEnabled())
    }

    @Test
    fun setAppLockEnabled_turnsItOnAndOff() = runTest {
        repository.setAppLockEnabled(true)
        assertTrue(appLockEnabled())

        repository.setAppLockEnabled(false)
        assertFalse(appLockEnabled())
    }

    @Test
    fun unreadableFile_lockIsOff() = runTest {
        repository.setAppLockEnabled(true)
        dataStore.readError = IOException("disk error")

        assertFalse(appLockEnabled())
    }

    @Test
    fun clear_keepsTheAppLock() = runTest {
        repository.setAppLockEnabled(true)
        repository.setRemindersEnabled(true)

        repository.clear()

        assertTrue(appLockEnabled())
        assertFalse(remindersEnabled())
    }

    private suspend fun remindersEnabled(): Boolean = repository.observeRemindersEnabled().first()

    private suspend fun appLockEnabled(): Boolean = repository.observeAppLockEnabled().first()
}
