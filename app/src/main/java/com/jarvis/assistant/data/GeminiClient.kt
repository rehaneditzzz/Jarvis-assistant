package com.jarvis.assistant.data

import android.os.Handler
import android.os.Looper
import com.jarvis.assistant.domain.IntentSchemas
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class GeminiResult(
    val functionCall: String? = null,
    val args: Map<String, Any?> = emptyMap(),
    val text: String? = null,
    val error: String? = null
)

/**
 * Google Gemini client — MULTIPLE free keys support karta hai.
 * Ek key ka quota (429) khatm ho to khud agle key par switch kar jata hai,
 * user ko kabhi "limit khatam" sunne ko nahi milega.
 */
class GeminiClient(private val apiKeys: List<String>) {
    constructor(singleKey: String) : this(
        singleKey.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    fun ask(prompt: String, onResult: (GeminiResult) -> Unit) {
        executor.execute {
            val keys = if (apiKeys.isEmpty()) listOf("") else apiKeys
            var lastError: String? = "QUOTA: no key"
            for ((index, key) in keys.withIndex()) {
                try {
                    val (code, raw) = requestOnce(key, prompt)
                    when {
                        code == 429 -> {
                            lastError = "QUOTA: rate limit"
                            if (index < keys.size - 1) continue // agle key par try karo
                        }
                        code in 200..299 -> {
                            val result = parse(raw)
                            handler.post { onResult(result) }
                            return@execute
                        }
                        code == 403 || code == 401 || code == 400 -> {
                            lastError = "HTTP $code: $raw"
                            if (index < keys.size - 1) continue // kharab key skip karo
                        }
                        else -> {
                            lastError = "HTTP $code: $raw"
                        }
                    }
                } catch (e: Exception) {
                    lastError = e.message ?: "network error"
                    break
                }
            }
            val err = lastError ?: "QUOTA exhausted"
            handler.post { onResult(GeminiResult(error = err)) }
        }
    }

    private fun requestOnce(apiKey: String, prompt: String): Pair<Int, String> {
        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/" +
                    "gemini-2.0-flash:generateContent?key=$apiKey"
        )
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        val body = buildBody(prompt)
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val raw = if (code in 200..299) {
            conn.inputStream.bufferedReader().readText()
        } else {
            conn.errorStream?.bufferedReader()?.readText() ?: "HTTP $code"
        }
        return code to raw
    }

    private fun buildBody(prompt: String): String {
        val system = ("You are Jarvis, an advanced on-device voice assistant. "
                + "Understand the user's spoken command (which may be in English, Hindi, or Hinglish) "
                + "and respond with the single most appropriate function call. "
                + "Use ONLY the provided functions. For general questions, facts, or chitchat, "
                + "return a short spoken answer as text instead of a function call. "
                + "Keep all replies concise and natural for text-to-speech. "
                + "Speak like a polite British butler assistant, addressing the user as 'sir' occasionally.")
        val content = JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        }
        return JSONObject().apply {
            put("systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            put("contents", JSONArray().put(content))
            put("tools", JSONArray().put(
                JSONObject().put("functionDeclarations", JSONArray(IntentSchemas.toJson()))))
            put("generationConfig",
                JSONObject().put("maxOutputTokens", 256).put("temperature", 0.2))
        }.toString()
    }

    private fun parse(raw: String): GeminiResult {
        return try {
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates") ?: return GeminiResult(error = "no candidates")
            if (candidates.length() == 0) return GeminiResult(error = "empty response")
            val content = candidates.getJSONObject(0).optJSONObject("content")
                ?: return GeminiResult(error = "no content")
            val parts = content.optJSONArray("parts") ?: JSONArray()
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.has("functionCall")) {
                    val fc = part.getJSONObject("functionCall")
                    val name = fc.optString("name")
                    val argsObj = fc.optJSONObject("args") ?: JSONObject()
                    val args = mutableMapOf<String, Any?>()
                    argsObj.keys().forEach { k -> args[k] = argsObj.opt(k) }
                    return GeminiResult(functionCall = name, args = args)
                }
                if (part.has("text")) {
                    val t = part.getString("text").trim()
                    if (t.isNotEmpty()) return GeminiResult(text = t)
                }
            }
            GeminiResult(error = "no actionable output")
        } catch (e: Exception) {
            GeminiResult(error = e.message ?: "parse error")
        }
    }
}
