package com.pyqcr.ui.screen

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.consume
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pyqcr.PyqCrApp
import com.pyqcr.data.db.AlbumEntity
import com.pyqcr.data.model.ImageItem
import com.pyqcr.data.repository.AlbumRepository
import com.pyqcr.ui.component.ActionKey
import com.pyqcr.ui.component.AppSnackbarHost
import com.pyqcr.ui.component.BatchMultiSelectBar
import com.pyqcr.ui.component.CopyMoveDestinationDialog
import com.pyqcr.ui.component.GridScrollBar
import com.pyqcr.ui.component.ImageThumbnail
import com.pyqcr.ui.component.SwipeSelectionState
import com.pyqcr.ui.component.rememberSwipeSelectionState
import com.pyqcr.ui.component.swipeSelectCell
import com.pyqcr.ui.component.swipeSelectContainer
import com.pyqcr.ui.util.FileOperationHelper
import com.pyqcr.ui.viewmodel.FolderSortMode
import com.pyqcr.ui.viewmodel.GroupByMode
import com.pyqcr.util.AlbumStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class AlbumListSortMode {
    CREATED_DESC,
    CREATED_ASC,
    NAME_ASC,
    NAME_DESC,
    ITEM_COUNT_DESC,
    ITEM_COUNT_ASC,
    LAST_MODIFIED_DESC,
    LAST_MODIFIED_ASC,
    CUSTOM
}

/**
 * Album View: named albums collected from the folder grid and the search
 * results. Inside an album every item can be exported (copied) to a folder.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AlbumViewScreen(
    onBack: () -> Unit,
    onImageClick: (String, List<String>) -> Unit,
    onNavigateToImageEdit: () -> Unit = {},
    onNavigateToWechatGrid: () -> Unit = {},
    onNavigateToAiEdit: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val dao = app.database.albumDao()
    val repository = remember { AlbumRepository(context, app.database) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val albums by dao.getAllAlbums().collectAsState(initial = emptyList())
    val allItems by dao.getAllAlbumItems().collectAsState(initial = emptyList())
    val allTaggedUris by app.database.tagDao().getAllTaggedImageUris()
        .collectAsState(initial = emptyList())
    val taggedUriSet = remember(allTaggedUris) { allTaggedUris.toSet() }

    var images by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    var imagesLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repository.getAllImages().collect {
            images = it
            imagesLoaded = true
        }
    }
    var videos by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    var videosLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        videos = withContext(Dispatchers.IO) { repository.getFolderVideos(null) }
        videosLoaded = true
    }
    val libraryReady = imagesLoaded && videosLoaded
    val libraryByUri = remember(images, videos) {
        (images + videos).associateBy { it.uri }
    }

    var openedAlbumId by rememberSaveable { mutableLongStateOf(-1L) }
    val openedAlbum = albums.firstOrNull { it.id == openedAlbumId }

    val openedUris = remember(allItems, openedAlbumId) {
        allItems.filter { it.albumId == openedAlbumId }
            .sortedBy { it.addedAt }
            .map { it.imageUri }
    }
    val openedItems = remember(openedUris, libraryByUri) {
        openedUris.mapNotNull { libraryByUri[it] }
    }
    val albumUris = remember(openedItems) { openedItems.map { it.uri } }

    val albumListPrefs = remember { context.getSharedPreferences("pyqcr_sort", 0) }
    var albumListSortMode by remember {
        mutableStateOf(
            try {
                AlbumListSortMode.valueOf(
                    albumListPrefs.getString("album_list_sort_mode", AlbumListSortMode.CREATED_DESC.name)!!
                )
            } catch (e: Exception) {
                AlbumListSortMode.CREATED_DESC
            }
        )
    }
    LaunchedEffect(albumListSortMode) {
        albumListPrefs.edit().putString("album_list_sort_mode", albumListSortMode.name).apply()
    }
    val albumItemsByAlbum = remember(allItems) { allItems.groupBy { it.albumId } }
    val sortedAlbums = remember(albums, albumItemsByAlbum, libraryByUri, albumListSortMode) {
        val itemCount = { albumId: Long -> albumItemsByAlbum[albumId]?.size ?: 0 }
        val lastModified = { albumId: Long ->
            albumItemsByAlbum[albumId]?.mapNotNull { libraryByUri[it.imageUri]?.dateModified }
                ?.maxOrNull() ?: 0L
        }
        when (albumListSortMode) {
            AlbumListSortMode.CREATED_DESC -> albums.sortedByDescending { it.createdAt }
            AlbumListSortMode.CREATED_ASC -> albums.sortedBy { it.createdAt }
            AlbumListSortMode.NAME_ASC -> albums.sortedBy { it.name.lowercase() }
            AlbumListSortMode.NAME_DESC -> albums.sortedByDescending { it.name.lowercase() }
            AlbumListSortMode.ITEM_COUNT_DESC -> albums.sortedByDescending { itemCount(it.id) }
            AlbumListSortMode.ITEM_COUNT_ASC -> albums.sortedBy { itemCount(it.id) }
            AlbumListSortMode.LAST_MODIFIED_DESC -> albums.sortedByDescending { lastModified(it.id) }
            AlbumListSortMode.LAST_MODIFIED_ASC -> albums.sortedBy { lastModified(it.id) }
            AlbumListSortMode.CUSTOM -> albums.sortedWith(
                compareBy<AlbumEntity> { it.customOrder }
                    .thenBy { it.createdAt }
                    .thenBy { it.name.lowercase() }
            )
        }
    }

    // Sort + Group by inside an album — same options and grouping rules as the
    // folder view, with Album View's own persisted preferences.
    val sortPrefs = remember { context.getSharedPreferences("pyqcr_sort", 0) }
    var albumSortMode by remember {
        mutableStateOf(
            try {
                FolderSortMode.valueOf(
                    sortPrefs.getString("album_view_sort_mode", FolderSortMode.MODIFIED_DATE_DESC.name)!!
                )
            } catch (e: Exception) {
                FolderSortMode.MODIFIED_DATE_DESC
            }
        )
    }
    var groupByMode by remember {
        mutableStateOf(
            try {
                GroupByMode.valueOf(
                    sortPrefs.getString("album_view_group_by_mode", GroupByMode.NONE.name)!!
                )
            } catch (e: Exception) {
                GroupByMode.NONE
            }
        )
    }
    LaunchedEffect(albumSortMode) {
        sortPrefs.edit().putString("album_view_sort_mode", albumSortMode.name).apply()
    }
    LaunchedEffect(groupByMode) {
        sortPrefs.edit().putString("album_view_group_by_mode", groupByMode.name).apply()
    }

    val sortedItems = remember(openedItems, albumSortMode) {
        when (albumSortMode) {
            FolderSortMode.MODIFIED_DATE_DESC -> openedItems.sortedByDescending { it.dateAdded }
            FolderSortMode.MODIFIED_DATE_ASC -> openedItems.sortedBy { it.dateAdded }
            FolderSortMode.NAME_ASC -> openedItems.sortedBy { it.displayName.lowercase() }
            FolderSortMode.NAME_DESC -> openedItems.sortedByDescending { it.displayName.lowercase() }
            FolderSortMode.USER_RATING_DESC -> openedItems.sortedByDescending { it.rating }
            FolderSortMode.USER_RATING_ASC -> openedItems.sortedBy { it.rating }
            FolderSortMode.AI_SCORE_DESC -> openedItems.sortedByDescending { it.aiScore ?: 0f }
            FolderSortMode.AI_SCORE_ASC -> openedItems.sortedBy { it.aiScore ?: 0f }
        }
    }
    val albumGroups = remember(sortedItems, groupByMode) {
        groupImagesByMode(sortedItems, groupByMode)
    }
    val isGrouped = groupByMode != GroupByMode.NONE && albumGroups.isNotEmpty()
    // Display order (grouped grids reorder items) — also the viewer swipe order.
    val displayItems = remember(sortedItems, albumGroups, isGrouped) {
        if (isGrouped) albumGroups.flatMap { it.value } else sortedItems
    }
    val displayUris = remember(displayItems) { displayItems.map { it.uri } }

    // Batch selection inside an album — the same long-press / toggle flow as
    // the folder view.
    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedImageUris by remember { mutableStateOf(setOf<String>()) }
    var batchAction by remember { mutableStateOf<SearchBatchAction?>(null) }

    // Remember the top cell before entering the viewer and put it back when the
    // system Back key returns to this album grid.
    val albumGridState = rememberLazyGridState()
    val albumListGridState = rememberLazyGridState()
    val swipeSelection = rememberSwipeSelectionState()
    val swipeSelect: ((String) -> Unit)? =
        if (isMultiSelectMode) {
            { uri ->
                if (uri !in selectedImageUris) {
                    selectedImageUris = selectedImageUris + uri
                }
            }
        } else null
    var savedAnchorUri by rememberSaveable { mutableStateOf<String?>(null) }
    var savedAnchorOffset by rememberSaveable { mutableIntStateOf(0) }
    // Per-composition restore gate (NOT rememberSaveable): it must reset every
    // time AlbumViewScreen leaves and re-enters composition, i.e. on every
    // return from the full-screen viewer. A saved flag would be consumed by the
    // outgoing composition while the viewer is still animating in, leaving the
    // returned grid with no anchor restore at all.
    var restoreDone by remember { mutableStateOf(false) }

    fun currentGridAnchor(): Pair<String, Int>? {
        val item = albumGridState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key is String } ?: return null
        return (item.key as String) to (-item.offset.y).coerceAtLeast(0)
    }

    fun captureAnchor() {
        val anchor = currentGridAnchor() ?: return
        savedAnchorUri = anchor.first
        savedAnchorOffset = anchor.second
    }

    fun closeAlbum() {
        isMultiSelectMode = false
        selectedImageUris = emptySet()
        batchAction = null
        savedAnchorUri = null
        savedAnchorOffset = 0
        restoreDone = false
        openedAlbumId = -1L
    }

    // Keep the anchor in step with what is on screen while browsing the album,
    // so returning from the viewer does not depend on the click callback alone.
    // Paused until the return-restore finished — otherwise the half-loaded grid
    // after coming back could overwrite the saved anchor before it is applied.
    LaunchedEffect(openedAlbum?.id, restoreDone) {
        if (openedAlbum == null || !restoreDone) return@LaunchedEffect
        snapshotFlow { currentGridAnchor() }
            .distinctUntilChanged()
            .collect { anchor ->
                if (anchor != null) {
                    savedAnchorUri = anchor.first
                    savedAnchorOffset = anchor.second
                }
            }
    }

    LaunchedEffect(
        openedAlbum?.id,
        openedUris,
        openedItems,
        displayItems,
        isGrouped,
        libraryReady,
        savedAnchorUri,
        savedAnchorOffset,
        restoreDone
    ) {
        if (restoreDone) return@LaunchedEffect
        if (openedAlbum == null) return@LaunchedEffect
        // Images (Room flow) and videos (MediaStore query) load separately;
        // restoring against a partial list shifts every index once the other
        // half arrives. Wait for both sources, then for the album's Room rows.
        if (!libraryReady) return@LaunchedEffect
        if (openedUris.isEmpty()) return@LaunchedEffect
        val anchor = savedAnchorUri
        if (anchor == null) {
            restoreDone = true
            return@LaunchedEffect
        }
        val index = if (isGrouped) {
            // Grouped grid: every group contributes one header row before its
            // images, so walk the groups to find the lazy index.
            var running = 0
            var found = -1
            for ((_, groupImages) in albumGroups) {
                running++ // header row
                val i = groupImages.indexOfFirst { it.uri == anchor }
                if (i >= 0) {
                    found = running + i
                    break
                }
                running += groupImages.size
            }
            found
        } else {
            displayItems.indexOfFirst { it.uri == anchor }
        }
        if (index >= 0) {
            // Wait for the grid to be laid out with ALL items (not just the
            // first partial batch) before scrolling to the anchor.
            val lazyCount = displayItems.size + if (isGrouped) albumGroups.size else 0
            snapshotFlow { albumGridState.layoutInfo.totalItemsCount }
                .first { it >= lazyCount }
            albumGridState.scrollToItem(index, savedAnchorOffset.coerceAtLeast(0))
        }
        restoreDone = true
    }

    BackHandler(enabled = isMultiSelectMode || openedAlbum != null) {
        when {
            isMultiSelectMode -> {
                isMultiSelectMode = false
                selectedImageUris = emptySet()
            }
            openedAlbum != null -> closeAlbum()
        }
    }

    fun shareSelected() {
        val uris = selectedImageUris.toList()
        if (uris.isEmpty()) return
        try {
            val parsed = uris.map { Uri.parse(it) }
            val types = parsed.mapNotNull { context.contentResolver.getType(it) }.distinct()
            val hasVideo = uris.any { it.contains("/video/") }
            val mime = when {
                parsed.size == 1 ->
                    types.firstOrNull() ?: if (hasVideo) "video/*" else "image/*"
                types.isNotEmpty() && types.all { it.startsWith("image/") } -> "image/*"
                types.isNotEmpty() && types.all { it.startsWith("video/") } -> "video/*"
                hasVideo -> "*/*"
                else -> "image/*"
            }
            val intent = if (parsed.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, parsed[0])
                    clipData = ClipData.newUri(
                        context.contentResolver, "shared", parsed[0]
                    )
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(parsed))
                    clipData = ClipData.newUri(
                        context.contentResolver, "shared", parsed[0]
                    ).apply {
                        parsed.drop(1).forEach { addItem(ClipData.Item(it)) }
                    }
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, "Share"))
        } catch (e: Exception) {
            scope.launch {
                snackbarHostState.showSnackbar("Could not share: ${e.message}")
            }
        }
    }

    var showNewAlbum by remember { mutableStateOf(false) }
    var newAlbumName by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportDialogOp by remember { mutableStateOf("copy") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAlbumMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameTargetId by remember { mutableLongStateOf(-1L) }
    var renameAlbumName by remember { mutableStateOf("") }
    var cardMenuAlbumId by remember { mutableLongStateOf(-1L) }
    var coverPickerAlbumId by remember { mutableLongStateOf(-1L) }
    var draggingAlbumId by remember { mutableStateOf<Long?>(null) }
    var dragAmount by remember { mutableStateOf(Offset.Zero) }
    val openRenameDialog: (AlbumEntity) -> Unit = { album ->
        renameTargetId = album.id
        renameAlbumName = album.name
        showRenameDialog = true
    }

    var pendingExportAlbumFolder by remember { mutableStateOf<String?>(null) }
    var pendingExportIsMove by remember { mutableStateOf(false) }

    fun exportTo(
        destDir: java.io.File?,
        treeUri: android.net.Uri?,
        albumFolderName: String?,
        isMove: Boolean
    ) {
        val uris = openedUris
        if (uris.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("Album is empty") }
            return
        }
        val safeFolder = albumFolderName?.trim()?.takeIf { it.isNotEmpty() }
            ?.replace("/", "_")?.replace("\\", "_")
        val targetDir = if (destDir != null && safeFolder != null) {
            java.io.File(destDir, safeFolder)
        } else {
            destDir
        }
        val safSubDir = if (targetDir == null) safeFolder else null
        scope.launch {
            val results = withContext(Dispatchers.IO) {
                if (isMove) {
                    FileOperationHelper.batchMoveViaFiles(
                        context, uris, targetDir, treeUri, safSubDir
                    )
                } else {
                    FileOperationHelper.batchCopyViaFiles(
                        context, uris, targetDir, treeUri, safSubDir = safSubDir
                    )
                }
            }
            val ok = results.count { it.second.success }
            if (isMove) {
                withContext(Dispatchers.IO) {
                    for ((src, result) in results) {
                        if (!result.success) continue
                        val destination = result.destination ?: continue
                        if (destination == src) continue
                        val newUri = FileOperationHelper.resolveNewImageUri(
                            context, destination, treeUri
                        )
                        if (newUri != null && newUri != src) {
                            app.database.tagDao().moveImageCrossRef(src, newUri)
                            dao.moveItemUri(src, newUri)
                        }
                    }
                    val needDelete = results
                        .filter { it.second.success && it.second.sourceNeedsDeletion }
                        .map { it.first }
                    if (needDelete.isNotEmpty()) {
                        FileOperationHelper.deleteMoveSources(context, needDelete)
                    }
                }
            }
            withContext(Dispatchers.IO) {
                repository.refreshImagesFromMediaStore()
            }
            val targetName = safeFolder
                ?: targetDir?.name
                ?: treeUri?.lastPathSegment?.substringAfterLast(':')?.ifBlank { "selected folder" }
                ?: "selected folder"
            snackbarHostState.showSnackbar(
                if (isMove) "Moved $ok/${uris.size} item(s) to \"$targetName\""
                else "Exported $ok/${uris.size} item(s) to \"$targetName\""
            )
        }
    }

    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            exportTo(null, uri, pendingExportAlbumFolder, pendingExportIsMove)
            pendingExportAlbumFolder = null
            pendingExportIsMove = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = openedAlbum?.name ?: "Album View",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            isMultiSelectMode -> {
                                isMultiSelectMode = false
                                selectedImageUris = emptySet()
                            }
                            openedAlbum != null -> closeAlbum()
                            else -> onBack()
                        }
                    }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (openedAlbum != null) {
                        Box {
                            var showSortMenu by remember { mutableStateOf(false) }
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Default.Sort, contentDescription = "Sort")
                            }
                            AlbumSortMenu(
                                expanded = showSortMenu,
                                onDismiss = { showSortMenu = false },
                                sortMode = albumSortMode,
                                onSortChange = {
                                    albumSortMode = it
                                    showSortMenu = false
                                },
                                groupByMode = groupByMode,
                                onGroupByChange = {
                                    groupByMode = it
                                    showSortMenu = false
                                }
                            )
                        }
                        Box {
                            IconButton(onClick = { showAlbumMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Album menu")
                            }
                            DropdownMenu(
                                expanded = showAlbumMenu,
                                onDismissRequest = { showAlbumMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Change cover") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Image,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showAlbumMenu = false
                                        coverPickerAlbumId = openedAlbum.id
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy to") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showAlbumMenu = false
                                        exportDialogOp = "copy"
                                        showExportDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Forward,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showAlbumMenu = false
                                        exportDialogOp = "move"
                                        showExportDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename album") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showAlbumMenu = false
                                        openRenameDialog(openedAlbum)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete album", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showAlbumMenu = false
                                        showDeleteConfirm = true
                                    }
                                )
                            }
                        }
                    } else {
                        Box {
                            var showAlbumListSortMenu by remember { mutableStateOf(false) }
                            IconButton(onClick = { showAlbumListSortMenu = true }) {
                                Icon(Icons.Default.Sort, contentDescription = "Sort albums")
                            }
                            DropdownMenu(
                                expanded = showAlbumListSortMenu,
                                onDismissRequest = { showAlbumListSortMenu = false }
                            ) {
                                listOf(
                                    "Newest first" to AlbumListSortMode.CREATED_DESC,
                                    "Oldest first" to AlbumListSortMode.CREATED_ASC,
                                    "Name ↑" to AlbumListSortMode.NAME_ASC,
                                    "Name ↓" to AlbumListSortMode.NAME_DESC,
                                    "Item count ↓" to AlbumListSortMode.ITEM_COUNT_DESC,
                                    "Item count ↑" to AlbumListSortMode.ITEM_COUNT_ASC,
                                    "Last modified ↓" to AlbumListSortMode.LAST_MODIFIED_DESC,
                                    "Last modified ↑" to AlbumListSortMode.LAST_MODIFIED_ASC,
                                    "Custom order (drag)" to AlbumListSortMode.CUSTOM
                                ).forEach { (label, mode) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            albumListSortMode = mode
                                            showAlbumListSortMenu = false
                                        },
                                        trailingIcon = if (albumListSortMode == mode) {
                                            {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null
                                    )
                                }
                            }
                        }
                    }
                }
            )
        },
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        bottomBar = {
            if (isMultiSelectMode && openedAlbum != null) {
                val allContextSelected = albumUris.isNotEmpty() &&
                    albumUris.all { it in selectedImageUris }
                BatchMultiSelectBar(
                    selectedCount = selectedImageUris.size,
                    allContextSelected = allContextSelected,
                    onCancel = {
                        isMultiSelectMode = false
                        selectedImageUris = emptySet()
                    },
                    onSelectAll = {
                        selectedImageUris = if (allContextSelected) emptySet()
                        else selectedImageUris + albumUris.toSet()
                    },
                    onAction = { key ->
                        when (key) {
                            ActionKey.REMOVE_FROM_ALBUM -> {
                                val uris = selectedImageUris.toList()
                                val albumId = openedAlbumId
                                if (uris.isNotEmpty() && albumId >= 0L) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            uris.forEach { dao.removeItem(albumId, it) }
                                        }
                                        selectedImageUris = emptySet()
                                        isMultiSelectMode = false
                                        snackbarHostState.showSnackbar(
                                            "Removed ${uris.size} item(s) from album"
                                        )
                                    }
                                }
                            }
                            ActionKey.SHARE -> shareSelected()
                            else -> batchAction = key.toSearchBatchAction()
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (openedAlbum == null) {
                FloatingActionButton(onClick = {
                    newAlbumName = ""
                    showNewAlbum = true
                }) {
                    Icon(Icons.Default.Add, contentDescription = "New album")
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (openedAlbum == null) {
                if (albums.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.Collections,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "No albums yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Select photos or videos in a folder and choose \"Add to album\", or save search results to an album.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    val itemsByAlbum = albumItemsByAlbum
                    Box(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = albumListGridState,
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(sortedAlbums, key = { it.id }) { album ->
                            val albumIndex = sortedAlbums.indexOfFirst { it.id == album.id }
                            val albumItems = itemsByAlbum[album.id].orEmpty()
                            val previewUri = album.coverUri
                                ?.takeIf { cover ->
                                    albumItems.any { it.imageUri == cover } && cover in libraryByUri
                                }
                                ?: albumItems.firstOrNull { it.imageUri in libraryByUri }?.imageUri
                            val count = albumItems.size
                            ElevatedCard(
                                onClick = {
                                    isMultiSelectMode = false
                                    selectedImageUris = emptySet()
                                    batchAction = null
                                    savedAnchorUri = null
                                    savedAnchorOffset = 0
                                    restoreDone = false
                                    openedAlbumId = album.id
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Box(modifier = Modifier.fillMaxWidth().height(140.dp)) {
                                    if (previewUri != null) {
                                        ImageThumbnail(
                                            imageUri = previewUri,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(
                                                            MaterialTheme.colorScheme.surfaceVariant,
                                                            MaterialTheme.colorScheme.surface
                                                        )
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Collections,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                                modifier = Modifier.size(44.dp)
                                            )
                                        }
                                    }
                                    // Dark scrim keeps the name/count readable on any cover.
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(72.dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(
                                                        Color.Transparent,
                                                        Color.Black.copy(alpha = 0.75f)
                                                    )
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = album.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "$count items",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                    if (albumListSortMode == AlbumListSortMode.CUSTOM) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(6.dp)
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.35f))
                                                .pointerInput(album.id, sortedAlbums.size) {
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = {
                                                            draggingAlbumId = album.id
                                                            dragAmount = Offset.Zero
                                                        },
                                                        onDragCancel = {
                                                            draggingAlbumId = null
                                                            dragAmount = Offset.Zero
                                                        },
                                                        onDragEnd = {
                                                            val vertical = dragAmount.y
                                                            val horizontal = dragAmount.x
                                                            val target = when {
                                                                abs(vertical) >= 120f -> albumIndex + if (vertical > 0f) 2 else -2
                                                                abs(horizontal) >= 100f -> albumIndex + if (horizontal > 0f) 1 else -1
                                                                else -> albumIndex
                                                            }.coerceIn(0, sortedAlbums.lastIndex)
                                                            if (target != albumIndex) {
                                                                val reordered = sortedAlbums.toMutableList()
                                                                val moved = reordered.removeAt(albumIndex)
                                                                reordered.add(target, moved)
                                                                scope.launch {
                                                                    reordered.forEachIndexed { index, item ->
                                                                        dao.setAlbumCustomOrder(item.id, index)
                                                                    }
                                                                }
                                                            }
                                                            draggingAlbumId = null
                                                            dragAmount = Offset.Zero
                                                        },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            dragAmount += amount
                                                        }
                                                    )
                                                }
                                        ) {
                                            Icon(
                                                Icons.Default.DragHandle,
                                                contentDescription = "Drag to reorder album",
                                                tint = Color.White,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(6.dp)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.35f))
                                    ) {
                                        IconButton(
                                            onClick = { cardMenuAlbumId = album.id },
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Icon(
                                                Icons.Default.MoreVert,
                                                contentDescription = "Album menu",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = cardMenuAlbumId == album.id,
                                        onDismissRequest = { cardMenuAlbumId = -1L }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Change cover") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Image,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            onClick = {
                                                cardMenuAlbumId = -1L
                                                coverPickerAlbumId = album.id
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rename album") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            onClick = {
                                                cardMenuAlbumId = -1L
                                                openRenameDialog(album)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    GridScrollBar(albumListGridState)
                    }
                }
            } else {
                if (openedItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No items in this album",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                    val gridModifier = Modifier
                        .fillMaxSize()
                        .background(Color.White)
                        .swipeSelectContainer(
                            state = swipeSelection,
                            enabled = swipeSelect != null,
                            onSelect = { swipeSelect?.invoke(it) },
                            onAutoScroll = { delta -> albumGridState.scrollBy(delta) }
                        )
                    val cellClick: (ImageItem) -> Unit = { item ->
                        val isSelected = item.uri in selectedImageUris
                        if (isMultiSelectMode) {
                            selectedImageUris = if (isSelected)
                                selectedImageUris - item.uri
                            else
                                selectedImageUris + item.uri
                        } else {
                            captureAnchor()
                            onImageClick(item.uri, displayUris)
                        }
                    }
                    val cellLongClick: (ImageItem) -> Unit = { item ->
                        val isSelected = item.uri in selectedImageUris
                        if (isMultiSelectMode) {
                            selectedImageUris = if (isSelected)
                                selectedImageUris - item.uri
                            else
                                selectedImageUris + item.uri
                        } else {
                            isMultiSelectMode = true
                            selectedImageUris = setOf(item.uri)
                        }
                    }
                    if (isGrouped) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = albumGridState,
                            contentPadding = PaddingValues(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = gridModifier
                        ) {
                            albumGroups.forEach { (header, groupImages) ->
                                item(span = { GridItemSpan(3) }) {
                                    GroupHeaderBar(
                                        label = header,
                                        onLongSelect = {
                                            isMultiSelectMode = true
                                            selectedImageUris = selectedImageUris +
                                                groupImages.map { it.uri }
                                        }
                                    )
                                }
                                items(groupImages, key = { it.uri }) { item ->
                                    AlbumGridCell(
                                        item = item,
                                        isMultiSelectMode = isMultiSelectMode,
                                        isSelected = item.uri in selectedImageUris,
                                        tagged = item.uri in taggedUriSet,
                                        swipeSelection = swipeSelection,
                                        onClick = { cellClick(item) },
                                        onLongClick = { cellLongClick(item) }
                                    )
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = albumGridState,
                            contentPadding = PaddingValues(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = gridModifier
                        ) {
                            items(displayItems, key = { it.uri }) { item ->
                                AlbumGridCell(
                                    item = item,
                                    isMultiSelectMode = isMultiSelectMode,
                                    isSelected = item.uri in selectedImageUris,
                                    tagged = item.uri in taggedUriSet,
                                    swipeSelection = swipeSelection,
                                    onClick = { cellClick(item) },
                                    onLongClick = { cellLongClick(item) }
                                )
                            }
                        }
                    }
                    GridScrollBar(albumGridState)
                    }
                }
            }
        }
    }

    if (showNewAlbum) {
        AlertDialog(
            onDismissRequest = { showNewAlbum = false },
            title = { Text("New album") },
            text = {
                OutlinedTextField(
                    value = newAlbumName,
                    onValueChange = { newAlbumName = it },
                    singleLine = true,
                    label = { Text("Album name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newAlbumName.isNotBlank(),
                    onClick = {
                        val name = newAlbumName.trim()
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AlbumStore.getOrCreateAlbum(dao, name)
                            }
                            showNewAlbum = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewAlbum = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename album") },
            text = {
                OutlinedTextField(
                    value = renameAlbumName,
                    onValueChange = { renameAlbumName = it },
                    singleLine = true,
                    label = { Text("Album name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameAlbumName.isNotBlank(),
                    onClick = {
                        val name = renameAlbumName.trim()
                        val targetId = renameTargetId
                        showRenameDialog = false
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                val existing = dao.getAlbumByName(name)
                                if (existing != null && existing.id != targetId) {
                                    false
                                } else {
                                    dao.renameAlbum(targetId, name)
                                    true
                                }
                            }
                            snackbarHostState.showSnackbar(
                                if (ok) "Renamed to \"$name\"" else "An album named \"$name\" already exists"
                            )
                        }
                    }
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showExportDialog) {
        val isMove = exportDialogOp == "move"
        CopyMoveDestinationDialog(
            isCopy = !isMove,
            title = if (isMove) "Move album to folder" else "Export album to folder",
            onDismiss = { showExportDialog = false },
            onPickFolder = { dir ->
                showExportDialog = false
                exportTo(dir, null, openedAlbum?.name, isMove)
            },
            onPickSystem = {
                showExportDialog = false
                pendingExportAlbumFolder = openedAlbum?.name
                pendingExportIsMove = isMove
                treeLauncher.launch(null)
            }
        )
    }

    if (coverPickerAlbumId >= 0L) {
        val coverAlbum = albums.firstOrNull { it.id == coverPickerAlbumId }
        if (coverAlbum != null) {
            val coverUris = allItems
                .filter { it.albumId == coverAlbum.id }
                .sortedBy { it.addedAt }
                .map { it.imageUri }
                .filter { it in libraryByUri }
            AlertDialog(
                onDismissRequest = { coverPickerAlbumId = -1L },
                title = { Text("Choose cover") },
                text = {
                    if (coverUris.isEmpty()) {
                        Text(
                            text = "No items in this album",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                        ) {
                            items(coverUris, key = { it }) { uri ->
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .combinedClickable(
                                            onClick = {
                                                val albumId = coverAlbum.id
                                                val name = coverAlbum.name
                                                coverPickerAlbumId = -1L
                                                scope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        dao.setAlbumCover(albumId, uri)
                                                    }
                                                    snackbarHostState.showSnackbar(
                                                        "Cover updated for \"$name\""
                                                    )
                                                }
                                            }
                                        )
                                ) {
                                    ImageThumbnail(
                                        imageUri = uri,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                    )
                                    if (coverAlbum.coverUri == uri) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.primary,
                                                    CircleShape
                                                )
                                                .padding(3.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = "Current cover",
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { coverPickerAlbumId = -1L }) { Text("Close") }
                }
            )
        }
    }

    if (showDeleteConfirm) {
        val album = openedAlbum
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete album?") },
            text = {
                Text("Remove \"${album?.name ?: ""}\" from Album View? The photos and videos themselves are not deleted.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    if (album != null) {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                dao.removeAllItemsFromAlbum(album.id)
                                dao.deleteAlbumById(album.id)
                            }
                            openedAlbumId = -1L
                        }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    SearchBatchActionHost(
        action = batchAction,
        uris = selectedImageUris.toList(),
        images = openedItems,
        onConsumed = { batchAction = null },
        onMessage = { text -> scope.launch { snackbarHostState.showSnackbar(text) } },
        onNavigateToImageEdit = onNavigateToImageEdit,
        onNavigateToWechatGrid = onNavigateToWechatGrid,
        onNavigateToAiEdit = onNavigateToAiEdit,
        sourceAlbumId = openedAlbumId.takeIf { it >= 0L },
        onAlbumMoved = {
            selectedImageUris = emptySet()
            isMultiSelectMode = false
        }
    )
}

/** Sort / Group-by menu for the Album View grid — mirrors the folder view. */
@Composable
private fun AlbumSortMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    sortMode: FolderSortMode,
    onSortChange: (FolderSortMode) -> Unit,
    groupByMode: GroupByMode,
    onGroupByChange: (GroupByMode) -> Unit
) {
    var showGroupSubmenu by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) showGroupSubmenu = false }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (!showGroupSubmenu) {
            listOf(
                "↓Modified date" to FolderSortMode.MODIFIED_DATE_DESC,
                "↑Modified date" to FolderSortMode.MODIFIED_DATE_ASC,
                "↑Name" to FolderSortMode.NAME_ASC,
                "↓Name" to FolderSortMode.NAME_DESC,
                "Rating ↓" to FolderSortMode.USER_RATING_DESC,
                "Rating ↑" to FolderSortMode.USER_RATING_ASC,
                "AI Score ↓" to FolderSortMode.AI_SCORE_DESC,
                "AI Score ↑" to FolderSortMode.AI_SCORE_ASC
            ).forEach { (label, mode) ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, modifier = Modifier.weight(1f))
                            if (sortMode == mode) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    onClick = { onSortChange(mode) }
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Group by", modifier = Modifier.weight(1f))
                        Icon(
                            Icons.Default.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                onClick = { showGroupSubmenu = true }
            )
        } else {
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Sort options", modifier = Modifier.weight(1f))
                    }
                },
                onClick = { showGroupSubmenu = false }
            )
            HorizontalDivider()
            listOf(
                "None" to GroupByMode.NONE,
                "Day" to GroupByMode.DAY,
                "Month" to GroupByMode.MONTH,
                "Year" to GroupByMode.YEAR,
                "Rating Score" to GroupByMode.RATING_SCORE,
                "AI Score" to GroupByMode.AI_SCORE
            ).forEach { (label, mode) ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, modifier = Modifier.weight(1f))
                            if (groupByMode == mode) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    onClick = { onGroupByChange(mode) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumGridCell(
    item: ImageItem,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    tagged: Boolean,
    swipeSelection: SwipeSelectionState?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .swipeSelectCell(swipeSelection, item.uri)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        ImageThumbnail(
            imageUri = item.uri,
            modifier = Modifier.fillMaxSize(),
            backgroundColor = Color.White,
            rating = item.rating,
            aiScore = item.aiScore,
            tagged = tagged
        )
        if (isMultiSelectMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (isSelected) Color(0x80000000)
                        else Color(0x33000000)
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(
                        color = if (isSelected)
                            MaterialTheme.colorScheme.primary
                        else Color.White.copy(alpha = 0.6f),
                        shape = CircleShape
                    )
                    .padding(3.dp)
            ) {
                if (isSelected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
