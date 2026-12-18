package com.viralintelligence.os.data

import android.content.ContentResolver
import android.net.Uri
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

    /** Small requests. Retries up to 3 times on network errors and 502/503/504. */
    private fun call(method: String, url: String, token: String, readTimeoutMs: Int): Pair<Int, String> {
        var last: Exception? = null
        for (attempt in 0 until 3) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.requestMethod = method
                    c.connectTimeout = 90_000
                    c.readTimeout = readTimeoutMs
                    c.setRequestProperty("Authorization", "Bearer $token")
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
        val (code, text) = call("GET", url, bearer(s), 60_000)
        if (code !in 200..299) throw ApiException(detail(code, text))
        return JSONObject(text).optString("message", "OK")
    }

    /** Streams the file from storage (never loads it fully into memory). */
    private fun upload(
        url: String, token: String, cr: ContentResolver, uri: Uri, mime: String, size: Long
    ): String {
        var last: Exception? = null
        for (attempt in 0 until 2) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.requestMethod = "POST"
                    c.connectTimeout = 90_000
                    c.readTimeout = 600_000
                    c.setRequestProperty("Authorization", "Bearer $token")
                    c.setRequestProperty("Content-Type", mime)
                    c.doOutput = true
                    if (size > 0) c.setFixedLengthStreamingMode(size)
                    else c.setChunkedStreamingMode(64 * 1024)
                    val input = cr.openInputStream(uri)
                        ?: throw ApiException("Cannot open the selected video")
                    input.use { i -> c.outputStream.use { o -> i.copyTo(o, 64 * 1024) } }
                    val code = c.responseCode
                    val text = (if (code >= 400) c.errorStream else c.inputStream)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                    if (code !in 200..299) throw ApiException(detail(code, text))
                    return JSONObject(text).getString("job_id")
                } finally {
                    c.disconnect()
                }
            } catch (e: IOException) {
                last = e
                if (attempt < 1) Thread.sleep(3000)
            }
        }
        throw ApiException("Upload failed: ${last?.message ?: "network error"}")
    }

    fun analyze(
        s: SettingsStore,
        cr: ContentResolver,
        uri: Uri,
        mime: String,
        size: Long,
        onProgress: (String) -> Unit
    ): AnalyzeOut {
        val base = baseUrl(s)
        val token = bearer(s)

        onProgress("Waking up the server (free servers can take up to a minute)...")
        val (hc, ht) = call("GET", "$base/health", token, 120_000)
        if (hc !in 200..299) throw ApiException(detail(hc, ht))

        onProgress("Uploading video to your backend...")
        val jobId = upload(
            "$base/analyze?model=${enc(s.model)}&mime=${enc(mime)}", token, cr, uri, mime, size
        )

        val deadline = System.currentTimeMillis() + 20 * 60 * 1000
        while (true) {
            if (System.currentTimeMillis() > deadline) throw ApiException("Timed out waiting for the analysis")
            Thread.sleep(4000)
            val (code, text) = call("GET", "$base/jobs/$jobId", token, 60_000)
            if (code == 404) throw ApiException("Server lost the job (it may have restarted). Please try again.")
            if (code !in 200..299) throw ApiException(detail(code, text))
            val o = JSONObject(text)
            when (o.optString("status")) {
                "done" -> {
                    val usage = o.optJSONObject("usage")
                    return AnalyzeOut(
                        resultJson = o.getJSONObject("result").toString(),
                        model = o.optString("model", s.model),
                        inTokens = usage?.optInt("input_tokens", 0) ?: 0,
                        outTokens = usage?.optInt("output_tokens", 0) ?: 0
                    )
                }
                "failed" -> throw ApiException(o.optString("error", "Analysis failed"))
                "uploading" -> onProgress("Server is sending the video to Gemini...")
                "processing" -> onProgress("Gemini is processing the video file...")
                "analyzing" -> onProgress("Gemini is analyzing the video...")
                else -> onProgress("Queued on server...")
            }
        }
    }
}
