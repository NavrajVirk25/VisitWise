package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.remote.FakeMedlinePlusConnect
import ca.kpu.visitwise.data.remote.FakeMedlinePlusTopics
import ca.kpu.visitwise.data.remote.FakeNetworkMonitor
import ca.kpu.visitwise.data.remote.NetworkError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks how MedlinePlus answers are chosen and how failures are reported. */
class HealthInfoRepositoryTest {

    private val connect = FakeMedlinePlusConnect()
    private val topics = FakeMedlinePlusTopics()
    private val network = FakeNetworkMonitor()
    private val repository = HealthInfoRepository(connect, topics, network)

    @Test
    fun medicine_picksTheArticleNamedAfterTheIngredient() = runTest {
        connect.entriesByName["acetaminophen"] =
            listOf("Acetaminophen Injection", "Acetaminophen", "Acetaminophen Rectal")

        val result = repository.aboutMedicine(listOf("Acetaminophen")) as HealthInfoResult.Found

        assertEquals(listOf("Acetaminophen"), result.articles.map { it.title })
    }

    @Test
    fun medicine_oneArticlePerIngredient_namesAskedOnce() = runTest {
        connect.entriesByName["acetaminophen"] = listOf("Acetaminophen")
        connect.entriesByName["dextromethorphan"] = listOf("Dextromethorphan")

        val result = repository.aboutMedicine(listOf("Acetaminophen", "ACETAMINOPHEN", "Dextromethorphan"))

        val titles = (result as HealthInfoResult.Found).articles.map { it.title }
        assertEquals(listOf("Acetaminophen", "Dextromethorphan"), titles)
        assertEquals(2, connect.asked.size)
    }

    @Test
    fun medicine_someLookupsFail_showsTheOnesThatWorked() = runTest {
        connect.entriesByName["acetaminophen"] = listOf("Acetaminophen")
        connect.failing += "dextromethorphan"

        val result = repository.aboutMedicine(listOf("Acetaminophen", "Dextromethorphan"))

        assertEquals(listOf("Acetaminophen"), (result as HealthInfoResult.Found).articles.map { it.title })
    }

    @Test
    fun medicine_allLookupsFail_reportsWhy() = runTest {
        connect.failing += "amlodipine"

        assertEquals(HealthInfoResult.Failed(NetworkError.TIMEOUT), repository.aboutMedicine(listOf("Amlodipine")))
    }

    @Test
    fun medicine_unknown_isNothingFound() = runTest {
        assertEquals(HealthInfoResult.NothingFound, repository.aboutMedicine(listOf("Madeupium")))
        assertEquals(HealthInfoResult.NothingFound, repository.aboutMedicine(emptyList()))
    }

    @Test
    fun word_readsHealthTopics() = runTest {
        topics.xml = """<nlmSearchResult><list><document url="https://medlineplus.gov/arthritis.html">""" +
            """<content name="title">Arthritis</content><content name="FullSummary">Joint pain.</content>""" +
            """</document></list></nlmSearchResult>"""

        val result = repository.explainWord("arthritis") as HealthInfoResult.Found

        assertEquals("Arthritis", result.articles.single().title)
    }

    @Test
    fun word_blank_isNothingFound() = runTest {
        assertEquals(HealthInfoResult.NothingFound, repository.explainWord("  "))
        assertTrue(connect.asked.isEmpty())
    }

    @Test
    fun medicine_phoneOffline_saysNoConnectionWithoutAsking() = runTest {
        network.online = false

        assertEquals(
            HealthInfoResult.Failed(NetworkError.NO_CONNECTION),
            repository.aboutMedicine(listOf("Amlodipine")),
        )
        assertTrue(connect.asked.isEmpty())
    }

    @Test
    fun word_phoneOffline_saysNoConnectionWithoutAsking() = runTest {
        network.online = false

        assertEquals(HealthInfoResult.Failed(NetworkError.NO_CONNECTION), repository.explainWord("arthritis"))
        assertTrue(topics.asked.isEmpty())
    }
}
