package com.example.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.PersonaAiEngine
import com.example.data.model.CharacterPersona
import com.example.data.model.ChatMessage
import com.example.data.repository.PersonaRepository
import com.example.data.storage.ConversationHistoryStore
import com.example.data.storage.ConversationMemoryStore
import com.example.data.storage.SavedConversationSession
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CharacterDetailState {
    data object Loading : CharacterDetailState
    data class Success(val character: CharacterPersona?) : CharacterDetailState
    data class Error(val message: String) : CharacterDetailState
}

sealed interface MessagesState {
    data object Loading : MessagesState
    data class Success(val messages: List<ChatMessage>) : MessagesState
    data class Error(val message: String) : MessagesState
}

data class MessageVariantsState(
    val answers: List<String>,
    val selectedIndex: Int
)

class ChatViewModel(
    private val repository: PersonaRepository,
    private val aiEngine: PersonaAiEngine,
    private val memoryStore: ConversationMemoryStore,
    private val historyStore: ConversationHistoryStore,
    private val currentUserId: String,
    private val characterId: String
) : ViewModel() {

    val characterState: StateFlow<CharacterDetailState> = repository
        .observeCharacter(currentUserId, characterId)
        .map<CharacterPersona?, CharacterDetailState> { CharacterDetailState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing character", rootError)
            emit(CharacterDetailState.Error(rootError.localizedMessage ?: "Failed to load character."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = CharacterDetailState.Loading
        )

    val messagesState: StateFlow<MessagesState> = repository
        .observeMessages(currentUserId, characterId)
        .map<List<ChatMessage>, MessagesState> { MessagesState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing messages", rootError)
            emit(MessagesState.Error(rootError.localizedMessage ?: "Failed to load chat messages."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = MessagesState.Loading
        )

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _replacingMessageId = MutableStateFlow<String?>(null)
    val replacingMessageId: StateFlow<String?> = _replacingMessageId.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _memorySummary = MutableStateFlow(memoryStore.getMemory(currentUserId, characterId))
    val memorySummary: StateFlow<String> = _memorySummary.asStateFlow()

    private val _savedSessions = MutableStateFlow<List<SavedConversationSession>>(emptyList())
    val savedSessions: StateFlow<List<SavedConversationSession>> = _savedSessions.asStateFlow()

    private val _variantsByMessageId = MutableStateFlow<Map<String, MessageVariantsState>>(emptyMap())
    val variantsByMessageId: StateFlow<Map<String, MessageVariantsState>> = _variantsByMessageId.asStateFlow()

    private val _autoContinueEnabled = MutableStateFlow(false)
    val autoContinueEnabled: StateFlow<Boolean> = _autoContinueEnabled.asStateFlow()

    private var autoContinueJob: Job? = null
    private var autoBurstRemaining = 0

    init {
        viewModelScope.launch {
            _savedSessions.value = historyStore.getSessions(currentUserId, characterId)
        }
    }

    fun onComposerChanged(text: String) {
        _composerText.value = text.take(4000)
    }

    fun dismissError() {
        _chatError.value = null
    }

    fun dismissStatusBanner() {
        _statusBanner.value = null
    }

    fun stayHere() {
        cancelAutoContinue()
        _autoContinueEnabled.value = false
    }

    fun toggleAutoContinue() {
        val next = !_autoContinueEnabled.value
        _autoContinueEnabled.value = next
        if (!next) {
            cancelAutoContinue()
        } else {
            autoBurstRemaining = MAX_AUTO_BURST
            if (!_isGenerating.value) {
                scheduleAutoContinueIfEnabled()
            }
        }
    }

    private fun cancelAutoContinue() {
        autoContinueJob?.cancel()
        autoContinueJob = null
        autoBurstRemaining = 0
    }

    private fun scheduleAutoContinueIfEnabled() {
        autoContinueJob?.cancel()
        if (!_autoContinueEnabled.value || autoBurstRemaining <= 0) {
            if (autoBurstRemaining <= 0) _autoContinueEnabled.value = false
            return
        }
        autoContinueJob = viewModelScope.launch {
            delay(1400L)
            if (_autoContinueEnabled.value && !_isGenerating.value && autoBurstRemaining > 0) {
                autoBurstRemaining--
                forwardConversationInternal(fromAuto = true)
            }
        }
    }

    fun sendMessage() {
        val text = _composerText.value.trim()
        if (text.isEmpty() || _isGenerating.value) return
        val persona = (characterState.value as? CharacterDetailState.Success)?.character ?: return

        cancelAutoContinue()
        if (_autoContinueEnabled.value) {
            autoBurstRemaining = MAX_AUTO_BURST
        }

        val historySnapshot = (messagesState.value as? MessagesState.Success)?.messages ?: emptyList()
        val activeMemory = memoryStore.getMemory(currentUserId, characterId)

        _composerText.value = ""
        _chatError.value = null
        _isGenerating.value = true
        _replacingMessageId.value = null
        _streamingReply.value = ""

        viewModelScope.launch {
            val userSaveDeferred = async {
                repository.saveChatMessage(
                    characterId = characterId,
                    role = "user",
                    text = text
                )
            }

            try {
                var latestReply = ""
                var lastUiEmitMs = 0L
                aiEngine.streamCharacterReply(
                    persona = persona,
                    priorMessages = historySnapshot,
                    userMessage = text,
                    memoryDigest = activeMemory
                ).collect { partial ->
                    latestReply = partial
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    if (nowMs - lastUiEmitMs >= 75L) {
                        lastUiEmitMs = nowMs
                        _streamingReply.value = partial
                    }
                }
                if (latestReply.isNotEmpty() && _streamingReply.value != latestReply) {
                    _streamingReply.value = latestReply
                }

                val userSaveResult = userSaveDeferred.await()
                if (userSaveResult.isFailure) {
                    _chatError.value = userSaveResult.exceptionOrNull()?.localizedMessage
                        ?: "Failed to save your message."
                } else if (latestReply.isNotBlank()) {
                    val modelSaveResult = repository.saveChatMessage(
                        characterId = characterId,
                        role = "model",
                        text = latestReply
                    )
                    modelSaveResult.onFailure { err ->
                        _chatError.value = err.localizedMessage ?: "Reply could not be saved."
                    }
                    if (modelSaveResult.isSuccess) {
                        val updatedTranscript = historySnapshot +
                            ChatMessage(id = "temp_u", userId = currentUserId, characterId = characterId, role = "user", text = text) +
                            ChatMessage(id = "temp_m", userId = currentUserId, characterId = characterId, role = "model", text = latestReply)
                        if (updatedTranscript.size >= 4 && (activeMemory.isBlank() || updatedTranscript.size % 4 == 0)) {
                            refreshMemoryInBackground(
                                persona = persona,
                                existingMemory = activeMemory,
                                messages = updatedTranscript
                            )
                        }
                    }
                } else {
                    _chatError.value = "${persona.name} did not respond. Please try again."
                }
            } catch (e: TimeoutCancellationException) {
                logAiFailure("Send message timeout", e)
                _chatError.value = "${persona.name} took too long to respond. Please try again."
                _autoContinueEnabled.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logAiFailure("Send message", e)
                _chatError.value = formatAiErrorMessage(e, "Failed to generate reply. Please try again.")
                _autoContinueEnabled.value = false
            } finally {
                _isGenerating.value = false
                _streamingReply.value = null
                _replacingMessageId.value = null
                if (_autoContinueEnabled.value && _chatError.value == null) {
                    scheduleAutoContinueIfEnabled()
                }
            }
        }
    }

    fun forwardConversation() {
        if (_isGenerating.value) return
        autoContinueJob?.cancel()
        if (_autoContinueEnabled.value) {
            autoBurstRemaining = MAX_AUTO_BURST
        }
        viewModelScope.launch {
            forwardConversationInternal(fromAuto = false)
        }
    }

    private suspend fun forwardConversationInternal(fromAuto: Boolean) {
        if (_isGenerating.value) return
        val persona = (characterState.value as? CharacterDetailState.Success)?.character ?: return
        val historySnapshot = (messagesState.value as? MessagesState.Success)?.messages ?: emptyList()
        val activeMemory = memoryStore.getMemory(currentUserId, characterId)

        _chatError.value = null
        _isGenerating.value = true
        _replacingMessageId.value = null
        _streamingReply.value = ""

        try {
            var latestReply = ""
            var lastUiEmitMs = 0L
            aiEngine.streamContinuationReply(
                persona = persona,
                currentMessages = historySnapshot,
                memoryDigest = activeMemory
            ).collect { partial ->
                latestReply = partial
                val nowMs = android.os.SystemClock.elapsedRealtime()
                if (nowMs - lastUiEmitMs >= 75L) {
                    lastUiEmitMs = nowMs
                    _streamingReply.value = partial
                }
            }
            if (latestReply.isNotEmpty() && _streamingReply.value != latestReply) {
                _streamingReply.value = latestReply
            }

            if (latestReply.isNotBlank()) {
                val saveResult = repository.saveChatMessage(
                    characterId = characterId,
                    role = "model",
                    text = latestReply
                )
                saveResult.onFailure { err ->
                    _chatError.value = err.localizedMessage ?: "Continuation could not be saved."
                    _autoContinueEnabled.value = false
                }
                if (saveResult.isSuccess) {
                    val updatedTranscript = historySnapshot +
                        ChatMessage(id = "temp_cont", userId = currentUserId, characterId = characterId, role = "model", text = latestReply)
                    if (updatedTranscript.size >= 4 && updatedTranscript.size % 4 == 0) {
                        refreshMemoryInBackground(
                            persona = persona,
                            existingMemory = activeMemory,
                            messages = updatedTranscript
                        )
                    }
                }
            } else {
                _chatError.value = "${persona.name} did not continue. Please try again."
                _autoContinueEnabled.value = false
            }
        } catch (e: TimeoutCancellationException) {
            logAiFailure("Forward chat timeout", e)
            _chatError.value = "${persona.name} took too long to respond."
            _autoContinueEnabled.value = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logAiFailure("Forward chat", e)
            _chatError.value = formatAiErrorMessage(e, "Could not continue the conversation right now. Please try again.")
            _autoContinueEnabled.value = false
        } finally {
            _isGenerating.value = false
            _streamingReply.value = null
            _replacingMessageId.value = null
            if (fromAuto && _autoContinueEnabled.value && _chatError.value == null) {
                scheduleAutoContinueIfEnabled()
            }
        }
    }

    fun redoMessage(targetMessage: ChatMessage) {
        if (_isGenerating.value || targetMessage.role != "model") return
        val persona = (characterState.value as? CharacterDetailState.Success)?.character ?: return
        val messages = (messagesState.value as? MessagesState.Success)?.messages ?: return
        val targetIdx = messages.indexOfFirst { it.id == targetMessage.id }
        if (targetIdx == -1) return

        cancelAutoContinue()
        _autoContinueEnabled.value = false
        _chatError.value = null

        val currentVariants = _variantsByMessageId.value[targetMessage.id]?.answers
            ?: listOf(targetMessage.text)

        val preceding = messages.take(targetIdx)
        val triggerUserMsg = if (preceding.lastOrNull()?.role == "user") {
            preceding.last().text
        } else {
            null
        }
        val contextBefore = if (triggerUserMsg != null) preceding.dropLast(1) else preceding
        val activeMemory = memoryStore.getMemory(currentUserId, characterId)

        _isGenerating.value = true
        _replacingMessageId.value = targetMessage.id
        _streamingReply.value = ""

        viewModelScope.launch {
            try {
                // If user redoes an earlier bot turn, archive branch and rewind subsequent messages cleanly.
                if (targetIdx < messages.lastIndex) {
                    if (messages.any { it.role == "user" } || messages.size > 1) {
                        _savedSessions.value = historyStore.archiveSession(
                            userId = currentUserId,
                            characterId = characterId,
                            messages = messages,
                            memoryDigest = activeMemory
                        )
                    }
                    val rewindResult = repository.rewindToMessage(persona, targetMessage.id)
                    if (rewindResult.isFailure) {
                        _chatError.value = rewindResult.exceptionOrNull()?.localizedMessage
                            ?: "Could not prepare message for redo."
                        return@launch
                    }
                    val keptIds = messages.take(targetIdx + 1).map { it.id }.toSet()
                    _variantsByMessageId.update { map -> map.filterKeys { it in keptIds } }
                }

                var latestReply = ""
                var lastUiEmitMs = 0L
                aiEngine.streamAlternativeReply(
                    persona = persona,
                    contextBeforeReply = contextBefore,
                    triggerUserMessage = triggerUserMsg,
                    attemptIndex = currentVariants.size,
                    previousSample = targetMessage.text,
                    memoryDigest = activeMemory
                ).collect { partial ->
                    latestReply = partial
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    if (nowMs - lastUiEmitMs >= 75L) {
                        lastUiEmitMs = nowMs
                        _streamingReply.value = partial
                    }
                }
                if (latestReply.isNotEmpty() && _streamingReply.value != latestReply) {
                    _streamingReply.value = latestReply
                }

                if (latestReply.isNotBlank()) {
                    val replaceResult = repository.replaceModelMessage(
                        characterId = characterId,
                        messageId = targetMessage.id,
                        newText = latestReply
                    )
                    replaceResult.onSuccess { finalId ->
                        val updatedAnswers = currentVariants + latestReply
                        _variantsByMessageId.update { map ->
                            val withoutOld = if (finalId != targetMessage.id) map - targetMessage.id else map
                            withoutOld + (finalId to MessageVariantsState(
                                answers = updatedAnswers,
                                selectedIndex = updatedAnswers.lastIndex
                            ))
                        }
                    }.onFailure { err ->
                        _chatError.value = err.localizedMessage ?: "Failed to save alternative reply."
                    }
                } else {
                    _chatError.value = "${persona.name} did not generate an alternative reply."
                }
            } catch (e: TimeoutCancellationException) {
                logAiFailure("Redo timeout", e)
                _chatError.value = "${persona.name} took too long to redo."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logAiFailure("Redo", e)
                _chatError.value = formatAiErrorMessage(e, "Could not redo message right now. Please try again.")
            } finally {
                _isGenerating.value = false
                _streamingReply.value = null
                _replacingMessageId.value = null
            }
        }
    }

    fun selectAnswerVariant(messageId: String, variantIndex: Int) {
        if (_isGenerating.value) return
        val variantState = _variantsByMessageId.value[messageId] ?: return
        if (variantIndex !in variantState.answers.indices || variantIndex == variantState.selectedIndex) return

        val chosenText = variantState.answers[variantIndex]
        viewModelScope.launch {
            _chatError.value = null
            repository.replaceModelMessage(
                characterId = characterId,
                messageId = messageId,
                newText = chosenText
            ).onSuccess { finalId ->
                _variantsByMessageId.update { map ->
                    val withoutOld = if (finalId != messageId) map - messageId else map
                    withoutOld + (finalId to variantState.copy(selectedIndex = variantIndex))
                }
            }.onFailure { err ->
                _chatError.value = err.localizedMessage ?: "Could not switch answer."
            }
        }
    }

    fun restoreToMessage(targetMessage: ChatMessage) {
        if (_isGenerating.value) return
        val persona = (characterState.value as? CharacterDetailState.Success)?.character ?: return
        val messages = (messagesState.value as? MessagesState.Success)?.messages ?: return
        val targetIdx = messages.indexOfFirst { it.id == targetMessage.id }
        if (targetIdx == -1) return

        cancelAutoContinue()
        _autoContinueEnabled.value = false
        _chatError.value = null

        viewModelScope.launch {
            val activeMemory = memoryStore.getMemory(currentUserId, characterId)
            if (targetIdx < messages.lastIndex) {
                _savedSessions.value = historyStore.archiveSession(
                    userId = currentUserId,
                    characterId = characterId,
                    messages = messages,
                    memoryDigest = activeMemory
                )
            }
            repository.rewindToMessage(persona, targetMessage.id)
                .onSuccess {
                    val keptIds = messages.take(targetIdx + 1).map { it.id }.toSet()
                    _variantsByMessageId.update { map -> map.filterKeys { it in keptIds } }
                    _statusBanner.value = "Restored conversation to message #${targetIdx + 1}."
                }
                .onFailure { err ->
                    _chatError.value = err.localizedMessage ?: "Could not restore conversation to that message."
                }
        }
    }

    /**
     * Archives the current conversation to this character's history and starts a fresh chat.
     */
    fun restartConversation() {
        val persona = (characterState.value as? CharacterDetailState.Success)?.character ?: return
        if (_isGenerating.value) return

        cancelAutoContinue()
        _autoContinueEnabled.value = false
        _chatError.value = null

        viewModelScope.launch {
            val currentMessages = (messagesState.value as? MessagesState.Success)?.messages ?: emptyList()
            val currentMemory = memoryStore.getMemory(currentUserId, characterId)
            if (currentMessages.isNotEmpty()) {
                _savedSessions.value = historyStore.archiveSession(
                    userId = currentUserId,
                    characterId = characterId,
                    messages = currentMessages,
                    memoryDigest = currentMemory
                )
            }

            repository.clearConversation(persona)
                .onSuccess {
                    memoryStore.clearMemory(currentUserId, characterId)
                    _memorySummary.value = ""
                    _variantsByMessageId.value = emptyMap()
                    _statusBanner.value = "Saved previous chat to ${persona.name}'s history and started fresh."
                }
                .onFailure { err ->
                    _chatError.value = err.localizedMessage ?: "Could not restart conversation."
                }
        }
    }

    fun loadSavedSession(session: SavedConversationSession) {
        if (_isGenerating.value) return
        val persona = (characterState.value as? CharacterDetailState.Success)?.character ?: return

        cancelAutoContinue()
        _autoContinueEnabled.value = false
        _chatError.value = null

        viewModelScope.launch {
            val currentMessages = (messagesState.value as? MessagesState.Success)?.messages ?: emptyList()
            val currentMemory = memoryStore.getMemory(currentUserId, characterId)
            if (currentMessages.any { it.role == "user" } || currentMessages.size > 1) {
                _savedSessions.value = historyStore.archiveSession(
                    userId = currentUserId,
                    characterId = characterId,
                    messages = currentMessages,
                    memoryDigest = currentMemory
                )
            }

            repository.restoreConversation(characterId, session.messages)
                .onSuccess {
                    memoryStore.saveMemory(currentUserId, characterId, session.memoryDigest)
                    _memorySummary.value = session.memoryDigest
                    _variantsByMessageId.value = emptyMap()
                    _statusBanner.value = "Loaded saved conversation (${session.messageCount} msgs) with ${persona.name}."
                }
                .onFailure { err ->
                    _chatError.value = err.localizedMessage ?: "Could not restore saved conversation."
                }
        }
    }

    fun deleteSavedSession(sessionId: String) {
        viewModelScope.launch {
            _savedSessions.value = historyStore.deleteSession(currentUserId, characterId, sessionId)
        }
    }

    private fun refreshMemoryInBackground(
        persona: CharacterPersona,
        existingMemory: String,
        messages: List<ChatMessage>
    ) {
        viewModelScope.launch {
            runCatching {
                aiEngine.summarizeConversationMemory(
                    persona = persona,
                    existingMemory = existingMemory,
                    recentMessages = messages
                )
            }.onSuccess { updated ->
                if (updated.isNotBlank()) {
                    memoryStore.saveMemory(currentUserId, characterId, updated)
                    _memorySummary.value = updated
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Background memory refresh failed", err)
                if (existingMemory.isBlank()) {
                    val fallbackSnippet = messages.takeLast(4)
                        .joinToString("\n") { msg ->
                            val who = if (msg.role == "model") persona.name else "User"
                            "- $who: ${msg.text.trim().take(180)}"
                        }
                    memoryStore.saveMemory(currentUserId, characterId, fallbackSnippet)
                    _memorySummary.value = fallbackSnippet
                }
            }
        }
    }

    private fun logAiFailure(action: String, error: Throwable) {
        val causeChain = generateSequence(error) { it.cause }
            .joinToString(" -> ") { "${it::class.simpleName}: ${it.message.orEmpty()}" }
        Log.e(TAG, "$action failed ($causeChain)", error)
    }

    private fun formatAiErrorMessage(error: Throwable, fallback: String): String {
        val chain = generateSequence(error) { it.cause }.toList()
        val combined = chain.mapNotNull { it.message?.lowercase() }.joinToString(" | ")
        return when {
            chain.any {
                it is java.net.UnknownHostException ||
                    it is java.net.ConnectException ||
                    it is java.net.SocketException ||
                    it is java.net.SocketTimeoutException
            } || "unable to resolve host" in combined || "failed to connect" in combined ->
                "Connection error while reaching AI. Check your internet and try again."

            "app check" in combined ->
                "App verification failed. Please reopen the app and try again."

            else -> {
                val raw = error.localizedMessage?.trim().orEmpty()
                if (raw.isEmpty() || raw.equals("Something unexpected happened.", ignoreCase = true)) {
                    fallback
                } else {
                    raw
                }
            }
        }
    }

    override fun onCleared() {
        cancelAutoContinue()
        super.onCleared()
    }

    private companion object {
        const val TAG = "ChatVM"
        const val MAX_AUTO_BURST = 3
    }
}
