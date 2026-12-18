package com.example.data.storage

import android.content.Context
import com.example.data.model.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedChatMessage(
    val role: String,
    val text: String
)

data class SavedConversationSession(
    val id: String,
    val savedAtMillis: Long,
    val preview: String,
    val messageCount: Int,
    val memoryDigest: String,
    val messages: List<SavedChatMessage>
)

/**
 * Stores archived conversation sessions separately for each character so users can
 * restart chats any number of times while keeping every character's history intact.
 */
class ConversationHistoryStore(context: Context) {
    private val historyDir = File(context.applicationContext.filesDir, "chat_histories").apply {
        mkdirs()
    }

    suspend fun getSessions(userId: String, characterId: String): List<SavedConversationSession> =
        withContext(Dispatchers.IO) {
            readSessionsSync(userId, characterId)
        }

    suspend fun archiveSession(
        userId: String,
        characterId: String,
        messages: List<ChatMessage>,
        memoryDigest: String
    ): List<SavedConversationSession> = withContext(Dispatchers.IO) {
        val validMessages = messages
            .filter { it.text.isNotBlank() }
            .map { SavedChatMessage(role = if (it.role == "model") "model" else "user", text = it.text.trim()) }

        val existing = readSessionsSync(userId, characterId)
        if (validMessages.isEmpty()) return@withContext existing

        // Avoid cluttering history with duplicate identical snapshots back-to-back.
        val latest = existing.firstOrNull()
        if (latest != null && latest.messages == validMessages) {
            return@withContext existing
        }

        val lastPreviewRaw = validMessages.lastOrNull()?.text.orEmpty()
            .replace("**", "")
            .replace("*", "")
            .replace('\n', ' ')
            .trim()
        val preview = lastPreviewRaw.take(140)

        val newSession = SavedConversationSession(
            id = "sess_${UUID.randomUUID().toString().take(12)}",
            savedAtMillis = System.currentTimeMillis(),
            preview = preview,
            messageCount = validMessages.size,
            memoryDigest = memoryDigest.trim().take(2400),
            messages = validMessages
        )

        val updated = (listOf(newSession) + existing).take(40)
        writeSessionsSync(userId, characterId, updated)
        updated
    }

    suspend fun deleteSession(
        userId: String,
        characterId: String,
        sessionId: String
    ): List<SavedConversationSession> = withContext(Dispatchers.IO) {
        val updated = readSessionsSync(userId, characterId).filterNot { it.id == sessionId }
        writeSessionsSync(userId, characterId, updated)
        updated
    }

    private fun sessionFile(userId: String, characterId: String): File {
        val safeUser = userId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val safeChar = characterId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(historyDir, "${safeUser}__${safeChar}.json")
    }

    private fun readSessionsSync(userId: String, characterId: String): List<SavedConversationSession> {
        if (userId.isBlank() || characterId.isBlank()) return emptyList()
        val file = sessionFile(userId, characterId)
        if (!file.exists()) return emptyList()

        return runCatching {
            val root = JSONArray(file.readText())
            buildList {
                for (i in 0 until root.length()) {
                    val obj = root.optJSONObject(i) ?: continue
                    val msgArr = obj.optJSONArray("messages") ?: JSONArray()
                    val parsedMsgs = buildList {
                        for (j in 0 until msgArr.length()) {
                            val m = msgArr.optJSONObject(j) ?: continue
                            val text = m.optString("text", "")
                            if (text.isNotBlank()) {
                                add(
                                    SavedChatMessage(
                                        role = if (m.optString("role") == "model") "model" else "user",
                                        text = text
                                    )
                                )
                            }
                        }
                    }
                    add(
                        SavedConversationSession(
                            id = obj.optString("id", "sess_$i"),
                            savedAtMillis = obj.optLong("savedAtMillis", 0L),
                            preview = obj.optString("preview", ""),
                            messageCount = obj.optInt("messageCount", parsedMsgs.size),
                            memoryDigest = obj.optString("memoryDigest", ""),
                            messages = parsedMsgs
                        )
                    )
                }
            }.sortedByDescending { it.savedAtMillis }
        }.getOrDefault(emptyList())
    }

    private fun writeSessionsSync(
        userId: String,
        characterId: String,
        sessions: List<SavedConversationSession>
    ) {
        if (userId.isBlank() || characterId.isBlank()) return
        val file = sessionFile(userId, characterId)
        val root = JSONArray()
        sessions.forEach { session ->
            val obj = JSONObject().apply {
                put("id", session.id)
                put("savedAtMillis", session.savedAtMillis)
                put("preview", session.preview)
                put("messageCount", session.messageCount)
                put("memoryDigest", session.memoryDigest)
                val msgsArr = JSONArray()
                session.messages.forEach { msg ->
                    msgsArr.put(
                        JSONObject().apply {
                            put("role", msg.role)
                            put("text", msg.text)
                        }
                    )
                }
                put("messages", msgsArr)
            }
            root.put(obj)
        }
        file.writeText(root.toString())
    }
}
