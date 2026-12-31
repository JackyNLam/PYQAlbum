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

/** A user-visible level in the action menu. The top level is always first. */
data class ActionMenuLevel(
    val id: String,
    val label: String,
    val isTop: Boolean = false,
    val iconName: String? = null
)

data class ActionMenuEntry(
    val action: ActionKey,
    val levelId: String
)

data class ActionMenuConfig(
    val levels: List<ActionMenuLevel>,
    val entries: List<ActionMenuEntry>
) {
    val topLevel: ActionMenuLevel get() = levels.first { it.isTop }
    val topEntries: List<ActionMenuEntry>
        get() = entries.filter { it.levelId == topLevel.id }
    fun entriesFor(levelId: String): List<ActionMenuEntry> =
        entries.filter { it.levelId == levelId }
}

val TopActionLevelId = "top"

val DefaultActionMenuLevels: List<ActionMenuLevel> = listOf(
    ActionMenuLevel(TopActionLevelId, "Top level", isTop = true),
    ActionMenuLevel("level_ai", "AI"),
    ActionMenuLevel("level_tools", "Tools"),
    ActionMenuLevel("level_organize", "Organize")
)

/** Same complete action set for both menus, keeping them in sync. */
val DefaultActionMenuEntries: List<ActionMenuEntry> = listOf(
    ActionMenuEntry(ActionKey.INFO, TopActionLevelId),
    ActionMenuEntry(ActionKey.TAG, TopActionLevelId),
    ActionMenuEntry(ActionKey.RATE, TopActionLevelId),
    ActionMenuEntry(ActionKey.FAVOURITE, TopActionLevelId),
    ActionMenuEntry(ActionKey.ADD_TO_ALBUM, TopActionLevelId),
    ActionMenuEntry(ActionKey.MOVE_TO_ALBUM, TopActionLevelId),
    ActionMenuEntry(ActionKey.REMOVE_FROM_ALBUM, TopActionLevelId),
    ActionMenuEntry(ActionKey.TEXT, TopActionLevelId),
    ActionMenuEntry(ActionKey.READ_QR, TopActionLevelId),
    ActionMenuEntry(ActionKey.SHARE, TopActionLevelId),
    ActionMenuEntry(ActionKey.DELETE, TopActionLevelId),
    ActionMenuEntry(ActionKey.AI_RATING, "level_ai"),
    ActionMenuEntry(ActionKey.AI_TAG, "level_ai"),
    ActionMenuEntry(ActionKey.AI_EDIT, "level_ai"),
    ActionMenuEntry(ActionKey.RESIZE, "level_tools"),
    ActionMenuEntry(ActionKey.COLLAGE, "level_tools"),
    ActionMenuEntry(ActionKey.EDIT_IMAGES, "level_tools"),
    ActionMenuEntry(ActionKey.WECHAT_GRID, "level_tools"),
    ActionMenuEntry(ActionKey.RENAME, "level_organize"),
    ActionMenuEntry(ActionKey.COPY_TO, "level_organize"),
    ActionMenuEntry(ActionKey.MOVE_TO, "level_organize"),
    ActionMenuEntry(ActionKey.MOVE_TO_VAULT, "level_organize")
)

val DefaultActionMenuConfig = ActionMenuConfig(DefaultActionMenuLevels, DefaultActionMenuEntries)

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

/** Stable names used for persistence; the display names must not be renamed. */
object ActionMenuIcons {
    val candidates: List<Pair<String, ImageVector>> = listOf(
        "Folder" to Icons.Default.Folder,
        "AutoAwesome" to Icons.Default.AutoAwesome,
        "Build" to Icons.Default.Build,
        "Star" to Icons.Default.Star,
        "Label" to Icons.Default.Label,
        "Favorite" to Icons.Default.Favorite,
        "Share" to Icons.Default.Share,
        "Delete" to Icons.Default.Delete,
        "Brush" to Icons.Default.Brush,
        "Info" to Icons.Default.Info,
        "Collections" to Icons.Default.Collections,
        "PhotoSizeSelectLarge" to Icons.Default.PhotoSizeSelectLarge,
        "Edit" to Icons.Default.Edit,
        "GridOn" to Icons.Default.GridOn,
        "Lock" to Icons.Default.Lock,
        "Sell" to Icons.Default.Sell
    )

    fun iconFor(name: String?): ImageVector? =
        candidates.firstOrNull { it.first == name }?.second
}

fun ActionMenuLevel.icon(): ImageVector? =
    ActionMenuIcons.iconFor(iconName) ?: when (id) {
        "level_ai" -> Icons.Default.AutoAwesome
        "level_tools" -> Icons.Default.Build
        "level_organize" -> Icons.Default.Folder
        else -> null
    }

/**
 * Keeps the top level first and every level's actions in contiguous blocks.
 * Level order and actions inside each level are preserved.
 */
fun normalizeActionMenuConfig(config: ActionMenuConfig): ActionMenuConfig {
    val top = config.levels.firstOrNull { it.isTop } ?: DefaultActionMenuLevels.first()
    val otherLevels = config.levels.filterNot { it.isTop }
    val levels = listOf(top) + otherLevels
    val levelIds = levels.map { it.id }.toSet()
    val entries = levels.flatMap { level ->
        config.entries.filter { it.levelId == level.id }
    }.toMutableList()
    val missing = config.entries.filter { it.levelId !in levelIds }
    if (missing.isNotEmpty()) {
        entries.addAll(missing.map { it.copy(levelId = top.id) })
    }
    return ActionMenuConfig(levels, entries)
}

object ActionMenuPrefs {
    const val PREFS_NAME = "pyqcr_action_menu"
    const val KEY_LAYOUT = "layout_v1"
    const val KEY_LEVELS = "levels_v2"
    const val KEY_CONFIG = "config_v2"

    fun load(context: Context): ActionMenuConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawConfig = prefs.getString(KEY_CONFIG, null)
        if (!rawConfig.isNullOrBlank()) {
            val config = decodeConfig(rawConfig)
            if (config != null) return normalizeActionMenuConfig(config)
        }
        return migrateLegacy(context, prefs)
    }

    fun save(context: Context, config: ActionMenuConfig) {
        val normalized = normalizeActionMenuConfig(config)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, encodeConfig(normalized))
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAYOUT)
            .remove(KEY_LEVELS)
            .remove(KEY_CONFIG)
            .apply()
    }

    private fun migrateLegacy(context: Context, prefs: SharedPreferences): ActionMenuConfig {
        val raw = prefs.getString(KEY_LAYOUT, null) ?: return DefaultActionMenuConfig
        val groupToLevel = mapOf(
            "TOP" to TopActionLevelId,
            "AI" to "level_ai",
            "TOOLS" to "level_tools",
            "ORGANIZE" to "level_organize"
        )
        val parsed = mutableListOf<ActionMenuEntry>()
        val seen = mutableSetOf<ActionKey>()
        for (part in raw.split(';')) {
            val pieces = part.split(':')
            if (pieces.size != 2) continue
            val action = runCatching { ActionKey.valueOf(pieces[0]) }.getOrNull() ?: continue
            val levelId = groupToLevel[pieces[1]] ?: continue
            if (seen.add(action)) parsed += ActionMenuEntry(action, levelId)
        }
        if (parsed.isEmpty()) return DefaultActionMenuConfig
        DefaultActionMenuEntries.filter { it.action !in seen }.forEach { parsed += it }
        val config = ActionMenuConfig(DefaultActionMenuLevels, parsed)
        save(context, config)
        return config
    }

    /**
     * Compact, delimiter-safe format:
     * levels=id|label|isTop|iconName;;entries=ACTION|levelId
     *
     * The legacy three-field level format (without iconName) is still accepted
     * by [decodeConfig], with the icon treated as unset.
     */
    private fun encodeConfig(config: ActionMenuConfig): String {
        val levels = config.levels.joinToString(";") { level ->
            val safeLabel = level.label.replace("|", "／").replace(";", "／")
            val iconName = level.iconName
                ?.takeIf { ActionMenuIcons.iconFor(it) != null }
                .orEmpty()
            "${level.id}|$safeLabel|${level.isTop}|$iconName"
        }
        val entries = config.entries.joinToString(";") { "${it.action.name}|${it.levelId}" }
        return "$levels;;$entries"
    }

    private fun decodeConfig(raw: String): ActionMenuConfig? {
        val parts = raw.split(";;")
        if (parts.size != 2) return null
        val levels = mutableListOf<ActionMenuLevel>()
        for (part in parts[0].split(';')) {
            if (part.isBlank()) continue
            val pieces = part.split('|')
            if (pieces.size != 3 && pieces.size != 4) return null
            val iconName = pieces.getOrNull(3)?.takeIf { it.isNotBlank() }
            levels += ActionMenuLevel(pieces[0], pieces[1], pieces[2].toBoolean(), iconName)
        }
        if (levels.none { it.isTop } || levels.count { it.isTop } != 1) return null
        val entries = mutableListOf<ActionMenuEntry>()
        val seen = mutableSetOf<ActionKey>()
        for (part in parts[1].split(';')) {
            if (part.isBlank()) continue
            val pieces = part.split('|')
            if (pieces.size != 2) return null
            val action = runCatching { ActionKey.valueOf(pieces[0]) }.getOrNull() ?: continue
            if (seen.add(action)) entries += ActionMenuEntry(action, pieces[1])
        }
        val validLevelIds = levels.map { it.id }.toSet()
        val missing = DefaultActionMenuEntries.filter { it.action !in seen }
        missing.forEach { entry ->
            val levelId = entry.levelId.takeIf { it in validLevelIds } ?: TopActionLevelId
            entries += entry.copy(levelId = levelId)
        }
        return ActionMenuConfig(levels, entries)
    }
}

/** Loads the shared action layout and refreshes when the settings screen saves. */
@Composable
fun rememberActionMenuConfig(): ActionMenuConfig {
    val context = LocalContext.current
    var config by remember { mutableStateOf(ActionMenuPrefs.load(context)) }
    DisposableEffect(context) {
        val prefs: SharedPreferences =
            context.getSharedPreferences(ActionMenuPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == ActionMenuPrefs.KEY_CONFIG ||
                key == ActionMenuPrefs.KEY_LAYOUT
            ) {
                config = ActionMenuPrefs.load(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return config
}
