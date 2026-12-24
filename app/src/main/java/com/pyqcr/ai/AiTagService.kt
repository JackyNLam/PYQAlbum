package com.pyqcr.ai

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Result of asking an OpenAI-compatible vision model to tag one image. */
data class AiTagOutcome(
    /** Matched tags that already exist in the database (empty = skip this image). */
    val tags: List<String>,
    val rawContent: String? = null,
    val error: String? = null
)

/**
 * Calls a user-supplied OpenAI-compatible `/chat/completions` endpoint with a
 * base64 image and the list of EXISTING tags. The model is only allowed to
 * pick from that list; the response is filtered back down to exact existing
 * tag names, so no new tag can ever be created.
 */
class AiTagService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private val jsonMediaType = "application/json".toMediaType()

    suspend fun tagImage(
        endpoint: String,
        apiKey: String,
        modelName: String,
        imageBase64Jpeg: String,
        existingTags: List<String>,
        onDebug: (String) -> Unit = {}
    ): AiTagOutcome {
        if (existingTags.isEmpty()) {
            return AiTagOutcome(tags = emptyList(), error = "No existing tags")
        }
        val url = buildChatCompletionsUrl(endpoint)
        if (url == null) {
            return AiTagOutcome(tags = emptyList(), error = "Invalid endpoint")
        }

        val prompt = buildString {
            append("You are an image tagging assistant. Look at the image and choose ONLY from this list of existing tags:\n")
            append(existingTags.joinToString(" | "))
            append("\n\nReturn ONLY a JSON array of tag names copied exactly from the list above that clearly describe this image, e.g. [\"tag1\",\"tag2\"].\n")
            append("Never invent a new tag. If none of the existing tags fit, return [].")
        }

        val content = listOf(
            mapOf(
                "type" to "image_url",
                "image_url" to mapOf("url" to "data:image/jpeg;base64,$imageBase64Jpeg")
            ),
            mapOf("type" to "text", "text" to prompt)
        )
        val requestBody = mapOf(
            "model" to modelName,
            "messages" to listOf(mapOf("role" to "user", "content" to content)),
            "max_tokens" to 256
        )

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(gson.toJson(requestBody).toRequestBody(jsonMediaType))
            .build()

        onDebug("POST $url (model=$modelName)")
        return try {
            val response = executeCancellable(request)
            val code = response.code
            val rawBody = response.body?.string() ?: ""
            onDebug("HTTP $code — ${rawBody.take(600)}")
            if (!response.isSuccessful) {
                return AiTagOutcome(
                    tags = emptyList(),
                    rawContent = rawBody,
                    error = "HTTP $code: ${rawBody.take(200)}"
                )
            }
            val root = try {
                JsonParser.parseString(rawBody).asJsonObject
            } catch (e: Exception) {
                return AiTagOutcome(tags = emptyList(), rawContent = rawBody, error = "Bad JSON response")
            }
            val messageContent = extractMessageContent(root)
                ?: return AiTagOutcome(tags = emptyList(), rawContent = rawBody, error = "No message content")
            val candidates = parseTagArray(messageContent)
                ?: return AiTagOutcome(tags = emptyList(), rawContent = messageContent, error = "No JSON array in reply")

            val existingByLower = existingTags.associateBy { it.lowercase() }
            val matched = LinkedHashSet<String>()
            for (candidate in candidates) {
                val key = candidate.trim().removePrefix("#").lowercase()
                existingByLower[key]?.let { matched.add(it) }
            }
            AiTagOutcome(tags = matched.toList(), rawContent = messageContent)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AiTagOutcome(tags = emptyList(), error = "${e::class.simpleName}: ${e.message}")
        }
    }

    private fun extractMessageContent(root: JsonObject): String? {
        val choices: JsonArray = root.getAsJsonArray("choices") ?: return null
        if (choices.size() == 0) return null
        val message = choices[0].asJsonObject.getAsJsonObject("message") ?: return null
        val content: JsonElement = message.get("content") ?: return null
        if (content.isJsonPrimitive) return content.asString
        if (content.isJsonArray) {
            val sb = StringBuilder()
            content.asJsonArray.forEach { part ->
                if (part.isJsonObject) {
                    val obj = part.asJsonObject
                    obj.get("text")?.takeIf { it.isJsonPrimitive }?.asString?.let { sb.append(it) }
                } else if (part.isJsonPrimitive) {
                    sb.append(part.asString)
                }
            }
            return sb.toString()
        }
        return null
    }

    private fun parseTagArray(content: String): List<String>? {
        val match = Regex("""\[[\s\S]*\]""").find(content) ?: return null
        return try {
            val arr = JsonParser.parseString(match.value).asJsonArray
            arr.mapNotNull { element ->
                when {
                    element.isJsonPrimitive -> element.asString
                    element.isJsonObject -> element.asJsonObject.get("tag")
                        ?.takeIf { it.isJsonPrimitive }?.asString
                    else -> null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun executeCancellable(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    cont.resume(response)
                }
            })
        }

    companion object {
        /**
         * Accept both a full chat-completions URL and a base URL:
         *  - https://host/v1/chat/completions  -> unchanged
         *  - https://host/v1                    -> + /chat/completions
         *  - https://host                       -> + /v1/chat/completions
         */
        fun buildChatCompletionsUrl(rawEndpoint: String): String? {
            val base = rawEndpoint.trim().trimEnd('/')
            if (base.isEmpty()) return null
            if (!base.startsWith("http://", ignoreCase = true) &&
                !base.startsWith("https://", ignoreCase = true)
            ) return null
            return when {
                base.endsWith("/chat/completions") -> base
                base.endsWith("/v1") -> "$base/chat/completions"
                else -> "$base/v1/chat/completions"
            }
        }
    }
}
