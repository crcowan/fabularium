package com.luxlunae.fabularium.ui

import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.luxlunae.fabularium.prefs.FabulariumSettingsRepository
import com.luxlunae.fabularium.ui.settings.SettingsScreen
import com.luxlunae.fabularium.ui.theme.FabulariumTheme
import com.luxlunae.glk.GLKActivity
import com.luxlunae.glk.model.GLKModel
import com.luxlunae.glk.repository.GlkSessionRepository
import com.luxlunae.glk.compose.GlkPlayerScreen
import com.luxlunae.glk.compose.HtmlStoryScreen
import kotlinx.coroutines.launch

/**
 * Clean Compose-binding entry points for Fabularium Activities so Java Activity classes keep
 * existing Intent/constant contracts intact while hosting pure Jetpack Compose UIs.
 */
object ComposeActivityHosts {

    @JvmStatic
    fun attachMainContent(activity: AppCompatActivity) {
        activity.enableEdgeToEdge()
        activity.setContent {
            FabulariumTheme {
                FabulariumApp()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @JvmStatic
    fun attachSettingsContent(activity: AppCompatActivity) {
        activity.enableEdgeToEdge()
        activity.setContent {
            FabulariumTheme {
                val repo = remember(activity) { FabulariumSettingsRepository(activity) }
                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()

                DisposableEffect(repo) {
                    onDispose { repo.release() }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = { Text("Settings") },
                            navigationIcon = {
                                IconButton(onClick = { activity.finish() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    SettingsScreen(
                        settingsRepository = repo,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
            }
        }
    }

    @JvmStatic
    fun attachGlkContent(
        activity: GLKActivity,
        model: GLKModel,
        sessionRepository: GlkSessionRepository
    ) {
        activity.enableEdgeToEdge()
        activity.setContent {
            FabulariumTheme {
                GlkPlayerScreen(
                    model = model,
                    sessionRepository = sessionRepository,
                    onViewportSizeChanged = { w, h -> activity.onScreenSizeChanged(w, h, 0, 0) },
                    onSpeakText = { text -> activity.speakText(text) },
                    onStopTts = { activity.silence() },
                    onConfirmExitGame = { activity.requestForceExitFromCompose() }
                )
            }
        }
    }

    @JvmStatic
    fun attachHtmlContent(
        activity: GLKActivity,
        gamePath: String,
        enableJs: Boolean,
        enableDomStorage: Boolean,
        enableZoom: Boolean,
        displayZoom: Boolean,
        loadOverview: Boolean,
        useWideViewport: Boolean
    ) {
        activity.enableEdgeToEdge()
        activity.setContent {
            FabulariumTheme {
                HtmlStoryScreen(
                    gamePath = gamePath,
                    enableJs = enableJs,
                    enableDomStorage = enableDomStorage,
                    enableZoom = enableZoom,
                    displayZoom = displayZoom,
                    loadOverview = loadOverview,
                    useWideViewport = useWideViewport,
                    onExit = { activity.finish() }
                )
            }
        }
    }
}
