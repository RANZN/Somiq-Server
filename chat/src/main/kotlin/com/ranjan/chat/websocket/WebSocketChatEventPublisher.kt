package com.ranjan.chat.websocket

import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.chat.domain.service.ChatEventPublisher

class WebSocketChatEventPublisher(
    private val sessionRegistry: ChatSessionRegistry
) : ChatEventPublisher {

    override suspend fun publishConversationCreated(conversation: Conversation) {
        sessionRegistry.broadcastToUsers(
            userIds = conversation.participantIds,
            event = SocketEvent.ConversationCreated(conversation)
        )
    }

    override suspend fun publishNewMessage(
        message: Message,
        participantIds: List<String>,
        clientMessageId: String?
    ) {
        sessionRegistry.broadcastToUsers(
            userIds = participantIds,
            event = SocketEvent.NewMessage(message, clientMessageId)
        )
    }

    override suspend fun publishMessageEdited(message: Message, participantIds: List<String>) {
        sessionRegistry.broadcastToUsers(
            userIds = participantIds,
            event = SocketEvent.MessageEdited(message)
        )
    }

    override suspend fun publishMessageDeleted(
        conversationId: String,
        messageId: String,
        participantIds: List<String>
    ) {
        sessionRegistry.broadcastToUsers(
            userIds = participantIds,
            event = SocketEvent.MessageDeleted(conversationId, messageId)
        )
    }

    override suspend fun publishReactionUpdated(
        conversationId: String,
        messageId: String,
        reactions: List<MessageReaction>,
        participantIds: List<String>
    ) {
        sessionRegistry.broadcastToUsers(
            userIds = participantIds,
            event = SocketEvent.MessageReactionUpdated(conversationId, messageId, reactions)
        )
    }

    override suspend fun publishTyping(
        conversationId: String,
        userId: String,
        isTyping: Boolean,
        participantIds: List<String>
    ) {
        sessionRegistry.broadcastToUsers(
            userIds = participantIds,
            event = SocketEvent.Typing(userId, conversationId, isTyping),
            excludeUserId = userId
        )
    }

    override suspend fun publishReadReceipt(
        conversationId: String,
        userId: String,
        messageId: String,
        participantIds: List<String>
    ) {
        sessionRegistry.broadcastToUsers(
            userIds = participantIds,
            event = SocketEvent.ReadReceipt(userId, conversationId, messageId),
            excludeUserId = userId
        )
    }
}
