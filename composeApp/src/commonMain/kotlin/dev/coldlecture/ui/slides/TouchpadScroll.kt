package dev.coldlecture.ui.slides

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier

/**
 * Scrolls [state] sideways from a laptop touchpad where the platform doesn't already turn that
 * gesture into a scroll event. On Linux desktop, Java reports sideways touchpad scrolling as
 * mouse buttons 4/5 instead of wheel events; elsewhere this is a no-op.
 */
expect fun Modifier.touchpadHorizontalScroll(state: ScrollState, enabled: Boolean): Modifier
