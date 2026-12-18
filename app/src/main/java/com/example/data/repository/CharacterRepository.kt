package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CharacterDraft
import com.example.data.model.CharacterPersona
import com.example.data.model.ChatMessage
import com.example.data.model.PersonaCatalog
import com.example.data.storage.SavedChatMessage
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CharacterRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : PersonaRepository {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun charactersCollection(userId: String) =
        db.collection("users").document(userId).collection("characters")

    private fun messagesCollection(userId: String, characterId: String) =
        charactersCollection(userId).document(characterId).collection("messages")

    override fun observeCharacters(userId: String): Flow<List<CharacterPersona>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/characters"
        emitAll(
            charactersCollection(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CharacterPersona::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeCharacter(userId: String, characterId: String): Flow<CharacterPersona?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        require(characterId.isNotBlank()) { "Character ID cannot be blank." }
        val docRef = charactersCollection(uid).document(characterId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            CharacterPersona::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    override fun observeMessages(userId: String, characterId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        require(characterId.isNotBlank()) { "Character ID cannot be blank." }
        val path = "users/$uid/characters/$characterId/messages"
        emitAll(
            messagesCollection(uid, characterId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun createCharacter(draft: CharacterDraft): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters"
        return try {
            val uid = requireUserId()
            val validated = normalizeDraft(draft)
            val charRef = charactersCollection(uid).document()
            docPath = charRef.path

            val hasGreeting = validated.greeting.isNotEmpty()
            val preview = if (hasGreeting) validated.greeting.replace('\n', ' ').take(200) else ""
            val initialCount = if (hasGreeting) 1L else 0L

            val batch = db.batch()
            val charPayload = mapOf(
                "userId" to uid,
                "name" to validated.name,
                "tagline" to validated.tagline,
                "avatarKey" to validated.avatarKey,
                "accentKey" to validated.accentKey,
                "traits" to validated.traits,
                "backstory" to validated.backstory,
                "speakingStyle" to validated.speakingStyle,
                "greeting" to validated.greeting,
                "lastMessagePreview" to preview,
                "messageCount" to initialCount,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(charRef, charPayload)

            if (hasGreeting) {
                val greetingRef = messagesCollection(uid, charRef.id).document()
                val greetingPayload = mapOf(
                    "userId" to uid,
                    "characterId" to charRef.id,
                    "role" to "model",
                    "text" to validated.greeting,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                batch.set(greetingRef, greetingPayload)
            }

            batch.commit().await()
            Result.success(charRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateCharacter(characterId: String, draft: CharacterDraft): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/$characterId"
        return try {
            val uid = requireUserId()
            require(characterId.isNotBlank()) { "Character ID must not be blank." }
            val validated = normalizeDraft(draft)
            val charRef = charactersCollection(uid).document(characterId)
            docPath = charRef.path

            val updatePayload = mapOf(
                "name" to validated.name,
                "tagline" to validated.tagline,
                "avatarKey" to validated.avatarKey,
                "accentKey" to validated.accentKey,
                "traits" to validated.traits,
                "backstory" to validated.backstory,
                "speakingStyle" to validated.speakingStyle,
                "greeting" to validated.greeting,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            charRef.update(updatePayload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/$characterId"
        return try {
            val uid = requireUserId()
            require(characterId.isNotBlank()) { "Character ID must not be blank." }
            val charRef = charactersCollection(uid).document(characterId)
            docPath = charRef.path

            // Clean up subcollection messages first in chunks
            val msgsSnapshot = messagesCollection(uid, characterId).get().await()
            val docs = msgsSnapshot.documents
            for (chunk in docs.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            charRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun saveChatMessage(
        characterId: String,
        role: String,
        text: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/$characterId/messages"
        return try {
            val uid = requireUserId()
            require(characterId.isNotBlank()) { "Character ID must not be blank." }
            require(role == "user" || role == "model") { "Invalid message role: $role" }
            val cleanText = text.trim().take(12000)
            require(cleanText.isNotEmpty()) { "Message cannot be empty." }

            val charRef = charactersCollection(uid).document(characterId)
            val msgRef = messagesCollection(uid, characterId).document()
            docPath = msgRef.path

            val batch = db.batch()
            batch.set(
                msgRef,
                mapOf(
                    "userId" to uid,
                    "characterId" to characterId,
                    "role" to role,
                    "text" to cleanText,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                charRef,
                mapOf(
                    "lastMessagePreview" to cleanText.replace('\n', ' ').take(200),
                    "messageCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun clearConversation(character: CharacterPersona): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/${character.id}/messages"
        return try {
            val uid = requireUserId()
            require(character.id.isNotBlank()) { "Character ID must not be blank." }

            val charRef = charactersCollection(uid).document(character.id)
            val msgsSnapshot = messagesCollection(uid, character.id).get().await()
            for (chunk in msgsSnapshot.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            val greeting = character.greeting.trim().take(500)
            val batch = db.batch()
            if (greeting.isNotEmpty()) {
                val greetingRef = messagesCollection(uid, character.id).document()
                batch.set(
                    greetingRef,
                    mapOf(
                        "userId" to uid,
                        "characterId" to character.id,
                        "role" to "model",
                        "text" to greeting,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    charRef,
                    mapOf(
                        "lastMessagePreview" to greeting.replace('\n', ' ').take(200),
                        "messageCount" to 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    charRef,
                    mapOf(
                        "lastMessagePreview" to "",
                        "messageCount" to 0L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun restoreConversation(
        characterId: String,
        messages: List<SavedChatMessage>
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/$characterId/messages"
        return try {
            val uid = requireUserId()
            require(characterId.isNotBlank()) { "Character ID must not be blank." }
            val charRef = charactersCollection(uid).document(characterId)

            val existingSnap = messagesCollection(uid, characterId).get().await()
            for (chunk in existingSnap.documents.chunked(400)) {
                val delBatch = db.batch()
                chunk.forEach { delBatch.delete(it.reference) }
                delBatch.commit().await()
            }

            val cleanMsgs = messages.filter { it.text.isNotBlank() }
            val baseSeconds = (System.currentTimeMillis() / 1000L) - cleanMsgs.size - 10L
            cleanMsgs.chunked(400).forEachIndexed { chunkIdx, chunk ->
                val writeBatch = db.batch()
                chunk.forEachIndexed { innerIdx, saved ->
                    val globalIdx = chunkIdx * 400 + innerIdx
                    val msgRef = messagesCollection(uid, characterId).document()
                    docPath = msgRef.path
                    writeBatch.set(
                        msgRef,
                        mapOf(
                            "userId" to uid,
                            "characterId" to characterId,
                            "role" to if (saved.role == "model") "model" else "user",
                            "text" to saved.text.trim().take(12000),
                            "createdAt" to Timestamp(baseSeconds + globalIdx, 0)
                        )
                    )
                }
                writeBatch.commit().await()
            }

            val preview = cleanMsgs.lastOrNull()?.text?.replace('\n', ' ')?.take(200).orEmpty()
            charRef.update(
                mapOf(
                    "lastMessagePreview" to preview,
                    "messageCount" to cleanMsgs.size.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun rewindToMessage(
        character: CharacterPersona,
        targetMessageId: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/${character.id}/messages"
        return try {
            val uid = requireUserId()
            require(character.id.isNotBlank()) { "Character ID must not be blank." }
            val charRef = charactersCollection(uid).document(character.id)
            val msgsSnap = messagesCollection(uid, character.id)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()

            val docs = msgsSnap.documents
            val targetIdx = docs.indexOfFirst { it.id == targetMessageId }
            if (targetIdx == -1) {
                return Result.failure(IllegalArgumentException("Target message not found."))
            }

            val toDelete = docs.drop(targetIdx + 1)
            for (chunk in toDelete.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            val preview = docs[targetIdx].getString("text")?.replace('\n', ' ')?.take(200).orEmpty()
            charRef.update(
                mapOf(
                    "lastMessagePreview" to preview,
                    "messageCount" to (targetIdx + 1).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun replaceModelMessage(
        characterId: String,
        messageId: String,
        newText: String
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters/$characterId/messages/$messageId"
        return try {
            val uid = requireUserId()
            require(characterId.isNotBlank()) { "Character ID must not be blank." }
            val cleanText = newText.trim().take(12000)
            require(cleanText.isNotEmpty()) { "Message cannot be empty." }

            val msgsSnap = messagesCollection(uid, characterId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()
            val docs = msgsSnap.documents
            val idx = docs.indexOfFirst { it.id == messageId }
            if (idx == -1) {
                return Result.failure(IllegalArgumentException("Message not found."))
            }

            val targetDoc = docs[idx]
            val preservedTimestamp = targetDoc.getTimestamp("createdAt")
                ?: Timestamp((System.currentTimeMillis() / 1000L) - 1L, 0)
            val newRef = messagesCollection(uid, characterId).document()
            val charRef = charactersCollection(uid).document(characterId)

            val batch = db.batch()
            batch.delete(targetDoc.reference)
            batch.set(
                newRef,
                mapOf(
                    "userId" to uid,
                    "characterId" to characterId,
                    "role" to "model",
                    "text" to cleanText,
                    "createdAt" to preservedTimestamp
                )
            )
            if (idx == docs.lastIndex) {
                batch.update(
                    charRef,
                    mapOf(
                        "lastMessagePreview" to cleanText.replace('\n', ' ').take(200),
                        "messageCount" to docs.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(newRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun seedStarterCharacters(): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/characters"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            for (draft in PersonaCatalog.starterDrafts()) {
                val validated = normalizeDraft(draft)
                val charRef = charactersCollection(uid).document()
                docPath = charRef.path
                val hasGreeting = validated.greeting.isNotEmpty()
                batch.set(
                    charRef,
                    mapOf(
                        "userId" to uid,
                        "name" to validated.name,
                        "tagline" to validated.tagline,
                        "avatarKey" to validated.avatarKey,
                        "accentKey" to validated.accentKey,
                        "traits" to validated.traits,
                        "backstory" to validated.backstory,
                        "speakingStyle" to validated.speakingStyle,
                        "greeting" to validated.greeting,
                        "lastMessagePreview" to if (hasGreeting) validated.greeting.replace('\n', ' ').take(200) else "",
                        "messageCount" to if (hasGreeting) 1L else 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (hasGreeting) {
                    val msgRef = messagesCollection(uid, charRef.id).document()
                    batch.set(
                        msgRef,
                        mapOf(
                            "userId" to uid,
                            "characterId" to charRef.id,
                            "role" to "model",
                            "text" to validated.greeting,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private fun normalizeDraft(draft: CharacterDraft): CharacterDraft {
        val name = draft.name.trim().take(60)
        require(name.isNotEmpty()) { "Character name is required." }
        val backstory = draft.backstory.trim().take(2500)
        require(backstory.isNotEmpty()) { "Character backstory is required." }

        val cleanTraits = draft.traits
            .map { it.trim().take(32) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)

        return draft.copy(
            name = name,
            tagline = draft.tagline.trim().take(100),
            avatarKey = draft.avatarKey.trim().ifEmpty { "emblem_spark" }.take(64),
            accentKey = draft.accentKey.trim().ifEmpty { "amber" }.take(32),
            traits = cleanTraits,
            backstory = backstory,
            speakingStyle = draft.speakingStyle.trim().take(600),
            greeting = draft.greeting.trim().take(500)
        )
    }
}
