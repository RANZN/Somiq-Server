package com.ranjan.chat.api

import com.ranjan.chat.domain.model.EditMessageRequest
import com.ranjan.chat.domain.model.ReactMessageRequest
import com.ranjan.chat.domain.model.SendMessageRequest
import com.ranjan.chat.domain.usecase.DeleteMessageUseCase
import com.ranjan.chat.domain.usecase.EditMessageUseCase
import com.ranjan.chat.domain.usecase.GetMessagesUseCase
import com.ranjan.chat.domain.usecase.SendMessageUseCase
import com.ranjan.chat.domain.usecase.ToggleReactionUseCase
import com.ranjan.core.exception.ValidationException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

class MessageController(
    private val getMessagesUseCase: GetMessagesUseCase,
    private val sendMessageUseCase: SendMessageUseCase,
    private val editMessageUseCase: EditMessageUseCase,
    private val deleteMessageUseCase: DeleteMessageUseCase,
    private val toggleReactionUseCase: ToggleReactionUseCase
) {
    suspend fun getMessages(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.requireParam("conversationId", "Conversation id is required")
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 20).coerceIn(1, 100)
        val after = call.request.queryParameters["after"]?.takeIf { it.isNotBlank() }

        getMessagesUseCase.execute(conversationId, userId, limit, after)
            .onSuccess { page -> call.respond(HttpStatusCode.OK, page) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to load messages") }
    }

    suspend fun sendMessage(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.requireParam("conversationId", "Conversation id is required")
        val request = call.receiveValidated<SendMessageRequest>()

        sendMessageUseCase.execute(
            conversationId = conversationId,
            senderId = userId,
            content = request.content,
            type = request.type,
            replyToMessageId = request.replyToMessageId,
            mediaUrl = request.mediaUrl,
            thumbnailUrl = request.thumbnailUrl,
            mimeType = request.mimeType,
            fileSizeBytes = request.fileSizeBytes,
            durationMs = request.durationMs,
            isEncrypted = request.isEncrypted,
            encryptionAlgorithm = request.encryptionAlgorithm,
            senderDeviceId = request.senderDeviceId,
            senderPublicKey = request.senderPublicKey,
            ciphertext = request.ciphertext,
            nonce = request.nonce,
            recipientKeys = request.recipientKeys,
            mediaNonce = request.mediaNonce,
            mediaSha256 = request.mediaSha256
        )
            .onSuccess { message -> call.respond(HttpStatusCode.Created, message) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to send message") }
    }

    suspend fun editMessage(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.requireParam("conversationId", "Conversation id is required")
        val messageId = call.requireParam("messageId", "Message id is required")
        val request = call.receiveValidated<EditMessageRequest>()

        editMessageUseCase.execute(
            conversationId = conversationId,
            messageId = messageId,
            userId = userId,
            content = request.content,
            isEncrypted = request.isEncrypted,
            encryptionAlgorithm = request.encryptionAlgorithm,
            senderDeviceId = request.senderDeviceId,
            senderPublicKey = request.senderPublicKey,
            ciphertext = request.ciphertext,
            nonce = request.nonce,
            recipientKeys = request.recipientKeys
        )
            .onSuccess { updated -> call.respond(HttpStatusCode.OK, updated) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to edit message") }
    }

    suspend fun deleteMessage(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.requireParam("conversationId", "Conversation id is required")
        val messageId = call.requireParam("messageId", "Message id is required")

        deleteMessageUseCase.execute(conversationId, messageId, userId)
            .onSuccess { call.respond(HttpStatusCode.OK, mapOf("message" to "Deleted")) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to delete message") }
    }

    suspend fun toggleReaction(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.requireParam("conversationId", "Conversation id is required")
        val messageId = call.requireParam("messageId", "Message id is required")
        val request = call.receiveValidated<ReactMessageRequest>()

        toggleReactionUseCase.execute(conversationId, messageId, userId, request.emoji)
            .onSuccess { reactions -> call.respond(HttpStatusCode.OK, reactions) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to update reaction") }
    }

    private fun ApplicationCall.requireParam(name: String, errorMessage: String): String {
        return parameters[name]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException(errorMessage)
    }
}
