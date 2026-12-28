package com.ranjan.server.chat

import com.auth0.jwt.JWT
import com.ranjan.chat.websocket.ChatJson
import com.ranjan.chat.websocket.SocketEvent
import com.ranjan.configureDatabase
import com.ranjan.configureKoin
import com.ranjan.core.config.AppConfig
import com.ranjan.core.config.AppEnv
import com.ranjan.core.config.CorsConfig
import com.ranjan.core.config.DatabaseConfig
import com.ranjan.core.config.JwtConfig
import com.ranjan.core.config.StorageConfig
import com.ranjan.core.plugin.configureExceptionHandling
import com.ranjan.core.plugin.configureSecurity
import com.ranjan.core.plugin.configureSerialization
import com.ranjan.core.plugin.configureWebSockets
import com.ranjan.server.configureRoutes
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import java.util.Date
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class ChatWiringTest {

    @Test
    fun `full application wiring serves chat REST and WebSocket endpoints`() = testApplication {
        val jwtConfig = JwtConfig(
            secret = "test-secret-key-that-is-at-least-32-characters",
            issuer = "somiq-server",
            audience = "somiq-app",
            signupAudience = "somiq-signup",
            accessTokenLifetime = 1.hours,
            refreshTokenLifetime = 7.days,
            signupTokenLifetime = 30.minutes
        )
        val appConfig = AppConfig(
            env = AppEnv.LOCAL,
            cors = CorsConfig(),
            storage = StorageConfig.Local,
            database = DatabaseConfig(
                url = "jdbc:h2:mem:chat_wiring_${UUID.randomUUID()};DB_CLOSE_DELAY=-1",
                user = "sa",
                password = "",
                maxPoolSize = 2
            ),
            jwt = jwtConfig
        )

        application {
            configureKoin(appConfig)
            configureDatabase()
            configureSerialization()
            configureWebSockets()
            configureSecurity(appConfig.jwt)
            configureRoutes()
            configureExceptionHandling()
        }

        val userId = UUID.randomUUID().toString()
        val token = JWT.create()
            .withIssuer(jwtConfig.issuer)
            .withAudience(jwtConfig.audience)
            .withSubject(userId)
            .withIssuedAt(Date())
            .withClaim(JwtConfig.Claims.USER_ID, userId)
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(jwtConfig.algorithm)

        val res = client.get("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, res.status)

        val wsClient = createClient { install(ClientWebSockets) }
        wsClient.webSocket("/v1/chat/ws", request = {
            header(HttpHeaders.Authorization, "Bearer $token")
        }) {
            val frame = incoming.receive() as Frame.Text
            val event = ChatJson.decodeFromString(SocketEvent.serializer(), frame.readText())
            assertTrue(event is SocketEvent.Connected)
            assertEquals(userId, event.userId)
        }
    }
}
