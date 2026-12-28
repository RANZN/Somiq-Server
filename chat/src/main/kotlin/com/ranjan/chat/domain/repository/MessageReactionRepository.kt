package com.ranjan.chat.domain.repository

import com.ranjan.chat.domain.model.MessageReaction

interface MessageReactionRepository {
    suspend fun toggleReaction(
        conversationId: String,
        messageId: String,
        userId: String,
        emoji: String
    ): Result<List<MessageReaction>>
}
