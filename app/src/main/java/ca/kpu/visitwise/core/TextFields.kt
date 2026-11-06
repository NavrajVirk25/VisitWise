package ca.kpu.visitwise.core

import android.widget.EditText

/**
 * Shows [text] in this field, with the cursor at the end, unless the field already shows it.
 *
 * Screens call this every time their state changes. While the user types, the ViewModel
 * already holds what the field shows, so nothing is replaced and the cursor does not jump.
 * When the ViewModel changes the text itself (filling it after rotation, or emptying it after
 * Add), the field is updated.
 */
fun EditText.setTextIfDifferent(text: String) {
    if (this.text.toString() == text) return
    setText(text)
    setSelection(text.length)
}
