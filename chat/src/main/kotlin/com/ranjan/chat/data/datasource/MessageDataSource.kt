package com.ranjan.chat.data.datasource

import com.ranjan.chat.data.entity.ConversationTable
import com.ranjan.chat.data.entity.MessageReactionTable
import com.ranjan.chat.data.entity.MessageRecipientKeyTable
import com.ranjan.chat.data.entity.MessageTable
import com.ranjan.chat.data.entity.ParticipantTable
import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageType
import com.ranjan.chat.domain.repository.EditMessageParams
import com.ranjan.chat.domain.repository.SaveMessageParams
import com.ranjan.core.db.dbQuery
import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.util.TimeProvider
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

class MessageDataSource internal constructor(
    private val database: Database,
    private val timeProvider: TimeProvider,
    private val hydrator: MessageHydrator
) {
    suspend fun saveMessage(params: SaveMessageParams): Message {
        val hydrationData = database.dbQuery {
            if (params.replyToMessageId != null) {
                val replyTarget = MessageTable.selectAll()
                    .where { MessageTable.id eq params.replyToMessageId }
                    .singleOrNull()
                    ?: throw ResourceNotFoundException("Referenced reply message not found")
                if (replyTarget[MessageTable.conversationId] != params.conversationId) {
                    throw ValidationException("Reply message does not belong to this conversation")
                }
            }

            val now = timeProvider.now()
            MessageTable.insert {
                it[this.id] = params.id
                it[this.conversationId] = params.conversationId
                it[this.senderId] = params.senderId
                it[this.content] = if (params.isEncrypted) "" else params.content
                it[this.type] = params.type
                it[this.createdAt] = now
                it[this.replyToMessageId] = params.replyToMessageId
                it[this.editedAt] = null
                it[this.isDeleted] = false
                it[this.mediaUrl] = params.mediaUrl
                it[this.thumbnailUrl] = params.thumbnailUrl
                it[this.mimeType] = params.mimeType
                it[this.fileSizeBytes] = params.fileSizeBytes
                it[this.durationMs] = params.durationMs
                it[this.isEncrypted] = params.isEncrypted
                it[this.encryptionAlgorithm] = params.encryptionAlgorithm
                it[this.senderDeviceId] = params.senderDeviceId
                it[this.senderPublicKey] = params.senderPublicKey
                it[this.ciphertext] = params.ciphertext
                it[this.nonce] = params.nonce
                it[this.mediaNonce] = params.mediaNonce
                it[this.mediaSha256] = params.mediaSha256
            }

            if (params.isEncrypted && params.recipientKeys.isNotEmpty()) {
                insertRecipientKeys(params.id, params.recipientKeys)
            }

            ConversationTable.update({ ConversationTable.id eq params.conversationId }) {
                it[this.updatedAt] = now
            }

            ParticipantTable.update({
                (ParticipantTable.conversationId eq params.conversationId) and
                    (ParticipantTable.userId eq params.senderId)
            }) {
                it[this.lastReadMessageId] = params.id
                it[this.lastReadAt] = now
            }

            val raw = MessageHydrator.RawMessage(
                id = params.id,
                conversationId = params.conversationId,
                senderId = params.senderId,
                content = if (params.isEncrypted) "" else params.content,
                type = params.type,
                createdAt = now,
                replyToMessageId = params.replyToMessageId,
                editedAt = null,
                isDeleted = false,
                mediaUrl = params.mediaUrl,
                thumbnailUrl = params.thumbnailUrl,
                mimeType = params.mimeType,
                fileSizeBytes = params.fileSizeBytes,
                durationMs = params.durationMs,
                isEncrypted = params.isEncrypted,
                encryptionAlgorithm = params.encryptionAlgorithm,
                senderDeviceId = params.senderDeviceId,
                senderPublicKey = params.senderPublicKey,
                ciphertext = params.ciphertext,
                nonce = params.nonce,
                mediaNonce = params.mediaNonce,
                mediaSha256 = params.mediaSha256
            )
            hydrator.collectHydrationData(listOf(raw))
        }

        return hydrator.buildMessages(hydrationData).first()
    }

    suspend fun getMessages(
        conversationId: String,
        limit: Int,
        beforeCursor: String?
    ): ChatPage<Message> {
        val (hydrationData, hasMore) = database.dbQuery {
            val query = MessageTable.selectAll()
                .where { MessageTable.conversationId eq conversationId }

            if (beforeCursor != null) {
                val cursorRow = MessageTable.selectAll()
                    .where {
                        (MessageTable.id eq beforeCursor) and
                            (MessageTable.conversationId eq conversationId)
                    }
                    .singleOrNull()
                    ?: throw ValidationException("Invalid cursor")

                val cursorTimestamp = cursorRow[MessageTable.createdAt]
                val cursorId = cursorRow[MessageTable.id]
                query.andWhere {
                    (MessageTable.createdAt less cursorTimestamp) or
                        ((MessageTable.createdAt eq cursorTimestamp) and (MessageTable.id less cursorId))
                }
            }

            val rows = query
                .orderBy(MessageTable.createdAt to SortOrder.DESC, MessageTable.id to SortOrder.DESC)
                .limit(limit + 1)
                .map(hydrator::toRawMessage)

            val more = rows.size > limit
            val pageRows = if (more) rows.take(limit) else rows
            hydrator.collectHydrationData(pageRows) to more
        }

        val pageMessages = hydrator.buildMessages(hydrationData)
        val nextCursor = if (hasMore) pageMessages.lastOrNull()?.id else null
        return ChatPage(data = pageMessages, nextCursor = nextCursor)
    }

    suspend fun editMessage(params: EditMessageParams): Message {
        val hydrationData = database.dbQuery {
            val row = requireMessageRow(params.conversationId, params.messageId)

            if (row[MessageTable.senderId] != params.userId) {
                throw ForbiddenException("You can only edit your own messages")
            }
            if (row[MessageTable.isDeleted]) {
                throw ValidationException("Deleted messages cannot be edited")
            }
            if (row[MessageTable.type] != MessageType.TEXT) {
                throw ValidationException("Only text messages can be edited")
            }
            if (row[MessageTable.isEncrypted] && !params.isEncrypted) {
                throw ValidationException("Encrypted messages must be edited with an encrypted payload")
            }

            val now = timeProvider.now()
            val storedContent = if (params.isEncrypted) "" else params.content

            MessageTable.update({
                (MessageTable.id eq params.messageId) and
                    (MessageTable.conversationId eq params.conversationId)
            }) {
                it[this.content] = storedContent
                it[this.editedAt] = now
                it[this.isEncrypted] = params.isEncrypted
                it[this.encryptionAlgorithm] = params.encryptionAlgorithm
                it[this.senderDeviceId] = params.senderDeviceId
                it[this.senderPublicKey] = params.senderPublicKey
                it[this.ciphertext] = params.ciphertext
                it[this.nonce] = params.nonce
            }

            if (params.isEncrypted) {
                MessageRecipientKeyTable.deleteWhere { MessageRecipientKeyTable.messageId eq params.messageId }
                if (params.recipientKeys.isNotEmpty()) {
                    insertRecipientKeys(params.messageId, params.recipientKeys)
                }
            }

            val updatedRow = hydrator.toRawMessage(row).copy(
                content = storedContent,
                editedAt = now,
                isEncrypted = params.isEncrypted,
                encryptionAlgorithm = params.encryptionAlgorithm,
                senderDeviceId = params.senderDeviceId,
                senderPublicKey = params.senderPublicKey,
                ciphertext = params.ciphertext,
                nonce = params.nonce
            )
            hydrator.collectHydrationData(listOf(updatedRow))
        }

        return hydrator.buildMessages(hydrationData).first()
    }

    suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        userId: String
    ) = database.dbQuery {
        val row = requireMessageRow(conversationId, messageId)

        if (row[MessageTable.senderId] != userId) {
            throw ForbiddenException("You can only delete your own messages")
        }

        MessageTable.update({
            (MessageTable.id eq messageId) and
                (MessageTable.conversationId eq conversationId)
        }) {
            it[this.isDeleted] = true
            it[this.content] = ""
            it[this.mediaUrl] = null
            it[this.thumbnailUrl] = null
            it[this.mimeType] = null
            it[this.fileSizeBytes] = null
            it[this.durationMs] = null
            it[this.ciphertext] = null
            it[this.nonce] = null
            it[this.senderPublicKey] = null
            it[this.senderDeviceId] = null
            it[this.mediaNonce] = null
            it[this.mediaSha256] = null
        }

        MessageReactionTable.deleteWhere { MessageReactionTable.messageId eq messageId }
        MessageRecipientKeyTable.deleteWhere { MessageRecipientKeyTable.messageId eq messageId }
    }

    suspend fun markAsRead(
        conversationId: String,
        userId: String,
        messageId: String
    ) = database.dbQuery {
        val messageRow = requireMessageRow(conversationId, messageId)

        val participantRow = ParticipantTable.selectAll()
            .where {
                (ParticipantTable.conversationId eq conversationId) and
                    (ParticipantTable.userId eq userId)
            }
            .singleOrNull()
            ?: throw ForbiddenException("You are not a participant in this conversation")

        val targetCreatedAt = messageRow[MessageTable.createdAt]
        val currentReadAt = participantRow[ParticipantTable.lastReadAt]
        val currentReadMsgId = participantRow[ParticipantTable.lastReadMessageId]

        val shouldAdvance = currentReadAt == null ||
            targetCreatedAt > currentReadAt ||
            (targetCreatedAt == currentReadAt && (currentReadMsgId == null || messageId >= currentReadMsgId))

        if (shouldAdvance) {
            ParticipantTable.update({
                (ParticipantTable.conversationId eq conversationId) and
                    (ParticipantTable.userId eq userId)
            }) {
                it[this.lastReadMessageId] = messageId
                it[this.lastReadAt] = targetCreatedAt
            }
        }
    }

    private fun insertRecipientKeys(messageId: String, keys: List<EncryptedKeyEnvelope>) {
        keys.distinctBy { it.recipientUserId to it.recipientDeviceId }.forEach { key ->
            MessageRecipientKeyTable.insert {
                it[this.messageId] = messageId
                it[this.recipientUserId] = key.recipientUserId
                it[this.recipientDeviceId] = key.recipientDeviceId
                it[this.wrappedKey] = key.wrappedKey
                it[this.ephemeralPublicKey] = key.ephemeralPublicKey
                it[this.keyNonce] = key.keyNonce
            }
        }
    }
}
