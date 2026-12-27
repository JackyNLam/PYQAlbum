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
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.pyqcr.ui.component.AppSnackbarHost
import com.pyqcr.ui.component.BatchMultiSelectBar
import com.pyqcr.ui.component.CopyMoveDestinationDialog
import com.pyqcr.ui.component.GridScrollBar
import com.pyqcr.ui.component.ImageThumbnail
import com.pyqcr.ui.component.rememberSwipeSelectionState
import com.pyqcr.ui.component.swipeSelectCell
import com.pyqcr.ui.component.swipeSelectContainer
import com.pyqcr.ui.util.FileOperationHelper
import com.pyqcr.util.AlbumStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        val index = openedItems.indexOfFirst { it.uri == anchor }
        if (index >= 0) {
            // Wait for the grid to be laid out with ALL opened items (not just
            // the first partial batch) before scrolling to the anchor.
            snapshotFlow { albumGridState.layoutInfo.totalItemsCount }
                .first { it >= openedItems.size }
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
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAlbumMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameTargetId by remember { mutableLongStateOf(-1L) }
    var renameAlbumName by remember { mutableStateOf("") }
    var cardMenuAlbumId by remember { mutableLongStateOf(-1L) }
    val openRenameDialog: (AlbumEntity) -> Unit = { album ->
        renameTargetId = album.id
        renameAlbumName = album.name
        showRenameDialog = true
    }

    var pendingExportAlbumFolder by remember { mutableStateOf<String?>(null) }

    fun exportTo(destDir: java.io.File?, treeUri: android.net.Uri?, albumFolderName: String?) {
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
                FileOperationHelper.batchCopyViaFiles(
                    context, uris, targetDir, treeUri, safSubDir = safSubDir
                )
            }
            val ok = results.count { it.second.success }
            withContext(Dispatchers.IO) {
                repository.refreshImagesFromMediaStore()
            }
            val targetName = safeFolder
                ?: targetDir?.name
                ?: treeUri?.lastPathSegment?.substringAfterLast(':')?.ifBlank { "selected folder" }
                ?: "selected folder"
            snackbarHostState.showSnackbar("Exported $ok/${uris.size} item(s) to \"$targetName\"")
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
            exportTo(null, uri, pendingExportAlbumFolder)
            pendingExportAlbumFolder = null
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
                        IconButton(onClick = { showExportDialog = true }) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = "Export album to folder"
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
                    onCollage = { batchAction = SearchBatchAction.COLLAGE },
                    onTag = { batchAction = SearchBatchAction.TAG },
                    onRate = { batchAction = SearchBatchAction.RATE },
                    onFavourite = { batchAction = SearchBatchAction.FAVOURITE },
                    onSelectForAi = { batchAction = SearchBatchAction.AI_RATING },
                    onSelectForAiTag = { batchAction = SearchBatchAction.AI_TAG },
                    onAddToAlbum = { batchAction = SearchBatchAction.ADD_TO_ALBUM },
                    onRemoveFromAlbum = {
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
                    },
                    onResize = { batchAction = SearchBatchAction.RESIZE },
                    onRename = { batchAction = SearchBatchAction.RENAME },
                    onAiEdit = { batchAction = SearchBatchAction.AI_EDIT },
                    onEditImages = { batchAction = SearchBatchAction.EDIT_IMAGES },
                    onWechatGrid = { batchAction = SearchBatchAction.WECHAT_GRID },
                    onCopyTo = { batchAction = SearchBatchAction.COPY },
                    onMoveTo = { batchAction = SearchBatchAction.MOVE },
                    onMoveToVault = { batchAction = SearchBatchAction.VAULT },
                    onDelete = { batchAction = SearchBatchAction.DELETE },
                    onShare = { shareSelected() }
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
                    val itemsByAlbum = remember(allItems) {
                        allItems.groupBy { it.albumId }
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = albumListGridState,
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(albums, key = { it.id }) { album ->
                            val previewUri = itemsByAlbum[album.id]
                                ?.firstOrNull { it.imageUri in libraryByUri }
                                ?.imageUri
                            val count = itemsByAlbum[album.id]?.size ?: 0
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
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = albumGridState,
                        contentPadding = PaddingValues(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White)
                            .swipeSelectContainer(
                                state = swipeSelection,
                                enabled = swipeSelect != null,
                                onSelect = { swipeSelect?.invoke(it) },
                                onAutoScroll = { delta -> albumGridState.scrollBy(delta) }
                            )
                    ) {
                        items(openedItems, key = { it.uri }) { item ->
                            val isSelected = item.uri in selectedImageUris
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .swipeSelectCell(swipeSelection, item.uri)
                                    .combinedClickable(
                                        onClick = {
                                            if (isMultiSelectMode) {
                                                selectedImageUris = if (isSelected)
                                                    selectedImageUris - item.uri
                                                else
                                                    selectedImageUris + item.uri
                                            } else {
                                                captureAnchor()
                                                onImageClick(item.uri, albumUris)
                                            }
                                        },
                                        onLongClick = {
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
                                    )
                            ) {
                                ImageThumbnail(
                                    imageUri = item.uri,
                                    modifier = Modifier.fillMaxSize(),
                                    backgroundColor = Color.White,
                                    rating = item.rating,
                                    aiScore = item.aiScore,
                                    tagged = item.uri in taggedUriSet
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
        CopyMoveDestinationDialog(
            isCopy = true,
            title = "Export album to folder",
            onDismiss = { showExportDialog = false },
            onPickFolder = { dir ->
                showExportDialog = false
                exportTo(dir, null, openedAlbum?.name)
            },
            onPickSystem = {
                showExportDialog = false
                pendingExportAlbumFolder = openedAlbum?.name
                treeLauncher.launch(null)
            }
        )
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
        onNavigateToAiEdit = onNavigateToAiEdit
    )
}
