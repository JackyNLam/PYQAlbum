package com.pyqcr.ui.screen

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
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.pyqcr.ui.component.ActionGroup
import com.pyqcr.ui.component.ActionKey
import com.pyqcr.ui.component.ActionMenuEntry
import com.pyqcr.ui.component.ActionMenuPrefs
import com.pyqcr.ui.component.DefaultActionMenuEntries
import com.pyqcr.ui.component.icon
import com.pyqcr.ui.component.normalizeActionMenuEntries

/**
 * Editor for the action layout shared by the batch selection menu and the
 * photo detail swipe-up bar. Top-level actions are listed first and can be
 * reordered among themselves; any action can be promoted to the top level or
 * moved between submenus.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionMenuSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(ActionMenuPrefs.load(context)) }
    var showAddTopLevel by remember { mutableStateOf(false) }

    fun update(next: List<ActionMenuEntry>) {
        val normalized = normalizeActionMenuEntries(next)
        entries = normalized
        ActionMenuPrefs.save(context, normalized)
    }

    fun moveWithinGroup(action: ActionKey, delta: Int) {
        val item = entries.firstOrNull { it.action == action } ?: return
        val indices = entries.indices.filter { entries[it].group == item.group }
        val pos = indices.indexOfFirst { entries[it].action == action }
        val targetPos = pos + delta
        if (pos < 0 || targetPos !in indices.indices) return
        val next = entries.toMutableList()
        val from = indices[pos]
        val to = indices[targetPos]
        val tmp = next[from]
        next[from] = next[to]
        next[to] = tmp
        update(next)
    }

    fun changeGroup(action: ActionKey, group: ActionGroup) {
        val current = entries.firstOrNull { it.action == action } ?: return
        if (current.group == group) return
        val without = entries.filter { it.action != action }
        val lastInGroup = without.indexOfLast { it.group == group }
        val insertAt = if (lastInGroup >= 0) {
            lastInGroup + 1
        } else {
            val laterGroups = ActionGroup.entries
                .dropWhile { it != group }
                .drop(1)
                .toSet()
            without.indexOfFirst { it.group in laterGroups }
                .let { if (it < 0) without.size else it }
        }
        val next = without.toMutableList()
        next.add(insertAt, current.copy(group = group))
        update(next)
    }

    if (showAddTopLevel) {
        val candidates = entries.filter { it.group != ActionGroup.TOP }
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
                                    changeGroup(entry.action, ActionGroup.TOP)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    entry.action.icon(),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = entry.action.label,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = entry.group.label,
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
                        entries = DefaultActionMenuEntries
                    }) {
                        Icon(Icons.Default.Restore, contentDescription = "Reset to default")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            item(key = "header_top") {
                SectionHeader(
                    title = "Top level",
                    subtitle = "Shown directly in the batch selection menu and the photo detail " +
                        "swipe-up bar. Add as many actions as you want and reorder them here."
                )
            }
            val topEntries = entries.filter { it.group == ActionGroup.TOP }
            itemsIndexed(topEntries, key = { _, item -> item.action.name }) { index, entry ->
                ActionEntryRow(
                    entry = entry,
                    canMoveUp = index > 0,
                    canMoveDown = index < topEntries.lastIndex,
                    onMoveUp = { moveWithinGroup(entry.action, -1) },
                    onMoveDown = { moveWithinGroup(entry.action, 1) },
                    onGroupChange = { changeGroup(entry.action, it) }
                )
            }
            item(key = "add_top_level") {
                Column {
                    OutlinedButton(
                        onClick = { showAddTopLevel = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Add action to top level")
                    }
                    HorizontalDivider()
                }
            }

            ActionGroup.entries.filter { it != ActionGroup.TOP }.forEach { group ->
                val groupEntries = entries.filter { it.group == group }
                item(key = "header_${group.name}") {
                    SectionHeader(title = group.label, icon = group.icon())
                }
                if (groupEntries.isEmpty()) {
                    item(key = "empty_${group.name}") {
                        Text(
                            text = "No actions in this submenu. Use the group button on any " +
                                "action to move it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    itemsIndexed(groupEntries, key = { _, item -> item.action.name }) { index, entry ->
                        ActionEntryRow(
                            entry = entry,
                            canMoveUp = index > 0,
                            canMoveDown = index < groupEntries.lastIndex,
                            onMoveUp = { moveWithinGroup(entry.action, -1) },
                            onMoveDown = { moveWithinGroup(entry.action, 1) },
                            onGroupChange = { changeGroup(entry.action, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        HorizontalDivider()
    }
}

@Composable
private fun ActionEntryRow(
    entry: ActionMenuEntry,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onGroupChange: (ActionGroup) -> Unit
) {
    var showGroupMenu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            entry.action.icon(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = entry.action.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Box {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (entry.group == ActionGroup.TOP)
                    MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.primaryContainer
            ) {
                TextButton(
                    onClick = { showGroupMenu = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(
                        text = entry.group.label,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            DropdownMenu(
                expanded = showGroupMenu,
                onDismissRequest = { showGroupMenu = false }
            ) {
                ActionGroup.entries.forEach { group ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(group.label, modifier = Modifier.weight(1f))
                                if (group == entry.group) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            showGroupMenu = false
                            onGroupChange(group)
                        }
                    )
                }
            }
        }
        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                Icons.Default.ArrowUpward,
                contentDescription = "Move up",
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                Icons.Default.ArrowDownward,
                contentDescription = "Move down",
                modifier = Modifier.size(18.dp)
            )
        }
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )
}
