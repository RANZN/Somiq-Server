package com.ranjan.data.chat

import com.ranjan.chat.domain.repository.ChatUserLookup
import com.ranjan.core.db.dbQuery
import com.ranjan.data.auth.model.UserTable
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID

class UserTableChatLookup(
    private val db: Database
) : ChatUserLookup {
    override suspend fun findNamesByIds(userIds: Set<String>): Map<String, String> {
        val uuidPairs = userIds.mapNotNull { id ->
            runCatching { UUID.fromString(id) to id }.getOrNull()
        }
        if (uuidPairs.isEmpty()) return emptyMap()

        val uuids = uuidPairs.map { it.first }
        val originalIdByUuid = uuidPairs.associate { it.first to it.second }

        return db.dbQuery {
            UserTable.selectAll()
                .where { UserTable.userId inList uuids }
                .associate { row ->
                    val uuid = row[UserTable.userId]
                    val key = originalIdByUuid[uuid] ?: uuid.toString()
                    key to row[UserTable.name]
                }
        }
    }
}
