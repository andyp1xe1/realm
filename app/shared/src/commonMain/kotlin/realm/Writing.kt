// What's being written in one feed's composer: a draft that lasts between runs, or the text of an item being edited.
package realm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Editing an item sets the draft aside until it's done. With no [key], the draft isn't kept in [prefs]. */
class Writing(private val prefs: Prefs, private val key: String?) {
    private var draft by mutableStateOf(atEnd(key?.let { prefs.get(name(it)) }.orEmpty()))
    private var edit by mutableStateOf(TextFieldValue(""))

    /** The item whose text is being edited; null while writing something new. */
    var editing by mutableStateOf<Item?>(null)
        private set

    /** What the composer shows. */
    var value: TextFieldValue
        get() = if (editing == null) draft else edit
        set(v) = if (editing == null) draft = v else edit = v

    /** Goes up when text comes from outside, or an edit starts, for the composer to take the focus. */
    var asks by mutableIntStateOf(0)
        private set

    fun edit(item: Item) {
        edit = atEnd(item.text.orEmpty())
        editing = item
        asks++
    }

    /** Back to the draft as it was. */
    fun stopEditing() {
        editing = null
    }

    /** Adds [text] from outside to the end of the draft, never to an item being edited. */
    fun add(text: String) {
        draft = atEnd(if (draft.text.isBlank()) text else draft.text.trimEnd() + "\n" + text)
        asks++
        keep()
    }

    /** The draft was sent. */
    fun clear() {
        draft = TextFieldValue("")
        keep()
    }

    /** Keeps the draft for the next run. */
    fun keep() {
        key?.let { prefs.set(name(it), draft.text.ifBlank { null }) }
    }

    companion object {
        /** Drops the draft kept for the feed [key]. */
        fun forget(prefs: Prefs, key: String) = prefs.set(name(key), null)

        private fun name(key: String) = "draft/$key"

        private fun atEnd(text: String) = TextFieldValue(text, TextRange(text.length))
    }
}
