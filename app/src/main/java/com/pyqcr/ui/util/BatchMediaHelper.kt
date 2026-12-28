package com.pyqcr.ui.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pyqcr.ui.component.QrScanResult
import com.pyqcr.util.ImageTextReader
import com.pyqcr.util.QrCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shared helpers for the multi-image OCR / QR / share actions. */
object BatchMediaHelper {

    private suspend fun labelOf(context: Context, uri: String): String =
        withContext(Dispatchers.IO) {
            runCatching { FileOperationHelper.getFileName(context, uri) }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: uri
        }

    /** Run offline OCR over every image in [uris], joining the results. */
    suspend fun readText(context: Context, uris: List<String>): String? {
        val photos = uris.filterNot { it.contains("/video/") }
        if (photos.isEmpty()) return null
        val parts = mutableListOf<String>()
        for (uri in photos) {
            val text = withContext(Dispatchers.IO) { ImageTextReader.extract(context, uri) }
            if (!text.isNullOrBlank()) {
                val label = labelOf(context, uri)
                parts += if (photos.size > 1) "$label\n$text" else text
            }
        }
        if (parts.isEmpty()) return null
        return parts.joinToString("\n\n────\n\n")
    }

    /** Decode QR codes from every non-video image in [uris]. */
    suspend fun readQr(context: Context, uris: List<String>): List<QrScanResult> {
        val photos = uris.filterNot { it.contains("/video/") }
        val results = mutableListOf<QrScanResult>()
        for (uri in photos) {
            val text = withContext(Dispatchers.IO) { QrCodeReader.decode(context, uri) }
            if (!text.isNullOrBlank()) {
                results += QrScanResult(labelOf(context, uri), text)
            }
        }
        return results
    }

    /** Share one or more media URIs through the system chooser. */
    fun share(context: Context, uris: List<String>, onError: (String) -> Unit) {
        if (uris.isEmpty()) return
        try {
            val parsed = uris.map { Uri.parse(it) }
            val types = parsed.mapNotNull { context.contentResolver.getType(it) }.distinct()
            val hasVideo = uris.any { it.contains("/video/") }
            val mime = when {
                parsed.size == 1 ->
                    types.firstOrNull() ?: if (hasVideo) "video/*" else "image/*"
                types.isNotEmpty() && types.all { it.startsWith("image/") } -> "image/*"
                types.isNotEmpty() && types.all { it.startsWith("video/") } -> "video/*"
                hasVideo -> "*/*"
                else -> "image/*"
            }
            val intent = if (parsed.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, parsed[0])
                    clipData = ClipData.newUri(context.contentResolver, "shared", parsed[0])
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(parsed))
                    clipData = ClipData.newUri(context.contentResolver, "shared", parsed[0]).apply {
                        parsed.drop(1).forEach { addItem(ClipData.Item(it)) }
                    }
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, "Share"))
        } catch (e: Exception) {
            onError(e.message ?: "Could not share")
        }
    }
}
