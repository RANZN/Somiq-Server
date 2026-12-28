package com.ranjan.chat.api

import com.ranjan.chat.domain.model.CreateConversationRequest
import com.ranjan.chat.domain.model.MarkAsReadRequest
import com.ranjan.chat.domain.usecase.CreateConversationUseCase
import com.ranjan.chat.domain.usecase.GetConversationUseCase
import com.ranjan.chat.domain.usecase.GetConversationsUseCase
import com.ranjan.chat.domain.usecase.MarkAsReadUseCase
import com.ranjan.core.exception.ValidationException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

class ConversationController(
    private val createConversationUseCase: CreateConversationUseCase,
    private val getConversationsUseCase: GetConversationsUseCase,
    private val getConversationUseCase: GetConversationUseCase,
    private val markAsReadUseCase: MarkAsReadUseCase
) {
    suspend fun getConversations(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 20).coerceIn(1, 100)
        val after = call.request.queryParameters["after"]?.takeIf { it.isNotBlank() }

        getConversationsUseCase.execute(userId, limit, after)
            .onSuccess { page -> call.respond(HttpStatusCode.OK, page) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to load conversations") }
    }

    suspend fun getConversation(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.parameters["id"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("Conversation id is required")

        getConversationUseCase.execute(conversationId, userId)
            .onSuccess { conversation -> call.respond(HttpStatusCode.OK, conversation) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to load conversation") }
    }

    suspend fun createConversation(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val request = call.receiveValidated<CreateConversationRequest>()

        createConversationUseCase.execute(
            creatorId = userId,
            type = request.type,
            title = request.title,
            participantIds = request.participantIds
        )
            .onSuccess { conversation -> call.respond(HttpStatusCode.Created, conversation) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to create conversation") }
    }

    suspend fun markAsRead(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.parameters["id"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("Conversation id is required")
        val request = call.receiveValidated<MarkAsReadRequest>()

        markAsReadUseCase.execute(conversationId, userId, request.messageId)
            .onSuccess { call.respond(HttpStatusCode.OK, mapOf("message" to "Marked as read")) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to mark conversation as read") }
    }
}
