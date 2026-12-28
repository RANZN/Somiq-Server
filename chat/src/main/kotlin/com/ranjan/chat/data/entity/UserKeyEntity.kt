package com.ranjan.chat.data.entity

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

object UserKeyTable : Table("chat_user_keys") {
    val userId = varchar("user_id", 255)
    val deviceId = varchar("device_id", 255)
    val publicKey = text("public_key")
    val algorithm = varchar("algorithm", 64).default("X25519-AES-256-GCM")
    val keyVersion = integer("key_version").default(1)
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    val isRevoked = bool("is_revoked").default(false)

    override val primaryKey = PrimaryKey(userId, deviceId)
}
