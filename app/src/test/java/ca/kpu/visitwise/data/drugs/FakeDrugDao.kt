package ca.kpu.visitwise.data.drugs

/**
 * In-memory stand-in for the bundled drug database. Searches like the real query: brand names
 * containing the text, or ingredients starting with it. The real SQL, run on the real bundled
 * file, is checked by the instrumented DrugDatabaseAssetTest.
 */
class FakeDrugDao(private val products: List<DrugProductWithIngredients> = TestDrugs.all) : DrugDao {

    /** How many times the bundled data was searched. */
    var searchCount = 0
        private set

    override suspend fun findByDin(din: String): DrugProductWithIngredients? =
        products.firstOrNull { it.product.din == din }

    override suspend fun search(text: String, limit: Int): List<DrugProductWithIngredients> {
        searchCount++
        val plain = text.replace("\\%", "%").replace("\\_", "_").replace("\\\\", "\\")
        return products.filter { product ->
            product.product.brandName.contains(plain, ignoreCase = true) ||
                product.ingredients.any { it.name.startsWith(plain, ignoreCase = true) }
        }.take(limit)
    }
}
