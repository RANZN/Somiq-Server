package com.ranjan.chat.data.datasource

import com.ranjan.chat.data.entity.MessageReactionTable
import com.ranjan.chat.data.entity.MessageRecipientKeyTable
import com.ranjan.chat.data.entity.MessageTable
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.chat.domain.model.MessageType
import com.ranjan.chat.domain.model.ReplyPreview
import com.ranjan.chat.domain.repository.ChatUserLookup
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.selectAll

internal class MessageHydrator(
    private val userLookup: ChatUserLookup? = null
) {
    data class RawMessage(
        val id: String,
        val conversationId: String,
        val senderId: String,
        val content: String,
        val type: MessageType,
        val createdAt: Instant,
        val replyToMessageId: String?,
        val editedAt: Instant?,
        val isDeleted: Boolean,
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
        val mediaNonce: String? = null,
        val mediaSha256: String? = null
    )

    data class HydrationData(
        val rawMessages: List<RawMessage>,
        val reactionsByMessageId: Map<String, List<MessageReaction>>,
        val recipientKeysByMessageId: Map<String, List<EncryptedKeyEnvelope>>,
        val replyTargetsById: Map<String, RawMessage>
    )

    fun toRawMessage(row: ResultRow) = RawMessage(
        id = row[MessageTable.id],
        conversationId = row[MessageTable.conversationId],
        senderId = row[MessageTable.senderId],
        content = row[MessageTable.content],
        type = row[MessageTable.type],
        createdAt = row[MessageTable.createdAt],
        replyToMessageId = row[MessageTable.replyToMessageId],
        editedAt = row[MessageTable.editedAt],
        isDeleted = row[MessageTable.isDeleted],
        mediaUrl = row[MessageTable.mediaUrl],
        thumbnailUrl = row[MessageTable.thumbnailUrl],
        mimeType = row[MessageTable.mimeType],
        fileSizeBytes = row[MessageTable.fileSizeBytes],
        durationMs = row[MessageTable.durationMs],
        isEncrypted = row[MessageTable.isEncrypted],
        encryptionAlgorithm = row[MessageTable.encryptionAlgorithm],
        senderDeviceId = row[MessageTable.senderDeviceId],
        senderPublicKey = row[MessageTable.senderPublicKey],
        ciphertext = row[MessageTable.ciphertext],
        nonce = row[MessageTable.nonce],
        mediaNonce = row[MessageTable.mediaNonce],
        mediaSha256 = row[MessageTable.mediaSha256]
    )

    fun collectHydrationData(rawMessages: List<RawMessage>): HydrationData {
        if (rawMessages.isEmpty()) {
            return HydrationData(emptyList(), emptyMap(), emptyMap(), emptyMap())
        }

        val activeMessageIds = rawMessages.filterNot { it.isDeleted }.map { it.id }
        val reactionsByMessageId = fetchGroupedReactions(activeMessageIds)

        val replyTargetIds = rawMessages.mapNotNull { it.replyToMessageId }.distinct()
        val replyTargetsById = if (replyTargetIds.isNotEmpty()) {
            MessageTable.selectAll()
                .where { MessageTable.id inList replyTargetIds }
                .associate { row ->
                    val raw = toRawMessage(row)
                    raw.id to raw
                }
        } else {
            emptyMap()
        }

        val encryptedMessageIds = (
            rawMessages.filter { !it.isDeleted && it.isEncrypted }.map { it.id } +
                replyTargetsById.values.filter { !it.isDeleted && it.isEncrypted }.map { it.id }
            ).distinct()
        val recipientKeysByMessageId = fetchRecipientKeys(encryptedMessageIds)

        return HydrationData(
            rawMessages = rawMessages,
            reactionsByMessageId = reactionsByMessageId,
            recipientKeysByMessageId = recipientKeysByMessageId,
            replyTargetsById = replyTargetsById
        )
    }

    fun fetchGroupedReactions(messageIds: List<String>): Map<String, List<MessageReaction>> {
        if (messageIds.isEmpty()) return emptyMap()
        val rows = MessageReactionTable.selectAll()
            .where { MessageReactionTable.messageId inList messageIds }
            .orderBy(MessageReactionTable.createdAt to SortOrder.ASC, MessageReactionTable.emoji to SortOrder.ASC)
            .toList()

        val grouped = LinkedHashMap<String, LinkedHashMap<String, MutableList<String>>>()
        for (row in rows) {
            val msgId = row[MessageReactionTable.messageId]
            val emoji = row[MessageReactionTable.emoji]
            val userId = row[MessageReactionTable.userId]
            val byEmoji = grouped.getOrPut(msgId) { LinkedHashMap() }
            byEmoji.getOrPut(emoji) { mutableListOf() }.add(userId)
        }

        return grouped.mapValues { (_, byEmoji) ->
            byEmoji.map { (emoji, userIds) ->
                MessageReaction(emoji = emoji, userIds = userIds)
            }
        }
    }

    private fun fetchRecipientKeys(messageIds: List<String>): Map<String, List<EncryptedKeyEnvelope>> {
        if (messageIds.isEmpty()) return emptyMap()
        return MessageRecipientKeyTable.selectAll()
            .where { MessageRecipientKeyTable.messageId inList messageIds }
            .groupBy(
                keySelector = { it[MessageRecipientKeyTable.messageId] },
                valueTransform = { row ->
                    EncryptedKeyEnvelope(
                        recipientUserId = row[MessageRecipientKeyTable.recipientUserId],
                        recipientDeviceId = row[MessageRecipientKeyTable.recipientDeviceId],
                        wrappedKey = row[MessageRecipientKeyTable.wrappedKey],
                        ephemeralPublicKey = row[MessageRecipientKeyTable.ephemeralPublicKey],
                        keyNonce = row[MessageRecipientKeyTable.keyNonce]
                    )
                }
            )
    }

    suspend fun buildMessages(data: HydrationData): List<Message> {
        if (data.rawMessages.isEmpty()) return emptyList()

        val replySenderIds = data.replyTargetsById.values.map { it.senderId }.toSet()
        val senderNames = if (replySenderIds.isNotEmpty() && userLookup != null) {
            userLookup.findNamesByIds(replySenderIds)
        } else {
            emptyMap()
        }

        return data.rawMessages.map { raw ->
            val replyTo = raw.replyToMessageId?.let { targetId ->
                data.replyTargetsById[targetId]?.let { target ->
                    ReplyPreview(
                        messageId = target.id,
                        senderId = target.senderId,
                        senderName = senderNames[target.senderId],
                        content = if (target.isDeleted) "" else target.content,
                        type = target.type,
                        mediaUrl = if (target.isDeleted) null else target.mediaUrl,
                        thumbnailUrl = if (target.isDeleted) null else target.thumbnailUrl,
                        isEncrypted = target.isEncrypted,
                        encryptionAlgorithm = if (target.isDeleted) null else target.encryptionAlgorithm,
                        senderDeviceId = if (target.isDeleted) null else target.senderDeviceId,
                        senderPublicKey = if (target.isDeleted) null else target.senderPublicKey,
                        ciphertext = if (target.isDeleted) null else target.ciphertext,
                        nonce = if (target.isDeleted) null else target.nonce,
                        recipientKeys = if (target.isDeleted) emptyList() else data.recipientKeysByMessageId[target.id].orEmpty()
                    )
                }
            }
            Message(
                id = raw.id,
                conversationId = raw.conversationId,
                senderId = raw.senderId,
                content = if (raw.isDeleted) "" else raw.content,
                type = raw.type,
                createdAt = raw.createdAt,
                replyToMessageId = raw.replyToMessageId,
                replyTo = replyTo,
                reactions = if (raw.isDeleted) emptyList() else data.reactionsByMessageId[raw.id].orEmpty(),
                editedAt = raw.editedAt,
                isDeleted = raw.isDeleted,
                mediaUrl = if (raw.isDeleted) null else raw.mediaUrl,
                thumbnailUrl = if (raw.isDeleted) null else raw.thumbnailUrl,
                mimeType = if (raw.isDeleted) null else raw.mimeType,
                fileSizeBytes = if (raw.isDeleted) null else raw.fileSizeBytes,
                durationMs = if (raw.isDeleted) null else raw.durationMs,
                isEncrypted = raw.isEncrypted,
                encryptionAlgorithm = if (raw.isDeleted) null else raw.encryptionAlgorithm,
                senderDeviceId = if (raw.isDeleted) null else raw.senderDeviceId,
                senderPublicKey = if (raw.isDeleted) null else raw.senderPublicKey,
                ciphertext = if (raw.isDeleted) null else raw.ciphertext,
                nonce = if (raw.isDeleted) null else raw.nonce,
                recipientKeys = if (raw.isDeleted) emptyList() else data.recipientKeysByMessageId[raw.id].orEmpty(),
                mediaNonce = if (raw.isDeleted) null else raw.mediaNonce,
                mediaSha256 = if (raw.isDeleted) null else raw.mediaSha256
            )
        }
    }
}
