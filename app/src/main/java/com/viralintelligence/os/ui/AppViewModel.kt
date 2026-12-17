package com.viralintelligence.os.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.viralintelligence.os.data.AppDatabase
import com.viralintelligence.os.data.SavedReel
import com.viralintelligence.os.data.SettingsStore
import com.viralintelligence.os.data.WatchItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

sealed class ConnState {
    object Idle : ConnState()
    object Testing : ConnState()
    data class Ok(val msg: String) : ConnState()
    data class Failed(val msg: String) : ConnState()
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, AppDatabase::class.java, "viral_os.db").build()
    val settings = SettingsStore(app)

    val reels: StateFlow<List<SavedReel>> = db.reelDao().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val watch: StateFlow<List<WatchItem>> = db.watchDao().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingUrl = MutableStateFlow<String?>(null)
    val selectedVideo = MutableStateFlow<Uri?>(null)
    val conn = MutableStateFlow<ConnState>(ConnState.Idle)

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
                c.connectTimeout = 8000
                c.readTimeout = 8000
                val code = c.responseCode
                c.disconnect()
                if (code in 200..299) ConnState.Ok("Backend /health answered HTTP $code")
                else ConnState.Failed("Backend answered HTTP $code")
            } catch (e: Exception) {
                ConnState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }
}
