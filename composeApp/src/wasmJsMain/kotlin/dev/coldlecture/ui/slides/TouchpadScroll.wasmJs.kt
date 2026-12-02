package dev.coldlecture.ui.slides

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier

/** Browsers already deliver sideways touchpad scrolling as horizontal wheel deltas. */
actual fun Modifier.touchpadHorizontalScroll(state: ScrollState, enabled: Boolean): Modifier = this
