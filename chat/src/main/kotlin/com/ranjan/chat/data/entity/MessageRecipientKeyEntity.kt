package com.ranjan.chat.data.entity

import org.jetbrains.exposed.sql.Table

object MessageRecipientKeyTable : Table("message_recipient_keys") {
    val messageId = varchar("message_id", 255) references MessageTable.id
    val recipientUserId = varchar("recipient_user_id", 255)
    val recipientDeviceId = varchar("recipient_device_id", 255)
    val wrappedKey = text("wrapped_key")
    val ephemeralPublicKey = text("ephemeral_public_key").nullable()
    val keyNonce = varchar("key_nonce", 128).nullable()

    override val primaryKey = PrimaryKey(messageId, recipientUserId, recipientDeviceId)
}
