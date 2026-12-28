package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.repository.MessageReactionRepository
import com.ranjan.chat.domain.service.ChatEventPublisher
import com.ranjan.core.exception.ValidationException

class ToggleReactionUseCase(
    private val conversationRepository: ConversationRepository,
    private val reactionRepository: MessageReactionRepository,
    private val eventPublisher: ChatEventPublisher
) {
    suspend fun execute(
        conversationId: String,
        messageId: String,
        userId: String,
        emoji: String
    ): Result<List<MessageReaction>> = runUseCase {
        if (messageId.isBlank()) {
            throw ValidationException("Message id is required")
        }
        val trimmedEmoji = emoji.trim()
        if (trimmedEmoji.isEmpty()) {
            throw ValidationException("Emoji cannot be blank")
        }
        if (trimmedEmoji.length > 32) {
            throw ValidationException("Emoji must be at most 32 characters")
        }

        val conversation = conversationRepository.requireParticipantConversation(conversationId, userId)
        val reactions = reactionRepository
            .toggleReaction(conversationId, messageId, userId, trimmedEmoji)
            .getOrThrow()
        eventPublisher.publishReactionUpdated(conversationId, messageId, reactions, conversation.participantIds)
        reactions
    }
}
