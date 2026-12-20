package dev.fish.fugu.conversation

import dev.fish.fugu.data.attachments.AttachmentStore
import dev.fish.fugu.data.chat.ChatRepository

class ChatSpace(
    val chats: ChatRepository,
    val runner: ConversationRunner,
    val attachments: AttachmentStore,
)
