package com.ranjan.chat.domain.repository

import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.ConversationType

interface ConversationRepository {
    suspend fun createConversation(
        id: String,
        type: ConversationType,
        title: String?,
        participantIds: List<String>
    ): Result<Conversation>

    suspend fun getConversation(conversationId: String, viewerId: String? = null): Result<Conversation?>

    suspend fun getConversationsForUser(
        userId: String,
        limit: Int = 20,
        beforeCursor: String? = null
    ): Result<ChatPage<Conversation>>

    suspend fun getParticipantIds(conversationId: String): Result<List<String>>
}
