package ca.kpu.visitwise.medications

/** The add-medication form fields that [validateMedicationInput] can reject. */
enum class MedicationField {
    NAME,
    DOSE_AMOUNT,
    DOSES_PER_DAY,
    QUANTITY_ON_HAND,
}

/**
 * Checks the add-medication form and returns the fields that are not valid. An empty set
 * means the input can be saved.
 *
 * Rules: [name] is required; [doseAmountText] must be a number above 0; [dosesPerDay] must be
 * chosen and between [MIN_DOSES_PER_DAY] and [MAX_DOSES_PER_DAY]; [quantityOnHandText] may be
 * left empty, but if given it must be a number of 0 or more.
 */
fun validateMedicationInput(
    name: String,
    doseAmountText: String,
    dosesPerDay: Int?,
    quantityOnHandText: String,
): Set<MedicationField> {
    val invalid = mutableSetOf<MedicationField>()
    if (name.isBlank()) {
        invalid += MedicationField.NAME
    }
    val doseAmount = parseDecimalInput(doseAmountText)
    if (doseAmount == null || doseAmount <= 0.0) {
        invalid += MedicationField.DOSE_AMOUNT
    }
    if (dosesPerDay == null || dosesPerDay !in MIN_DOSES_PER_DAY..MAX_DOSES_PER_DAY) {
        invalid += MedicationField.DOSES_PER_DAY
    }
    if (quantityOnHandText.isNotBlank()) {
        val quantity = parseDecimalInput(quantityOnHandText)
        if (quantity == null || quantity < 0.0) {
            invalid += MedicationField.QUANTITY_ON_HAND
        }
    }
    return invalid
}

/**
 * Reads a number typed into a decimal field, or returns null if [text] is not a finite number.
 *
 * A comma is accepted as the decimal separator because Android's number keyboard shows one in
 * languages such as French, where "2,5" means 2.5.
 */
fun parseDecimalInput(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
