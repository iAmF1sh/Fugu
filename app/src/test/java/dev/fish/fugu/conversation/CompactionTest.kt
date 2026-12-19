package dev.fish.fugu.conversation

import dev.fish.fugu.data.db.MessageEntity
import dev.fish.fugu.data.db.MessageRole
import dev.fish.fugu.data.db.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactionTest {
    private var clock = 0L

    private fun row(role: MessageRole, content: String = "") = MessageEntity(
        id = "m${++clock}", chatId = "c", role = role, content = content, reasoning = null,
        status = MessageStatus.COMPLETE, errorText = null, createdAt = clock, modelId = null,
        toolCallsJson = null, toolCallId = null,
    )

    @Test
    fun `history without a compaction passes through untouched`() {
        val history = listOf(row(MessageRole.USER, "one"), row(MessageRole.ASSISTANT, "two"))
        assertEquals(history, Compaction.effective(history))
    }

    @Test
    fun `only the newest compaction counts and everything before it is dropped`() {
        val history = listOf(
            row(MessageRole.USER, "old question"),
            row(MessageRole.COMPACTION, "first summary"),
            row(MessageRole.USER, "middle question"),
            row(MessageRole.COMPACTION, "second summary"),
            row(MessageRole.USER, "new question"),
            row(MessageRole.ASSISTANT, "new answer"),
        )

        val effective = Compaction.effective(history)

        assertEquals(3, effective.size)
        assertEquals(MessageRole.USER, effective[0].role)
        assertTrue(effective[0].content.contains("second summary"))
        assertTrue(effective[0].content.contains("compacted"))
        assertTrue(effective[0].content.contains("read_chat"))
        assertEquals(listOf("new question", "new answer"), effective.drop(1).map { it.content })
    }

    @Test
    fun `the wrapped summary carries the instruction to page back`() {
        val text = Compaction.effective(listOf(row(MessageRole.COMPACTION, "done so far"))).single().content
        assertTrue(text.startsWith("The conversation so far was compacted"))
        assertTrue(text.endsWith("page back with offset."))
    }
}
