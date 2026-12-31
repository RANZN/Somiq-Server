package com.ranjan.chat.domain.service

import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageReaction

interface ChatEventPublisher {
    suspend fun publishConversationCreated(conversation: Conversation)

    suspend fun publishNewMessage(
        message: Message,
        participantIds: List<String>,
        clientMessageId: String? = null
    )

    suspend fun publishMessageEdited(message: Message, participantIds: List<String>)

    suspend fun publishMessageDeleted(
        conversationId: String,
        messageId: String,
        participantIds: List<String>
    )

    suspend fun publishReactionUpdated(
        conversationId: String,
        messageId: String,
        reactions: List<MessageReaction>,
        participantIds: List<String>
    )

    suspend fun publishTyping(
        conversationId: String,
        userId: String,
        isTyping: Boolean,
        participantIds: List<String>
    )

    suspend fun publishReadReceipt(
        conversationId: String,
        userId: String,
        messageId: String,
        participantIds: List<String>
    )
}
