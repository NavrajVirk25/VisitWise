package ca.kpu.visitwise.medications

/** One or more whitespace characters in a row, collapsed to a single space. */
private val WHITESPACE_RUN = Regex("\\s+")

/**
 * Returns the base ingredient of a Health Canada ingredient name: upper case, trimmed, with the
 * salt form removed. For example "AMLODIPINE (AMLODIPINE BESYLATE)" becomes "AMLODIPINE".
 *
 * Health Canada writes the salt form in brackets after the base name. Two products can use
 * different salts of the same drug, so comparing base names is what finds a duplicate
 * ingredient. Names without brackets are only trimmed and upper-cased.
 */
fun baseIngredientName(fullName: String): String {
    // If nothing comes before the bracket, keep the whole name: an empty base name would make
    // every such ingredient look like a duplicate of the others.
    val base = fullName.substringBefore('(').ifBlank { fullName }
    return base.trim().replace(WHITESPACE_RUN, " ").uppercase()
}
