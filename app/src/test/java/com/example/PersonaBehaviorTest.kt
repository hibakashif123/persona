package com.example

import android.content.Context
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.PersonaAiEngine
import com.example.data.model.ChatMessage
import com.example.data.model.PersonaCatalog
import com.example.data.storage.ConversationHistoryStore
import com.example.ui.chat.buildRoleplayAnnotatedString
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersonaBehaviorTest {

    private fun assertStrictlyAlternatingAndModelLast(history: List<com.google.firebase.ai.type.Content>) {
        if (history.isEmpty()) return
        assertEquals("History must start with user role", "user", history.first().role)
        assertEquals("History must end with model role before sendMessage", "model", history.last().role)
        for (i in 1 until history.size) {
            assertTrue(
                "History roles must alternate at index $i (was ${history[i - 1].role} then ${history[i].role})",
                history[i - 1].role != history[i].role
            )
        }
    }

    @Test
    fun `all 16 starter drafts satisfy firestore limits and greeting formatting`() {
        val drafts = PersonaCatalog.starterDrafts()
        assertEquals(16, drafts.size)

        drafts.forEach { draft ->
            assertTrue("${draft.name} name length <= 60", draft.name.length in 1..60)
            assertTrue("${draft.name} tagline length <= 100", draft.tagline.length <= 100)
            assertTrue("${draft.name} traits size <= 8", draft.traits.size <= 8)
            draft.traits.forEach { trait ->
                assertTrue("${draft.name} trait '$trait' length <= 32", trait.length in 1..32)
            }
            assertTrue("${draft.name} backstory length <= 2500", draft.backstory.length in 1..2500)
            assertTrue("${draft.name} speakingStyle length <= 600", draft.speakingStyle.length <= 600)
            assertTrue(
                "${draft.name} greeting (${draft.greeting.length}) must be <= 500",
                draft.greeting.length in 1..500
            )
            assertTrue(
                "${draft.name} greeting must end cleanly with quote or punctuation",
                draft.greeting.endsWith("\"") || draft.greeting.endsWith(".") || draft.greeting.endsWith("*")
            )

            val styled = buildRoleplayAnnotatedString(draft.greeting)
            assertFalse(
                "${draft.name} styled greeting should not leak '*'",
                styled.text.contains("*")
            )
        }
    }

    @Test
    fun `buildChatHistory guarantees strict user-model alternation ending on model`() {
        val engine = PersonaAiEngine()

        // 1. Empty history without memory
        assertStrictlyAlternatingAndModelLast(engine.buildChatHistory(emptyList(), ""))

        // 2. Empty history with memory
        val emptyWithMem = engine.buildChatHistory(emptyList(), "- User name: Aria")
        assertTrue(emptyWithMem.isNotEmpty())
        assertStrictlyAlternatingAndModelLast(emptyWithMem)

        // 3. Greeting-only transcript + Forward twice (multiple consecutive model messages)
        val multiModel = listOf(
            ChatMessage(id = "1", role = "model", text = "Welcome."),
            ChatMessage(id = "2", role = "model", text = "He takes a step forward.")
        )
        assertStrictlyAlternatingAndModelLast(engine.buildChatHistory(multiModel, "- Secret: pact"))

        // 4. Long history > 24 messages ending on user message, without memory
        val longMsgs = (0 until 30).map { idx ->
            ChatMessage(
                id = "m_$idx",
                role = if (idx % 3 == 0) "user" else "model",
                text = "Turn $idx content"
            )
        } + ChatMessage(id = "tail_u", role = "user", text = "Wait for me.")
        assertStrictlyAlternatingAndModelLast(engine.buildChatHistory(longMsgs, ""))
        assertStrictlyAlternatingAndModelLast(engine.buildChatHistory(longMsgs, "- Bonded"))
    }

    @Test
    fun `roleplay pattern parser handles brackets actions nested cues and unclosed stream`() {
        val sample = "*He steps closer **[low, velvet]** into the lamplight.* \"You stayed.\""
        val styled = buildRoleplayAnnotatedString(sample)

        assertEquals("He steps closer [low, velvet] into the lamplight. \"You stayed.\"", styled.text)

        val boldSpans = styled.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
        val italicSpans = styled.spanStyles.filter { it.item.fontStyle == FontStyle.Italic }
        assertTrue("Expected bold span for [low, velvet]", boldSpans.any {
            styled.text.substring(it.start, it.end) == "[low, velvet]"
        })
        assertTrue("Expected italic light spans for action text", italicSpans.isNotEmpty())

        // Streaming mid-action at end of message hides raw '*'
        val streamingSample = "\"Stay.\"\n\n*He reaches toward your wrist"
        val streamingStyled = buildRoleplayAnnotatedString(streamingSample)
        assertFalse(streamingStyled.text.contains("*"))

        // Stray '*' in earlier paragraph must not corrupt later dialogue paragraph
        val strayAsterisk = "*unclosed earlier note\n\n\"Normal dialogue line.\""
        val strayStyled = buildRoleplayAnnotatedString(strayAsterisk)
        val normalSpan = strayStyled.spanStyles.firstOrNull {
            strayStyled.text.substring(it.start, it.end).contains("Normal dialogue line.")
        }
        assertEquals(FontStyle.Normal, normalSpan?.item?.fontStyle)
    }

    @Test
    fun `conversation history store isolates archives per character and supports delete`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ConversationHistoryStore(context)
        val userId = "test_user"
        val charA = "char_a"
        val charB = "char_b"

        val msgsA = listOf(
            ChatMessage(id = "1", role = "model", text = "Hello."),
            ChatMessage(id = "2", role = "user", text = "Who are you?")
        )
        val archivedA = store.archiveSession(userId, charA, msgsA, "Met at midnight")
        assertEquals(1, archivedA.size)
        assertEquals(2, archivedA.first().messageCount)
        assertEquals("Met at midnight", archivedA.first().memoryDigest)

        // Duplicate archive back-to-back is ignored
        val dup = store.archiveSession(userId, charA, msgsA, "Met at midnight")
        assertEquals(1, dup.size)

        // Character B stays empty and isolated
        assertTrue(store.getSessions(userId, charB).isEmpty())

        // Deleting archived session removes it cleanly
        val afterDelete = store.deleteSession(userId, charA, archivedA.first().id)
        assertTrue(afterDelete.isEmpty())
    }
}
