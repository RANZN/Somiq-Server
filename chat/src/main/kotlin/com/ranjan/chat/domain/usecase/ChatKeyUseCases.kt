package com.ranjan.chat.domain.usecase

import com.ranjan.chat.domain.model.ChatEncryptionDefaults
import com.ranjan.chat.domain.model.DevicePublicKey
import com.ranjan.chat.domain.repository.ChatKeyRepository
import com.ranjan.core.exception.ValidationException

class RegisterPublicKeyUseCase(
    private val chatKeyRepository: ChatKeyRepository
) {
    suspend fun execute(
        userId: String,
        deviceId: String,
        publicKey: String,
        algorithm: String = ChatEncryptionDefaults.ALGORITHM_X25519_AES_GCM
    ): Result<DevicePublicKey> = runUseCase {
        val cleanDeviceId = deviceId.trim()
        val cleanKey = publicKey.trim()
        val cleanAlgorithm = algorithm.trim().ifEmpty { ChatEncryptionDefaults.ALGORITHM_X25519_AES_GCM }

        if (cleanDeviceId.isEmpty()) {
            throw ValidationException("Device id is required")
        }
        if (cleanKey.isEmpty()) {
            throw ValidationException("Public key is required")
        }

        chatKeyRepository.upsertPublicKey(userId, cleanDeviceId, cleanKey, cleanAlgorithm).getOrThrow()
    }
}

class GetUserPublicKeysUseCase(
    private val chatKeyRepository: ChatKeyRepository
) {
    suspend fun execute(userIds: List<String>): Result<List<DevicePublicKey>> = runUseCase {
        val cleanIds = userIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) {
            throw ValidationException("At least one user id is required")
        }
        chatKeyRepository.getKeysForUsers(cleanIds).getOrThrow()
    }
}

class RevokePublicKeyUseCase(
    private val chatKeyRepository: ChatKeyRepository
) {
    suspend fun execute(userId: String, deviceId: String): Result<Unit> = runUseCase {
        val cleanDeviceId = deviceId.trim()
        if (cleanDeviceId.isEmpty()) {
            throw ValidationException("Device id is required")
        }
        chatKeyRepository.revokeKey(userId, cleanDeviceId).getOrThrow()
    }
}
