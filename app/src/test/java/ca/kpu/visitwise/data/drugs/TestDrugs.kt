package ca.kpu.visitwise.data.drugs

/** The fictional demo patient's medicines, as the bundled Health Canada data lists them. */
object TestDrugs {

    val norvasc = product(
        din = "00878928",
        brandName = "NORVASC",
        company = "BGP PHARMA ULC",
        form = "TABLET",
        "AMLODIPINE (AMLODIPINE BESYLATE)" to "5 MG",
    )

    val tylenol = product(
        din = "00559407",
        brandName = "TYLENOL EXTRA STRENGTH",
        company = "KENVUE CANADA INC.",
        form = "TABLET",
        "ACETAMINOPHEN" to "500 MG",
    )

    val coldMedicine = product(
        din = "02039842",
        brandName = "EXTRA STRENGTH COLD MEDICATION NIGHTTIME RELIEF",
        company = "VITA HEALTH PRODUCTS INC",
        form = "TABLET",
        "ACETAMINOPHEN" to "500 MG",
        "CHLORPHENIRAMINE MALEATE" to "2 MG",
        "PSEUDOEPHEDRINE HYDROCHLORIDE" to "30 MG",
        "DEXTROMETHORPHAN HYDROBROMIDE" to "15 MG",
    )

    val novamoxin = product(
        din = "00406716",
        brandName = "NOVAMOXIN",
        company = "TEVA CANADA LIMITED",
        form = "CAPSULE",
        "AMOXICILLIN (AMOXICILLIN TRIHYDRATE)" to "500 MG",
    )

    val all = listOf(norvasc, tylenol, coldMedicine, novamoxin)

    private var nextIngredientId = 1L

    private fun product(
        din: String,
        brandName: String,
        company: String,
        form: String,
        vararg ingredients: Pair<String, String>,
    ) = DrugProductWithIngredients(
        product = DrugProduct(din, brandName, company, form),
        ingredients = ingredients.map { (name, strength) -> DrugIngredient(nextIngredientId++, din, name, strength) },
    )
}
