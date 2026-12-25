package com.pyqcr.ui.screen

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.pyqcr.PyqCrApp
import com.pyqcr.ai.AiTagService
import com.pyqcr.ai.ImageResizer
import com.pyqcr.data.db.ImageTagCrossRef
import com.pyqcr.ui.component.ImageThumbnail
import com.pyqcr.util.AiTagSelectionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64

private data class AiTagRunResult(
    val uri: String,
    val tags: List<String>,
    val message: String,
    val skipped: Boolean
)

/**
 * AI Tag: OpenAI-compatible vision endpoint tags the selected images using
 * ONLY the tags that already exist in the library. Images with no matching
 * existing tag are skipped (no tag is ever created).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiTagScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PyqCrApp
    val tagDao = app.database.tagDao()

    var endpoint by remember { mutableStateOf(loadTagEndpoint(context)) }
    var apiKey by remember { mutableStateOf(loadTagApiKey(context)) }
    var modelName by remember { mutableStateOf(loadTagModel(context)) }
    var showApiKey by remember { mutableStateOf(false) }

    val existingTags by tagDao.getAllTags().collectAsState(initial = emptyList())

    // Which existing tags the model is allowed to assign (null = never
    // customised, so every existing tag is allowed).
    var storedAllowedTags by remember { mutableStateOf(loadAllowedTagNames(context)) }
    val allExistingTagNames = remember(existingTags) { existingTags.map { it.name }.toSet() }
    val allowedTagNames = remember(allExistingTagNames, storedAllowedTags) {
        storedAllowedTags?.intersect(allExistingTagNames) ?: allExistingTagNames
    }
    fun updateAllowedTags(newSet: Set<String>) {
        storedAllowedTags = newSet
        saveAllowedTagNames(context, newSet)
    }

    var selectedUris by remember { mutableStateOf(AiTagSelectionStore.load(context)) }
    var isRunning by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var debugLog by remember { mutableStateOf<List<String>>(emptyList()) }
    var results by remember { mutableStateOf<List<AiTagRunResult>>(emptyList()) }
    var runJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun updateSelection(newSet: Set<String>) {
        selectedUris = newSet
        AiTagSelectionStore.save(context, newSet)
    }

    fun appendLog(lines: List<String>) {
        if (lines.isNotEmpty()) debugLog = debugLog + lines
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI Tag") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (selectedUris.isNotEmpty() && !isRunning) {
                        TextButton(onClick = { updateSelection(emptySet()) }) {
                            Text("Clear All", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- API configuration ----
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "OpenAI-compatible API",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = endpoint,
                            onValueChange = { endpoint = it },
                            label = { Text("Endpoint") },
                            placeholder = { Text("https://api.openai.com/v1") },
                            singleLine = true,
                            enabled = !isRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API Key") },
                            placeholder = { Text("sk-...") },
                            visualTransformation = if (showApiKey)
                                VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !isRunning,
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Text(if (showApiKey) "🙈" else "👁️")
                                }
                            }
                        )
                        Spacer(Modifier.height(8.dp))

                        OutlinedTextField(
                            value = modelName,
                            onValueChange = { modelName = it },
                            label = { Text("Model name") },
                            placeholder = { Text("gpt-4o-mini") },
                            singleLine = true,
                            enabled = !isRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Endpoint can be the base URL (…/v1) or the full …/chat/completions URL. Settings are remembered after the first run.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                saveTagConfig(context, endpoint, apiKey, modelName)
                                Toast.makeText(context, "Configuration saved", Toast.LENGTH_SHORT).show()
                            },
                            enabled = !isRunning,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Config")
                        }
                    }
                }
            }

            // ---- existing tags notice ----
            item {
                val tagCount = existingTags.size
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (tagCount == 0)
                            MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Existing tags: $tagCount",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (tagCount == 0) {
                                "No tags exist yet. Create tags first (batch Tag in a folder) — AI Tag only applies existing tags and never creates new ones."
                            } else {
                                "AI will only apply tags from the existing list. If none fit an image, that image is skipped."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (tagCount > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = existingTags.joinToString(" · ") { it.name },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // ---- tags the AI is allowed to assign ----
            if (existingTags.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Tags AI may assign",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${allowedTagNames.size} of ${allExistingTagNames.size} allowed",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { updateAllowedTags(allExistingTagNames) },
                                    enabled = !isRunning
                                ) { Text("All") }
                                TextButton(
                                    onClick = { updateAllowedTags(emptySet()) },
                                    enabled = !isRunning
                                ) { Text("None") }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Unchecked tags are hidden from the model — it can only assign the checked ones.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                existingTags.forEach { tag ->
                                    val checked = tag.name in allowedTagNames
                                    FilterChip(
                                        selected = checked,
                                        onClick = {
                                            val next = if (checked) {
                                                allowedTagNames - tag.name
                                            } else {
                                                allowedTagNames + tag.name
                                            }
                                            updateAllowedTags(next)
                                        },
                                        enabled = !isRunning,
                                        label = { Text(tag.name) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ---- selected count + run ----
            item {
                Text(
                    text = "Selected: ${selectedUris.size} image(s)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val uris = selectedUris.toList()
                        val trimmedEndpoint = endpoint.trim()
                        if (AiTagService.buildChatCompletionsUrl(trimmedEndpoint) == null) {
                            Toast.makeText(context, "Enter a valid http(s) endpoint", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (apiKey.isBlank()) {
                            Toast.makeText(context, "Please enter the API key", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (modelName.isBlank()) {
                            Toast.makeText(context, "Please enter the model name", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (uris.isEmpty()) {
                            Toast.makeText(context, "Please select images", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val allowedForRun = allowedTagNames
                        if (allowedForRun.isEmpty()) {
                            Toast.makeText(context, "Select at least one tag AI may assign", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        saveTagConfig(context, trimmedEndpoint, apiKey, modelName)

                        results = emptyList()
                        debugLog = emptyList()
                        progressCurrent = 0
                        progressTotal = uris.size
                        status = "Starting…"
                        isRunning = true

                        runJob = scope.launch {
                            val resizer = ImageResizer(context)
                            val service = AiTagService()
                            try {
                                val tags = withContext(Dispatchers.IO) { tagDao.getAllTagsOnce() }
                                if (tags.isEmpty()) {
                                    status = "No existing tags — nothing to apply"
                                    appendLog(listOf("❌ No existing tags in the library"))
                                    return@launch
                                }
                                val existingNames = tags.map { it.name }.filter { it in allowedForRun }
                                if (existingNames.isEmpty()) {
                                    status = "No allowed tags — nothing to apply"
                                    appendLog(listOf("❌ No allowed tags chosen (or none exist anymore)"))
                                    return@launch
                                }
                                appendLog(listOf("=== AI Tag started ===", "Images: ${uris.size}, allowed tags: ${existingNames.size}"))

                                for ((idx, uri) in uris.withIndex()) {
                                    ensureActive()
                                    status = "Tagging ${idx + 1}/${uris.size}…"
                                    if (uri.contains("/video/")) {
                                        results = results + AiTagRunResult(uri, emptyList(), "Skipped (video)", true)
                                        appendLog(listOf("[${idx + 1}/${uris.size}] Skipped video"))
                                        progressCurrent = idx + 1
                                        continue
                                    }
                                    val localLogs = mutableListOf<String>()
                                    val pair: Pair<com.pyqcr.ai.AiTagOutcome?, String?> =
                                        withContext(Dispatchers.IO) {
                                        val resized = resizer.resizeForAi(
                                            imageUri = Uri.parse(uri),
                                            targetWidth = 1000
                                        )
                                        if (resized == null) {
                                            null to "Resize failed"
                                        } else {
                                            val b64 = try {
                                                Base64.getEncoder().encodeToString(File(resized).readBytes())
                                            } catch (e: Exception) {
                                                null
                                            } finally {
                                                File(resized).delete()
                                            }
                                            if (b64 == null) {
                                                null to "Could not read image bytes"
                                            } else {
                                                val outcome = service.tagImage(
                                                    endpoint = trimmedEndpoint,
                                                    apiKey = apiKey.trim(),
                                                    modelName = modelName.trim(),
                                                    imageBase64Jpeg = b64,
                                                    existingTags = existingNames,
                                                    onDebug = { localLogs += it }
                                                )
                                                outcome to outcome.error
                                            }
                                        }
                                    }
                                    val outcome = pair.first
                                    val failure = pair.second
                                    appendLog(localLogs)

                                    if (outcome == null) {
                                        results = results + AiTagRunResult(uri, emptyList(), failure ?: "Failed", true)
                                        appendLog(listOf("  -> failed: $failure"))
                                    } else if (outcome.error != null) {
                                        results = results + AiTagRunResult(uri, emptyList(), outcome.error, true)
                                        appendLog(listOf("  -> error: ${outcome.error}"))
                                    } else if (outcome.tags.isEmpty()) {
                                        results = results + AiTagRunResult(uri, emptyList(), "Skipped — no matching tag", true)
                                        appendLog(listOf("  -> no matching existing tag — skipped"))
                                    } else {
                                        val applied = withContext(Dispatchers.IO) {
                                            val done = mutableListOf<String>()
                                            for (name in outcome.tags) {
                                                val tag = tagDao.getTagByName(name) ?: continue
                                                if (tagDao.hasTag(uri, tag.id) == 0) {
                                                    tagDao.addTagToImage(ImageTagCrossRef(imageUri = uri, tagId = tag.id))
                                                }
                                                done += tag.name
                                            }
                                            done
                                        }
                                        results = results + AiTagRunResult(
                                            uri, applied,
                                            if (applied.isEmpty()) "Skipped — no matching tag" else applied.joinToString(", "),
                                            applied.isEmpty()
                                        )
                                        appendLog(listOf("  -> tagged: ${applied.joinToString(", ")}"))
                                    }
                                    progressCurrent = idx + 1
                                }
                                val tagged = results.count { !it.skipped }
                                val skipped = results.count { it.skipped }
                                status = "Done: $tagged tagged, $skipped skipped"
                                appendLog(listOf("=== Done: $tagged tagged, $skipped skipped ==="))
                            } catch (e: CancellationException) {
                                status = "Stopped"
                                appendLog(listOf("🛑 Stopped"))
                                throw e
                            } finally {
                                isRunning = false
                            }
                        }
                    },
                    enabled = !isRunning && selectedUris.isNotEmpty() &&
                        existingTags.isNotEmpty() && allowedTagNames.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Tagging…")
                    } else {
                        Icon(Icons.Default.LocalOffer, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run AI Tag")
                    }
                }

                if (isRunning || progressTotal > 0) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progressCurrent.toFloat() / progressTotal.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$progressCurrent / $progressTotal images",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isRunning) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { runJob?.cancel() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop AI Tag")
                    }
                }
            }

            // ---- selected images ----
            if (selectedUris.isNotEmpty()) {
                item {
                    val sel = selectedUris.toList()
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .background(Color.Black)
                    ) {
                        gridItems(sel, key = { it }) { uri ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable(enabled = !isRunning) {
                                        updateSelection(selectedUris - uri)
                                    }
                            ) {
                                ImageThumbnail(
                                    imageUri = uri,
                                    modifier = Modifier.fillMaxSize(),
                                    backgroundColor = Color.Black
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(2.dp, MaterialTheme.colorScheme.primary)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x33000000)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("✕", color = Color.White)
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No images selected yet.\nIn a folder or search result, select images and choose AI & Tools → AI Tag.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ---- results ----
            if (results.isNotEmpty()) {
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = "Results",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(results, key = { it.uri }) { result ->
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = result.uri.substringAfterLast('/'),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (result.skipped) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // ---- debug log ----
            if (debugLog.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Debug log", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { debugLog = emptyList() }) {
                            Text("Clear", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2E))
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            debugLog.takeLast(120).forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCDD6F4),
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

// ---------- Persistence helpers ----------

private const val TAG_CONFIG_PREFS = "pyqcr_ai_tag_config"
private const val TAG_FALLBACK_PREFS = "pyqcr_ai_tag_fallback"
private const val KEY_ENDPOINT = "endpoint"
private const val KEY_MODEL = "model"
private const val KEY_ALLOWED_TAGS = "allowed_tags"
private const val SECURE_PREFS = "pyqcr_secure_prefs"
private const val KEY_TAG_API_KEY = "openai_compatible_api_key"

private fun tagSecretPrefs(context: Context): android.content.SharedPreferences? {
    return try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        null
    }
}

private fun loadTagEndpoint(context: Context): String =
    context.getSharedPreferences(TAG_CONFIG_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_ENDPOINT, "") ?: ""

private fun loadTagModel(context: Context): String =
    context.getSharedPreferences(TAG_CONFIG_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_MODEL, "") ?: ""

/** Saved allowed-tag selection, or null when the user never customised it. */
private fun loadAllowedTagNames(context: Context): Set<String>? {
    val prefs = context.getSharedPreferences(TAG_CONFIG_PREFS, Context.MODE_PRIVATE)
    if (!prefs.contains(KEY_ALLOWED_TAGS)) return null
    return prefs.getStringSet(KEY_ALLOWED_TAGS, emptySet())?.toSet() ?: emptySet()
}

private fun saveAllowedTagNames(context: Context, names: Set<String>) {
    context.getSharedPreferences(TAG_CONFIG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(KEY_ALLOWED_TAGS, names.toSet())
        .apply()
}

private fun loadTagApiKey(context: Context): String {
    return try {
        val prefs = tagSecretPrefs(context)
            ?: context.getSharedPreferences(TAG_FALLBACK_PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_TAG_API_KEY, "") ?: ""
    } catch (e: Exception) {
        ""
    }
}

private fun saveTagConfig(context: Context, endpoint: String, apiKey: String, model: String) {
    context.getSharedPreferences(TAG_CONFIG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_ENDPOINT, endpoint.trim())
        .putString(KEY_MODEL, model.trim())
        .apply()
    try {
        val prefs = tagSecretPrefs(context)
            ?: context.getSharedPreferences(TAG_FALLBACK_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_TAG_API_KEY, apiKey.trim()).apply()
    } catch (_: Exception) {
    }
}
