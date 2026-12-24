package com.pyqcr.ui.screen

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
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
import com.pyqcr.ui.component.CopyMoveDestinationDialog
import com.pyqcr.ui.component.ImageThumbnail
import com.pyqcr.ui.util.FileOperationHelper
import com.pyqcr.util.AlbumStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Album View: named albums collected from the folder grid and the search
 * results. Inside an album every item can be exported (copied) to a folder.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumViewScreen(
    onBack: () -> Unit,
    onImageClick: (String, List<String>) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val dao = app.database.albumDao()
    val repository = remember { AlbumRepository(context, app.database) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val albums by dao.getAllAlbums().collectAsState(initial = emptyList())
    val allItems by dao.getAllAlbumItems().collectAsState(initial = emptyList())

    var images by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        repository.getAllImages().collect { images = it }
    }
    var videos by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        videos = withContext(Dispatchers.IO) { repository.getFolderVideos(null) }
    }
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

    fun exportTo(destDir: java.io.File?, treeUri: android.net.Uri?) {
        val uris = openedUris
        if (uris.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("Album is empty") }
            return
        }
        scope.launch {
            val results = withContext(Dispatchers.IO) {
                FileOperationHelper.batchCopyViaFiles(context, uris, destDir, treeUri)
            }
            val ok = results.count { it.second.success }
            withContext(Dispatchers.IO) {
                repository.refreshImagesFromMediaStore()
            }
            val targetName = destDir?.name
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
            exportTo(null, uri)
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
                        if (openedAlbum != null) openedAlbumId = -1L else onBack()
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
                    LazyVerticalGrid(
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
                                onClick = { openedAlbumId = album.id },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(110.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (previewUri != null) {
                                            ImageThumbnail(
                                                imageUri = previewUri,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                            )
                                        } else {
                                            Icon(
                                                Icons.Default.Collections,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(40.dp)
                                            )
                                        }
                                        Box(modifier = Modifier.align(Alignment.TopEnd)) {
                                            IconButton(
                                                onClick = { cardMenuAlbumId = album.id }
                                            ) {
                                                Icon(
                                                    Icons.Default.MoreVert,
                                                    contentDescription = "Album menu",
                                                    tint = Color.White
                                                )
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
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = album.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "$count items",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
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
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White)
                    ) {
                        items(openedItems, key = { it.uri }) { item ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable { onImageClick(item.uri, albumUris) }
                            ) {
                                ImageThumbnail(
                                    imageUri = item.uri,
                                    modifier = Modifier.fillMaxSize(),
                                    backgroundColor = Color.White,
                                    rating = item.rating,
                                    aiScore = item.aiScore
                                )
                            }
                        }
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
                exportTo(dir, null)
            },
            onPickSystem = {
                showExportDialog = false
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
}
