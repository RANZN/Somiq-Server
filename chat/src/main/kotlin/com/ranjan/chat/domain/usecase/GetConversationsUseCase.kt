package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.repository.ConversationRepository

class GetConversationsUseCase(
    private val conversationRepository: ConversationRepository
) {
    suspend fun execute(
        userId: String,
        limit: Int = 20,
        beforeCursor: String? = null
    ): Result<ChatPage<Conversation>> {
        val clampedLimit = limit.coerceIn(1, 100)
        return conversationRepository.getConversationsForUser(userId, clampedLimit, beforeCursor)
    }
}
