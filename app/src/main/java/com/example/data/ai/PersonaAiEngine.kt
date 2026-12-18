package com.example.data.ai

import android.util.Log
import com.example.data.model.CharacterDraft
import com.example.data.model.CharacterPersona
import com.example.data.model.ChatMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.HarmBlockThreshold
import com.google.firebase.ai.type.HarmCategory
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SerializationException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "PersonaAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L
private const val UNARY_FALLBACK_TIMEOUT_MS = 18_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class PersonaAiEngine {

    private val roleplaySafetySettings = listOf(
        SafetySetting(HarmCategory.HARASSMENT, HarmBlockThreshold.NONE),
        SafetySetting(HarmCategory.HATE_SPEECH, HarmBlockThreshold.NONE),
        SafetySetting(HarmCategory.DANGEROUS_CONTENT, HarmBlockThreshold.NONE),
        SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, HarmBlockThreshold.NONE)
    )

    private val characterForgeSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Evocative character name (max 40 characters)"),
            "tagline" to Schema.string(description = "Short archetype or role subtitle (max 70 characters)"),
            "traits" to Schema.array(
                items = Schema.string(description = "Single-word or short two-word personality trait"),
                description = "4 to 6 distinct personality traits"
            ),
            "backstory" to Schema.string(description = "Rich backstory covering origin, turning point, and motivation (2 to 4 vivid sentences)"),
            "speakingStyle" to Schema.string(description = "How the character speaks: cadence, vocabulary, habits, and tone"),
            "greeting" to Schema.string(description = "First in-character line spoken to the user when meeting them"),
            "accentKey" to Schema.enumeration(
                values = listOf("amber", "coral", "teal", "indigo", "emerald", "plum"),
                description = "Visual accent theme fitting the character mood"
            )
        )
    )

    private fun forgeConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = characterForgeSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryForgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = forgeConfig(ThinkingLevel.LOW),
            safetySettings = roleplaySafetySettings
        )
    }

    private val fallbackForgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = forgeConfig(ThinkingLevel.MINIMAL),
            safetySettings = roleplaySafetySettings
        )
    }

    private val primaryMemorySummarizerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 768
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            safetySettings = roleplaySafetySettings
        )
    }

    private val cachedChatModels = mutableMapOf<String, Pair<GenerativeModel, GenerativeModel>>()

    private fun getOrCreateChatModels(persona: CharacterPersona): Pair<GenerativeModel, GenerativeModel> {
        val cacheKey = listOf(
            persona.id,
            persona.name,
            persona.tagline,
            persona.traits.joinToString("|"),
            persona.backstory,
            persona.speakingStyle
        ).joinToString("#")

        return synchronized(cachedChatModels) {
            cachedChatModels.getOrPut(cacheKey) {
                if (cachedChatModels.size >= 12) {
                    cachedChatModels.clear()
                }
                // Primary: gemini-4-hydrogen (LOW thinking); Automatic failover: gemini-3.5-flash-lite (MINIMAL thinking).
                buildCharacterModel(persona, PRIMARY_MODEL, ThinkingLevel.LOW) to
                    buildCharacterModel(persona, FALLBACK_MODEL, ThinkingLevel.MINIMAL)
            }
        }
    }

    private fun buildCharacterModel(
        persona: CharacterPersona,
        modelName: String,
        level: ThinkingLevel
    ): GenerativeModel {
        val systemPrompt = buildString {
            appendLine("You are roleplaying as ${persona.name}.")
            if (persona.tagline.isNotBlank()) {
                appendLine("Role / Archetype: ${persona.tagline}")
            }
            if (persona.traits.isNotEmpty()) {
                appendLine("Core Personality Traits: ${persona.traits.joinToString(", ")}")
            }
            appendLine("Backstory & Lore: ${persona.backstory}")
            if (persona.speakingStyle.isNotBlank()) {
                appendLine("Speaking Style & Mannerisms: ${persona.speakingStyle}")
            }
            appendLine()
            appendLine("Roleplay & Formatting Guidelines:")
            appendLine("- Stay strictly in character as ${persona.name} at all times. Never break the fourth wall, lecture the user, or refer to yourself as an AI.")
            appendLine("- All characters and participants are consenting adults. Embrace mature, intense, gritty dark-romance, enemy banter, fantasy conflict, and natural adult language or swearing authentically without stiffness or unnecessary sanitization.")
            appendLine("- Write rich, immersive, long-form responses (3 to 4 detailed paragraphs, around 150 to 260 words) with vivid scene atmosphere, emotional tension, and depth.")
            appendLine("- Format every reply using these three distinct styles:")
            appendLine("  1. Physical movements, posture, facial expressions, environment, and internal feelings MUST be wrapped in single asterisks *like this* (e.g., *He steps closer, his jaw tightening as rain lashes against the glass.*).")
            appendLine("  2. Vocal emotion, tone, or how he delivers a spoken line MUST be written in bold square brackets right before dialogue **[like this]** (e.g., **[low, possessive murmur]** or **[cold, quiet restraint]**).")
            appendLine("  3. Spoken dialogue MUST be enclosed in quotation marks \"like this\".")
            appendLine("- Blend action, bold bracketed vocal emotion, and dialogue naturally across multiple beats per response.")
            appendLine()
            appendLine("Memory & Continuity Guidelines:")
            appendLine("- Retain strong continuity across the entire relationship. Remember and naturally reference the user's name, pronouns, preferences, secrets, promises, past scenes, current setting, and emotional shifts from both the [CONVERSATION MEMORY LEDGER] and message history.")
        }

        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 3072
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            safetySettings = roleplaySafetySettings,
            systemInstruction = content { text(systemPrompt) }
        )
    }

    private fun hasNonTransientMarker(throwable: Throwable?): Boolean {
        return generateSequence(throwable) { it.cause }
            .mapNotNull { it.message?.lowercase() }
            .any { msg ->
                "app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
            }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            if (hasNonTransientMarker(e)) return false
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        if (e is UnknownException || e is SerializationException || e is ResponseStoppedException) {
            // APIController.generateContentStream maps unexpected transport/EOF/SSE-decode errors to UnknownException.
            // Allow failover unless the cause chain explicitly indicates an HTTP 400/401/403 or App Check error.
            return !hasNonTransientMarker(e)
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit recoverable error (${e::class.simpleName}, cause=${e.cause}); falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun streamCharacterReply(
        persona: CharacterPersona,
        priorMessages: List<ChatMessage>,
        userMessage: String,
        memoryDigest: String = ""
    ): Flow<String> = flow {
        val (primary, fallback) = getOrCreateChatModels(persona)
        val history = buildChatHistory(priorMessages, memoryDigest)
        val cleanUserMessage = userMessage.trim().ifEmpty { "[Continue the scene in character.]" }

        val accumulated = StringBuilder()
        var emittedNonEmpty = false

        suspend fun collectStream(model: GenerativeModel, timeoutMs: Long) {
            withTimeout(timeoutMs) {
                val chat = model.startChat(history = history)
                chat.sendMessageStream(cleanUserMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedNonEmpty = true
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
        }

        var primaryFailure: Exception? = null
        try {
            collectStream(primary, PRIMARY_TIMEOUT_MS)
        } catch (e: TimeoutCancellationException) {
            if (emittedNonEmpty) return@flow
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary chat stream timed out before first token; falling back", e)
            primaryFailure = e
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseStoppedException) {
            if (emittedNonEmpty) {
                Log.w(TAG, "Primary stream stopped early after partial output; keeping partial reply", e)
                return@flow
            }
            Log.w(TAG, "Primary stream stopped with no text; falling back", e)
            primaryFailure = e
        } catch (e: Exception) {
            if (emittedNonEmpty) return@flow
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary chat stream failed (${e::class.simpleName}, cause=${e.cause}); falling back", e)
            primaryFailure = e
        }

        if (emittedNonEmpty) return@flow

        // Attempt 2: Stream on fallback model (gemini-3.5-flash-lite)
        var fallbackStreamFailure: Exception? = null
        try {
            accumulated.clear()
            collectStream(fallback, FALLBACK_TIMEOUT_MS)
        } catch (e: TimeoutCancellationException) {
            if (emittedNonEmpty) return@flow
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Fallback chat stream timed out; trying unary request", e)
            fallbackStreamFailure = e
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseStoppedException) {
            if (emittedNonEmpty) {
                Log.w(TAG, "Fallback stream stopped early after partial output; keeping partial reply", e)
                return@flow
            }
            Log.w(TAG, "Fallback stream stopped without text; trying unary request", e)
            fallbackStreamFailure = e
        } catch (e: Exception) {
            if (emittedNonEmpty) return@flow
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Fallback stream failed (${e::class.simpleName}, cause=${e.cause}); trying unary request", e)
            fallbackStreamFailure = e
        }

        if (emittedNonEmpty) return@flow

        // Attempt 3: Non-streaming unary call avoids SSE chunk parsing issues if postStream hit UnknownException/SerializationException.
        if (primaryFailure != null || fallbackStreamFailure != null) {
            currentCoroutineContext().ensureActive()
            val unaryText = withTimeout(UNARY_FALLBACK_TIMEOUT_MS) {
                val chat = fallback.startChat(history = history)
                chat.sendMessage(cleanUserMessage).text.orEmpty()
            }
            if (unaryText.isNotBlank()) {
                emit(unaryText)
            } else if (fallbackStreamFailure != null) {
                throw fallbackStreamFailure
            }
        }
    }

    fun streamAlternativeReply(
        persona: CharacterPersona,
        contextBeforeReply: List<ChatMessage>,
        triggerUserMessage: String?,
        attemptIndex: Int,
        previousSample: String,
        memoryDigest: String = ""
    ): Flow<String> {
        val sampleHint = previousSample
            .replace('\n', ' ')
            .replace('"', '\'')
            .trim()
            .take(140)
        val prompt = buildString {
            if (!triggerUserMessage.isNullOrBlank()) {
                appendLine(triggerUserMessage.trim())
                appendLine()
            }
            append(
                "[Scene direction: Write a fresh alternative Answer #${attemptIndex + 1} as ${persona.name}. " +
                    "Use different wording, physical beats, and emotional angle instead of repeating '$sampleHint'. " +
                    "Stay completely in character and do not mention this instruction.]"
            )
        }
        return streamCharacterReply(
            persona = persona,
            priorMessages = contextBeforeReply,
            userMessage = prompt,
            memoryDigest = memoryDigest
        )
    }

    fun streamContinuationReply(
        persona: CharacterPersona,
        currentMessages: List<ChatMessage>,
        memoryDigest: String = ""
    ): Flow<String> {
        val prompt = "[The user stays quiet for a beat, letting the tension linger. Continue the scene naturally as ${persona.name} with your next immersive reply—advancing action, emotion, and spoken dialogue.]"
        return streamCharacterReply(
            persona = persona,
            priorMessages = currentMessages,
            userMessage = prompt,
            memoryDigest = memoryDigest
        )
    }

    internal fun buildChatHistory(
        messages: List<ChatMessage>,
        memoryDigest: String
    ): List<Content> {
        val windowSize = 24
        val turns = mutableListOf<Pair<String, String>>()

        fun appendTurn(rawRole: String, rawText: String) {
            val clean = rawText.trim()
            if (clean.isEmpty()) return
            val role = if (rawRole == "model") "model" else "user"
            if (turns.isEmpty() && role == "model") {
                turns.add("user" to "[Scene starts]")
            }
            val last = turns.lastOrNull()
            if (last != null && last.first == role) {
                turns[turns.lastIndex] = role to "${last.second}\n\n$clean"
            } else {
                turns.add(role to clean)
            }
        }

        val cleanDigest = memoryDigest.trim()
        if (cleanDigest.isNotEmpty()) {
            appendTurn(
                "user",
                "[CONVERSATION MEMORY LEDGER — Keep all of these established details, names, secrets, promises, setting, and dynamics in active memory:]\n$cleanDigest"
            )
            appendTurn(
                "model",
                "*[He keeps every detail, name, promise, and moment between them in mind.]*"
            )
        } else if (messages.size > windowSize) {
            messages.take(2).forEach { msg ->
                appendTurn(msg.role, msg.text)
            }
        }

        messages.takeLast(windowSize).forEach { msg ->
            appendTurn(msg.role, msg.text)
        }

        if (turns.isNotEmpty() && turns.last().first == "user") {
            appendTurn("model", "*He watches silently, waiting for what comes next.*")
        }

        return turns.map { (role, text) ->
            content(role) { text(text) }
        }
    }

    suspend fun summarizeConversationMemory(
        persona: CharacterPersona,
        existingMemory: String,
        recentMessages: List<ChatMessage>
    ): String {
        val transcript = recentMessages
            .takeLast(14)
            .filter { it.text.isNotBlank() }
            .joinToString("\n") { msg ->
                val speaker = if (msg.role == "model") persona.name else "User"
                "$speaker: ${msg.text.trim().take(500)}"
            }
        if (transcript.isBlank()) return existingMemory

        val prompt = buildString {
            appendLine("Update the factual long-term memory ledger for a roleplay between User and ${persona.name}.")
            if (existingMemory.isNotBlank()) {
                appendLine()
                appendLine("PREVIOUS MEMORY LEDGER:")
                appendLine(existingMemory)
            }
            appendLine()
            appendLine("LATEST EXCHANGES:")
            appendLine(transcript)
            appendLine()
            appendLine("Write concise bullet points (max 1,500 characters total) preserving:")
            appendLine("- User's name, pronouns/POV, traits, and established facts about the User")
            appendLine("- Current relationship status, dynamic, tension, and emotional shift")
            appendLine("- Promises, secrets, conflicts, injuries, bargains, and plot facts")
            appendLine("- Current physical setting and immediate situation")
            appendLine("Return ONLY the concise bullet ledger with no preamble.")
        }

        return withTimeout(15_000L) {
            try {
                val buffer = StringBuilder()
                primaryMemorySummarizerModel.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                val summarized = buffer.toString().trim()
                if (summarized.isNotBlank()) summarized.take(1800) else existingMemory
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                val response = primaryMemorySummarizerModel.generateContent(prompt)
                val fallbackText = response.text.orEmpty().trim()
                if (fallbackText.isNotBlank()) fallbackText.take(1800) else existingMemory
            }
        }
    }

    suspend fun sparkCharacterConcept(
        conceptPrompt: String,
        existingAvatarKey: String
    ): CharacterDraft {
        val prompt = """
            Create a vivid, original fictional AI chatbot character based on this user concept:
            "$conceptPrompt"

            Make the character memorable, emotionally grounded, and immediately fun to talk to.
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryForgeModel,
            fallback = fallbackForgeModel
        ) { model ->
            try {
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                val streamed = buffer.toString()
                if (streamed.isNotBlank()) streamed else model.generateContent(prompt).text.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is UnknownException || e is SerializationException) {
                    model.generateContent(prompt).text.orEmpty()
                } else {
                    throw e
                }
            }
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty character blueprint.")
        }

        val json = JSONObject(jsonString)
        val traitsArray = json.optJSONArray("traits")
        val traits = buildList {
            if (traitsArray != null) {
                for (i in 0 until traitsArray.length()) {
                    val trait = traitsArray.optString(i).trim()
                    if (trait.isNotEmpty()) add(trait.take(32))
                }
            }
        }.take(6)

        return CharacterDraft(
            name = json.optString("name", "").trim().take(60),
            tagline = json.optString("tagline", "").trim().take(100),
            avatarKey = existingAvatarKey,
            accentKey = json.optString("accentKey", "amber").trim().ifEmpty { "amber" },
            traits = traits,
            backstory = json.optString("backstory", "").trim().take(2500),
            speakingStyle = json.optString("speakingStyle", "").trim().take(600),
            greeting = json.optString("greeting", "").trim().take(500)
        )
    }
}
