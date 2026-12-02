package dev.coldlecture.ui.slides

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.coldlecture.ui.theme.Lecture

private val Thickness = 8.dp
private val MinThumb = 28.dp

/**
 * Themed scrollbar for the zoomed slide. Drag anywhere on the track to scroll. Draws nothing
 * when the content fits in that direction (maxValue == 0).
 */
@Composable
fun SlideScrollbar(state: ScrollState, orientation: Orientation, modifier: Modifier = Modifier) {
    if (state.maxValue <= 0 || state.viewportSize <= 0) return
    val colors = Lecture.colors
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val dragged by interaction.collectIsDraggedAsState()
    val vertical = orientation == Orientation.Vertical

    BoxWithConstraints(
        modifier
            .let { if (vertical) it.width(Thickness).fillMaxHeight() else it.height(Thickness).fillMaxWidth() }
            .clip(CircleShape)
            .background(colors.hairline.copy(alpha = if (hovered || dragged) 0.9f else 0.5f))
            .hoverable(interaction),
    ) {
        val trackPx = with(density) { (if (vertical) maxHeight else maxWidth).toPx() }
        val contentPx = (state.viewportSize + state.maxValue).toFloat()
        val thumbPx = (trackPx * state.viewportSize / contentPx).coerceIn(with(density) { MinThumb.toPx() }, trackPx)
        val travelPx = (trackPx - thumbPx).coerceAtLeast(1f)
        val thumbOffsetPx = travelPx * state.value / state.maxValue

        // Dragging the thumb by 1px moves the content by maxValue / travel px.
        val dragState = rememberDraggableState { delta -> state.dispatchRawDelta(delta * state.maxValue / travelPx) }
        // Whole-track drag target; the thumb drawn above has no pointer input, so presses land here.
        Box(
            Modifier
                .matchParentSize()
                .draggable(dragState, orientation, interactionSource = interaction),
        )
        Box(
            Modifier
                .offset { if (vertical) IntOffset(0, thumbOffsetPx.toInt()) else IntOffset(thumbOffsetPx.toInt(), 0) }
                .let {
                    val thumb = with(density) { thumbPx.toDp() }
                    if (vertical) it.fillMaxWidth().height(thumb) else it.fillMaxHeight().width(thumb)
                }
                .clip(CircleShape)
                .background(if (dragged) colors.accent else colors.muted.copy(alpha = if (hovered) 0.85f else 0.6f)),
        )
    }
}
