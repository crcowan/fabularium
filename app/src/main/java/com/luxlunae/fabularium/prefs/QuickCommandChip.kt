package com.luxlunae.fabularium.prefs

import java.util.Locale

/**
 * User-customizable quick-action chip shown above the docked command bar during Glk line input.
 *
 * When [autoSubmit] is true, tapping the chip immediately dispatches [command] as a completed
 * `evtype_LineInput`. When false, tapping inserts [command] into the active `TextField` draft
 * so the player can complete arguments (for example `EXAMINE ` + tapped noun from the transcript).
 */
data class QuickCommandChip(
    val id: String,
    val label: String,
    val command: String,
    val autoSubmit: Boolean = true
)

object QuickCommandChipDefaults {
    const val KEY_PREF_QUICK_CHIPS = "pref_quickCommandChips"
    const val KEY_PREF_SHOW_HISTORY_CHIPS = "pref_showCommandHistory"
    const val KEY_PREF_TAP_WORD_INSERT = "pref_tapWordToInsert"

    val DEFAULT_CHIPS: List<QuickCommandChip> = listOf(
        QuickCommandChip("look", "LOOK", "look", autoSubmit = true),
        QuickCommandChip("inv", "INV", "inventory", autoSubmit = true),
        QuickCommandChip("n", "N", "n", autoSubmit = true),
        QuickCommandChip("s", "S", "s", autoSubmit = true),
        QuickCommandChip("e", "E", "e", autoSubmit = true),
        QuickCommandChip("w", "W", "w", autoSubmit = true),
        QuickCommandChip("ne", "NE", "ne", autoSubmit = true),
        QuickCommandChip("nw", "NW", "nw", autoSubmit = true),
        QuickCommandChip("se", "SE", "se", autoSubmit = true),
        QuickCommandChip("sw", "SW", "sw", autoSubmit = true),
        QuickCommandChip("up", "UP", "u", autoSubmit = true),
        QuickCommandChip("down", "DOWN", "d", autoSubmit = true),
        QuickCommandChip("examine", "EXAM", "x ", autoSubmit = false),
        QuickCommandChip("take", "TAKE", "take ", autoSubmit = false),
        QuickCommandChip("undo", "UNDO", "undo", autoSubmit = true),
        QuickCommandChip("wait", "WAIT", "z", autoSubmit = true),
        QuickCommandChip("save", "SAVE", "save", autoSubmit = true),
        QuickCommandChip("restore", "RESTORE", "restore", autoSubmit = true)
    )

    fun encode(chips: List<QuickCommandChip>): String {
        val sb = StringBuilder(chips.size * 64 + 4)
        sb.append('[')
        chips.forEachIndexed { index, chip ->
            if (index > 0) sb.append(',')
            sb.append("{\"id\":")
            appendJsonString(sb, chip.id)
            sb.append(",\"label\":")
            appendJsonString(sb, chip.label)
            sb.append(",\"command\":")
            appendJsonString(sb, chip.command)
            sb.append(",\"autoSubmit\":")
            sb.append(chip.autoSubmit)
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    fun decode(raw: String?): List<QuickCommandChip> {
        if (raw.isNullOrBlank()) {
            return DEFAULT_CHIPS
        }
        return try {
            val parsed = JsonChipArrayParser(raw).parseArray()
            parsed.ifEmpty { DEFAULT_CHIPS }
        } catch (_: Exception) {
            DEFAULT_CHIPS
        }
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

    /**
     * Minimal self-contained JSON parser so quick-chip persistence works identically in pure JVM
     * unit tests (where Android's stubbed `org.json` throws) and on Android devices.
     */
    private class JsonChipArrayParser(private val src: String) {
        private var pos = 0

        fun parseArray(): List<QuickCommandChip> {
            skipWhitespace()
            expect('[')
            skipWhitespace()
            if (peek() == ']') {
                pos++
                skipWhitespace()
                require(pos == src.length) { "Trailing JSON content" }
                return emptyList()
            }
            val result = mutableListOf<QuickCommandChip>()
            var idx = 0
            while (true) {
                skipWhitespace()
                parseChipObject(idx)?.let { result.add(it) }
                idx++
                skipWhitespace()
                when (val next = peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }
                    else -> throw IllegalArgumentException("Unexpected array separator '$next' at $pos")
                }
            }
            skipWhitespace()
            require(pos == src.length) { "Trailing JSON content" }
            return result
        }

        private fun parseChipObject(index: Int): QuickCommandChip? {
            skipWhitespace()
            expect('{')
            skipWhitespace()
            var id = ""
            var label = ""
            var command = ""
            var autoSubmit = true

            if (peek() != '}') {
                while (true) {
                    skipWhitespace()
                    val key = readString()
                    skipWhitespace()
                    expect(':')
                    skipWhitespace()
                    when (key) {
                        "id" -> id = readString()
                        "label" -> label = readString()
                        "command" -> command = readString()
                        "autoSubmit" -> autoSubmit = readBoolean()
                        else -> skipValue()
                    }
                    skipWhitespace()
                    when (val next = peek()) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            break
                        }
                        else -> throw IllegalArgumentException("Unexpected object token '$next' at $pos")
                    }
                }
            } else {
                pos++
            }

            val cleanLabel = label.trim()
            if (cleanLabel.isEmpty() || command.isEmpty()) return null
            val resolvedId = id.ifBlank { "chip_${index}_${cleanLabel.lowercase(Locale.ROOT)}" }
            return QuickCommandChip(
                id = resolvedId,
                label = cleanLabel,
                command = command,
                autoSubmit = autoSubmit
            )
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        require(pos < src.length) { "Unterminated escape" }
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> out.append(esc)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                require(pos + 4 <= src.length) { "Incomplete unicode escape" }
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
            return when {
                src.startsWith("true", pos) -> {
                    pos += 4
                    true
                }
                src.startsWith("false", pos) -> {
                    pos += 5
                    false
                }
                else -> throw IllegalArgumentException("Expected boolean at $pos")
            }
        }

        private fun skipValue() {
            skipWhitespace()
            when (val ch = peek()) {
                '"' -> readString()
                '{' -> {
                    pos++
                    skipWhitespace()
                    if (peek() == '}') {
                        pos++
                        return
                    }
                    while (true) {
                        skipWhitespace()
                        readString()
                        skipWhitespace()
                        expect(':')
                        skipValue()
                        skipWhitespace()
                        when (peek()) {
                            ',' -> pos++
                            '}' -> {
                                pos++
                                return
                            }
                            else -> throw IllegalArgumentException("Malformed object while skipping at $pos")
                        }
                    }
                }
                '[' -> {
                    pos++
                    skipWhitespace()
                    if (peek() == ']') {
                        pos++
                        return
                    }
                    while (true) {
                        skipValue()
                        skipWhitespace()
                        when (peek()) {
                            ',' -> pos++
                            ']' -> {
                                pos++
                                return
                            }
                            else -> throw IllegalArgumentException("Malformed array while skipping at $pos")
                        }
                    }
                }
                't' -> readBoolean()
                'f' -> readBoolean()
                'n' -> {
                    require(src.startsWith("null", pos)) { "Invalid token at $pos" }
                    pos += 4
                }
                else -> {
                    require(ch == '-' || ch in '0'..'9') { "Unexpected value '$ch' at $pos" }
                    while (pos < src.length && src[pos] in "0123456789+-.eE") {
                        pos++
                    }
                }
            }
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        private fun peek(): Char {
            require(pos < src.length) { "Unexpected end of JSON" }
            return src[pos]
        }

        private fun expect(expected: Char) {
            val actual = peek()
            require(actual == expected) { "Expected '$expected' at $pos but found '$actual'" }
            pos++
        }
    }
}

/**
 * Pure text helpers for tap-to-insert word extraction and smart whitespace appending on the
 * Compose transcript command bar.
 */
object CommandTranscriptInputHelper {

    /**
     * Extracts a clean IF word (letters, digits, apostrophes/hyphens within words) around [offset].
     */
    fun extractWordAtOffset(text: CharSequence, offset: Int): String? {
        if (text.isEmpty() || offset < 0 || offset >= text.length) {
            return null
        }
        var start = offset
        var end = offset

        if (!isWordChar(text[offset])) {
            // Allow tapping immediately after a word
            if (offset > 0 && isWordChar(text[offset - 1])) {
                start = offset - 1
                end = offset - 1
            } else {
                return null
            }
        }

        while (start > 0 && isWordChar(text[start - 1])) {
            start--
        }
        while (end + 1 < text.length && isWordChar(text[end + 1])) {
            end++
        }

        val raw = text.subSequence(start, end + 1).toString()
            .trim { !it.isLetterOrDigit() }
        return raw.takeIf { it.isNotEmpty() && it.length <= 100 }
    }

    /**
     * Appends [word] to [currentDraft] with a single separator space when needed.
     */
    fun appendWordToDraft(currentDraft: String, word: String): String {
        val clean = word.trim()
        if (clean.isEmpty()) return currentDraft
        if (currentDraft.isEmpty()) return clean
        val needsSpace = !currentDraft.last().isWhitespace()
        return if (needsSpace) "$currentDraft $clean" else "$currentDraft$clean"
    }

    /**
     * Prepends [command] to [history] (capped at [maxEntries]) without consecutive duplicates.
     */
    fun recordHistory(history: List<String>, command: String, maxEntries: Int = 40): List<String> {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return history
        if (history.firstOrNull() == trimmed) return history
        val filtered = history.filterNot { it == trimmed }
        return (listOf(trimmed) + filtered).take(maxEntries)
    }

    private fun isWordChar(ch: Char): Boolean {
        return ch.isLetterOrDigit() || ch == '\'' || ch == '-' || ch == '\u2019'
    }
}
