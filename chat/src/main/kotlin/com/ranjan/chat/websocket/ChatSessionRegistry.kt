package com.ranjan.chat.websocket

interface ChatSessionRegistry {
    fun addConnection(userId: String, connection: ChatConnection)
    fun removeConnection(userId: String, connection: ChatConnection)
    fun getConnections(userId: String): Set<ChatConnection>
    fun isUserOnline(userId: String): Boolean
    suspend fun sendToUser(userId: String, event: SocketEvent)
    suspend fun broadcastToUsers(
        userIds: Iterable<String>,
        event: SocketEvent,
        excludeUserId: String? = null
    )
}
