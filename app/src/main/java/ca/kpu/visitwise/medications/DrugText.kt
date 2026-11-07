package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.drugs.DrugIngredientInfo

/**
 * An ingredient name that reads like a word rather than a label: the base name with only its
 * first letter in capitals, for example "AMLODIPINE (AMLODIPINE BESYLATE)" becomes "Amlodipine".
 */
fun readableIngredientName(name: String): String =
    baseIngredientName(name).lowercase().replaceFirstChar { it.titlecase() }

/** [ingredient] with its strength, for example "Amlodipine 5 MG", or just the name when none is listed. */
fun readableIngredient(ingredient: DrugIngredientInfo): String =
    listOfNotNull(readableIngredientName(ingredient.name), ingredient.strength).joinToString(" ")
