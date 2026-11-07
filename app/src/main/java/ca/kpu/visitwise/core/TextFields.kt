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

/**
 * Like [setTextIfDifferent], for a field that something else keeps adding to, such as a live
 * transcript. When [text] only adds to what the field shows, just the new part is appended, so
 * the cursor stays wherever the user is editing. When the user is not in the field, the cursor
 * moves to the end so the newest words scroll into view.
 */
fun EditText.showGrowingText(text: String) {
    val shown = this.text.toString()
    if (shown == text) return
    if (text.startsWith(shown)) {
        append(text.substring(shown.length))
        if (!hasFocus()) setSelection(text.length)
    } else {
        setTextIfDifferent(text)
    }
}
