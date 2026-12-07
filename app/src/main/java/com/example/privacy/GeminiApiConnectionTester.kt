package com.example.privacy

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiApiConnectionTester {
    /** User-initiated connectivity check; no audio, lyrics, or personal data are sent. */
    fun test(apiKey: String, model: String = "gemini-2.5-flash"): Result<String> {
        if (apiKey.isBlank()) return Result.failure(IllegalArgumentException("API key is empty."))
        if (!model.matches(Regex("[A-Za-z0-9._-]+"))) {
            return Result.failure(IllegalArgumentException("Invalid model name."))
        }
        val connection = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        ).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", "Reply with OK only.")
                ))
            )).toString()
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code in 200..299) Result.success("Connected: $model (HTTP $code)")
            else Result.failure(IllegalStateException(
                "Gemini API returned HTTP $code. Check the key, API access, quota, and model name."
            ))
        } catch (error: Exception) {
            Result.failure(IllegalStateException(
                "Connection failed: ${error.javaClass.simpleName}. Check internet access and try again."
            ))
        } finally {
            connection.disconnect()
        }
    }
}
