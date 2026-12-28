package com.ranjan.chat.domain.repository

import com.ranjan.chat.domain.model.DevicePublicKey

interface ChatKeyRepository {
    suspend fun upsertPublicKey(
        userId: String,
        deviceId: String,
        publicKey: String,
        algorithm: String
    ): Result<DevicePublicKey>

    suspend fun getKeysForUsers(userIds: List<String>): Result<List<DevicePublicKey>>

    suspend fun revokeKey(userId: String, deviceId: String): Result<Unit>
}
