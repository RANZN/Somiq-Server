package com.ranjan.chat.domain.repository

interface ChatUserLookup {
    suspend fun findNamesByIds(userIds: Set<String>): Map<String, String>
}
