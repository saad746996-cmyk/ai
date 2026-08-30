package com.example.data.api

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed class StreamEvent {
    data class Chunk(val text: String) : StreamEvent()
    data class Done(val fullReply: String? = null) : StreamEvent()
    object Complete : StreamEvent()
    data class Error(val message: String) : StreamEvent()
}

class ChatApiClient(
    private val getModel: () -> String = { "mini_flash" },
    private val getPersona: () -> String = { "normal" }
) {
    companion object {
        private const val TAG = "ChatApiClient"
        const val PWA_BASE_URL = "https://soft-truth-5517.pickleapi.workers.dev/api/chat"
        const val MILI_FLASH_BASE_URL = "https://pickle-api-worker.pickleapi.workers.dev/api/chat"
        const val MILI_FLASH_API_KEY = "sk_pickle_59ce96b06b7b40caadfad404"
        const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        const val MOBILE_USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    }

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 3, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Streams AI responses using channelFlow.
     * channelFlow prevents 'Flow exception transparency is violated' (IllegalStateException)
     * when emitting events from internal coroutine contexts or callbacks.
     */
    fun streamChatResponse(
        prompt: String,
        messages: List<ChatMessagePayload>,
        chatId: String = UUID.randomUUID().toString(),
        personaOverride: String? = null,
        modelOverride: String? = null
    ): Flow<StreamEvent> = channelFlow {
        val model = (modelOverride ?: getModel()).ifBlank { "mini_flash" }
        val persona = (personaOverride ?: getPersona()).ifBlank { "normal" }

        val geminiKey = try {
            BuildConfig.GEMINI_API_KEY.trim()
        } catch (_: Throwable) {
            ""
        }
        val hasGeminiKey = geminiKey.isNotBlank() &&
                !geminiKey.contains("MY_GEMINI_API_KEY") &&
                !geminiKey.contains("placeholder") &&
                geminiKey.length > 15

        var streamSucceeded = false

        // 1. Try primary engine based on selected model
        val buffer = StringBuilder()
        try {
            val primaryWorked = executeModelStream(
                modelKey = model,
                persona = persona,
                prompt = prompt,
                messages = messages,
                chatId = chatId,
                onChunk = { delta ->
                    if (isValidResponseChunk(delta)) {
                        buffer.append(delta)
                        trySend(StreamEvent.Chunk(delta))
                    }
                }
            )
            if (primaryWorked && buffer.isNotEmpty() && !isGarbageOrErrorText(buffer.toString())) {
                trySend(StreamEvent.Complete)
                streamSucceeded = true
                return@channelFlow
            }
        } catch (e: Exception) {
            Log.w(TAG, "Primary stream failed: ${e.message}")
        }

        // 2. High-reliability fallback if configured
        if (!streamSucceeded && hasGeminiKey) {
            try {
                Log.i(TAG, "Attempting high-reliability AI streaming fallback")
                val geminiModels = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash")
                for (gModel in geminiModels) {
                    val geminiBuffer = StringBuilder()
                    val geminiWorked = streamWithGeminiApi(
                        apiKey = geminiKey,
                        modelName = gModel,
                        prompt = prompt,
                        messages = messages,
                        persona = persona,
                        onChunk = { delta ->
                            if (isValidResponseChunk(delta)) {
                                geminiBuffer.append(delta)
                                trySend(StreamEvent.Chunk(delta))
                            }
                        }
                    )
                    if (geminiWorked && geminiBuffer.isNotEmpty()) {
                        trySend(StreamEvent.Complete)
                        streamSucceeded = true
                        return@channelFlow
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini fallback failed: ${e.message}")
            }
        }

        // 3. Fallback to alternate worker endpoint
        if (!streamSucceeded) {
            try {
                val alternateModel = if (model.contains("flash", ignoreCase = true)) "pwa_2_0" else "mini_flash"
                val altBuffer = StringBuilder()
                val altWorked = executeModelStream(
                    modelKey = alternateModel,
                    persona = persona,
                    prompt = prompt,
                    messages = messages,
                    chatId = chatId,
                    onChunk = { delta ->
                        if (isValidResponseChunk(delta)) {
                            altBuffer.append(delta)
                            trySend(StreamEvent.Chunk(delta))
                        }
                    }
                )
                if (altWorked && altBuffer.isNotEmpty() && !isGarbageOrErrorText(altBuffer.toString())) {
                    trySend(StreamEvent.Complete)
                    streamSucceeded = true
                    return@channelFlow
                }
            } catch (e: Exception) {
                Log.w(TAG, "Alternate stream failed: ${e.message}")
            }
        }

        // 4. Final safety check: If no tokens were generated, send a clean error
        if (!streamSucceeded) {
            trySend(StreamEvent.Error("Connection issue. Please check your internet connection or try again."))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Streams using official Gemini REST SSE API with system persona and full chat history.
     */
    private suspend fun streamWithGeminiApi(
        apiKey: String,
        modelName: String,
        prompt: String,
        messages: List<ChatMessagePayload>,
        persona: String,
        onChunk: suspend (String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val url = "$GEMINI_BASE_URL/$modelName:streamGenerateContent?alt=sse&key=$apiKey"

        val systemPrompt = when (persona) {
            "concise" -> "You are Somet AI, a helpful, direct, and concise AI assistant. Provide succinct and clear answers."
            "creative" -> "You are Somet AI, a creative, expressive, and thoughtful AI assistant. Use rich metaphors and engaging prose."
            "technical" -> "You are Somet AI, an expert software engineer and technical assistant. Provide accurate code, structured explanations, and best practices."
            else -> "You are Somet AI, a thoughtful, articulate, and helpful AI assistant. Provide clear, structured, and beautifully formatted responses."
        }

        val requestJson = JSONObject().apply {
            val systemInstruction = JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", systemPrompt))
                })
            }
            put("systemInstruction", systemInstruction)

            val contentsArray = JSONArray()
            messages.forEach { msg ->
                if (msg.content.isNotBlank() && !isGarbageOrErrorText(msg.content)) {
                    val role = if (msg.role == "assistant" || msg.role == "model") "model" else "user"
                    contentsArray.put(JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", msg.content))
                        })
                    })
                }
            }

            contentsArray.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", prompt))
                })
            })
            put("contents", contentsArray)

            put("generationConfig", JSONObject().apply {
                put("temperature", 0.7)
                put("topP", 0.95)
            })
        }

        val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .post(body)
            .addHeader("Content-Type", "application/json")
            .build()

        var callResponse: Response? = null
        try {
            callResponse = okHttpClient.newCall(request).execute()
            if (!callResponse.isSuccessful) {
                return@withContext false
            }

            val responseBody = callResponse.body ?: return@withContext false
            val reader = BufferedReader(InputStreamReader(responseBody.byteStream(), Charsets.UTF_8))
            var line: String?
            var receivedAny = false

            while (reader.readLine().also { line = it } != null) {
                val l = line?.trim() ?: continue
                if (l.isEmpty()) continue

                val payload = if (l.startsWith("data:")) l.substring(5).trim() else l
                if (payload == "[DONE]") break

                if (payload.startsWith("{") && payload.endsWith("}")) {
                    try {
                        val json = JSONObject(payload)
                        val candidates = json.optJSONArray("candidates")
                        val firstCandidate = candidates?.optJSONObject(0)
                        val content = firstCandidate?.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        val chunkText = parts?.optJSONObject(0)?.optString("text", "") ?: ""

                        if (chunkText.isNotEmpty() && !isGarbageOrErrorText(chunkText)) {
                            receivedAny = true
                            onChunk(chunkText)
                        }
                    } catch (_: Exception) {}
                }
            }

            return@withContext receivedAny
        } catch (e: Exception) {
            Log.w(TAG, "Gemini API call failed: ${e.message}")
            return@withContext false
        } finally {
            try { callResponse?.close() } catch (_: Throwable) {}
        }
    }

    /**
     * Executes streaming request to worker endpoints.
     */
    private suspend fun executeModelStream(
        modelKey: String,
        persona: String,
        prompt: String,
        messages: List<ChatMessagePayload>,
        chatId: String,
        onChunk: suspend (String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val isMiliFlash = modelKey == "mini_flash" || modelKey == "mili_flash" || modelKey.contains("flash", ignoreCase = true)
        val targetUrl = if (isMiliFlash) MILI_FLASH_BASE_URL else PWA_BASE_URL

        val requestBuilder = Request.Builder()
            .url(targetUrl)
            .addHeader("User-Agent", MOBILE_USER_AGENT)
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .addHeader("Accept", "text/event-stream, application/json, text/plain, */*")
            .addHeader("Accept-Language", "en-US,en;q=0.9")

        if (isMiliFlash) {
            requestBuilder.addHeader("Authorization", "Bearer $MILI_FLASH_API_KEY")
            val jsonObject = JSONObject().apply {
                put("message", prompt)
                put("stream", true)
                val historyArray = JSONArray()
                messages.forEach { msg ->
                    if (msg.content.isNotBlank() && !isGarbageOrErrorText(msg.content)) {
                        historyArray.put(JSONObject().apply {
                            put("role", if (msg.role == "assistant" || msg.role == "model") "assistant" else "user")
                            put("content", msg.content)
                        })
                    }
                }
                put("history", historyArray)
            }
            val body = jsonObject.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            requestBuilder.post(body)
        } else {
            val subModel = if (modelKey == "pwa_2_0_fast" || modelKey == "fast") "fast" else "C"
            val jsonObject = JSONObject().apply {
                put("message", prompt)
                put("format", "markdown")
                put("stream", true)
                put("model", subModel)
                put("persona", persona)
                put("mode", "usual")
                put("chatId", "${chatId}_${UUID.randomUUID()}")

                val fullMessagesArray = JSONArray()
                messages.forEach { msg ->
                    if (msg.content.isNotBlank() && !isGarbageOrErrorText(msg.content)) {
                        fullMessagesArray.put(JSONObject().apply {
                            put("role", if (msg.role == "assistant" || msg.role == "model") "assistant" else "user")
                            put("content", msg.content)
                        })
                    }
                }
                fullMessagesArray.put(JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
                put("messages", fullMessagesArray)
            }
            val body = jsonObject.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            requestBuilder.post(body)
        }

        var response: Response? = null
        try {
            response = okHttpClient.newCall(requestBuilder.build()).execute()
            if (!response.isSuccessful) {
                Log.w(TAG, "Request to $targetUrl returned HTTP ${response.code}")
                return@withContext false
            }

            val responseBody = response.body ?: return@withContext false
            val reader = BufferedReader(InputStreamReader(responseBody.byteStream(), Charsets.UTF_8))
            var line: String?
            var receivedAnyText = false
            var hasReceivedDelta = false

            while (reader.readLine().also { line = it } != null) {
                val rawLine = line?.trim() ?: continue
                if (rawLine.isEmpty()) continue

                val payload = if (rawLine.startsWith("data:", ignoreCase = true)) {
                    rawLine.substring(5).trim()
                } else {
                    rawLine
                }

                if (payload == "[DONE]") break

                // Strictly validate and extract chunk text from JSON
                if (payload.startsWith("{") && payload.endsWith("}")) {
                    try {
                        val json = JSONObject(payload)
                        // Ignore error objects
                        if (json.has("error") || (json.has("code") && json.optInt("code", 200) >= 400)) {
                            Log.w(TAG, "Worker returned error payload: $payload")
                            continue
                        }
                        val textChunk = extractChunkText(json, hasReceivedDelta = hasReceivedDelta)
                        if (textChunk.isNotEmpty() && !isGarbageOrErrorText(textChunk)) {
                            if (json.has("delta") && !json.isNull("delta")) {
                                hasReceivedDelta = true
                            }
                            receivedAnyText = true
                            onChunk(textChunk)
                        }
                    } catch (_: Exception) {}
                }
            }

            return@withContext receivedAnyText
        } catch (e: Exception) {
            Log.w(TAG, "Worker request error on $targetUrl: ${e.message}")
            return@withContext false
        } finally {
            try { response?.close() } catch (_: Throwable) {}
        }
    }

    /**
     * Extracts token or text chunk from standard response formats.
     * Prevents double-emitting full reply if incremental deltas were already streamed.
     */
    private fun extractChunkText(json: JSONObject, hasReceivedDelta: Boolean): String {
        // 1. Direct delta field
        if (json.has("delta") && !json.isNull("delta")) {
            return json.optString("delta", "")
        }

        // If this is a completion packet and we already streamed deltas, do not re-emit the full reply
        val isDone = json.optBoolean("done", false)
        if (isDone && hasReceivedDelta) {
            return ""
        }

        // 2. Non-streaming full response fields (only if deltas have not been emitted yet)
        if (!hasReceivedDelta) {
            if (json.has("reply") && !json.isNull("reply")) {
                return json.optString("reply", "")
            }
            if (json.has("response") && !json.isNull("response")) {
                return json.optString("response", "")
            }
            if (json.has("text") && !json.isNull("text")) {
                return json.optString("text", "")
            }
            if (json.has("content") && !json.isNull("content")) {
                return json.optString("content", "")
            }
        }

        // 3. OpenAI / compatible choices array format
        val choices = json.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val firstChoice = choices.optJSONObject(0)
            if (firstChoice != null) {
                val deltaObj = firstChoice.optJSONObject("delta")
                if (deltaObj != null && deltaObj.has("content")) {
                    return deltaObj.optString("content", "")
                }
                if (!hasReceivedDelta) {
                    val msgObj = firstChoice.optJSONObject("message")
                    if (msgObj != null && msgObj.has("content")) {
                        return msgObj.optString("content", "")
                    }
                    return firstChoice.optString("text", "")
                }
            }
        }
        return ""
    }

    /**
     * Checks whether a chunk is a valid text delta or raw system error.
     */
    private fun isValidResponseChunk(text: String): Boolean {
        if (text.isBlank()) return false
        val trimmed = text.trim()
        if (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true) ||
            trimmed.startsWith("{\"error\"", ignoreCase = true) ||
            trimmed.startsWith("{\"status\":", ignoreCase = true)
        ) {
            return false
        }
        return true
    }

    /**
     * Detects if accumulated answer is an error response or garbage payload.
     */
    private fun isGarbageOrErrorText(text: String): Boolean {
        val lower = text.trim().lowercase()
        return lower.startsWith("<!doctype html") ||
                lower.startsWith("<html") ||
                lower.startsWith("{\"error\"") ||
                lower.contains("502 bad gateway") ||
                lower.contains("500 internal server error") ||
                lower.contains("worker threw exception") ||
                lower.contains("cloudflare error")
    }

    suspend fun generateTitleForChat(firstUserMessage: String): String = withContext(Dispatchers.IO) {
        val cleanMsg = firstUserMessage.trim()
        if (cleanMsg.isBlank()) return@withContext "New Chat"

        val words = cleanMsg.split("\\s+".toRegex()).take(4)
        words.joinToString(" ").take(30).trim().ifBlank { "New Chat" }
    }
}
