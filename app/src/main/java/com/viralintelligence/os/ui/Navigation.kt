package com.viralintelligence.os.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

data class Dest(
    val route: String,
    val title: String,
    val blurb: String,
    val needs: String = "",
    val step: String = ""
)

val DESTS = listOf(
    Dest("discovery", "Viral Discovery", "Search by keyword, hashtag, topic, language, country, date, category, creator.",
        "Backend plus an authorized data source. Unrestricted Instagram Reel search is not publicly available.", "Step 4"),
    Dest("reel_analyzer", "Reel Analyzer", "Paste or share a Reel URL and save it for analysis."),
    Dest("video_upload", "Video Upload", "Pick a video from your phone."),
    Dest("video_preview", "Video Preview", "Play the selected video."),
    Dest("scene", "Scene Analyzer", "Scene-by-scene breakdown, transitions, text overlays.",
        "Gemini video analysis through the backend.", "Step 2-3"),
    Dest("hook", "Hook Analyzer", "First 3 seconds and hook strength.", "Gemini video analysis through the backend.", "Step 2-3"),
    Dest("audio", "Audio Analyzer", "Transcription, language, voice and music.", "Gemini audio analysis through the backend.", "Step 2-3"),
    Dest("caption", "Caption Analyzer", "Caption quality and CTA.", "Gemini through the backend.", "Step 2-3"),
    Dest("hashtag", "Hashtag Analyzer", "Hashtag relevance and mix.", "Gemini through the backend.", "Step 2-3"),
    Dest("comment", "Comment Analyzer", "Comment sentiment and interests.", "Comments exported by you or an authorized API.", "Step 4"),
    Dest("audience", "Audience Intelligence", "Audience data that is actually available.", "Authorized API data (e.g. your own account insights).", "Step 4"),
    Dest("creator", "Creator Intelligence", "Creator profile and posting patterns.", "Authorized API data.", "Step 4"),
    Dest("similar", "Similar Video Finder", "Find videos similar to a saved one.", "Backend search and analysis results.", "Step 4"),
    Dest("viral_score", "Viral Score", "Explainable 0-100 score with evidence, confidence and missing data.", "Analysis results from the backend.", "Step 4"),
    Dest("growth", "Growth Tracker", "Track metrics over time.", "Metrics from an authorized source.", "Step 4"),
    Dest("trend", "Trend Radar", "Topic momentum.", "Authorized trend data source.", "Step 4"),
    Dest("research", "Content Research", "Research notes and topic exploration.", "Backend and Gemini.", "Step 4"),
    Dest("reports", "Report Center", "Export analysis reports.", "Completed analyses to report on.", "Step 5"),
    Dest("saved", "Saved Reels", "Your saved Reel links."),
    Dest("watchlist", "Watchlist", "Hashtags, creators and keywords you follow."),
    Dest("automation", "Automation Center", "Scheduled checks.", "Background workers plus backend.", "Step 5"),
    Dest("notifications", "Notification Center", "Alerts from automation.", "Automation jobs to generate alerts.", "Step 5"),
    Dest("ai_settings", "AI Settings", "Gemini model name."),
    Dest("api_settings", "API Settings", "Backend URL, token, connection test."),
    Dest("database", "Database Management", "Local data counts and clearing."),
    Dest("privacy", "Privacy & Security", "What the app stores and permits."),
    Dest("control", "Control Center", "Status of every component.")
)

@Composable
fun AppNav(vm: AppViewModel) {
    val nav = rememberNavController()
    val pending by vm.pendingUrl.collectAsState()

    NavHost(
        navController = nav,
        startDestination = "splash",
        enterTransition = { fadeIn(tween(250)) },
        exitTransition = { fadeOut(tween(250)) },
        popEnterTransition = { fadeIn(tween(250)) },
        popExitTransition = { fadeOut(tween(250)) }
    ) {
        composable("splash") {
            SplashScreen {
                if (nav.currentDestination?.route == "splash") {
                    nav.navigate("dashboard") { popUpTo("splash") { inclusive = true } }
                }
            }
        }
        composable("dashboard") {
            DashboardScreen(vm) { nav.navigate(it) { launchSingleTop = true } }
        }
        DESTS.forEach { d ->
            composable(d.route) {
                val back: () -> Unit = { nav.popBackStack() }
                val open: (String) -> Unit = { r -> nav.navigate(r) { launchSingleTop = true } }
                when (d.route) {
                    "reel_analyzer" -> ReelAnalyzerScreen(vm, back, open)
                    "video_upload" -> VideoUploadScreen(vm, back, open)
                    "video_preview" -> VideoPreviewScreen(vm, back, open)
                    "saved" -> SavedReelsScreen(vm, back)
                    "watchlist" -> WatchlistScreen(vm, back)
                    "ai_settings" -> AiSettingsScreen(vm, back)
                    "api_settings" -> ApiSettingsScreen(vm, back)
                    "database" -> DatabaseScreen(vm, back)
                    "privacy" -> PrivacyScreen(vm, back)
                    "control" -> ControlCenterScreen(vm, back, open)
                    else -> PendingScreen(d, back)
                }
            }
        }
    }

    LaunchedEffect(pending) {
        if (pending != null) nav.navigate("reel_analyzer") { launchSingleTop = true }
    }
}
