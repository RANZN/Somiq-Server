package com.ranjan.chat.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class CreateConversationRequest(
    val type: ConversationType = ConversationType.DIRECT,
    val title: String? = null,
    val participantIds: List<String>
)

@Serializable
data class SendMessageRequest(
    val content: String = "",
    val type: MessageType = MessageType.TEXT,
    val replyToMessageId: String? = null,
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

@Serializable
data class EditMessageRequest(
    val content: String = "",
    val isEncrypted: Boolean = false,
    val encryptionAlgorithm: String? = null,
    val senderDeviceId: String? = null,
    val senderPublicKey: String? = null,
    val ciphertext: String? = null,
    val nonce: String? = null,
    val recipientKeys: List<EncryptedKeyEnvelope> = emptyList()
)

@Serializable
data class ReactMessageRequest(
    val emoji: String
)

@Serializable
data class MarkAsReadRequest(
    val messageId: String
)

@Serializable
data class ChatPage<T>(
    val data: List<T>,
    val nextCursor: String?
)
