package dev.coldlecture.ui.components

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged

/**
 * Knows whether any text field is focused, so global keyboard shortcuts (e.g. arrow keys
 * for slide paging) can stay out of the way while the user is typing.
 *
 * Every text field opts in with [Modifier.marksTextInput].
 */
@Stable
class TextInputFocus {
    private val focused = mutableSetOf<Any>()

    val isActive: Boolean get() = focused.isNotEmpty()

    internal fun set(token: Any, isFocused: Boolean) {
        if (isFocused) focused += token else focused -= token
    }
}

val LocalTextInputFocus = staticCompositionLocalOf { TextInputFocus() }

/**
 * Registers this text field's focus with [LocalTextInputFocus]. Put it on the
 * BasicTextField's own modifier. Clears itself if the field leaves composition while focused.
 */
fun Modifier.marksTextInput(): Modifier = composed {
    val tracker = LocalTextInputFocus.current
    val token = remember { Any() }
    DisposableEffect(tracker) { onDispose { tracker.set(token, false) } }
    onFocusChanged { tracker.set(token, it.isFocused) }
}
