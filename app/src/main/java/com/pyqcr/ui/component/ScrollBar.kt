package com.pyqcr.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Thin floating scroll indicator overlaid on the right edge of a scrolling
 * list. Follows the first visible item (index + fractional offset) so the
 * thumb moves smoothly, and fades out shortly after the gesture ends.
 */
@Composable
private fun FloatingScrollBar(
    firstIndex: Int,
    firstOffsetFraction: Float,
    visibleCount: Int,
    totalCount: Int,
    isScrolling: Boolean,
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            visible = true
        } else {
            delay(900)
            visible = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "scrollBarAlpha"
    )
    if (alpha <= 0.01f) return
    if (totalCount <= 0 || visibleCount <= 0) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val thumbFraction = (visibleCount.toFloat() / totalCount).coerceIn(0.06f, 1f)
        val thumbHeight = maxHeight * thumbFraction
        val maxTop = maxHeight - thumbHeight
        val maxFirst = (totalCount - visibleCount).coerceAtLeast(1)
        val progress = if (totalCount > visibleCount) {
            ((firstIndex + firstOffsetFraction) / maxFirst).coerceIn(0f, 1f)
        } else {
            0f
        }
        Box(
            modifier = Modifier
                // Anchored to the TOP of the grid: offset() is applied from the
                // aligned position, so CenterEnd would start the thumb halfway
                // down the screen at scroll position 0.
                .align(Alignment.TopEnd)
                .offset(y = maxTop * progress)
                .padding(end = 3.dp)
                .width(5.dp)
                .height(thumbHeight)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1A1A1A).copy(alpha = 0.55f * alpha))
        )
    }
}

/** Scroll bar for a [LazyGridState] grid (album grids, folder list, tag images). */
@Composable
fun GridScrollBar(state: LazyGridState, modifier: Modifier = Modifier) {
    val info = state.layoutInfo
    val first = info.visibleItemsInfo.firstOrNull()
    val offsetFraction = if (first == null) 0f else {
        val itemHeight = first.size.height.coerceAtLeast(1)
        ((-first.offset.y).toFloat() / itemHeight).coerceIn(0f, 1f)
    }
    FloatingScrollBar(
        firstIndex = first?.index ?: 0,
        firstOffsetFraction = offsetFraction,
        visibleCount = info.visibleItemsInfo.size,
        totalCount = info.totalItemsCount,
        isScrolling = state.isScrollInProgress,
        modifier = modifier
    )
}

/** Scroll bar for a [LazyStaggeredGridState] waterfall grid. */
@Composable
fun StaggeredGridScrollBar(state: LazyStaggeredGridState, modifier: Modifier = Modifier) {
    val info = state.layoutInfo
    val first = info.visibleItemsInfo.firstOrNull()
    val offsetFraction = if (first == null) 0f else {
        val itemHeight = first.size.height.coerceAtLeast(1)
        ((-first.offset.y).toFloat() / itemHeight).coerceIn(0f, 1f)
    }
    FloatingScrollBar(
        firstIndex = first?.index ?: 0,
        firstOffsetFraction = offsetFraction,
        visibleCount = info.visibleItemsInfo.size,
        totalCount = info.totalItemsCount,
        isScrolling = state.isScrollInProgress,
        modifier = modifier
    )
}

/** Scroll bar for a [LazyListState] list (justified grid rows). */
@Composable
fun ListScrollBar(state: LazyListState, modifier: Modifier = Modifier) {
    val info = state.layoutInfo
    val first = info.visibleItemsInfo.firstOrNull()
    val offsetFraction = if (first == null) 0f else {
        val itemHeight = first.size.coerceAtLeast(1)
        ((-first.offset).toFloat() / itemHeight).coerceIn(0f, 1f)
    }
    FloatingScrollBar(
        firstIndex = first?.index ?: 0,
        firstOffsetFraction = offsetFraction,
        visibleCount = info.visibleItemsInfo.size,
        totalCount = info.totalItemsCount,
        isScrolling = state.isScrollInProgress,
        modifier = modifier
    )
}
