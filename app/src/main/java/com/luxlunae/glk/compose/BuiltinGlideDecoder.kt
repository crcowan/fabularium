package com.luxlunae.glk.compose

import com.luxlunae.fabularium.play.GueMapDocument
import com.luxlunae.glk.repository.GlkWindowNode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

internal data class GlidePoint(
    val x: Float,
    val y: Float,
    val timestampMs: Long = 0L
)

/**
 * Extracts active game vocabulary and short-term command bigrams dynamically from the visible Glk
 * transcript, status bar, active `.gmp` map room titles, and recent command history so
 * game-specific fantasy/sci-fi nouns and repeated verb-noun idioms decode accurately.
 */
internal object StoryVocabularyExtractor {
    private val WORD_REGEX = Regex("[A-Za-z]{2,20}")

    fun extract(
        windowsById: Map<Int, GlkWindowNode>,
        mapDoc: GueMapDocument? = null,
        commandHistory: List<String> = emptyList(),
        maxWords: Int = 350
    ): Set<String> {
        val result = LinkedHashSet<String>(min(maxWords, 256))

        for (cmd in commandHistory.take(40)) {
            collectWordsFromText(cmd, result, maxWords)
            if (result.size >= maxWords) return result
        }

        for (node in windowsById.values) {
            when (node) {
                is GlkWindowNode.TextGrid -> {
                    for (line in node.lines) {
                        collectWordsFromText(line.plainText, result, maxWords)
                        if (result.size >= maxWords) return result
                    }
                }
                is GlkWindowNode.TextBuffer -> {
                    val recentRuns = if (node.runs.size > 140) {
                        node.runs.subList(node.runs.size - 140, node.runs.size)
                    } else {
                        node.runs
                    }
                    for (i in recentRuns.indices.reversed()) {
                        collectWordsFromText(recentRuns[i].text, result, maxWords)
                        if (result.size >= maxWords) return result
                    }
                }
                is GlkWindowNode.Pair,
                is GlkWindowNode.Graphics -> Unit
            }
        }

        if (mapDoc != null) {
            for (room in mapDoc.rooms) {
                collectWordsFromText(room.singleLineTitle, result, maxWords)
                if (result.size >= maxWords) return result
            }
        }

        return result
    }

    /**
     * Builds recency-weighted consecutive word transition counts (`word[i] -> word[i+1]`) from the
     * player's submitted [commandHistory] (newest first).
     */
    fun extractCommandBigrams(
        commandHistory: List<String>,
        maxCommands: Int = 80
    ): Map<String, Map<String, Int>> {
        if (commandHistory.isEmpty()) return emptyMap()
        val counts = HashMap<String, MutableMap<String, Int>>(32)
        val limit = min(commandHistory.size, maxCommands)
        for (idx in 0 until limit) {
            val cmd = commandHistory[idx]
            if (cmd.isBlank()) continue
            val weight = if (idx < 12) 2 else 1
            var prev: String? = null
            for (match in WORD_REGEX.findAll(cmd)) {
                val lower = match.value.lowercase(Locale.US)
                if (prev != null) {
                    val inner = counts.getOrPut(prev) { LinkedHashMap() }
                    inner[lower] = (inner[lower] ?: 0) + weight
                }
                prev = lower
            }
        }
        return counts
    }

    private fun collectWordsFromText(
        text: String,
        dest: MutableSet<String>,
        maxWords: Int
    ) {
        if (text.isBlank()) return
        for (match in WORD_REGEX.findAll(text)) {
            val lower = match.value.lowercase(Locale.US)
            if (lower.length in 2..20) {
                dest.add(lower)
                if (dest.size >= maxWords) return
            }
        }
    }
}

/**
 * Geometric + statistical QWERTY gesture (glide typing) & prefix-completion engine tuned for
 * Interactive Fiction.
 *
 * Combines spatial start-key bucketing, curvature/inflection corner weighting, double-letter
 * velocity/dwell detection, monotonic DP checkpoint alignment, built-in story binary dictionaries,
 * live transcript vocabulary, and session `<verb, noun>` command bigrams.
 */
internal object BuiltinGlideDecoder {

    private const val RESAMPLE_COUNT = 24
    private const val FLOATS_PER_TRACE = RESAMPLE_COUNT * 2
    private const val MAX_START_END_DIST = 2.05f
    private const val GAME_DICT_BONUS = 0.24f
    private const val LIVE_SCREEN_BONUS = 0.16f
    private const val IF_STARTER_BONUS = 0.07f
    private const val IF_OBJECT_AFTER_VERB_BONUS = 0.04f
    private const val MAX_BIGRAM_BONUS = 0.14f
    private const val DOUBLE_DWELL_BONUS = 0.085f

    private val IF_STARTER_WORDS = setOf(
        "look", "examine", "take", "get", "open", "close", "read", "go",
        "north", "south", "east", "west", "northeast", "northwest", "southeast", "southwest",
        "up", "down", "in", "out", "enter", "exit", "inventory", "wait",
        "undo", "save", "restore", "help", "quit", "drop", "put", "give",
        "unlock", "lock", "turn", "push", "pull", "attack", "ask", "tell",
        "talk", "search", "wear", "eat", "drink", "light", "climb", "move"
    )

    private val IF_TRANSITIVE_VERBS = setOf(
        "open", "close", "examine", "take", "get", "read", "drop", "unlock",
        "lock", "push", "pull", "attack", "hit", "kill", "eat", "drink",
        "wear", "remove", "search", "break", "light", "burn", "cut", "climb",
        "enter", "move", "touch", "smell", "turn", "flip", "press", "give",
        "put", "ask", "tell", "talk", "throw", "use", "show", "wave"
    )

    private val HINT_STOPWORDS = setOf(
        "the", "and", "you", "your", "are", "was", "were", "have", "has", "had",
        "for", "with", "from", "that", "this", "there", "here", "into", "onto",
        "can", "could", "would", "should", "will", "not", "but", "all", "one",
        "two", "three", "some", "any", "its", "it", "is", "in", "on", "at",
        "to", "of", "as", "by", "or", "an", "no", "yes", "nothing", "something"
    )

    /**
     * Exact normalized key centers matching [BuiltinIfKeyboard]'s 3-row letter layout in
     * `[0..10] x [0..3]` grid coordinates (Row 0 = q..p, Row 1 = a..l indented 0.5, Row 2 = z..m).
     */
    val KEY_POS: Map<Char, GlidePoint> = buildMap {
        val row0 = "qwertyuiop"
        row0.forEachIndexed { idx, ch -> put(ch, GlidePoint(idx + 0.5f, 0.5f)) }
        val row1 = "asdfghjkl"
        row1.forEachIndexed { idx, ch -> put(ch, GlidePoint(idx + 1.0f, 1.5f)) }
        // Row 2 has Shift(1.45) + 7 letter keys(1.0 each) + Backspace(1.45) = 9.9 total units.
        val row2Scale = 10f / 9.9f
        val row2 = "zxcvbnm"
        row2.forEachIndexed { idx, ch ->
            put(ch, GlidePoint((1.45f + idx + 0.5f) * row2Scale, 2.5f))
        }
    }

    private data class WordTemplate(
        val word: String,
        val firstChar: Char,
        val lastChar: Char,
        val firstPos: GlidePoint,
        val lastPos: GlidePoint,
        val idealLength: Float,
        val trace: FloatArray,
        val keyPoints: FloatArray,
        val vertexWeights: FloatArray,
        val doubleKeyIndices: IntArray,
        val rankPenalty: Float
    )

    private data class LexiconIndex(
        val byStartChar: Map<Char, List<WordTemplate>>,
        val wordSet: Set<String>
    )

    private val lexiconIndex: LexiconIndex by lazy {
        val rawWords = loadBundledWordList()
        val seen = HashSet<String>(rawWords.size)
        val buckets = HashMap<Char, MutableList<WordTemplate>>(32)
        rawWords.forEachIndexed { idx, w ->
            if (seen.add(w)) {
                val penalty = when {
                    idx < 120 -> 0.0f
                    idx < 500 -> 0.05f
                    else -> 0.09f + 0.14f * min(1f, idx / 2500f)
                }
                buildTemplate(w, penalty)?.let { tmpl ->
                    buckets.getOrPut(tmpl.firstChar) { ArrayList() }.add(tmpl)
                }
            }
        }
        LexiconIndex(byStartChar = buckets, wordSet = seen)
    }

    private val dynamicTemplateCache = object : LinkedHashMap<String, WordTemplate?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WordTemplate?>?): Boolean = size > 2048
    }

    /**
     * Triggers lazy dictionary load + template construction so calling [decode] never performs
     * blocking I/O on its first invocation. Call from a background dispatcher.
     */
    fun warmUp() {
        lexiconIndex
    }

    /**
     * Backward-compatible convenience overload using only [dynamicWords] (live screen words).
     */
    fun decode(
        points: List<GlidePoint>,
        dynamicWords: Set<String> = emptySet(),
        maxResults: Int = 3
    ): List<String> = decode(
        points = points,
        vocabContext = StoryVocabularyContext(liveScreenWords = dynamicWords),
        maxResults = maxResults
    )

    /**
     * Decodes a swiped polyline expressed in normalized `[0..10] x [0..3]` QWERTY key coordinates
     * into up to [maxResults] ranked lowercase candidate words.
     */
    fun decode(
        points: List<GlidePoint>,
        vocabContext: StoryVocabularyContext,
        maxResults: Int = 5
    ): List<String> {
        if (points.size < 2 || maxResults <= 0) return emptyList()

        val sampled = FloatArray(FLOATS_PER_TRACE)
        val smoothed = smoothGesturePoints(points)
        val gestureLen = resamplePath(smoothed, sampled)
        val startX = sampled[0]
        val startY = sampled[1]
        val endX = sampled[FLOATS_PER_TRACE - 2]
        val endY = sampled[FLOATS_PER_TRACE - 1]
        val gestureCorners = extractSalientCorners(smoothed)
        val motionStats = analyzeMotionStats(points)

        val builtInDict = vocabContext.builtInDict
        val liveWords = vocabContext.liveScreenWords
        val preceding = vocabContext.precedingWord.lowercase(Locale.US)
        val precedingBigrams = vocabContext.commandBigrams[preceding].orEmpty()
        val expectStarter = preceding.isBlank()
        val expectObject = IF_TRANSITIVE_VERBS.contains(preceding)

        val scored = ArrayList<Pair<String, Float>>(24)
        val evaluatedWords = HashSet<String>(min(builtInDict.words.size + liveWords.size + 64, 4096))
        val dpScratch = CheckpointDpScratch()
        val index = lexiconIndex

        fun contextualAdjustment(word: String, inGameDict: Boolean, inLiveScreen: Boolean): Float {
            var adj = 0f
            if (inGameDict) adj += GAME_DICT_BONUS
            if (inLiveScreen) adj += LIVE_SCREEN_BONUS
            val bigramCount = precedingBigrams[word] ?: 0
            if (bigramCount > 0) {
                adj += min(MAX_BIGRAM_BONUS, bigramCount * 0.045f)
            }
            if (expectStarter && IF_STARTER_WORDS.contains(word)) {
                adj += IF_STARTER_BONUS
            } else if (expectObject && !IF_TRANSITIVE_VERBS.contains(word) && !HINT_STOPWORDS.contains(word)) {
                adj += IF_OBJECT_AFTER_VERB_BONUS
            }
            return adj
        }

        // 1. Evaluate spatially pruned built-in English + IF templates whose start key is near startPos.
        for ((startChar, startPos) in KEY_POS) {
            if (hypot(startX - startPos.x, startY - startPos.y) > MAX_START_END_DIST) continue
            val bucket = index.byStartChar[startChar] ?: continue
            for (tmpl in bucket) {
                val endDist = hypot(endX - tmpl.lastPos.x, endY - tmpl.lastPos.y)
                if (endDist > MAX_START_END_DIST) continue
                evaluatedWords.add(tmpl.word)
                val inGameDict = builtInDict.matchesWord(tmpl.word)
                val inLiveScreen = liveWords.contains(tmpl.word)
                val bonus = contextualAdjustment(tmpl.word, inGameDict, inLiveScreen)
                val score = scoreCandidate(
                    tmpl = tmpl,
                    sampled = sampled,
                    gestureLen = gestureLen,
                    startX = startX,
                    startY = startY,
                    endX = endX,
                    endY = endY,
                    gestureCorners = gestureCorners,
                    motionStats = motionStats,
                    rawPoints = points,
                    contextualBonus = bonus,
                    dp = dpScratch
                ) ?: continue
                scored.add(tmpl.word to score)
            }
        }

        // 2. Evaluate game-specific words (live screen / map / history + built-in binary dictionary)
        // that were not already evaluated in step 1.
        fun evaluateExtraWord(word: String, defaultRankPenalty: Float, inGameDict: Boolean, inLiveScreen: Boolean) {
            if (word.length < 2 || index.wordSet.contains(word) || !evaluatedWords.add(word)) return
            val firstCh = word[0].lowercaseChar()
            val lastCh = word[word.length - 1].lowercaseChar()
            val firstPos = KEY_POS[firstCh] ?: return
            val lastPos = KEY_POS[lastCh] ?: return
            if (hypot(startX - firstPos.x, startY - firstPos.y) > MAX_START_END_DIST) return
            if (hypot(endX - lastPos.x, endY - lastPos.y) > MAX_START_END_DIST) return

            val tmpl = getOrBuildDynamicTemplate(word, defaultRankPenalty) ?: return
            val bonus = contextualAdjustment(word, inGameDict, inLiveScreen)
            val score = scoreCandidate(
                tmpl = tmpl,
                sampled = sampled,
                gestureLen = gestureLen,
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                gestureCorners = gestureCorners,
                motionStats = motionStats,
                rawPoints = points,
                contextualBonus = bonus,
                dp = dpScratch
            ) ?: return
            scored.add(tmpl.word to score)
        }

        for (word in liveWords) {
            evaluateExtraWord(
                word = word,
                defaultRankPenalty = 0.08f,
                inGameDict = builtInDict.matchesWord(word),
                inLiveScreen = true
            )
        }

        for (word in builtInDict.words) {
            evaluateExtraWord(
                word = word,
                defaultRankPenalty = 0.07f,
                inGameDict = true,
                inLiveScreen = false
            )
        }

        // Include exact-length Z-code stems (such as 6-char V3 magic words "gnusto"/"rezrov")
        // only when no longer English or visible story word starts with that stem.
        if (builtInDict.zcodeTruncKeys.isNotEmpty()) {
            for (stem in builtInDict.zcodeTruncKeys) {
                if (stem.length < 2 || evaluatedWords.contains(stem) || index.wordSet.contains(stem)) continue
                val firstCh = stem[0].lowercaseChar()
                val firstPos = KEY_POS[firstCh] ?: continue
                if (hypot(startX - firstPos.x, startY - firstPos.y) > MAX_START_END_DIST) continue
                val shadowedByLonger = liveWords.any { it.length > stem.length && it.startsWith(stem) } ||
                    (index.byStartChar[firstCh]?.any { it.word.length > stem.length && it.word.startsWith(stem) } == true)
                if (!shadowedByLonger) {
                    evaluateExtraWord(
                        word = stem,
                        defaultRankPenalty = 0.09f,
                        inGameDict = true,
                        inLiveScreen = liveWords.contains(stem)
                    )
                }
            }
        }

        if (scored.isEmpty()) return emptyList()
        scored.sortBy { it.second }

        val top = ArrayList<String>(maxResults)
        for ((word, _) in scored) {
            if (!top.contains(word)) {
                top.add(word)
                if (top.size >= maxResults) break
            }
        }
        return top
    }

    /**
     * Suggests up to [maxResults] ranked prefix completions when the player is mid-word tapping
     * letters (e.g. `"ma"` -> `["mailbox", "mail", "make", ...]`), combining built-in game
     * vocabulary, live screen nouns, command bigrams, and the bundled English/IF lexicon.
     */
    fun suggestPrefixCompletions(
        prefix: String,
        vocabContext: StoryVocabularyContext,
        maxResults: Int = 5
    ): List<String> {
        val lowerPrefix = prefix.trim().lowercase(Locale.US)
        if (lowerPrefix.length < 2 || maxResults <= 0 || !lowerPrefix.all { it in 'a'..'z' }) {
            return emptyList()
        }
        val firstCh = lowerPrefix[0]
        val index = lexiconIndex
        val builtIn = vocabContext.builtInDict
        val live = vocabContext.liveScreenWords
        val preceding = vocabContext.precedingWord.lowercase(Locale.US)
        val precedingBigrams = vocabContext.commandBigrams[preceding].orEmpty()
        val expectStarter = preceding.isBlank()
        val expectObject = IF_TRANSITIVE_VERBS.contains(preceding)

        val candidates = HashMap<String, Float>(32)

        fun considerWord(word: String, corpusPenalty: Float) {
            if (word.length < lowerPrefix.length || !word.startsWith(lowerPrefix)) return
            val existing = candidates[word]
            // Higher score = better completion rank.
            var score = 0f
            if (builtIn.matchesWord(word)) score += 160f
            if (live.contains(word)) score += 200f
            val bg = precedingBigrams[word] ?: 0
            if (bg > 0) score += min(180f, bg * 70f)
            if (expectStarter && IF_STARTER_WORDS.contains(word)) score += 75f
            if (expectObject && !IF_TRANSITIVE_VERBS.contains(word) && !HINT_STOPWORDS.contains(word)) score += 45f
            if (word == lowerPrefix) score += 25f
            // Prefer common corpus entries and concise matches.
            score += (1f - corpusPenalty) * 80f - (word.length - lowerPrefix.length) * 1.5f
            if (existing == null || score > existing) {
                candidates[word] = score
            }
        }

        index.byStartChar[firstCh]?.forEach { tmpl ->
            considerWord(tmpl.word, tmpl.rankPenalty)
        }
        for (w in live) {
            if (w.startsWith(lowerPrefix)) considerWord(w, 0.10f)
        }
        for (w in builtIn.words) {
            if (w.startsWith(lowerPrefix)) considerWord(w, 0.08f)
        }
        if (builtIn.zcodeTruncKeys.isNotEmpty()) {
            for (stem in builtIn.zcodeTruncKeys) {
                if (!stem.startsWith(lowerPrefix)) continue
                val shadowed = candidates.keys.any { it.length > stem.length && it.startsWith(stem) }
                if (!shadowed) considerWord(stem, 0.11f)
            }
        }

        if (candidates.isEmpty()) return emptyList()
        return candidates.entries
            .sortedWith(compareByDescending<Map.Entry<String, Float>> { it.value }.thenBy { it.key.length })
            .take(maxResults)
            .map { it.key }
    }

    /**
     * Suggests tappable contextual words from the story's command history bigrams, live screen, and
     * built-in game dictionary for the bar while neither swiping nor mid-word tapping.
     */
    fun buildContextualHints(
        vocabContext: StoryVocabularyContext,
        maxHints: Int = 6
    ): List<String> {
        if (maxHints <= 0) return emptyList()
        val preceding = vocabContext.precedingWord.lowercase(Locale.US)
        val expectObject = IF_TRANSITIVE_VERBS.contains(preceding)
        val builtIn = vocabContext.builtInDict
        val live = vocabContext.liveScreenWords
        val hints = LinkedHashSet<String>(maxHints)

        val pairedCounts = vocabContext.commandBigrams[preceding]
        if (!pairedCounts.isNullOrEmpty()) {
            pairedCounts.entries
                .sortedByDescending { it.value }
                .forEach { (nextWord, _) ->
                    hints.add(nextWord)
                    if (hints.size >= maxHints) return hints.toList()
                }
        }

        if (expectObject) {
            for (word in live) {
                if (!HINT_STOPWORDS.contains(word) &&
                    !IF_TRANSITIVE_VERBS.contains(word) &&
                    builtIn.matchesWord(word)
                ) {
                    hints.add(word)
                    if (hints.size >= maxHints) return hints.toList()
                }
            }
            for (word in live) {
                if (!HINT_STOPWORDS.contains(word) && !IF_TRANSITIVE_VERBS.contains(word)) {
                    hints.add(word)
                    if (hints.size >= maxHints) return hints.toList()
                }
            }
        } else {
            for (word in live) {
                if (!HINT_STOPWORDS.contains(word) && builtIn.matchesWord(word)) {
                    hints.add(word)
                    if (hints.size >= maxHints) return hints.toList()
                }
            }
            for (starter in DEFAULT_IDLE_STARTERS) {
                hints.add(starter)
                if (hints.size >= maxHints) return hints.toList()
            }
        }
        return hints.toList()
    }

    private fun getOrBuildDynamicTemplate(word: String, rankPenalty: Float): WordTemplate? =
        synchronized(dynamicTemplateCache) {
            dynamicTemplateCache.getOrPut(word) {
                buildTemplate(word, rankPenalty = rankPenalty)
            }
        }

    private data class MotionStats(
        val hasTimestamps: Boolean,
        val totalDurationMs: Long,
        val medianSpeed: Float
    )

    private class CheckpointDpScratch {
        val sumPrev = FloatArray(RESAMPLE_COUNT)
        val sumCurr = FloatArray(RESAMPLE_COUNT)
        val maxPrev = FloatArray(RESAMPLE_COUNT)
        val maxCurr = FloatArray(RESAMPLE_COUNT)
    }

    private fun scoreCandidate(
        tmpl: WordTemplate,
        sampled: FloatArray,
        gestureLen: Float,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        gestureCorners: FloatArray,
        motionStats: MotionStats,
        rawPoints: List<GlidePoint>,
        contextualBonus: Float,
        dp: CheckpointDpScratch
    ): Float? {
        val startDist = hypot(startX - tmpl.firstPos.x, startY - tmpl.firstPos.y)
        if (startDist > MAX_START_END_DIST) return null

        val endDist = hypot(endX - tmpl.lastPos.x, endY - tmpl.lastPos.y)
        if (endDist > MAX_START_END_DIST) return null

        if (tmpl.idealLength > 0.4f && gestureLen > 0.4f) {
            if (gestureLen < tmpl.idealLength * 0.34f || tmpl.idealLength < gestureLen * 0.34f) {
                return null
            }
        }

        var sumTraceDist = 0f
        for (i in 0 until RESAMPLE_COUNT) {
            val base = i * 2
            val dx = sampled[base] - tmpl.trace[base]
            val dy = sampled[base + 1] - tmpl.trace[base + 1]
            sumTraceDist += hypot(dx, dy)
        }
        val avgTraceDist = sumTraceDist / RESAMPLE_COUNT

        // Curvature-weighted monotonic DP checkpoint alignment: sharp corners carry higher weight than
        // collinear pass-through keys, while preventing repeated-key loops from skipping ahead.
        val keyCount = tmpl.keyPoints.size / 2
        val sumPrev = dp.sumPrev
        val sumCurr = dp.sumCurr
        val maxPrev = dp.maxPrev
        val maxCurr = dp.maxCurr

        val k0x = tmpl.keyPoints[0]
        val k0y = tmpl.keyPoints[1]
        val w0 = tmpl.vertexWeights[0]
        val startAnchorLimit = min(3, RESAMPLE_COUNT)
        for (g in 0 until RESAMPLE_COUNT) {
            if (g < startAnchorLimit) {
                val base = g * 2
                val d = hypot(k0x - sampled[base], k0y - sampled[base + 1])
                sumPrev[g] = d * w0
                maxPrev[g] = d
            } else {
                sumPrev[g] = Float.MAX_VALUE
                maxPrev[g] = Float.MAX_VALUE
            }
        }

        for (k in 1 until keyCount) {
            val kx = tmpl.keyPoints[k * 2]
            val ky = tmpl.keyPoints[k * 2 + 1]
            val wk = tmpl.vertexWeights[k]
            var bestPrevSum = Float.MAX_VALUE
            var bestPrevMax = Float.MAX_VALUE
            for (g in 0 until RESAMPLE_COUNT) {
                val pSum = sumPrev[g]
                if (pSum < bestPrevSum) {
                    bestPrevSum = pSum
                    bestPrevMax = maxPrev[g]
                }
                if (bestPrevSum == Float.MAX_VALUE) {
                    sumCurr[g] = Float.MAX_VALUE
                    maxCurr[g] = Float.MAX_VALUE
                } else {
                    val base = g * 2
                    val d = hypot(kx - sampled[base], ky - sampled[base + 1])
                    sumCurr[g] = bestPrevSum + d * wk
                    maxCurr[g] = maxOf(bestPrevMax, d)
                }
            }
            sumCurr.copyInto(sumPrev)
            maxCurr.copyInto(maxPrev)
        }

        val endAnchorStart = (RESAMPLE_COUNT - 3).coerceAtLeast(0)
        var bestTotalDist = Float.MAX_VALUE
        var maxCheckpointDist = Float.MAX_VALUE
        for (g in endAnchorStart until RESAMPLE_COUNT) {
            if (sumPrev[g] < bestTotalDist) {
                bestTotalDist = sumPrev[g]
                maxCheckpointDist = maxPrev[g]
            }
        }
        if (maxCheckpointDist > 2.35f) return null
        val avgCheckpointDist = bestTotalDist / keyCount

        // Penalize missing salient directional turns made by the user's swipe (prevents shortcutting
        // multi-corner swipes like "frobozz" or "north" into simpler straight sub-words).
        val cornerCount = gestureCorners.size / 2
        val cornerMissPenalty = if (cornerCount > 0) {
            var sumMiss = 0f
            for (c in 0 until cornerCount) {
                val cx = gestureCorners[c * 2]
                val cy = gestureCorners[c * 2 + 1]
                var nearest = Float.MAX_VALUE
                for (k in 0 until keyCount) {
                    val d = hypot(cx - tmpl.keyPoints[k * 2], cy - tmpl.keyPoints[k * 2 + 1])
                    if (d < nearest) nearest = d
                }
                sumMiss += nearest
            }
            0.28f * (sumMiss / cornerCount)
        } else {
            0f
        }

        val dwellBonus = if (tmpl.doubleKeyIndices.isNotEmpty() && motionStats.hasTimestamps) {
            computeDoubleDwellBonus(tmpl, keyCount, rawPoints, motionStats)
        } else {
            0f
        }

        val lenRatioPenalty = if (tmpl.idealLength > 0.4f && gestureLen > 0.4f) {
            abs(gestureLen - tmpl.idealLength) / (gestureLen + tmpl.idealLength)
        } else {
            0f
        }

        // Preserve signed score differences so competing dictionary-boosted words remain strictly ordered.
        return 0.55f * startDist +
            0.55f * endDist +
            0.65f * avgTraceDist +
            0.90f * avgCheckpointDist +
            0.25f * maxCheckpointDist +
            cornerMissPenalty +
            0.40f * lenRatioPenalty +
            tmpl.rankPenalty -
            contextualBonus -
            dwellBonus
    }

    private fun analyzeMotionStats(points: List<GlidePoint>): MotionStats {
        if (points.size < 2) return MotionStats(false, 0L, 0f)
        val firstT = points.first().timestampMs
        val lastT = points.last().timestampMs
        val totalMs = lastT - firstT
        if (totalMs <= 0L) return MotionStats(false, 0L, 0f)

        val speeds = ArrayList<Float>(points.size - 1)
        for (i in 1 until points.size) {
            val dt = (points[i].timestampMs - points[i - 1].timestampMs).coerceIn(1L, 400L)
            val ds = hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
            speeds.add(ds / dt.toFloat())
        }
        speeds.sort()
        val median = if (speeds.isNotEmpty()) speeds[speeds.size / 2] else 0f
        return MotionStats(hasTimestamps = true, totalDurationMs = totalMs, medianSpeed = median)
    }

    private fun computeDoubleDwellBonus(
        tmpl: WordTemplate,
        keyCount: Int,
        rawPoints: List<GlidePoint>,
        stats: MotionStats
    ): Float {
        if (stats.totalDurationMs < 120L || rawPoints.size < 2) return 0f
        var bestBonus = 0f
        for (doubleIdx in tmpl.doubleKeyIndices) {
            val kx = tmpl.keyPoints[doubleIdx * 2]
            val ky = tmpl.keyPoints[doubleIdx * 2 + 1]
            var dwellMs = 0L
            var localDistSum = 0f
            for (i in 1 until rawPoints.size) {
                val p0 = rawPoints[i - 1]
                val p1 = rawPoints[i]
                val midX = (p0.x + p1.x) * 0.5f
                val midY = (p0.y + p1.y) * 0.5f
                if (hypot(midX - kx, midY - ky) <= 0.85f) {
                    dwellMs += (p1.timestampMs - p0.timestampMs).coerceIn(0L, 450L)
                    localDistSum += hypot(p1.x - p0.x, p1.y - p0.y)
                }
            }
            val dwellShare = dwellMs.toFloat() / stats.totalDurationMs.toFloat()
            val expectedShare = 1f / (keyCount + 1).toFloat()
            val localSpeed = if (dwellMs > 0L) localDistSum / dwellMs.toFloat() else Float.MAX_VALUE
            val isTerminal = doubleIdx == keyCount - 1
            val qualifies = if (isTerminal) {
                dwellMs >= 85L && dwellShare >= expectedShare * 1.25f
            } else {
                dwellMs >= 95L &&
                    dwellShare >= expectedShare * 1.25f &&
                    (stats.medianSpeed <= 0f || localSpeed < stats.medianSpeed * 0.65f)
            }
            if (qualifies) {
                bestBonus = DOUBLE_DWELL_BONUS
                break
            }
        }
        return bestBonus
    }

    /**
     * Extracts interior inflection vertices using chord vectors (>= 0.80 key units apart) so local
     * hand tremor is ignored while real bends across keys (angle > ~38 deg) are preserved.
     */
    private fun extractSalientCorners(smoothed: List<GlidePoint>): FloatArray {
        if (smoothed.size < 5) return FloatArray(0)
        val corners = ArrayList<GlidePoint>(6)
        val chordMin = 0.80f
        val minSpacing = 0.85f
        for (i in 2 until smoothed.size - 2) {
            val cur = smoothed[i]
            var prevIdx = i - 1
            while (prevIdx > 0 && hypot(cur.x - smoothed[prevIdx].x, cur.y - smoothed[prevIdx].y) < chordMin) {
                prevIdx--
            }
            var nextIdx = i + 1
            while (nextIdx < smoothed.lastIndex &&
                hypot(smoothed[nextIdx].x - cur.x, smoothed[nextIdx].y - cur.y) < chordMin
            ) {
                nextIdx++
            }
            val prev = smoothed[prevIdx]
            val next = smoothed[nextIdx]
            val v1x = cur.x - prev.x
            val v1y = cur.y - prev.y
            val v2x = next.x - cur.x
            val v2y = next.y - cur.y
            val len1 = hypot(v1x, v1y)
            val len2 = hypot(v2x, v2y)
            if (len1 < 0.45f || len2 < 0.45f) continue
            val cosTheta = (v1x * v2x + v1y * v2y) / (len1 * len2)
            if (cosTheta < 0.78f) {
                val farEnough = corners.none { hypot(it.x - cur.x, it.y - cur.y) < minSpacing }
                if (farEnough) {
                    corners.add(cur)
                    if (corners.size >= 6) break
                }
            }
        }
        val flat = FloatArray(corners.size * 2)
        for (i in corners.indices) {
            flat[i * 2] = corners[i].x
            flat[i * 2 + 1] = corners[i].y
        }
        return flat
    }

    private fun buildTemplate(word: String, rankPenalty: Float): WordTemplate? {
        if (word.length < 2 || word.length > 22) return null
        val collapsedPoints = ArrayList<GlidePoint>(word.length)
        val doubleIdxList = ArrayList<Int>(2)
        var prevCh = '\u0000'
        for (i in word.indices) {
            val ch = word[i].lowercaseChar()
            val pt = KEY_POS[ch] ?: return null
            if (ch != prevCh) {
                collapsedPoints.add(pt)
                prevCh = ch
            } else if (collapsedPoints.isNotEmpty()) {
                val lastIdx = collapsedPoints.lastIndex
                if (!doubleIdxList.contains(lastIdx)) {
                    doubleIdxList.add(lastIdx)
                }
            }
        }
        if (collapsedPoints.isEmpty()) return null
        val trace = FloatArray(FLOATS_PER_TRACE)
        val idealLen = resamplePath(collapsedPoints, trace)
        val flatKeys = FloatArray(collapsedPoints.size * 2)
        val weights = FloatArray(collapsedPoints.size)
        for (i in collapsedPoints.indices) {
            flatKeys[i * 2] = collapsedPoints[i].x
            flatKeys[i * 2 + 1] = collapsedPoints[i].y
            weights[i] = when {
                i == 0 || i == collapsedPoints.lastIndex -> 1.15f
                else -> {
                    val prev = collapsedPoints[i - 1]
                    val cur = collapsedPoints[i]
                    val next = collapsedPoints[i + 1]
                    val v1x = cur.x - prev.x
                    val v1y = cur.y - prev.y
                    val v2x = next.x - cur.x
                    val v2y = next.y - cur.y
                    val len1 = hypot(v1x, v1y)
                    val len2 = hypot(v2x, v2y)
                    if (len1 > 1e-3f && len2 > 1e-3f) {
                        val cosTheta = (v1x * v2x + v1y * v2y) / (len1 * len2)
                        when {
                            cosTheta < 0.72f -> 1.32f // Sharp directional corner
                            cosTheta > 0.93f -> 0.78f // Shallow pass-through key along straight glide
                            else -> 1.0f
                        }
                    } else {
                        1.0f
                    }
                }
            }
        }
        val firstCh = word.first().lowercaseChar()
        val lastCh = word.last().lowercaseChar()
        return WordTemplate(
            word = word.lowercase(Locale.US),
            firstChar = firstCh,
            lastChar = lastCh,
            firstPos = KEY_POS[firstCh] ?: return null,
            lastPos = KEY_POS[lastCh] ?: return null,
            idealLength = idealLen,
            trace = trace,
            keyPoints = flatKeys,
            vertexWeights = weights,
            doubleKeyIndices = doubleIdxList.toIntArray(),
            rankPenalty = rankPenalty
        )
    }

    private fun smoothGesturePoints(points: List<GlidePoint>): List<GlidePoint> {
        if (points.size < 3) return points
        var cur = points
        repeat(2) {
            val next = ArrayList<GlidePoint>(cur.size)
            next.add(cur.first())
            for (i in 1 until cur.size - 1) {
                val p0 = cur[i - 1]
                val p1 = cur[i]
                val p2 = cur[i + 1]
                next.add(
                    GlidePoint(
                        x = 0.25f * p0.x + 0.50f * p1.x + 0.25f * p2.x,
                        y = 0.25f * p0.y + 0.50f * p1.y + 0.25f * p2.y,
                        timestampMs = p1.timestampMs
                    )
                )
            }
            next.add(cur.last())
            cur = next
        }
        return cur
    }

    internal fun resamplePath(points: List<GlidePoint>, out: FloatArray): Float {
        if (points.size == 1) {
            val p = points[0]
            for (i in 0 until RESAMPLE_COUNT) {
                out[i * 2] = p.x
                out[i * 2 + 1] = p.y
            }
            return 0f
        }

        val n = points.size
        val cumLen = FloatArray(n)
        var totalLen = 0f
        for (i in 1 until n) {
            totalLen += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
            cumLen[i] = totalLen
        }

        if (totalLen <= 1e-4f) {
            val p = points[0]
            for (i in 0 until RESAMPLE_COUNT) {
                out[i * 2] = p.x
                out[i * 2 + 1] = p.y
            }
            return 0f
        }

        var seg = 0
        for (i in 0 until RESAMPLE_COUNT) {
            val target = totalLen * (i.toFloat() / (RESAMPLE_COUNT - 1).toFloat())
            while (seg < n - 2 && cumLen[seg + 1] < target) {
                seg++
            }
            val segStart = cumLen[seg]
            val segEnd = cumLen[seg + 1]
            val segSpan = (segEnd - segStart).coerceAtLeast(1e-6f)
            val t = ((target - segStart) / segSpan).coerceIn(0f, 1f)
            out[i * 2] = points[seg].x + (points[seg + 1].x - points[seg].x) * t
            out[i * 2 + 1] = points[seg].y + (points[seg + 1].y - points[seg].y) * t
        }
        return totalLen
    }

    private fun loadBundledWordList(): List<String> {
        val stream = BuiltinGlideDecoder::class.java.getResourceAsStream("/builtin_if_words_en.txt")
            ?: return FALLBACK_IF_WORDS
        return stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.map { it.trim().lowercase(Locale.US) }
                .filter { w -> w.length in 2..22 && w.all { it in 'a'..'z' } }
                .toList()
        }.ifEmpty { FALLBACK_IF_WORDS }
    }

    private val DEFAULT_IDLE_STARTERS = listOf(
        "examine", "open", "take", "read", "look", "unlock"
    )

    private val FALLBACK_IF_WORDS = listOf(
        "look", "examine", "take", "get", "open", "close", "read", "inventory",
        "north", "south", "east", "west", "up", "down", "in", "out", "go",
        "wait", "undo", "save", "restore", "quit", "help", "put", "drop",
        "unlock", "lock", "turn", "push", "pull", "give", "use", "with"
    )
}
