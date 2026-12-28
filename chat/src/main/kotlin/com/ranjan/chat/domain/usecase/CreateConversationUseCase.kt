package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.ConversationType
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.service.ChatEventPublisher
import com.ranjan.core.exception.ValidationException
import java.util.UUID

class CreateConversationUseCase(
    private val conversationRepository: ConversationRepository,
    private val eventPublisher: ChatEventPublisher
) {
    suspend fun execute(
        creatorId: String,
        type: ConversationType,
        title: String?,
        participantIds: List<String>
    ): Result<Conversation> = runUseCase {
        val participants = (participantIds.map { it.trim() }.filter { it.isNotEmpty() } + creatorId).distinct()

        when (type) {
            ConversationType.DIRECT -> {
                if (participants.size != 2) {
                    throw ValidationException("Direct conversation requires exactly 2 distinct participants")
                }
            }
            ConversationType.GROUP -> {
                if (participants.size < 2) {
                    throw ValidationException("Group conversation requires at least 2 participants")
                }
            }
        }

        val normalizedTitle = if (type == ConversationType.GROUP) {
            title?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val conversationId = UUID.randomUUID().toString()
        val conversation = conversationRepository
            .createConversation(conversationId, type, normalizedTitle, participants)
            .getOrThrow()
        eventPublisher.publishConversationCreated(conversation)
        conversation
    }
}
