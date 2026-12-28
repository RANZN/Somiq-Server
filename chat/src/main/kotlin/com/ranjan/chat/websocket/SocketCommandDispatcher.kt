package com.ranjan.chat.websocket

import com.ranjan.chat.websocket.handler.SocketCommandHandler
import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.ValidationException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory
import kotlin.reflect.KClass

class SocketCommandDispatcher(
    handlers: List<SocketCommandHandler<out SocketCommand>>
) {
    private val logger = LoggerFactory.getLogger(SocketCommandDispatcher::class.java)
    private val handlerMap: Map<KClass<out SocketCommand>, SocketCommandHandler<out SocketCommand>> =
        handlers.associateBy { it.commandType }

    suspend fun handleCommand(connection: ChatConnection, rawPayload: String) {
        val command = try {
            ChatJson.decodeFromString(SocketCommand.serializer(), rawPayload)
        } catch (e: SerializationException) {
            connection.send(SocketEvent.Error("INVALID_PAYLOAD", e.message ?: "Invalid WebSocket payload"))
            return
        } catch (e: IllegalArgumentException) {
            connection.send(SocketEvent.Error("INVALID_PAYLOAD", e.message ?: "Invalid WebSocket payload"))
            return
        }

        val handler = handlerMap[command::class]
        if (handler == null) {
            connection.send(SocketEvent.Error("UNSUPPORTED_COMMAND", "Unsupported command"))
            return
        }

        try {
            @Suppress("UNCHECKED_CAST")
            (handler as SocketCommandHandler<SocketCommand>).handle(connection, command)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            connection.send(mapError(connection.userId, e))
        }
    }

    private fun mapError(userId: String, ex: Throwable): SocketEvent.Error {
        val (code, message) = when (ex) {
            is ValidationException, is IllegalArgumentException ->
                "VALIDATION_ERROR" to (ex.message ?: "Invalid request")
            is ForbiddenException ->
                "FORBIDDEN" to (ex.message ?: "Forbidden")
            is ResourceNotFoundException ->
                "NOT_FOUND" to (ex.message ?: "Resource not found")
            else -> {
                logger.error("Unexpected WebSocket error for userId={}", userId, ex)
                "INTERNAL_ERROR" to "Internal server error"
            }
        }
        return SocketEvent.Error(code, message)
    }
}
