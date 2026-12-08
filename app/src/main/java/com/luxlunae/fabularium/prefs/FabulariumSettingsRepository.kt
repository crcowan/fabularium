package com.luxlunae.fabularium.prefs

import android.content.Context
import android.content.SharedPreferences
import com.luxlunae.fabularium.PreferencesActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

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
    val useBuiltinKeyboard: Boolean = true,
    val glideTypingEnabled: Boolean = true,
    val showCommandHistory: Boolean = true,
    val tapWordToInsert: Boolean = true,
    val quickChips: List<QuickCommandChip> = QuickCommandChipDefaults.DEFAULT_CHIPS
)

/**
 * Lightweight StateFlow-backed repository over app `SharedPreferences` preserving full
 * compatibility with `GLKModel.initialise(ParcelableSharedPrefs, ...)`.
 *
 * Also synchronizes Compose UI preferences (quick chips, reader sizing/colors, toggles) via an
 * atomic JSON snapshot in [Context.getFilesDir] so edits made inside `:GLKActivity` or the main
 * process converge cleanly across processes without deprecated `MODE_MULTI_PROCESS`.
 */
class FabulariumSettingsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = getDefaultPrefs(appContext)
    private val syncFile: File = File(appContext.filesDir, SYNC_FILE_NAME)
    private val metaPrefs: SharedPreferences =
        appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readStateWithCrossProcessSync())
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
        _state.value = readStateWithCrossProcessSync()
    }

    fun updateString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
        val updated = readState()
        _state.value = updated
        persistSyncSnapshot(updated)
    }

    fun updateBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        val updated = readState()
        _state.value = updated
        persistSyncSnapshot(updated)
    }

    fun setQuickChips(chips: List<QuickCommandChip>) {
        prefs.edit()
            .putString(QuickCommandChipDefaults.KEY_PREF_QUICK_CHIPS, QuickCommandChipDefaults.encode(chips))
            .apply()
        val updated = readState()
        _state.value = updated
        persistSyncSnapshot(updated)
    }

    fun resetQuickChipsToDefault() {
        setQuickChips(QuickCommandChipDefaults.DEFAULT_CHIPS)
    }

    fun setBorderEnabled(enabled: Boolean) {
        updateString(PreferencesActivity.KEY_PREF_BORDER_STYLE, encodeBorderPreference(enabled))
    }

    private fun readStateWithCrossProcessSync(): FabulariumSettingsState {
        val synced = readSyncSnapshotIfNewer()
        if (synced != null) {
            applySnapshotToPrefs(synced)
        }
        return readState()
    }

    private fun readSyncSnapshotIfNewer(): Pair<Long, FabulariumSettingsSyncSnapshot>? {
        if (!syncFile.isFile) return null
        val fileMtime = syncFile.lastModified()
        val lastAppliedVersion = metaPrefs.getLong(KEY_LAST_APPLIED_SYNC_MS, -1L)
        if (fileMtime <= 0L || fileMtime <= lastAppliedVersion) {
            return null
        }
        val decoded = runCatching {
            val raw = syncFile.readText(StandardCharsets.UTF_8)
            FabulariumSettingsSyncCodec.decode(raw)
        }.getOrNull() ?: return null
        if (decoded.updatedAtMs <= lastAppliedVersion) {
            return null
        }
        return decoded.updatedAtMs to decoded
    }

    private fun applySnapshotToPrefs(pair: Pair<Long, FabulariumSettingsSyncSnapshot>) {
        val (versionMs, snap) = pair
        prefs.edit()
            .putString(PreferencesActivity.KEY_PREF_DEFAULT_FONT_SIZE_TEXT_BUF, snap.textBufFontSizeSp.toString())
            .putString(PreferencesActivity.KEY_PREF_DEFAULT_FONT_SIZE_TEXT_GRID, snap.textGridFontSizeSp.toString())
            .putString(PreferencesActivity.KEY_PREF_DEFAULT_LEADING_TEXT_BUF, String.format(Locale.US, "%.2f", snap.textBufLeadingMult))
            .putString(PreferencesActivity.KEY_PREF_WIN_BGCOLOR, snap.winBgColor)
            .putBoolean(PreferencesActivity.KEY_PREF_SYNC_SCREEN_BACKGROUND, snap.syncScreenBackground)
            .putString(PreferencesActivity.KEY_PREF_BORDER_STYLE, encodeBorderPreference(snap.showWindowBorders))
            .putBoolean(PreferencesActivity.KEY_PREF_DEFAULT_AUTO_RESIZE_LARGE_IMAGES, snap.autoResizeImages)
            .putBoolean(PreferencesActivity.KEY_PREF_ENABLE_GRAPHICS, snap.enableGraphics)
            .putBoolean(PreferencesActivity.KEY_PREF_ENABLE_SOUNDS, snap.enableSounds)
            .putBoolean(PreferencesActivity.KEY_PREF_ENABLE_HYPERLINKS, snap.enableHyperlinks)
            .putBoolean(PreferencesActivity.KEY_PREF_ENABLE_DATETIME, snap.enableDateTime)
            .putBoolean(PreferencesActivity.KEY_PREF_ENABLE_TIMER, snap.enableTimer)
            .putBoolean(PreferencesActivity.KEY_PREF_ENABLE_TTS, snap.enableTts)
            .putString(PreferencesActivity.KEY_PREF_TTS_RATE, String.format(Locale.US, "%.2f", snap.ttsRate))
            .putString(PreferencesActivity.KEY_PREF_TTS_PITCH, String.format(Locale.US, "%.2f", snap.ttsPitch))
            .putString(PreferencesActivity.KEY_PREF_BYTE_ORDER, snap.byteOrder)
            .putString(PreferencesActivity.KEY_PREF_DEFAULT_CHARSET, snap.defaultCharset)
            .putBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_JS, snap.htmlEnableJs)
            .putBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_DOM, snap.htmlEnableDomStorage)
            .putBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_ZOOM, snap.htmlEnableZoomControls)
            .putString(PreferencesActivity.KEY_PREF_SERVER_URL, snap.serverUrl)
            .putBoolean(PreferencesActivity.KEY_PREF_BUILTIN_KEYBOARD, snap.useBuiltinKeyboard)
            .putBoolean(PreferencesActivity.KEY_PREF_GLIDE_TYPING, snap.glideTypingEnabled)
            .putBoolean(QuickCommandChipDefaults.KEY_PREF_SHOW_HISTORY_CHIPS, snap.showCommandHistory)
            .putBoolean(QuickCommandChipDefaults.KEY_PREF_TAP_WORD_INSERT, snap.tapWordToInsert)
            .putString(QuickCommandChipDefaults.KEY_PREF_QUICK_CHIPS, snap.quickChipsJson)
            .apply()
        metaPrefs.edit().putLong(KEY_LAST_APPLIED_SYNC_MS, versionMs).apply()
    }

    private fun persistSyncSnapshot(state: FabulariumSettingsState) {
        val nowMs = maxOf(System.currentTimeMillis(), metaPrefs.getLong(KEY_LAST_APPLIED_SYNC_MS, 0L) + 1L)
        val snap = FabulariumSettingsSyncSnapshot(
            updatedAtMs = nowMs,
            textBufFontSizeSp = state.textBufFontSizeSp,
            textGridFontSizeSp = state.textGridFontSizeSp,
            textBufLeadingMult = state.textBufLeadingMult,
            winBgColor = state.winBgColor,
            syncScreenBackground = state.syncScreenBackground,
            showWindowBorders = state.showWindowBorders,
            autoResizeImages = state.autoResizeImages,
            enableGraphics = state.enableGraphics,
            enableSounds = state.enableSounds,
            enableHyperlinks = state.enableHyperlinks,
            enableDateTime = state.enableDateTime,
            enableTimer = state.enableTimer,
            enableTts = state.enableTts,
            ttsRate = state.ttsRate,
            ttsPitch = state.ttsPitch,
            byteOrder = state.byteOrder,
            defaultCharset = state.defaultCharset,
            htmlEnableJs = state.htmlEnableJs,
            htmlEnableDomStorage = state.htmlEnableDomStorage,
            htmlEnableZoomControls = state.htmlEnableZoomControls,
            serverUrl = state.serverUrl,
            useBuiltinKeyboard = state.useBuiltinKeyboard,
            glideTypingEnabled = state.glideTypingEnabled,
            showCommandHistory = state.showCommandHistory,
            tapWordToInsert = state.tapWordToInsert,
            quickChipsJson = QuickCommandChipDefaults.encode(state.quickChips)
        )
        runCatching {
            val encoded = FabulariumSettingsSyncCodec.encode(snap)
            val tmp = File(syncFile.parentFile, "$SYNC_FILE_NAME.tmp.${android.os.Process.myPid()}")
            FileOutputStream(tmp).use { out ->
                out.write(encoded.toByteArray(StandardCharsets.UTF_8))
                out.fd.sync()
            }
            if (syncFile.exists()) {
                syncFile.delete()
            }
            if (tmp.renameTo(syncFile)) {
                metaPrefs.edit().putLong(KEY_LAST_APPLIED_SYNC_MS, nowMs).apply()
            } else {
                tmp.delete()
            }
        }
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
            useBuiltinKeyboard = prefs.getBoolean(PreferencesActivity.KEY_PREF_BUILTIN_KEYBOARD, true),
            glideTypingEnabled = prefs.getBoolean(PreferencesActivity.KEY_PREF_GLIDE_TYPING, true),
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
        private const val SYNC_FILE_NAME = "fabularium_compose_settings_sync_v1.json"
        private const val META_PREFS_NAME = "fabularium_compose_settings_sync_meta"
        private const val KEY_LAST_APPLIED_SYNC_MS = "last_applied_sync_ms"

        @JvmStatic
        fun getDefaultPrefs(context: Context): SharedPreferences {
            val appCtx = context.applicationContext ?: context
            return appCtx.getSharedPreferences("${appCtx.packageName}_preferences", Context.MODE_PRIVATE)
        }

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

internal data class FabulariumSettingsSyncSnapshot(
    val updatedAtMs: Long,
    val textBufFontSizeSp: Int,
    val textGridFontSizeSp: Int,
    val textBufLeadingMult: Float,
    val winBgColor: String,
    val syncScreenBackground: Boolean,
    val showWindowBorders: Boolean,
    val autoResizeImages: Boolean,
    val enableGraphics: Boolean,
    val enableSounds: Boolean,
    val enableHyperlinks: Boolean,
    val enableDateTime: Boolean,
    val enableTimer: Boolean,
    val enableTts: Boolean,
    val ttsRate: Float,
    val ttsPitch: Float,
    val byteOrder: String,
    val defaultCharset: String,
    val htmlEnableJs: Boolean,
    val htmlEnableDomStorage: Boolean,
    val htmlEnableZoomControls: Boolean,
    val serverUrl: String,
    val useBuiltinKeyboard: Boolean = true,
    val glideTypingEnabled: Boolean = true,
    val showCommandHistory: Boolean,
    val tapWordToInsert: Boolean,
    val quickChipsJson: String
)

internal object FabulariumSettingsSyncCodec {

    fun encode(s: FabulariumSettingsSyncSnapshot): String {
        val sb = StringBuilder(512)
        sb.append('{')
        appendField(sb, "updatedAtMs", s.updatedAtMs, first = true)
        appendField(sb, "textBufFontSizeSp", s.textBufFontSizeSp.toLong())
        appendField(sb, "textGridFontSizeSp", s.textGridFontSizeSp.toLong())
        appendStringField(sb, "textBufLeadingMult", String.format(Locale.US, "%.2f", s.textBufLeadingMult))
        appendStringField(sb, "winBgColor", s.winBgColor)
        appendBoolField(sb, "syncScreenBackground", s.syncScreenBackground)
        appendBoolField(sb, "showWindowBorders", s.showWindowBorders)
        appendBoolField(sb, "autoResizeImages", s.autoResizeImages)
        appendBoolField(sb, "enableGraphics", s.enableGraphics)
        appendBoolField(sb, "enableSounds", s.enableSounds)
        appendBoolField(sb, "enableHyperlinks", s.enableHyperlinks)
        appendBoolField(sb, "enableDateTime", s.enableDateTime)
        appendBoolField(sb, "enableTimer", s.enableTimer)
        appendBoolField(sb, "enableTts", s.enableTts)
        appendStringField(sb, "ttsRate", String.format(Locale.US, "%.2f", s.ttsRate))
        appendStringField(sb, "ttsPitch", String.format(Locale.US, "%.2f", s.ttsPitch))
        appendStringField(sb, "byteOrder", s.byteOrder)
        appendStringField(sb, "defaultCharset", s.defaultCharset)
        appendBoolField(sb, "htmlEnableJs", s.htmlEnableJs)
        appendBoolField(sb, "htmlEnableDomStorage", s.htmlEnableDomStorage)
        appendBoolField(sb, "htmlEnableZoomControls", s.htmlEnableZoomControls)
        appendStringField(sb, "serverUrl", s.serverUrl)
        appendBoolField(sb, "useBuiltinKeyboard", s.useBuiltinKeyboard)
        appendBoolField(sb, "glideTypingEnabled", s.glideTypingEnabled)
        appendBoolField(sb, "showCommandHistory", s.showCommandHistory)
        appendBoolField(sb, "tapWordToInsert", s.tapWordToInsert)
        appendStringField(sb, "quickChipsJson", s.quickChipsJson)
        sb.append('}')
        return sb.toString()
    }

    fun decode(raw: String?): FabulariumSettingsSyncSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val fields = JsonObjectParser(raw).parseObject()
            val defaults = FabulariumSettingsState()
            FabulariumSettingsSyncSnapshot(
                updatedAtMs = (fields["updatedAtMs"] as? Number)?.toLong() ?: return null,
                textBufFontSizeSp = ((fields["textBufFontSizeSp"] as? Number)?.toInt()
                    ?: defaults.textBufFontSizeSp).coerceIn(8, 48),
                textGridFontSizeSp = ((fields["textGridFontSizeSp"] as? Number)?.toInt()
                    ?: defaults.textGridFontSizeSp).coerceIn(8, 36),
                textBufLeadingMult = ((fields["textBufLeadingMult"] as? String)?.toFloatOrNull()
                    ?: (fields["textBufLeadingMult"] as? Number)?.toFloat()
                    ?: defaults.textBufLeadingMult).coerceIn(1.0f, 2.5f),
                winBgColor = (fields["winBgColor"] as? String) ?: defaults.winBgColor,
                syncScreenBackground = (fields["syncScreenBackground"] as? Boolean) ?: defaults.syncScreenBackground,
                showWindowBorders = (fields["showWindowBorders"] as? Boolean) ?: defaults.showWindowBorders,
                autoResizeImages = (fields["autoResizeImages"] as? Boolean) ?: defaults.autoResizeImages,
                enableGraphics = (fields["enableGraphics"] as? Boolean) ?: defaults.enableGraphics,
                enableSounds = (fields["enableSounds"] as? Boolean) ?: defaults.enableSounds,
                enableHyperlinks = (fields["enableHyperlinks"] as? Boolean) ?: defaults.enableHyperlinks,
                enableDateTime = (fields["enableDateTime"] as? Boolean) ?: defaults.enableDateTime,
                enableTimer = (fields["enableTimer"] as? Boolean) ?: defaults.enableTimer,
                enableTts = (fields["enableTts"] as? Boolean) ?: defaults.enableTts,
                ttsRate = ((fields["ttsRate"] as? String)?.toFloatOrNull()
                    ?: (fields["ttsRate"] as? Number)?.toFloat()
                    ?: defaults.ttsRate).coerceIn(0.25f, 4.0f),
                ttsPitch = ((fields["ttsPitch"] as? String)?.toFloatOrNull()
                    ?: (fields["ttsPitch"] as? Number)?.toFloat()
                    ?: defaults.ttsPitch).coerceIn(0.25f, 4.0f),
                byteOrder = (fields["byteOrder"] as? String) ?: defaults.byteOrder,
                defaultCharset = (fields["defaultCharset"] as? String) ?: defaults.defaultCharset,
                htmlEnableJs = (fields["htmlEnableJs"] as? Boolean) ?: defaults.htmlEnableJs,
                htmlEnableDomStorage = (fields["htmlEnableDomStorage"] as? Boolean) ?: defaults.htmlEnableDomStorage,
                htmlEnableZoomControls = (fields["htmlEnableZoomControls"] as? Boolean) ?: defaults.htmlEnableZoomControls,
                serverUrl = (fields["serverUrl"] as? String) ?: defaults.serverUrl,
                useBuiltinKeyboard = (fields["useBuiltinKeyboard"] as? Boolean) ?: defaults.useBuiltinKeyboard,
                glideTypingEnabled = (fields["glideTypingEnabled"] as? Boolean) ?: defaults.glideTypingEnabled,
                showCommandHistory = (fields["showCommandHistory"] as? Boolean) ?: defaults.showCommandHistory,
                tapWordToInsert = (fields["tapWordToInsert"] as? Boolean) ?: defaults.tapWordToInsert,
                quickChipsJson = (fields["quickChipsJson"] as? String)
                    ?: QuickCommandChipDefaults.encode(defaults.quickChips)
            )
        }.getOrNull()
    }

    private fun appendField(sb: StringBuilder, key: String, value: Long, first: Boolean = false) {
        if (!first) sb.append(',')
        appendJsonString(sb, key)
        sb.append(':').append(value)
    }

    private fun appendBoolField(sb: StringBuilder, key: String, value: Boolean) {
        sb.append(',')
        appendJsonString(sb, key)
        sb.append(':').append(value)
    }

    private fun appendStringField(sb: StringBuilder, key: String, value: String) {
        sb.append(',')
        appendJsonString(sb, key)
        sb.append(':')
        appendJsonString(sb, value)
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class JsonObjectParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            expect('{')
            skipWhitespace()
            if (peek() == '}') {
                pos++
                skipWhitespace()
                require(pos == src.length)
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                val value = readValue()
                map[key] = value
                skipWhitespace()
                when (val next = peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> throw IllegalArgumentException("Unexpected separator '$next' at $pos")
                }
            }
            skipWhitespace()
            require(pos == src.length)
            return map
        }

        private fun readValue(): Any? {
            skipWhitespace()
            return when (val ch = peek()) {
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                else -> if (ch == '-' || ch.isDigit()) readNumber() else throw IllegalArgumentException("Unexpected '$ch' at $pos")
            }
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        require(pos < src.length)
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> out.append(esc)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                require(pos + 4 <= src.length)
                                val code = src.substring(pos, pos + 4).toInt(16)
                                pos += 4
                                out.append(code.toChar())
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    else -> out.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalArgumentException("Invalid boolean at $pos")
            }
        }

        private fun readNull(): Any? {
            require(src.startsWith("null", pos))
            pos += 4
            return null
        }

        private fun readNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            var isFloat = false
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E' || src[pos] == '+' || src[pos] == '-')) {
                if (src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E') isFloat = true
                pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char {
            require(pos < src.length)
            return src[pos]
        }

        private fun expect(expected: Char) {
            val ch = peek()
            require(ch == expected) { "Expected '$expected' at $pos but found '$ch'" }
            pos++
        }
    }
}
