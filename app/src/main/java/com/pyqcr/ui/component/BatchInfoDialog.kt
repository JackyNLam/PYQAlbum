package com.pyqcr.ui.component

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pyqcr.ui.util.FileOperationHelper

/** Simple metadata summary for a batch selection. */
@Composable
fun BatchInfoDialog(
    uris: List<String>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val rows = remember(uris) {
        uris.map { raw ->
            val name = runCatching {
                FileOperationHelper.getFileName(context, raw)
            }.getOrDefault(raw)
            val size = runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(raw), "r")
                    ?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
            name to size
        }
    }
    val totalSize = rows.map { it.second }.filter { it > 0L }.sum()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${uris.size} item(s)") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (totalSize > 0L) {
                    Text(
                        text = "Total size: ${formatBatchSize(totalSize)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(rows) { (name, size) ->
                        Text(
                            text = if (size > 0L) "$name · ${formatBatchSize(size)}" else name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun formatBatchSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val kb = 1024.0
    val mb = kb * 1024
    return when {
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}
