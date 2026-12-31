package com.ranjan.chat.data.datasource

import com.ranjan.chat.data.entity.UserKeyTable
import com.ranjan.chat.domain.model.DevicePublicKey
import com.ranjan.core.db.dbQuery
import com.ranjan.core.util.TimeProvider
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

class ChatKeyDataSource(
    private val database: Database,
    private val timeProvider: TimeProvider
) {
    suspend fun upsertPublicKey(
        userId: String,
        deviceId: String,
        publicKey: String,
        algorithm: String
    ): DevicePublicKey = database.dbQuery {
        val now = timeProvider.now()
        val existing = UserKeyTable.selectAll()
            .where { (UserKeyTable.userId eq userId) and (UserKeyTable.deviceId eq deviceId) }
            .singleOrNull()

        if (existing == null) {
            UserKeyTable.insert {
                it[this.userId] = userId
                it[this.deviceId] = deviceId
                it[this.publicKey] = publicKey
                it[this.algorithm] = algorithm
                it[this.keyVersion] = 1
                it[this.createdAt] = now
                it[this.updatedAt] = now
                it[this.isRevoked] = false
            }
            DevicePublicKey(
                userId = userId,
                deviceId = deviceId,
                publicKey = publicKey,
                algorithm = algorithm,
                keyVersion = 1,
                updatedAt = now
            )
        } else {
            val nextVersion = existing[UserKeyTable.keyVersion] + 1
            UserKeyTable.update({
                (UserKeyTable.userId eq userId) and (UserKeyTable.deviceId eq deviceId)
            }) {
                it[this.publicKey] = publicKey
                it[this.algorithm] = algorithm
                it[this.keyVersion] = nextVersion
                it[this.updatedAt] = now
                it[this.isRevoked] = false
            }
            DevicePublicKey(
                userId = userId,
                deviceId = deviceId,
                publicKey = publicKey,
                algorithm = algorithm,
                keyVersion = nextVersion,
                updatedAt = now
            )
        }
    }

    suspend fun getKeysForUsers(userIds: List<String>): List<DevicePublicKey> = database.dbQuery {
        val distinctIds = userIds.distinct()
        if (distinctIds.isEmpty()) return@dbQuery emptyList()

        UserKeyTable.selectAll()
            .where {
                (UserKeyTable.userId inList distinctIds) and
                    (UserKeyTable.isRevoked eq false)
            }
            .map(::toDevicePublicKey)
    }

    suspend fun revokeKey(userId: String, deviceId: String) = database.dbQuery {
        val now = timeProvider.now()
        UserKeyTable.update({
            (UserKeyTable.userId eq userId) and (UserKeyTable.deviceId eq deviceId)
        }) {
            it[this.isRevoked] = true
            it[this.updatedAt] = now
        }
        Unit
    }

    private fun toDevicePublicKey(row: ResultRow) = DevicePublicKey(
        userId = row[UserKeyTable.userId],
        deviceId = row[UserKeyTable.deviceId],
        publicKey = row[UserKeyTable.publicKey],
        algorithm = row[UserKeyTable.algorithm],
        keyVersion = row[UserKeyTable.keyVersion],
        updatedAt = row[UserKeyTable.updatedAt]
    )
}
