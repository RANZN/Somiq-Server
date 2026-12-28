package com.ranjan.chat.data.datasource

import com.ranjan.chat.data.entity.ConversationTable
import com.ranjan.chat.data.entity.MessageTable
import com.ranjan.chat.data.entity.ParticipantTable
import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.ConversationType
import com.ranjan.core.db.dbQuery
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.util.TimeProvider
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll

class ConversationDataSource internal constructor(
    private val database: Database,
    private val timeProvider: TimeProvider,
    private val hydrator: MessageHydrator
) {
    private data class EnrichedResult(
        val conversations: List<Conversation>,
        val lastMessageHydration: MessageHydrator.HydrationData
    )

    suspend fun createConversation(
        id: String,
        type: ConversationType,
        title: String?,
        participantIds: List<String>
    ): Conversation {
        val result = database.dbQuery {
            val distinctParticipants = participantIds.distinct()
            if (type == ConversationType.DIRECT && distinctParticipants.size == 2) {
                findDirectConversationInternal(distinctParticipants[0], distinctParticipants[1])?.let {
                    return@dbQuery it
                }
            }

            val now = timeProvider.now()
            ConversationTable.insert {
                it[this.id] = id
                it[this.type] = type
                it[this.title] = title
                it[this.createdAt] = now
                it[this.updatedAt] = now
            }

            distinctParticipants.forEach { userId ->
                ParticipantTable.insert {
                    it[this.conversationId] = id
                    it[this.userId] = userId
                    it[this.joinedAt] = now
                }
            }

            EnrichedResult(
                conversations = listOf(
                    Conversation(
                        id = id,
                        type = type,
                        title = title,
                        createdAt = now,
                        updatedAt = now,
                        participantIds = distinctParticipants,
                        lastMessage = null,
                        unreadCount = 0L
                    )
                ),
                lastMessageHydration = MessageHydrator.HydrationData(emptyList(), emptyMap(), emptyMap(), emptyMap())
            )
        }

        return attachHydratedLastMessages(result).first()
    }

    suspend fun getConversation(conversationId: String, viewerId: String? = null): Conversation? {
        val result = database.dbQuery {
            val row = ConversationTable.selectAll()
                .where { ConversationTable.id eq conversationId }
                .singleOrNull()
                ?: return@dbQuery null
            enrichConversations(listOf(row), viewerId)
        } ?: return null

        return attachHydratedLastMessages(result).firstOrNull()
    }

    suspend fun isParticipant(conversationId: String, userId: String): Boolean = database.dbQuery {
        !ParticipantTable.selectAll()
            .where {
                (ParticipantTable.conversationId eq conversationId) and
                    (ParticipantTable.userId eq userId)
            }
            .empty()
    }

    suspend fun getParticipantIds(conversationId: String): List<String> = database.dbQuery {
        ParticipantTable.selectAll()
            .where { ParticipantTable.conversationId eq conversationId }
            .map { it[ParticipantTable.userId] }
    }

    suspend fun getConversationsForUser(
        userId: String,
        limit: Int = 20,
        beforeCursor: String? = null
    ): ChatPage<Conversation> {
        val (enriched, hasMore) = database.dbQuery {
            val query = (ConversationTable innerJoin ParticipantTable)
                .selectAll()
                .where { ParticipantTable.userId eq userId }

            if (beforeCursor != null) {
                val cursorRow = (ConversationTable innerJoin ParticipantTable)
                    .selectAll()
                    .where {
                        (ConversationTable.id eq beforeCursor) and
                            (ParticipantTable.userId eq userId)
                    }
                    .singleOrNull()
                    ?: throw ValidationException("Invalid cursor")

                val cursorUpdatedAt = cursorRow[ConversationTable.updatedAt]
                val cursorId = cursorRow[ConversationTable.id]
                query.andWhere {
                    (ConversationTable.updatedAt less cursorUpdatedAt) or
                        ((ConversationTable.updatedAt eq cursorUpdatedAt) and (ConversationTable.id less cursorId))
                }
            }

            val rows = query
                .orderBy(ConversationTable.updatedAt to SortOrder.DESC, ConversationTable.id to SortOrder.DESC)
                .limit(limit + 1)
                .toList()

            val more = rows.size > limit
            val pageRows = if (more) rows.take(limit) else rows
            enrichConversations(pageRows, userId) to more
        }

        val conversations = attachHydratedLastMessages(enriched)
        val nextCursor = if (hasMore) conversations.lastOrNull()?.id else null
        return ChatPage(data = conversations, nextCursor = nextCursor)
    }

    private suspend fun attachHydratedLastMessages(enriched: EnrichedResult): List<Conversation> {
        if (enriched.lastMessageHydration.rawMessages.isEmpty()) {
            return enriched.conversations
        }
        val hydratedByConvId = hydrator
            .buildMessages(enriched.lastMessageHydration)
            .associateBy { it.conversationId }
        return enriched.conversations.map { conv ->
            val msg = hydratedByConvId[conv.id]
            if (msg != null) conv.copy(lastMessage = msg) else conv
        }
    }

    private fun findDirectConversationInternal(userA: String, userB: String): EnrichedResult? {
        val userAConversationIds = (ConversationTable innerJoin ParticipantTable)
            .selectAll()
            .where {
                (ConversationTable.type eq ConversationType.DIRECT) and
                    (ParticipantTable.userId eq userA)
            }
            .map { it[ConversationTable.id] }

        if (userAConversationIds.isEmpty()) return null

        val matchingId = ParticipantTable.selectAll()
            .where {
                (ParticipantTable.conversationId inList userAConversationIds) and
                    (ParticipantTable.userId eq userB)
            }
            .firstOrNull { row ->
                val convId = row[ParticipantTable.conversationId]
                val count = ParticipantTable.selectAll()
                    .where { ParticipantTable.conversationId eq convId }
                    .count()
                count == 2L
            }
            ?.get(ParticipantTable.conversationId)
            ?: return null

        val convRow = ConversationTable.selectAll()
            .where { ConversationTable.id eq matchingId }
            .singleOrNull()
            ?: return null

        return enrichConversations(listOf(convRow), userA)
    }

    private fun enrichConversations(rows: List<ResultRow>, viewerId: String?): EnrichedResult {
        if (rows.isEmpty()) {
            return EnrichedResult(
                conversations = emptyList(),
                lastMessageHydration = MessageHydrator.HydrationData(emptyList(), emptyMap(), emptyMap(), emptyMap())
            )
        }
        val convIds = rows.map { it[ConversationTable.id] }

        val participantRows = ParticipantTable.selectAll()
            .where { ParticipantTable.conversationId inList convIds }
            .toList()

        val participantsByConv = participantRows.groupBy(
            keySelector = { it[ParticipantTable.conversationId] },
            valueTransform = { it[ParticipantTable.userId] }
        )

        val viewerReadRowByConv = if (viewerId != null) {
            participantRows
                .filter { it[ParticipantTable.userId] == viewerId }
                .associateBy { it[ParticipantTable.conversationId] }
        } else {
            emptyMap()
        }

        val lastRawMessageByConv = LinkedHashMap<String, MessageHydrator.RawMessage>()
        MessageTable.selectAll()
            .where { MessageTable.conversationId inList convIds }
            .orderBy(MessageTable.createdAt to SortOrder.DESC, MessageTable.id to SortOrder.DESC)
            .forEach { msgRow ->
                val convId = msgRow[MessageTable.conversationId]
                if (!lastRawMessageByConv.containsKey(convId)) {
                    lastRawMessageByConv[convId] = hydrator.toRawMessage(msgRow)
                }
            }

        val hydrationData = hydrator.collectHydrationData(lastRawMessageByConv.values.toList())

        val conversations = rows.map { row ->
            val convId = row[ConversationTable.id]
            val unreadCount = if (viewerId != null) {
                val readRow = viewerReadRowByConv[convId]
                val lastReadAt = readRow?.get(ParticipantTable.lastReadAt)
                val lastReadMsgId = readRow?.get(ParticipantTable.lastReadMessageId)

                val unreadQuery = MessageTable.selectAll().where {
                    (MessageTable.conversationId eq convId) and
                        (MessageTable.senderId neq viewerId)
                }
                if (lastReadAt != null && lastReadMsgId != null) {
                    unreadQuery.andWhere {
                        (MessageTable.createdAt greater lastReadAt) or
                            ((MessageTable.createdAt eq lastReadAt) and (MessageTable.id greater lastReadMsgId))
                    }
                } else if (lastReadAt != null) {
                    unreadQuery.andWhere { MessageTable.createdAt greater lastReadAt }
                }
                unreadQuery.count()
            } else {
                0L
            }

            Conversation(
                id = convId,
                type = row[ConversationTable.type],
                title = row[ConversationTable.title],
                createdAt = row[ConversationTable.createdAt],
                updatedAt = row[ConversationTable.updatedAt],
                participantIds = participantsByConv[convId] ?: emptyList(),
                lastMessage = null,
                unreadCount = unreadCount
            )
        }

        return EnrichedResult(conversations = conversations, lastMessageHydration = hydrationData)
    }
}
