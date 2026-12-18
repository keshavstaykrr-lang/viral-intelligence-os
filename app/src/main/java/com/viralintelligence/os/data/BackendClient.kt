package com.viralintelligence.os.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(message: String) : Exception(message)

data class AnalyzeOut(
    val resultJson: String,
    val model: String,
    val inTokens: Int,
    val outTokens: Int
)

object BackendClient {

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun baseUrl(s: SettingsStore): String {
        val b = s.backendUrl.trim().trimEnd('/')
        if (b.isEmpty()) throw ApiException("Backend URL is empty. Set it in API Settings.")
        return b
    }

    private fun bearer(s: SettingsStore): String {
        val t = s.authToken
        if (t.isEmpty()) throw ApiException("Auth token is empty. Set it in API Settings.")
        return t
    }

    private fun detail(code: Int, text: String): String {
        val d = try {
            JSONObject(text).optString("detail", "")
        } catch (e: Exception) {
            ""
        }
        return when {
            d.isNotEmpty() -> "HTTP $code: $d"
            text.isNotBlank() -> "HTTP $code: ${text.take(200)}"
            else -> "HTTP $code"
        }
    }

    /** Retries up to 3 times on network errors and 502/503/504 (free servers wake up slowly). */
    private fun call(
        method: String,
        url: String,
        token: String,
        body: ByteArray?,
        contentType: String?,
        readTimeoutMs: Int
    ): Pair<Int, String> {
        var last: Exception? = null
        for (attempt in 0 until 3) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.requestMethod = method
                    c.connectTimeout = 90_000
                    c.readTimeout = readTimeoutMs
                    c.setRequestProperty("Authorization", "Bearer $token")
                    if (body != null) {
                        c.doOutput = true
                        c.setRequestProperty("Content-Type", contentType ?: "application/octet-stream")
                        c.setFixedLengthStreamingMode(body.size)
                        c.outputStream.use { it.write(body) }
                    }
                    val code = c.responseCode
                    val stream = if (code >= 400) c.errorStream else c.inputStream
                    val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                    if ((code == 502 || code == 503 || code == 504) && attempt < 2) {
                        Thread.sleep(4000)
                        continue
                    }
                    return Pair(code, text)
                } finally {
                    c.disconnect()
                }
            } catch (e: IOException) {
                last = e
                if (attempt < 2) Thread.sleep(4000)
            }
        }
        throw ApiException("Could not reach backend: ${last?.message ?: "unknown error"}")
    }

    fun geminiCheck(s: SettingsStore): String {
        val url = "${baseUrl(s)}/gemini/check?model=${enc(s.model)}"
        val (code, text) = call("GET", url, bearer(s), null, null, 60_000)
        if (code !in 200..299) throw ApiException(detail(code, text))
        return JSONObject(text).optString("message", "OK")
    }

    fun analyze(s: SettingsStore, bytes: ByteArray, mime: String): AnalyzeOut {
        val url = "${baseUrl(s)}/analyze?model=${enc(s.model)}&mime=${enc(mime)}"
        val (code, text) = call("POST", url, bearer(s), bytes, mime, 300_000)
        if (code !in 200..299) throw ApiException(detail(code, text))
        val o = JSONObject(text)
        val usage = o.optJSONObject("usage")
        return AnalyzeOut(
            resultJson = o.getJSONObject("result").toString(),
            model = o.optString("model", s.model),
            inTokens = usage?.optInt("input_tokens", 0) ?: 0,
            outTokens = usage?.optInt("output_tokens", 0) ?: 0
        )
    }
}
