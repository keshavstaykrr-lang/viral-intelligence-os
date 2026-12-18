package com.viralintelligence.os.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.viralintelligence.os.data.AnalysisRecord
import com.viralintelligence.os.data.ApiException
import com.viralintelligence.os.data.AppDatabase
import com.viralintelligence.os.data.BackendClient
import com.viralintelligence.os.data.MIGRATION_1_2
import com.viralintelligence.os.data.SavedReel
import com.viralintelligence.os.data.SettingsStore
import com.viralintelligence.os.data.WatchItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class ConnState {
    object Idle : ConnState()
    object Testing : ConnState()
    data class Ok(val msg: String) : ConnState()
    data class Failed(val msg: String) : ConnState()
}

sealed class AnalyzeState {
    object Idle : AnalyzeState()
    data class Running(val msg: String) : AnalyzeState()
    data class Done(val id: Long) : AnalyzeState()
    data class Failed(val msg: String) : AnalyzeState()
}

private const val MAX_VIDEO_BYTES = 14 * 1024 * 1024

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, AppDatabase::class.java, "viral_os.db")
        .addMigrations(MIGRATION_1_2)
        .build()
    val settings = SettingsStore(app)

    val reels: StateFlow<List<SavedReel>> = db.reelDao().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val watch: StateFlow<List<WatchItem>> = db.watchDao().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val analyses: StateFlow<List<AnalysisRecord>> = db.analysisDao().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingUrl = MutableStateFlow<String?>(null)
    val selectedVideo = MutableStateFlow<Uri?>(null)
    val conn = MutableStateFlow<ConnState>(ConnState.Idle)
    val geminiState = MutableStateFlow<ConnState>(ConnState.Idle)
    val analyzeState = MutableStateFlow<AnalyzeState>(AnalyzeState.Idle)

    private val reelRegex = Regex(
        "^https?://(www\\.)?instagram\\.com/(reel|reels|p|tv)/[A-Za-z0-9_-]+.*$",
        RegexOption.IGNORE_CASE
    )

    /** Returns an error message, or null on success. */
    fun addReel(url: String, note: String): String? {
        val u = url.trim()
        if (!reelRegex.matches(u)) return "Not a valid Instagram Reel/post URL"
        if (reels.value.any { it.url == u }) return "This URL is already saved"
        viewModelScope.launch { db.reelDao().insert(SavedReel(url = u, note = note.trim())) }
        return null
    }

    fun deleteReel(id: Long) {
        viewModelScope.launch { db.reelDao().delete(id) }
    }

    fun clearReels() {
        viewModelScope.launch { db.reelDao().clear() }
    }

    /** Returns an error message, or null on success. */
    fun addWatch(kind: String, value: String): String? {
        val v = value.trim()
        if (v.isEmpty()) return "Enter a value"
        if (watch.value.any { it.kind == kind && it.value.equals(v, true) }) return "Already in watchlist"
        viewModelScope.launch { db.watchDao().insert(WatchItem(kind = kind, value = v)) }
        return null
    }

    fun deleteWatch(id: Long) {
        viewModelScope.launch { db.watchDao().delete(id) }
    }

    fun clearWatch() {
        viewModelScope.launch { db.watchDao().clear() }
    }

    fun deleteAnalysis(id: Long) {
        viewModelScope.launch { db.analysisDao().delete(id) }
    }

    fun clearAnalyses() {
        viewModelScope.launch { db.analysisDao().clear() }
    }

    fun resetAnalyze() {
        if (analyzeState.value !is AnalyzeState.Running) analyzeState.value = AnalyzeState.Idle
    }

    fun testConnection() {
        val base = settings.backendUrl.trim().trimEnd('/')
        if (base.isEmpty()) {
            conn.value = ConnState.Failed("Backend URL is empty. Set it in API Settings.")
            return
        }
        conn.value = ConnState.Testing
        viewModelScope.launch(Dispatchers.IO) {
            conn.value = try {
                val c = URL("$base/health").openConnection() as HttpURLConnection
                c.connectTimeout = 90_000
                c.readTimeout = 90_000
                val code = c.responseCode
                c.disconnect()
                if (code in 200..299) ConnState.Ok("Backend /health answered HTTP $code")
                else ConnState.Failed("Backend answered HTTP $code")
            } catch (e: Exception) {
                ConnState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun testGemini() {
        geminiState.value = ConnState.Testing
        viewModelScope.launch(Dispatchers.IO) {
            geminiState.value = try {
                ConnState.Ok(BackendClient.geminiCheck(settings))
            } catch (e: Exception) {
                ConnState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun fileName(uri: Uri): String {
        try {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (n >= 0) c.getString(n)?.let { return it }
                }
            }
        } catch (_: Exception) {
        }
        return "video"
    }

    private fun readLimited(cr: ContentResolver, uri: Uri): ByteArray {
        val input = cr.openInputStream(uri) ?: throw ApiException("Cannot open the selected video")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_VIDEO_BYTES) {
                    throw ApiException("Video is larger than 14 MB. Pick a shorter or compressed video.")
                }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    fun analyzeSelected() {
        val uri = selectedVideo.value
        if (uri == null) {
            analyzeState.value = AnalyzeState.Failed("No video selected")
            return
        }
        if (analyzeState.value is AnalyzeState.Running) return
        analyzeState.value = AnalyzeState.Running("Reading video...")
        viewModelScope.launch(Dispatchers.IO) {
            analyzeState.value = try {
                val cr = getApplication<Application>().contentResolver
                val mime = cr.getType(uri) ?: "video/mp4"
                val name = fileName(uri)
                val bytes = readLimited(cr, uri)
                analyzeState.value = AnalyzeState.Running(
                    "Uploading and analyzing. If the server was asleep this can take 1-2 minutes."
                )
                val out = BackendClient.analyze(settings, bytes, mime)
                val id = db.analysisDao().insert(
                    AnalysisRecord(
                        fileName = name,
                        model = out.model,
                        resultJson = out.resultJson,
                        inputTokens = out.inTokens,
                        outputTokens = out.outTokens
                    )
                )
                AnalyzeState.Done(id)
            } catch (e: Exception) {
                AnalyzeState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }
}
