package com.example.data.api

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
    private val getModel: () -> String = { "gemini-3.5-flash" },
    private val getPersona: () -> String = { "normal" }
) {
    companion object {
        private const val TAG = "ChatApiClient"
        const val GEMINI_MODEL = "gemini-3.5-flash"
        const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        const val PWA_BASE_URL = "https://soft-truth-5517.pickleapi.workers.dev/api/chat"
        const val MILI_FLASH_BASE_URL = "https://pickle-api-worker.pickleapi.workers.dev/api/chat"
        const val MILI_FLASH_API_KEY = "sk_pickle_59ce96b06b7b40caadfad404"
    }

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 3, TimeUnit.MINUTES))
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Streams AI response using coroutine flow with Dispatchers.IO.
     * Fully lifecycle-aware, resilient to network drops, and guarantees zero uncaught exceptions.
     */
    fun streamChatResponse(
        prompt: String,
        messages: List<ChatMessagePayload>,
        chatId: String = UUID.randomUUID().toString(),
        personaOverride: String? = null,
        modelOverride: String? = null
    ): Flow<StreamEvent> = flow {
        val model = (modelOverride ?: getModel()).ifBlank { "gemini-3.5-flash" }
        val persona = (personaOverride ?: getPersona()).ifBlank { "normal" }

        val geminiKey = try {
            BuildConfig.GEMINI_API_KEY.trim()
        } catch (_: Throwable) {
            ""
        }

        val hasValidGeminiKey = geminiKey.isNotBlank() &&
                !geminiKey.contains("MY_GEMINI_API_KEY") &&
                !geminiKey.contains("placeholder") &&
                geminiKey.length > 10

        var streamSucceeded = false

        // 1. Try Gemini API first if configured or if model is gemini
        if (hasValidGeminiKey || model.contains("gemini", ignoreCase = true)) {
            try {
                val geminiWorked = streamWithGeminiApi(
                    apiKey = geminiKey,
                    prompt = prompt,
                    messages = messages,
                    persona = persona,
                    onChunk = { delta ->
                        emit(StreamEvent.Chunk(delta))
                    }
                )
                if (geminiWorked) {
                    emit(StreamEvent.Complete)
                    streamSucceeded = true
                    return@flow
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini stream attempt error: ${e.message}")
            }
        }

        // 2. Fallback to secondary workers if Gemini is not active or encountered issues
        if (!streamSucceeded) {
            try {
                val fallbackWorked = streamWithSecondaryWorker(
                    rawModel = model,
                    persona = persona,
                    prompt = prompt,
                    messages = messages,
                    chatId = chatId,
                    onChunk = { delta ->
                        emit(StreamEvent.Chunk(delta))
                    }
                )
                if (fallbackWorked) {
                    emit(StreamEvent.Complete)
                    streamSucceeded = true
                    return@flow
                }
            } catch (e: Exception) {
                Log.w(TAG, "Secondary worker error: ${e.message}")
            }
        }

        // 3. If all network streaming attempts failed, emit structured error
        if (!streamSucceeded) {
            val errorMsg = if (!hasValidGeminiKey) {
                "Unable to connect to AI server. Please check your internet connection or verify your API key in settings."
            } else {
                "Network request failed. Please check your internet connection and try again."
            }
            emit(StreamEvent.Error(errorMsg))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Streams response directly from Google Gemini API (gemini-3.5-flash) via Server-Sent Events (SSE).
     */
    private suspend fun streamWithGeminiApi(
        apiKey: String,
        prompt: String,
        messages: List<ChatMessagePayload>,
        persona: String,
        onChunk: suspend (String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || apiKey.contains("MY_GEMINI_API_KEY")) {
            return@withContext false
        }

        val url = "$GEMINI_BASE_URL/$GEMINI_MODEL:streamGenerateContent?alt=sse&key=$apiKey"

        val systemPrompt = when (persona) {
            "concise" -> "You are Somet AI, a helpful, direct, and concise AI assistant. Provide succinct and clear answers."
            "creative" -> "You are Somet AI, a creative, expressive, and thoughtful AI assistant. Use rich metaphors and engaging prose."
            "technical" -> "You are Somet AI, an expert software engineer and technical assistant. Provide accurate code, structured explanations, and best practices."
            else -> "You are Somet AI, a thoughtful, articulate, and helpful AI assistant. Provide clear, structured, and beautifully formatted responses."
        }

        val requestJson = JSONObject()

        // System Instruction
        val systemInstruction = JSONObject()
        val systemParts = JSONArray().apply {
            put(JSONObject().put("text", systemPrompt))
        }
        systemInstruction.put("parts", systemParts)
        requestJson.put("systemInstruction", systemInstruction)

        // Contents (Multi-turn conversation history)
        val contentsArray = JSONArray()
        for (msg in messages) {
            if (msg.content.isBlank()) continue
            val role = if (msg.role == "assistant" || msg.role == "model") "model" else "user"
            val turn = JSONObject().apply {
                put("role", role)
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", msg.content))
                })
            }
            contentsArray.put(turn)
        }

        // Current prompt
        val currentTurn = JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().apply {
                put(JSONObject().put("text", prompt))
            })
        }
        contentsArray.put(currentTurn)
        requestJson.put("contents", contentsArray)

        // Generation Config
        val genConfig = JSONObject().apply {
            put("temperature", 0.7)
            put("topP", 0.95)
            put("topK", 40)
        }
        requestJson.put("generationConfig", genConfig)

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
                val errBody = callResponse.body?.string() ?: ""
                Log.w(TAG, "Gemini API returned error HTTP ${callResponse.code}: $errBody")
                return@withContext false
            }

            val responseBody = callResponse.body ?: return@withContext false
            val reader = BufferedReader(InputStreamReader(responseBody.byteStream(), Charsets.UTF_8))

            var line: String?
            var receivedAnyText = false

            while (reader.readLine().also { line = it } != null) {
                val l = line?.trim() ?: continue
                if (l.isEmpty()) continue

                val payload = if (l.startsWith("data:")) {
                    l.removePrefix("data:").trim()
                } else {
                    l
                }

                if (payload == "[DONE]") break

                if (payload.startsWith("{") && payload.endsWith("}")) {
                    try {
                        val json = JSONObject(payload)
                        val candidates = json.optJSONArray("candidates")
                        val firstCandidate = candidates?.optJSONObject(0)
                        val content = firstCandidate?.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        val chunkText = parts?.optJSONObject(0)?.optString("text", "") ?: ""

                        if (chunkText.isNotEmpty()) {
                            receivedAnyText = true
                            onChunk(chunkText)
                        }
                    } catch (e: Exception) {
                        // Skip malformed chunk
                    }
                }
            }

            return@withContext receivedAnyText
        } catch (e: Exception) {
            Log.w(TAG, "Gemini API call failed: ${e.message}")
            return@withContext false
        } finally {
            try {
                callResponse?.close()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Fallback to secondary worker endpoints if Gemini API key is not supplied.
     */
    private suspend fun streamWithSecondaryWorker(
        rawModel: String,
        persona: String,
        prompt: String,
        messages: List<ChatMessagePayload>,
        chatId: String,
        onChunk: suspend (String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val isMiliFlash = rawModel == "mili_flash" || rawModel == "mini_flash" || rawModel.contains("flash", ignoreCase = true)
        val targetUrl = if (isMiliFlash) MILI_FLASH_BASE_URL else PWA_BASE_URL

        val requestBuilder = Request.Builder()
            .url(targetUrl)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream, application/json")

        if (isMiliFlash) {
            requestBuilder.addHeader("Authorization", "Bearer $MILI_FLASH_API_KEY")
            val jsonObject = JSONObject().apply {
                put("message", prompt)
                put("stream", true)
                val historyArray = JSONArray()
                messages.forEach { msg ->
                    historyArray.put(JSONObject().apply {
                        put("role", msg.role)
                        put("content", msg.content)
                    })
                }
                put("history", historyArray)
            }
            val body = jsonObject.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            requestBuilder.post(body)
        } else {
            val jsonObject = JSONObject().apply {
                put("message", prompt)
                put("format", "markdown")
                put("stream", true)
                put("model", if (rawModel == "pwa_2_0_fast" || rawModel == "fast") "fast" else "C")
                put("persona", persona)
                put("mode", "usual")
                put("chatId", "${chatId}_${UUID.randomUUID()}")

                val fullMessagesArray = JSONArray()
                messages.forEach { msg ->
                    fullMessagesArray.put(JSONObject().apply {
                        put("role", msg.role)
                        put("content", msg.content)
                    })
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
                return@withContext false
            }

            val body = response.body ?: return@withContext false
            val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
            var line: String?
            var receivedAnyDelta = false

            while (reader.readLine().also { line = it } != null) {
                val l = line?.trim() ?: continue
                if (l.isEmpty()) continue

                val payload = if (l.startsWith("data:")) l.removePrefix("data:").trim() else l
                if (payload == "[DONE]") break

                if (payload.startsWith("{") && payload.endsWith("}")) {
                    try {
                        val json = JSONObject(payload)
                        if (json.has("delta")) {
                            val delta = json.getString("delta")
                            if (delta.isNotEmpty()) {
                                receivedAnyDelta = true
                                onChunk(delta)
                            }
                        } else if (json.has("response") || json.has("reply")) {
                            val reply = json.optString("response", "").ifBlank { json.optString("reply", "") }
                            if (reply.isNotEmpty()) {
                                receivedAnyDelta = true
                                onChunk(reply)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            return@withContext receivedAnyDelta
        } catch (e: Exception) {
            Log.w(TAG, "Secondary worker execution failed: ${e.message}")
            return@withContext false
        } finally {
            try {
                response?.close()
            } catch (_: Throwable) {
            }
        }
    }

    suspend fun generateTitleForChat(firstUserMessage: String): String = withContext(Dispatchers.IO) {
        val cleanMsg = firstUserMessage.trim()
        if (cleanMsg.isBlank()) return@withContext "New Chat"

        val words = cleanMsg.split("\\s+".toRegex()).take(4)
        words.joinToString(" ").take(30).trim().ifBlank { "New Chat" }
    }
}
