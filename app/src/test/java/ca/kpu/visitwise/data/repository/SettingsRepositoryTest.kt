package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.core.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Checks how [SettingsRepository] reads and changes the app lock setting. */
class SettingsRepositoryTest {

    private val dataStore = FakePreferencesDataStore()
    private val repository = SettingsRepository(dataStore)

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

    private suspend fun appLockEnabled(): Boolean = repository.observeAppLockEnabled().first()
}
