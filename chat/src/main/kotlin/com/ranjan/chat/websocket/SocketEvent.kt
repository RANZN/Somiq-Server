package com.ranjan.chat.websocket

import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.chat.domain.model.MessageType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val ChatJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}

@Serializable
sealed class SocketEvent {
    @Serializable
    @SerialName("connected")
    data class Connected(val userId: String) : SocketEvent()

    @Serializable
    @SerialName("new_message")
    data class NewMessage(
        val message: Message,
        val clientMessageId: String? = null
    ) : SocketEvent()

    @Serializable
    @SerialName("message_edited")
    data class MessageEdited(val message: Message) : SocketEvent()

    @Serializable
    @SerialName("message_deleted")
    data class MessageDeleted(
        val conversationId: String,
        val messageId: String
    ) : SocketEvent()

    @Serializable
    @SerialName("message_reaction_updated")
    data class MessageReactionUpdated(
        val conversationId: String,
        val messageId: String,
        val reactions: List<MessageReaction> = emptyList()
    ) : SocketEvent()

    @Serializable
    @SerialName("typing")
    data class Typing(
        val userId: String,
        val conversationId: String,
        val isTyping: Boolean = true
    ) : SocketEvent()

    @Serializable
    @SerialName("read_receipt")
    data class ReadReceipt(
        val userId: String,
        val conversationId: String,
        val messageId: String
    ) : SocketEvent()

    @Serializable
    @SerialName("conversation_created")
    data class ConversationCreated(val conversation: Conversation) : SocketEvent()

    @Serializable
    @SerialName("pong")
    data class Pong(val timestamp: Long) : SocketEvent()

    @Serializable
    @SerialName("error")
    data class Error(
        val code: String,
        val message: String
    ) : SocketEvent()
}

@Serializable
sealed class SocketCommand {
    @Serializable
    @SerialName("send_message")
    data class SendMessage(
        val conversationId: String,
        val content: String = "",
        val messageType: MessageType = MessageType.TEXT,
        val clientMessageId: String? = null,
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
    ) : SocketCommand()

    @Serializable
    @SerialName("edit_message")
    data class EditMessage(
        val conversationId: String,
        val messageId: String,
        val content: String = "",
        val isEncrypted: Boolean = false,
        val encryptionAlgorithm: String? = null,
        val senderDeviceId: String? = null,
        val senderPublicKey: String? = null,
        val ciphertext: String? = null,
        val nonce: String? = null,
        val recipientKeys: List<EncryptedKeyEnvelope> = emptyList()
    ) : SocketCommand()

    @Serializable
    @SerialName("delete_message")
    data class DeleteMessage(
        val conversationId: String,
        val messageId: String
    ) : SocketCommand()

    @Serializable
    @SerialName("toggle_reaction")
    data class ToggleReaction(
        val conversationId: String,
        val messageId: String,
        val emoji: String
    ) : SocketCommand()

    @Serializable
    @SerialName("typing")
    data class Typing(
        val conversationId: String,
        val isTyping: Boolean = true
    ) : SocketCommand()

    @Serializable
    @SerialName("mark_as_read")
    data class MarkAsRead(
        val conversationId: String,
        val messageId: String
    ) : SocketCommand()

    @Serializable
    @SerialName("ping")
    data object Ping : SocketCommand()
}
