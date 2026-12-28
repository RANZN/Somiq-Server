package com.ranjan.chat.data.repository

import com.ranjan.chat.data.datasource.ChatKeyDataSource
import com.ranjan.chat.domain.model.DevicePublicKey
import com.ranjan.chat.domain.repository.ChatKeyRepository

class ChatKeyRepositoryImpl(
    private val chatKeyDataSource: ChatKeyDataSource
) : ChatKeyRepository {

    override suspend fun upsertPublicKey(
        userId: String,
        deviceId: String,
        publicKey: String,
        algorithm: String
    ): Result<DevicePublicKey> = runSafely {
        chatKeyDataSource.upsertPublicKey(userId, deviceId, publicKey, algorithm)
    }

    override suspend fun getKeysForUsers(userIds: List<String>): Result<List<DevicePublicKey>> = runSafely {
        chatKeyDataSource.getKeysForUsers(userIds)
    }

    override suspend fun revokeKey(userId: String, deviceId: String): Result<Unit> = runSafely {
        chatKeyDataSource.revokeKey(userId, deviceId)
    }
}
