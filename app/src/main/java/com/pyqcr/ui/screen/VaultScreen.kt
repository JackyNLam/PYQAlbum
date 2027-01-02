package com.pyqcr.ui.screen

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.google.gson.Gson
import com.pyqcr.PyqCrApp
import com.pyqcr.data.model.ImageItem
import com.pyqcr.data.repository.AlbumRepository
import com.pyqcr.ui.component.CopyMoveDestinationDialog
import com.pyqcr.ui.component.ImageThumbnail
import com.pyqcr.ui.component.MotionPhotoPlayer
import com.pyqcr.ui.component.QrCodeEmptyDialog
import com.pyqcr.ui.component.QrCodeResultDialog
import com.pyqcr.ui.component.QrScanResult
import com.pyqcr.ui.component.VideoPlayer
import com.pyqcr.ui.component.mediaZoomGestures
import com.pyqcr.ui.util.FileOperationHelper
import com.pyqcr.ui.util.MediaStoreUtils
import com.pyqcr.util.MotionPhotoExtractor
import com.pyqcr.util.QrCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Photo Vault — a password-protected private area reached from the left menu.
 *
 * - Move images from the gallery into app-private storage (invisible to other
 *   apps and to the album's own MediaStore-backed views); the gallery
 *   originals go to the system recycle bin (API 30+).
 * - Optionally encrypt each entry with AES-256-GCM using a key derived from
 *   the vault password (PBKDF2) — without the password the file is useless.
 *
 * Layout:
 *   vault/
 *     <id>          plaintext entry (no extension — name lives in the meta)
 *     <id>.vault    encrypted entry (magic + salt + iv + ciphertext)
 *     <id>.meta     JSON: VaultMeta(name, encrypted, hidden, dateAdded)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val repository = remember { AlbumRepository(context, app.database) }

    // Auth state
    var password by remember { mutableStateOf("") }
    var authed by remember { mutableStateOf(false) }

    // Vault state
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var galleryImages by remember { mutableStateOf<List<ImageItem>>(emptyList()) }
    var galleryVideos by remember { mutableStateOf<List<GalleryMedia>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }

    // Batch select state (folder grids)
    var vaultSelection by remember { mutableStateOf(setOf<String>()) }
    var vaultMultiSelect by remember { mutableStateOf(false) }

    // Import picker state
    var showImportPicker by remember { mutableStateOf(false) }
    var importSelection by remember { mutableStateOf(setOf<String>()) }
    // Folder filter for the import picker (null = all folders)
    var importFolderFilter by remember { mutableStateOf<String?>(null) }

    // Viewer state
    var viewingEntry by remember { mutableStateOf<VaultEntry?>(null) }
    var viewPath by remember { mutableStateOf<String?>(null) }
    var viewError by remember { mutableStateOf<String?>(null) }

    // Password-prompt plumbing: an action (view/encrypt/decrypt/move-out) is
    // parked in [pendingAction] until a vault password is entered/created.
    var pendingAction by remember { mutableStateOf<Pair<VaultAction, VaultEntry>?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var enteredPassword by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var showCreatePasswordDialog by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var newPasswordConfirm by remember { mutableStateOf("") }

    // Motion-photo state for the viewer (extracted MP4 in cache)
    var motionVideoPath by remember { mutableStateOf<String?>(null) }
    var showMotionVideo by remember { mutableStateOf(false) }

    // QR code reading state (vault selection + viewer)
    var qrScanning by remember { mutableStateOf(false) }
    var qrResults by remember { mutableStateOf<List<QrScanResult>?>(null) }
    var qrEmpty by remember { mutableStateOf(false) }

    // Folder drill-down state: null = vault folder list, otherwise one folder
    var currentFolder by remember { mutableStateOf<String?>(null) }

    // System Back: leave the current vault folder first; the viewer and the
    // dialogs are Dialogs — they consume the back press themselves.
    BackHandler(enabled = currentFolder != null && viewingEntry == null) {
        currentFolder = null
    }

    // System Back: leaving multi-select restores the plain browse UI.
    BackHandler(enabled = vaultMultiSelect && viewingEntry == null && currentFolder == null) {
        vaultMultiSelect = false
        vaultSelection = emptySet()
    }

    // Full-screen viewer state (pinch-zoom + pan, swipe-up actions panel)
    val viewingId = viewingEntry?.id
    var viewerScale by remember(viewingId) { mutableFloatStateOf(1f) }
    var viewerOffset by remember(viewingId) { mutableStateOf(Offset.Zero) }
    var viewerSize by remember(viewingId) { mutableStateOf(Size.Zero) }
    var showVaultActions by remember(viewingId) { mutableStateOf(false) }

    // Swipe feedback matching the folder-view viewer: the photo never moves;
    // a directional arrow fades in while the finger travels, the swipe outcome
    // is decided on gesture end and applied outside the gesture scope, the
    // action panel slides up, and a swiped-in neighbour fades in from dimmed.
    val swipeThreshold = with(LocalDensity.current) { 60.dp.toPx() }
    var hintActive by remember { mutableStateOf(false) }
    // 1 = right, -1 = left, 2 = up, 3 = down.
    var hintArrow by remember { mutableIntStateOf(1) }
    // 0 none, 1 next, 2 previous, 3 close, 4 show actions, 5 settle in place.
    var pendingSwipe by remember { mutableIntStateOf(0) }
    // One outcome at a time; re-armed when the viewer moves to a neighbour.
    var swipeLocked by remember(viewingId) { mutableStateOf(false) }
    var viewerEnterFade by remember(viewingId) { mutableFloatStateOf(1f) }
    // Zoom transition for the vault viewer: the picture grows into place when
    // it opens and shrinks away again when it closes.
    var viewerZoom by remember(viewingId) { mutableFloatStateOf(1f) }

    // Vault-wide password gate: the vault itself is locked (not just encrypted
    // entries), and the password can be changed from the top bar.
    var showUnlockDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var oldVaultPassword by remember { mutableStateOf("") }
    var newVaultPassword by remember { mutableStateOf("") }
    var newVaultPasswordConfirm by remember { mutableStateOf("") }

    // Storage encryption key — a SECOND secret (separate from the vault
    // password) used for the media bytes. It can only be set/changed while the
    // vault is unlocked and is never displayed back to the user.
    var showEncryptionKeyDialog by remember { mutableStateOf(false) }
    var encKeyCurrent by remember { mutableStateOf("") }
    var encKeyNew by remember { mutableStateOf("") }
    var encKeyConfirm by remember { mutableStateOf("") }

    // Decrypt prompt — the user must type the encryption key.
    var showDecryptKeyDialog by remember { mutableStateOf(false) }
    var decryptKeyInput by remember { mutableStateOf("") }
    var pendingDecryptIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Move-out folder chooser — the user picks where the unlocked files land.
    var showMoveOutDialog by remember { mutableStateOf(false) }
    var moveOutTargets by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }

    // Move between folders inside the vault.
    var showMoveFolderDialog by remember { mutableStateOf(false) }
    var moveFolderTargets by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }

    val scope = rememberCoroutineScope()

    // Originals of moved images leave the gallery. The vault copy was written
    // and byte-verified first, so the removal is direct — no system trash
    // dialog to confirm, matching how a move behaves elsewhere in the app.
    val removeOriginals: (List<String>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val removed = withContext(Dispatchers.IO) {
                    FileOperationHelper.deleteMoveSources(context, uris)
                }
                val kept = uris.size - removed.size
                Toast.makeText(
                    context,
                    if (kept == 0) "Originals removed from the gallery"
                    else "$kept original(s) kept — could not be deleted from the gallery",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Refresh the entry list from disk whenever the vault is (re)opened
    fun refreshEntries() {
        entries = VaultStorage.listEntries(context)
    }

    /**
     * Decode QR codes from the given (label → file path/URI) sources and show
     * the payload text in a dialog with Copy buttons. Encrypted vault entries
     * have no readable bytes, so callers pass only plaintext paths (the viewer
     * already resolves a decrypted cache file).
     */
    fun scanQrSources(sources: List<Pair<String, String>>) {
        if (sources.isEmpty() || qrScanning) return
        scope.launch {
            qrScanning = true
            val found = withContext(Dispatchers.IO) {
                sources.mapNotNull { (label, path) ->
                    val text = QrCodeReader.decode(context, path) ?: return@mapNotNull null
                    QrScanResult(label, text)
                }
            }
            qrScanning = false
            if (found.isEmpty()) qrEmpty = true else qrResults = found
        }
    }

    LaunchedEffect(Unit) {
        repository.getAllImages().collect { images ->
            galleryImages = images
        }
    }

    LaunchedEffect(Unit) {
        galleryVideos = withContext(Dispatchers.IO) {
            loadGalleryVideos(context)
        }
    }

    LaunchedEffect(Unit) {
        refreshEntries()
    }

    // Vault-wide password gate: the whole vault is locked behind the password
    // (first run asks you to create one, later runs ask for the existing one).
    LaunchedEffect(Unit) {
        if (!VaultStorage.hasPassword(context)) {
            newPassword = ""
            newPasswordConfirm = ""
            dialogError = null
            showCreatePasswordDialog = true
        } else {
            enteredPassword = ""
            dialogError = null
            showUnlockDialog = true
        }
    }

    /** Show the right password prompt for the current auth state. */
    val promptForAuth: () -> Unit = {
        if (!authed) {
            if (VaultStorage.hasPassword(context)) {
                enteredPassword = ""
                dialogError = null
                showUnlockDialog = true
            } else {
                newPassword = ""
                newPasswordConfirm = ""
                dialogError = null
                showCreatePasswordDialog = true
            }
        }
    }

    /** Close the full-screen viewer and reset its transform. */
    fun closeViewer() {
        // Shrink the picture away first, then dismiss — the close reads as one
        // continuous motion instead of a hard cut.
        scope.launch {
            animate(
                initialValue = viewerZoom,
                targetValue = 0f,
                animationSpec = tween(180)
            ) { fraction, _ -> viewerZoom = fraction }
            viewingEntry = null
            viewPath = null
            viewError = null
            showVaultActions = false
            viewerScale = 1f
            viewerOffset = Offset.Zero
        }
    }

    /**
     * Clamp a pan offset so the zoomed viewer image stays within the viewport
     * (same geometry as the folder-view full-screen image: at scale [s] the
     * displayed image is `intrinsic * fit * s`, so the maximum translation is
     * half the overflow per axis; the viewport size bounds it when the
     * intrinsic size is unknown).
     */
    fun clampViewerOffset(candidate: Offset, s: Float, size: Size): Offset {
        if (s <= 1f) return Offset.Zero
        val viewW = size.width
        val viewH = size.height
        if (viewW <= 0f || viewH <= 0f) return candidate
        val maxX = ((s - 1f) * viewW / 2f).coerceAtLeast(0f)
        val maxY = ((s - 1f) * viewH / 2f).coerceAtLeast(0f)
        return Offset(
            candidate.x.coerceIn(-maxX, maxX),
            candidate.y.coerceIn(-maxY, maxY)
        )
    }

    // Resolve the viewable path for [entry]. Encrypted entries are NOT viewable:
    // their bytes are AES-encrypted on disk and are only readable after an
    // explicit decrypt (which rebuilds the plaintext file in the vault).
    val resolveViewPath: (VaultEntry, String?) -> String? = { entry, _ ->
        if (entry.encrypted) {
            null
        } else {
            VaultStorage.entryFile(context, entry).absolutePath
        }
    }

    /**
     * Open the viewer for [entry]. An encrypted entry cannot be viewed before
     * it is decrypted, so tapping it asks for the encryption key first.
     */
    val openViewer: (VaultEntry) -> Unit = { entry ->
        if (entry.encrypted) {
            Toast.makeText(
                context,
                "Encrypted file — decrypt it before viewing",
                Toast.LENGTH_SHORT
            ).show()
            pendingDecryptIds = setOf(entry.id)
            decryptKeyInput = ""
            dialogError = null
            showDecryptKeyDialog = true
        } else {
            viewingEntry = entry
            viewPath = null
            viewError = null
            showVaultActions = false
            viewerScale = 1f
            viewerOffset = Offset.Zero
            scope.launch {
                // Grow into place — the same zoom feel as the album viewer.
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(240)
                ) { fraction, _ -> viewerZoom = fraction }
                viewPath = withContext(Dispatchers.IO) {
                    resolveViewPath(entry, password)
                }
                if (viewPath == null) {
                    viewError = "Could not read this file"
                }
            }
        }
    }

    /** Move the viewer to the previous/next entry within the current folder. */
    val navigateViewer: (Int) -> Unit = { delta ->
        val current = viewingEntry
        if (current != null) {
            val list = entries.filter {
                it.folder.ifBlank { "Uncategorised" } == currentFolder
            }
            val idx = list.indexOfFirst { it.id == current.id }
            val next = list.getOrNull(idx + delta)
            if (next != null) {
                openViewer(next)
            }
        }
    }

    // Runs the swipe outcome OUTSIDE the pointer-input restricted scope (same
    // contract as the folder-view viewer: plain state in the gesture loop,
    // navigation/animation here).
    LaunchedEffect(pendingSwipe) {
        if (pendingSwipe != 0) {
            swipeLocked = true
            when (pendingSwipe) {
                1 -> {
                    delay(110)
                    navigateViewer(1)
                }
                2 -> {
                    delay(110)
                    navigateViewer(-1)
                }
                3 -> {
                    delay(110)
                    closeViewer()
                }
                4 -> showVaultActions = true
            }
            hintActive = false
            if (pendingSwipe == 4 || pendingSwipe == 5) swipeLocked = false
            pendingSwipe = 0
        }
    }

    // A swiped-in neighbour fades in from a dimmed state — the same quiet cue
    // the folder-view viewer uses, without moving the image.
    LaunchedEffect(viewingId, viewerSize.width) {
        if (viewingId != null && viewerSize.width > 0f) {
            viewerEnterFade = 0.35f
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(180)
            ) { fraction, _ ->
                viewerEnterFade = 0.35f + 0.65f * fraction
            }
        }
    }

    /** Execute [action] once a verified vault password is available. */
    val runVaultAction: (VaultAction, VaultEntry, String) -> Unit = { action, entry, pwd ->
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                when (action) {
                    VaultAction.VIEW -> resolveViewPath(entry, pwd)
                    VaultAction.ENCRYPT -> {
                        // Encryption uses the saved key silently — the user
                        // never has to retype it.
                        if (VaultStorage.encryptEntryWithSavedKey(context, entry)) "encrypted" else null
                    }
                    VaultAction.DECRYPT -> {
                        // [pwd] is the encryption key the user typed; decrypt
                        // material is SHA-256(typed key).
                        if (VaultStorage.decryptEntryWithTypedKey(context, entry, pwd)) "decrypted" else null
                    }
                    VaultAction.MOVE_OUT -> {
                        // Encrypted files must be decrypted first — they can
                        // never leave the vault while still encrypted.
                        if (entry.encrypted) {
                            null
                        } else {
                            if (VaultStorage.moveOut(context, entry, null)) "moved" else null
                        }
                    }
                }
            }
            if (action == VaultAction.VIEW) {
                if (result == null) {
                    viewError = "Wrong encryption key or corrupted file"
                } else {
                    viewPath = result
                }
            } else {
                viewingEntry = null
                viewPath = null
                viewError = null
                refreshEntries()
                Toast.makeText(
                    context,
                    when (result) {
                        "encrypted" -> "Encrypted — the encryption key is required to decrypt"
                        "decrypted" -> "Decrypted — visible without a key"
                        "moved" -> "Moved back to its original folder"
                        else -> "Operation failed — wrong encryption key?"
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** Ask for the encryption key, then decrypt [targets] (single or batch). */
    val requestDecrypt: (List<VaultEntry>) -> Unit = { targets ->
        val encryptedTargets = targets.filter { it.encrypted }
        if (encryptedTargets.isEmpty()) {
            Toast.makeText(context, "Nothing to decrypt", Toast.LENGTH_SHORT).show()
        } else {
            pendingDecryptIds = encryptedTargets.map { it.id }.toSet()
            decryptKeyInput = ""
            dialogError = null
            showDecryptKeyDialog = true
        }
    }

    /** Open the set/change dialog for the storage encryption key. */
    val openEncryptionKeyDialog: () -> Unit = {
        encKeyCurrent = ""
        encKeyNew = ""
        encKeyConfirm = ""
        dialogError = null
        showEncryptionKeyDialog = true
    }

    /** Move unlocked entries out to [destRelPath] (null = each entry's original folder). */
    val performMoveOut: (List<VaultEntry>, String?) -> Unit = { targets, destRelPath ->
        if (targets.isNotEmpty()) {
            scope.launch {
                var ok = 0
                for (entry in targets) {
                    val moved = withContext(Dispatchers.IO) {
                        VaultStorage.moveOut(context, entry, null, destRelPath)
                    }
                    if (moved) ok++
                }
                if (targets.any { it.id == viewingEntry?.id }) closeViewer()
                refreshEntries()
                vaultMultiSelect = false
                vaultSelection = emptySet()
                val where = if (!destRelPath.isNullOrBlank()) {
                    destRelPath.trim('/')
                } else {
                    val destinations = targets
                        .map { VaultStorage.defaultMoveOutRelativePath(it).trim('/') }
                        .distinct()
                    if (destinations.size == 1) destinations.first()
                    else "their restore folders"
                }
                val fallbackNotice = if (destRelPath == null &&
                    targets.any { it.restorePathDiffersFromOriginal() }
                ) {
                    " (original folder is not a standard media folder)"
                } else {
                    ""
                }
                Toast.makeText(
                    context,
                    if (ok == targets.size) {
                        "Moved $ok file(s) to $where$fallbackNotice"
                    } else {
                        "Moved $ok of ${targets.size} file(s) to $where$fallbackNotice"
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** Reorganize entries into another folder inside the vault. */
    val startMoveFolder: (List<VaultEntry>) -> Unit = { targets ->
        if (targets.isEmpty()) {
            Toast.makeText(context, "Nothing selected", Toast.LENGTH_SHORT).show()
        } else {
            moveFolderTargets = targets
            showMoveFolderDialog = true
        }
    }

    /** Ask where to move entries out; encrypted entries must be decrypted first. */
    val startMoveOut: (List<VaultEntry>) -> Unit = { targets ->
        val movable = targets.filterNot { it.encrypted }
        val locked = targets.size - movable.size
        if (movable.isEmpty()) {
            Toast.makeText(
                context,
                "Decrypt this file before moving it out",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            if (locked > 0) {
                Toast.makeText(
                    context,
                    "$locked encrypted file(s) must be decrypted first",
                    Toast.LENGTH_SHORT
                ).show()
            }
            moveOutTargets = movable
            showMoveOutDialog = true
        }
    }

    /** Run [action] for [entry], requesting the vault password when needed. */
    val requirePasswordOrRun: (VaultAction, VaultEntry) -> Unit = { action, entry ->
        if (action == VaultAction.ENCRYPT && !VaultStorage.hasPassword(context)) {
            // First encryption — the user picks the vault password now
            pendingAction = VaultAction.ENCRYPT to entry
            newPassword = ""
            newPasswordConfirm = ""
            dialogError = null
            showCreatePasswordDialog = true
        } else if (!authed) {
            pendingAction = action to entry
            enteredPassword = ""
            dialogError = null
            showPasswordDialog = true
        } else if (action == VaultAction.DECRYPT) {
            // Decrypting always asks the user to type the encryption key.
            requestDecrypt(listOf(entry))
        } else if (action == VaultAction.MOVE_OUT) {
            startMoveOut(listOf(entry))
        } else if (action == VaultAction.ENCRYPT && !VaultStorage.hasEncryptionKey(context)) {
            // The media encryption key must exist before anything is encrypted.
            pendingAction = VaultAction.ENCRYPT to entry
            openEncryptionKeyDialog()
        } else {
            runVaultAction(action, entry, password)
        }
    }

    /**
     * Run a batch encrypt/decrypt/move-out over the current vault selection.
     * Encrypt uses the saved key; decrypt asks for the key (typed) so a wrong
     * entry never touches the files.
     */
    val runVaultBatch: (VaultAction) -> Unit = { action ->
        val selected = entries.filter { it.id in vaultSelection }
        when {
            selected.isEmpty() -> Unit
            action == VaultAction.DECRYPT -> requestDecrypt(selected)
            action == VaultAction.MOVE_OUT -> startMoveOut(selected)
            action == VaultAction.ENCRYPT && !VaultStorage.hasEncryptionKey(context) -> {
                Toast.makeText(
                    context,
                    "Set an encryption key first",
                    Toast.LENGTH_SHORT
                ).show()
                openEncryptionKeyDialog()
            }
            else -> {
                scope.launch {
                    var ok = 0
                    for (entry in selected) {
                        val result = when (action) {
                            VaultAction.ENCRYPT -> if (!entry.encrypted) {
                                VaultStorage.encryptEntryWithSavedKey(context, entry)
                            } else true
                            VaultAction.MOVE_OUT -> if (entry.encrypted) {
                                // Must be decrypted first — encrypted bytes
                                // never leave the vault.
                                false
                            } else {
                                VaultStorage.moveOut(context, entry, null)
                            }
                            VaultAction.DECRYPT -> true
                            VaultAction.VIEW -> false
                        }
                        if (result) ok++
                    }
                    refreshEntries()
                    vaultMultiSelect = false
                    vaultSelection = emptySet()
                    Toast.makeText(
                        context,
                        "$ok of ${selected.size} updated",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    /** Permanently remove the vault selection (vault-local — no recycle bin). */
    val runVaultBatchDelete: () -> Unit = {
        val selected = entries.filter { it.id in vaultSelection }
        if (selected.isNotEmpty()) {
            scope.launch {
                var ok = 0
                for (entry in selected) {
                    try {
                        VaultStorage.deleteEntry(context, entry)
                        ok++
                    } catch (e: Exception) {
                    }
                }
                refreshEntries()
                vaultMultiSelect = false
                vaultSelection = emptySet()
                Toast.makeText(context, "Removed $ok from the vault", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(currentFolder ?: "Photo Vault") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentFolder != null) {
                            currentFolder = null
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (authed) {
                        // Import entry (formerly a toolbar row above the grid).
                        IconButton(
                            onClick = {
                                showImportPicker = true
                                importSelection = emptySet()
                                importFolderFilter = null
                            },
                            enabled = !importing
                        ) {
                            Icon(
                                Icons.Default.AddPhotoAlternate,
                                contentDescription = "Move from Gallery"
                            )
                        }
                        IconButton(onClick = { openEncryptionKeyDialog() }) {
                            Icon(
                                Icons.Default.VpnKey,
                                contentDescription = "Storage encryption key"
                            )
                        }
                        IconButton(onClick = {
                            oldVaultPassword = ""
                            newVaultPassword = ""
                            newVaultPasswordConfirm = ""
                            dialogError = null
                            showChangePasswordDialog = true
                        }) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Change vault password"
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (!authed) {
                // Lock screen — the vault itself is password-protected
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Photo Vault is locked",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Enter your vault password to see the images",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = promptForAuth) {
                        Text("Unlock vault")
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    val encryptedCount = entries.count { it.encrypted }

                    Text(
                        text = if (currentFolder == null) {
                            "${entries.size} in vault · $encryptedCount encrypted"
                        } else {
                            "${currentFolder ?: ""} · ${
                                entries.count { it.folder == currentFolder }
                            } images"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )

                    if (entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "No images in the vault yet",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Move images from your gallery into this " +
                                        "password-protected private area. The gallery " +
                                        "originals go to the recycle bin.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 32.dp)
                                )
                            }
                        }
                    } else if (currentFolder == null) {
                        // Vault folder list — mirrors the gallery's folder structure
                        val grouped = remember(entries) {
                            entries.groupBy { it.folder.ifBlank { "Uncategorised" } }
                        }
                        val folderNames = remember(grouped) { grouped.keys.sorted() }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(Color.White)
                        ) {
                            gridItems(folderNames, key = { it }) { folderName ->
                                FolderCell(
                                    folderName = folderName,
                                    previewEntry = grouped[folderName]
                                        ?.firstOrNull { !it.encrypted },
                                    count = grouped[folderName]?.size ?: 0,
                                    onTap = { currentFolder = folderName }
                                )
                            }
                        }
                    } else {
                        // Entries inside one folder
                        val folderEntries = remember(entries, currentFolder) {
                            entries.filter { it.folder.ifBlank { "Uncategorised" } == currentFolder }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(Color.White)
                        ) {
                            gridItems(folderEntries, key = { it.id }) { entry ->
                                val isSelected = entry.id in vaultSelection
                                VaultCell(
                                    entry = entry,
                                    previewPath = if (entry.encrypted) null
                                    else VaultStorage.entryFile(context, entry).absolutePath,
                                    selected = vaultMultiSelect && isSelected,
                                    multiSelect = vaultMultiSelect,
                                    onTap = {
                                        if (vaultMultiSelect) {
                                            vaultSelection = if (isSelected)
                                                vaultSelection - entry.id
                                            else
                                                vaultSelection + entry.id
                                        } else {
                                            openViewer(entry)
                                        }
                                    },
                                    onLongClick = {
                                        if (!vaultMultiSelect) {
                                            vaultMultiSelect = true
                                            vaultSelection = setOf(entry.id)
                                        }
                                    }
                                )
                            }
                        }
                        // Batch-select action bar (encrypt / decrypt / move out / delete)
                        if (vaultMultiSelect) {
                            VaultBatchBar(
                                selectedCount = vaultSelection.size,
                                allSelected = folderEntries.isNotEmpty() &&
                                    vaultSelection.containsAll(folderEntries.map { it.id }),
                                onCancel = {
                                    vaultMultiSelect = false
                                    vaultSelection = emptySet()
                                },
                                onSelectAll = {
                                    val all = folderEntries.map { it.id }.toSet()
                                    vaultSelection = if (all.isNotEmpty() && vaultSelection.containsAll(all))
                                        emptySet() else all
                                },
                                onEncrypt = { runVaultBatch(VaultAction.ENCRYPT) },
                                onDecrypt = { runVaultBatch(VaultAction.DECRYPT) },
                                onMoveFolder = { startMoveFolder(folderEntries.filter { it.id in vaultSelection }) },
                                onMoveOut = { runVaultBatch(VaultAction.MOVE_OUT) },
                                onDelete = { runVaultBatchDelete() }
                            )
                        }
                    }
                }
            }
        }
    }

    // ===================== Import picker dialog (full-screen, folder filter) =====================
    if (showImportPicker) {
        // Merged gallery list: images + videos (videos get a ▶ badge; both go
        // through the same copy-as-is import path).
        val pickerMedia = remember(galleryImages, galleryVideos) {
            galleryImages.map {
                GalleryMedia(it.uri, it.displayName, it.folderName, false)
            } + galleryVideos
        }
        // Distinct gallery folders for the filter row ("All folders" + each folder)
        val folders = remember(pickerMedia) {
            pickerMedia.map { it.folderName }
                .filter { !it.isNullOrBlank() }
                .distinct()
                .sorted()
        }
        val filteredMedia = remember(pickerMedia, importFolderFilter) {
            if (importFolderFilter == null) pickerMedia
            else pickerMedia.filter { it.folderName == importFolderFilter }
        }
        Dialog(
            onDismissRequest = { showImportPicker = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                // Draw edge-to-edge so the content receives real window insets —
                // only then can the bottom action row be padded above the system
                // navigation bar. Without this, some ROMs clip the "Move" button
                // behind the gesture bar.
                decorFitsSystemWindows = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .imePadding()
                        .padding(8.dp)
                ) {
                    // Header
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Move to Photo Vault",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showImportPicker = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                    Text(
                        text = "Moved as-is into the password-protected vault (app-private " +
                            "storage, hidden from other gallery apps). The gallery originals " +
                            "go to the recycle bin. Encrypt later from the viewer if you want " +
                            "extra protection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    // Folder filter chips
                    if (folders.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = importFolderFilter == null,
                                    onClick = { importFolderFilter = null },
                                    label = { Text("All folders") }
                                )
                            }
                            items(folders) { folder ->
                                FilterChip(
                                    selected = importFolderFilter == folder,
                                    onClick = { importFolderFilter = folder },
                                    label = { Text(folder) }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    // Grid fills the remaining screen height
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color.Black)
                    ) {
                        gridItems(filteredMedia, key = { it.uri }) { media ->
                            val selected = media.uri in importSelection
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable {
                                        importSelection = if (selected)
                                            importSelection - media.uri
                                        else
                                            importSelection + media.uri
                                    }
                            ) {
                                if (media.isVideo) {
                                    // Videos can't be thumbnail-decoded by Coil —
                                    // dark tile with a play badge instead.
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
                                } else {
                                    ImageThumbnail(
                                        imageUri = media.uri,
                                        modifier = Modifier.fillMaxSize(),
                                        backgroundColor = Color.Black
                                    )
                                }
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .border(3.dp, Color.Green)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(0x40000000)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("✓", color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    // Footer: selection count + actions. The fixed bottom padding is
                    // deliberately as large as the taller navigation bar (3-button
                    // style ~48dp): some ROMs never deliver window insets into the
                    // dialog, so systemBarsPadding() alone leaves the Move button
                    // clipped behind the navigation bar.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .padding(bottom = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${importSelection.size} selected",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showImportPicker = false }) {
                            Text("Cancel")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                importing = true
                                scope.launch {
                                    var ok = 0
                                    var fail = 0
                                    val movedUris = mutableListOf<String>()
                                    for (media in pickerMedia) {
                                        if (media.uri !in importSelection) continue
                                        val name = media.displayName.ifBlank {
                                            VaultStorage.galleryDisplayName(context, media.uri)
                                        }
                                        val result = withContext(Dispatchers.IO) {
                                            VaultStorage.importFromGallery(
                                                context = context,
                                                uri = media.uri,
                                                displayName = name,
                                                isVideo = media.isVideo
                                            )
                                        }
                                        if (result) {
                                            ok++
                                            movedUris.add(media.uri)
                                        } else {
                                            fail++
                                        }
                                    }
                                    importing = false
                                    showImportPicker = false
                                    refreshEntries()
                                    Toast.makeText(
                                        context,
                                        if (fail == 0) "Moved $ok item(s) to the vault"
                                        else "Moved $ok, $fail failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    // Originals leave the gallery — the vault copy is already verified
                                    removeOriginals(movedUris)
                                }
                            },
                            enabled = importSelection.isNotEmpty() && !importing
                        ) {
                            Text(if (importing) "Moving…" else "Move")
                        }
                    }
                }
            }
        }
    }

    // Motion-photo detection: when a view path resolves, look for an embedded
    // MP4 (GIFs/animated WebP play directly through Coil, so no extraction;
    // standalone videos are played directly and never scanned).
    LaunchedEffect(viewPath) {
        motionVideoPath = null
        showMotionVideo = false
        if (viewingEntry?.isVideo == true) return@LaunchedEffect
        val path = viewPath
        if (path != null) {
            motionVideoPath = withContext(Dispatchers.IO) {
                MotionPhotoExtractor.extractToCache(
                    context, Uri.fromFile(File(path)).toString()
                )?.absolutePath
            }
        }
    }

    // ===================== Full-screen viewer (pinch-zoom, swipe-up actions) =====================
    viewingEntry?.let { entry ->
        Dialog(
            onDismissRequest = { closeViewer() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.Black
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                ) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { closeViewer() }) {
                            Icon(
                                Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                        Text(
                            text = entry.displayName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (entry.encrypted) {
                            Text(
                                text = "🔒",
                                color = Color.White,
                                modifier = Modifier.padding(end = 16.dp)
                            )
                        }
                    }

                    // Image area: pinch to zoom, drag to pan while zoomed; at
                    // normal zoom a swipe up reveals the action panel below.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clipToBounds()
                            .onSizeChanged {
                                viewerSize = Size(it.width.toFloat(), it.height.toFloat())
                            }
                            .graphicsLayer {
                                scaleX = viewerScale
                                scaleY = viewerScale
                                translationX = viewerOffset.x
                                translationY = viewerOffset.y
                            }
                            .mediaZoomGestures(
                                gestureKey = viewingEntry?.id,
                                scale = { viewerScale },
                                onScaleChange = { viewerScale = it },
                                offset = { viewerOffset },
                                onOffsetChange = { viewerOffset = it },
                                clampOffset = { candidate, s ->
                                    clampViewerOffset(candidate, s, viewerSize)
                                }
                            )
                            .pointerInput(viewingEntry?.id) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    var multiTouch = false
                                    var childConsumed = false
                                    var verticalAccum = 0f
                                    var horizontalAccum = 0f
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressedCount = event.changes.count { it.pressed }
                                        if (pressedCount >= 2) multiTouch = true
                                        if (multiTouch || viewerScale > 1f) {
                                            hintActive = false
                                            continue
                                        }
                                        val single = event.changes.firstOrNull { it.pressed }
                                            ?: continue
                                        // A child (video center seek swipe) already claimed it.
                                        if (single.isConsumed) {
                                            childConsumed = true
                                            continue
                                        }
                                        if (single.positionChanged()) {
                                            verticalAccum += single.positionChange().y
                                            horizontalAccum += single.positionChange().x
                                            // Directional hint only: the photo
                                            // stays put while the finger moves.
                                            hintArrow =
                                                if (kotlin.math.abs(horizontalAccum) >
                                                    kotlin.math.abs(verticalAccum)
                                                ) {
                                                    if (horizontalAccum < 0f) -1 else 1
                                                } else {
                                                    if (verticalAccum < 0f) 2 else 3
                                                }
                                            hintActive = true
                                            single.consume()
                                        }
                                    } while (event.changes.any { it.pressed })
                                    // Gesture ended at scale 1 — record the outcome only;
                                    // the effect above animates/navigates.
                                    if (!multiTouch && !childConsumed && viewerScale <= 1f) {
                                        if (!swipeLocked) {
                                            val list = entries.filter {
                                                it.folder.ifBlank { "Uncategorised" } == currentFolder
                                            }
                                            val idx = viewingEntry?.let { current ->
                                                list.indexOfFirst { it.id == current.id }
                                            } ?: -1
                                            val hasNext = idx >= 0 && idx < list.size - 1
                                            val hasPrev = idx > 0
                                            val currentId = viewingEntry?.id
                                            if (currentId != null) {
                                                swipeLocked = true
                                                pendingSwipe = when {
                                                    verticalAccum < -swipeThreshold -> 4
                                                    verticalAccum > swipeThreshold -> 3
                                                    horizontalAccum < -swipeThreshold ->
                                                        if (hasNext) 1 else 5
                                                    horizontalAccum > swipeThreshold ->
                                                        if (hasPrev) 2 else 5
                                                    else -> 5
                                                }
                                            }
                                        } else {
                                            hintActive = false
                                        }
                                    } else {
                                        hintActive = false
                                    }
                                }
                            }
                            .pointerInput(viewingEntry?.id) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (viewerScale > 1f) {
                                            viewerScale = 1f
                                            viewerOffset = Offset.Zero
                                        } else {
                                            viewerScale = 3f
                                            viewerOffset = Offset.Zero
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val currentPath = viewPath
                        if (currentPath != null) {
                            if (entry.isVideo) {
                                // Videos play directly (file path from the vault
                                // storage, or the decrypted cache copy).
                                VideoPlayer(data = currentPath, showCloseButton = false)
                            } else {
                                // GIF / animated WebP play directly through Coil;
                                // motion photos get a ▶ chip over the still frame.
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(currentPath)
                                        // Full-resolution decode so deep zoom
                                        // stays sharp instead of upscaling a
                                        // screen-sized bitmap.
                                        .size(coil3.size.Size.ORIGINAL)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = entry.displayName,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = viewerEnterFade
                                            // Zoom transition: the picture grows
                                            // into place on open and shrinks
                                            // away again on close.
                                            val z = 0.86f + 0.14f * viewerZoom
                                            scaleX = z
                                            scaleY = z
                                        },
                                    contentScale = ContentScale.Fit
                                )
                                if (!showMotionVideo && motionVideoPath != null) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 8.dp)
                                            .background(
                                                Color(0x99000000),
                                                MaterialTheme.shapes.small
                                            )
                                            .clickable { showMotionVideo = true }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text("▶ Motion photo", color = Color.White)
                                    }
                                }
                                if (showMotionVideo && motionVideoPath != null) {
                                    MotionPhotoPlayer(
                                        videoPath = motionVideoPath!!,
                                        onClose = { showMotionVideo = false }
                                    )
                                }
                            }
                            // The photo itself never moves — a soft arrow fades in toward the
                            // swipe direction, matching the folder viewer.
                            val hintAlpha by animateFloatAsState(
                                targetValue = if (hintActive) 1f else 0f,
                                animationSpec = tween(durationMillis = 140),
                                label = "vaultSwipeHintAlpha"
                            )
                            if (hintAlpha > 0.01f) {
                                Box(
                                    modifier = Modifier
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
                            if (!showVaultActions) {
                                Text(
                                    text = "Swipe: up actions · down close · left/right browse",
                                    color = Color.White.copy(alpha = 0.75f),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 8.dp)
                                )
                            }
                        } else if (viewError != null) {
                            Text(
                                text = viewError!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }

                    // Swipe-up actions panel: encrypt / decrypt / move out / delete
                    AnimatedVisibility(
                        visible = showVaultActions,
                        enter = slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = tween(220)
                        ) + fadeIn(tween(160)),
                        exit = slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = tween(180)
                        ) + fadeOut(tween(140))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xE6202020))
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .width(36.dp)
                                    .height(4.dp)
                                    .background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!entry.encrypted) {
                                    TextButton(onClick = {
                                        requirePasswordOrRun(VaultAction.ENCRYPT, entry)
                                    }) {
                                        Text("Encrypt", color = Color.White)
                                    }
                                } else {
                                    TextButton(onClick = {
                                        requirePasswordOrRun(VaultAction.DECRYPT, entry)
                                    }) {
                                        Text("Decrypt", color = Color.White)
                                    }
                                }
                                TextButton(onClick = {
                                    startMoveFolder(listOf(entry))
                                }) {
                                    Text("Move folder", color = Color.White)
                                }
                                TextButton(onClick = {
                                    requirePasswordOrRun(VaultAction.MOVE_OUT, entry)
                                }) {
                                    Text("Move out", color = Color.White)
                                }
                                if (!entry.isVideo && viewPath != null) {
                                    TextButton(onClick = {
                                        viewPath?.let { path ->
                                            showVaultActions = false
                                            scanQrSources(listOf(entry.displayName to path))
                                        }
                                    }) {
                                        Text("Read QR", color = Color.White)
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { showVaultActions = false }) {
                                    Text("Hide", color = Color.White.copy(alpha = 0.7f))
                                }
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Original path",
                                    color = Color.White.copy(alpha = 0.6f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = entry.originalPathForDisplay(),
                                    color = Color.White.copy(alpha = 0.9f),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (entry.movedInVault()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "↪ Moved in vault to \"${entry.folder}\" — move out still restores the original path above.",
                                        color = Color(0xFFFFD54F),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (entry.restorePathDiffersFromOriginal()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Move out will place it in ${entry.restoreFolderPath()} (the original folder is not a standard media folder).",
                                        color = Color(0xFFFFD54F),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = {
                                    VaultStorage.deleteEntry(context, entry)
                                    refreshEntries()
                                    closeViewer()
                                    Toast.makeText(
                                        context,
                                        "Removed from vault",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (entry.encrypted) {
                                Text(
                                    text = "🔒 Encrypted — encryption key required to decrypt",
                                    color = Color.White.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ===================== QR code results =====================
    qrResults?.let { results ->
        QrCodeResultDialog(
            results = results,
            onDismiss = { qrResults = null }
        )
    }
    if (qrEmpty) {
        QrCodeEmptyDialog(onDismiss = { qrEmpty = false })
    }

    // ===================== Vault password prompt (existing password) =====================
    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                pendingAction = null
            },
            title = { Text("Enter vault password") },
            text = {
                Column {
                    Text(
                        text = "This action is protected by the vault password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = enteredPassword,
                        onValueChange = {
                            enteredPassword = it
                            dialogError = null
                        },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val (action, entry) = pendingAction ?: return@TextButton
                    if (VaultStorage.verifyPassword(context, enteredPassword)) {
                        password = enteredPassword
                        authed = true
                        showPasswordDialog = false
                        pendingAction = null
                        runVaultAction(action, entry, enteredPassword)
                    } else {
                        dialogError = "Wrong password"
                    }
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPasswordDialog = false
                    pendingAction = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ===================== Create vault password (first Encrypt) =====================
    if (showCreatePasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreatePasswordDialog = false
                pendingAction = null
            },
            title = { Text("Set a vault password") },
            text = {
                Column {
                    Text(
                        text = "Encrypted entries are unreadable without this password. " +
                            "If you forget it, the encrypted images cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = {
                            newPassword = it
                            dialogError = null
                        },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newPasswordConfirm,
                        onValueChange = {
                            newPasswordConfirm = it
                            dialogError = null
                        },
                        label = { Text("Confirm password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        newPassword.length < 4 -> {
                            dialogError = "Password must be at least 4 characters"
                        }
                        newPassword != newPasswordConfirm -> {
                            dialogError = "Passwords do not match"
                        }
                        else -> {
                            VaultStorage.setPassword(context, newPassword)
                            password = newPassword
                            authed = true
                            showCreatePasswordDialog = false
                            dialogError = null
                            val pending = pendingAction
                            pendingAction = null
                            if (pending != null) {
                                if (pending.first == VaultAction.ENCRYPT &&
                                    !VaultStorage.hasEncryptionKey(context)
                                ) {
                                    // The second secret has not been created
                                    // yet — ask for it before encrypting.
                                    pendingAction = pending
                                    openEncryptionKeyDialog()
                                } else {
                                    runVaultAction(pending.first, pending.second, newPassword)
                                }
                            } else {
                                refreshEntries()
                            }
                        }
                    }
                }) {
                    Text("Set Password")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreatePasswordDialog = false
                    pendingAction = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ===================== Vault unlock gate (existing password) =====================
    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = { onBack() },
            title = { Text("Enter vault password") },
            text = {
                Column {
                    Text(
                        text = "Photo Vault is password-protected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = enteredPassword,
                        onValueChange = {
                            enteredPassword = it
                            dialogError = null
                        },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (VaultStorage.verifyPassword(context, enteredPassword)) {
                        password = enteredPassword
                        authed = true
                        showUnlockDialog = false
                        dialogError = null
                        refreshEntries()
                    } else {
                        dialogError = "Wrong password"
                    }
                }) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = { onBack() }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ===================== Change vault password =====================
    if (showChangePasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showChangePasswordDialog = false
                dialogError = null
            },
            title = { Text("Change vault password") },
            text = {
                Column {
                    Text(
                        text = "Encrypted entries are re-encrypted with the new " +
                            "password automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = oldVaultPassword,
                        onValueChange = {
                            oldVaultPassword = it
                            dialogError = null
                        },
                        label = { Text("Current password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newVaultPassword,
                        onValueChange = {
                            newVaultPassword = it
                            dialogError = null
                        },
                        label = { Text("New password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newVaultPasswordConfirm,
                        onValueChange = {
                            newVaultPasswordConfirm = it
                            dialogError = null
                        },
                        label = { Text("Confirm new password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        oldVaultPassword.isBlank() -> {
                            dialogError = "Enter your current password"
                        }
                        newVaultPassword.length < 4 -> {
                            dialogError = "Password must be at least 4 characters"
                        }
                        newVaultPassword != newVaultPasswordConfirm -> {
                            dialogError = "Passwords do not match"
                        }
                        else -> {
                            val oldPwd = oldVaultPassword
                            val newPwd = newVaultPassword
                            showChangePasswordDialog = false
                            dialogError = null
                            scope.launch {
                                val reEncrypted = withContext(Dispatchers.IO) {
                                    VaultStorage.changePassword(context, oldPwd, newPwd)
                                }
                                when {
                                    reEncrypted == -1 -> {
                                        dialogError = "Wrong current password"
                                        showChangePasswordDialog = true
                                    }
                                    reEncrypted == -2 -> {
                                        dialogError = "Some encrypted entries could not be " +
                                            "re-encrypted — password unchanged"
                                        showChangePasswordDialog = true
                                    }
                                    else -> {
                                        password = newPwd
                                        Toast.makeText(
                                            context,
                                            if (reEncrypted == 0) {
                                                "Password changed — no encrypted entries"
                                            } else {
                                                "Password changed — $reEncrypted entry(ies) re-encrypted"
                                            },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        }
                    }
                }) {
                    Text("Change")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showChangePasswordDialog = false
                    dialogError = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ===================== Storage encryption key (set / change) =====================
    // Only reachable while the vault is unlocked. The key itself is never
    // displayed — after saving, the user can only replace it.
    if (showEncryptionKeyDialog) {
        val hasKey = VaultStorage.hasEncryptionKey(context)
        AlertDialog(
            onDismissRequest = {
                showEncryptionKeyDialog = false
                dialogError = null
                if (pendingAction?.first == VaultAction.ENCRYPT) pendingAction = null
            },
            title = { Text(if (hasKey) "Change encryption key" else "Set encryption key") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "This is a SECOND password, separate from the vault password. " +
                            "Media is encrypted with it automatically; decrypting requires " +
                            "typing it. It is stored encrypted and cannot be viewed again — " +
                            "remember it or write it down. Without it, encrypted files stay locked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    if (hasKey) {
                        OutlinedTextField(
                            value = encKeyCurrent,
                            onValueChange = {
                                encKeyCurrent = it
                                dialogError = null
                            },
                            label = { Text("Current encryption key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedTextField(
                        value = encKeyNew,
                        onValueChange = {
                            encKeyNew = it
                            dialogError = null
                        },
                        label = {
                            Text(if (hasKey) "New encryption key" else "Encryption key")
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = encKeyConfirm,
                        onValueChange = {
                            encKeyConfirm = it
                            dialogError = null
                        },
                        label = { Text("Confirm encryption key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        hasKey && encKeyCurrent.isBlank() -> {
                            dialogError = "Enter the current encryption key"
                        }
                        encKeyNew.length < 4 -> {
                            dialogError = "Key must be at least 4 characters"
                        }
                        encKeyNew != encKeyConfirm -> {
                            dialogError = "Keys do not match"
                        }
                        else -> {
                            val newKey = encKeyNew
                            if (hasKey) {
                                val currentKey = encKeyCurrent
                                scope.launch {
                                    val count = withContext(Dispatchers.IO) {
                                        VaultStorage.changeEncryptionKey(
                                            context, currentKey, newKey
                                        )
                                    }
                                    when (count) {
                                        -1 -> dialogError = "Wrong current encryption key"
                                        -2 -> dialogError = "Some encrypted files could not be " +
                                            "re-encrypted — key unchanged"
                                        else -> {
                                            showEncryptionKeyDialog = false
                                            dialogError = null
                                            Toast.makeText(
                                                context,
                                                if (count == 0) "Encryption key changed"
                                                else "Encryption key changed — $count file(s) re-encrypted",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            val pending = pendingAction
                                            pendingAction = null
                                            if (pending != null &&
                                                pending.first == VaultAction.ENCRYPT
                                            ) {
                                                runVaultAction(
                                                    pending.first, pending.second, newKey
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                VaultStorage.setEncryptionKey(context, newKey)
                                showEncryptionKeyDialog = false
                                dialogError = null
                                Toast.makeText(
                                    context,
                                    "Encryption key saved — it cannot be viewed again",
                                    Toast.LENGTH_LONG
                                ).show()
                                val pending = pendingAction
                                pendingAction = null
                                if (pending != null && pending.first == VaultAction.ENCRYPT) {
                                    runVaultAction(pending.first, pending.second, newKey)
                                }
                            }
                        }
                    }
                }) {
                    Text(if (hasKey) "Change" else "Save key")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showEncryptionKeyDialog = false
                    dialogError = null
                    if (pendingAction?.first == VaultAction.ENCRYPT) pendingAction = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ===================== Decrypt: type the encryption key =====================
    if (showDecryptKeyDialog) {
        AlertDialog(
            onDismissRequest = {
                showDecryptKeyDialog = false
                decryptKeyInput = ""
                dialogError = null
                pendingDecryptIds = emptySet()
            },
            title = { Text("Enter encryption key") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Type the storage encryption key to decrypt. A wrong key " +
                            "changes nothing — every file stays encrypted exactly as before.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = decryptKeyInput,
                        onValueChange = {
                            decryptKeyInput = it
                            dialogError = null
                        },
                        label = { Text("Encryption key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (decryptKeyInput.isEmpty()) {
                        dialogError = "Enter the encryption key"
                    } else {
                        val key = decryptKeyInput
                        val ids = pendingDecryptIds
                        // Fail fast on a wrong key: the typed key is hashed and
                        // compared with the saved hash before any file is touched.
                        if (VaultStorage.hasEncryptionKey(context) &&
                            !VaultStorage.verifyEncryptionKey(context, key)
                        ) {
                            dialogError = "Wrong encryption key — nothing was changed"
                        } else {
                            scope.launch {
                                val targets = entries.filter { it.id in ids && it.encrypted }
                                var ok = 0
                                for (entry in targets) {
                                    val done = withContext(Dispatchers.IO) {
                                        // AES material = SHA-256(typed key). The
                                        // vault password is only a legacy fallback
                                        // for entries encrypted by older builds.
                                        VaultStorage.decryptEntryWithTypedKey(
                                            context, entry, key
                                        ) || (password.isNotEmpty() &&
                                            VaultStorage.decryptEntry(context, entry, password))
                                    }
                                    if (done) ok++
                                }
                                refreshEntries()
                                if (ok == 0) {
                                    // Every file reverted to its encrypted state.
                                    dialogError = "Wrong encryption key — nothing was changed"
                                } else {
                                    showDecryptKeyDialog = false
                                    decryptKeyInput = ""
                                    dialogError = null
                                    pendingDecryptIds = emptySet()
                                    vaultMultiSelect = false
                                    vaultSelection = emptySet()
                                    Toast.makeText(
                                        context,
                                        if (ok == targets.size) {
                                            "Decrypted $ok file(s)"
                                        } else {
                                            "Decrypted $ok of ${targets.size} — the rest are unchanged"
                                        },
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                }) {
                    Text("Decrypt")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDecryptKeyDialog = false
                    decryptKeyInput = ""
                    dialogError = null
                    pendingDecryptIds = emptySet()
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ===================== Move within vault destination chooser =====================
    if (showMoveFolderDialog) {
        val vaultFolders = remember(entries) {
            entries.map { it.folder.ifBlank { "Uncategorised" } }.distinct().sorted()
        }
        var newFolderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showMoveFolderDialog = false
                moveFolderTargets = emptyList()
            },
            title = {
                Text(
                    if (moveFolderTargets.size == 1) "Move to vault folder"
                    else "Move ${moveFolderTargets.size} items to vault folder"
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    vaultFolders.forEach { folder ->
                        TextButton(
                            onClick = {
                                val targets = moveFolderTargets
                                showMoveFolderDialog = false
                                moveFolderTargets = emptyList()
                                scope.launch {
                                    val moved = withContext(Dispatchers.IO) {
                                        VaultStorage.moveEntriesToFolder(context, targets, folder)
                                    }
                                    refreshEntries()
                                    vaultMultiSelect = false
                                    vaultSelection = emptySet()
                                    if (currentFolder == folder) currentFolder = null
                                    Toast.makeText(
                                        context,
                                        "Moved $moved/${targets.size} item(s) to \"$folder\"",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(folder, modifier = Modifier.fillMaxWidth()) }
                    }
                    HorizontalDivider()
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("New folder name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            val folder = newFolderName.trim()
                            if (folder.isEmpty()) return@TextButton
                            val targets = moveFolderTargets
                            showMoveFolderDialog = false
                            moveFolderTargets = emptyList()
                            scope.launch {
                                val moved = withContext(Dispatchers.IO) {
                                    VaultStorage.moveEntriesToFolder(context, targets, folder)
                                }
                                refreshEntries()
                                vaultMultiSelect = false
                                vaultSelection = emptySet()
                                currentFolder = folder
                                Toast.makeText(
                                    context,
                                    "Moved $moved/${targets.size} item(s) to \"$folder\"",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = newFolderName.trim().isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create and move") }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMoveFolderDialog = false
                        moveFolderTargets = emptyList()
                    }
                ) { Text("Cancel") }
            }
        )
    }

    // ===================== Move out destination chooser =====================
    if (showMoveOutDialog) {
        // Show the full original path(s) and the exact restore destination in
        // a wrapping info panel above the folder grid — long paths used to be
        // truncated inside the small destination card.
        val targetsSnapshot = moveOutTargets
        CopyMoveDestinationDialog(
            isCopy = false,
            title = if (targetsSnapshot.size == 1) {
                "Move out to folder"
            } else {
                "Move ${targetsSnapshot.size} items out to folder"
            },
            extraCardLabel = if (targetsSnapshot.size == 1) {
                "Restore original folder"
            } else {
                "Restore original folders"
            },
            headerContent = { VaultMoveOutPathInfo(targetsSnapshot) },
            onPickExtra = {
                val targets = moveOutTargets
                showMoveOutDialog = false
                moveOutTargets = emptyList()
                performMoveOut(targets, null)
            },
            onPickFolder = { dir ->
                val root = android.os.Environment.getExternalStorageDirectory()
                val rel = try {
                    val relative = dir.relativeTo(root).invariantSeparatorsPath
                    if (relative.isBlank() || relative.startsWith("..")) {
                        null
                    } else {
                        relative.trim('/') + "/"
                    }
                } catch (e: Exception) {
                    null
                }
                if (rel == null) {
                    Toast.makeText(
                        context,
                        "That folder cannot be used — pick one on internal storage",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val targets = moveOutTargets
                    showMoveOutDialog = false
                    moveOutTargets = emptyList()
                    performMoveOut(targets, rel)
                }
            },
            onDismiss = {
                showMoveOutDialog = false
                moveOutTargets = emptyList()
            }
        )
    }
}

/**
 * Full, readable path information for the Move out destination dialog. Long
 * original paths wrap instead of being ellipsised, and the exact recovery
 * destination (plus any surprise fallback or in-vault folder move) is shown
 * so the user cannot mistake where the file will land.
 */
@Composable
private fun VaultMoveOutPathInfo(targets: List<VaultEntry>) {
    if (targets.isEmpty()) return
    val single = targets.singleOrNull()
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = if (single != null) "Original path" else "Original paths of ${targets.size} items",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            if (single != null) {
                Text(
                    text = single.originalPathForDisplay(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "Pick \"Restore original folders\" to restore each item to its own original path:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                targets.take(2).forEach { entry ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${entry.displayName}\n${entry.originalPathForDisplay()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (targets.size > 2) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "… and ${targets.size - 2} more",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val movedCount = targets.count { it.movedInVault() }
            if (movedCount > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (single != null) {
                        "Moved in vault to \"${single.folder}\" — move out still restores the original path above."
                    } else {
                        "$movedCount item(s) were moved between vault folders; move out still uses their original import paths."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val fallbackCount = targets.count { it.restorePathDiffersFromOriginal() }
            if (fallbackCount > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (single != null) {
                        "Will be placed in ${single.restoreFolderPath()} because the original folder is not a standard media folder."
                    } else {
                        "$fallbackCount item(s) will be placed in ${targets.first { it.restorePathDiffersFromOriginal() }.restoreFolderPath()} because their original folder is not a standard media folder."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (single != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Will restore to ${single.restoreFolderPath()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** One tile in the vault grid. Encrypted entries show a lock instead of a preview. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultCell(
    entry: VaultEntry,
    previewPath: String?,
    selected: Boolean = false,
    multiSelect: Boolean = false,
    onTap: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .combinedClickable(onClick = onTap, onLongClick = onLongClick)
            .background(Color.White)
    ) {
        if (previewPath != null) {
            if (entry.isVideo) {
                // Videos can't be thumbnail-decoded by Coil — play badge tile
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
            } else {
                ImageThumbnail(
                    imageUri = previewPath,
                    modifier = Modifier.fillMaxSize(),
                    backgroundColor = Color.White
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF37474F)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = "Encrypted",
                    tint = Color(0xFFFFD740),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        // Selection overlay when batch-selecting — same look as the folder
        // view: dimmed cell, filled circle with a white tick in the top-right
        // corner, empty circle for the not-yet-selected neighbours.
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x80000000))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(MaterialTheme.colorScheme.primary, shape = CircleShape)
                    .padding(4.dp)
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else if (multiSelect) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                Icon(
                    Icons.Default.RadioButtonUnchecked,
                    contentDescription = "Not selected",
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        // Name badge (with the original path underneath, ellipsised to cell width)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color(0xCC000000), RoundedCornerShape(2.dp))
                .padding(horizontal = 3.dp, vertical = 1.dp)
        ) {
            Column {
                Text(
                    text = entry.displayName,
                    color = Color.White,
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // Show the original path (with a moved-in-vault mark) for context
                val originalPath = entry.compactOriginalPathForDisplay()
                if (originalPath.isNotEmpty() &&
                    entry.originalPathForDisplay() != entry.displayName
                ) {
                    Text(
                        text = if (entry.movedInVault()) "↪ $originalPath" else originalPath,
                        color = if (entry.movedInVault()) Color(0xFFFFD54F) else Color.LightGray,
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** One folder tile in the vault's folder list (mirrors the gallery structure). */
@Composable
private fun FolderCell(
    folderName: String,
    previewEntry: VaultEntry?,
    count: Int,
    onTap: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clickable(onClick = onTap)
            .background(Color.White)
    ) {
        if (previewEntry != null) {
            if (previewEntry.isVideo) {
                // Videos can't be thumbnail-decoded by Coil — play badge tile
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
                        modifier = Modifier.size(28.dp)
                    )
                }
            } else {
                ImageThumbnail(
                    imageUri = VaultStorage.entryFile(LocalContext.current, previewEntry).absolutePath,
                    modifier = Modifier.fillMaxSize(),
                    backgroundColor = Color.White
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF37474F)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = "Encrypted",
                    tint = Color(0xFFFFD740),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        // Folder name badge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(Color(0xCC000000), RoundedCornerShape(2.dp))
                .padding(horizontal = 3.dp, vertical = 1.dp)
        ) {
            Text(
                text = folderName,
                color = Color.White,
                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // Count badge
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .background(Color(0xCC000000), RoundedCornerShape(2.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(
                text = count.toString(),
                color = Color.White,
                fontSize = MaterialTheme.typography.labelSmall.fontSize
            )
        }
    }
}

/**
 * Bottom action bar shown while batch-selecting vault entries. Actions open
 * from a ⋮ menu (same pattern as the album's batch bar) to stay compact.
 */
@Composable
private fun VaultBatchBar(
    selectedCount: Int,
    allSelected: Boolean,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
    onEncrypt: () -> Unit,
    onDecrypt: () -> Unit,
    onMoveFolder: () -> Unit,
    onMoveOut: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                // No navigationBarsPadding(): this bar lives in the Scaffold's
                // content, whose paddingValues already include the system bars.
                // Adding the inset again made the bar twice as tall.
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Actions menu — left side (same one-row layout as the album bar)
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Actions",
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        onClick = { showMenu = false; onSelectAll() },
                        leadingIcon = {
                            Icon(
                                Icons.Default.SelectAll,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = { Text(if (allSelected) "Deselect All" else "Select All") }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        onClick = { showMenu = false; onEncrypt() },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = { Text("Encrypt") }
                    )
                    DropdownMenuItem(
                        onClick = { showMenu = false; onDecrypt() },
                        leadingIcon = {
                            Icon(
                                Icons.Default.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = { Text("Decrypt") }
                    )
                    DropdownMenuItem(
                        onClick = { showMenu = false; onMoveFolder() },
                        leadingIcon = {
                            Icon(
                                Icons.Default.DriveFileMove,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = { Text("Move to vault folder") }
                    )
                    DropdownMenuItem(
                        onClick = { showMenu = false; onMoveOut() },
                        leadingIcon = {
                            Icon(
                                Icons.Default.ExitToApp,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = { Text("Move out") }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        onClick = { showMenu = false; onDelete() },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    )
                }
            }

            // Selected count — centered
            Text(
                text = "$selectedCount selected",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .weight(1f)
                    .wrapContentWidth(Alignment.CenterHorizontally)
            )

            // Cancel — right side
            TextButton(onClick = onCancel, modifier = Modifier.height(34.dp)) {
                Text("Cancel")
            }
        }
    }
}

// ===================== Vault domain model =====================

/** What the user is trying to do when the vault password is requested. */
private enum class VaultAction { VIEW, ENCRYPT, DECRYPT, MOVE_OUT }

/** Lightweight entry description built from the on-disk metadata. */
data class VaultEntry(
    val id: String,
    val displayName: String,
    val folder: String,
    val relPath: String,
    val originalPath: String? = null,
    val importedFolder: String? = null,
    val encrypted: Boolean,
    val hidden: Boolean,
    val dateAdded: Long,
    val isVideo: Boolean = false
)

/** Display path saved at import time, with legacy metadata fallbacks. */
fun VaultEntry.originalPathForDisplay(): String {
    originalPath?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val relative = relPath.trim().trim('/')
    if (relative.isNotEmpty()) {
        return if (displayName.isBlank()) relative else "$relative/$displayName"
    }
    val galleryFolder = folder.trim().trim('/')
    if (galleryFolder.isNotEmpty()) {
        return if (displayName.isBlank()) galleryFolder else "$galleryFolder/$displayName"
    }
    return displayName.ifBlank { "Original location unavailable" }
}

/** Shortened path for compact grid cells (keeps the part after the storage root). */
fun VaultEntry.compactOriginalPathForDisplay(): String {
    val full = originalPathForDisplay()
    val root = android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
    return if (full.startsWith(root)) full.removePrefix(root) else full
}

/** Folder name the item was imported from — survives in-vault folder moves. */
fun VaultEntry.importedFolderName(): String? {
    importedFolder?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val path = originalPath?.trim()?.takeIf { it.isNotEmpty() }
    if (path != null) {
        val parent = path.trimEnd('/').substringBeforeLast('/', "")
            .substringAfterLast('/')
        if (parent.isNotBlank()) return parent
    }
    val relative = relPath.trim().trim('/')
    if (relative.isNotEmpty()) {
        val parent = relative.substringBeforeLast('/', "")
            .substringAfterLast('/')
        if (parent.isNotBlank()) return parent
    }
    return folder.trim().takeIf { it.isNotEmpty() }
}

/** True when "Move folder" changed this item's vault folder after import. */
fun VaultEntry.movedInVault(): Boolean {
    val imported = importedFolderName() ?: return false
    return folder.isNotBlank() && !folder.equals(imported, ignoreCase = true)
}

/** Original parent folder relative to the primary storage root. */
fun VaultEntry.originalRelativeFolder(): String {
    val parent = originalPathForDisplay().trimEnd('/').substringBeforeLast('/', "")
    return parent
        .removePrefix("/storage/emulated/0/")
        .removePrefix("/storage/emulated/0")
        .trim('/')
}

/** Folder the entry will actually be restored to on default Move out. */
fun VaultEntry.restoreRelativeFolder(): String =
    VaultStorage.defaultMoveOutRelativePath(this).trim('/')

/** True when default Move out cannot use the original folder (uses PYQAlbum). */
fun VaultEntry.restorePathDiffersFromOriginal(): Boolean {
    val original = originalRelativeFolder()
    val destination = restoreRelativeFolder()
    return original.isNotEmpty() && !original.equals(destination, ignoreCase = true)
}

/** Absolute display path of the folder used by default Move out. */
fun VaultEntry.restoreFolderPath(): String =
    android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') +
        "/" + restoreRelativeFolder()

/** First original path plus the number of other targets, for batch messages. */
fun originalPathSummary(entries: List<VaultEntry>): String {
    if (entries.isEmpty()) return "Original location unavailable"
    val first = entries.first().originalPathForDisplay()
    return if (entries.size == 1) first else "$first (${entries.size - 1} more)"
}

/**
 * Per-entry metadata persisted as <id>.meta next to the data file.
 * [folder] is the source gallery folder name (BUCKET_DISPLAY_NAME) shown in
 * the vault's folder list; [relPath] is the source MediaStore RELATIVE_PATH
 * used to restore the entry to its original folder on move-out.
 * [originalPath] is the complete source path captured at import time for
 * display. It is nullable so metadata written by older builds remains valid.
 */
data class VaultMeta(
    val name: String = "",
    val folder: String = "",
    val relPath: String = "",
    val originalPath: String? = null,
    /** Folder recorded at import time; [folder] may change via Move folder. */
    val importedFolder: String? = null,
    val encrypted: Boolean = false,
    val hidden: Boolean = false,
    val dateAdded: Long = 0L,
    val isVideo: Boolean = false
)

/** A gallery item (image or video) shown in the vault import picker. */
private data class GalleryMedia(
    val uri: String,
    val displayName: String,
    val folderName: String,
    val isVideo: Boolean
)

/** Non-trashed gallery videos for the vault import picker (newest first). */
private fun loadGalleryVideos(context: Context): List<GalleryMedia> {
    return try {
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "${MediaStore.MediaColumns.IS_TRASHED} = 0"
        } else {
            null
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        val videos = mutableListOf<GalleryMedia>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val folderCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                videos.add(
                    GalleryMedia(
                        uri = Uri.withAppendedPath(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id.toString()
                        ).toString(),
                        displayName = c.getString(nameCol) ?: "video_$id",
                        folderName = c.getString(folderCol) ?: "Unknown",
                        isVideo = true
                    )
                )
            }
        }
        videos
    } catch (e: Exception) {
        emptyList()
    }
}

// ===================== Crypto (PBKDF2 + AES-256-GCM) =====================

/**
 * Password hashing and file encryption.
 *
 * Files use a per-file random salt; the encryption key is derived from the
 * vault password with PBKDF2-HMAC-SHA256 (100k iterations, 256 bits).
 * Encrypted layout: "PYQVAULT1" + salt(16) + iv(12) + ciphertext.
 */
object VaultCrypto {

    private const val MAGIC = "PYQVAULT1"
    private const val ITERATIONS = 100_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun deriveKey(password: String, salt: ByteArray): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
    }

    /** Hash for password verification; also usable as a MAC-style check. */
    fun hashPassword(password: String, salt: ByteArray): ByteArray = deriveKey(password, salt)

    fun encryptBytes(bytes: ByteArray, password: String): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(key, "AES")
        )
        val ciphertext = cipher.doFinal(bytes)
        val iv = cipher.iv
        val out = ByteArray(MAGIC.length + salt.size + iv.size + ciphertext.size)
        val magicBytes = MAGIC.toByteArray(Charsets.US_ASCII)
        System.arraycopy(magicBytes, 0, out, 0, magicBytes.size)
        var p = magicBytes.size
        System.arraycopy(salt, 0, out, p, salt.size)
        p += salt.size
        System.arraycopy(iv, 0, out, p, iv.size)
        p += iv.size
        System.arraycopy(ciphertext, 0, out, p, ciphertext.size)
        return out
    }

    /** Decrypt; returns null on wrong password / tampered data. */
    fun decryptBytes(data: ByteArray, password: String): ByteArray? {
        return try {
            val magicBytes = MAGIC.toByteArray(Charsets.US_ASCII)
            if (data.size < magicBytes.size + SALT_BYTES + IV_BYTES) return null
            if (!data.copyOfRange(0, magicBytes.size).contentEquals(magicBytes)) return null
            var p = magicBytes.size
            val salt = data.copyOfRange(p, p + SALT_BYTES)
            p += SALT_BYTES
            val iv = data.copyOfRange(p, p + IV_BYTES)
            p += IV_BYTES
            val ciphertext = data.copyOfRange(p, data.size)
            val key = deriveKey(password, salt)
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key, "AES"),
                javax.crypto.spec.GCMParameterSpec(TAG_BITS, iv)
            )
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            null
        }
    }
}

// ===================== Password storage (EncryptedSharedPreferences) =====================

private fun getVaultPrefs(context: Context): android.content.SharedPreferences? {
    return try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "pyqcr_vault_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        null
    }
}

/** True once a vault password has been set. */
fun hasVaultPassword(context: Context): Boolean {
    return getVaultPrefs(context)?.getString("vault_auth", null) != null
}

/** Store base64(salt):base64(hash) of the password. */
fun setVaultPassword(context: Context, password: String) {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val hash = VaultCrypto.hashPassword(password, salt)
    val stored = android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP) + ":" +
        android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP)
    try {
        getVaultPrefs(context)?.edit()?.putString("vault_auth", stored)?.apply()
    } catch (_: Exception) {
    }
}

/** Constant-time password check against the stored hash. */
fun verifyVaultPassword(context: Context, password: String): Boolean {
    val stored = getVaultPrefs(context)?.getString("vault_auth", null) ?: return false
    val parts = stored.split(":")
    if (parts.size != 2) return false
    return try {
        val salt = android.util.Base64.decode(parts[0], android.util.Base64.NO_WRAP)
        val expected = android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP)
        val actual = VaultCrypto.hashPassword(password, salt)
        MessageDigest.isEqual(expected, actual)
    } catch (e: Exception) {
        false
    }
}

// ===================== Separate encryption key =====================
// The vault password unlocks the vault UI; this SECOND secret is what media is
// actually encrypted with. Only its SHA-256 HASH is ever stored — the typed key
// itself is never persisted (nor displayed), and the hash is the AES key
// material used for the file-data encryption (AES-256-GCM).
//
//   encrypt: material = SHA-256(saved key)          → silent, no prompt
//   decrypt: material = SHA-256(user-typed key)     → must match the saved hash

private const val ENC_KEY_HASH_PREFIX = "sha256:"

/** Hex SHA-256 of a key — the only form that is stored or used as key material. */
fun hashedEncryptionKey(key: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(key.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
}

/** Stored hash, or null when no encryption key has been set. */
private fun storedEncryptionKeyHash(context: Context): String? {
    val stored = try {
        getVaultPrefs(context)?.getString("vault_enc_key", null)
    } catch (e: Exception) {
        null
    } ?: return null
    return if (stored.startsWith(ENC_KEY_HASH_PREFIX)) {
        stored.removePrefix(ENC_KEY_HASH_PREFIX)
    } else {
        // Migration from the earlier raw-value format (never shipped): hash it
        // so the same typed key keeps verifying.
        hashedEncryptionKey(stored)
    }
}

/** True once a storage encryption key hash has been saved. */
fun hasVaultEncryptionKey(context: Context): Boolean {
    return storedEncryptionKeyHash(context) != null
}

/** Save only SHA-256(key); requires an unlocked vault. */
fun setVaultEncryptionKey(context: Context, key: String) {
    val stored = ENC_KEY_HASH_PREFIX + hashedEncryptionKey(key)
    try {
        getVaultPrefs(context)?.edit()?.putString("vault_enc_key", stored)?.apply()
    } catch (_: Exception) {
    }
}

/** The stored hash used as AES key material; null when none is configured. */
fun vaultEncryptionKey(context: Context): String? = storedEncryptionKeyHash(context)

/** Hash a typed key for use as decrypt material. */
fun encryptionKeyMaterial(typedKey: String): String = hashedEncryptionKey(typedKey)

/** Constant-time check of a typed key against the stored hash. */
fun verifyVaultEncryptionKey(context: Context, key: String): Boolean {
    val stored = storedEncryptionKeyHash(context) ?: return false
    return MessageDigest.isEqual(
        stored.toByteArray(Charsets.UTF_8),
        hashedEncryptionKey(key).toByteArray(Charsets.UTF_8)
    )
}

// ===================== Vault storage =====================

object VaultStorage {

    private val gson = Gson()

    fun vaultDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "vault")
        dir.mkdirs()
        return dir
    }

    fun entryFile(context: Context, entry: VaultEntry): File {
        val suffix = if (entry.encrypted) ".vault" else ""
        return File(vaultDir(context), entry.id + suffix)
    }

    fun hasPassword(context: Context): Boolean = hasVaultPassword(context)

    fun setPassword(context: Context, password: String) {
        setVaultPassword(context, password)
    }

    fun verifyPassword(context: Context, password: String): Boolean =
        verifyVaultPassword(context, password)

    // ---- Separate storage encryption key (see the top-level helpers) ----

    fun hasEncryptionKey(context: Context): Boolean = hasVaultEncryptionKey(context)

    fun setEncryptionKey(context: Context, key: String) = setVaultEncryptionKey(context, key)

    /** Saved key used silently when encrypting; null when none is configured. */
    fun savedEncryptionKey(context: Context): String? = vaultEncryptionKey(context)

    fun verifyEncryptionKey(context: Context, key: String): Boolean =
        verifyVaultEncryptionKey(context, key)

    /** Encrypt using the saved key hash — no prompt, the key is never exposed. */
    fun encryptEntryWithSavedKey(context: Context, entry: VaultEntry): Boolean {
        val material = vaultEncryptionKey(context) ?: return false
        return encryptEntry(context, entry, material)
    }

    /** Decrypt with SHA-256([typedKey]) — the material encryption used. */
    fun decryptEntryWithTypedKey(
        context: Context,
        entry: VaultEntry,
        typedKey: String
    ): Boolean = decryptEntry(context, entry, encryptionKeyMaterial(typedKey))

    /** List vault entries, newest first. Orphaned entries (missing data file) are skipped. */
    fun listEntries(context: Context): List<VaultEntry> {
        val dir = vaultDir(context)
        val metas = dir.listFiles { f -> f.isFile && f.name.endsWith(".meta") } ?: return emptyList()
        return metas.mapNotNull { metaFile ->
            val id = metaFile.name.removeSuffix(".meta")
            val meta = try {
                gson.fromJson(metaFile.readText(), VaultMeta::class.java)
            } catch (e: Exception) {
                null
            } ?: return@mapNotNull null
            val suffix = if (meta.encrypted) ".vault" else ""
            val dataFile = File(dir, id + suffix)
            if (!dataFile.exists()) return@mapNotNull null
            VaultEntry(
                id = id,
                displayName = meta.name,
                folder = meta.folder,
                relPath = meta.relPath,
                // Gson bypasses Kotlin defaults for missing fields, so an old
                // metadata file can deserialize this as null. Normalise it
                // here rather than exposing the missing value to the UI.
                originalPath = meta.originalPath?.trim()?.takeIf { it.isNotEmpty() },
                importedFolder = meta.importedFolder?.trim()?.takeIf { it.isNotEmpty() },
                encrypted = meta.encrypted,
                hidden = meta.hidden,
                dateAdded = meta.dateAdded,
                isVideo = meta.isVideo
            )
        }.sortedByDescending { it.dateAdded }
    }

    /** Best-effort display name for a gallery content URI. */
    fun galleryDisplayName(context: Context, uri: String): String {
        return try {
            val cursor = context.contentResolver.query(
                Uri.parse(uri),
                arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
                null, null, null
            )
            cursor?.use { c ->
                if (c.moveToFirst()) c.getString(0)
                else uri.substringAfterLast('/')
            } ?: uri.substringAfterLast('/')
        } catch (e: Exception) {
            uri.substringAfterLast('/')
        }
    }

    /**
     * Copy [uri] from the gallery into the vault in its ORIGINAL form
     * (unencrypted — the vault's app-private storage already keeps it hidden
     * from other gallery apps). The source folder is recorded so the vault can
     * mirror the gallery's folder structure and move-out can restore the
     * original location. Works for images AND videos. Returns true on success.
     */
    fun importFromGallery(
        context: Context,
        uri: String,
        displayName: String,
        isVideo: Boolean = false
    ): Boolean {
        return try {
            val bytes = context.contentResolver.openInputStream(Uri.parse(uri))
                ?.use { it.readBytes() } ?: return false
            if (bytes.isEmpty()) return false

            val (folder, relPath, originalPath) = sourceLocation(context, uri, displayName)
            val id = "v" + System.currentTimeMillis() + "_" + (Math.random() * 100000).toInt()
            val dataFile = File(vaultDir(context), id).apply { writeBytes(bytes) }
            // Verify the exact byte count before the caller trashes the
            // gallery original — a short write here would mean real data loss.
            if (!dataFile.exists() || dataFile.length() != bytes.size.toLong()) {
                dataFile.delete()
                return false
            }
            val meta = VaultMeta(
                name = displayName,
                folder = folder,
                relPath = relPath,
                originalPath = originalPath,
                importedFolder = folder,
                encrypted = false,
                hidden = false,
                dateAdded = System.currentTimeMillis(),
                isVideo = isVideo
            )
            File(vaultDir(context), "$id.meta").writeText(gson.toJson(meta))
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Original gallery location of a source image: the folder name shown in the
     * vault (BUCKET_DISPLAY_NAME) and the MediaStore RELATIVE_PATH the image
     * came from (used to restore the original folder on move-out). Falls back
     * to the old DATA-path form on devices/rows without RELATIVE_PATH.
     */
    private fun sourceLocation(
        context: Context,
        uri: String,
        displayName: String
    ): Triple<String, String, String> {
        return try {
            var bucket: String? = null
            var relPath: String? = null
            var data: String? = null
            val projection = arrayOf(
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Images.Media.RELATIVE_PATH
            )
            context.contentResolver.query(Uri.parse(uri), projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val bIdx = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                    val rIdx = c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                    if (bIdx >= 0) bucket = c.getString(bIdx)
                    if (rIdx >= 0) relPath = c.getString(rIdx)
                }
            }
            // DATA is deprecated, and querying it together with modern columns
            // can fail on some Android versions. Query it separately so a
            // rejection does not discard the RELATIVE_PATH fallback.
            try {
                context.contentResolver.query(
                    Uri.parse(uri),
                    arrayOf(MediaStore.Images.Media.DATA),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val dIdx = c.getColumnIndex(MediaStore.Images.Media.DATA)
                        if (dIdx >= 0) data = c.getString(dIdx)
                    }
                }
            } catch (_: Exception) {
            }
            val folder = bucket?.trim().orEmpty()
            val rel = relPath?.takeIf { it.isNotBlank() }
                ?: data?.let { d ->
                    val norm = d.removePrefix("/storage/emulated/0/")
                    val dirPart = norm.substringBeforeLast('/')
                    if (dirPart != norm && dirPart.isNotBlank()) dirPart + "/" else null
                }
            val fullPath = data?.trim()?.takeIf { it.isNotEmpty() }
                ?: rel?.trim('/')?.takeIf { it.isNotEmpty() }?.let { relative ->
                    if (relative.startsWith("/")) {
                        "$relative/$displayName"
                    } else {
                        "/storage/emulated/0/$relative/$displayName"
                    }
                }
                ?: folder.takeIf { it.isNotEmpty() }?.let { "$it/$displayName" }
                ?: ""
            Triple(folder, rel ?: "", fullPath)
        } catch (e: Exception) {
            Triple("", "", "")
        }
    }

    /**
     * Password-protect a plaintext entry in place: the bytes are AES-256-GCM
     * encrypted with a key derived from [password] and stored as "<id>.vault";
     * the plaintext copy is removed and the meta updated. Returns true on
     * success.
     */
    fun encryptEntry(context: Context, entry: VaultEntry, password: String): Boolean {
        if (entry.encrypted || password.isEmpty()) return false
        val tempFile = File(vaultDir(context), "${entry.id}.vault.tmp")
        return try {
            val src = entryFile(context, entry)
            val bytes = src.readBytes()
            if (bytes.isEmpty()) return false
            val enc = VaultCrypto.encryptBytes(bytes, password)
            tempFile.writeBytes(enc)
            if (!tempFile.exists() || tempFile.length() == 0L) {
                tempFile.delete()
                return false
            }
            val vaultFile = File(vaultDir(context), "${entry.id}.vault")
            if (!tempFile.renameTo(vaultFile)) {
                tempFile.delete()
                return false
            }
            if (src.delete()) {
                updateMeta(context, entry.id) { it.copy(encrypted = true) }
                true
            } else {
                // Could not drop the plaintext copy — undo the encryption so
                // the entry keeps exactly one readable copy.
                vaultFile.delete()
                false
            }
        } catch (e: Exception) {
            tempFile.delete()
            false
        }
    }

    /**
     * Remove the password protection of an encrypted entry in place: decrypt
     * with [password] back to the plaintext file and drop the ".vault" copy.
     * Returns true on success (false = wrong password / corrupted file).
     *
     * The plaintext is written to a temp file and only swapped in after its
     * length matches the decrypted payload, so a wrong password (or a partial
     * write) leaves the encrypted entry exactly as it was — the "revert to the
     * state before decrypt" guarantee.
     */
    fun decryptEntry(context: Context, entry: VaultEntry, password: String): Boolean {
        if (!entry.encrypted || password.isEmpty()) return false
        val tempFile = File(vaultDir(context), "${entry.id}.plain.tmp")
        return try {
            val vaultFile = entryFile(context, entry)
            val data = vaultFile.readBytes()
            val plain = VaultCrypto.decryptBytes(data, password) ?: return false
            if (plain.isEmpty()) return false
            tempFile.writeBytes(plain)
            if (!tempFile.exists() || tempFile.length() != plain.size.toLong()) {
                tempFile.delete()
                return false
            }
            val plainFile = File(vaultDir(context), entry.id)
            if (!tempFile.renameTo(plainFile)) {
                tempFile.delete()
                return false
            }
            if (!vaultFile.delete()) {
                // Keep the plaintext? No — restoring the encrypted copy is the
                // only way to keep the entry consistent; re-encrypt instead.
                plainFile.delete()
                return false
            }
            updateMeta(context, entry.id) { it.copy(encrypted = false) }
            true
        } catch (e: Exception) {
            tempFile.delete()
            false
        }
    }

    /**
     * Move an entry OUT of the vault back into the gallery — into its ORIGINAL
     * folder when that folder sits under a standard media root (Pictures /
     * DCIM / Movies / Download), otherwise Pictures/PYQAlbum. Zero extra
     * permission: it inserts through MediaStore and publishes the file.
     * A "Download/" RELATIVE_PATH is rejected on the Images/Video collections
     * by strict providers (e.g. HONOR Parallel Space's virtualised media
     * store), so a Download target additionally falls back to the Downloads
     * collection, and finally to Pictures/PYQAlbum, so the file always
     * escapes the vault instead of being stranded by a failed move.
     * Encrypted entries are decrypted with [password] in memory first. The
     * vault copy is removed on success.
     */
    fun moveOut(
        context: Context,
        entry: VaultEntry,
        password: String?,
        targetRelPath: String? = null
    ): Boolean {
        val bytes = try {
            if (entry.encrypted) {
                if (password.isNullOrEmpty()) return false
                VaultCrypto.decryptBytes(entryFile(context, entry).readBytes(), password)
                    ?: return false
            } else {
                entryFile(context, entry).readBytes()
            }
        } catch (e: Exception) {
            return false
        }
        if (bytes.isEmpty()) return false

        val name = entry.displayName.ifBlank { "vault_image" }
        val mime = when {
            entry.isVideo -> when (name.substringAfterLast('.', "").lowercase()) {
                "webm" -> "video/webm"
                "3gp" -> "video/3gpp"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                else -> "video/mp4"
            }
            else -> when (name.substringAfterLast('.', "").lowercase()) {
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "png" -> "image/png"
                else -> "image/jpeg"
            }
        }
        val mediaCollection = if (entry.isVideo)
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val rel = if (!targetRelPath.isNullOrBlank()) {
            targetRelPath.trim('/') + "/"
        } else {
            restoreRelativePath(entry.relPath)
        }
        val toDownload = rel.trim('/').substringBefore('/').lowercase() == "download"
        var exported: Uri? = null
        exported = insertVaultOut(context, mediaCollection, name, mime, rel, true, bytes)
        if (exported == null && toDownload && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val downloadsCollection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            // Direct write first (IS_PENDING on the Downloads collection is
            // unreliable on some devices), then the pending-publish variant.
            exported = insertVaultOut(context, downloadsCollection, name, mime, rel, false, bytes)
                ?: insertVaultOut(context, downloadsCollection, name, mime, rel, true, bytes)
        }
        if (exported == null && rel.removeSuffix("/") != "Pictures/PYQAlbum") {
            exported = insertVaultOut(context, mediaCollection, name, mime, "Pictures/PYQAlbum", true, bytes)
        }
        val doneUri = exported ?: return false
        return try {
            deleteEntry(context, entry)
            true
        } catch (e: Exception) {
            // Vault copy survived — drop the half-moved export so a retry
            // cannot stack up duplicate gallery files.
            try { context.contentResolver.delete(doneUri, null, null) } catch (_: Exception) {}
            false
        }
    }

    /**
     * Write [bytes] into [collection] as [name] ([mime]) under [relPath] and
     * return the new row's URI; [usePending] runs the IS_PENDING 1 → write →
     * publish cycle, while false writes straight into the freshly inserted
     * row. A half-written row is always removed before reporting failure
     * (null) so fallback retries do not stack up duplicates.
     */
    private fun insertVaultOut(
        context: Context,
        collection: Uri,
        name: String,
        mime: String,
        relPath: String,
        usePending: Boolean,
        bytes: ByteArray
    ): Uri? {
        var destUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                if (usePending && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            destUri = context.contentResolver.insert(collection, values) ?: return null
            val output = context.contentResolver.openOutputStream(destUri!!)
            if (output == null) {
                context.contentResolver.delete(destUri!!, null, null)
                return null
            }
            output.use { it.write(bytes) }
            if (usePending && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                val updated = context.contentResolver.update(destUri!!, publishValues, null, null)
                if (updated == 0) {
                    context.contentResolver.delete(destUri!!, null, null)
                    return null
                }
            }
            // The vault entry is about to be deleted, so prove the gallery copy is
            // really there: a write that silently landed nothing (strict ROM
            // providers) must not count as a successful move.
            val written = try {
                val sizeFromFd = context.contentResolver
                    .openFileDescriptor(destUri!!, "r")
                    ?.use { it.statSize } ?: -1L
                when {
                    sizeFromFd == bytes.size.toLong() -> true
                    sizeFromFd > 0L -> false
                    // Some providers report no size — fall back to counting.
                    else -> context.contentResolver.openInputStream(destUri!!)?.use { input ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                        }
                        total == bytes.size.toLong()
                    } ?: false
                }
            } catch (e: Exception) {
                false
            }
            if (!written) {
                try { context.contentResolver.delete(destUri!!, null, null) } catch (_: Exception) {}
                return null
            }
            // Index the exported copy so other apps (WeChat's chat picker,
            // file browsers) see it right away.
            MediaStoreUtils.publishImage(context, destUri!!)
            destUri!!
        } catch (e: Exception) {
            destUri?.let { uri ->
                try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) {}
            }
            null
        }
    }

    /** MediaStore roots an image insert may target on API 29+ (Images volume). */
    private val RESTORABLE_ROOTS = setOf("Download", "Pictures", "DCIM", "Movies")

    /**
     * RELATIVE_PATH used when moving an entry out of the vault: the ORIGINAL
     * folder when it sits under a standard media root (Pictures/DCIM/Movies/
     * Download), otherwise Pictures/PYQAlbum — MediaStore inserts cannot create
     * files under non-standard roots without All-files access.
     */
    /** RELATIVE_PATH used when moving [entry] out without an explicit target. */
    fun defaultMoveOutRelativePath(entry: VaultEntry): String =
        restoreRelativePath(entry.relPath)

    private fun restoreRelativePath(relPath: String): String {
        val trimmed = relPath.trim('/')
        if (trimmed.isBlank()) return "Pictures/PYQAlbum"
        val top = trimmed.substringBefore('/')
        return if (top in RESTORABLE_ROOTS) "$trimmed/" else "Pictures/PYQAlbum"
    }

    /**
     * Change the vault password. AES-GCM keys are derived from the password, so
     * every encrypted entry must be re-encrypted with the new password before
     * the stored hash is replaced. All re-encryption happens into temp files
     * FIRST — if any entry fails to re-encrypt the whole change is aborted and
     * the old password stays valid.
     *
     * @return number of entries re-encrypted; -1 wrong current password;
     *     -2 at least one encrypted entry could not be re-encrypted (aborted)
     */
    fun changePassword(context: Context, oldPassword: String, newPassword: String): Int {
        if (!verifyVaultPassword(context, oldPassword)) return -1
        if (newPassword.isBlank() || newPassword.length < 4) return -3
        val dir = vaultDir(context)
        val encryptedEntries = listEntries(context).filter { it.encrypted }
        val temps = mutableListOf<Pair<File, File>>()
        for (entry in encryptedEntries) {
            try {
                val finalFile = File(dir, "${entry.id}.vault")
                val data = finalFile.readBytes()
                val plain = VaultCrypto.decryptBytes(data, oldPassword) ?: return -2
                val reEnc = VaultCrypto.encryptBytes(plain, newPassword)
                val tempFile = File(dir, "${entry.id}.vault.tmp")
                tempFile.writeBytes(reEnc)
                if (!tempFile.exists() || tempFile.length() == 0L) {
                    tempFile.delete()
                    for ((t, _) in temps) t.delete()
                    return -2
                }
                temps.add(tempFile to finalFile)
            } catch (e: Exception) {
                for ((t, _) in temps) t.delete()
                return -2
            }
        }
        // Phase 2: commit — temp files replace the originals in place
        for ((temp, finalFile) in temps) {
            if (!temp.renameTo(finalFile)) {
                for ((t, _) in temps) t.delete()
                return -2
            }
        }
        setVaultPassword(context, newPassword)
        return encryptedEntries.size
    }

    /**
     * Change the STORAGE ENCRYPTION KEY (the second secret used for the media
     * bytes themselves). Every encrypted entry is decrypted with [oldKey] and
     * re-encrypted with [newKey] into temp files first; the stored key is
     * replaced only when all of them succeeded, so a failure leaves the old
     * key valid and every entry readable.
     *
     * @return number of entries re-encrypted; -1 wrong current key;
     *     -2 at least one encrypted entry could not be re-encrypted (aborted);
     *     -3 the new key is too short.
     */
    fun changeEncryptionKey(context: Context, oldKey: String, newKey: String): Int {
        if (!verifyVaultEncryptionKey(context, oldKey)) return -1
        if (newKey.isBlank() || newKey.length < 4) return -3
        // The stored value is already a SHA-256 hash, used directly as the AES
        // key material; only the hash of the NEW key is stored afterwards.
        val oldMaterial = vaultEncryptionKey(context) ?: return -1
        val newMaterial = encryptionKeyMaterial(newKey)
        val dir = vaultDir(context)
        val encryptedEntries = listEntries(context).filter { it.encrypted }
        val temps = mutableListOf<Pair<File, File>>()
        for (entry in encryptedEntries) {
            try {
                val finalFile = File(dir, "${entry.id}.vault")
                val data = finalFile.readBytes()
                val plain = VaultCrypto.decryptBytes(data, oldMaterial) ?: return -2
                val reEnc = VaultCrypto.encryptBytes(plain, newMaterial)
                val tempFile = File(dir, "${entry.id}.vault.tmp")
                tempFile.writeBytes(reEnc)
                if (!tempFile.exists() || tempFile.length() == 0L) {
                    tempFile.delete()
                    for ((t, _) in temps) t.delete()
                    return -2
                }
                temps.add(tempFile to finalFile)
            } catch (e: Exception) {
                for ((t, _) in temps) t.delete()
                return -2
            }
        }
        for ((temp, finalFile) in temps) {
            if (!temp.renameTo(finalFile)) {
                for ((t, _) in temps) t.delete()
                return -2
            }
        }
        setVaultEncryptionKey(context, newKey)
        return encryptedEntries.size
    }

    /** Move entries between folders inside the vault without touching media bytes. */
    fun moveEntriesToFolder(
        context: Context,
        entries: List<VaultEntry>,
        folder: String
    ): Int {
        val target = folder.trim()
        if (target.isEmpty()) return 0
        var moved = 0
        entries.forEach { entry ->
            updateMeta(context, entry.id) { meta ->
                val originalFolder = meta.importedFolder
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: meta.folder
                meta.copy(folder = target, importedFolder = originalFolder)
            }
            moved++
        }
        return moved
    }

    /** Rewrite one entry's meta file, applying [transform] to the stored meta. */
    private fun updateMeta(context: Context, id: String, transform: (VaultMeta) -> VaultMeta) {
        try {
            val metaFile = File(vaultDir(context), "$id.meta")
            val meta = try {
                gson.fromJson(metaFile.readText(), VaultMeta::class.java)
            } catch (e: Exception) {
                VaultMeta()
            }
            metaFile.writeText(gson.toJson(transform(meta)))
        } catch (_: Exception) {
        }
    }

    /** Decrypt an encrypted entry into a cache file for viewing. Null on failure. */
    fun decryptToCache(context: Context, entry: VaultEntry, password: String): String? {
        return try {
            val data = entryFile(context, entry).readBytes()
            val plain = VaultCrypto.decryptBytes(data, password) ?: return null
            val cacheDir = File(context.cacheDir, "vault_view").apply { mkdirs() }
            val outFile = File(cacheDir, "${entry.id}.jpg")
            outFile.writeBytes(plain)
            outFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    /** Hide (or unhide) an entry. */
    fun setHidden(context: Context, entry: VaultEntry, hidden: Boolean) {
        val metaFile = File(vaultDir(context), "${entry.id}.meta")
        val meta = try {
            gson.fromJson(metaFile.readText(), VaultMeta::class.java)
        } catch (e: Exception) {
            VaultMeta()
        }
        try {
            metaFile.writeText(gson.toJson(meta.copy(hidden = hidden)))
        } catch (_: Exception) {
        }
    }

    /** Remove an entry (data file + metadata). */
    fun deleteEntry(context: Context, entry: VaultEntry) {
        try {
            entryFile(context, entry).delete()
        } catch (_: Exception) {
        }
        try {
            File(vaultDir(context), "${entry.id}.meta").delete()
        } catch (_: Exception) {
        }
    }
}