package com.ranjan.chat.api

import com.ranjan.chat.websocket.ChatConnection
import com.ranjan.chat.websocket.ChatJson
import com.ranjan.chat.websocket.ChatSessionRegistry
import com.ranjan.chat.websocket.SocketCommandDispatcher
import com.ranjan.chat.websocket.SocketEvent
import com.ranjan.core.config.JwtConfig
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.ktor.ext.inject
import org.slf4j.LoggerFactory

fun Route.chatSocketRoutes() {
    val logger = LoggerFactory.getLogger("ChatSocketRoutes")
    val sessionRegistry by inject<ChatSessionRegistry>()
    val dispatcher by inject<SocketCommandDispatcher>()

    route("/chat/ws") {
        webSocket {
            val userId = call.principal<JWTPrincipal>()
                ?.payload
                ?.getClaim(JwtConfig.Claims.USER_ID)
                ?.asString()
                ?.takeIf { it.isNotBlank() }

            if (userId == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                return@webSocket
            }

            val connection = ChatConnection(userId)
            sessionRegistry.addConnection(userId, connection)

            val outgoingJob = launch {
                connection.events.collect { event ->
                    val jsonText = ChatJson.encodeToString(SocketEvent.serializer(), event)
                    send(Frame.Text(jsonText))
                }
            }

            try {
                connection.send(SocketEvent.Connected(userId))

                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        dispatcher.handleCommand(connection, frame.readText())
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("WebSocket error for userId={}: {}", userId, e.message)
            } finally {
                sessionRegistry.removeConnection(userId, connection)
                connection.close()
                outgoingJob.cancel()
            }
        }
    }
}
