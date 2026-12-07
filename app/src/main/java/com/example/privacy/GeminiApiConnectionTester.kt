package com.example.privacy

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiApiConnectionTester {
    fun test(apiKey: String, model: String = "gemini-2.5-flash"): Result<String> = runCatching {
        val text = request(apiKey, model, "Reply with OK only.", jsonResponse = false)
        check(text.isNotBlank()) { "Gemini returned an empty response." }
        "Connected: $model"
    }

    fun generateJson(context: Context, prompt: String): String {
        val key = GeminiApiKeyStore(context).read()
            ?: throw IllegalStateException("No Gemini API key is configured.")
        val model = context.getSharedPreferences("rz_ai_settings", Context.MODE_PRIVATE)
            .getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
        return request(key, model, "$prompt\nReturn only valid JSON matching the requested fields.", jsonResponse = true)
    }

    private fun request(apiKey: String, model: String, prompt: String, jsonResponse: Boolean): String {
        require(apiKey.isNotBlank()) { "API key is empty." }
        require(model.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid model name." }
        val connection = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        ).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", apiKey)
            val payload = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put(
                    "parts", JSONArray().put(JSONObject().put("text", prompt))
                )))
            if (jsonResponse) payload.put("generationConfig",
                JSONObject().put("responseMimeType", "application/json"))
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException(
                    "Gemini API returned HTTP $code. Check the key, API access, quota, and model name."
                )
            }
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val candidates = JSONObject(response).optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini response did not contain candidates.")
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IllegalStateException("Gemini response did not contain text.")
            return parts.optJSONObject(0)?.optString("text").orEmpty().also {
                if (it.isBlank()) throw IllegalStateException("Gemini returned empty text.")
            }
        } finally {
            connection.disconnect()
        }
    }
}
