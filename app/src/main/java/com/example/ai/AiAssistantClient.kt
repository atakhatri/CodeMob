package com.example.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

enum class AiProvider(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val keyHint: String,
    val presetModels: List<String>
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini API",
        defaultModel = "gemini-2.5-flash",
        keyHint = "AIza...",
        presetModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash",
            "gemini-2.5-pro"
        )
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI / Compatible",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-...",
        presetModels = listOf(
            "gpt-4o-mini",
            "gpt-4.1-mini",
            "gpt-4o"
        )
    );

    companion object {
        fun fromId(id: String?): AiProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GEMINI
    }
}

data class AiConfig(
    val provider: AiProvider,
    val apiKey: String,
    val model: String,
    val baseUrl: String = ""
) {
    val isConfigured: Boolean get() = apiKey.trim().isNotEmpty()
    val effectiveModel: String
        get() = model.trim()
            .removePrefix("models/")
            .trim()
            .ifBlank { provider.defaultModel }
}

data class AiChatMessage(
    val id: Long,
    val isUser: Boolean,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ActiveCodeContext(
    val fileName: String,
    val languageName: String,
    val code: String,
    val diagnosticsSummary: String
)

data class AiStreamResult(
    val fullText: String,
    val usedModel: String,
    val fallbackNotice: String? = null
)

private class HttpApiException(
    val statusCode: Int,
    override val message: String
) : RuntimeException(message)

object AiAssistantClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    // Streaming client: fast connect, responsive per-chunk read timeout, hard call timeout
    private val streamClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // Fast lightweight client for accessory-key suggestions & model checks
    private val quickClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Streams AI chat tokens in real time via SSE for both Gemini and OpenAI-compatible APIs.
     * Automatically recovers from unavailable/mistyped Gemini model names (HTTP 404) by falling
     * back to fast production Gemini Flash models while notifying the caller.
     */
    suspend fun streamChatMessage(
        config: AiConfig,
        history: List<AiChatMessage>,
        userPrompt: String,
        activeCodeContext: ActiveCodeContext?,
        onDelta: (String) -> Unit,
        onModelFallback: ((String) -> Unit)? = null
    ): Result<AiStreamResult> = withContext(Dispatchers.IO) {
        try {
            val apiKey = config.apiKey.trim()
            require(apiKey.isNotEmpty()) { "Enter your API key in AI Settings to chat with CodeMob AI." }

            val systemPrompt = buildSystemPrompt(activeCodeContext)
            val recentHistory = history.takeLast(12)

            val result = when (config.provider) {
                AiProvider.GEMINI -> streamGeminiWithFallback(
                    requestedModel = config.effectiveModel,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    history = recentHistory,
                    userPrompt = userPrompt,
                    onDelta = onDelta,
                    onModelFallback = onModelFallback
                )
                AiProvider.OPENAI -> {
                    val text = streamOpenAiChat(
                        config = config,
                        apiKey = apiKey,
                        systemPrompt = systemPrompt,
                        history = recentHistory,
                        userPrompt = userPrompt,
                        onDelta = onDelta
                    )
                    AiStreamResult(fullText = text, usedModel = config.effectiveModel)
                }
            }
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun sendChatMessage(
        config: AiConfig,
        history: List<AiChatMessage>,
        userPrompt: String,
        activeCodeContext: ActiveCodeContext?
    ): Result<String> = streamChatMessage(
        config = config,
        history = history,
        userPrompt = userPrompt,
        activeCodeContext = activeCodeContext,
        onDelta = {}
    ).map { it.fullText }

    suspend fun suggestAccessoryKeys(
        config: AiConfig,
        languageName: String,
        codeAroundCursor: String,
        currentLinePrefix: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val apiKey = config.apiKey.trim()
            require(apiKey.isNotEmpty()) { "API key required" }

            val systemPrompt = "You are a code-editor quick-key suggestion engine. " +
                "Return ONLY a JSON array of 5 short, high-value tokens or mini-snippets (each 1 to 18 characters, no newlines) " +
                "that a mobile developer is most likely to insert next at the cursor. " +
                "Do not include explanations or markdown."

            val userPrompt = buildString {
                appendLine("Language: $languageName")
                appendLine("Current line before cursor: `$currentLinePrefix`")
                appendLine("Code context around cursor:")
                appendLine(codeAroundCursor.take(1600))
                appendLine("Respond ONLY with a JSON array of 5 strings, e.g. [\"self.\", \"return \", \"def \", \"len(\", \"range(\"].")
            }

            val raw = when (config.provider) {
                AiProvider.GEMINI -> callGeminiQuickWithFallback(
                    requestedModel = config.effectiveModel,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = 160
                )
                AiProvider.OPENAI -> callOpenAiQuick(
                    config = config,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = 160
                )
            }
            Result.success(parseSuggestedTokens(raw))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun buildSystemPrompt(activeCodeContext: ActiveCodeContext?): String = buildString {
        appendLine("You are CodeMob AI, a fast, concise, expert mobile IDE coding assistant.")
        appendLine("Give direct, accurate answers and clean fenced code blocks (```language ... ```) when writing or fixing code.")
        appendLine("Keep explanations crisp and easy to read on a phone screen.")
        if (activeCodeContext != null) {
            appendLine()
            appendLine("--- Active File Context ---")
            appendLine("File: ${activeCodeContext.fileName} (${activeCodeContext.languageName})")
            if (activeCodeContext.diagnosticsSummary.isNotBlank()) {
                appendLine("Diagnostics:\n${activeCodeContext.diagnosticsSummary}")
            }
            val trimmedCode = activeCodeContext.code.take(6000)
            appendLine("Code:\n```${activeCodeContext.languageName.lowercase()}\n$trimmedCode\n```")
        }
    }

    private suspend fun streamGeminiWithFallback(
        requestedModel: String,
        apiKey: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        userPrompt: String,
        onDelta: (String) -> Unit,
        onModelFallback: ((String) -> Unit)?
    ): AiStreamResult {
        val candidates = linkedSetOf(requestedModel, "gemini-2.5-flash", "gemini-2.0-flash").toList()
        var lastError: Throwable? = null

        for ((idx, model) in candidates.withIndex()) {
            val isFallback = idx > 0
            try {
                if (isFallback) {
                    onModelFallback?.invoke("Model '$requestedModel' unavailable — switched to '$model'")
                }
                val text = streamGeminiChat(
                    model = model,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    history = history,
                    userPrompt = userPrompt,
                    disableThinking = supportsZeroThinking(model),
                    onDelta = onDelta
                )
                val notice = if (isFallback) {
                    "Model '$requestedModel' was not found on Gemini API — auto-switched to '$model'."
                } else null
                return AiStreamResult(fullText = text, usedModel = model, fallbackNotice = notice)
            } catch (ce: CancellationException) {
                throw ce
            } catch (apiErr: HttpApiException) {
                lastError = apiErr
                // If thinkingConfig isn't accepted by this model variant, retry same model without it
                if (apiErr.statusCode == 400 && apiErr.message.contains("thinking", ignoreCase = true)) {
                    val text = streamGeminiChat(
                        model = model,
                        apiKey = apiKey,
                        systemPrompt = systemPrompt,
                        history = history,
                        userPrompt = userPrompt,
                        disableThinking = false,
                        onDelta = onDelta
                    )
                    val notice = if (isFallback) {
                        "Model '$requestedModel' was not found on Gemini API — auto-switched to '$model'."
                    } else null
                    return AiStreamResult(fullText = text, usedModel = model, fallbackNotice = notice)
                }
                // Only fall back to another model if the requested model itself is missing/unsupported (404)
                val isModelMissing = apiErr.statusCode == 404 ||
                    apiErr.message.contains("not found", ignoreCase = true) ||
                    apiErr.message.contains("not supported for generateContent", ignoreCase = true)
                if (!isModelMissing) {
                    throw apiErr
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini request failed for model '$requestedModel'.")
    }

    private fun supportsZeroThinking(model: String): Boolean {
        val m = model.lowercase()
        return m.startsWith("gemini-2.5-flash")
    }

    private suspend fun streamGeminiChat(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        userPrompt: String,
        disableThinking: Boolean,
        onDelta: (String) -> Unit
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse"

        val contents = JSONArray()
        for (msg in history) {
            if (msg.content.isBlank()) continue
            contents.put(
                JSONObject().apply {
                    put("role", if (msg.isUser) "user" else "model")
                    put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
                }
            )
        }
        contents.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }
        )

        val genConfig = JSONObject().apply {
            put("temperature", 0.4)
            put("maxOutputTokens", 2048)
            if (disableThinking) {
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
            put("generationConfig", genConfig)
        }

        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("x-goog-api-key", apiKey)
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .build()

        val call = streamClient.newCall(request)
        return executeCancellable(call) {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    val errMsg = extractJsonErrorMessage(errBody).ifBlank { "HTTP ${resp.code}" }
                    throw HttpApiException(resp.code, "Gemini API error (${resp.code}): $errMsg")
                }

                val body = resp.body ?: error("Empty response stream from Gemini API.")
                val full = StringBuilder()
                val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                val dataBuffer = StringBuilder()

                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("data:") -> {
                            dataBuffer.append(line.removePrefix("data:").trim())
                        }
                        line.isBlank() && dataBuffer.isNotEmpty() -> {
                            val chunkJson = dataBuffer.toString()
                            dataBuffer.setLength(0)
                            val delta = extractGeminiTextDelta(chunkJson)
                            if (delta.isNotEmpty()) {
                                full.append(delta)
                                onDelta(delta)
                            }
                        }
                    }
                }
                if (dataBuffer.isNotEmpty()) {
                    val delta = extractGeminiTextDelta(dataBuffer.toString())
                    if (delta.isNotEmpty()) {
                        full.append(delta)
                        onDelta(delta)
                    }
                }

                full.toString().trim().ifBlank {
                    error("Gemini returned an empty response. Try switching to gemini-2.5-flash.")
                }
            }
        }
    }

    internal fun extractGeminiTextDelta(rawJson: String): String {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed == "[DONE]") return ""
        return runCatching {
            val json = JSONObject(trimmed)
            val candidates = json.optJSONArray("candidates") ?: return@runCatching ""
            val first = candidates.optJSONObject(0) ?: return@runCatching ""
            val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return@runCatching ""
            buildString {
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    if (p.optBoolean("thought", false)) continue
                    val t = p.optString("text", "")
                    if (t.isNotEmpty()) append(t)
                }
            }
        }.getOrDefault("")
    }

    private suspend fun callGeminiQuickWithFallback(
        requestedModel: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): String {
        val candidates = linkedSetOf(requestedModel, "gemini-2.5-flash", "gemini-2.0-flash").toList()
        var lastError: Throwable? = null
        for (model in candidates) {
            try {
                return callGeminiQuick(model, apiKey, systemPrompt, userPrompt, maxTokens, supportsZeroThinking(model))
            } catch (ce: CancellationException) {
                throw ce
            } catch (apiErr: HttpApiException) {
                lastError = apiErr
                if (apiErr.statusCode == 400 && apiErr.message.contains("thinking", ignoreCase = true)) {
                    return callGeminiQuick(model, apiKey, systemPrompt, userPrompt, maxTokens, false)
                }
                if (apiErr.statusCode != 404 && !apiErr.message.contains("not found", ignoreCase = true)) {
                    throw apiErr
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini quick request failed.")
    }

    private suspend fun callGeminiQuick(
        model: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        disableThinking: Boolean
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val genConfig = JSONObject().apply {
            put("temperature", 0.2)
            put("maxOutputTokens", maxTokens)
            if (disableThinking) {
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }
        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    }
                )
            )
            put("generationConfig", genConfig)
        }
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .build()

        val call = quickClient.newCall(request)
        return executeCancellable(call) {
            call.execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = extractJsonErrorMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw HttpApiException(resp.code, "Gemini API error (${resp.code}): $errMsg")
                }
                extractGeminiTextDelta(body).trim().ifBlank { error("Empty response from Gemini API.") }
            }
        }
    }

    private suspend fun streamOpenAiChat(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        userPrompt: String,
        onDelta: (String) -> Unit
    ): String {
        val url = resolveOpenAiUrl(config.baseUrl)
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            for (msg in history) {
                if (msg.content.isBlank()) continue
                put(JSONObject().put("role", if (msg.isUser) "user" else "assistant").put("content", msg.content))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }
        val payload = JSONObject().apply {
            put("model", config.effectiveModel)
            put("messages", messages)
            put("temperature", 0.4)
            put("max_tokens", 2048)
            put("stream", true)
        }
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .build()

        val call = streamClient.newCall(request)
        return executeCancellable(call) {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    val errMsg = extractJsonErrorMessage(errBody).ifBlank { "HTTP ${resp.code}" }
                    throw HttpApiException(resp.code, "AI API error (${resp.code}): $errMsg")
                }

                val contentType = resp.header("Content-Type").orEmpty()
                val body = resp.body ?: error("Empty response from AI provider.")

                // Fallback if a custom OpenAI-compatible proxy ignores stream=true and returns plain JSON
                if (contentType.contains("application/json", ignoreCase = true)) {
                    val raw = body.string()
                    val text = extractOpenAiFullContent(raw)
                    if (text.isNotEmpty()) {
                        onDelta(text)
                        return@use text
                    }
                    error("Empty response from AI provider.")
                }

                val full = StringBuilder()
                val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = extractOpenAiStreamDelta(data)
                    if (delta.isNotEmpty()) {
                        full.append(delta)
                        onDelta(delta)
                    }
                }
                full.toString().trim().ifBlank { error("Empty response from AI provider.") }
            }
        }
    }

    private suspend fun callOpenAiQuick(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): String {
        val url = resolveOpenAiUrl(config.baseUrl)
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }
        val payload = JSONObject().apply {
            put("model", config.effectiveModel)
            put("messages", messages)
            put("temperature", 0.2)
            put("max_tokens", maxTokens)
        }
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .build()

        val call = quickClient.newCall(request)
        return executeCancellable(call) {
            call.execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = extractJsonErrorMessage(body).ifBlank { "HTTP ${resp.code}" }
                    throw HttpApiException(resp.code, "AI API error (${resp.code}): $errMsg")
                }
                extractOpenAiFullContent(body).ifBlank { error("Empty response from AI provider.") }
            }
        }
    }

    private fun resolveOpenAiUrl(rawBaseUrl: String): String {
        val rawBase = rawBaseUrl.trim().trimEnd('/')
        val url = when {
            rawBase.isEmpty() -> "https://api.openai.com/v1/chat/completions"
            rawBase.endsWith("/chat/completions") -> rawBase
            rawBase.endsWith("/v1") -> "$rawBase/chat/completions"
            else -> "$rawBase/v1/chat/completions"
        }
        require(url.startsWith("https://", ignoreCase = true)) {
            "Custom AI endpoint must use HTTPS."
        }
        return url
    }

    internal fun extractOpenAiStreamDelta(rawJson: String): String {
        if (rawJson.isBlank() || rawJson == "[DONE]") return ""
        return runCatching {
            val json = JSONObject(rawJson)
            val choices = json.optJSONArray("choices") ?: return@runCatching ""
            val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: return@runCatching ""
            if (delta.isNull("content")) "" else delta.optString("content", "")
        }.getOrDefault("")
    }

    private fun extractOpenAiFullContent(rawJson: String): String {
        return runCatching {
            val json = JSONObject(rawJson)
            json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                .orEmpty()
                .trim()
        }.getOrDefault("")
    }

    private fun extractJsonErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed).optJSONObject(0)?.optJSONObject("error")?.optString("message").orEmpty()
            } else {
                JSONObject(trimmed).optJSONObject("error")?.optString("message").orEmpty()
            }
        }.getOrDefault("")
    }

    private suspend fun <T> executeCancellable(call: Call, block: suspend () -> T): T {
        val job = currentCoroutineContext()[Job]
        val handle = job?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }
        return try {
            block()
        } finally {
            handle?.dispose()
        }
    }

    internal fun parseSuggestedTokens(raw: String): List<String> {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start >= 0 && end > start) {
            val arrJson = cleaned.substring(start, end + 1)
            runCatching {
                val arr = JSONArray(arrJson)
                val out = linkedSetOf<String>()
                for (i in 0 until arr.length()) {
                    val token = arr.optString(i, "")
                        .replace("\n", "")
                        .replace("\r", "")
                        .trim()
                    if (token.isNotEmpty() && token.length <= 22) {
                        out.add(token)
                    }
                    if (out.size >= 6) break
                }
                if (out.isNotEmpty()) return out.toList()
            }

            // Pure-Kotlin JSON string array fallback (also supports local JVM tests where org.json is stubbed)
            val fallback = linkedSetOf<String>()
            val stringRegex = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")
            for (match in stringRegex.findAll(arrJson)) {
                val unescaped = match.groupValues[1]
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .replace("\\n", "")
                    .replace("\\r", "")
                    .replace("\\t", "")
                    .trim()
                if (unescaped.isNotEmpty() && unescaped.length <= 22) {
                    fallback.add(unescaped)
                }
                if (fallback.size >= 6) break
            }
            if (fallback.isNotEmpty()) return fallback.toList()
        }
        return emptyList()
    }
}
