package com.pyqcr.ui.component

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext

/** Every function offered by the batch menu and the photo swipe-up bar. */
enum class ActionKey(val label: String) {
    INFO("Info"),
    TAG("Tag"),
    RATE("Rate"),
    FAVOURITE("Favourite"),
    ADD_TO_ALBUM("Add to album"),
    MOVE_TO_ALBUM("Move to album"),
    REMOVE_FROM_ALBUM("Remove from album"),
    TEXT("Text"),
    READ_QR("Read QR"),
    SHARE("Share"),
    DELETE("Delete"),
    AI_RATING("AI Rating"),
    AI_TAG("AI Tag"),
    AI_EDIT("AI Edit"),
    RESIZE("Resize"),
    COLLAGE("Collage"),
    EDIT_IMAGES("Edit images"),
    WECHAT_GRID("WeChat Grid"),
    RENAME("Rename"),
    COPY_TO("Copy to…"),
    MOVE_TO("Move to…"),
    MOVE_TO_VAULT("Move to Vault")
}

/** Submenu slots the user can assign each action to. */
enum class ActionGroup(val label: String) {
    TOP("Top level"),
    AI("AI"),
    TOOLS("Tools"),
    ORGANIZE("Organize")
}

data class ActionMenuEntry(
    val action: ActionKey,
    val group: ActionGroup
)

/** Same complete action set (and order) for both menus, keeping them in sync. */
val DefaultActionMenuEntries: List<ActionMenuEntry> = listOf(
    ActionMenuEntry(ActionKey.INFO, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.TAG, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.RATE, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.FAVOURITE, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.ADD_TO_ALBUM, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.MOVE_TO_ALBUM, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.REMOVE_FROM_ALBUM, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.TEXT, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.READ_QR, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.SHARE, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.DELETE, ActionGroup.TOP),
    ActionMenuEntry(ActionKey.AI_RATING, ActionGroup.AI),
    ActionMenuEntry(ActionKey.AI_TAG, ActionGroup.AI),
    ActionMenuEntry(ActionKey.AI_EDIT, ActionGroup.AI),
    ActionMenuEntry(ActionKey.RESIZE, ActionGroup.TOOLS),
    ActionMenuEntry(ActionKey.COLLAGE, ActionGroup.TOOLS),
    ActionMenuEntry(ActionKey.EDIT_IMAGES, ActionGroup.TOOLS),
    ActionMenuEntry(ActionKey.WECHAT_GRID, ActionGroup.TOOLS),
    ActionMenuEntry(ActionKey.RENAME, ActionGroup.ORGANIZE),
    ActionMenuEntry(ActionKey.COPY_TO, ActionGroup.ORGANIZE),
    ActionMenuEntry(ActionKey.MOVE_TO, ActionGroup.ORGANIZE),
    ActionMenuEntry(ActionKey.MOVE_TO_VAULT, ActionGroup.ORGANIZE)
)

fun ActionKey.icon(): ImageVector = when (this) {
    ActionKey.INFO -> Icons.Default.Info
    ActionKey.TAG -> Icons.Default.Label
    ActionKey.RATE -> Icons.Default.Star
    ActionKey.FAVOURITE -> Icons.Default.Favorite
    ActionKey.ADD_TO_ALBUM -> Icons.Default.Collections
    ActionKey.MOVE_TO_ALBUM -> Icons.Default.DriveFileMove
    ActionKey.REMOVE_FROM_ALBUM -> Icons.Default.Delete
    ActionKey.TEXT -> Icons.Default.TextFields
    ActionKey.READ_QR -> Icons.Default.QrCodeScanner
    ActionKey.SHARE -> Icons.Default.Share
    ActionKey.DELETE -> Icons.Default.Delete
    ActionKey.AI_RATING -> Icons.Default.AutoAwesome
    ActionKey.AI_TAG -> Icons.Default.Sell
    ActionKey.AI_EDIT -> Icons.Default.Edit
    ActionKey.RESIZE -> Icons.Default.PhotoSizeSelectLarge
    ActionKey.COLLAGE -> Icons.Default.GridOn
    ActionKey.EDIT_IMAGES -> Icons.Default.Brush
    ActionKey.WECHAT_GRID -> Icons.Default.GridView
    ActionKey.RENAME -> Icons.Default.DriveFileRenameOutline
    ActionKey.COPY_TO -> Icons.Default.ContentCopy
    ActionKey.MOVE_TO -> Icons.Default.Forward
    ActionKey.MOVE_TO_VAULT -> Icons.Default.Lock
}

fun ActionGroup.icon(): ImageVector? = when (this) {
    ActionGroup.TOP -> null
    ActionGroup.AI -> Icons.Default.AutoAwesome
    ActionGroup.TOOLS -> Icons.Default.Build
    ActionGroup.ORGANIZE -> Icons.Default.Folder
}

/** Keeps entries in contiguous group blocks (Top level first), preserving order inside each. */
fun normalizeActionMenuEntries(entries: List<ActionMenuEntry>): List<ActionMenuEntry> =
    ActionGroup.entries.flatMap { group -> entries.filter { it.group == group } }

object ActionMenuPrefs {
    const val PREFS_NAME = "pyqcr_action_menu"
    const val KEY_LAYOUT = "layout_v1"

    fun load(context: Context): List<ActionMenuEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAYOUT, null) ?: return DefaultActionMenuEntries
        val parsed = mutableListOf<ActionMenuEntry>()
        val seen = mutableSetOf<ActionKey>()
        for (part in raw.split(';')) {
            val pieces = part.split(':')
            if (pieces.size != 2) continue
            val action = runCatching { ActionKey.valueOf(pieces[0]) }.getOrNull() ?: continue
            val group = runCatching { ActionGroup.valueOf(pieces[1]) }.getOrNull() ?: continue
            if (seen.add(action)) parsed += ActionMenuEntry(action, group)
        }
        if (parsed.isEmpty()) return DefaultActionMenuEntries
        // Any action missing from an older/incomplete layout is appended so
        // both menus always expose the complete function set.
        DefaultActionMenuEntries.filter { it.action !in seen }.forEach { parsed += it }
        return normalizeActionMenuEntries(parsed)
    }

    fun save(context: Context, entries: List<ActionMenuEntry>) {
        val normalized = normalizeActionMenuEntries(entries)
        val encoded = normalized.joinToString(";") { "${it.action.name}:${it.group.name}" }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAYOUT, encoded).apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_LAYOUT).apply()
    }
}

/** Loads the shared action layout and refreshes when the settings screen saves. */
@Composable
fun rememberActionMenuEntries(): List<ActionMenuEntry> {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(ActionMenuPrefs.load(context)) }
    DisposableEffect(context) {
        val prefs: SharedPreferences =
            context.getSharedPreferences(ActionMenuPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == ActionMenuPrefs.KEY_LAYOUT) {
                entries = ActionMenuPrefs.load(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return entries
}
