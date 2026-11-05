package ca.kpu.visitwise.medications

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import ca.kpu.visitwise.R

/**
 * A unit a dose can be measured in, offered in the add-medication dropdown.
 *
 * @property storageKey Text saved in Medication.doseUnit. Kept fixed and in English so saved
 * rows still match after the app's language or the labels change.
 * @property labelRes Name shown in the dropdown, for example "tablet".
 * @property amountRes Plural string for an amount, for example "1 tablet" or "2 tablets".
 */
enum class DoseUnit(
    val storageKey: String,
    @get:StringRes val labelRes: Int,
    @get:PluralsRes val amountRes: Int,
) {
    TABLET("tablet", R.string.dose_unit_tablet, R.plurals.dose_amount_tablet),
    CAPSULE("capsule", R.string.dose_unit_capsule, R.plurals.dose_amount_capsule),
    MILLILITRE("mL", R.string.dose_unit_millilitre, R.plurals.dose_amount_millilitre),
    PUFF("puff", R.string.dose_unit_puff, R.plurals.dose_amount_puff),
    DROP("drop", R.string.dose_unit_drop, R.plurals.dose_amount_drop);

    companion object {
        /** Finds the unit saved as [storageKey], or null if it is not one of these units. */
        fun fromStorageKey(storageKey: String): DoseUnit? =
            entries.find { it.storageKey == storageKey }
    }
}
