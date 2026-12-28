package com.ranjan.chat.data.repository

import com.ranjan.chat.data.datasource.ConversationDataSource
import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.ConversationType
import com.ranjan.chat.domain.repository.ConversationRepository

class ConversationRepositoryImpl(
    private val conversationDataSource: ConversationDataSource
) : ConversationRepository {

    override suspend fun createConversation(
        id: String,
        type: ConversationType,
        title: String?,
        participantIds: List<String>
    ): Result<Conversation> = runSafely {
        conversationDataSource.createConversation(id, type, title, participantIds)
    }

    override suspend fun getConversation(conversationId: String, viewerId: String?): Result<Conversation?> = runSafely {
        conversationDataSource.getConversation(conversationId, viewerId)
    }

    override suspend fun getConversationsForUser(
        userId: String,
        limit: Int,
        beforeCursor: String?
    ): Result<ChatPage<Conversation>> = runSafely {
        conversationDataSource.getConversationsForUser(userId, limit, beforeCursor)
    }

    override suspend fun getParticipantIds(conversationId: String): Result<List<String>> = runSafely {
        conversationDataSource.getParticipantIds(conversationId)
    }
}
