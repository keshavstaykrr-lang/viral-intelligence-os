@file:OptIn(ExperimentalMaterial3Api::class)

package com.viralintelligence.os.ui

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- shared building blocks ----------

@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    scroll: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = Navy,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Navy,
                    titleContentColor = TextMain,
                    navigationIconContentColor = TextMain
                )
            )
        }
    ) { pad ->
        val base = Modifier.fillMaxSize().padding(pad).padding(16.dp)
        Column(
            modifier = if (scroll) base.verticalScroll(rememberScrollState()) else base,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBg)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

private fun fmt(ts: Long): String =
    SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date(ts))

// ---------- splash + dashboard ----------

@Composable
fun SplashScreen(onDone: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1200)
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Navy, Color(0xFF1A1245)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("VIRAL", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = Electric)
            Text("INTELLIGENCE OS", fontSize = 18.sp, letterSpacing = 4.sp, color = Violet)
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(color = Electric)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBg)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Electric)
            Text(label, fontSize = 12.sp, color = Muted)
        }
    }
}

@Composable
fun DashboardScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val reels by vm.reels.collectAsState()
    val watch by vm.watch.collectAsState()
    val conn by vm.conn.collectAsState()
    val backend = when (conn) {
        is ConnState.Ok -> "Online"
        is ConnState.Failed -> "Offline"
        is ConnState.Testing -> "Testing"
        is ConnState.Idle -> if (vm.settings.backendUrl.isBlank()) "Not set" else "Untested"
    }
    Column(
        Modifier.fillMaxSize().background(Navy).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Viral Intelligence OS", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Saved reels", reels.size.toString(), Modifier.weight(1f))
            Stat("Watchlist", watch.size.toString(), Modifier.weight(1f))
            Stat("Backend", backend, Modifier.weight(1f))
        }
        Text("Modules", color = Muted)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            gridItems(DESTS) { d ->
                Card(
                    onClick = { onOpen(d.route) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = PanelBg)
                ) {
                    Column(Modifier.padding(14.dp).heightIn(min = 76.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(d.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (d.step.isEmpty()) "Ready" else "Not yet: ${d.step}",
                            fontSize = 12.sp,
                            color = if (d.step.isEmpty()) Good else Muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PendingScreen(d: Dest, onBack: () -> Unit) {
    Page(d.title, onBack, scroll = true) {
        Panel {
            Text(d.blurb)
            Text("Status: not implemented yet", color = Bad, fontWeight = FontWeight.SemiBold)
            Text("Needs: ${d.needs}", color = Muted)
            Text("Planned in: ${d.step}", color = Muted)
        }
        Panel {
            Text("This screen shows no data on purpose. No numbers are displayed until a real source exists.", color = Muted)
        }
    }
}

// ---------- reel analyzer, upload, preview ----------

@Composable
fun ReelAnalyzerScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val pending by vm.pendingUrl.collectAsState()
    var url by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pending) {
        pending?.let {
            url = it
            vm.pendingUrl.value = null
        }
    }

    Page("Instagram Reel Analyzer", onBack, scroll = true) {
        Panel {
            Text("Paste a Reel URL, or share one from Instagram to this app.")
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; error = null; info = null },
                label = { Text("Reel URL") },
                singleLine = true,
                isError = error != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { Text(it, color = Bad) }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (optional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                val e = vm.addReel(url, note)
                if (e == null) {
                    url = ""; note = ""; info = "Saved locally."
                } else {
                    error = e; info = null
                }
            }) { Text("Validate and save") }
            info?.let { Text(it, color = Good) }
        }
        Panel {
            Text("AI analysis", fontWeight = FontWeight.SemiBold)
            Text(
                "Not available yet. It needs the backend and Gemini (Steps 2-3). " +
                    "Links are only validated and stored on this phone. The app does not download or scrape Instagram.",
                color = Muted
            )
            Button(onClick = { onOpen("saved") }) { Text("Open saved reels") }
            OutlinedButton(onClick = { onOpen("video_upload") }) { Text("Upload a video instead") }
        }
    }
}

@Composable
private fun rememberFileInfo(uri: Uri?): String {
    val ctx = LocalContext.current
    return remember(uri) {
        if (uri == null) return@remember ""
        var name = "unknown"
        var size = -1L
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) name = c.getString(n) ?: name
                    if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                }
            }
        } catch (_: Exception) {
        }
        val mb = if (size >= 0) String.format(Locale.US, "%.1f MB", size / 1048576.0) else "size unknown"
        "$name ($mb)"
    }
}

@Composable
fun VideoUploadScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val uri by vm.selectedVideo.collectAsState()
    val info = rememberFileInfo(uri)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) vm.selectedVideo.value = u
    }
    Page("Video Upload", onBack, scroll = true) {
        Panel {
            Text("Pick a video from your phone. No storage permission is needed.")
            Button(onClick = { picker.launch("video/*") }) { Text("Choose video") }
        }
        if (uri != null) {
            Panel {
                Text("Selected", fontWeight = FontWeight.SemiBold)
                Text(info, color = Muted)
                Button(onClick = { onOpen("video_preview") }) { Text("Preview") }
                OutlinedButton(onClick = { vm.selectedVideo.value = null }) { Text("Clear selection") }
                Text("AI analysis of this video is not available yet (needs backend, Steps 2-3).", color = Muted)
            }
        }
    }
}

@Composable
fun VideoPreviewScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val uri by vm.selectedVideo.collectAsState()
    val info = rememberFileInfo(uri)
    Page("Video Preview", onBack, scroll = true) {
        val u = uri
        if (u == null) {
            Panel {
                Text("No video selected yet.")
                Button(onClick = { onOpen("video_upload") }) { Text("Choose a video") }
            }
        } else {
            Panel {
                Text(info, color = Muted)
                AndroidView(
                    factory = { ctx ->
                        val v = VideoView(ctx)
                        val mc = MediaController(ctx)
                        mc.setAnchorView(v)
                        v.setMediaController(mc)
                        v.setVideoURI(u)
                        v.setOnPreparedListener { it.start() }
                        v
                    },
                    modifier = Modifier.fillMaxWidth().height(420.dp)
                )
            }
        }
    }
}

// ---------- saved reels + watchlist ----------

@Composable
fun SavedReelsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val reels by vm.reels.collectAsState()
    val uriHandler = LocalUriHandler.current
    var openError by remember { mutableStateOf<String?>(null) }
    Page("Saved Reels", onBack) {
        openError?.let { Text(it, color = Bad) }
        if (reels.isEmpty()) {
            Panel { Text("Nothing saved yet. Add a Reel URL in Reel Analyzer.", color = Muted) }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(reels, key = { it.id }) { r ->
                    Panel {
                        Text(r.url, fontSize = 13.sp)
                        if (r.note.isNotEmpty()) Text(r.note, color = Muted)
                        Text(fmt(r.createdAt), fontSize = 12.sp, color = Muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                try { uriHandler.openUri(r.url); openError = null }
                                catch (e: Exception) { openError = "No app can open this link" }
                            }) { Text("Open") }
                            OutlinedButton(onClick = { vm.deleteReel(r.id) }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchlistScreen(vm: AppViewModel, onBack: () -> Unit) {
    val items by vm.watch.collectAsState()
    val kinds = listOf("Hashtag", "Creator", "Keyword")
    var kind by remember { mutableStateOf(kinds[0]) }
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Page("Watchlist", onBack) {
        Panel {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { k ->
                    FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k) })
                }
            }
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; error = null },
                label = { Text(kind) },
                singleLine = true,
                isError = error != null,
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { Text(it, color = Bad) }
            Button(onClick = {
                val e = vm.addWatch(kind, value)
                if (e == null) value = "" else error = e
            }) { Text("Add") }
            Text("Live tracking needs the backend (Step 4). For now this is your saved list.", color = Muted, fontSize = 12.sp)
        }
        if (items.isEmpty()) {
            Panel { Text("Watchlist is empty.", color = Muted) }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { w ->
                    Panel {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(w.value, fontWeight = FontWeight.SemiBold)
                                Text("${w.kind} - ${fmt(w.createdAt)}", fontSize = 12.sp, color = Muted)
                            }
                            TextButton(onClick = { vm.deleteWatch(w.id) }) { Text("Remove") }
                        }
                    }
                }
            }
        }
    }
}

// ---------- settings, database, privacy, control ----------

@Composable
private fun ConnStatus(conn: ConnState) {
    when (conn) {
        is ConnState.Idle -> Text("Not tested yet.", color = Muted)
        is ConnState.Testing -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("Testing...")
        }
        is ConnState.Ok -> Text("Reachable: ${conn.msg}", color = Good)
        is ConnState.Failed -> Text("Failed: ${conn.msg}", color = Bad)
    }
}

@Composable
fun ApiSettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val conn by vm.conn.collectAsState()
    var url by remember { mutableStateOf(vm.settings.backendUrl) }
    var token by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<String?>(null) }
    var hasToken by remember { mutableStateOf(vm.settings.authToken.isNotEmpty()) }
    Page("API Settings", onBack, scroll = true) {
        Panel {
            Text("Backend endpoint", fontWeight = FontWeight.SemiBold)
            Text("Gemini and other API keys stay on your backend, never inside this app.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; saved = null },
                label = { Text("Backend URL (e.g. http://192.168.1.5:8000)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it; saved = null },
                label = { Text(if (hasToken) "Auth token (saved, enter new to replace)" else "Auth token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            if (!vm.settings.secureOk) Text("Secure storage is unavailable on this device. Nothing can be saved.", color = Bad)
            Button(onClick = {
                vm.settings.backendUrl = url.trim()
                if (token.isNotEmpty()) {
                    vm.settings.authToken = token
                    token = ""
                    hasToken = true
                }
                saved = "Saved (encrypted)."
            }) { Text("Save") }
            saved?.let { Text(it, color = Good) }
        }
        Panel {
            Text("Connection test", fontWeight = FontWeight.SemiBold)
            Button(onClick = { vm.testConnection() }) { Text("Test /health") }
            ConnStatus(conn)
            Text(
                "A pass only proves the backend answers /health. It does not prove Gemini works. " +
                    "Plain http is allowed in this build for local testing. Use https in production.",
                color = Muted, fontSize = 12.sp
            )
        }
    }
}

@Composable
fun AiSettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    var model by remember { mutableStateOf(vm.settings.model) }
    var saved by remember { mutableStateOf(false) }
    Page("AI Settings", onBack, scroll = true) {
        Panel {
            Text("Gemini model", fontWeight = FontWeight.SemiBold)
            Text("Type the exact model name your backend should use. Model names change over time, so none is hardcoded as the only choice.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; saved = false },
                label = { Text("Model name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                if (model.isNotBlank()) {
                    vm.settings.model = model.trim()
                    saved = true
                }
            }) { Text("Save") }
            if (saved) Text("Saved.", color = Good)
        }
        Panel {
            Text("Usage tracking and analysis history", fontWeight = FontWeight.SemiBold)
            Text("Not implemented yet. They need the Gemini provider and backend (Steps 2-3).", color = Muted)
        }
    }
}

@Composable
fun DatabaseScreen(vm: AppViewModel, onBack: () -> Unit) {
    val reels by vm.reels.collectAsState()
    val watch by vm.watch.collectAsState()
    var confirm by remember { mutableStateOf<String?>(null) }
    Page("Database Management", onBack, scroll = true) {
        Panel {
            Text("Local database (Room / SQLite)", fontWeight = FontWeight.SemiBold)
            Text("Saved reels: ${reels.size}")
            Text("Watchlist items: ${watch.size}")
            Text("PostgreSQL lives on the backend and is not used by this phone directly.", color = Muted, fontSize = 12.sp)
        }
        Panel {
            OutlinedButton(onClick = { confirm = "reels" }, enabled = reels.isNotEmpty()) { Text("Clear saved reels") }
            OutlinedButton(onClick = { confirm = "watch" }, enabled = watch.isNotEmpty()) { Text("Clear watchlist") }
        }
    }
    confirm?.let { which ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Delete all data?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    if (which == "reels") vm.clearReels() else vm.clearWatch()
                    confirm = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PrivacyScreen(vm: AppViewModel, onBack: () -> Unit) {
    var cleared by remember { mutableStateOf(false) }
    Page("Privacy & Security", onBack, scroll = true) {
        Panel {
            Text("What this app does", fontWeight = FontWeight.SemiBold)
            Text("- Only permission requested: INTERNET.")
            Text("- Video picking uses the system picker, so no storage permission.")
            Text("- Backend token is stored with AES-256 encryption (Android Keystore).")
            Text("- Saved reels and watchlist stay in a local database on this phone.")
            Text("- Android backup is turned off for this app.")
            Text("- No scraping of Instagram. Only links you give it are stored.")
        }
        Panel {
            Text("Secure storage: ${if (vm.settings.secureOk) "available" else "UNAVAILABLE"}",
                color = if (vm.settings.secureOk) Good else Bad)
            OutlinedButton(onClick = { vm.settings.authToken = ""; cleared = true }) { Text("Delete saved auth token") }
            if (cleared) Text("Token deleted.", color = Good)
        }
    }
}

@Composable
fun ControlCenterScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val conn by vm.conn.collectAsState()
    val reels by vm.reels.collectAsState()
    Page("Control Center", onBack, scroll = true) {
        Panel {
            Text("Component status", fontWeight = FontWeight.SemiBold)
            Text("Local database: working (${reels.size} reels readable)", color = Good)
            Text("Secure storage: ${if (vm.settings.secureOk) "available" else "unavailable"}",
                color = if (vm.settings.secureOk) Good else Bad)
            Text("Backend URL: ${vm.settings.backendUrl.ifBlank { "not set" }}")
            ConnStatus(conn)
            Text("Gemini: not verified (needs backend, Steps 2-3)", color = Muted)
        }
        Panel {
            Button(onClick = { vm.testConnection() }) { Text("Test backend now") }
            OutlinedButton(onClick = { onOpen("api_settings") }) { Text("Open API Settings") }
        }
    }
}
