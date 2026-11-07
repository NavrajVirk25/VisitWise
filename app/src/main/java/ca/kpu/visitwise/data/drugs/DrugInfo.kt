package ca.kpu.visitwise.data.drugs

import java.io.Serializable

/**
 * A medicine as Health Canada lists it, from the bundled copy or the live service.
 *
 * Serializable because the medicine the patient picked is kept in the add-medication form's
 * saved state, so it survives rotation and the app being closed in the background.
 *
 * @property din Drug Identification Number, for example "00878928".
 * @property brandName Product name, for example "NORVASC".
 * @property company Company that holds the DIN, if known.
 * @property form Pharmaceutical form such as "TABLET", if known. Only the bundled data has it.
 * @property ingredients Active ingredients, in Health Canada's order.
 * @property fromLiveService True when it came from the online service because the bundled data
 * did not have it (for example, a product approved after this version of the app).
 */
data class DrugInfo(
    val din: String,
    val brandName: String,
    val company: String?,
    val form: String?,
    val ingredients: List<DrugIngredientInfo>,
    val fromLiveService: Boolean = false,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * One active ingredient of a [DrugInfo].
 *
 * @property name As Health Canada lists it, including any salt, for example
 * "AMLODIPINE (AMLODIPINE BESYLATE)".
 * @property strength For example "5 MG" or "160 MG / 5 ML", if listed.
 */
data class DrugIngredientInfo(
    val name: String,
    val strength: String?,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * Joins Health Canada's strength fields into one text: "5 MG", or "160 MG / 5 ML" for a liquid
 * measured per volume. Returns null when no strength is listed.
 *
 * tools/build_drug_database.py formats the bundled data with the same rule, so a medicine reads
 * the same whether it came from the bundled data or the live service.
 */
fun formatStrength(strength: String?, unit: String?, dosageValue: String?, dosageUnit: String?): String? {
    val amount = listOfNotNull(strength, unit).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    if (amount.isEmpty()) return null
    val per = listOfNotNull(dosageValue, dosageUnit).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
    return if (per.isEmpty()) amount else "$amount / $per"
}

/**
 * The DIN in [text] if the patient typed one: 8 digits, optionally after "DIN" and with spaces,
 * as printed on the box ("DIN 00878928"). Returns null for anything else, which is then searched
 * as a name.
 */
fun dinFrom(text: String): String? {
    val compact = text.trim().replace(DIN_LABEL, "").replace(" ", "")
    return compact.takeIf { it.length == DIN_LENGTH && it.all(Char::isDigit) }
}

/** A Drug Identification Number always has 8 digits. */
private const val DIN_LENGTH = 8

/** "DIN" (any case) at the start, with any spaces or a colon after it. */
private val DIN_LABEL = Regex("^din[\\s:]*", RegexOption.IGNORE_CASE)

/** Turns a bundled row into the shared [DrugInfo] form. */
fun DrugProductWithIngredients.toDrugInfo(): DrugInfo =
    DrugInfo(
        din = product.din,
        brandName = product.brandName,
        company = product.company,
        form = product.form,
        ingredients = ingredients.sortedBy { it.id }.map { DrugIngredientInfo(it.name, it.strength) },
    )
