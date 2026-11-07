package ca.kpu.visitwise.data.remote

import ca.kpu.visitwise.data.drugs.DrugIngredientInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks reading Health Canada's answers, including the single-object quirk. */
class HealthCanadaParsingTest {

    @Test
    fun products_list() {
        val products = parseLiveProducts(
            """[{"drug_code":12938,"class_name":"Human","drug_identification_number":"00878928",""" +
                """"brand_name":"NORVASC","company_name":"BGP PHARMA ULC"}]""",
        )

        assertEquals(listOf(LiveDrugProduct(12938, "00878928", "NORVASC", "BGP PHARMA ULC", "Human")), products)
    }

    @Test
    fun products_singleObjectInsteadOfList_isAccepted() {
        // Seen in testing: one match came back as a bare object, which the documentation does not mention.
        val products = parseLiveProducts(
            """{"drug_code":12938,"class_name":"Human",""" +
                """"drug_identification_number":"00878928","brand_name":"NORVASC"}""",
        )

        assertEquals(listOf("NORVASC"), products.map { it.brandName })
    }

    @Test
    fun products_incompleteEntries_areSkipped() {
        val products = parseLiveProducts(
            """[{"drug_code":1,"brand_name":"NO DIN"},""" +
                """{"drug_identification_number":"00000001","brand_name":"NO CODE"},""" +
                """{"drug_code":2,"drug_identification_number":"00000002","brand_name":" ","company_name":""}]""",
        )

        assertTrue(products.isEmpty())
    }

    @Test
    fun products_emptyList_isEmpty() {
        assertTrue(parseLiveProducts("[]").isEmpty())
    }

    @Test
    fun ingredients_strengthIsFormatted() {
        val ingredients = parseLiveIngredients(
            """[{"dosage_unit":"","dosage_value":"","drug_code":12938,""" +
                """"ingredient_name":"AMLODIPINE (AMLODIPINE BESYLATE)","strength":"5","strength_unit":"MG"},""" +
                """{"dosage_unit":"ML","dosage_value":"5","ingredient_name":"ACETAMINOPHEN",""" +
                """"strength":"160","strength_unit":"MG"}]""",
        )

        assertEquals(
            listOf(
                DrugIngredientInfo("AMLODIPINE (AMLODIPINE BESYLATE)", "5 MG"),
                DrugIngredientInfo("ACETAMINOPHEN", "160 MG / 5 ML"),
            ),
            ingredients,
        )
    }
}
