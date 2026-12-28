package com.ranjan.chat.websocket

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

class ChatConnection(
    val userId: String
) {
    private val _events = Channel<SocketEvent>(
        capacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: Flow<SocketEvent> = _events.receiveAsFlow()

    suspend fun send(event: SocketEvent) {
        _events.send(event)
    }

    fun close() {
        _events.close()
    }
}
