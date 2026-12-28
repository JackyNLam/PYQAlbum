package com.pyqcr.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A submenu opener row: label plus a "there is more" arrow, as in the sort menu. */
@Composable
private fun GroupLabel(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f))
        Icon(Icons.Default.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
    }
}

/**
 * Batch selection bottom bar. Its ⋮ menu is rendered from the shared
 * [ActionMenuEntry] layout (same complete function set as the photo detail
 * swipe-up bar), so the user can reorder actions and choose their submenu.
 */
@Composable
fun BatchMultiSelectBar(
    selectedCount: Int,
    allContextSelected: Boolean,
    isRecycleBin: Boolean = false,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
    onRestore: () -> Unit = {},
    onAction: (ActionKey) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var openGroup by remember { mutableStateOf<ActionGroup?>(null) }
    val entries = rememberActionMenuEntries()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .navigationBarsPadding()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Small action button — left side
            Box {
                IconButton(
                    onClick = { openGroup = null; showMenu = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Actions", modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false; openGroup = null }
                ) {
                    DropdownMenuItem(
                        onClick = { showMenu = false; onSelectAll() },
                        text = { Text(if (allContextSelected) "Deselect All" else "Select All") },
                        leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                    if (isRecycleBin) {
                        // Inside the recycle bin only Restore + permanent Delete apply
                        HorizontalDivider()
                        DropdownMenuItem(
                            onClick = { showMenu = false; onRestore() },
                            text = { Text("Restore") },
                            leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                        DropdownMenuItem(
                            onClick = { showMenu = false; onAction(ActionKey.DELETE) },
                            text = { Text("Delete permanently", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    } else {
                        HorizontalDivider()
                        val group = openGroup
                        if (group == null) {
                            val renderedGroups = mutableSetOf<ActionGroup>()
                            entries.forEach { entry ->
                                if (entry.group == ActionGroup.TOP) {
                                    val isDelete = entry.action == ActionKey.DELETE
                                    DropdownMenuItem(
                                        onClick = {
                                            showMenu = false
                                            onAction(entry.action)
                                        },
                                        text = {
                                            Text(
                                                entry.action.label,
                                                color = if (isDelete) MaterialTheme.colorScheme.error
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                entry.action.icon(),
                                                contentDescription = null,
                                                tint = if (isDelete) MaterialTheme.colorScheme.error
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                } else if (renderedGroups.add(entry.group)) {
                                    DropdownMenuItem(
                                        onClick = { openGroup = entry.group },
                                        text = { GroupLabel(entry.group.label) },
                                        leadingIcon = {
                                            val icon = entry.group.icon()
                                            if (icon != null) {
                                                Icon(
                                                    icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            DropdownMenuItem(
                                onClick = { openGroup = null },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                        androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                                        Text(group.label, modifier = Modifier.weight(1f))
                                    }
                                }
                            )
                            HorizontalDivider()
                            entries.filter { it.group == group }.forEach { entry ->
                                val isDelete = entry.action == ActionKey.DELETE
                                DropdownMenuItem(
                                    onClick = {
                                        showMenu = false
                                        openGroup = null
                                        onAction(entry.action)
                                    },
                                    text = {
                                        Text(
                                            entry.action.label,
                                            color = if (isDelete) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            entry.action.icon(),
                                            contentDescription = null,
                                            tint = if (isDelete) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Selected count — centered
            Text(
                text = "$selectedCount selected",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally)
            )

            // Cancel button — right side
            TextButton(onClick = onCancel, modifier = Modifier.height(34.dp)) {
                Text("Cancel")
            }
        }
    }
}
