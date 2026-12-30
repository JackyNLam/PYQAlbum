package com.pyqcr.ui.component

import android.net.Uri
import android.provider.MediaStore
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class BatchInfoRow(
    val name: String,
    val size: Long,
    val dateModified: Long
)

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
            val modified = runCatching {
                context.contentResolver.query(
                    Uri.parse(raw),
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val index = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    if (index >= 0 && cursor.moveToFirst()) cursor.getLong(index) else 0L
                } ?: 0L
            }.getOrDefault(0L)
            BatchInfoRow(name, size, modified)
        }
    }
    val totalSize = rows.map { it.size }.filter { it > 0L }.sum()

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
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                ) {
                    items(rows) { row ->
                        val details = buildList {
                            if (row.size > 0L) add(formatBatchSize(row.size))
                            if (row.dateModified > 0L) {
                                add(
                                    "modified " + SimpleDateFormat(
                                        "yyyy-MM-dd HH:mm",
                                        Locale.getDefault()
                                    ).format(Date(row.dateModified * 1000L))
                                )
                            }
                        }
                        Text(
                            text = if (details.isEmpty()) row.name else "${row.name} · ${details.joinToString(" · ")}",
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
        bytes >= kb -> String.format("%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
