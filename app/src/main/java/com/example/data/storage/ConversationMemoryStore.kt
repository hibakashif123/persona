package com.example.data.storage

import android.content.Context

class ConversationMemoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "persona_conversation_memory",
        Context.MODE_PRIVATE
    )

    fun getMemory(userId: String, characterId: String): String {
        if (userId.isBlank() || characterId.isBlank()) return ""
        return prefs.getString(key(userId, characterId), "").orEmpty()
    }

    fun saveMemory(userId: String, characterId: String, summary: String) {
        if (userId.isBlank() || characterId.isBlank()) return
        val clean = summary.trim().take(2400)
        prefs.edit().putString(key(userId, characterId), clean).apply()
    }

    fun clearMemory(userId: String, characterId: String) {
        if (userId.isBlank() || characterId.isBlank()) return
        prefs.edit().remove(key(userId, characterId)).apply()
    }

    private fun key(userId: String, characterId: String): String =
        "mem_${userId}_$characterId"
}
