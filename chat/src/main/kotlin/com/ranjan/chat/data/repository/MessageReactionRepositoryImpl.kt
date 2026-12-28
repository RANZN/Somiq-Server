package com.ranjan.chat.data.repository

import com.ranjan.chat.data.datasource.MessageReactionDataSource
import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.chat.domain.repository.MessageReactionRepository

class MessageReactionRepositoryImpl(
    private val reactionDataSource: MessageReactionDataSource
) : MessageReactionRepository {

    override suspend fun toggleReaction(
        conversationId: String,
        messageId: String,
        userId: String,
        emoji: String
    ): Result<List<MessageReaction>> = runSafely {
        reactionDataSource.toggleReaction(conversationId, messageId, userId, emoji)
    }
}
