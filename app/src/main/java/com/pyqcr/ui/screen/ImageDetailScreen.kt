package com.pyqcr.ui.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.pyqcr.PyqCrApp
import com.pyqcr.ai.AiEditSelectionStore
import com.pyqcr.ai.CropRect
import com.pyqcr.data.db.ImageTagCrossRef
import com.pyqcr.data.db.TagEntity
import com.pyqcr.data.model.ImageItem
import com.pyqcr.data.repository.AlbumRepository
import com.pyqcr.ui.component.MediaThumbnailBounds
import com.pyqcr.ui.component.computeMediaZoomGeometry
import com.pyqcr.ui.component.ActionKey
import com.pyqcr.ui.component.AddToAlbumDialog
import com.pyqcr.ui.component.AppSnackbarHost
import com.pyqcr.ui.component.CopyMoveDestinationDialog
import com.pyqcr.ui.component.GifPlayer
import com.pyqcr.ui.component.MotionPhotoPlayer
import com.pyqcr.ui.component.MoveToAlbumDialog
import com.pyqcr.ui.component.QrCodeEmptyDialog
import com.pyqcr.ui.component.QrCodeResultDialog
import com.pyqcr.ui.component.QrScanResult
import com.pyqcr.ui.component.RatingBar
import com.pyqcr.ui.component.TagChip
import com.pyqcr.ui.component.TextExtractDialog
import com.pyqcr.ui.component.TextExtractEmptyDialog
import com.pyqcr.ui.component.VideoPlayer
import com.pyqcr.ui.component.icon
import com.pyqcr.ui.component.rememberActionMenuConfig
import com.pyqcr.ui.util.BatchMediaHelper
import com.pyqcr.ui.util.FileOperationHelper
import com.pyqcr.util.AiTagSelectionStore
import com.pyqcr.util.FavouriteStore
import com.pyqcr.util.ImageEditSelectionStore
import com.pyqcr.util.ImageTextReader
import com.pyqcr.util.MotionPhotoExtractor
import com.pyqcr.util.PermissionHelper
import com.pyqcr.util.QrCodeReader
import com.pyqcr.util.SafGrantStore
import com.pyqcr.util.WechatGridSelectionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the zoom pan offset across activity recreation (switching to another
 * app and coming back), so the viewer keeps the exact framing.
 */
private val OffsetSaver = listSaver<Offset, Float>(
    save = { listOf(it.x, it.y) },
    restore = { Offset(it[0], it[1]) }
)

/**
 * Full-screen image detail view.
 *
 * - Swipe down anywhere on the image → go back to the thumbnail grid.
 * - Swipe up → reveal rating / tags / file path panel.
 * - Pinch (or double-tap) to zoom in/out; while zoomed, drag to pan.
 * - Left/right swipe → previous/next image (only when not zoomed).
 * - Image fills available screen space on either width or height (ContentScale.Fit,
 *   constrained by parent Box) — no cropping, no overflow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageDetailScreen(
    imageUriRaw: String,
    onBack: () -> Unit,
    onNextImage: () -> Unit = {},
    onPreviousImage: () -> Unit = {},
    onOpenAiRating: () -> Unit = {},
    onOpenAiEdit: () -> Unit = {},
    onOpenWechatGrid: () -> Unit = {},
    onNavigateToImageEdit: () -> Unit = {},
    hasNextImage: Boolean = true,
    hasPreviousImage: Boolean = true,
    // +1 = arrived by swiping left (slide in from the right), -1 = arrived by
    // swiping right, 0 = opened from the grid (no slide).
    enterDirection: Int = 0
) {
    // URL-decode the URI — Navigation Compose encodes it to avoid path-segment issues
    val imageUri = Uri.decode(imageUriRaw)

    // Plain video file (content://media/.../video/...) — the folder browse now
    // shows videos beside images, so the detail screen must PLAY them instead
    // of trying to decode a thumbnail.
    val isVideo = imageUri.contains("/video/")

    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val imageDao = app.database.imageDao()
    val tagDao = app.database.tagDao()
    val repository = remember {
        AlbumRepository(context, app.database)
    }

    var imageItem by remember { mutableStateOf<ImageItem?>(null) }
    // Videos are not in the Room image table — their metadata is read live from
    // MediaStore so the Info dialog can show folder / size / length for them too.
    var videoMeta by remember(imageUri) {
        mutableStateOf<FileOperationHelper.VideoMetadata?>(null)
    }
    var tags by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var allTags by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var rating by remember { mutableFloatStateOf(0f) }
    var newTagName by remember { mutableStateOf("") }
    var showAddTag by remember { mutableStateOf(false) }
    var showDetailPanel by rememberSaveable { mutableStateOf(false) } // Swipe-up action bar
    var showInfoDialog by remember { mutableStateOf(false) }  // Details (metadata/rating)
    var showTagsDialog by remember { mutableStateOf(false) }  // Tags editor
    // QR reading lives here (the single-image swipe-up bar) rather than in the
    // batch menu — the photo on screen is the only one that matters.
    var qrScanning by remember(imageUri) { mutableStateOf(false) }
    var qrResults by remember(imageUri) { mutableStateOf<List<QrScanResult>?>(null) }
    var qrEmpty by remember(imageUri) { mutableStateOf(false) }
    // On-device OCR from the swipe-up bar (offline ML Kit, no API key).
    var textExtracting by remember(imageUri) { mutableStateOf(false) }
    var extractedText by remember(imageUri) { mutableStateOf<String?>(null) }
    var textEmpty by remember(imageUri) { mutableStateOf(false) }
    var showTextChoiceDialog by remember(imageUri) { mutableStateOf(false) }
    var showTextAreaDialog by remember(imageUri) { mutableStateOf(false) }
    var showRateDialog by remember { mutableStateOf(false) }
    var ratingDraft by remember { mutableFloatStateOf(0f) }
    var showAddToAlbumDialog by remember { mutableStateOf(false) }
    var showMoveToAlbumDialog by remember { mutableStateOf(false) }
    var expandedActionLevelId by remember { mutableStateOf<String?>(null) }
    val actionMenuConfig = rememberActionMenuConfig()
    // Set when a move destination failed the write probe — the picker below
    // opens so the write can succeed through a granted tree instead.
    var retryFolderPick by remember(imageUri) { mutableStateOf<File?>(null) }
    val coroutineScope = rememberCoroutineScope()

    fun scanQr() {
        if (qrScanning) return
        coroutineScope.launch {
            qrScanning = true
            val text = withContext(Dispatchers.IO) { QrCodeReader.decode(context, imageUri) }
            qrScanning = false
            if (text == null) {
                qrEmpty = true
            } else {
                val label = imageItem?.displayName
                    ?: runCatching { FileOperationHelper.getFileName(context, imageUri) }
                        .getOrDefault("Image")
                qrResults = listOf(QrScanResult(label, text))
            }
        }
    }

    fun extractText(cropRect: CropRect? = null) {
        if (textExtracting) return
        coroutineScope.launch {
            textExtracting = true
            val text = withContext(Dispatchers.IO) {
                ImageTextReader.extract(context, imageUri, cropRect)
            }
            textExtracting = false
            if (text == null) {
                textEmpty = true
            } else {
                extractedText = text
            }
        }
    }

    // Used to detect gesture directions with thresholds
    val swipeThreshold = with(LocalDensity.current) { 60.dp.toPx() }
    var dragVerticalAccum by remember { mutableFloatStateOf(0f) }

    // Pinch-zoom state for the enlarged image (scale 1 = fitted, >1 = zoomed in).
    // Swipe navigation is only active while scale == 1; while zoomed, single-finger
    // drags pan the image instead. Both values are saveable so the viewer keeps
    // the same framing after the activity is recreated.
    var scale by rememberSaveable { mutableFloatStateOf(1f) }
    var offset by rememberSaveable(stateSaver = OffsetSaver) { mutableStateOf(Offset.Zero) }

    // Swipe feedback: the photo itself never moves. A soft directional arrow
    // fades in while the finger travels so the user knows which way the swipe
    // is heading, and fades out once the gesture has been carried out.
    var hintActive by remember { mutableStateOf(false) }
    // 1 = right, -1 = left, 2 = up, 3 = down (kept after the hint fades so the
    // arrow does not flip while it is animating out).
    var hintArrow by remember { mutableIntStateOf(1) }
    // Decided when a scale-1 gesture ends: 0 none, 1 next, 2 previous, 3 back,
    // 4 reveal the action bar, 5 settle in place. Plain state (not Animatable)
    // because the pointer loop runs inside awaitEachGesture, whose restricted
    // suspension scope cannot call ordinary suspend functions — the outcome is
    // carried out in the effect below.
    var pendingSwipe by remember { mutableIntStateOf(0) }
    // One outcome at a time: a second swipe that finishes while the first is
    // still being applied must not pop the back stack again (double swipe-down
    // used to pop both the viewer and the album, leaving a blank screen).
    // Keyed on the photo so swiping to a neighbour re-arms it.
    var swipeLocked by remember(imageUri) { mutableStateOf(false) }

    // Size of the image viewport (px) — used to clamp the pan so the zoomed
    // image can never be dragged entirely out of view.
    var viewSize by remember { mutableStateOf(Size.Zero) }

    // ---- Zoom transition between the thumbnail and the full screen viewer ---
    // The picture enters the screen by growing out of the thumbnail it was
    // opened from, and shrinks back into it when the viewer is dismissed
    // (swipe down or back). [zoomProgress] is 0 = thumbnail, 1 = full screen.
    var zoomProgress by remember(imageUri) {
        mutableFloatStateOf(
            if (enterDirection == 0 && MediaThumbnailBounds.of(imageUri) != null) 0f else 1f
        )
    }
    var containerWindowRect by remember { mutableStateOf(Rect.Zero) }
    // True while the viewer shrinks back into its thumbnail — the whole
    // screen then fades out so the grid underneath takes over.
    var zoomingOut by remember { mutableStateOf(false) }

    // Aspect ratio of the picture, used to fit it into the thumbnail exactly.
    val pictureAspect: Float = remember(imageItem) {
        val item = imageItem
        if (item != null && item.width > 0 && item.height > 0) {
            item.width.toFloat() / item.height.toFloat()
        } else {
            0f
        }
    }

    // Grow out of the thumbnail the first time the picture is shown. Only the
    // "opened from a grid" case animates — swiping to the next photo inside the
    // viewer stays full screen. The guard keeps the animation from restarting
    // when the layout reports slightly different bounds.
    var zoomAnimatedUri by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(imageUri, containerWindowRect) {
        if (zoomAnimatedUri == imageUri) return@LaunchedEffect
        // Wait until the viewer has a real size — before that the geometry
        // (and therefore the zoom start point) is not known yet.
        if (containerWindowRect.width <= 0f) return@LaunchedEffect
        if (enterDirection == 0 && MediaThumbnailBounds.of(imageUri) != null) {
            zoomAnimatedUri = imageUri
            zoomProgress = 0f
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(280)
            ) { fraction, _ ->
                zoomProgress = fraction
            }
        } else {
            zoomAnimatedUri = imageUri
            zoomProgress = 1f
        }
    }

    // Shrink back into the thumbnail, then leave the screen.
    suspend fun animateZoomOut() {
        if (MediaThumbnailBounds.of(imageUri) == null) return
        zoomingOut = true
        animate(
            initialValue = zoomProgress,
            targetValue = 0f,
            animationSpec = tween(220)
        ) { fraction, _ ->
            zoomProgress = fraction
        }
    }

    // The transform that maps the full screen picture onto its thumbnail.
    val zoomGeometry = remember(containerWindowRect, pictureAspect, imageUri) {
        computeMediaZoomGeometry(
            container = containerWindowRect,
            thumbnail = MediaThumbnailBounds.of(imageUri),
            pictureAspect = pictureAspect
        )
    }
    val zoomScale = lerp(zoomGeometry.scale, 1f, zoomProgress)
    val zoomOffsetX = (zoomGeometry.thumbCenterX - containerWindowRect.center.x) * (1f - zoomProgress)
    val zoomOffsetY = (zoomGeometry.thumbCenterY - containerWindowRect.center.y) * (1f - zoomProgress)

    // System Back leaves the viewer too — shrink the picture back into its
    // thumbnail first so the return reads as one continuous motion.
    BackHandler {
        coroutineScope.launch {
            animateZoomOut()
            onBack()
        }
    }

    // Runs the swipe outcome OUTSIDE the pointer-input restricted scope.
    LaunchedEffect(pendingSwipe) {
        if (pendingSwipe != 0) {
            swipeLocked = true
            when (pendingSwipe) {
                // A beat of the direction hint first, then navigate.
                1 -> {
                    delay(110)
                    onNextImage()
                }
                2 -> {
                    delay(110)
                    onPreviousImage()
                }
                // Swipe down closes the viewer — shrink the picture back into
                // its thumbnail first, then leave the screen.
                3 -> {
                    delay(110)
                    animateZoomOut()
                    onBack()
                }
                4 -> showDetailPanel = true
            }
            hintActive = false
            // 1/2/3 leave or replace this screen; 4/5 keep it on-screen and
            // should accept the next gesture.
            if (pendingSwipe == 4 || pendingSwipe == 5) swipeLocked = false
            pendingSwipe = 0
        }
    }

    // A freshly swiped-in photo fades in from a dimmed state — a quiet cue that
    // the swipe worked, without moving the image.
    var enterFade by remember(imageUri) { mutableFloatStateOf(1f) }
    LaunchedEffect(imageUri, viewSize.width) {
        if (enterDirection != 0 && viewSize.width > 0f) {
            enterFade = 0.35f
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(180)
            ) { fraction, _ ->
                enterFade = 0.35f + 0.65f * fraction
            }
        }
    }

    // Motion-photo state: [motionVideoPath] is the cache file with the embedded
    // MP4 (null = not a motion photo); [showMotionVideo] toggles the video surface.
    var motionVideoPath by remember(imageUri) { mutableStateOf<String?>(null) }
    var showMotionVideo by remember { mutableStateOf(false) }

    // ---- AI queue / favourite state for the swipe-up toggle buttons ----
    // (Same stores as the album's batch menu: pyqcr_ai_select prefs for AI
    // Ranking, AiEditSelectionStore for AI Edit, MediaStore IS_FAVORITE for
    // the favourite flag.)
    var aiSelectedUris by remember(imageUri) { mutableStateOf(loadImageAiSelectedUris(context)) }
    var aiEditSource by remember(imageUri) {
        mutableStateOf(AiEditSelectionStore.loadSourceUris(context).contains(imageUri))
    }
    var aiEditTarget by remember(imageUri) {
        mutableStateOf(AiEditSelectionStore.loadTargetUris(context).contains(imageUri))
    }
    var isFavourite by remember(imageUri) { mutableStateOf(FavouriteStore.isFavourite(context, imageUri)) }
    // Keep the heart in sync with the flag when the app returns to the
    // foreground (e.g. the image was favourited in the system gallery).
    val lifeOwner = LocalLifecycleOwner.current
    DisposableEffect(lifeOwner, imageUri) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isFavourite = FavouriteStore.isFavourite(context, imageUri)
            }
        }
        lifeOwner.lifecycle.addObserver(observer)
        onDispose { lifeOwner.lifecycle.removeObserver(observer) }
    }
    var showAiEditRoleDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Favourite marking: the platform favourite-request dialog is the PRIMARY
    // method — the media provider itself persists IS_FAVORITE (works even for
    // rows the app does not own). On Android 11/12 (no favourite-request
    // dialog) a WRITE-ACCESS request is launched first, and the direct
    // IS_FAVORITE write runs only after the provider grants access — so the
    // flag persists even for rows this app does not own. The plain direct
    // write remains the last-resort fallback.
    var pendingFavouriteValue by remember { mutableStateOf(false) }
    var pendingFavouriteNeedsWriteGrant by remember { mutableStateOf(false) }
    val favouriteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        coroutineScope.launch {
            if (pendingFavouriteNeedsWriteGrant) {
                // Android 11/12 path: the dialog granted write access to this
                // row — now the direct flag write persists even for photos this
                // app does not own.
                pendingFavouriteNeedsWriteGrant = false
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    val ok = withContext(Dispatchers.IO) {
                        FavouriteStore.setFavourite(context, imageUri, pendingFavouriteValue)
                    }
                    isFavourite = withContext(Dispatchers.IO) {
                        FavouriteStore.isFavourite(context, imageUri)
                    }
                    FavouriteStore.notifyFavouriteChanged(context, listOf(imageUri))
                    if (isFavourite == pendingFavouriteValue) {
                        withContext(Dispatchers.IO) {
                            FavouriteStore.syncFavouriteAlbum(
                                context, listOf(imageUri), pendingFavouriteValue
                            )
                        }
                    }
                    snackbarHostState.showSnackbar(
                        if (ok) {
                            if (pendingFavouriteValue) "Marked as favourite" else "Removed from favourites"
                        } else {
                            "Could not update favourite"
                        }
                    )
                } else {
                    snackbarHostState.showSnackbar("Write access was not granted")
                }
            } else {
                // Re-read the real flag on ANY result — some ROMs report
                // RESULT_CANCELED even though the platform dialog applied it.
                isFavourite = withContext(Dispatchers.IO) {
                    FavouriteStore.isFavourite(context, imageUri)
                }
                // Make the new flag visible to OEM galleries immediately.
                FavouriteStore.notifyFavouriteChanged(context, listOf(imageUri))
                if (isFavourite == pendingFavouriteValue) {
                    // Publish/remove the real copy in Pictures/PYQAlbum/
                    // Favourites — WeChat's picker only lists image files.
                    withContext(Dispatchers.IO) {
                        FavouriteStore.syncFavouriteAlbum(
                            context, listOf(imageUri), pendingFavouriteValue
                        )
                    }
                }
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    if (isFavourite == pendingFavouriteValue) {
                        snackbarHostState.showSnackbar(
                            if (pendingFavouriteValue) "Marked as favourite" else "Removed from favourites"
                        )
                    } else {
                        // The ROM claimed success but the provider flag did not
                        // change — the user deserves honest feedback.
                        snackbarHostState.showSnackbar(
                            "This device did not apply the favourite change"
                        )
                    }
                }
            }
        }
    }

    // Toggle this image in/out of the AI Rating queue (same as batch menu's
    // "AI Rating" item) — feedback mirrors the batch menu snackbar.
    val toggleAiRanking: () -> Unit = {
        val wasSelected = imageUri in aiSelectedUris
        aiSelectedUris = if (wasSelected) aiSelectedUris - imageUri else aiSelectedUris + imageUri
        saveImageAiSelectedUris(context, aiSelectedUris)
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                if (wasSelected) "Removed from AI Rating" else "Added to AI Rating"
            )
        }
    }

    // Toggle the favourite flag (MediaStore IS_FAVORITE, API 30+).
    // Android 13+: the platform favourite-request dialog is the PRIMARY path —
    // the media provider performs the write itself, which is exactly what OEM
    // galleries (HONOR "My favourites", Samsung, …) sync into their own album.
    // Android 11/12 has no favourite dialog: direct verified write first, then
    // the write-access bridge for rows this app does not own.
    val toggleFavourite: () -> Unit = {
        if (!FavouriteStore.supported) {
            coroutineScope.launch { snackbarHostState.showSnackbar("Favourite requires Android 11+") }
        } else {
            val newValue = !isFavourite
            coroutineScope.launch {
                val sender = FavouriteStore.createFavoriteRequest(
                    context, listOf(imageUri), newValue
                )
                if (sender != null) {
                    pendingFavouriteValue = newValue
                    pendingFavouriteNeedsWriteGrant = false
                    favouriteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                } else {
                    val ok = withContext(Dispatchers.IO) {
                        FavouriteStore.setFavourite(context, imageUri, newValue)
                    }
                    if (ok) {
                        isFavourite = newValue
                        withContext(Dispatchers.IO) {
                            FavouriteStore.syncFavouriteAlbum(
                                context, listOf(imageUri), newValue
                            )
                        }
                        snackbarHostState.showSnackbar(
                            if (newValue) "Marked as favourite" else "Removed from favourites"
                        )
                    } else {
                        val writeSender = FavouriteStore.createWriteAccessRequest(
                            context, listOf(imageUri)
                        )
                        if (writeSender != null) {
                            pendingFavouriteValue = newValue
                            pendingFavouriteNeedsWriteGrant = true
                            favouriteLauncher.launch(IntentSenderRequest.Builder(writeSender).build())
                        } else {
                            snackbarHostState.showSnackbar("Could not update favourite")
                        }
                    }
                }
            }
        }
    }

    // Apply an AI Edit role toggle for this image (add if absent, remove if
    // present) — same source/target semantics as the batch menu's role dialog.
    val toggleAiEditRole: (Boolean) -> Unit = { asSource ->
        showAiEditRoleDialog = false
        if (asSource) {
            val currentlySource = AiEditSelectionStore.loadSourceUris(context).contains(imageUri)
            if (currentlySource) {
                AiEditSelectionStore.saveSourceUris(
                    context, AiEditSelectionStore.loadSourceUris(context) - imageUri
                )
                aiEditSource = false
                coroutineScope.launch { snackbarHostState.showSnackbar("Removed from AI Edit source") }
            } else {
                AiEditSelectionStore.addSource(context, imageUri)
                aiEditSource = true
                aiEditTarget = false
                coroutineScope.launch { snackbarHostState.showSnackbar("Added as AI Edit source") }
            }
        } else {
            val currentlyTarget = AiEditSelectionStore.loadTargetUris(context).contains(imageUri)
            if (currentlyTarget) {
                AiEditSelectionStore.saveTargetUris(
                    context, AiEditSelectionStore.loadTargetUris(context) - imageUri
                )
                aiEditTarget = false
                coroutineScope.launch { snackbarHostState.showSnackbar("Removed from AI Edit target") }
            } else {
                val targets = (AiEditSelectionStore.loadTargetUris(context) + imageUri)
                    .minus(AiEditSelectionStore.loadSourceUris(context))
                AiEditSelectionStore.saveTargetUris(context, targets)
                AiEditSelectionStore.saveSourceUris(
                    context, AiEditSelectionStore.loadSourceUris(context) - imageUri
                )
                aiEditTarget = true
                aiEditSource = false
                coroutineScope.launch { snackbarHostState.showSnackbar("Added as AI Edit target") }
            }
        }
    }

    // ---- Batch-menu actions on the swipe-up panel ----
    // The same operations the album's batch ⋮ menu offers, applied to this
    // single image: resize / rename / copy / move / move-to-vault / delete.

    var showResizeDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameBaseDraft by remember { mutableStateOf("") }
    var renameExtDraft by remember { mutableStateOf("") }

    /** Load the file name into the rename dialog (same behaviour as the batch menu). */
    val openRenameDialog: () -> Unit = {
        coroutineScope.launch {
            val name = withContext(Dispatchers.IO) {
                FileOperationHelper.displayNameOf(context, imageUri)
            }
            if (name.isNullOrBlank()) {
                snackbarHostState.showSnackbar("Could not read the file name")
            } else {
                val dot = name.lastIndexOf('.')
                if (dot > 0) {
                    renameBaseDraft = name.substring(0, dot)
                    renameExtDraft = name.substring(dot + 1)
                } else {
                    renameBaseDraft = name
                    renameExtDraft = ""
                }
                showRenameDialog = true
            }
        }
    }
    var destinationDialogOp by remember { mutableStateOf("copy") }
    var showDestinationDialog by remember { mutableStateOf(false) }
    var targetFolderForOperation by remember { mutableStateOf<File?>(null) }
    var selectedTreeUri by remember { mutableStateOf<Uri?>(null) }

    // System trash/delete confirmation (API 30+); on success refresh the album
    // DB and leave the detail screen (the image no longer exists).
    var pendingDeleteUris by remember { mutableStateOf<List<String>?>(null) }
    var pendingDeleteMessage by remember { mutableStateOf("") }
    // Shown when the delete could not remove the file; holds the provider
    // details so the clone behaviour can be reported verbatim.
    var deleteDebugReport by remember { mutableStateOf<String?>(null) }

    /**
     * Single place for delete feedback: exactly ONE popup — a toast with the
     * verified count — plus a logcat line. The dark snackbar bar used to repeat
     * the same outcome underneath, so a delete showed two popups at once. A
     * delete that removed nothing says so whatever flow had announced.
     * Declared before first use (Kotlin local declarations cannot be
     * forward-referenced).
     */
    fun reportDeleteOutcome(done: Int, total: Int, template: String? = null) {
        val wording = template?.takeIf { it.isNotBlank() }
        val text = when {
            done <= 0 -> "Could not delete $total file(s)"
            wording != null -> wording.replace("{n}", "$done/$total")
            else -> "Deleted $done/$total file(s)"
        }
        try {
            Toast.makeText(
                context,
                text,
                if (done == total) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            android.util.Log.w("ImageDetail", "delete toast failed", e)
        }
        android.util.Log.i("ImageDetail", text)
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingDeleteUris
        val approved = result.resultCode == android.app.Activity.RESULT_OK
        pendingDeleteUris = null
        if (pending != null) {
            coroutineScope.launch {
                // The OS can say OK and still leave the row behind, and some
                // ROMs apply the trash while reporting RESULT_CANCELED — or set
                // the bin flag a moment after the dialog closed, which the
                // grace period below catches.
                val survivors = withContext(Dispatchers.IO) {
                    FileOperationHelper.survivingUris(
                        context, pending, FileOperationHelper.BIN_SETTLE_MS
                    )
                }
                val done = pending.size - survivors.size
                withContext(Dispatchers.IO) {
                    repository.refreshImagesFromMediaStore()
                }
                if (done > 0) {
                    reportDeleteOutcome(done, pending.size, pendingDeleteMessage)
                    onBack()
                } else if (approved) {
                    reportDeleteOutcome(0, pending.size)
                } else {
                    try {
                        Toast.makeText(context, "Delete cancelled", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                    }
                }
                if (survivors.isNotEmpty() && approved) {
                    deleteDebugReport =
                        "${done} of ${pending.size} file(s) deleted\n\n" +
                            FileOperationHelper.safeDeleteFailure(context, survivors)
                }
            }
        }
    }

    // Failure details for a delete that did not remove the file: volume form,
    // row owner, resolved path, SAF reachability. Copyable so the exact clone
    // behaviour can be reported.
    deleteDebugReport?.let { report ->
        AlertDialog(
            onDismissRequest = { deleteDebugReport = null },
            title = { Text("Delete failed — details") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(report, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        val cm = context.getSystemService(
                            android.content.Context.CLIPBOARD_SERVICE
                        ) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(
                            android.content.ClipData.newPlainText("delete", report)
                        )
                    } catch (_: Exception) {
                    }
                    deleteDebugReport = null
                }) { Text("Copy & close") }
            },
            dismissButton = {
                TextButton(onClick = { deleteDebugReport = null }) { Text("Close") }
            }
        )
    }

    // ---- delete orchestration -------------------------------------------
    //
    // attemptDelete() removes what it can with no prompt and reports what it
    // still needs: All files access — offered once per install, and the grant
    // is remembered forever — or the platform's "move to trash?" dialog. No
    // SAF folder picker is ever opened for a delete. Mirrors the album batch.
    var deleteJob by remember { mutableStateOf<DetailDeleteJob?>(null) }
    // The effect below is keyed on this counter, NOT on deleteJob: writing the
    // key from inside the effect would cancel the coroutine that is running it
    // ("The coroutine scope left the composition") and abort the delete.
    var deleteRequestId by remember { mutableIntStateOf(0) }
    var deleteJobInFlight by remember { mutableStateOf<DetailDeleteJob?>(null) }

    /** Queue [job] and wake the delete effect (used for first deletes and retries). */
    fun startDeleteJob(job: DetailDeleteJob) {
        deleteJob = job
        deleteRequestId += 1
    }

    var pendingAllFilesDelete by remember { mutableStateOf<List<String>?>(null) }

    /**
     * Last-resort delete when the platform dialog cannot be used or opened
     * (a clone usually refuses). Deletes the file directly, then always
     * reports the verified count and, on failure, the diagnostics dialog.
     */
    fun directDeleteFallback(pending: List<String>, message: String) {
        coroutineScope.launch {
            val removed = withContext(Dispatchers.IO) {
                FileOperationHelper.forceDeleteByPath(context, pending)
            }
            // A ROM can apply a trash request even though launching its dialog
            // failed (or answered 0 rows). Verify the rows themselves before
            // calling this a failure — a bin item has left the gallery.
            val survivors = withContext(Dispatchers.IO) {
                FileOperationHelper.survivingUris(
                    context,
                    pending.filterNot { it in removed },
                    FileOperationHelper.BIN_SETTLE_MS
                )
            }
            val gone = pending.size - survivors.size
            if (gone > 0) {
                reportDeleteOutcome(gone, pending.size, message)
                withContext(Dispatchers.IO) {
                    repository.refreshImagesFromMediaStore()
                }
                onBack()
            } else {
                reportDeleteOutcome(0, pending.size)
                deleteDebugReport =
                    "0 of ${pending.size} file(s) deleted\n\n" +
                        FileOperationHelper.safeDeleteFailure(context, survivors)
                withContext(Dispatchers.IO) {
                    repository.refreshImagesFromMediaStore()
                }
            }
        }
    }

    /** Ask the platform for consent to trash [pending] (API 30+). */
    fun launchTrashConsent(pending: List<String>, message: String) {
        val sender = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            // A clone can throw here instead of returning null — treat it as
            // "no request available" and fall through to the direct delete.
            try {
                FileOperationHelper.createTrashRequest(context, pending)
            } catch (e: Exception) {
                android.util.Log.w("ImageDetail", "createTrashRequest failed", e)
                null
            }
        } else {
            null
        }
        if (sender == null) {
            // No consent request can be built (a clone refuses one, some ROMs
            // reject foreign media). Delete the file directly instead.
            directDeleteFallback(pending, message)
            return
        }
        pendingDeleteUris = pending
        pendingDeleteMessage = message
        try {
            deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } catch (e: Exception) {
            // Dialog cannot be opened (clone / stripped DocumentsUI) — never
            // dead-end: delete directly and report.
            android.util.Log.w("ImageDetail", "trash consent dialog unavailable", e)
            pendingDeleteUris = null
            directDeleteFallback(pending, message)
        }
    }

    val deleteAllFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val job = deleteJobInFlight
        deleteJobInFlight = null
        val pending = pendingAllFilesDelete
        pendingAllFilesDelete = null
        if (job != null) {
            startDeleteJob(job.copy(uris = pending ?: job.uris, askAllFiles = false))
        }
    }

    LaunchedEffect(deleteRequestId) {
        val job = deleteJob ?: return@LaunchedEffect
        deleteJobInFlight = job
        // Immediate feedback so the delete is never silent, even if a later
        // stage throws or the platform dialog refuses to appear.
        try {
            Toast.makeText(
                context,
                "Deleting ${job.uris.size} file(s)…",
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Exception) {
        }
        val outcome = try {
            withContext(Dispatchers.IO) {
                FileOperationHelper.attemptDelete(
                    context = context,
                    uris = job.uris,
                    allowAllFilesPrompt = job.askAllFiles
                )
            }
        } catch (e: Exception) {
            // Never leave the user without feedback if the provider throws.
            android.util.Log.e("ImageDetail", "attemptDelete failed", e)
            null
        }
        if (outcome == null) {
            deleteJobInFlight = null
            reportDeleteOutcome(0, job.uris.size)
            deleteDebugReport = "0 of ${job.uris.size} file(s) deleted\n\n" +
                FileOperationHelper.safeDeleteFailure(context, job.uris)
            return@LaunchedEffect
        }
        when (outcome) {
            is FileOperationHelper.DeleteOutcome.Done -> {
                deleteJobInFlight = null
                withContext(Dispatchers.IO) {
                    repository.refreshImagesFromMediaStore()
                }
                val doneCount = outcome.removed.size + outcome.trashed.size
                reportDeleteOutcome(
                    doneCount, job.uris.size,
                    if (outcome.trashed.isNotEmpty()) job.trashTemplate else job.directTemplate
                )
                onBack()
            }
            is FileOperationHelper.DeleteOutcome.NeedsAllFiles -> {
                deleteJobInFlight = null
                if (!job.allowDirectDelete) {
                    snackbarHostState.showSnackbar(
                        "Copied — original kept (no write access to delete it)"
                    )
                    withContext(Dispatchers.IO) {
                        repository.refreshImagesFromMediaStore()
                    }
                } else {
                    pendingAllFilesDelete = outcome.remaining
                    deleteJobInFlight = job
                    snackbarHostState.showSnackbar(
                        "Allow \"All files access\" once — deletes are then silent"
                    )
                    try {
                        deleteAllFilesLauncher.launch(
                            PermissionHelper.allFilesAccessIntent(context)
                        )
                    } catch (e: Exception) {
                        // ROMs without the per-app All-files page throw here —
                        // retry without that step instead of stalling.
                        android.util.Log.w("ImageDetail", "All-files settings unavailable", e)
                        pendingAllFilesDelete = null
                        startDeleteJob(job.copy(askAllFiles = false))
                    }
                }
            }
            is FileOperationHelper.DeleteOutcome.NeedsConsent -> {
                deleteJobInFlight = null
                if (job.allowDirectDelete) {
                    launchTrashConsent(outcome.remaining, job.trashTemplate)
                } else {
                    snackbarHostState.showSnackbar(
                        "Copied — original kept (no write access to delete it)"
                    )
                    withContext(Dispatchers.IO) {
                        repository.refreshImagesFromMediaStore()
                    }
                }
            }
        }
    }

    /**
     * Remove [uris]: a silent provider trash first (recoverable recycle bin),
     * then a silent permanent delete where the real file or a remembered SAF
     * folder grant allows it, then — in [LaunchedEffect] above — the one-time
     * All files access prompt and the platform consent dialog. [allowDirectDelete]
     * must be false for move sources so an original is never permanently deleted
     * without a trash bin.
     */
    val trashUris: (List<String>, String, String, Boolean) -> Unit = { uris, trashMsg, directMsg, allowDirectDelete ->
        if (uris.isNotEmpty()) {
            startDeleteJob(
                DetailDeleteJob(
                    uris = uris,
                    askAllFiles = allowDirectDelete,
                    allowDirectDelete = allowDirectDelete,
                    trashTemplate = trashMsg,
                    directTemplate = directMsg
                )
            )
        }
    }

    /**
     * Copy/move this image through the in-app folder browser (or the SAF tree
     * picker); moves re-map tag cross-refs and then remove the gallery original
     * silently (no trash dialog) once the copy was read back.
     */
    val launchCopyMove: (String, List<String>, File?, Uri?) -> Unit = { op, uris, destDir, treeUri ->
        // Reuse a grant the user already gave for this folder tree so a repeat
        // copy/move writes silently instead of asking again.
        val safTree = treeUri ?: destDir?.let { SafGrantStore.findGrant(context, it) }
        coroutineScope.launch {
            // A move deletes the original afterwards, so prove the destination
            // is writable first; when it is not, the caller opens the system
            // folder picker instead of copying and then failing to clean up.
            if (op == "move" && safTree == null && destDir != null) {
                val writable = withContext(Dispatchers.IO) {
                    FileOperationHelper.canWriteToDestination(context, destDir, null)
                }
                if (!writable) {
                    retryFolderPick = destDir
                    return@launch
                }
            }
            val results = withContext(Dispatchers.IO) {
                if (op == "move") {
                    FileOperationHelper.batchMoveViaFiles(context, uris, destDir, safTree)
                } else {
                    FileOperationHelper.batchCopyViaFiles(context, uris, destDir, safTree)
                }
            }
            // Only a destination that can be read back counts as a success and
            // may lose its original. This is the quick per-file check before a
            // move removes anything.
            val verifiedResults = withContext(Dispatchers.IO) {
                results.map { (src, result) ->
                    val dest = result.destination
                    Triple(src, result, dest != null && result.success &&
                        FileOperationHelper.isVerifiedDestination(context, dest))
                }
            }
            var ok = 0
            var failed = 0
            val needTrash = mutableListOf<String>()
            val verified = mutableListOf<Pair<String, String>>()
            for ((src, result, destOk) in verifiedResults) {
                val dest = result.destination
                if (!result.success || dest == null || !destOk) {
                    failed++
                    continue
                }
                ok++
                if (dest != src) verified += src to dest
                if (result.sourceNeedsDeletion) needTrash += src
            }
            snackbarHostState.showSnackbar(
                if (op == "move") {
                    if (failed == 0) "Moved $ok image(s)" else "Moved $ok, $failed failed — originals kept"
                } else {
                    if (failed == 0) "Copied $ok image(s)" else "Copied $ok, $failed failed"
                }
            )
            if (op == "move") {
                // Re-point the tag cross-refs at the new MediaStore URIs (tags
                // are keyed by URI — a move must remap them).
                withContext(Dispatchers.IO) {
                    for ((sourceUri, destination) in verified) {
                        val newUri = FileOperationHelper.resolveNewImageUri(
                            context, destination, safTree
                        )
                        if (newUri != null && newUri != sourceUri) {
                            tagDao.moveImageCrossRef(sourceUri, newUri)
                            app.database.albumDao().moveItemUri(sourceUri, newUri)
                        }
                    }
                }
                // Remove the originals silently: the copy was read back above, so the
                // gallery row / real file is deleted directly — no trash dialog.
                // Anything that survives stays in the gallery and was reported.
                if (needTrash.isNotEmpty()) {
                    val deleted = withContext(Dispatchers.IO) {
                        FileOperationHelper.deleteMoveSources(context, needTrash)
                    }
                    if (deleted.size < needTrash.size) {
                        snackbarHostState.showSnackbar(
                            "${needTrash.size - deleted.size} original(s) could not be deleted"
                        )
                    }
                }
                withContext(Dispatchers.IO) {
                    repository.refreshImagesFromMediaStore()
                }
                onBack()
            } else {
                withContext(Dispatchers.IO) {
                    repository.refreshImagesFromMediaStore()
                }
            }
        }
    }

    /** Proceed with the pending copy/move after the picker returns. */
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            selectedTreeUri = uri
            val destDir = resolveTreeUriToPath(uri)
            targetFolderForOperation = destDir
            launchCopyMove(destinationDialogOp, listOf(imageUri), destDir, uri)
        }
    }

    // Write probe failed: open the system picker on that folder so the move can
    // go through a granted tree (remembered by SafGrantStore for next time).
    LaunchedEffect(retryFolderPick) {
        val dir = retryFolderPick ?: return@LaunchedEffect
        retryFolderPick = null
        destinationDialogOp = "move"
        targetFolderForOperation = dir
        folderPickerLauncher.launch(null)
    }

    /** Dispatches one configured swipe-up / submenu action for this image. */
    val handleDetailAction: (ActionKey) -> Unit = { key ->
        when (key) {
            ActionKey.INFO -> showInfoDialog = true
            ActionKey.TAG -> showTagsDialog = true
            ActionKey.RATE -> {
                ratingDraft = rating
                showRateDialog = true
            }
            ActionKey.FAVOURITE -> toggleFavourite()
            ActionKey.ADD_TO_ALBUM -> showAddToAlbumDialog = true
            ActionKey.MOVE_TO_ALBUM -> showMoveToAlbumDialog = true
            ActionKey.REMOVE_FROM_ALBUM -> {
                coroutineScope.launch {
                    withContext(Dispatchers.IO) {
                        app.database.albumDao().removeItemsWithUri(listOf(imageUri))
                    }
                    snackbarHostState.showSnackbar("Removed from albums")
                }
            }
            ActionKey.TEXT -> {
                if (isVideo) {
                    coroutineScope.launch { snackbarHostState.showSnackbar("Text reading is for photos") }
                } else {
                    showTextChoiceDialog = true
                }
            }
            ActionKey.READ_QR -> {
                if (isVideo) {
                    coroutineScope.launch { snackbarHostState.showSnackbar("Read QR is for photos") }
                } else {
                    scanQr()
                }
            }
            ActionKey.SHARE -> {
                BatchMediaHelper.share(context, listOf(imageUri)) { message ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Could not share: $message")
                    }
                }
            }
            ActionKey.DELETE -> trashUris(
                listOf(imageUri),
                "Moved to the recycle bin",
                "Deleted permanently",
                true
            )
            ActionKey.AI_RATING -> toggleAiRanking()
            ActionKey.AI_TAG -> {
                AiTagSelectionStore.add(context, listOf(imageUri))
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Added to AI Tag queue")
                }
            }
            ActionKey.AI_EDIT -> showAiEditRoleDialog = true
            ActionKey.RESIZE -> showResizeDialog = true
            ActionKey.COLLAGE -> {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Collage needs at least 2 images")
                }
            }
            ActionKey.EDIT_IMAGES -> {
                ImageEditSelectionStore.save(context, listOf(imageUri))
                onNavigateToImageEdit()
            }
            ActionKey.WECHAT_GRID -> {
                if (isVideo) {
                    coroutineScope.launch { snackbarHostState.showSnackbar("WeChat Grid is for photos") }
                } else {
                    WechatGridSelectionStore.add(context, listOf(imageUri))
                    onOpenWechatGrid()
                }
            }
            ActionKey.RENAME -> openRenameDialog()
            ActionKey.COPY_TO -> {
                destinationDialogOp = "copy"
                showDestinationDialog = true
            }
            ActionKey.MOVE_TO -> {
                destinationDialogOp = "move"
                showDestinationDialog = true
            }
            ActionKey.MOVE_TO_VAULT -> {
                coroutineScope.launch {
                    val name = VaultStorage.galleryDisplayName(context, imageUri)
                    val imported = withContext(Dispatchers.IO) {
                        VaultStorage.importFromGallery(context, imageUri, name)
                    }
                    if (imported) {
                        withContext(Dispatchers.IO) {
                            FileOperationHelper.deleteMoveSources(context, listOf(imageUri))
                        }
                        snackbarHostState.showSnackbar("Moved to photo vault")
                        onBack()
                    } else {
                        snackbarHostState.showSnackbar("Could not move to the vault")
                    }
                }
            }
        }
    }

    /**
     * Clamp a pan offset so the zoomed image stays within the viewport.
     * [candidate] is the raw accumulated translation (screen px); the bounds
     * are derived from ContentScale.Fit geometry: at scale [s] the displayed
     * image is `intrinsic * fit * s`, so the maximum useful translation is
     * half the overflow per axis. When the intrinsic size is unknown (not
     * loaded yet) the viewport size is used as a conservative bound.
     *
     * NOTE: declared before the pointerInput blocks below — Kotlin local
     * functions cannot be forward-referenced.
     */
    fun clampPanOffset(candidate: Offset, s: Float): Offset {
        if (s <= 1f) return Offset.Zero
        val viewW = viewSize.width
        val viewH = viewSize.height
        if (viewW <= 0f || viewH <= 0f) return candidate
        val iw = imageItem?.width?.takeIf { it > 0 }?.toFloat()
        val ih = imageItem?.height?.takeIf { it > 0 }?.toFloat()
        val maxX: Float
        val maxY: Float
        if (iw != null && ih != null) {
            val fit = minOf(viewW / iw, viewH / ih)
            maxX = ((iw * fit * s - viewW) / 2f).coerceAtLeast(0f)
            maxY = ((ih * fit * s - viewH) / 2f).coerceAtLeast(0f)
        } else {
            maxX = ((s - 1f) * viewW / 2f).coerceAtLeast(0f)
            maxY = ((s - 1f) * viewH / 2f).coerceAtLeast(0f)
        }
        return Offset(
            candidate.x.coerceIn(-maxX, maxX),
            candidate.y.coerceIn(-maxY, maxY)
        )
    }

    // Full file path of the current image, resolved lazily for the detail panel
    var fullPath by remember(imageUri) { mutableStateOf<String?>(null) }
    LaunchedEffect(imageUri) {
        // resolveMediaPath understands video rows as well as images (the old
        // Images-only DATA lookup returned null for every video).
        fullPath = withContext(Dispatchers.IO) {
            com.pyqcr.ui.util.FileOperationHelper.resolveMediaPath(context, imageUri)
                ?: com.pyqcr.ui.util.FileOperationHelper.resolveFilePath(context, imageUri)
        }
    }

    // Live MediaStore metadata for a video (folder / dimensions / size / length).
    LaunchedEffect(imageUri, isVideo) {
        videoMeta = if (isVideo) {
            withContext(Dispatchers.IO) {
                try {
                    FileOperationHelper.readVideoMetadata(context, imageUri)
                } catch (e: Exception) {
                    null
                }
            }
        } else {
            null
        }
    }

    // Real file name of the current item (MediaStore DISPLAY_NAME) — used as
    // the top-bar title for items the Room DB does not know (folder-browse
    // videos, GIFs…). Also drives GIF detection: an animated GIF gets the
    // full playback control bar instead of the plain Coil image.
    var mediaFileName by remember(imageUri) { mutableStateOf<String?>(null) }
    var isGif by remember(imageUri) { mutableStateOf(false) }
    LaunchedEffect(imageUri) {
        val name = withContext(Dispatchers.IO) {
            try {
                FileOperationHelper.getFileName(context, imageUri)
            } catch (e: Exception) {
                null
            }
        }
        mediaFileName = name
        isGif = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.getType(Uri.parse(imageUri)) == "image/gif" ||
                    name?.lowercase()?.endsWith(".gif") == true
            } catch (e: Exception) {
                false
            }
        }
    }

    // Detect and extract the embedded video of a motion photo (JPEG + appended
    // MP4). GIFs and animated WebP play directly through Coil, so no extraction.
    // Plain video files skip this entirely — they play directly below.
    LaunchedEffect(imageUri) {
        if (!isVideo) {
            motionVideoPath = withContext(Dispatchers.IO) {
                MotionPhotoExtractor.extractToCache(context, imageUri)?.absolutePath
            }
            showMotionVideo = false
        }
    }

    LaunchedEffect(imageUri) {
        val entity = imageDao.getImageByUri(imageUri)
        imageItem = entity?.let {
            ImageItem(
                uri = it.uri,
                displayName = it.displayName,
                rating = it.rating,
                width = it.width,
                height = it.height,
                sizeBytes = it.sizeBytes,
                dateAdded = it.dateAdded,
                folderName = it.folderName,
                dateTaken = it.dateTaken,
                dateModified = it.dateModified,
                aiScore = it.aiScore,
                aiReason = it.aiReason
            )
        }
        rating = entity?.rating ?: 0f
    }

    LaunchedEffect(imageUri) {
        tagDao.getTagsForImage(imageUri).collect { tagList ->
            tags = tagList
        }
    }

    LaunchedEffect(Unit) {
        tagDao.getAllTags().collect { tagList ->
            allTags = tagList
        }
    }

    // Full-screen viewer: no top bar at all (no title, no back arrow) — the
    // image uses every pixel. Swipe down or system Back leaves the viewer.

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { AppSnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // ===================== IMAGE AREA =====================
            // The image always fills the whole screen; the swipe-up action bar
            // floats over it instead of splitting the screen.
            val imageModifier = Modifier
                .fillMaxSize()
                .align(Alignment.Center)

            Box(
                modifier = imageModifier
                    // Keep the viewer background opaque black while the picture
                    // shrinks back into its thumbnail — fading it out exposed
                    // the white window behind and flashed on every close.
                    .background(Color.Black)
                    .clipToBounds()
                    .onSizeChanged {
                        viewSize = Size(it.width.toFloat(), it.height.toFloat())
                    }
                    .onGloballyPositioned { coordinates ->
                        containerWindowRect = coordinates.boundsInWindow()
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        // Pan offset only — swiping never translates the photo.
                        translationX = offset.x
                        translationY = offset.y
                        alpha = enterFade
                    }
                    .pointerInput(Unit) {
                        // Unified gesture handling:
                        //  - scale == 1: single-finger swipe navigates (down → back,
                        //    up → detail panel, left → next, right → previous)
                        //  - scale  > 1: single-finger drag pans, two-finger pinch zooms
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var transformMode = scale > 1f
                            var verticalAccum = 0f
                            var horizontalAccum = 0f
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                // A second finger switches the gesture into pan/zoom mode
                                if (pressedCount >= 2) transformMode = true
                                if (transformMode) {
                                    if (pressedCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val newScale = (scale * zoomChange).coerceIn(1f, 30f)
                                        scale = newScale
                                        offset = if (newScale > 1f)
                                            clampPanOffset(offset + panChange * newScale, newScale)
                                        else
                                            Offset.Zero
                                    } else if (pressedCount == 1) {
                                        val change = event.changes.first { it.pressed }
                                        // Pointer coordinates arrive in the layer's LOCAL space,
                                        // already divided by the layer's scale (the graphicsLayer
                                        // transform is applied to this node) — multiply by the
                                        // current scale so the image tracks the finger 1:1 at any
                                        // zoom level, then clamp so it never leaves the viewport.
                                        offset = clampPanOffset(
                                            offset + change.positionChange() * scale,
                                            scale
                                        )
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else {
                                    val change = event.changes.firstOrNull { it.pressed } ?: continue
                                    // A child (e.g. the video player's center seek
                                    // swipe) already claimed this gesture.
                                    if (change.isConsumed) continue
                                    if (change.positionChanged()) {
                                        verticalAccum += change.positionChange().y
                                        horizontalAccum += change.positionChange().x
                                        // Directional hint only: the photo stays
                                        // put while the finger moves.
                                        hintArrow =
                                            if (kotlin.math.abs(horizontalAccum) >
                                                kotlin.math.abs(verticalAccum)
                                            ) {
                                                if (horizontalAccum < 0f) -1 else 1
                                            } else {
                                                if (verticalAccum < 0f) 2 else 3
                                            }
                                        hintActive = true
                                        change.consume()
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            // Gesture ended at scale 1 — only record the outcome
                            // here. Animating/navigating must happen outside the
                            // restricted awaitEachGesture scope (see the
                            // pendingSwipe effect above).
                            if (!transformMode && !swipeLocked) {
                                // Lock synchronously so a second gesture that
                                // ends before the outcome effect runs cannot
                                // queue a duplicate navigation.
                                swipeLocked = true
                                pendingSwipe = when {
                                    verticalAccum > swipeThreshold -> 3
                                    verticalAccum < -swipeThreshold -> 4
                                    horizontalAccum < -swipeThreshold -> if (hasNextImage) 1 else 5
                                    horizontalAccum > swipeThreshold ->
                                        if (hasPreviousImage) 2 else 5
                                    else -> 5
                                }
                            } else {
                                // Pan/zoom gesture, or an outcome is already being
                                // applied — drop this gesture's hint without
                                // queueing a second navigation.
                                hintActive = false
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        // Double-tap toggles between fitted and 3x zoom
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 3f
                                    offset = Offset.Zero
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                // The media itself lives in its own layer so the zoom
                // transition can grow the picture out of its thumbnail (and
                // shrink it back) without scaling the black backdrop.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset {
                            IntOffset(
                                zoomOffsetX.roundToInt(),
                                zoomOffsetY.roundToInt()
                            )
                        }
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            // On entry the picture is fully visible while it
                            // grows out of the thumbnail; on the way out it
                            // fades away together with the zoom.
                            alpha = if (zoomingOut) zoomProgress else 1f
                        }
                ) {
                if (isVideo) {
                    // Plain video file (mediaStore /video/ uri opened from the
                    // folder grid): play it like the bin/vault viewers. The
                    // outer gestures still handle swipe left/right (next/prev)
                    // and swipe down (close) — no zoom on video.
                    VideoPlayer(
                        data = imageUri,
                        onClose = onBack,
                        showCloseButton = false
                    )
                } else if (isGif) {
                    // Animated GIF: play it with the same control bar as
                    // videos (play/pause, seek bar, ±10 s, screenshot) instead
                    // of the plain Coil image.
                    GifPlayer(
                        data = imageUri,
                        onClose = onBack,
                        showCloseButton = false
                    )
                } else {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(imageUri)
                            // Decode at the file's real resolution: a fixed
                            // 1600 px bitmap turned visibly soft once the
                            // image was pinched in (10x+ zoom uses the extra
                            // detail).
                            .size(coil3.size.Size.ORIGINAL)
                            .crossfade(true)
                            .build(),
                        contentDescription = imageItem?.displayName ?: mediaFileName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }

                // Motion photo: show a play button; tapping it plays the
                // embedded video over the still frame.
                if (!isVideo && !showMotionVideo && motionVideoPath != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp)
                            .clipToBounds()
                            .background(Color(0x99000000), MaterialTheme.shapes.small)
                            .clickable { showMotionVideo = true }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("▶ Motion photo", color = Color.White)
                    }
                }

                if (showMotionVideo) {
                    motionVideoPath?.let { path ->
                        MotionPhotoPlayer(
                            videoPath = path,
                            onClose = { showMotionVideo = false }
                        )
                    }
                }
                }
            }

// ===================== SWIPE DIRECTION HINT =====================
            // The photo itself never moves. A soft arrow fades in toward the
            // swipe direction so the gesture reads clearly, then fades out once
            // the outcome has been carried out.
            val hintAlpha by animateFloatAsState(
                targetValue = if (hintActive) 1f else 0f,
                animationSpec = tween(durationMillis = 140),
                label = "swipeHintAlpha"
            )
            if (hintAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(88.dp)
                        .graphicsLayer {
                            alpha = hintAlpha
                            val s = 0.88f + 0.12f * hintAlpha
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.Black.copy(alpha = 0.30f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (hintArrow) {
                            -1 -> Icons.Default.KeyboardArrowLeft
                            1 -> Icons.Default.KeyboardArrowRight
                            2 -> Icons.Default.KeyboardArrowUp
                            else -> Icons.Default.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(52.dp)
                    )
                }
            }

// ===================== ACTION BAR (swipe-up) =====================
            // Compact semi-transparent icon bar: every single-image action is
            // one tap away; anything needing detail opens a dialog on top.
            AnimatedVisibility(
                    visible = showDetailPanel,
                    enter = slideInVertically(
                        initialOffsetY = { it },
                        animationSpec = tween(220)
                    ) + fadeIn(tween(160)),
                    exit = slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(180)
                    ) + fadeOut(tween(140)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .padding(bottom = 26.dp)
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dragVerticalAccum > swipeThreshold) {
                                            showDetailPanel = false
                                        }
                                        dragVerticalAccum = 0f
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        dragVerticalAccum += dragAmount
                                    }
                                )
                            },
                        shape = RoundedCornerShape(22.dp),
                        // Semi-transparent so the image stays visible behind the bar.
                        color = Color(0x99000000),
                        tonalElevation = 0.dp,
                        shadowElevation = 8.dp
                    ) {
                        Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .background(
                                        Color.White.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(2.dp)
                                    )
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            actionMenuConfig.topEntries.forEach { entry ->
                                val active = when (entry.action) {
                                    ActionKey.FAVOURITE -> isFavourite
                                    ActionKey.AI_RATING -> imageUri in aiSelectedUris
                                    ActionKey.AI_EDIT -> aiEditSource || aiEditTarget
                                    ActionKey.TEXT -> textExtracting
                                    ActionKey.READ_QR -> qrScanning
                                    else -> false
                                }
                                val label = when (entry.action) {
                                    ActionKey.TEXT -> if (textExtracting) "Reading…" else "Text"
                                    ActionKey.READ_QR -> if (qrScanning) "Reading…" else "Read QR"
                                    else -> entry.action.label
                                }
                                val tint = when {
                                    entry.action == ActionKey.FAVOURITE && isFavourite ->
                                        Color(0xFFE91E63)
                                    entry.action == ActionKey.DELETE -> Color(0xFFFF6E6E)
                                    else -> Color.White
                                }
                                DetailIconButton(
                                    entry.action.icon(),
                                    label,
                                    active = active,
                                    tint = tint
                                ) { handleDetailAction(entry.action) }
                            }
                            actionMenuConfig.levels.filterNot { it.isTop }.forEach { level ->
                                val levelIcon = level.icon() ?: Icons.Default.MoreVert
                                Box {
                                    DetailIconButton(
                                        levelIcon,
                                        level.label,
                                        active = expandedActionLevelId == level.id
                                    ) {
                                        expandedActionLevelId =
                                            if (expandedActionLevelId == level.id) null else level.id
                                    }
                                    DropdownMenu(
                                        expanded = expandedActionLevelId == level.id,
                                        onDismissRequest = { expandedActionLevelId = null }
                                    ) {
                                        actionMenuConfig.entriesFor(level.id).forEach { item ->
                                            DropdownMenuItem(
                                                text = { Text(item.action.label) },
                                                leadingIcon = {
                                                    Icon(
                                                        item.action.icon(),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                },
                                                onClick = {
                                                    expandedActionLevelId = null
                                                    handleDetailAction(item.action)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // QR payload — text with Copy buttons (empty dialog when no code was found).
            qrResults?.let { results ->
                QrCodeResultDialog(results = results, onDismiss = { qrResults = null })
            }
            if (qrEmpty) {
                QrCodeEmptyDialog(onDismiss = { qrEmpty = false })
            }
            extractedText?.let { text ->
                TextExtractDialog(
                    label = imageItem?.displayName
                        ?: runCatching { FileOperationHelper.getFileName(context, imageUri) }
                            .getOrDefault("Image"),
                    text = text,
                    onDismiss = { extractedText = null }
                )
            }
            if (textEmpty) {
                TextExtractEmptyDialog(onDismiss = { textEmpty = false })
            }

            // Text choice: read the full image or pick a region first.
            if (showTextChoiceDialog) {
                AlertDialog(
                    onDismissRequest = { showTextChoiceDialog = false },
                    title = { Text("Read text") },
                    text = { Text("Read text from the full image or select an area of the image.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showTextChoiceDialog = false
                            extractText(null)
                        }) { Text("Full image") }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                showTextChoiceDialog = false
                                showTextAreaDialog = true
                            }) { Text("Select area") }
                            TextButton(onClick = { showTextChoiceDialog = false }) { Text("Cancel") }
                        }
                    }
                )
            }
            if (showTextAreaDialog) {
                AreaSelectionDialog(
                    imageUri = imageUri,
                    initialSelection = null,
                    title = "Select area to read text",
                    allowBrush = false,
                    startInDrawMode = true,
                    rectHint = "Drag to select the area to read",
                    onConfirm = { selection ->
                        showTextAreaDialog = false
                        extractText(selection.cropRect)
                    },
                    onDismiss = { showTextAreaDialog = false }
                )
            }

            if (showRateDialog) {
                AlertDialog(
                    onDismissRequest = { showRateDialog = false },
                    title = { Text("Rate") },
                    text = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RatingBar(
                                rating = ratingDraft,
                                onRatingChange = { ratingDraft = it },
                                starSize = 32.dp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (ratingDraft <= 0f) "No stars — tap to rate"
                                else "${ratingDraft.toInt()} star(s)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val value = ratingDraft
                            rating = value
                            showRateDialog = false
                            coroutineScope.launch {
                                repository.updateRating(imageUri, value)
                                snackbarHostState.showSnackbar("Rated ${value.toInt()}★")
                            }
                        }) { Text("Apply") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRateDialog = false }) { Text("Cancel") }
                    }
                )
            }

            if (showAddToAlbumDialog) {
                AddToAlbumDialog(
                    uris = listOf(imageUri),
                    onDismiss = { showAddToAlbumDialog = false },
                    onAdded = { albumName, addedCount ->
                        showAddToAlbumDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                "Added $addedCount item(s) to \"$albumName\""
                            )
                        }
                    }
                )
            }

            if (showMoveToAlbumDialog) {
                MoveToAlbumDialog(
                    uris = listOf(imageUri),
                    sourceAlbumId = null,
                    onDismiss = { showMoveToAlbumDialog = false },
                    onMoved = { albumName, movedCount ->
                        showMoveToAlbumDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                "Moved $movedCount item(s) to \"$albumName\""
                            )
                        }
                    }
                )
            }

            // Info dialog — metadata, path, rating and AI score (everything the
            // old full-height swipe-up panel used to show).
            if (showInfoDialog) {
                AlertDialog(
                    onDismissRequest = { showInfoDialog = false },
                    title = { Text("Details") },
                    text = {
                        val metaFolder = imageItem?.folderName
                            ?: videoMeta?.folderName
                        val metaWidth = imageItem?.width?.takeIf { it > 0 }
                            ?: videoMeta?.width?.takeIf { it > 0 } ?: 0
                        val metaHeight = imageItem?.height?.takeIf { it > 0 }
                            ?: videoMeta?.height?.takeIf { it > 0 } ?: 0
                        val metaSize = imageItem?.sizeBytes?.takeIf { it > 0 }
                            ?: videoMeta?.sizeBytes ?: 0L
                        Column(
                            modifier = Modifier
                                .heightIn(max = 460.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                DetailChip("📁 ${metaFolder ?: "Unknown"}")
                                if (metaWidth > 0 && metaHeight > 0) {
                                    DetailChip("$metaWidth × $metaHeight")
                                }
                                DetailChip(formatFileSize(metaSize))
                                val durationMs = videoMeta?.durationMs ?: 0L
                                if (durationMs > 0L) {
                                    DetailChip("⏱ ${formatDuration(durationMs)}")
                                }
                            }
                            val modifiedSeconds = imageItem?.dateModified?.takeIf { it > 0L }
                                ?: videoMeta?.dateModified?.takeIf { it > 0L }
                            if (modifiedSeconds != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Last modified: " +
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                            .format(Date(modifiedSeconds * 1000L)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = fullPath ?: imageUri,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            DetailSectionTitle("Rating")
                            Spacer(Modifier.height(6.dp))
                            RatingBar(
                                rating = rating,
                                onRatingChange = { newRating ->
                                    rating = newRating
                                    coroutineScope.launch {
                                        repository.updateRating(imageUri, newRating)
                                    }
                                }
                            )
                            imageItem?.aiScore?.let { aiScore ->
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "AI Score: ${String.format("%.1f", aiScore)}/100",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                imageItem?.aiReason?.let { reason ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
                    }
                )
            }

            // Tags dialog — same tag list / add-tag flow as before, opened from
            // the bar's Tags icon.
            if (showTagsDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showTagsDialog = false
                        showAddTag = false
                    },
                    title = { Text("Tags") },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 440.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            if (tags.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    tags.forEach { tag ->
                                        TagChip(
                                            text = tag.name,
                                            onRemove = {
                                                coroutineScope.launch {
                                                    tagDao.removeTagFromImage(imageUri, tag.id)
                                                    val remaining = tagDao.getImageUrisForTag(tag.id)
                                                    if (remaining.isEmpty()) {
                                                        tagDao.deleteTagById(tag.id)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "No tags",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            if (!showAddTag) {
                                OutlinedButton(onClick = { showAddTag = true }) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Tag")
                                }
                            } else {
                                val existingTagNames = tags.map { it.name }.toSet()
                                val availableTags = allTags.filter { it.name !in existingTagNames }
                                if (availableTags.isNotEmpty()) {
                                    Text(
                                        text = "Select existing tag:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        availableTags.chunked(3).forEach { row ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                row.forEach { tag ->
                                                    SuggestionChip(
                                                        onClick = {
                                                            coroutineScope.launch {
                                                                if (tagDao.hasTag(imageUri, tag.id) == 0) {
                                                                    tagDao.addTagToImage(
                                                                        ImageTagCrossRef(
                                                                            imageUri = imageUri,
                                                                            tagId = tag.id
                                                                        )
                                                                    )
                                                                }
                                                                showAddTag = false
                                                            }
                                                        },
                                                        label = {
                                                            Text(
                                                                tag.name,
                                                                style = MaterialTheme.typography.bodySmall
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newTagName,
                                        onValueChange = { newTagName = it },
                                        label = { Text("Create new tag") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            if (newTagName.isNotBlank()) {
                                                coroutineScope.launch {
                                                    val tag = tagDao.getTagByName(newTagName.trim())
                                                    val tagId = if (tag != null) {
                                                        tag.id
                                                    } else {
                                                        tagDao.insertTag(
                                                            TagEntity(name = newTagName.trim())
                                                        )
                                                    }
                                                    if (tagDao.hasTag(imageUri, tagId) == 0) {
                                                        tagDao.addTagToImage(
                                                            ImageTagCrossRef(
                                                                imageUri = imageUri,
                                                                tagId = tagId
                                                            )
                                                        )
                                                    }
                                                    newTagName = ""
                                                    showAddTag = false
                                                }
                                            }
                                        }
                                    ) { Text("Add") }
                                }
                                Spacer(Modifier.height(4.dp))
                                TextButton(onClick = { showAddTag = false }) {
                                    Text("Cancel", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showTagsDialog = false
                            showAddTag = false
                        }) { Text("Done") }
                    }
                )
            }
                    // AI Edit role dialog — same source/target roles as the batch menu
                    if (showAiEditRoleDialog) {
                        AlertDialog(
                            onDismissRequest = { showAiEditRoleDialog = false },
                            title = { Text("AI Edit selection") },
                            text = {
                                Text(
                                    if (aiEditSource || aiEditTarget)
                                        "This image is already in the AI Edit queue. " +
                                            "Choose a role to keep or switch it."
                                    else
                                        "Choose a role for this image in the AI Edit queue."
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { toggleAiEditRole(true) }) {
                                    Text(if (aiEditSource) "Remove as source" else "As AI Edit source")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { toggleAiEditRole(false) }) {
                                    Text(if (aiEditTarget) "Remove as target" else "As AI Edit target")
                                }
                            }
                        )
                    }

                    // Batch-style dialogs for the single image: resize options, rename,
                    // and the in-app copy/move folder browser (same as the
                    // album's batch menu).
                    if (showRenameDialog) {
                        AlertDialog(
                            onDismissRequest = { showRenameDialog = false },
                            title = { Text("Rename file") },
                            text = {
                                Column {
                                    OutlinedTextField(
                                        value = renameBaseDraft,
                                        onValueChange = { renameBaseDraft = it },
                                        label = { Text("File name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (renameExtDraft.isNotEmpty()) {
                                        Text(
                                            text = "The extension .$renameExtDraft is kept",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showRenameDialog = false
                                        val base = renameBaseDraft.trim().replace("/", "_").replace("\\", "_")
                                        if (base.isNotEmpty()) {
                                            coroutineScope.launch {
                                                val ok = withContext(Dispatchers.IO) {
                                                    FileOperationHelper.renameMedia(context, imageUri, base)
                                                }
                                                withContext(Dispatchers.IO) {
                                                    repository.refreshImagesFromMediaStore()
                                                }
                                                if (ok) {
                                                    imageItem = imageItem?.copy(
                                                        displayName = if (renameExtDraft.isNotEmpty())
                                                            "$base.$renameExtDraft" else base
                                                    )
                                                    snackbarHostState.showSnackbar("Renamed to $base")
                                                } else {
                                                    snackbarHostState.showSnackbar("Rename failed — the file is protected or was removed")
                                                }
                                            }
                                        }
                                    }
                                ) { Text("Rename") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
                            }
                        )
                    }

                    if (showResizeDialog) {
                        ResizeOptionsDialog(
                            imageCount = 1,
                            onDismiss = { showResizeDialog = false },
                            onConfirm = { targetWidth, saveMode, padSquare, padColor ->
                                showResizeDialog = false
                                coroutineScope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        resizeSingleImageToWidth(context, imageUri, targetWidth, saveMode, padSquare, padColor)
                                    }
                                    if (ok) {
                                        snackbarHostState.showSnackbar("Resized to ${targetWidth}px wide")
                                    } else {
                                        snackbarHostState.showSnackbar("Resize failed")
                                    }
                                    if (saveMode == "suffix") {
                                        withContext(Dispatchers.IO) {
                                            repository.refreshImagesFromMediaStore()
                                        }
                                    }
                                }
                            }
                        )
                    }

                    if (showDestinationDialog) {
                        // Same album folder view as the batch copy/move dialog.
                        CopyMoveDestinationDialog(
                            isCopy = destinationDialogOp == "copy",
                            onDismiss = { showDestinationDialog = false },
                            onPickFolder = { destDir ->
                                showDestinationDialog = false
                                launchCopyMove(destinationDialogOp, listOf(imageUri), destDir, null)
                            },
                            onPickSystem = {
                                showDestinationDialog = false
                                folderPickerLauncher.launch(null)
                            }
                        )
                    }
                    }
                }
            }

/** Small rounded label used for the metadata row in the swipe-up panel. */
@Composable
private fun DetailChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/** Section heading in the swipe-up panel. */
@Composable
private fun DetailSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}

/** One icon + caption cell in the floating swipe-up action bar. */
@Composable
private fun DetailIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean = false,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    val fg = if (active) Color(0xFF7FD4FF) else tint
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = label,
            modifier = Modifier.size(22.dp),
            tint = fg
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Format a byte count as "1.2 MB" / "856 KB" / "123 B". */
private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val kb = 1024.0
    val mb = kb * 1024
    return when {
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/** Format a playback length as "0:07" / "12:34" / "1:02:03". */
private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}

/**
 * One pending delete from the detail view: URIs, which prompts are still
 * allowed (switched off once shown), and the messages to report.
 */
private data class DetailDeleteJob(
    val uris: List<String>,
    val askAllFiles: Boolean,
    val allowDirectDelete: Boolean,
    val trashTemplate: String,
    val directTemplate: String
)

/**
 * AI Rating queue prefs — same SharedPreferences keys as the album's batch
 * menu ("pyqcr_ai_select" / "ai_selected_uris"; also read by AiSelectScreen).
 */
private fun loadImageAiSelectedUris(context: Context): Set<String> {
    val prefs = context.getSharedPreferences("pyqcr_ai_select", Context.MODE_PRIVATE)
    return prefs.getStringSet("ai_selected_uris", emptySet()) ?: emptySet()
}

private fun saveImageAiSelectedUris(context: Context, uris: Set<String>) {
    val prefs = context.getSharedPreferences("pyqcr_ai_select", Context.MODE_PRIVATE)
    prefs.edit().putStringSet("ai_selected_uris", uris).apply()
}