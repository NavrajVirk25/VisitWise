package ca.kpu.visitwise.profile

import ca.kpu.visitwise.data.repository.AppDataRepository
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.data.repository.ProfileRepository
import java.io.IOException

/**
 * Stands in for the real repository, which needs a Room database. It changes only the profile,
 * which is all the Profile and Settings screens show.
 *
 * @property error Thrown by both actions while set.
 */
class FakeAppDataRepository(private val profileRepository: ProfileRepository) : AppDataRepository {

    var error: IOException? = null

    var deleteCount = 0
        private set

    var demoLoadCount = 0
        private set

    override suspend fun deleteAllData() {
        error?.let { throw it }
        deleteCount++
        profileRepository.clear()
    }

    override suspend fun loadDemoData() {
        error?.let { throw it }
        demoLoadCount++
        profileRepository.replace(Profile(firstName = DEMO_FIRST_NAME))
    }

    companion object {
        /** The first name [loadDemoData] saves. */
        const val DEMO_FIRST_NAME = "Jordan"
    }
}
