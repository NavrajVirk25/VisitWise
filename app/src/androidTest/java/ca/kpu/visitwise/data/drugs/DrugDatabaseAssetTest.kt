package ca.kpu.visitwise.data.drugs

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens the real bundled drug file (assets/databases/drugs.db) the way the app does. Room checks
 * the file's tables against the DrugDatabase entities when it opens, so this fails if
 * tools/build_drug_database.py and the entities ever drift apart.
 */
@RunWith(AndroidJUnit4::class)
class DrugDatabaseAssetTest {

    private lateinit var database: DrugDatabase
    private lateinit var dao: DrugDao

    @Before
    fun open() {
        database = DrugDatabase.create(InstrumentationRegistry.getInstrumentation().targetContext)
        dao = database.drugDao()
    }

    @After
    fun close() {
        database.close()
    }

    @Test
    fun demoMedicines_areFoundByDin() = runTest {
        val norvasc = dao.findByDin("00878928")!!

        assertEquals("NORVASC", norvasc.product.brandName)
        assertEquals("TABLET", norvasc.product.form)
        assertEquals("AMLODIPINE (AMLODIPINE BESYLATE)", norvasc.ingredients.single().name)
        assertEquals("5 MG", norvasc.ingredients.single().strength)
        assertEquals(4, dao.findByDin("02039842")!!.ingredients.size)
    }

    @Test
    fun unknownDin_isNull() = runTest {
        assertNull(dao.findByDin("99999999"))
    }

    @Test
    fun search_brandsStartingWithTheText_comeFirst() = runTest {
        val results = dao.search(escapeForLike("tylenol"), 25)

        assertTrue(results.first().product.brandName.startsWith("TYLENOL"))
        assertTrue(results.size <= 25)
    }

    @Test
    fun search_alsoFindsProductsByIngredient() = runTest {
        // NORVASC's brand name does not contain "amlodipine"; only its ingredient does. Many
        // generics are named AMLODIPINE, so it ranks after them; a high limit keeps it in view.
        val results = dao.search(escapeForLike("amlodipine"), ALL)

        assertTrue(results.any { it.product.brandName == "NORVASC" })
    }

    @Test
    fun search_wildcardsAreTakenLiterally() = runTest {
        // Some real brand names contain "%" (for example "5% DEXTROSE"), so a search for "%"
        // must find only those, not every product as an unescaped wildcard would.
        val results = dao.search(escapeForLike("%"), ALL)

        assertTrue(results.isNotEmpty())
        assertTrue(
            results.all { found ->
                found.product.brandName.contains('%') || found.ingredients.any { it.name.startsWith('%') }
            },
        )
    }

    private companion object {
        /** More than the number of products, so a search returns every match. */
        const val ALL = 100_000
    }
}
