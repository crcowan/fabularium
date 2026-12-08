package com.luxlunae.fabularium.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxlunae.fabularium.PreferencesActivity
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.prefs.FabulariumSettingsRepository
import com.luxlunae.fabularium.prefs.FabulariumSettingsState
import com.luxlunae.fabularium.prefs.QuickCommandChipDefaults
import com.luxlunae.fabularium.storage.CoreAssetsInstaller
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.fabularium.ui.components.QuickChipEditorDialog
import com.luxlunae.fabularium.ui.components.ResponsivePostureSpec
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private data class ThemeColorPreset(val label: String, val value: String)

private val COLOR_PRESETS = listOf(
    ThemeColorPreset("Paper Light", "white"),
    ThemeColorPreset("Warm Sepia", "#FAF3E0"),
    ThemeColorPreset("Slate Dark", "#1E1F24"),
    ThemeColorPreset("AMOLED Black", "black")
)

private val BYTE_ORDER_OPTIONS = listOf(
    "0" to "Auto-detect",
    "1" to "Big-endian",
    "2" to "Little-endian"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsRepository: FabulariumSettingsRepository,
    modifier: Modifier = Modifier,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by settingsRepository.state.collectAsStateWithLifecycle()

    var showChipEditor by remember { mutableStateOf(false) }
    var textInputDialog by remember { mutableStateOf<TextSettingPrompt?>(null) }
    var htmlModal by remember { mutableStateOf<Pair<String, String>?>(null) }

    val appRootPath = remember(context) {
        runCatching { FabulariumStorageManager.getDefaultRootDir(context).absolutePath }
            .getOrDefault("App-private storage")
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val postureSpec = ResponsivePostureSpec.classify(maxWidth, maxHeight)

        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = postureSpec.maxReadablePanelWidthDp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(Modifier.height(4.dp))
                if (postureSpec.isCompactHeight) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() }
                    )
                }
                Text(
                    text = "Configure gameplay input, Glk typography, speech, and interpreter options.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

        // Gameplay & Keyboard UX
        item {
            SettingsGroupCard(title = "Keyboard & Gameplay Input") {
                SwitchSettingRow(
                    title = "Compact pure-text keyboard",
                    subtitle = "Built-in QWERTY keyboard without emojis, GIFs, or toolbar clutter; turn off for system keyboard",
                    checked = state.useBuiltinKeyboard,
                    onCheckedChange = {
                        settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_BUILTIN_KEYBOARD, it)
                    }
                )
                if (state.useBuiltinKeyboard) {
                    HorizontalDivider()
                    SwitchSettingRow(
                        title = "Glide typing (swipe to type)",
                        subtitle = "Swipe across letter keys on the compact keyboard to enter English and story words",
                        checked = state.glideTypingEnabled,
                        onCheckedChange = {
                            settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_GLIDE_TYPING, it)
                        }
                    )
                }
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text("Quick-action chips") },
                    supportingContent = {
                        Text("${state.quickChips.size} chips configured above keyboard (LOOK, INV, N/S/E/W, UNDO…)")
                    },
                    trailingContent = {
                        TextButton(onClick = { showChipEditor = true }) {
                            Text("Customize")
                        }
                    },
                    modifier = Modifier.clickable { showChipEditor = true }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Show command history chips",
                    subtitle = "Quickly recall recent commands from the docked bar",
                    checked = state.showCommandHistory,
                    onCheckedChange = {
                        settingsRepository.updateBoolean(QuickCommandChipDefaults.KEY_PREF_SHOW_HISTORY_CHIPS, it)
                    }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Tap transcript word to insert",
                    subtitle = "Tap any word in story text to insert it into the active command line",
                    checked = state.tapWordToInsert,
                    onCheckedChange = {
                        settingsRepository.updateBoolean(QuickCommandChipDefaults.KEY_PREF_TAP_WORD_INSERT, it)
                    }
                )
            }
        }

        // Typography & Appearance
        item {
            SettingsGroupCard(title = "Reading Typography & Appearance") {
                SliderSettingRow(
                    title = "Story text font size",
                    valueLabel = "${state.textBufFontSizeSp} sp",
                    value = state.textBufFontSizeSp.toFloat(),
                    valueRange = 10f..30f,
                    onValueChangeFinished = { v ->
                        settingsRepository.updateString(
                            PreferencesActivity.KEY_PREF_DEFAULT_FONT_SIZE_TEXT_BUF,
                            v.roundToInt().toString()
                        )
                    }
                )
                HorizontalDivider()
                SliderSettingRow(
                    title = "Status bar / grid font size",
                    valueLabel = "${state.textGridFontSizeSp} sp",
                    value = state.textGridFontSizeSp.toFloat(),
                    valueRange = 9f..24f,
                    onValueChangeFinished = { v ->
                        settingsRepository.updateString(
                            PreferencesActivity.KEY_PREF_DEFAULT_FONT_SIZE_TEXT_GRID,
                            v.roundToInt().toString()
                        )
                    }
                )
                HorizontalDivider()
                SliderSettingRow(
                    title = "Line spacing multiplier",
                    valueLabel = String.format(Locale.US, "%.2fx", state.textBufLeadingMult),
                    value = state.textBufLeadingMult,
                    valueRange = 1.0f..2.0f,
                    onValueChangeFinished = { v ->
                        val rounded = (v * 20f).roundToInt() / 20f
                        settingsRepository.updateString(
                            PreferencesActivity.KEY_PREF_DEFAULT_LEADING_TEXT_BUF,
                            String.format(Locale.US, "%.2f", rounded)
                        )
                    }
                )
                HorizontalDivider()
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Reader canvas background", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        COLOR_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = state.winBgColor.equals(preset.value, ignoreCase = true),
                                onClick = {
                                    settingsRepository.updateString(PreferencesActivity.KEY_PREF_WIN_BGCOLOR, preset.value)
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Sync screen & status background",
                    subtitle = "Match status window background to main story window",
                    checked = state.syncScreenBackground,
                    onCheckedChange = {
                        settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_SYNC_SCREEN_BACKGROUND, it)
                    }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Show window borders",
                    subtitle = "Render dividers between split Glk windows",
                    checked = state.showWindowBorders,
                    onCheckedChange = { settingsRepository.setBorderEnabled(it) }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Auto-resize large images",
                    subtitle = "Scale embedded Blorb illustrations to fit screen width",
                    checked = state.autoResizeImages,
                    onCheckedChange = {
                        settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_DEFAULT_AUTO_RESIZE_LARGE_IMAGES, it)
                    }
                )
            }
        }

        // Glk Capabilities (Gestalt)
        item {
            SettingsGroupCard(title = "Glk 0.7.5 Interpreter Capabilities") {
                SwitchSettingRow(
                    title = "Graphics",
                    subtitle = "Advertise Glk graphics window and image drawing support",
                    checked = state.enableGraphics,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_ENABLE_GRAPHICS, it) }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Sound & Audio",
                    subtitle = "Advertise Glk sound channels (ModPlug / Ogg / AIFF)",
                    checked = state.enableSounds,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_ENABLE_SOUNDS, it) }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Hyperlinks",
                    subtitle = "Allow stories to create interactive Glk & TADS hyperlinks",
                    checked = state.enableHyperlinks,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_ENABLE_HYPERLINKS, it) }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Date & Time",
                    subtitle = "Expose real-time clock queries to Glk stories",
                    checked = state.enableDateTime,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_ENABLE_DATETIME, it) }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Timer events",
                    subtitle = "Enable periodic evtype_Timer events",
                    checked = state.enableTimer,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_ENABLE_TIMER, it) }
                )
            }
        }

        // Speech & Encoding
        item {
            SettingsGroupCard(title = "Text-to-Speech & Character Encoding") {
                SwitchSettingRow(
                    title = "Read new story output aloud",
                    subtitle = "Speak each turn using Android TextToSpeech",
                    checked = state.enableTts,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_ENABLE_TTS, it) }
                )
                if (state.enableTts) {
                    HorizontalDivider()
                    SliderSettingRow(
                        title = "Speech rate",
                        valueLabel = String.format(Locale.US, "%.2fx", state.ttsRate),
                        value = state.ttsRate,
                        valueRange = 0.5f..2.5f,
                        onValueChangeFinished = { v ->
                            settingsRepository.updateString(
                                PreferencesActivity.KEY_PREF_TTS_RATE,
                                String.format(Locale.US, "%.2f", v)
                            )
                        }
                    )
                    HorizontalDivider()
                    SliderSettingRow(
                        title = "Speech pitch",
                        valueLabel = String.format(Locale.US, "%.2fx", state.ttsPitch),
                        value = state.ttsPitch,
                        valueRange = 0.5f..2.0f,
                        onValueChangeFinished = { v ->
                            settingsRepository.updateString(
                                PreferencesActivity.KEY_PREF_TTS_PITCH,
                                String.format(Locale.US, "%.2f", v)
                            )
                        }
                    )
                }
                HorizontalDivider()
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("UTF-32 Line Input Byte Order", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BYTE_ORDER_OPTIONS.forEach { (code, label) ->
                            FilterChip(
                                selected = state.byteOrder == code,
                                onClick = { settingsRepository.updateString(PreferencesActivity.KEY_PREF_BYTE_ORDER, code) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
                HorizontalDivider()
                ClickableTextSettingRow(
                    title = "Default character encoding",
                    value = state.defaultCharset,
                    onClick = {
                        textInputDialog = TextSettingPrompt(
                            key = PreferencesActivity.KEY_PREF_DEFAULT_CHARSET,
                            title = "Default Character Encoding",
                            initialValue = state.defaultCharset
                        )
                    }
                )
                HorizontalDivider()
                ClickableTextSettingRow(
                    title = "IFDB metadata server URL",
                    value = state.serverUrl,
                    onClick = {
                        textInputDialog = TextSettingPrompt(
                            key = PreferencesActivity.KEY_PREF_SERVER_URL,
                            title = "IFDB Server URL",
                            initialValue = state.serverUrl
                        )
                    }
                )
            }
        }

        // HTML Games, Storage & Maintenance
        item {
            SettingsGroupCard(title = "HTML Games, Storage & Maintenance") {
                SwitchSettingRow(
                    title = "Enable JavaScript in HTML games",
                    subtitle = "Required for Twine / ChoiceScript web stories",
                    checked = state.htmlEnableJs,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_JS, it) }
                )
                HorizontalDivider()
                SwitchSettingRow(
                    title = "Enable WebView DOM Storage",
                    subtitle = "Allows HTML stories to persist saves in localStorage",
                    checked = state.htmlEnableDomStorage,
                    onCheckedChange = { settingsRepository.updateBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_DOM, it) }
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text("App-private workspace") },
                    supportingContent = { Text(appRootPath) }
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                CoreAssetsInstaller.resetConfigFiles(context)
                                onShowMessage("Reset fab.ini and keyboards.ini to defaults")
                            }
                        }
                    ) {
                        Text("Reset fab.ini")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                CoreAssetsInstaller.resetAdriftLibrary(context)
                                onShowMessage("Reset ADRIFT 5 standard library")
                            }
                        }
                    ) {
                        Text("Reset ADRIFT")
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            htmlModal = context.getString(R.string.dialog_help_title) to
                                context.getString(R.string.html_help_path_EN)
                        }
                    ) {
                        Text("Help")
                    }
                    TextButton(
                        onClick = {
                            htmlModal = context.getString(R.string.dialog_licences_title) to
                                context.getString(R.string.html_licences_path_EN)
                        }
                    ) {
                        Text("Open-source licenses")
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showChipEditor) {
        QuickChipEditorDialog(
            currentChips = state.quickChips,
            onSave = { updated ->
                settingsRepository.setQuickChips(updated)
                onShowMessage("Saved ${updated.size} quick-action chips")
            },
            onDismiss = { showChipEditor = false }
        )
    }

    textInputDialog?.let { prompt ->
        var draft by remember(prompt) { mutableStateOf(prompt.initialValue) }
        AlertDialog(
            onDismissRequest = { textInputDialog = null },
            title = { Text(prompt.title) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                TextButton(onClick = { textInputDialog = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        settingsRepository.updateString(prompt.key, draft.trim())
                        textInputDialog = null
                    }
                ) { Text("Save") }
            }
        )
    }

    htmlModal?.let { (title, assetUrl) ->
        val surfaceHex = String.format(Locale.US, "#%06X", MaterialTheme.colorScheme.surface.toArgb() and 0xFFFFFF)
        val onSurfaceHex = String.format(Locale.US, "#%06X", MaterialTheme.colorScheme.onSurface.toArgb() and 0xFFFFFF)
        val primaryHex = String.format(Locale.US, "#%06X", MaterialTheme.colorScheme.primary.toArgb() and 0xFFFFFF)
        val isDarkScheme = android.graphics.Color.luminance(MaterialTheme.colorScheme.surface.toArgb()) < 0.3f
        val themedHtml = remember(assetUrl, surfaceHex, onSurfaceHex, primaryHex, isDarkScheme) {
            if (!assetUrl.startsWith("file:///android_asset/")) {
                "<html><body><p>Unsupported document URI.</p></body></html>"
            } else {
                val assetPath = assetUrl.removePrefix("file:///android_asset/")
                val raw = runCatching {
                    context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrElse { "<html><body><p>Unable to load document.</p></body></html>" }
                val injectCss = """
                    <style>
                    :root { color-scheme: ${if (isDarkScheme) "dark" else "light"}; }
                    html, body { background-color: $surfaceHex !important; color: $onSurfaceHex !important; font-family: sans-serif; line-height: 1.5; margin: 12px; }
                    h1, h2, h3, h4, th, td, p, li, dt, dd { color: $onSurfaceHex !important; }
                    a { color: $primaryHex !important; }
                    pre, code { background-color: ${if (isDarkScheme) "#262830" else "#EFECE4"} !important; color: $onSurfaceHex !important; padding: 2px 4px; border-radius: 4px; }
                    </style>
                """.trimIndent()
                val headCloseIdx = raw.indexOf("</head>", ignoreCase = true)
                if (headCloseIdx >= 0) {
                    raw.substring(0, headCloseIdx) + injectCss + raw.substring(headCloseIdx)
                } else {
                    injectCss + raw
                }
            }
        }
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        DisposableEffect(assetUrl) {
            onDispose {
                webViewRef?.apply {
                    stopLoading()
                    destroy()
                }
                webViewRef = null
            }
        }
        AlertDialog(
            onDismissRequest = { htmlModal = null },
            title = { Text(title) },
            text = {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.javaScriptEnabled = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url ?: return true
                                    val scheme = url.scheme?.lowercase(Locale.ROOT)
                                    if (scheme == "http" || scheme == "https") {
                                        try {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, url))
                                        } catch (_: ActivityNotFoundException) {
                                            // Ignore when no browser app is installed.
                                        }
                                    }
                                    return true
                                }
                            }
                            loadDataWithBaseURL("file:///android_asset/", themedHtml, "text/html", "utf-8", null)
                            tag = themedHtml
                            webViewRef = this
                        }
                    },
                    update = { view ->
                        if (view.tag != themedHtml) {
                            view.loadDataWithBaseURL("file:///android_asset/", themedHtml, "text/html", "utf-8", null)
                            view.tag = themedHtml
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { htmlModal = null }) { Text("Close") }
            }
        )
    }
}

private data class TextSettingPrompt(
    val key: String,
    val title: String,
    val initialValue: String
)

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                    .semantics { heading() }
            )
            content()
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = null)
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
    )
}

@Composable
private fun ClickableTextSettingRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        trailingContent = { Text("Edit", color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick)
    )
}

@Composable
private fun SliderSettingRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (Float) -> Unit
) {
    var localValue by remember(value) { mutableStateOf(value) }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = localValue,
            onValueChange = { localValue = it },
            valueRange = valueRange,
            onValueChangeFinished = { onValueChangeFinished(localValue) }
        )
    }
}
