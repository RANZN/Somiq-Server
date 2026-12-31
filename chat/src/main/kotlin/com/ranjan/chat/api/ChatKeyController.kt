package com.ranjan.chat.api

import com.ranjan.chat.domain.model.BatchKeyLookupRequest
import com.ranjan.chat.domain.model.RegisterPublicKeyRequest
import com.ranjan.chat.domain.usecase.GetUserPublicKeysUseCase
import com.ranjan.chat.domain.usecase.RegisterPublicKeyUseCase
import com.ranjan.chat.domain.usecase.RevokePublicKeyUseCase
import com.ranjan.core.exception.ValidationException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

class ChatKeyController(
    private val registerPublicKeyUseCase: RegisterPublicKeyUseCase,
    private val getUserPublicKeysUseCase: GetUserPublicKeysUseCase,
    private val revokePublicKeyUseCase: RevokePublicKeyUseCase
) {
    suspend fun registerKey(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val request = call.receiveValidated<RegisterPublicKeyRequest>()

        registerPublicKeyUseCase.execute(userId, request.deviceId, request.publicKey, request.algorithm)
            .onSuccess { key -> call.respond(HttpStatusCode.OK, key) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to register public key") }
    }

    suspend fun getUserKeys(call: ApplicationCall) {
        call.requireChatUserId()
        val targetUserId = call.parameters["userId"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("User id is required")

        getUserPublicKeysUseCase.execute(listOf(targetUserId))
            .onSuccess { keys -> call.respond(HttpStatusCode.OK, keys) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to fetch public keys") }
    }

    suspend fun getBatchKeys(call: ApplicationCall) {
        call.requireChatUserId()
        val request = call.receiveValidated<BatchKeyLookupRequest>()

        getUserPublicKeysUseCase.execute(request.userIds)
            .onSuccess { keys -> call.respond(HttpStatusCode.OK, keys) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to fetch public keys") }
    }

    suspend fun revokeKey(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val deviceId = call.parameters["deviceId"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("Device id is required")

        revokePublicKeyUseCase.execute(userId, deviceId)
            .onSuccess { call.respond(HttpStatusCode.OK, mapOf("message" to "Key revoked")) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to revoke public key") }
    }
}
