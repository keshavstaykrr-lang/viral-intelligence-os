package com.viralintelligence.os.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun stamp(ts: Long): String =
    SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date(ts))

private fun pretty(k: String): String =
    k.replace('_', ' ').replaceFirstChar { it.uppercase() }

@Composable
private fun fileInfoText(uri: Uri?): String {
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
private fun ConnLine(c: ConnState) {
    when (c) {
        is ConnState.Idle -> Text("Not tested yet.", color = Muted)
        is ConnState.Testing -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("Testing... (a sleeping server can take up to a minute)")
        }
        is ConnState.Ok -> Text(c.msg, color = Good)
        is ConnState.Failed -> Text("Failed: ${c.msg}", color = Bad)
    }
}

@Composable
fun JsonView(value: Any?, depth: Int = 0) {
    if (value == null || value == JSONObject.NULL) {
        Text("not determined", color = Muted)
    } else if (value is JSONObject) {
        Column(Modifier.padding(start = (depth * 8).dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val keys = value.keys().asSequence().toList()
            keys.forEach { k ->
                Text(pretty(k), color = Electric, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                JsonView(value.opt(k), depth + 1)
            }
        }
    } else if (value is JSONArray) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (value.length() == 0) Text("none", color = Muted)
            for (i in 0 until value.length()) {
                val item = value.opt(i)
                if (item is JSONObject || item is JSONArray) JsonView(item, depth + 1)
                else Text("• $item")
            }
        }
    } else {
        Text(value.toString())
    }
}

@Composable
fun UploadAnalyzeScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val uri by vm.selectedVideo.collectAsState()
    val state by vm.analyzeState.collectAsState()
    val info = fileInfoText(uri)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            vm.selectedVideo.value = u
            vm.resetAnalyze()
        }
    }
    Page("Video Upload", onBack, scroll = true) {
        Panel {
            Text("Pick a video (max 100 MB) from your phone. No storage permission is needed.")
            Button(onClick = { picker.launch("video/*") }) { Text("Choose video") }
        }
        if (uri != null) {
            Panel {
                Text("Selected", fontWeight = FontWeight.SemiBold)
                Text(info, color = Muted)
                OutlinedButton(onClick = { onOpen("video_preview") }) { Text("Preview") }
                Button(
                    onClick = { vm.analyzeSelected() },
                    enabled = state !is AnalyzeState.Running
                ) { Text("Analyze with Gemini") }
                Text(
                    "The video is sent to your backend, which sends it to Google Gemini. " +
                        "Requires API Settings to be configured.",
                    color = Muted, fontSize = 12.sp
                )
                when (val s = state) {
                    is AnalyzeState.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(s.msg)
                    }
                    is AnalyzeState.Failed -> Text("Failed: ${s.msg}", color = Bad)
                    is AnalyzeState.Done -> {
                        Text("Analysis saved.", color = Good)
                        Button(onClick = { onOpen("hook") }) { Text("Hook Analyzer") }
                        OutlinedButton(onClick = { onOpen("scene") }) { Text("Scene Analyzer") }
                        OutlinedButton(onClick = { onOpen("audio") }) { Text("Audio Analyzer") }
                    }
                    is AnalyzeState.Idle -> {}
                }
            }
        }
    }
}

@Composable
fun AnalysisViewScreen(
    title: String,
    keys: List<String>,
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit
) {
    val list by vm.analyses.collectAsState()
    val latest = list.firstOrNull()
    Page(title, onBack, scroll = true) {
        if (latest == null) {
            Panel {
                Text("No analysis yet.")
                Text("Upload a video and run Analyze first.", color = Muted)
                Button(onClick = { onOpen("video_upload") }) { Text("Go to Video Upload") }
            }
        } else {
            val obj = remember(latest.id) {
                try { JSONObject(latest.resultJson) } catch (e: Exception) { null }
            }
            Panel {
                Text("From: ${latest.fileName}", fontWeight = FontWeight.SemiBold)
                Text("Model: ${latest.model} - ${stamp(latest.createdAt)}", color = Muted, fontSize = 12.sp)
                Text(
                    "AI interpretation of the video content only. It is not real performance data.",
                    color = Muted, fontSize = 12.sp
                )
            }
            if (obj == null) {
                Panel { Text("The saved result could not be read.", color = Bad) }
            } else {
                var shown = 0
                keys.forEach { k ->
                    if (obj.has(k)) {
                        shown++
                        Panel {
                            Text(pretty(k), fontWeight = FontWeight.SemiBold)
                            JsonView(obj.opt(k))
                        }
                    }
                }
                if (shown == 0) Panel { Text("The model did not return this section.", color = Muted) }
                if (obj.has("limits")) {
                    Panel {
                        Text("What could not be determined", fontWeight = FontWeight.SemiBold)
                        JsonView(obj.opt("limits"))
                    }
                }
            }
        }
    }
}

@Composable
fun ApiSettings2(vm: AppViewModel, onBack: () -> Unit) {
    val conn by vm.conn.collectAsState()
    val gem by vm.geminiState.collectAsState()
    var url by remember { mutableStateOf(vm.settings.backendUrl) }
    var token by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var hasToken by remember { mutableStateOf(vm.settings.authToken.isNotEmpty()) }
    Page("API Settings", onBack, scroll = true) {
        Panel {
            Text("Backend endpoint", fontWeight = FontWeight.SemiBold)
            Text("Gemini keys stay on your backend, never inside this app.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; msg = null; err = null },
                label = { Text("Backend URL (https://xxxx.onrender.com)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it; msg = null; err = null },
                label = { Text(if (hasToken) "APP_TOKEN (saved, enter new to replace)" else "APP_TOKEN") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                val u = url.trim()
                if (!vm.settings.secureOk) {
                    err = "Secure storage is unavailable on this device. Nothing can be saved."
                    msg = null
                } else if (!Regex("^https?://\\S+$").matches(u)) {
                    err = "Enter a full URL starting with http:// or https://"
                    msg = null
                } else {
                    vm.settings.backendUrl = u
                    if (token.isNotBlank()) {
                        vm.settings.authToken = token.trim()
                        token = ""
                        hasToken = true
                    }
                    err = null
                    msg = "Saved (encrypted)."
                }
            }) { Text("Save") }
            err?.let { Text(it, color = Bad) }
            msg?.let { Text(it, color = Good) }
        }
        Panel {
            Text("1. Backend reachable?", fontWeight = FontWeight.SemiBold)
            Button(onClick = { vm.testConnection() }) { Text("Test /health") }
            ConnLine(conn)
        }
        Panel {
            Text("2. Token and Gemini key valid?", fontWeight = FontWeight.SemiBold)
            Button(onClick = { vm.testGemini() }) { Text("Test Gemini") }
            ConnLine(gem)
            Text("This calls Gemini through your backend using the model set in AI Settings.", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun AiSettings2(vm: AppViewModel, onBack: () -> Unit) {
    val gem by vm.geminiState.collectAsState()
    val list by vm.analyses.collectAsState()
    var model by remember { mutableStateOf(vm.settings.model) }
    var saved by remember { mutableStateOf(false) }
    val tokens = list.sumOf { it.inputTokens.toLong() + it.outputTokens.toLong() }
    Page("AI Settings", onBack, scroll = true) {
        Panel {
            Text("Gemini model", fontWeight = FontWeight.SemiBold)
            Text("Model names change over time. If Test Gemini says the model is not found, type a current name from Google AI Studio.", color = Muted, fontSize = 12.sp)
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
            OutlinedButton(onClick = { vm.testGemini() }) { Text("Test Gemini") }
            ConnLine(gem)
        }
        Panel {
            Text("Usage (this phone only)", fontWeight = FontWeight.SemiBold)
            Text("Analyses run: ${list.size}")
            Text("Tokens reported by Gemini: $tokens")
        }
        Panel {
            Text("Analysis history", fontWeight = FontWeight.SemiBold)
            if (list.isEmpty()) Text("No analyses yet.", color = Muted)
            list.forEach { a ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.fileName, fontSize = 14.sp)
                        Text("${a.model} - ${stamp(a.createdAt)}", color = Muted, fontSize = 11.sp)
                    }
                    TextButton(onClick = { vm.deleteAnalysis(a.id) }) { Text("Delete") }
                }
            }
        }
    }
}
