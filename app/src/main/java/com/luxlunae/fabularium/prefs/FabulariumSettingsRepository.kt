package com.luxlunae.fabularium.prefs

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import com.luxlunae.fabularium.PreferencesActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FabulariumSettingsState(
    val textBufFontSizeSp: Int = 15,
    val textGridFontSizeSp: Int = 12,
    val textBufLeadingMult: Float = 1.2f,
    val winBgColor: String = "white",
    val syncScreenBackground: Boolean = true,
    val showWindowBorders: Boolean = true,
    val autoResizeImages: Boolean = true,
    val enableGraphics: Boolean = true,
    val enableSounds: Boolean = true,
    val enableHyperlinks: Boolean = true,
    val enableDateTime: Boolean = true,
    val enableTimer: Boolean = true,
    val enableTts: Boolean = false,
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val ttsLocaleTag: String = "",
    val byteOrder: String = "0",
    val defaultCharset: String = "UTF-8",
    val htmlEnableJs: Boolean = true,
    val htmlEnableDomStorage: Boolean = true,
    val htmlEnableZoomControls: Boolean = true,
    val serverUrl: String = "https://ifdb.tads.org/viewgame?ifiction&ifid=",
    val showCommandHistory: Boolean = true,
    val tapWordToInsert: Boolean = true,
    val quickChips: List<QuickCommandChip> = QuickCommandChipDefaults.DEFAULT_CHIPS
)

/**
 * Lightweight StateFlow-backed repository over app `SharedPreferences` preserving full
 * compatibility with `GLKModel.initialise(ParcelableSharedPrefs, ...)`.
 */
class FabulariumSettingsRepository(context: Context) {

    private val appContext = context.applicationContext

    @Suppress("DEPRECATION")
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(appContext)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<FabulariumSettingsState> = _state.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _state.value = readState()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun refresh() {
        _state.value = readState()
    }

    fun updateString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
        _state.value = readState()
    }

    fun updateBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        _state.value = readState()
    }

    fun setQuickChips(chips: List<QuickCommandChip>) {
        prefs.edit()
            .putString(QuickCommandChipDefaults.KEY_PREF_QUICK_CHIPS, QuickCommandChipDefaults.encode(chips))
            .apply()
        _state.value = readState()
    }

    fun resetQuickChipsToDefault() {
        setQuickChips(QuickCommandChipDefaults.DEFAULT_CHIPS)
    }

    fun setBorderEnabled(enabled: Boolean) {
        updateString(PreferencesActivity.KEY_PREF_BORDER_STYLE, encodeBorderPreference(enabled))
    }

    private fun readState(): FabulariumSettingsState {
        return FabulariumSettingsState(
            textBufFontSizeSp = readIntPref(PreferencesActivity.KEY_PREF_DEFAULT_FONT_SIZE_TEXT_BUF, 15, 8, 48),
            textGridFontSizeSp = readIntPref(PreferencesActivity.KEY_PREF_DEFAULT_FONT_SIZE_TEXT_GRID, 12, 8, 36),
            textBufLeadingMult = readFloatPref(PreferencesActivity.KEY_PREF_DEFAULT_LEADING_TEXT_BUF, 1.2f, 1.0f, 2.5f),
            winBgColor = prefs.getString(PreferencesActivity.KEY_PREF_WIN_BGCOLOR, "white") ?: "white",
            syncScreenBackground = prefs.getBoolean(PreferencesActivity.KEY_PREF_SYNC_SCREEN_BACKGROUND, true),
            showWindowBorders = isBorderPreferenceEnabled(prefs.getString(PreferencesActivity.KEY_PREF_BORDER_STYLE, "1")),
            autoResizeImages = prefs.getBoolean(PreferencesActivity.KEY_PREF_DEFAULT_AUTO_RESIZE_LARGE_IMAGES, true),
            enableGraphics = prefs.getBoolean(PreferencesActivity.KEY_PREF_ENABLE_GRAPHICS, true),
            enableSounds = prefs.getBoolean(PreferencesActivity.KEY_PREF_ENABLE_SOUNDS, true),
            enableHyperlinks = prefs.getBoolean(PreferencesActivity.KEY_PREF_ENABLE_HYPERLINKS, true),
            enableDateTime = prefs.getBoolean(PreferencesActivity.KEY_PREF_ENABLE_DATETIME, true),
            enableTimer = prefs.getBoolean(PreferencesActivity.KEY_PREF_ENABLE_TIMER, true),
            enableTts = prefs.getBoolean(PreferencesActivity.KEY_PREF_ENABLE_TTS, false),
            ttsRate = readFloatPref(PreferencesActivity.KEY_PREF_TTS_RATE, 1.0f, 0.25f, 4.0f),
            ttsPitch = readFloatPref(PreferencesActivity.KEY_PREF_TTS_PITCH, 1.0f, 0.25f, 4.0f),
            ttsLocaleTag = prefs.getString(PreferencesActivity.KEY_PREF_LOCALE, "") ?: "",
            byteOrder = prefs.getString(PreferencesActivity.KEY_PREF_BYTE_ORDER, "0") ?: "0",
            defaultCharset = prefs.getString(PreferencesActivity.KEY_PREF_DEFAULT_CHARSET, "UTF-8") ?: "UTF-8",
            htmlEnableJs = prefs.getBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_JS, true),
            htmlEnableDomStorage = prefs.getBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_DOM, true),
            htmlEnableZoomControls = prefs.getBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_ZOOM, true),
            serverUrl = prefs.getString(
                PreferencesActivity.KEY_PREF_SERVER_URL,
                "https://ifdb.tads.org/viewgame?ifiction&ifid="
            ) ?: "https://ifdb.tads.org/viewgame?ifiction&ifid=",
            showCommandHistory = prefs.getBoolean(QuickCommandChipDefaults.KEY_PREF_SHOW_HISTORY_CHIPS, true),
            tapWordToInsert = prefs.getBoolean(QuickCommandChipDefaults.KEY_PREF_TAP_WORD_INSERT, true),
            quickChips = QuickCommandChipDefaults.decode(
                prefs.getString(QuickCommandChipDefaults.KEY_PREF_QUICK_CHIPS, null)
            )
        )
    }

    private fun readIntPref(key: String, defaultValue: Int, min: Int, max: Int): Int {
        val raw = prefs.getString(key, null) ?: return defaultValue
        return raw.toIntOrNull()?.coerceIn(min, max) ?: defaultValue
    }

    private fun readFloatPref(key: String, defaultValue: Float, min: Float, max: Float): Float {
        val raw = prefs.getString(key, null) ?: return defaultValue
        return raw.toFloatOrNull()?.coerceIn(min, max) ?: defaultValue
    }

    companion object {
        /**
         * Encodes the Compose settings switch to GLK border style values in `arrays.xml`:
         * `"0"` = always show borders, `"1"` = never show borders, `"2"` = game decides.
         */
        @JvmStatic
        fun encodeBorderPreference(enabled: Boolean): String = if (enabled) "0" else "1"

        @JvmStatic
        fun isBorderPreferenceEnabled(rawValue: String?): Boolean = (rawValue ?: "1") != "1"
    }
}
