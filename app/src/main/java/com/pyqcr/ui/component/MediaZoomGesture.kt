package com.pyqcr.ui.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged

/**
 * Pinch-to-zoom / drag-to-pan modifier shared by every full-screen viewer.
 *
 * Runs in the Initial pointer pass so a two-finger pinch still zooms when the
 * media underneath is a video/GIF player or another child that handles touch
 * (some media used to swallow the gesture and appeared to be un-zoomable).
 * Single-finger gestures at scale 1 are left unconsumed for the media controls
 * and the viewer's swipe navigation.
 */
fun Modifier.mediaZoomGestures(
    gestureKey: Any?,
    scale: () -> Float,
    onScaleChange: (Float) -> Unit,
    offset: () -> Offset,
    onOffsetChange: (Offset) -> Unit,
    clampOffset: (Offset, Float) -> Offset,
    maxScale: Float = 30f
): Modifier = pointerInput(gestureKey) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var pinching = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            val currentScale = scale()
            if (pressed.size >= 2) {
                pinching = true
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                val newScale = (currentScale * zoomChange).coerceIn(1f, maxScale)
                onScaleChange(newScale)
                onOffsetChange(
                    if (newScale > 1f) {
                        clampOffset(offset() + panChange * newScale, newScale)
                    } else {
                        Offset.Zero
                    }
                )
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            } else if (pressed.size == 1) {
                val change = pressed.first()
                if (pinching) {
                    // After lifting one finger of a pinch, keep panning only
                    // when still zoomed in; never treat it as a swipe.
                    if (currentScale > 1f && change.positionChanged()) {
                        onOffsetChange(
                            clampOffset(offset() + change.positionChange() * currentScale, currentScale)
                        )
                        change.consume()
                    }
                } else if (currentScale > 1f && change.positionChanged()) {
                    onOffsetChange(
                        clampOffset(offset() + change.positionChange() * currentScale, currentScale)
                    )
                    change.consume()
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
