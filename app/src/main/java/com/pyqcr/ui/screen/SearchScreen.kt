package com.pyqcr.ui.screen

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import coil3.compose.AsyncImage
import com.pyqcr.PyqCrApp
import com.pyqcr.data.model.ImageItem
import com.pyqcr.data.repository.AlbumRepository
import com.pyqcr.ui.component.AddToAlbumDialog
import com.pyqcr.ui.component.AppSnackbarHost
import com.pyqcr.ui.component.BatchMultiSelectBar
import com.pyqcr.ui.component.recordMediaThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Result order — the criteria the search form itself offers. */
private enum class SearchSort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME("Name A–Z"),
    SIZE_BIG("Largest first"),
    SIZE_SMALL("Smallest first"),
    RATING("Rating high–low"),
    AI_SCORE("AI score high–low")
}

/**
 * The criteria one Search press actually ran with. The form's own fields stay
 * free to edit without touching the list — the library is only re-filtered
 * when Search is pressed, which keeps a big library from being scanned on
 * every keystroke.
 */
private data class AppliedSearch(
    val name: String,
    val folder: String,
    val albumId: Long?,
    val dateFrom: String,
    val dateTo: String,
    val minSizeMb: String,
    val maxSizeMb: String,
    val minRating: Float,
    val minAiScore: Float,
    val selectedTagIds: Set<Long> = emptySet()
)

/** Keeps the last Search snapshot across navigation to the detail viewer. */
private val AppliedSearchSaver = listSaver<AppliedSearch?, Any>(
    save = { value ->
        if (value == null) emptyList() else listOf(
            value.name,
            value.folder,
            value.albumId ?: -1L,
            value.dateFrom,
            value.dateTo,
            value.minSizeMb,
            value.maxSizeMb,
            value.minRating,
            value.minAiScore,
            value.selectedTagIds.joinToString(",")
        )
    },
    restore = { list ->
        if (list.isEmpty()) return@listSaver null
        AppliedSearch(
            name = list[0] as String,
            folder = list[1] as String,
            albumId = (list[2] as Long).takeIf { it >= 0L },
            dateFrom = list[3] as String,
            dateTo = list[4] as String,
            minSizeMb = list[5] as String,
            maxSizeMb = list[6] as String,
            minRating = list[7] as Float,
            minAiScore = list[8] as Float,
            selectedTagIds = (list[9] as String)
                .split(",")
                .mapNotNull { it.toLongOrNull() }
                .toSet()
        )
    }
)

private val TagIdSetSaver = Saver<Set<Long>, String>(
    save = { it.joinToString(",") },
    restore = { text ->
        if (text.isBlank()) emptySet()
        else text.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    }
)

/**
 * Library search from the left drawer.
 *
 * Every criterion the gallery stores is filterable here: filename, folder name,
 * date (a range, typed or with the quick chips), file size, star rating and AI
 * score. Filters combine with AND, results only appear after the Search button
 * is pressed, and every result is a row the album shows, so it always opens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onImageClick: (uri: String, uris: List<String>) -> Unit,
    onNavigateToImageEdit: () -> Unit = {},
    onNavigateToWechatGrid: () -> Unit = {},
    onNavigateToAiEdit: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val repository = remember { AlbumRepository(context, app.database) }
    val albumDao = remember { app.database.albumDao() }
    val tagDao = remember { app.database.tagDao() }
    val albumsFlow = remember { albumDao.getAllAlbums() }
    val albumItemsFlow = remember { albumDao.getAllAlbumItems() }
    val tagsFlow = remember { tagDao.getAllTags() }
    val tagCrossRefsFlow = remember { tagDao.getAllCrossRefs() }
    val albums by albumsFlow.collectAsState(initial = emptyList())
    val albumItems by albumItemsFlow.collectAsState(initial = emptyList())
    val tags by tagsFlow.collectAsState(initial = emptyList())
    val tagCrossRefs by tagCrossRefsFlow.collectAsState(initial = emptyList())
    val albumUriSets = remember(albumItems) {
        albumItems.groupBy { it.albumId }
            .mapValues { (_, rows) -> rows.map { it.imageUri }.toSet() }
    }
    // uri -> tag ids, so tag filtering is one lookup per item
    val tagsByUri = remember(tagCrossRefs) {
        tagCrossRefs.groupBy { it.imageUri }
            .mapValues { (_, rows) -> rows.map { it.tagId }.toSet() }
    }

    var images by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        repository.getAllImages().collect { images = it }
    }

    // Videos are not in the Room images table, so they are read live for the
    // whole library (getFolderVideos(null)). They carry no rating/AI score, so
    // those two criteria naturally hide them.
    var videos by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        videos = withContext(Dispatchers.IO) { repository.getFolderVideos(null) }
    }

    val library = remember(images, videos) { images + videos }

    var nameQuery by rememberSaveable { mutableStateOf("") }
    var folderQuery by rememberSaveable { mutableStateOf("") }
    var selectedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAlbumMenu by remember { mutableStateOf(false) }
    var dateFrom by rememberSaveable { mutableStateOf("") }
    var dateTo by rememberSaveable { mutableStateOf("") }
    var minSizeMb by rememberSaveable { mutableStateOf("") }
    var maxSizeMb by rememberSaveable { mutableStateOf("") }
    var minRating by rememberSaveable { mutableFloatStateOf(0f) }
    var minAiScore by rememberSaveable { mutableFloatStateOf(0f) }
    var sort by rememberSaveable { mutableStateOf(SearchSort.NEWEST) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showFolderMenu by remember { mutableStateOf(false) }
    // Multi-select tag filter (AND: an item must carry every selected tag)
    var selectedTagIds by rememberSaveable(stateSaver = TagIdSetSaver) {
        mutableStateOf<Set<Long>>(emptySet())
    }
    // The criteria the last Search press ran with. Null until then, so the
    // list is built from this snapshot and never from the live form fields.
    var applied by rememberSaveable(stateSaver = AppliedSearchSaver) {
        mutableStateOf<AppliedSearch?>(null)
    }

    // ---- multi-select (the folder view's batch actions) -------------------
    var multiSelect by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchAction by remember { mutableStateOf<SearchBatchAction?>(null) }
    var albumDialogUris by remember { mutableStateOf<List<String>?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Result-list viewport memory: saved when this screen is paused (opening
    // the detail viewer) and applied once the results are rendered again.
    val resultListState = rememberLazyListState()
    var pendingResultAnchor by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingResultOffset by rememberSaveable { mutableIntStateOf(0) }
    var resultScreenResumed by remember { mutableStateOf(true) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // A new search starts a fresh selection: acting on rows that are no longer
    // on screen would be a surprise.
    LaunchedEffect(applied) {
        multiSelect = false
        selection = emptySet()
    }

    /** Filter the library with exactly what the form holds right now. */
    fun runSearch() {
        pendingResultAnchor = null
        pendingResultOffset = 0
        applied = AppliedSearch(
            name = nameQuery.trim(),
            folder = folderQuery.trim(),
            albumId = selectedAlbumId,
            dateFrom = dateFrom.trim(),
            dateTo = dateTo.trim(),
            minSizeMb = minSizeMb.trim(),
            maxSizeMb = maxSizeMb.trim(),
            minRating = minRating,
            minAiScore = minAiScore,
            selectedTagIds = selectedTagIds
        )
    }

    fun clearFilters() {
        nameQuery = ""
        folderQuery = ""
        selectedAlbumId = null
        dateFrom = ""
        dateTo = ""
        minSizeMb = ""
        maxSizeMb = ""
        minRating = 0f
        minAiScore = 0f
        selectedTagIds = emptySet()
        pendingResultAnchor = null
        pendingResultOffset = 0
        applied = null
    }

    val hasFilters = nameQuery.isNotBlank() || folderQuery.isNotBlank() ||
        selectedAlbumId != null ||
        dateFrom.isNotBlank() || dateTo.isNotBlank() || minSizeMb.isNotBlank() ||
        maxSizeMb.isNotBlank() || minRating > 0f || minAiScore > 0f ||
        selectedTagIds.isNotEmpty()

    val folders = remember(library) {
        library.map { it.folderName }.distinct().sortedBy { it.lowercase() }
    }

    val selectedAlbum = remember(albums, selectedAlbumId) {
        albums.firstOrNull { it.id == selectedAlbumId }
    }

    val results: List<ImageItem> = remember(library, applied, sort, albumUriSets, tagsByUri) {
        val query = applied
        if (query == null) {
            emptyList()
        } else {
            val from = parseDateBound(query.dateFrom, endOfDay = false)
            val to = parseDateBound(query.dateTo, endOfDay = true)
            val minBytes = query.minSizeMb.toFloatOrNull()?.let { it * 1048576f }
            val maxBytes = query.maxSizeMb.toFloatOrNull()?.let { it * 1048576f }
            val name = query.name.lowercase()
            val folder = query.folder.lowercase()
            val albumUriSet = query.albumId?.let { albumUriSets[it] ?: emptySet() }
            val requiredTags = query.selectedTagIds
            val matched = library.filter { item ->
                (name.isEmpty() || item.displayName.lowercase().contains(name)) &&
                    (folder.isEmpty() || item.folderName.lowercase().contains(folder)) &&
                    (albumUriSet == null || item.uri in albumUriSet) &&
                    (from == null || itemSearchDate(item) >= from) &&
                    (to == null || itemSearchDate(item) < to) &&
                    (minBytes == null || item.sizeBytes >= minBytes.toLong()) &&
                    (maxBytes == null || item.sizeBytes <= maxBytes.toLong()) &&
                    (query.minRating <= 0f || item.rating >= query.minRating) &&
                    (query.minAiScore <= 0f || (item.aiScore ?: -1f) >= query.minAiScore) &&
                    (requiredTags.isEmpty() || tagsByUri[item.uri].orEmpty().containsAll(requiredTags))
            }
            when (sort) {
                SearchSort.NEWEST -> matched.sortedByDescending { itemSearchDate(it) }
                SearchSort.OLDEST -> matched.sortedBy { itemSearchDate(it) }
                SearchSort.NAME -> matched.sortedBy { it.displayName.lowercase() }
                SearchSort.SIZE_BIG -> matched.sortedByDescending { it.sizeBytes }
                SearchSort.SIZE_SMALL -> matched.sortedBy { it.sizeBytes }
                SearchSort.RATING -> matched.sortedByDescending { it.rating }
                SearchSort.AI_SCORE -> matched.sortedByDescending { it.aiScore ?: -1f }
            }
        }
    }

    // Rows that left the result set (deleted, moved, or no longer matching)
    // drop out of the selection, so the count never counts ghosts.
    LaunchedEffect(results) {
        if (selection.isNotEmpty()) {
            val visible = results.map { it.uri }.toSet()
            if (!visible.containsAll(selection)) selection = selection.intersect(visible)
        }
    }

    val resultUris = remember(results) { results.map { it.uri } }
    val currentApplied by rememberUpdatedState(applied)
    val currentResults by rememberUpdatedState(results)

    // Remember the exact result-row viewport when leaving this screen (opening
    // the detail viewer or backgrounding the app), then restore it once the
    // results are rendered again — the list can be empty for a frame while the
    // library flow re-emits, so the restore effect retries on each emission.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                val visible = resultListState.layoutInfo.visibleItemsInfo
                if (visible.isNotEmpty() && currentApplied != null) {
                    val first = visible.first()
                    pendingResultAnchor = currentResults.getOrNull(first.index)?.uri
                    pendingResultOffset = first.offset
                }
                resultScreenResumed = false
            } else if (event == Lifecycle.Event.ON_RESUME) {
                resultScreenResumed = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(pendingResultAnchor, pendingResultOffset, results, resultScreenResumed, applied) {
        if (!resultScreenResumed) return@LaunchedEffect
        val anchorUri = pendingResultAnchor ?: return@LaunchedEffect
        if (results.isEmpty()) return@LaunchedEffect
        val index = results.indexOfFirst { it.uri == anchorUri }
        if (index >= 0) {
            resultListState.scrollToItem(index, pendingResultOffset)
            pendingResultAnchor = null
        }
    }

    /** Quick date chips write the two fields, so the range stays editable. */
    fun setLastDays(days: Int) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val cal = Calendar.getInstance()
        val today = fmt.format(cal.time)
        if (days <= 1) {
            dateFrom = today
            dateTo = today
        } else {
            cal.add(Calendar.DAY_OF_YEAR, -(days - 1))
            dateFrom = fmt.format(cal.time)
            dateTo = today
        }
    }

    fun setThisYear() {
        val year = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
        dateFrom = "$year-01-01"
        dateTo = "$year-12-31"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (applied == null) "Search" else "Search results") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (applied != null) {
                        if (resultUris.isNotEmpty()) {
                            IconButton(onClick = { albumDialogUris = resultUris }) {
                                Icon(
                                    Icons.Default.Collections,
                                    contentDescription = "Save results to album"
                                )
                            }
                        }
                        // Back to the form with everything still filled in — the
                        // criteria and the result list never share the screen.
                        TextButton(onClick = { applied = null }) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Filters")
                        }
                    }
                }
            )
        },
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        bottomBar = {
            if (multiSelect) {
                BatchMultiSelectBar(
                    selectedCount = selection.size,
                    allContextSelected = selection.size == results.size && results.isNotEmpty(),
                    onCancel = {
                        multiSelect = false
                        selection = emptySet()
                    },
                    onSelectAll = {
                        selection = if (selection.size == results.size) emptySet()
                        else results.map { it.uri }.toSet()
                    },
                    onAction = { key -> batchAction = key.toSearchBatchAction() }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (applied == null) {
                // ---- criteria only ------------------------------------------
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameQuery,
                        onValueChange = { nameQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Filename contains") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (nameQuery.isNotEmpty()) {
                                IconButton(onClick = { nameQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Search
                        ),
                        // The keyboard's Search key runs exactly what the button
                        // runs — the list never changes while typing.
                        keyboardActions = KeyboardActions(onSearch = { runSearch() })
                    )

                    Box {
                        OutlinedTextField(
                            value = folderQuery,
                            onValueChange = { folderQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Folder name contains") },
                            trailingIcon = {
                                IconButton(onClick = { showFolderMenu = true }) {
                                    Icon(Icons.Default.ExpandMore, contentDescription = "Folders")
                                }
                            }
                        )
                        DropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All folders") },
                                onClick = {
                                    folderQuery = ""
                                    showFolderMenu = false
                                }
                            )
                            folders.forEach { folder ->
                                DropdownMenuItem(
                                    text = { Text(folder) },
                                    onClick = {
                                        folderQuery = folder
                                        showFolderMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        OutlinedTextField(
                            value = selectedAlbum?.name ?: "",
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Album") },
                            placeholder = { Text("Any album") },
                            leadingIcon = {
                                Icon(Icons.Default.Collections, contentDescription = null)
                            },
                            trailingIcon = {
                                Icon(Icons.Default.ExpandMore, contentDescription = "Albums")
                            }
                        )
                        // A read-only field does not open the menu itself, so a
                        // transparent tap layer sits on top of it.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { showAlbumMenu = true }
                        )
                        DropdownMenu(
                            expanded = showAlbumMenu,
                            onDismissRequest = { showAlbumMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Any album") },
                                onClick = {
                                    selectedAlbumId = null
                                    showAlbumMenu = false
                                }
                            )
                            albums.forEach { album ->
                                DropdownMenuItem(
                                    text = { Text(album.name) },
                                    onClick = {
                                        selectedAlbumId = album.id
                                        showAlbumMenu = false
                                    }
                                )
                            }
                        }
                    }

                    // Tag filter — multi-select chips (AND: the item must
                    // carry every selected tag).
                    if (tags.isNotEmpty()) {
                        Text(
                            text = if (selectedTagIds.isEmpty()) "Any tag"
                            else "Tags (${selectedTagIds.size} selected)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            tags.forEach { tag ->
                                val selected = tag.id in selectedTagIds
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedTagIds = if (selected)
                                            selectedTagIds - tag.id
                                        else
                                            selectedTagIds + tag.id
                                    },
                                    label = { Text(tag.name) }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dateFrom,
                            onValueChange = { dateFrom = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("From") },
                            placeholder = { Text("2025-01-31") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        OutlinedTextField(
                            value = dateTo,
                            onValueChange = { dateTo = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("To") },
                            placeholder = { Text("2025-12-31") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                    val badFrom = dateFrom.isNotBlank() && parseDateBound(dateFrom, false) == null
                    val badTo = dateTo.isNotBlank() && parseDateBound(dateTo, true) == null
                    val reversedRange = !badFrom && !badTo &&
                        parseDateBound(dateFrom, false)?.let { from ->
                            parseDateBound(dateTo, true)?.let { to -> from >= to }
                        } == true
                    if (badFrom || badTo) {
                        Text(
                            "Date needs yyyy-MM-dd, yyyy-MM or yyyy",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else if (reversedRange) {
                        Text(
                            "From date must not be later than To date",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            "Dates use each photo's capture date",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        Chip("Today") { setLastDays(1) }
                        Chip("7 days") { setLastDays(7) }
                        Chip("30 days") { setLastDays(30) }
                        Chip("This year") { setThisYear() }
                        Chip("Any date") {
                            dateFrom = ""
                            dateTo = ""
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minSizeMb,
                            onValueChange = { minSizeMb = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Min MB") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        OutlinedTextField(
                            value = maxSizeMb,
                            onValueChange = { maxSizeMb = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Max MB") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        Chip("< 1 MB") {
                            minSizeMb = ""
                            maxSizeMb = "1"
                        }
                        Chip("1–10 MB") {
                            minSizeMb = "1"
                            maxSizeMb = "10"
                        }
                        Chip("10–50 MB") {
                            minSizeMb = "10"
                            maxSizeMb = "50"
                        }
                        Chip("> 50 MB") {
                            minSizeMb = "50"
                            maxSizeMb = ""
                        }
                        Chip("Any size") {
                            minSizeMb = ""
                            maxSizeMb = ""
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = if (minRating <= 0f) "Any rating" else "Rating ≥ %.1f ★".format(minRating),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.width(120.dp)
                        )
                        (1..5).forEach { stars ->
                            FilterChip(
                                selected = minRating == stars.toFloat(),
                                onClick = {
                                    minRating = if (minRating == stars.toFloat()) 0f else stars.toFloat()
                                },
                                label = { Text("$stars★") }
                            )
                        }
                    }

                    Text(
                        text = if (minAiScore <= 0f) "Any AI score"
                        else "AI score ≥ ${minAiScore.toInt()}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = minAiScore,
                        onValueChange = { minAiScore = it },
                        valueRange = 0f..100f,
                        steps = 19
                    )
                    Spacer(Modifier.height(4.dp))
                    // The only thing that runs a search: pressing it snapshots the
                    // form and switches this screen to the result list. Typing in a
                    // field never re-filters the library.
                    Button(
                        onClick = { runSearch() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Search")
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                // ---- results only -------------------------------------------
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (multiSelect) "${selection.size} selected"
                            else "${results.size} of ${library.size}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (!multiSelect && results.isNotEmpty()) {
                            TextButton(onClick = {
                                multiSelect = true
                                selection = emptySet()
                            }) { Text("Select") }
                        }
                        Box {
                            TextButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(sort.label, style = MaterialTheme.typography.bodyMedium)
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                SearchSort.values().forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            sort = option
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        if (hasFilters) {
                            OutlinedButton(onClick = { clearFilters() }) {
                                Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }

                    if (results.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (library.isEmpty()) "No items in the library yet."
                                else "Nothing matches these filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            state = resultListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(results, key = { it.uri }) { item ->
                                val checked = item.uri in selection
                                SearchResultRow(
                                    item = item,
                                    multiSelect = multiSelect,
                                    checked = checked,
                                    onClick = {
                                        if (multiSelect) {
                                            selection = if (checked) selection - item.uri
                                            else selection + item.uri
                                        } else {
                                            // The viewport is captured on ON_PAUSE
                                            // and restored when this screen resumes.
                                            onImageClick(item.uri, resultUris)
                                        }
                                    },
                                    onLongClick = {
                                        multiSelect = true
                                        selection = selection + item.uri
                                    }
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }

    albumDialogUris?.let { uris ->
        AddToAlbumDialog(
            uris = uris,
            onDismiss = { albumDialogUris = null },
            onAdded = { albumName, addedCount ->
                albumDialogUris = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        "Added $addedCount item(s) to \"$albumName\""
                    )
                }
                // The toolbar action saves the whole result set, so leave the
                // selection mode when it finishes.
                multiSelect = false
                selection = emptySet()
            }
        )
    }

    // ---- batch action host ---------------------------------------------
    SearchBatchActionHost(
        action = batchAction,
        uris = selection.toList(),
        images = library,
        onConsumed = { batchAction = null },
        onMessage = { text -> scope.launch { snackbarHostState.showSnackbar(text) } },
        onNavigateToImageEdit = onNavigateToImageEdit,
        onNavigateToWechatGrid = onNavigateToWechatGrid,
        onNavigateToAiEdit = onNavigateToAiEdit,
        onAlbumMoved = {
            multiSelect = false
            selection = emptySet()
        }
    )
}

/** An action chip: applies a preset to the field above it (never a toggle). */
@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(text, style = MaterialTheme.typography.bodySmall) }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchResultRow(
    item: ImageItem,
    multiSelect: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Box(modifier = Modifier.recordMediaThumbnail(item.uri)) {
            AsyncImage(
                model = Uri.parse(item.uri),
                contentDescription = item.displayName,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop
            )
            if (multiSelect) {
                // Same visual language as the album grid's selection.
                Surface(
                    shape = CircleShape,
                    color = if (checked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(20.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (checked) Icons.Default.Check else Icons.Default.CheckCircleOutline,
                            contentDescription = null,
                            tint = if (checked) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val caption = StringBuilder(item.folderName)
                .append(" · ")
                .append(formatSearchDate(itemSearchDate(item) / 1000L))
            if (item.sizeBytes > 0L) caption.append(" · ").append(formatSearchSize(item.sizeBytes))
            if (item.uri.contains("/video/")) caption.append(" · video")
            if (item.width > 0 && item.height > 0) {
                caption.append(" · ").append(item.width).append("×").append(item.height)
            }
            Text(
                text = caption.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (item.rating > 0f) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text("%.1f".format(item.rating), style = MaterialTheme.typography.bodySmall)
                }
            }
            val score = item.aiScore
            if (score != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = "AI ${score.toInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * Parses a typed date into epoch milliseconds in the device's local time zone.
 * The lower bound is inclusive; the upper bound is the start of the next day,
 * month or year, so filtering uses the unambiguous interval [from, to).
 */
private fun parseDateBound(text: String, endOfDay: Boolean): Long? {
    val value = text.trim()
    if (value.isEmpty()) return null
    val patterns = listOf("yyyy-MM-dd", "yyyy/MM/dd", "yyyy-MM", "yyyy/MM", "yyyy")
    for (pattern in patterns) {
        val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
        val parsed = try {
            format.parse(value)
        } catch (e: Exception) {
            null
        } ?: continue
        if (format.format(parsed) != value) continue
        val precision = when (pattern.length) {
            10 -> Calendar.DAY_OF_MONTH
            7 -> Calendar.MONTH
            else -> Calendar.YEAR
        }
        val calendar = Calendar.getInstance().apply { time = parsed }
        if (endOfDay) {
            when (precision) {
                Calendar.DAY_OF_MONTH -> calendar.add(Calendar.DAY_OF_MONTH, 1)
                Calendar.MONTH -> calendar.add(Calendar.MONTH, 1)
                else -> calendar.add(Calendar.YEAR, 1)
            }
        }
        return calendar.timeInMillis
    }
    return null
}

/** MediaStore's capture date is in milliseconds; fall back to the added date. */
private fun itemSearchDate(item: ImageItem): Long =
    if (item.dateTaken > 0L) item.dateTaken else item.dateAdded * 1000L

private fun formatSearchDate(epochSeconds: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(epochSeconds * 1000L))

/** Byte count as "1.2 MB" / "856 KB" / "123 B". */
private fun formatSearchSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val kb = 1024.0
    val mb = kb * 1024
    return when {
        bytes >= mb -> String.format(Locale.getDefault(), "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.getDefault(), "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
