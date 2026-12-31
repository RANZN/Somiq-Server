package com.ranjan.chat.websocket

import java.util.concurrent.ConcurrentHashMap

class ChatConnectionManager : ChatSessionRegistry {
    private val connections = ConcurrentHashMap<String, MutableSet<ChatConnection>>()

    override fun addConnection(userId: String, connection: ChatConnection) {
        connections.compute(userId) { _, existing ->
            val set = existing ?: ConcurrentHashMap.newKeySet()
            set.add(connection)
            set
        }
    }

    override fun removeConnection(userId: String, connection: ChatConnection) {
        connections.computeIfPresent(userId) { _, set ->
            set.remove(connection)
            if (set.isEmpty()) null else set
        }
    }

    override fun getConnections(userId: String): Set<ChatConnection> {
        return connections[userId]?.toSet() ?: emptySet()
    }

    override fun isUserOnline(userId: String): Boolean {
        return connections[userId]?.isNotEmpty() == true
    }

    override suspend fun sendToUser(userId: String, event: SocketEvent) {
        getConnections(userId).forEach { connection ->
            runCatching { connection.send(event) }
        }
    }

    override suspend fun broadcastToUsers(
        userIds: Iterable<String>,
        event: SocketEvent,
        excludeUserId: String?
    ) {
        userIds.asSequence()
            .distinct()
            .filter { it != excludeUserId }
            .forEach { userId ->
                sendToUser(userId, event)
            }
    }
}
