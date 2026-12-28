package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.ValidationException
import kotlinx.coroutines.CancellationException

internal suspend fun ConversationRepository.requireParticipantConversation(
    conversationId: String,
    userId: String
): Conversation {
    if (conversationId.isBlank()) {
        throw ValidationException("Conversation id is required")
    }
    val conversation = getConversation(conversationId, userId).getOrThrow()
        ?: throw ResourceNotFoundException("Conversation not found")
    if (userId !in conversation.participantIds) {
        throw ForbiddenException("You are not a participant in this conversation")
    }
    return conversation
}

internal inline fun <T> runUseCase(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
