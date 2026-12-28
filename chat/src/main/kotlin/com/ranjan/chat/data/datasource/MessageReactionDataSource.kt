package com.ranjan.chat.data.datasource

import com.ranjan.chat.data.entity.MessageReactionTable
import com.ranjan.chat.data.entity.MessageTable
import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.core.db.dbQuery
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.util.TimeProvider
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll

class MessageReactionDataSource internal constructor(
    private val database: Database,
    private val timeProvider: TimeProvider,
    private val hydrator: MessageHydrator
) {
    suspend fun toggleReaction(
        conversationId: String,
        messageId: String,
        userId: String,
        emoji: String
    ): List<MessageReaction> = database.dbQuery {
        val row = requireMessageRow(conversationId, messageId)

        if (row[MessageTable.isDeleted]) {
            throw ValidationException("Cannot react to a deleted message")
        }

        val exists = !MessageReactionTable.selectAll()
            .where {
                (MessageReactionTable.messageId eq messageId) and
                    (MessageReactionTable.userId eq userId) and
                    (MessageReactionTable.emoji eq emoji)
            }
            .empty()

        if (exists) {
            MessageReactionTable.deleteWhere {
                (MessageReactionTable.messageId eq messageId) and
                    (MessageReactionTable.userId eq userId) and
                    (MessageReactionTable.emoji eq emoji)
            }
        } else {
            val now = timeProvider.now()
            MessageReactionTable.insert {
                it[this.messageId] = messageId
                it[this.userId] = userId
                it[this.emoji] = emoji
                it[this.createdAt] = now
            }
        }

        hydrator.fetchGroupedReactions(listOf(messageId))[messageId].orEmpty()
    }
}
