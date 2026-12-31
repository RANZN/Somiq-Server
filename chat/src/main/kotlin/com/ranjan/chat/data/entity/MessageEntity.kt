package com.ranjan.chat.data.entity

import com.ranjan.chat.domain.model.MessageType
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

object MessageTable : Table("messages") {
    val id = varchar("id", 255)
    val conversationId = varchar("conversation_id", 255) references ConversationTable.id
    val senderId = varchar("sender_id", 255)
    val content = text("content")
    val type = enumeration("type", MessageType::class)
    val createdAt = timestamp("created_at")
    val replyToMessageId = varchar("reply_to_message_id", 255).nullable()
    val editedAt = timestamp("edited_at").nullable()
    val isDeleted = bool("is_deleted").default(false)
    val mediaUrl = text("media_url").nullable()
    val thumbnailUrl = text("thumbnail_url").nullable()
    val mimeType = varchar("mime_type", 128).nullable()
    val fileSizeBytes = long("file_size_bytes").nullable()
    val durationMs = long("duration_ms").nullable()
    val isEncrypted = bool("is_encrypted").default(false)
    val encryptionAlgorithm = varchar("encryption_algorithm", 64).nullable()
    val senderDeviceId = varchar("sender_device_id", 255).nullable()
    val senderPublicKey = text("sender_public_key").nullable()
    val ciphertext = text("ciphertext").nullable()
    val nonce = varchar("nonce", 128).nullable()
    val mediaNonce = varchar("media_nonce", 128).nullable()
    val mediaSha256 = varchar("media_sha256", 128).nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, conversationId, createdAt)
    }
}

val ChatTables = listOf(
    ConversationTable,
    ParticipantTable,
    MessageTable,
    MessageReactionTable,
    UserKeyTable,
    MessageRecipientKeyTable
)
