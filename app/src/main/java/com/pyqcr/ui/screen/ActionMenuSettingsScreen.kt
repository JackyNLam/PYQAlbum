package com.pyqcr.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pyqcr.ui.component.ActionKey
import com.pyqcr.ui.component.ActionMenuConfig
import com.pyqcr.ui.component.ActionMenuIcons
import com.pyqcr.ui.component.ActionMenuEntry
import com.pyqcr.ui.component.ActionMenuLevel
import com.pyqcr.ui.component.ActionMenuPrefs
import com.pyqcr.ui.component.DefaultActionMenuConfig
import com.pyqcr.ui.component.TopActionLevelId
import com.pyqcr.ui.component.icon
import com.pyqcr.ui.component.normalizeActionMenuConfig

/**
 * Editor for the action layout shared by the batch selection menu and the
 * photo detail swipe-up bar. Levels can be created, renamed, deleted and
 * reordered; actions can be reordered inside a level or moved between levels.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionMenuSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(ActionMenuPrefs.load(context)) }
    var showAddTopLevel by remember { mutableStateOf(false) }
    var levelToRename by remember { mutableStateOf<ActionMenuLevel?>(null) }
    var levelToDelete by remember { mutableStateOf<ActionMenuLevel?>(null) }
    var levelToPickIcon by remember { mutableStateOf<ActionMenuLevel?>(null) }
    var showNewLevelIconPicker by remember { mutableStateOf(false) }
    var newLevelName by remember { mutableStateOf("") }
    var newLevelIconName by remember { mutableStateOf<String?>(null) }

    fun update(next: ActionMenuConfig) {
        val normalized = normalizeActionMenuConfig(next)
        config = normalized
        ActionMenuPrefs.save(context, normalized)
    }

    fun moveWithinLevel(action: ActionKey, levelId: String, delta: Int) {
        val levelEntries = config.entriesFor(levelId)
        val pos = levelEntries.indexOfFirst { it.action == action }
        val targetPos = pos + delta
        if (pos < 0 || targetPos !in levelEntries.indices) return
        val reordered = levelEntries.toMutableList()
        val temp = reordered[pos]
        reordered[pos] = reordered[targetPos]
        reordered[targetPos] = temp
        val entries = config.entries.toMutableList()
        val firstIndex = entries.indexOfFirst { it.levelId == levelId }
        entries.removeAll(levelEntries.toSet())
        entries.addAll(firstIndex, reordered)
        update(config.copy(entries = entries))
    }

    fun changeLevel(action: ActionKey, levelId: String) {
        val current = config.entries.firstOrNull { it.action == action } ?: return
        if (current.levelId == levelId) return
        val without = config.entries.filter { it.action != action }
        val levelEntries = without.filter { it.levelId == levelId }
        val insertAt = if (levelEntries.isEmpty()) {
            without.indexOfFirst { entry ->
                config.levels.indexOfFirst { it.id == entry.levelId } >
                    config.levels.indexOfFirst { it.id == levelId }
            }.let { if (it < 0) without.size else it }
        } else {
            without.indexOf(levelEntries.last()) + 1
        }
        val entries = without.toMutableList()
        entries.add(insertAt, current.copy(levelId = levelId))
        update(config.copy(entries = entries))
    }

    fun moveLevel(levelId: String, delta: Int) {
        val movable = config.levels.filterNot { it.isTop }
        val pos = movable.indexOfFirst { it.id == levelId }
        val targetPos = pos + delta
        if (pos < 0 || targetPos !in movable.indices) return
        val reordered = movable.toMutableList()
        val temp = reordered[pos]
        reordered[pos] = reordered[targetPos]
        reordered[targetPos] = temp
        update(config.copy(levels = listOf(config.topLevel) + reordered))
    }

    fun addLevel() {
        val label = newLevelName.trim()
        if (label.isEmpty() || config.levels.any { it.label.equals(label, ignoreCase = true) }) return
        val id = "level_${System.currentTimeMillis()}"
        update(config.copy(levels = config.levels + ActionMenuLevel(id, label, iconName = newLevelIconName)))
        newLevelName = ""
        newLevelIconName = null
    }

    fun setLevelIcon(level: ActionMenuLevel, iconName: String?) {
        update(config.copy(levels = config.levels.map {
            if (it.id == level.id) it.copy(iconName = iconName) else it
        }))
    }

    fun renameLevel(level: ActionMenuLevel, label: String) {
        val clean = label.trim()
        if (clean.isEmpty() || config.levels.any {
                it.id != level.id && it.label.equals(clean, ignoreCase = true)
            }
        ) return
        update(config.copy(levels = config.levels.map { if (it.id == level.id) it.copy(label = clean) else it }))
    }

    fun deleteLevel(level: ActionMenuLevel) {
        if (level.isTop) return
        val entries = config.entries.map { entry ->
            if (entry.levelId == level.id) entry.copy(levelId = TopActionLevelId) else entry
        }
        update(config.copy(levels = config.levels.filterNot { it.id == level.id }, entries = entries))
    }

    if (showAddTopLevel) {
        val candidates = config.entries.filter { it.levelId != TopActionLevelId }
        AlertDialog(
            onDismissRequest = { showAddTopLevel = false },
            title = { Text("Add to top level") },
            text = {
                if (candidates.isEmpty()) {
                    Text("Every action is already at the top level.")
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        candidates.forEach { entry ->
                            TextButton(
                                onClick = {
                                    showAddTopLevel = false
                                    changeLevel(entry.action, TopActionLevelId)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(entry.action.icon(), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(entry.action.label, modifier = Modifier.weight(1f))
                                Text(
                                    config.levels.firstOrNull { it.id == entry.levelId }?.label.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddTopLevel = false }) { Text("Close") }
            }
        )
    }

    levelToRename?.let { level ->
        var renameValue by remember(level.id) { mutableStateOf(level.label) }
        AlertDialog(
            onDismissRequest = { levelToRename = null },
            title = { Text("Rename level") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    singleLine = true,
                    label = { Text("Level name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renameLevel(level, renameValue)
                    levelToRename = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { levelToRename = null }) { Text("Cancel") }
            }
        )
    }

    levelToPickIcon?.let { level ->
        AlertDialog(
            onDismissRequest = { levelToPickIcon = null },
            title = { Text("Choose icon for \"${level.label}\"") },
            text = {
                Column {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(56.dp),
                        modifier = Modifier.height(280.dp)
                    ) {
                        gridItems(ActionMenuIcons.candidates, key = { it.first }) { (name, icon) ->
                            val selected = if (level.iconName == null) {
                                level.icon() == icon
                            } else {
                                level.iconName == name
                            }
                            IconButton(
                                onClick = {
                                    setLevelIcon(level, name)
                                    levelToPickIcon = null
                                },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Icon(icon, contentDescription = name)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            setLevelIcon(level, null)
                            levelToPickIcon = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Use default icon")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { levelToPickIcon = null }) { Text("Close") }
            }
        )
    }

    if (showNewLevelIconPicker) {
        AlertDialog(
            onDismissRequest = { showNewLevelIconPicker = false },
            title = { Text("Choose icon for new level") },
            text = {
                Column {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(56.dp),
                        modifier = Modifier.height(280.dp)
                    ) {
                        gridItems(ActionMenuIcons.candidates, key = { it.first }) { (name, icon) ->
                            IconButton(
                                onClick = {
                                    newLevelIconName = name
                                    showNewLevelIconPicker = false
                                },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (newLevelIconName == name) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Icon(icon, contentDescription = name)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            newLevelIconName = null
                            showNewLevelIconPicker = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Use default icon")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewLevelIconPicker = false }) { Text("Close") }
            }
        )
    }

    levelToDelete?.let { level ->
        AlertDialog(
            onDismissRequest = { levelToDelete = null },
            title = { Text("Delete \"${level.label}\"?") },
            text = { Text("Its actions will be moved to the top level.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteLevel(level)
                    levelToDelete = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { levelToDelete = null }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Action Menu") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        ActionMenuPrefs.reset(context)
                        config = DefaultActionMenuConfig
                    }) {
                        Icon(Icons.Default.Restore, contentDescription = "Reset to default")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            config.levels.forEachIndexed { levelIndex, level ->
                val isTop = level.isTop
                val levelEntries = config.entriesFor(level.id)
                item(key = "header_${level.id}") {
                    SectionHeader(
                        title = level.label,
                        subtitle = if (isTop) {
                            "Shown directly in the batch selection menu and the photo detail swipe-up bar."
                        } else {
                            "Open this level, then choose one of its actions."
                        },
                        icon = level.icon(),
                        trailing = {
                            IconButton(
                                onClick = { levelToPickIcon = level },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Palette, contentDescription = "Choose level icon", modifier = Modifier.size(18.dp))
                            }
                            if (!isTop) {
                                IconButton(
                                    onClick = { levelToRename = level },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename level", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { levelToDelete = level },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete level", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { moveLevel(level.id, -1) },
                                    enabled = !isTop && levelIndex > 1,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move level up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { moveLevel(level.id, 1) },
                                    enabled = !isTop && levelIndex < config.levels.lastIndex,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move level down", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    )
                }
                if (levelEntries.isEmpty()) {
                    item(key = "empty_${level.id}") {
                        Text(
                            text = "No actions in this level. Use the level button on an action to move it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    itemsIndexed(levelEntries, key = { _, item -> item.action.name }) { index, entry ->
                        ActionEntryRow(
                            entry = entry,
                            levels = config.levels,
                            canMoveUp = index > 0,
                            canMoveDown = index < levelEntries.lastIndex,
                            onMoveUp = { moveWithinLevel(entry.action, level.id, -1) },
                            onMoveDown = { moveWithinLevel(entry.action, level.id, 1) },
                            onLevelChange = { changeLevel(entry.action, it) }
                        )
                    }
                }
                if (isTop) {
                    item(key = "add_top_level") {
                        Column {
                            OutlinedButton(
                                onClick = { showAddTopLevel = true },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Add action to top level")
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }

            item(key = "add_level") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newLevelName,
                            onValueChange = { newLevelName = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("New level name") }
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = { showNewLevelIconPicker = true }
                        ) {
                            Icon(
                                newLevelIconName?.let { ActionMenuIcons.iconFor(it) }
                                    ?: Icons.Default.Palette,
                                contentDescription = "Choose icon for new level"
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = { addLevel() },
                            enabled = newLevelName.isNotBlank()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add level")
                        }
                    }
                    Text(
                        text = "New levels appear after the existing levels. Use the arrow buttons to reorder them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            trailing?.invoke()
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        HorizontalDivider()
    }
}

@Composable
private fun ActionEntryRow(
    entry: ActionMenuEntry,
    levels: List<ActionMenuLevel>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onLevelChange: (String) -> Unit
) {
    var showLevelMenu by remember { mutableStateOf(false) }
    val currentLevel = levels.firstOrNull { it.id == entry.levelId }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(entry.action.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(entry.action.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Box {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (entry.levelId == TopActionLevelId) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer
            ) {
                TextButton(
                    onClick = { showLevelMenu = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(currentLevel?.label ?: "Unknown", style = MaterialTheme.typography.labelSmall)
                }
            }
            DropdownMenu(expanded = showLevelMenu, onDismissRequest = { showLevelMenu = false }) {
                levels.forEach { level ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(level.label, modifier = Modifier.weight(1f))
                                if (level.id == entry.levelId) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        onClick = {
                            showLevelMenu = false
                            onLevelChange(level.id)
                        }
                    )
                }
            }
        }
        IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}
