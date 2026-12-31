package com.pyqcr.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.StarHalf
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A rating bar that supports 0.5-star increments.
 * Uses Material Icons for star display.
 *
 * When [onRatingChange] is provided and [rating] is greater than zero, a compact
 * clear control is shown next to the rating. In read-only mode the control is
 * omitted because it has no effect.
 */
@Composable
fun RatingBar(
    rating: Float,
    onRatingChange: ((Float) -> Unit)? = null,
    starSize: Dp = 32.dp,
    starColor: Color = Color(0xFFFFB300),
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        // Keep the labelled clear button from crowding narrow layouts. The
        // icon remains a clearly described, accessible button in compact mode.
        val showClearLabel = maxWidth == Dp.Infinity || maxWidth >= 268.dp

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (i in 1..5) {
                val starValue = i.toFloat()
                val icon = when {
                    rating >= starValue -> Icons.Filled.Star
                    rating >= starValue - 0.5f -> Icons.Filled.StarHalf
                    else -> Icons.Filled.StarBorder
                }

                if (onRatingChange != null) {
                    IconButton(
                        onClick = {
                            val newRating = if (rating == starValue) {
                                starValue - 0.5f  // Toggle half
                            } else {
                                starValue
                            }
                            onRatingChange(newRating.coerceIn(0f, 5f))
                        },
                        modifier = Modifier.size(starSize)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = "Star $i",
                            tint = starColor,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = "Star $i",
                        tint = starColor,
                        modifier = Modifier.size(starSize)
                    )
                }
            }

            Text(
                text = if (rating <= 0f) "Unrated" else String.format("%.1f", rating),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (onRatingChange != null && rating > 0f) {
                TextButton(
                    onClick = { onRatingChange(0f) },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (showClearLabel) null else "Clear rating",
                        modifier = Modifier.size(18.dp)
                    )
                    if (showClearLabel) {
                        Text(
                            text = "Clear",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
