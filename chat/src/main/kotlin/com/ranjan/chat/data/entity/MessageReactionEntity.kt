package com.ranjan.chat.data.entity

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

object MessageReactionTable : Table("message_reactions") {
    val messageId = varchar("message_id", 255) references MessageTable.id
    val userId = varchar("user_id", 255)
    val emoji = varchar("emoji", 32)
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(messageId, userId, emoji)
}
