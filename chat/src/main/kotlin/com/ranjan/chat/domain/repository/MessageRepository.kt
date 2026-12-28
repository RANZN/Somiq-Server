package com.ranjan.chat.domain.repository

import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageType

data class SaveMessageParams(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val content: String,
    val type: MessageType,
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

data class EditMessageParams(
    val conversationId: String,
    val messageId: String,
    val userId: String,
    val content: String,
    val isEncrypted: Boolean = false,
    val encryptionAlgorithm: String? = null,
    val senderDeviceId: String? = null,
    val senderPublicKey: String? = null,
    val ciphertext: String? = null,
    val nonce: String? = null,
    val recipientKeys: List<EncryptedKeyEnvelope> = emptyList()
)

interface MessageRepository {
    suspend fun saveMessage(params: SaveMessageParams): Result<Message>

    suspend fun getMessages(
        conversationId: String,
        limit: Int,
        beforeCursor: String?
    ): Result<ChatPage<Message>>

    suspend fun editMessage(params: EditMessageParams): Result<Message>

    suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        userId: String
    ): Result<Unit>

    suspend fun markAsRead(conversationId: String, userId: String, messageId: String): Result<Unit>
}
