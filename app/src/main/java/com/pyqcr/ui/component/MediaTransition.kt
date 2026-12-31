package com.pyqcr.ui.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Window coordinates of the media thumbnails that can be opened full screen.
 *
 * The full screen viewer uses these bounds to zoom out of the picture into the
 * exact thumbnail it was opened from (and back), instead of just fading.
 */
object MediaThumbnailBounds {
    private val bounds = mutableMapOf<String, Rect>()

    fun record(key: String, rect: Rect) {
        if (rect.width > 0f && rect.height > 0f) bounds[key] = rect
    }

    fun of(key: String): Rect? = bounds[key]

    fun clear(key: String) {
        bounds.remove(key)
    }
}

/** Records the on-screen position of a thumbnail so the viewer can zoom to it. */
fun Modifier.recordMediaThumbnail(key: String): Modifier =
    onGloballyPositioned { coordinates ->
        MediaThumbnailBounds.record(key, coordinates.boundsInWindow())
    }

/**
 * Start/end geometry of the zoom transition between a thumbnail and the full
 * screen picture.
 *
 * [scale] is the picture scale when it sits in the thumbnail (1 = full
 * screen), [thumbCenterX/Y] is the thumbnail centre in window coordinates.
 */
data class MediaZoomGeometry(
    val scale: Float,
    val thumbCenterX: Float,
    val thumbCenterY: Float
)

/**
 * Geometry of the zoom transition between a thumbnail and the full screen
 * viewer.
 *
 * [container] is the viewer's rect in window coordinates, [thumbnail] the rect
 * of the thumbnail the media was opened from (null when unknown) and
 * [pictureAspect] the width/height ratio of the displayed picture (0 when
 * unknown — the container ratio is used then).
 */
fun computeMediaZoomGeometry(
    container: Rect,
    thumbnail: Rect?,
    pictureAspect: Float = 0f
): MediaZoomGeometry {
    if (thumbnail == null || container.width <= 0f || container.height <= 0f) {
        // No thumbnail position known — a plain centred zoom still reads as a
        // transition instead of a hard cut.
        return MediaZoomGeometry(0.9f, container.center.x, container.center.y)
    }
    val aspect = if (pictureAspect > 0f) pictureAspect else container.width / container.height
    // The picture as it is drawn full screen (ContentScale.Fit) and as it is
    // drawn inside the thumbnail cell (also fit centred).
    val fullPicture = fittedPictureSize(container.size, aspect)
    val thumbPicture = fittedPictureSize(thumbnail.size, aspect)
    // One uniform factor keeps the picture's aspect ratio; the smaller of the
    // two ratios makes sure the picture never overflows the thumbnail cell.
    val scale = minOf(
        thumbPicture.width / fullPicture.width,
        thumbPicture.height / fullPicture.height
    ).coerceIn(0.05f, 1f)
    return MediaZoomGeometry(scale, thumbnail.center.x, thumbnail.center.y)
}

/** Size of the picture when it fills [container] with ContentScale.Fit. */
fun fittedPictureSize(container: Size, pictureAspect: Float): Size {
    val aspect = if (pictureAspect > 0f) pictureAspect else container.width / container.height
    var width = container.width
    var height = width / aspect
    if (height > container.height) {
        height = container.height
        width = height * aspect
    }
    return Size(width, height)
}
