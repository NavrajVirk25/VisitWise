package ca.kpu.visitwise.core

/**
 * Reads a number typed into a decimal field, or returns null if [text] is not a finite number.
 * Shared by every form that takes numbers, such as add-medication and add-health-entry.
 *
 * A comma is accepted as the decimal separator because Android's number keyboard shows one in
 * languages such as French, where "2,5" means 2.5.
 */
fun parseDecimalInput(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
