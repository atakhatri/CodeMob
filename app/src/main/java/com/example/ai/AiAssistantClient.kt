package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class AiProvider(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val keyHint: String
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini API",
        defaultModel = "gemini-2.5-flash",
        keyHint = "AIza..."
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI / Compatible",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-..."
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
    val effectiveModel: String get() = model.trim().ifBlank { provider.defaultModel }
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

object AiAssistantClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun sendChatMessage(
        config: AiConfig,
        history: List<AiChatMessage>,
        userPrompt: String,
        activeCodeContext: ActiveCodeContext?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = config.apiKey.trim()
            require(apiKey.isNotEmpty()) { "Enter your API key in AI Settings to chat with CodeMob AI." }

            val systemPrompt = buildString {
                appendLine("You are CodeMob AI, a concise, expert mobile IDE coding assistant.")
                appendLine("Give clear, accurate explanations and clean fenced code blocks (```language ... ```) when writing or fixing code.")
                appendLine("Keep responses focused and readable on a mobile screen.")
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

            val recentHistory = history.takeLast(12)
            when (config.provider) {
                AiProvider.GEMINI -> callGeminiChat(config, apiKey, systemPrompt, recentHistory, userPrompt)
                AiProvider.OPENAI -> callOpenAiChat(config, apiKey, systemPrompt, recentHistory, userPrompt)
            }
        }
    }

    suspend fun suggestAccessoryKeys(
        config: AiConfig,
        languageName: String,
        codeAroundCursor: String,
        currentLinePrefix: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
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
                AiProvider.GEMINI -> callGeminiSingle(config, apiKey, systemPrompt, userPrompt, maxTokens = 160)
                AiProvider.OPENAI -> callOpenAiSingle(config, apiKey, systemPrompt, userPrompt, maxTokens = 160)
            }
            parseSuggestedTokens(raw)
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

    private fun callGeminiChat(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        userPrompt: String
    ): String {
        val model = config.effectiveModel
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        val contents = JSONArray()
        for (msg in history) {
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

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.4)
                    put("maxOutputTokens", 1400)
                }
            )
        }

        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .build()

        return executeAndExtractGemini(request)
    }

    private fun callGeminiSingle(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): String {
        val model = config.effectiveModel
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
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
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.2)
                    put("maxOutputTokens", maxTokens)
                }
            )
        }
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .build()
        return executeAndExtractGemini(request)
    }

    private fun executeAndExtractGemini(request: Request): String {
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { "HTTP ${resp.code}" }
                error("Gemini API error: $errMsg")
            }
            val json = JSONObject(body)
            val candidates = json.optJSONArray("candidates")
            val first = candidates?.optJSONObject(0)
            val parts = first?.optJSONObject("content")?.optJSONArray("parts")
            val text = buildString {
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
                    }
                }
            }.trim()
            return text.ifBlank { error("Empty response from Gemini API.") }
        }
    }

    private fun callOpenAiChat(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        userPrompt: String
    ): String {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            for (msg in history) {
                put(JSONObject().put("role", if (msg.isUser) "user" else "assistant").put("content", msg.content))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }
        return executeOpenAi(config, apiKey, messages, maxTokens = 1400, temperature = 0.4)
    }

    private fun callOpenAiSingle(
        config: AiConfig,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): String {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }
        return executeOpenAi(config, apiKey, messages, maxTokens = maxTokens, temperature = 0.2)
    }

    private fun executeOpenAi(
        config: AiConfig,
        apiKey: String,
        messages: JSONArray,
        maxTokens: Int,
        temperature: Double
    ): String {
        val rawBase = config.baseUrl.trim().trimEnd('/')
        val url = when {
            rawBase.isEmpty() -> "https://api.openai.com/v1/chat/completions"
            rawBase.endsWith("/chat/completions") -> rawBase
            rawBase.endsWith("/v1") -> "$rawBase/chat/completions"
            else -> "$rawBase/v1/chat/completions"
        }
        require(url.startsWith("https://", ignoreCase = true)) {
            "Custom AI endpoint must use HTTPS."
        }

        val payload = JSONObject().apply {
            put("model", config.effectiveModel)
            put("messages", messages)
            put("temperature", temperature)
            put("max_tokens", maxTokens)
        }

        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { "HTTP ${resp.code}" }
                error("AI API error: $errMsg")
            }
            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
            val content = choices?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                .orEmpty()
                .trim()
            return content.ifBlank { error("Empty response from AI provider.") }
        }
    }
}
