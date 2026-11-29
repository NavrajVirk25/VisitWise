package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.drugs.DrugIngredientInfo
import ca.kpu.visitwise.data.drugs.FakeDrugDao
import ca.kpu.visitwise.data.remote.FakeHealthCanadaApi
import ca.kpu.visitwise.data.remote.FakeNetworkMonitor
import ca.kpu.visitwise.data.remote.NetworkError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

/** Checks that searches use the bundled data first and the online service only as a fallback. */
class DrugRepositoryTest {

    private val drugDao = FakeDrugDao()
    private val api = FakeHealthCanadaApi()
    private val network = FakeNetworkMonitor()
    private val repository = DrugRepository(drugDao, api, network)

    @Test
    fun dinInBundledData_isFoundWithoutGoingOnline() = runTest {
        val result = repository.search("DIN 00878928")

        assertEquals(listOf("NORVASC"), (result as DrugSearchResult.Found).drugs.map { it.brandName })
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun nameSearch_matchesBrandOrIngredient() = runTest {
        val byIngredient = repository.search("acetaminophen") as DrugSearchResult.Found

        assertEquals(
            setOf("TYLENOL EXTRA STRENGTH", "EXTRA STRENGTH COLD MEDICATION NIGHTTIME RELIEF"),
            byIngredient.drugs.map { it.brandName }.toSet(),
        )
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun tooShort_findsNothingAndAsksNobody() = runTest {
        assertEquals(DrugSearchResult.NothingFound, repository.search(" n "))
        assertEquals(0, drugDao.searchCount)
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun dinNotInBundledData_isLookedUpOnline_withIngredients() = runTest {
        api.productsJson =
            """[{"drug_code":99,"class_name":"Human","drug_identification_number":"02999999","brand_name":"NEWMED"}]"""
        api.ingredientsJson[99] = """[{"ingredient_name":"NEWDRUG","strength":"10","strength_unit":"MG"}]"""

        val result = repository.search("02999999") as DrugSearchResult.Found

        val drug = result.drugs.single()
        assertEquals("NEWMED", drug.brandName)
        assertEquals(listOf(DrugIngredientInfo("NEWDRUG", "10 MG")), drug.ingredients)
        assertTrue(drug.fromLiveService)
        assertEquals(listOf("din=02999999", "ingredients=99"), api.requests)
    }

    @Test
    fun nameNotInBundledData_searchesBrandNamesOnline_humanOnly() = runTest {
        api.productsJson =
            """[{"drug_code":1,"class_name":"Veterinary",""" +
            """"drug_identification_number":"00000001","brand_name":"NEWMED VET"},""" +
            """{"drug_code":2,"class_name":"Human","drug_identification_number":"00000002","brand_name":"NEWMED"}]"""

        val result = repository.search("newmed") as DrugSearchResult.Found

        assertEquals(listOf("NEWMED"), result.drugs.map { it.brandName })
        assertEquals("brand=newmed", api.requests.first())
    }

    @Test
    fun nothingAnywhere_isNothingFound() = runTest {
        assertEquals(DrugSearchResult.NothingFound, repository.search("zzzz"))
    }

    @Test
    fun offlineAndNotBundled_reportsWhy() = runTest {
        api.error = UnknownHostException()

        assertEquals(DrugSearchResult.Failed(NetworkError.NO_CONNECTION), repository.search("zzzz"))
    }

    @Test
    fun offlineButBundled_stillWorks() = runTest {
        api.error = UnknownHostException()

        assertTrue(repository.search("norvasc") is DrugSearchResult.Found)
    }

    @Test
    fun phoneOffline_notBundled_saysNoConnectionWithoutGoingOnline() = runTest {
        network.online = false

        assertEquals(DrugSearchResult.Failed(NetworkError.NO_CONNECTION), repository.search("zzzz"))
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun phoneOffline_bundledSearchStillWorks() = runTest {
        network.online = false

        val result = repository.search("tylenol") as DrugSearchResult.Found

        assertEquals(listOf("TYLENOL EXTRA STRENGTH"), result.drugs.map { it.brandName })
    }

    @Test
    fun phoneBackOnline_goesOnlineAgain() = runTest {
        network.online = false
        repository.search("newmed")

        network.online = true
        repository.search("newmed")

        assertEquals(listOf("brand=newmed"), api.requests)
    }
}
