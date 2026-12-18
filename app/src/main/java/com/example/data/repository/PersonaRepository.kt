package com.example.data.repository

import com.example.data.model.CharacterDraft
import com.example.data.model.CharacterPersona
import com.example.data.model.ChatMessage
import com.example.data.model.PersonaCatalog
import com.example.data.storage.SavedChatMessage
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.UUID

interface PersonaRepository {
    fun observeCharacters(userId: String): Flow<List<CharacterPersona>>
    fun observeCharacter(userId: String, characterId: String): Flow<CharacterPersona?>
    fun observeMessages(userId: String, characterId: String): Flow<List<ChatMessage>>
    suspend fun createCharacter(draft: CharacterDraft): Result<String>
    suspend fun updateCharacter(characterId: String, draft: CharacterDraft): Result<Unit>
    suspend fun deleteCharacter(characterId: String): Result<Unit>
    suspend fun saveChatMessage(characterId: String, role: String, text: String): Result<Unit>
    suspend fun clearConversation(character: CharacterPersona): Result<Unit>
    suspend fun restoreConversation(characterId: String, messages: List<SavedChatMessage>): Result<Unit>
    suspend fun rewindToMessage(character: CharacterPersona, targetMessageId: String): Result<Unit>
    suspend fun replaceModelMessage(characterId: String, messageId: String, newText: String): Result<String>
    suspend fun seedStarterCharacters(): Result<Unit>
}

/**
 * In-memory preview repository used when browsing the app without signing in.
 * Keeps all character creation, editing, and live AI chat functional without touching Firestore.
 */
object DemoCharacterRepository : PersonaRepository {
    const val DEMO_USER_ID = "demo_local_user"

    private val charactersFlow = MutableStateFlow<List<CharacterPersona>>(emptyList())
    private val messagesFlow = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

    init {
        populateStarters()
    }

    private fun populateStarters() {
        val now = Timestamp.now()
        val (starterChars, starterMsgs) = buildStarterBatch(now)
        charactersFlow.value = starterChars
        messagesFlow.value = starterMsgs
    }

    private fun buildStarterBatch(now: Timestamp): Pair<List<CharacterPersona>, Map<String, List<ChatMessage>>> {
        val starterChars = mutableListOf<CharacterPersona>()
        val starterMsgs = mutableMapOf<String, List<ChatMessage>>()

        PersonaCatalog.starterDrafts().forEachIndexed { index, draft ->
            val charId = "demo_starter_${index + 1}_${UUID.randomUUID().toString().take(4)}"
            val greeting = draft.greeting.trim().take(500)
            val hasGreeting = greeting.isNotEmpty()
            val persona = CharacterPersona(
                id = charId,
                userId = DEMO_USER_ID,
                name = draft.name,
                tagline = draft.tagline,
                avatarKey = draft.avatarKey,
                accentKey = draft.accentKey,
                traits = draft.traits,
                backstory = draft.backstory,
                speakingStyle = draft.speakingStyle,
                greeting = greeting,
                lastMessagePreview = if (hasGreeting) greeting.replace('\n', ' ').take(200) else "",
                messageCount = if (hasGreeting) 1L else 0L,
                createdAt = now,
                updatedAt = now
            )
            starterChars.add(persona)
            starterMsgs[charId] = if (hasGreeting) {
                listOf(
                    ChatMessage(
                        id = "demo_msg_${index + 1}_0_${UUID.randomUUID().toString().take(4)}",
                        userId = DEMO_USER_ID,
                        characterId = charId,
                        role = "model",
                        text = greeting,
                        createdAt = now
                    )
                )
            } else {
                emptyList()
            }
        }
        return starterChars to starterMsgs
    }

    override fun observeCharacters(userId: String): Flow<List<CharacterPersona>> =
        charactersFlow.map { list ->
            list.sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }

    override fun observeCharacter(userId: String, characterId: String): Flow<CharacterPersona?> =
        charactersFlow.map { list -> list.firstOrNull { it.id == characterId } }

    override fun observeMessages(userId: String, characterId: String): Flow<List<ChatMessage>> =
        messagesFlow.map { map -> map[characterId].orEmpty() }

    override suspend fun createCharacter(draft: CharacterDraft): Result<String> {
        val name = draft.name.trim().take(60)
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Character name is required."))
        val backstory = draft.backstory.trim().take(2500)
        if (backstory.isEmpty()) return Result.failure(IllegalArgumentException("Character backstory is required."))

        val now = Timestamp.now()
        val charId = "demo_${UUID.randomUUID().toString().take(12)}"
        val greeting = draft.greeting.trim().take(500)
        val hasGreeting = greeting.isNotEmpty()

        val newChar = CharacterPersona(
            id = charId,
            userId = DEMO_USER_ID,
            name = name,
            tagline = draft.tagline.trim().take(100),
            avatarKey = draft.avatarKey.trim().ifEmpty { "emblem_spark" }.take(64),
            accentKey = draft.accentKey.trim().ifEmpty { "amber" }.take(32),
            traits = draft.traits.map { it.trim().take(32) }.filter { it.isNotEmpty() }.distinct().take(8),
            backstory = backstory,
            speakingStyle = draft.speakingStyle.trim().take(600),
            greeting = greeting,
            lastMessagePreview = if (hasGreeting) greeting.replace('\n', ' ').take(200) else "",
            messageCount = if (hasGreeting) 1L else 0L,
            createdAt = now,
            updatedAt = now
        )

        charactersFlow.update { current -> listOf(newChar) + current }
        messagesFlow.update { current ->
            val initialMsgs = if (hasGreeting) {
                listOf(
                    ChatMessage(
                        id = "msg_${UUID.randomUUID().toString().take(12)}",
                        userId = DEMO_USER_ID,
                        characterId = charId,
                        role = "model",
                        text = greeting,
                        createdAt = now
                    )
                )
            } else {
                emptyList()
            }
            current + (charId to initialMsgs)
        }
        return Result.success(charId)
    }

    override suspend fun updateCharacter(characterId: String, draft: CharacterDraft): Result<Unit> {
        val name = draft.name.trim().take(60)
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Character name is required."))
        val backstory = draft.backstory.trim().take(2500)
        if (backstory.isEmpty()) return Result.failure(IllegalArgumentException("Character backstory is required."))

        val now = Timestamp.now()
        charactersFlow.update { current ->
            current.map { existing ->
                if (existing.id == characterId) {
                    existing.copy(
                        name = name,
                        tagline = draft.tagline.trim().take(100),
                        avatarKey = draft.avatarKey.trim().ifEmpty { "emblem_spark" }.take(64),
                        accentKey = draft.accentKey.trim().ifEmpty { "amber" }.take(32),
                        traits = draft.traits.map { it.trim().take(32) }.filter { it.isNotEmpty() }.distinct().take(8),
                        backstory = backstory,
                        speakingStyle = draft.speakingStyle.trim().take(600),
                        greeting = draft.greeting.trim().take(500),
                        updatedAt = now
                    )
                } else {
                    existing
                }
            }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        charactersFlow.update { current -> current.filterNot { it.id == characterId } }
        messagesFlow.update { current -> current - characterId }
        return Result.success(Unit)
    }

    override suspend fun saveChatMessage(characterId: String, role: String, text: String): Result<Unit> {
        val cleanText = text.trim().take(12000)
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))

        val now = Timestamp.now()
        val msg = ChatMessage(
            id = "msg_${UUID.randomUUID().toString().take(12)}",
            userId = DEMO_USER_ID,
            characterId = characterId,
            role = role,
            text = cleanText,
            createdAt = now
        )
        messagesFlow.update { current ->
            val existing = current[characterId].orEmpty()
            current + (characterId to (existing + msg))
        }
        charactersFlow.update { current ->
            current.map { persona ->
                if (persona.id == characterId) {
                    persona.copy(
                        lastMessagePreview = cleanText.replace('\n', ' ').take(200),
                        messageCount = persona.messageCount + 1L,
                        updatedAt = now
                    )
                } else {
                    persona
                }
            }
        }
        return Result.success(Unit)
    }

    override suspend fun clearConversation(character: CharacterPersona): Result<Unit> {
        val now = Timestamp.now()
        val greeting = character.greeting.trim().take(500)
        val hasGreeting = greeting.isNotEmpty()

        messagesFlow.update { current ->
            val resetMsgs = if (hasGreeting) {
                listOf(
                    ChatMessage(
                        id = "msg_${UUID.randomUUID().toString().take(12)}",
                        userId = DEMO_USER_ID,
                        characterId = character.id,
                        role = "model",
                        text = greeting,
                        createdAt = now
                    )
                )
            } else {
                emptyList()
            }
            current + (character.id to resetMsgs)
        }
        charactersFlow.update { current ->
            current.map { persona ->
                if (persona.id == character.id) {
                    persona.copy(
                        lastMessagePreview = if (hasGreeting) greeting.replace('\n', ' ').take(200) else "",
                        messageCount = if (hasGreeting) 1L else 0L,
                        updatedAt = now
                    )
                } else {
                    persona
                }
            }
        }
        return Result.success(Unit)
    }

    override suspend fun restoreConversation(
        characterId: String,
        messages: List<SavedChatMessage>
    ): Result<Unit> {
        val now = Timestamp.now()
        val restored = messages
            .filter { it.text.isNotBlank() }
            .mapIndexed { idx, saved ->
                ChatMessage(
                    id = "msg_${UUID.randomUUID().toString().take(12)}_$idx",
                    userId = DEMO_USER_ID,
                    characterId = characterId,
                    role = if (saved.role == "model") "model" else "user",
                    text = saved.text.trim().take(12000),
                    createdAt = Timestamp(now.seconds - messages.size + idx, 0)
                )
            }

        messagesFlow.update { current -> current + (characterId to restored) }
        val lastPreview = restored.lastOrNull()?.text?.replace('\n', ' ')?.take(200).orEmpty()
        charactersFlow.update { current ->
            current.map { persona ->
                if (persona.id == characterId) {
                    persona.copy(
                        lastMessagePreview = lastPreview,
                        messageCount = restored.size.toLong(),
                        updatedAt = now
                    )
                } else {
                    persona
                }
            }
        }
        return Result.success(Unit)
    }

    override suspend fun rewindToMessage(
        character: CharacterPersona,
        targetMessageId: String
    ): Result<Unit> {
        val currentList = messagesFlow.value[character.id].orEmpty()
        val idx = currentList.indexOfFirst { it.id == targetMessageId }
        if (idx == -1) return Result.failure(IllegalArgumentException("Target message not found."))

        val kept = currentList.take(idx + 1)
        val now = Timestamp.now()
        val lastPreview = kept.lastOrNull()?.text?.replace('\n', ' ')?.take(200).orEmpty()

        messagesFlow.update { current -> current + (character.id to kept) }
        charactersFlow.update { current ->
            current.map { persona ->
                if (persona.id == character.id) {
                    persona.copy(
                        lastMessagePreview = lastPreview,
                        messageCount = kept.size.toLong(),
                        updatedAt = now
                    )
                } else {
                    persona
                }
            }
        }
        return Result.success(Unit)
    }

    override suspend fun replaceModelMessage(
        characterId: String,
        messageId: String,
        newText: String
    ): Result<String> {
        val cleanText = newText.trim().take(12000)
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))

        val now = Timestamp.now()
        var isLast = false
        messagesFlow.update { current ->
            val existing = current[characterId].orEmpty()
            val idx = existing.indexOfFirst { it.id == messageId }
            if (idx == -1) return@update current
            isLast = (idx == existing.lastIndex)
            val updatedList = existing.toMutableList().apply {
                this[idx] = this[idx].copy(text = cleanText)
            }
            current + (characterId to updatedList)
        }
        if (isLast) {
            charactersFlow.update { current ->
                current.map { persona ->
                    if (persona.id == characterId) {
                        persona.copy(
                            lastMessagePreview = cleanText.replace('\n', ' ').take(200),
                            updatedAt = now
                        )
                    } else {
                        persona
                    }
                }
            }
        }
        return Result.success(messageId)
    }

    override suspend fun seedStarterCharacters(): Result<Unit> {
        val (starterChars, starterMsgs) = buildStarterBatch(Timestamp.now())
        messagesFlow.update { current -> current + starterMsgs }
        charactersFlow.update { current -> starterChars + current }
        return Result.success(Unit)
    }
}
