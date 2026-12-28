package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.repository.MessageRepository

class GetMessagesUseCase(
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository
) {
    suspend fun execute(
        conversationId: String,
        requesterId: String,
        limit: Int = 20,
        beforeCursor: String? = null
    ): Result<ChatPage<Message>> = runUseCase {
        conversationRepository.requireParticipantConversation(conversationId, requesterId)
        val clampedLimit = limit.coerceIn(1, 100)
        messageRepository.getMessages(conversationId, clampedLimit, beforeCursor).getOrThrow()
    }
}
