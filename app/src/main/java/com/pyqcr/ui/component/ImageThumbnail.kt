package com.pyqcr.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * Square fit-center thumbnail with white background — no cropping.
 * The image is centered within a square box, maintaining aspect ratio.
 * Empty/non-filling area in the square is filled with white.
 * Shows rating badge if rating > 0.
 */
@Composable
fun ImageThumbnail(
    imageUri: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    backgroundColor: Color = Color.White,
    rating: Float = 0f,
    aiScore: Float? = null,
    tagged: Boolean = false
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .aspectRatio(1f)          // Force square
            .background(backgroundColor)
            // Remember where this thumbnail sits so the full screen viewer can
            // zoom out of the picture straight into it.
            .onGloballyPositioned { coordinates ->
                MediaThumbnailBounds.record(imageUri, coordinates.boundsInWindow())
            }
    ) {
        if (imageUri.contains("/video/")) {
            // Videos now preview a REAL frame: the app ImageLoader registers
            // coil-video's VideoFrameDecoder, so a video URI decodes like an
            // image. While decoding — or when the row cannot be read (trashed
            // videos) — the old dark play-tile is the placeholder, and a
            // corner ▶ keeps marking the tile as a video.
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageUri)
                    .size(400)             // Limit decode size
                    .crossfade(true)
                    .build(),
                contentDescription = "Video",
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                loading = { VideoTileFallback() },
                error = { VideoTileFallback() }
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(
                        Color(0xCC000000),
                        shape = MaterialTheme.shapes.small
                    )
                    .padding(1.dp)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageUri)
                    .size(400)             // Limit decode size
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        }

        // Rating badge
        if (rating > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .background(
                        Color(0xCC000000),
                        shape = MaterialTheme.shapes.small
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = String.format("%.1f", rating),
                    color = Color(0xFFFFD700),
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }

        // AI Score badge
        if (aiScore != null && aiScore > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(
                        Color(0xCC000000),
                        shape = MaterialTheme.shapes.small
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = String.format("%.0f", aiScore),
                    color = Color(0xFF00BCD4),
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Tag badge
        if (tagged) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(
                        Color(0xCC000000),
                        shape = MaterialTheme.shapes.small
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Label,
                    contentDescription = "Tagged",
                    tint = Color(0xFFFFB300),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/** Dark play-tile shown while a video frame is still decoding, or when the
 * row cannot be read at all (e.g. trashed media, whose reads are blocked). */
@Composable
private fun VideoTileFallback() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF263238)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.PlayArrow,
            contentDescription = "Video",
            tint = Color.White,
            modifier = Modifier.size(32.dp)
        )
    }
}