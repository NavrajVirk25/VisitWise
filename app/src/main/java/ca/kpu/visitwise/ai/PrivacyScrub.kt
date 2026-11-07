package ca.kpu.visitwise.ai

/**
 * Removes personal details from a transcript before it is sent to the AI.
 *
 * The AI runs on the patient's own computer, so nothing leaves their devices, but the rule from
 * the project plan still holds: the AI only ever sees what it needs to summarise. Replaced:
 *
 * - the patient's and doctor's names, given in [patientNames] and [doctorNames], matched as
 *   whole words ignoring case, with any title such as "Dr." folded in ("Dr. Morgan" becomes
 *   "[Doctor]");
 * - any other doctor called by name ("see Dr. Patel" becomes "see [Doctor]");
 * - email addresses, phone numbers, Canadian postal codes, and long numbers such as health card
 *   numbers.
 *
 * Doses and readings ("5 milligrams", "148 over 92") are short numbers and are kept.
 */
fun scrubForAi(text: String, patientNames: List<String>, doctorNames: List<String>): String {
    var scrubbed = text
    // Order matters: numbers inside emails go with the email, and doctors' names are folded into
    // "[Doctor]" before the general "Dr. Someone" rule runs.
    scrubbed = EMAIL.replace(scrubbed, "[email]")
    scrubbed = POSTAL_CODE.replace(scrubbed, "[postal code]")
    scrubbed = PHONE.replace(scrubbed, "[phone]")
    scrubbed = LONG_NUMBER.replace(scrubbed, "[number]")
    scrubbed = replaceNames(scrubbed, doctorNames, "[Doctor]")
    scrubbed = replaceNames(scrubbed, patientNames, "[Patient]")
    scrubbed = TITLE_BEFORE_DOCTOR.replace(scrubbed, "[Doctor]")
    scrubbed = TITLED_NAME.replace(scrubbed, "[Doctor]")
    return scrubbed
}

/** Replaces each word of each name in [names] (titles skipped) with [placeholder]. */
private fun replaceNames(text: String, names: List<String>, placeholder: String): String =
    names.flatMap { name -> name.split(' ', '.', ',').map { it.trim() } }
        .filter { it.length >= MIN_NAME_LENGTH && it.lowercase() !in TITLES }
        .distinct()
        .fold(text) { current, word ->
            Regex("\\b${Regex.escape(word)}\\b", RegexOption.IGNORE_CASE).replace(current, placeholder)
        }

/** Words that are titles, not names, so "Dr." alone does not hide every "Dr." in the text. */
private val TITLES = setOf("dr", "doctor", "mr", "mrs", "ms", "miss", "mx", "prof")

/** One-letter "names" (initials) would replace that letter everywhere, so they are skipped. */
private const val MIN_NAME_LENGTH = 2

private val EMAIL = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")

/** Canadian postal code, for example "V3W 2M8". */
private val POSTAL_CODE = Regex("\\b[A-Za-z]\\d[A-Za-z][ -]?\\d[A-Za-z]\\d\\b")

/** North American phone number, for example "604-555-0123" or "(604) 555 0123". */
private val PHONE = Regex("(?<!\\d)(\\+?1[ .-]?)?\\(?\\d{3}\\)?[ .-]?\\d{3}[ .-]?\\d{4}(?!\\d)")

/** Nine or more digits in a row (spaces and dashes allowed), such as a health card number. */
private val LONG_NUMBER = Regex("(?<!\\d)\\d(?:[ -]?\\d){8,}(?!\\d)")

/** "Dr. [Doctor]" or "Doctor [Doctor]", left behind when a name was replaced after its title. */
private val TITLE_BEFORE_DOCTOR = Regex("\\b(?:Dr\\.?|Doctor)\\s+\\[Doctor]", RegexOption.IGNORE_CASE)

/** A doctor called by name who was not in [doctorNames], for example "Dr. Patel". */
private val TITLED_NAME = Regex("\\bDr\\.?\\s+[A-Z][\\p{L}'-]+")
