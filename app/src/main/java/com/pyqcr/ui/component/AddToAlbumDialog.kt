package com.pyqcr.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pyqcr.PyqCrApp
import com.pyqcr.data.db.AlbumEntity
import com.pyqcr.util.AlbumStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pick an existing album (or create a new one by name) and add [uris] to it.
 * Shared by the folder/grid batch bar, the search results and the AI Tag flow.
 */
@Composable
fun AddToAlbumDialog(
    uris: List<String>,
    onDismiss: () -> Unit,
    onAdded: (albumName: String, addedCount: Int) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val dao = app.database.albumDao()
    val scope = rememberCoroutineScope()

    var albums by remember { mutableStateOf<List<AlbumEntity>>(emptyList()) }
    var counts by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var newAlbumName by remember { mutableStateOf("") }

    LaunchedEffect(dao) {
        withContext(Dispatchers.IO) { dao.getAllAlbumsOnce() }.let { list ->
            albums = list
            counts = list.associate { album ->
                album.id to dao.getUrisForAlbum(album.id).size
            }
        }
    }

    fun addTo(album: AlbumEntity) {
        val target = uris.distinct()
        scope.launch {
            withContext(Dispatchers.IO) {
                AlbumStore.addToAlbum(dao, album.id, target)
            }
            onAdded(album.name, target.size)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${uris.size} item(s) to album") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newAlbumName,
                        onValueChange = { newAlbumName = it },
                        singleLine = true,
                        label = { Text("New album name") },
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = newAlbumName.isNotBlank() && uris.isNotEmpty(),
                        onClick = {
                            val name = newAlbumName.trim()
                            scope.launch {
                                val album = withContext(Dispatchers.IO) {
                                    AlbumStore.getOrCreateAlbum(dao, name)
                                }
                                if (album != null) addTo(album)
                            }
                        }
                    ) { Text("Create") }
                }

                if (albums.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Existing albums",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(albums, key = { it.id }) { album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = uris.isNotEmpty()) { addTo(album) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Collections,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(7.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = album.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${counts[album.id] ?: 0} items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
