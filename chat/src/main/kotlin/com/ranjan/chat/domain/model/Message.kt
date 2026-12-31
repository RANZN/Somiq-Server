package com.ranjan.chat.domain.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Serializable
enum class MessageType {
    TEXT,
    IMAGE,
    FILE,
    AUDIO,
    VIDEO
}

@Serializable
data class MessageReaction(
    val emoji: String,
    val userIds: List<String>
)

@Serializable
data class ReplyPreview(
    val messageId: String,
    val senderId: String,
    val senderName: String? = null,
    val content: String,
    val type: MessageType = MessageType.TEXT,
    val mediaUrl: String? = null,
    val thumbnailUrl: String? = null,
    val isEncrypted: Boolean = false,
    val encryptionAlgorithm: String? = null,
    val senderDeviceId: String? = null,
    val senderPublicKey: String? = null,
    val ciphertext: String? = null,
    val nonce: String? = null,
    val recipientKeys: List<EncryptedKeyEnvelope> = emptyList()
)

@Serializable
data class Message(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val content: String,
    val type: MessageType,
    val createdAt: Instant,
    val replyToMessageId: String? = null,
    val replyTo: ReplyPreview? = null,
    val reactions: List<MessageReaction> = emptyList(),
    val editedAt: Instant? = null,
    val isDeleted: Boolean = false,
    val mediaUrl: String? = null,
    val thumbnailUrl: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long? = null,
    val durationMs: Long? = null,
    val isEncrypted: Boolean = false,
    val encryptionAlgorithm: String? = null,
    val senderDeviceId: String? = null,
    val senderPublicKey: String? = null,
    val ciphertext: String? = null,
    val nonce: String? = null,
    val recipientKeys: List<EncryptedKeyEnvelope> = emptyList(),
    val mediaNonce: String? = null,
    val mediaSha256: String? = null
)
