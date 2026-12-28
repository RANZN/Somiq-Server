package com.ranjan.chat.websocket.handler

import com.ranjan.chat.websocket.ChatConnection
import com.ranjan.chat.websocket.SocketCommand
import kotlin.reflect.KClass

interface SocketCommandHandler<T : SocketCommand> {
    val commandType: KClass<T>
    suspend fun handle(connection: ChatConnection, command: T)
}
