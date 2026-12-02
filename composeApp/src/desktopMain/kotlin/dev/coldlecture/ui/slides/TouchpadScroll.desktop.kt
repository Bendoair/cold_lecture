package dev.coldlecture.ui.slides

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.awt.event.MouseEvent

private val isLinux = System.getProperty("os.name").orEmpty().lowercase().contains("linux")

/** Distance scrolled per sideways touchpad "click" from X11. */
private val StepPerClick = 40.dp

/**
 * On X11 (and XWayland) sideways touchpad scrolling is X buttons 6/7. JDK's XWindow only treats
 * buttons 4/5 as the wheel and reports 6/7 as plain presses of AWT buttons 4 (left) and 5 (right),
 * so Compose never scrolls. Turn those presses back into horizontal scrolling.
 *
 * Linux only: on Windows/macOS AWT buttons 4/5 are real Back/Forward mouse buttons.
 */
actual fun Modifier.touchpadHorizontalScroll(state: ScrollState, enabled: Boolean): Modifier =
    if (!enabled || !isLinux) this else pointerInput(state) {
        val step = StepPerClick.toPx()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Press) continue
                val awt = event.nativeEvent as? MouseEvent ?: continue
                val direction = when (awt.button) {
                    4 -> -1f
                    5 -> 1f
                    else -> continue
                }
                state.dispatchRawDelta(direction * step)
                event.changes.forEach { it.consume() }
            }
        }
    }
