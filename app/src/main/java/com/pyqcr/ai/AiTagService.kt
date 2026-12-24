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
            append("Never invent a new tag. If none of the existing tags fit, return [].\n")
            append("Do not explain your reasoning; reply with the JSON array only.")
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
            "max_tokens" to 512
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
            val cleanContent = stripReasoning(messageContent)
            onDebug("reply: ${cleanContent.take(400)}")

            // 1) JSON arrays (possibly several, e.g. reasoning followed by the
            //    final answer) — take the last one that parses.
            val arrays = extractJsonArrays(cleanContent)
            val matched = LinkedHashSet<String>()
            if (arrays.isNotEmpty()) {
                matched += matchExisting(arrays.last(), existingTags)
            }
            // 2) Fallback for plain-text answers: comma/newline separated tag
            //    names, or existing tag names appearing verbatim in the reply.
            if (matched.isEmpty()) {
                matched += matchExisting(splitLooseTokens(cleanContent), existingTags)
            }
            if (matched.isEmpty()) {
                matched += existingTags.filter { tag -> containsTagMention(cleanContent, tag) }
            }
            onDebug("matched: ${if (matched.isEmpty()) "(none)" else matched.joinToString(", ")}")
            AiTagOutcome(tags = matched.toList(), rawContent = cleanContent)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AiTagOutcome(tags = emptyList(), error = "${e::class.simpleName}: ${e.message}")
        }
    }

    private fun extractMessageContent(root: JsonObject): String? {
        val choices: JsonArray = root.getAsJsonArray("choices") ?: return null
        if (choices.size() == 0) return null
        val firstChoice = choices[0].asJsonObject
        val message = firstChoice.getAsJsonObject("message") ?: return null
        val content: JsonElement = message.get("content") ?: return null
        if (content.isJsonPrimitive) {
            val text = content.asString
            if (text.isNotBlank()) return text
        } else if (content.isJsonArray) {
            val sb = StringBuilder()
            content.asJsonArray.forEach { part ->
                if (part.isJsonObject) {
                    val obj = part.asJsonObject
                    obj.get("text")?.takeIf { it.isJsonPrimitive }?.asString?.let { sb.append(it) }
                } else if (part.isJsonPrimitive) {
                    sb.append(part.asString)
                }
            }
            if (sb.isNotBlank()) return sb.toString()
        }
        // Some reasoning-capable endpoints leave content empty and put the
        // reply in reasoning_content / reasoning instead.
        for (key in listOf("reasoning_content", "reasoning")) {
            val alt = message.get(key)
            if (alt != null && alt.isJsonPrimitive && alt.asString.isNotBlank()) {
                return alt.asString
            }
        }
        return null
    }

    /** Remove `<think>…</think>` blocks emitted by reasoning models. */
    private fun stripReasoning(text: String): String {
        val withoutThink = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
            .replace(text, "")
        // Unterminated <think> block (truncated reply): keep what follows it, if anything.
        return withoutThink.replace(Regex("""<think>[\s\S]*$""", RegexOption.IGNORE_CASE), "").trim()
    }

    /**
     * Scan for every balanced top-level `[...]` bracket group and parse each as
     * a JSON string array (or array of `{"tag": …}` objects).
     */
    private fun extractJsonArrays(content: String): List<List<String>> {
        val arrays = mutableListOf<List<String>>()
        var i = 0
        while (i < content.length) {
            if (content[i] == '[') {
                var depth = 0
                var inString = false
                var escaped = false
                var end = -1
                var j = i
                while (j < content.length) {
                    val c = content[j]
                    if (inString) {
                        if (escaped) escaped = false
                        else if (c == '\\') escaped = true
                        else if (c == '"') inString = false
                    } else {
                        when (c) {
                            '"' -> inString = true
                            '[' -> depth++
                            ']' -> {
                                depth--
                                if (depth == 0) {
                                    end = j
                                    break
                                }
                            }
                        }
                    }
                    j++
                }
                if (end > i) {
                    val parsed = parseArrayString(content.substring(i, end + 1))
                    if (parsed != null) {
                        arrays.add(parsed)
                        i = end + 1
                        continue
                    }
                }
            }
            i++
        }
        return arrays
    }

    /** Parse `["a","b"]` or `[{"tag":"a"}]`; falls back to comma-splitting the inner text. */
    private fun parseArrayString(candidate: String): List<String>? {
        try {
            val elem = JsonParser.parseString(candidate)
            if (elem.isJsonArray) {
                val arr = elem.asJsonArray
                val looksLikeTags = arr.all { e ->
                    e.isJsonPrimitive ||
                        (e.isJsonObject && e.asJsonObject.entrySet().any { it.value.isJsonPrimitive })
                } && arr.any { it.isJsonPrimitive || it.isJsonObject }
                if (looksLikeTags) {
                    val list = arr.mapNotNull { e ->
                        when {
                            e.isJsonPrimitive -> e.asString
                            e.isJsonObject -> {
                                val obj = e.asJsonObject
                                listOf("tag", "name", "label")
                                    .firstNotNullOfOrNull { key ->
                                        obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString
                                    }
                            }
                            else -> null
                        }
                    }
                    return list
                }
            }
        } catch (_: Exception) {
        }
        // Unquoted / single-quoted list inside the brackets
        val inner = candidate.removePrefix("[").removeSuffix("]").trim()
        if (inner.isEmpty()) return emptyList()
        val tokens = inner.split(Regex("""\s*[,，、]\s*"""))
            .map { cleanCandidate(it) }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        // Only treat it as a tag array when it has no sentence-like punctuation.
        return if (tokens.size <= 30) tokens else null
    }

    private fun splitLooseTokens(content: String): List<String> {
        return content.split(Regex("""[\s,，、;；|/\\\n\r\[\]{}()"'`“”‘’「」『』]+"""))
            .map { cleanCandidate(it) }
            .filter { it.isNotEmpty() }
    }

    private fun cleanCandidate(raw: String): String {
        var s = raw.trim()
        s = s.trim('"', '\'', '`', '“', '”', '‘', '’', '「', '」', '『', '』', '.', '。')
        s = s.trim()
        s = s.removePrefix("#").removePrefix("＃")
        return s.trim()
    }

    /** True when [tag] appears in [text] as its own word (ASCII) or verbatim (CJK). */
    private fun containsTagMention(text: String, tag: String): Boolean {
        if (tag.isBlank()) return false
        val firstChar = tag.first()
        val asciiWord = firstChar.code < 128 && firstChar.isLetterOrDigit()
        return if (asciiWord) {
            val pattern = Regex(
                "(?i)(?<![A-Za-z0-9_])" + Regex.escape(tag) + "(?![A-Za-z0-9_])"
            )
            pattern.containsMatchIn(text)
        } else {
            tag.length >= 1 && text.contains(tag, ignoreCase = true)
        }
    }

    private fun matchExisting(candidates: List<String>, existingTags: List<String>): List<String> {
        val existingByLower = existingTags.associateBy { it.lowercase() }
        val matched = LinkedHashSet<String>()
        for (candidate in candidates) {
            val key = cleanCandidate(candidate).lowercase()
            if (key.isEmpty()) continue
            existingByLower[key]?.let { matched.add(it) }
        }
        return matched.toList()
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
