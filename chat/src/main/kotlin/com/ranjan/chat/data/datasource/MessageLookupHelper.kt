package com.ranjan.chat.data.datasource

import com.ranjan.chat.data.entity.MessageTable
import com.ranjan.core.exception.ResourceNotFoundException
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll

internal fun requireMessageRow(conversationId: String, messageId: String): ResultRow {
    return MessageTable.selectAll()
        .where {
            (MessageTable.id eq messageId) and
                (MessageTable.conversationId eq conversationId)
        }
        .singleOrNull()
        ?: throw ResourceNotFoundException("Message not found")
}
