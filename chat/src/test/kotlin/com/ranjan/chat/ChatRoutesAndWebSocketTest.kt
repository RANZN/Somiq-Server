package com.ranjan.chat

import com.auth0.jwt.JWT
import com.ranjan.chat.api.chatKeyRoutes
import com.ranjan.chat.api.chatMediaRoutes
import com.ranjan.chat.api.chatSocketRoutes
import com.ranjan.chat.api.conversationRoutes
import com.ranjan.chat.api.messageRoutes
import com.ranjan.chat.data.entity.ChatTables
import com.ranjan.chat.data.entity.MessageRecipientKeyTable
import com.ranjan.chat.data.entity.MessageTable
import com.ranjan.chat.di.chatModule
import com.ranjan.chat.domain.model.ChatMediaUploadResponse
import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Conversation
import com.ranjan.chat.domain.model.ConversationType
import com.ranjan.chat.domain.model.DevicePublicKey
import com.ranjan.chat.domain.model.EncryptedKeyEnvelope
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.model.MessageReaction
import com.ranjan.chat.domain.model.MessageType
import com.ranjan.chat.domain.repository.ChatUserLookup
import com.ranjan.chat.websocket.ChatJson
import com.ranjan.chat.websocket.SocketCommand
import com.ranjan.chat.websocket.SocketEvent
import com.ranjan.core.config.DatabaseConfig
import com.ranjan.core.config.JwtConfig
import com.ranjan.core.db.DatabaseFactory
import com.ranjan.core.di.ChatMediaStorageQualifier
import com.ranjan.core.plugin.configureExceptionHandling
import com.ranjan.core.plugin.configureSecurity
import com.ranjan.core.plugin.configureSerialization
import com.ranjan.core.plugin.configureWebSockets
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.util.TimeProvider
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin
import java.io.FileNotFoundException
import java.io.InputStream
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class ChatRoutesAndWebSocketTest {

    private val userA = UUID.fromString("11111111-1111-1111-1111-111111111111").toString()
    private val userB = UUID.fromString("22222222-2222-2222-2222-222222222222").toString()
    private val userC = UUID.fromString("33333333-3333-3333-3333-333333333333").toString()

    private val jwtConfig = JwtConfig(
        secret = "test-secret-key-that-is-at-least-32-characters",
        issuer = "somiq-server",
        audience = "somiq-app",
        signupAudience = "somiq-signup",
        accessTokenLifetime = 1.hours,
        refreshTokenLifetime = 7.days,
        signupTokenLifetime = 30.minutes
    )

    private fun testChatApp(
        storedObjects: ConcurrentHashMap<String, ByteArray> = ConcurrentHashMap(),
        block: suspend ApplicationTestBuilder.(tokenFor: (String) -> String) -> Unit
    ) = testApplication {
        val dbName = "chat_test_${UUID.randomUUID()}"
        val db = DatabaseFactory.connect(
            DatabaseConfig(
                url = "jdbc:h2:mem:$dbName;DB_CLOSE_DELAY=-1",
                user = "sa",
                password = "",
                maxPoolSize = 4
            )
        )
        transaction(db) {
            SchemaUtils.create(*ChatTables.toTypedArray())
        }

        val timeProvider = object : TimeProvider {
            private var counter = 1_700_000_000_000L
            override fun nowMillis() = ++counter
            override fun now() = Instant.fromEpochMilliseconds(nowMillis())
        }

        val userLookup = object : ChatUserLookup {
            private val names = mapOf(
                userA to "Alice",
                userB to "Bob",
                userC to "Charlie"
            )
            override suspend fun findNamesByIds(userIds: Set<String>): Map<String, String> =
                userIds.mapNotNull { id -> names[id]?.let { id to it } }.toMap()
        }

        val inMemoryChatStorage = object : MediaStorageService {
            override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String {
                val bytes = inputStream.readBytes()
                val fileName = "${UUID.randomUUID()}.$ext"
                storedObjects[MediaPaths.objectKey(subDir, fileName)] = bytes
                return fileName
            }
            override suspend fun saveBytes(bytes: ByteArray, subDir: String): String {
                val fileName = "${UUID.randomUUID()}.enc"
                storedObjects[MediaPaths.objectKey(subDir, fileName)] = bytes
                return fileName
            }
            override suspend fun getFileBytes(subDir: String, fileName: String): ByteArray =
                storedObjects[MediaPaths.objectKey(subDir, fileName)] ?: throw FileNotFoundException()
            override suspend fun fetchObject(objectKey: String): MediaFetchResult {
                val bytes = storedObjects[objectKey.trimStart('/')] ?: throw FileNotFoundException()
                return MediaFetchResult.Bytes(bytes, "application/octet-stream")
            }
        }

        application {
            configureSerialization()
            configureWebSockets()
            configureSecurity(jwtConfig)
            install(Koin) {
                modules(
                    module {
                        single<Database> { db }
                        single<TimeProvider> { timeProvider }
                        single<ChatUserLookup> { userLookup }
                        single<MediaStorageService>(ChatMediaStorageQualifier) { inMemoryChatStorage }
                    },
                    chatModule
                )
            }
            routing {
                authenticate(JwtConfig.NAME) {
                    route("/v1") {
                        chatSocketRoutes()
                        chatKeyRoutes()
                        chatMediaRoutes()
                        conversationRoutes()
                        messageRoutes()
                    }
                }
            }
            configureExceptionHandling()
        }

        val tokenFor: (String) -> String = { userId ->
            val now = System.currentTimeMillis()
            JWT.create()
                .withIssuer(jwtConfig.issuer)
                .withAudience(jwtConfig.audience)
                .withSubject(userId)
                .withIssuedAt(Date(now))
                .withClaim(JwtConfig.Claims.USER_ID, userId)
                .withExpiresAt(Date(now + jwtConfig.accessTokenLifetimeMs))
                .sign(jwtConfig.algorithm)
        }

        block(tokenFor)
    }

    @Test
    fun `conversation creation deduplicates direct chats enforces access and paginates messages`() = testChatApp { tokenFor ->
        val tokenA = tokenFor(userA)
        val tokenB = tokenFor(userB)
        val tokenC = tokenFor(userC)

        // Create DIRECT conversation between A and B
        val create1 = client.post("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"DIRECT","participantIds":["$userB"]}""")
        }
        assertEquals(HttpStatusCode.Created, create1.status, create1.bodyAsText())
        val conv1 = ChatJson.decodeFromString<Conversation>(create1.bodyAsText())
        assertEquals(ConversationType.DIRECT, conv1.type)
        assertEquals(setOf(userA, userB), conv1.participantIds.toSet())

        // Creating again between B and A returns the same direct conversation
        val create2 = client.post("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"DIRECT","participantIds":["$userA"]}""")
        }
        assertEquals(HttpStatusCode.Created, create2.status, create2.bodyAsText())
        val conv2 = ChatJson.decodeFromString<Conversation>(create2.bodyAsText())
        assertEquals(conv1.id, conv2.id)

        // Direct chat with self only fails validation
        val invalidDirect = client.post("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"DIRECT","participantIds":["$userA"]}""")
        }
        assertEquals(HttpStatusCode.BadRequest, invalidDirect.status)

        // Non-participant C gets 403 Forbidden
        val forbiddenGet = client.get("/v1/conversations/${conv1.id}") {
            header(HttpHeaders.Authorization, "Bearer $tokenC")
        }
        assertEquals(HttpStatusCode.Forbidden, forbiddenGet.status)

        val forbiddenMessages = client.get("/v1/conversations/${conv1.id}/messages") {
            header(HttpHeaders.Authorization, "Bearer $tokenC")
        }
        assertEquals(HttpStatusCode.Forbidden, forbiddenMessages.status)

        // Send 3 messages from A via REST
        val msgIds = mutableListOf<String>()
        repeat(3) { idx ->
            val msgRes = client.post("/v1/conversations/${conv1.id}/messages") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody("""{"content":"Hello $idx","type":"TEXT"}""")
            }
            assertEquals(HttpStatusCode.Created, msgRes.status, msgRes.bodyAsText())
            msgIds.add(ChatJson.decodeFromString<Message>(msgRes.bodyAsText()).id)
        }

        // B sees unreadCount = 3 and lastMessage = Hello 2
        val bListRes = client.get("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.OK, bListRes.status, bListRes.bodyAsText())
        val bConversations = ChatJson.decodeFromString<ChatPage<Conversation>>(bListRes.bodyAsText())
        assertEquals(1, bConversations.data.size)
        assertEquals(3L, bConversations.data.first().unreadCount)
        assertEquals("Hello 2", bConversations.data.first().lastMessage?.content)

        // Paginate messages with limit=2
        val page1Res = client.get("/v1/conversations/${conv1.id}/messages?limit=2") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.OK, page1Res.status, page1Res.bodyAsText())
        val page1 = ChatJson.decodeFromString<ChatPage<Message>>(page1Res.bodyAsText())
        assertEquals(listOf("Hello 2", "Hello 1"), page1.data.map { it.content })
        assertNotNull(page1.nextCursor)

        val page2Res = client.get("/v1/conversations/${conv1.id}/messages?limit=2&after=${page1.nextCursor}") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.OK, page2Res.status, page2Res.bodyAsText())
        val page2 = ChatJson.decodeFromString<ChatPage<Message>>(page2Res.bodyAsText())
        assertEquals(listOf("Hello 0"), page2.data.map { it.content })
        assertNull(page2.nextCursor)

        // Mark up to message 2 as read for B -> unreadCount becomes 0
        val readRes = client.post("/v1/conversations/${conv1.id}/read") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
            contentType(ContentType.Application.Json)
            setBody("""{"messageId":"${msgIds[2]}"}""")
        }
        assertEquals(HttpStatusCode.OK, readRes.status, readRes.bodyAsText())

        val bConvAfterRead = client.get("/v1/conversations/${conv1.id}") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
        }
        assertEquals(0L, ChatJson.decodeFromString<Conversation>(bConvAfterRead.bodyAsText()).unreadCount)
    }

    @Test
    fun `websocket rejects unauthenticated connections`() = testChatApp {
        val wsClient = createClient {
            install(ClientWebSockets)
        }
        assertFailsWith<Exception> {
            wsClient.webSocket("/v1/chat/ws") {
                // Should fail handshake with 401
            }
        }
    }

    @Test
    fun `websocket supports real-time messaging typing read receipts ping and rest broadcast`() = testChatApp { tokenFor ->
        val tokenA = tokenFor(userA)
        val tokenB = tokenFor(userB)

        // Create conversation via REST
        val createRes = client.post("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"GROUP","title":"SomiQ Team","participantIds":["$userB"]}""")
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val conv = ChatJson.decodeFromString<Conversation>(createRes.bodyAsText())

        val wsClientA = createClient { install(ClientWebSockets) }
        val wsClientB = createClient { install(ClientWebSockets) }

        val bConnected = CompletableDeferred<Unit>()
        val aDone = CompletableDeferred<Unit>()

        coroutineScope {
            val bEventsJob = async {
                // Connect B using ?token= query parameter fallback
                wsClientB.webSocket("/v1/chat/ws?token=$tokenB") {
                    val connectedFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                    val connected = ChatJson.decodeFromString(SocketEvent.serializer(), connectedFrame.readText())
                    assertTrue(connected is SocketEvent.Connected)
                    assertEquals(userB, connected.userId)
                    bConnected.complete(Unit)

                    // 1. Receive NewMessage sent by A over WebSocket
                    val msgFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                    val msgEvent = ChatJson.decodeFromString(SocketEvent.serializer(), msgFrame.readText())
                    assertTrue(msgEvent is SocketEvent.NewMessage)
                    assertEquals("Hey B from WS!", msgEvent.message.content)
                    assertEquals(MessageType.TEXT, msgEvent.message.type)
                    assertEquals("client-1", msgEvent.clientMessageId)

                    // 2. Receive Typing from A
                    val typingFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                    val typingEvent = ChatJson.decodeFromString(SocketEvent.serializer(), typingFrame.readText())
                    assertTrue(typingEvent is SocketEvent.Typing)
                    assertEquals(userA, typingEvent.userId)
                    assertEquals(conv.id, typingEvent.conversationId)
                    assertTrue(typingEvent.isTyping)

                    // 3. B marks message as read over WebSocket
                    send(
                        Frame.Text(
                            ChatJson.encodeToString(
                                SocketCommand.serializer(),
                                SocketCommand.MarkAsRead(conv.id, msgEvent.message.id)
                            )
                        )
                    )

                    // 4. Receive NewMessage triggered by REST POST from A
                    val restMsgFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                    val restMsgEvent = ChatJson.decodeFromString(SocketEvent.serializer(), restMsgFrame.readText())
                    assertTrue(restMsgEvent is SocketEvent.NewMessage)
                    assertEquals("From REST!", restMsgEvent.message.content)

                    aDone.await()
                }
            }

            // Connect A using Authorization Bearer header
            wsClientA.webSocket("/v1/chat/ws", request = {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
            }) {
                val connectedFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                val connected = ChatJson.decodeFromString(SocketEvent.serializer(), connectedFrame.readText())
                assertTrue(connected is SocketEvent.Connected)
                assertEquals(userA, connected.userId)

                bConnected.await()

                // Ping -> Pong
                send(Frame.Text(ChatJson.encodeToString(SocketCommand.serializer(), SocketCommand.Ping)))
                val pongFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                val pongEvent = ChatJson.decodeFromString(SocketEvent.serializer(), pongFrame.readText())
                assertTrue(pongEvent is SocketEvent.Pong)

                // SendMessage over WS -> A also receives canonical NewMessage
                send(
                    Frame.Text(
                        ChatJson.encodeToString(
                            SocketCommand.serializer(),
                            SocketCommand.SendMessage(
                                conversationId = conv.id,
                                content = "Hey B from WS!",
                                messageType = MessageType.TEXT,
                                clientMessageId = "client-1"
                            )
                        )
                    )
                )
                val echoFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                val echoEvent = ChatJson.decodeFromString(SocketEvent.serializer(), echoFrame.readText())
                assertTrue(echoEvent is SocketEvent.NewMessage)
                assertEquals("client-1", echoEvent.clientMessageId)

                // Typing over WS
                send(
                    Frame.Text(
                        ChatJson.encodeToString(
                            SocketCommand.serializer(),
                            SocketCommand.Typing(conv.id, isTyping = true)
                        )
                    )
                )

                // Receive ReadReceipt from B
                val receiptFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                val receiptEvent = ChatJson.decodeFromString(SocketEvent.serializer(), receiptFrame.readText())
                assertTrue(receiptEvent is SocketEvent.ReadReceipt)
                assertEquals(userB, receiptEvent.userId)
                assertEquals(conv.id, receiptEvent.conversationId)
                assertEquals(echoEvent.message.id, receiptEvent.messageId)

                // Invalid payload returns SocketEvent.Error without closing socket
                send(Frame.Text("""{"type":"unknown_event"}"""))
                val errorFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                val errorEvent = ChatJson.decodeFromString(SocketEvent.serializer(), errorFrame.readText())
                assertTrue(errorEvent is SocketEvent.Error)
                assertEquals("INVALID_PAYLOAD", errorEvent.code)

                // REST POST broadcasts NewMessage to both A and B
                val restPost = client.post("/v1/conversations/${conv.id}/messages") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"From REST!"}""")
                }
                assertEquals(HttpStatusCode.Created, restPost.status)

                val restEchoFrame = withTimeout(5_000) { incoming.receive() as Frame.Text }
                val restEchoEvent = ChatJson.decodeFromString(SocketEvent.serializer(), restEchoFrame.readText())
                assertTrue(restEchoEvent is SocketEvent.NewMessage)
                assertEquals("From REST!", restEchoEvent.message.content)

                aDone.complete(Unit)
            }

            bEventsJob.await()
        }
    }

    @Test
    fun `replies reactions editing and deletion persist and broadcast over websocket`() = testChatApp { tokenFor ->
        val tokenA = tokenFor(userA)
        val tokenB = tokenFor(userB)

        val createRes = client.post("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"DIRECT","participantIds":["$userB"]}""")
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val conv = ChatJson.decodeFromString<Conversation>(createRes.bodyAsText())

        // Create an initial image message (cannot be edited) and a text message to reply/edit/react/delete
        val imageMsgRes = client.post("/v1/conversations/${conv.id}/messages") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"/uploads/pic.jpg","type":"IMAGE"}""")
        }
        assertEquals(HttpStatusCode.Created, imageMsgRes.status)
        val imageMsg = ChatJson.decodeFromString<Message>(imageMsgRes.bodyAsText())

        val origMsgRes = client.post("/v1/conversations/${conv.id}/messages") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"Original message","type":"TEXT"}""")
        }
        assertEquals(HttpStatusCode.Created, origMsgRes.status)
        val origMsg = ChatJson.decodeFromString<Message>(origMsgRes.bodyAsText())

        val wsClientA = createClient { install(ClientWebSockets) }
        val wsClientB = createClient { install(ClientWebSockets) }

        val bothConnected = CompletableDeferred<Unit>()
        val aConnected = CompletableDeferred<Unit>()
        val bFinished = CompletableDeferred<Unit>()

        coroutineScope {
            val bJob = async {
                wsClientB.webSocket("/v1/chat/ws", request = {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                }) {
                    val connected = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(connected is SocketEvent.Connected)
                    bothConnected.complete(Unit)
                    aConnected.await()

                    // 1. Receive reply message sent via REST
                    val replyEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(replyEvent is SocketEvent.NewMessage)
                    assertEquals(origMsg.id, replyEvent.message.replyToMessageId)
                    assertEquals("Original message", replyEvent.message.replyTo?.content)
                    assertEquals("Alice", replyEvent.message.replyTo?.senderName)

                    // 2. Receive reply message sent via WebSocket
                    val wsReplyEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(wsReplyEvent is SocketEvent.NewMessage)
                    assertEquals(origMsg.id, wsReplyEvent.message.replyToMessageId)
                    assertEquals("Alice", wsReplyEvent.message.replyTo?.senderName)

                    // 3. Receive reaction update (added ❤️ by B)
                    val reactAddEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(reactAddEvent is SocketEvent.MessageReactionUpdated)
                    assertEquals(origMsg.id, reactAddEvent.messageId)
                    assertEquals(listOf(MessageReaction("❤️", listOf(userB))), reactAddEvent.reactions)

                    // 4. Receive reaction update (removed ❤️ by B)
                    val reactRemoveEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(reactRemoveEvent is SocketEvent.MessageReactionUpdated)
                    assertTrue(reactRemoveEvent.reactions.isEmpty())

                    // 5. Receive reaction update (added 👍 by A)
                    val reactAEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(reactAEvent is SocketEvent.MessageReactionUpdated)
                    assertEquals(listOf(MessageReaction("👍", listOf(userA))), reactAEvent.reactions)

                    // 6. Receive edit event
                    val editEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(editEvent is SocketEvent.MessageEdited)
                    assertEquals(origMsg.id, editEvent.message.id)
                    assertEquals("Edited message", editEvent.message.content)
                    assertNotNull(editEvent.message.editedAt)

                    // 7. Receive delete event
                    val deleteEvent = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    )
                    assertTrue(deleteEvent is SocketEvent.MessageDeleted)
                    assertEquals(conv.id, deleteEvent.conversationId)
                    assertEquals(origMsg.id, deleteEvent.messageId)

                    bFinished.complete(Unit)
                }
            }

            wsClientA.webSocket("/v1/chat/ws", request = {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
            }) {
                val connected = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(connected is SocketEvent.Connected)
                aConnected.complete(Unit)
                bothConnected.await()

                // 1. Send reply via REST (by B)
                val restReplyRes = client.post("/v1/conversations/${conv.id}/messages") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"Replying via REST","replyToMessageId":"${origMsg.id}"}""")
                }
                assertEquals(HttpStatusCode.Created, restReplyRes.status, restReplyRes.bodyAsText())
                val restReply = ChatJson.decodeFromString<Message>(restReplyRes.bodyAsText())
                assertEquals(origMsg.id, restReply.replyToMessageId)
                assertEquals("Original message", restReply.replyTo?.content)
                assertEquals("Alice", restReply.replyTo?.senderName)

                val aReplyEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aReplyEvent is SocketEvent.NewMessage)
                assertEquals("Alice", aReplyEvent.message.replyTo?.senderName)

                // Invalid replyToMessageId returns 404
                val missingReplyRes = client.post("/v1/conversations/${conv.id}/messages") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"Bad reply","replyToMessageId":"non-existent-id"}""")
                }
                assertEquals(HttpStatusCode.NotFound, missingReplyRes.status)

                // 2. Send reply via WebSocket (by A)
                send(
                    Frame.Text(
                        ChatJson.encodeToString(
                            SocketCommand.serializer(),
                            SocketCommand.SendMessage(
                                conversationId = conv.id,
                                content = "Replying via WS",
                                replyToMessageId = origMsg.id
                            )
                        )
                    )
                )
                val aWsReplyEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aWsReplyEvent is SocketEvent.NewMessage)
                assertEquals(origMsg.id, aWsReplyEvent.message.replyToMessageId)

                // 3. Toggle reaction ON via REST (by B)
                val reactOnRes = client.post("/v1/conversations/${conv.id}/messages/${origMsg.id}/reactions") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody("""{"emoji":"❤️"}""")
                }
                assertEquals(HttpStatusCode.OK, reactOnRes.status, reactOnRes.bodyAsText())
                val reactOnList = ChatJson.decodeFromString<List<MessageReaction>>(reactOnRes.bodyAsText())
                assertEquals(listOf(MessageReaction("❤️", listOf(userB))), reactOnList)

                val aReactOnEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aReactOnEvent is SocketEvent.MessageReactionUpdated)
                assertEquals(reactOnList, aReactOnEvent.reactions)

                // 4. Toggle same reaction OFF via REST (by B)
                val reactOffRes = client.post("/v1/conversations/${conv.id}/messages/${origMsg.id}/reactions") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody("""{"emoji":"❤️"}""")
                }
                assertEquals(HttpStatusCode.OK, reactOffRes.status)
                assertEquals(emptyList(), ChatJson.decodeFromString<List<MessageReaction>>(reactOffRes.bodyAsText()))

                val aReactOffEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aReactOffEvent is SocketEvent.MessageReactionUpdated)
                assertTrue(aReactOffEvent.reactions.isEmpty())

                // 5. Add 👍 reaction by A so we verify delete clears reactions too
                val reactARes = client.post("/v1/conversations/${conv.id}/messages/${origMsg.id}/reactions") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody("""{"emoji":"👍"}""")
                }
                assertEquals(HttpStatusCode.OK, reactARes.status)
                val aReactEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aReactEvent is SocketEvent.MessageReactionUpdated)

                // 6. Non-sender B cannot edit A's message -> 403 Forbidden
                val forbiddenEdit = client.patch("/v1/conversations/${conv.id}/messages/${origMsg.id}") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"Hacked"}""")
                }
                assertEquals(HttpStatusCode.Forbidden, forbiddenEdit.status)

                // Image message cannot be edited -> 400 Bad Request
                val nonTextEdit = client.patch("/v1/conversations/${conv.id}/messages/${imageMsg.id}") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"Cannot edit image"}""")
                }
                assertEquals(HttpStatusCode.BadRequest, nonTextEdit.status)

                // Sender A edits message -> 200 OK & broadcast
                val editRes = client.patch("/v1/conversations/${conv.id}/messages/${origMsg.id}") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"Edited message"}""")
                }
                assertEquals(HttpStatusCode.OK, editRes.status, editRes.bodyAsText())
                val editedMsg = ChatJson.decodeFromString<Message>(editRes.bodyAsText())
                assertEquals("Edited message", editedMsg.content)
                assertNotNull(editedMsg.editedAt)

                val aEditEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aEditEvent is SocketEvent.MessageEdited)
                assertEquals("Edited message", aEditEvent.message.content)

                // 7. Non-sender B cannot delete A's message -> 403 Forbidden
                val forbiddenDelete = client.delete("/v1/conversations/${conv.id}/messages/${origMsg.id}") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                }
                assertEquals(HttpStatusCode.Forbidden, forbiddenDelete.status)

                // Sender A deletes message -> 200 OK & broadcast
                val deleteRes = client.delete("/v1/conversations/${conv.id}/messages/${origMsg.id}") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                }
                assertEquals(HttpStatusCode.OK, deleteRes.status, deleteRes.bodyAsText())

                val aDeleteEvent = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )
                assertTrue(aDeleteEvent is SocketEvent.MessageDeleted)
                assertEquals(origMsg.id, aDeleteEvent.messageId)

                bFinished.await()
            }

            bJob.await()
        }

        // Verify persisted soft-delete state & cleared reactions on GET /messages
        val historyRes = client.get("/v1/conversations/${conv.id}/messages?limit=10") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
        }
        assertEquals(HttpStatusCode.OK, historyRes.status)
        val history = ChatJson.decodeFromString<ChatPage<Message>>(historyRes.bodyAsText())
        val fetchedOrig = history.data.first { it.id == origMsg.id }
        assertTrue(fetchedOrig.isDeleted)
        assertEquals("", fetchedOrig.content)
        assertTrue(fetchedOrig.reactions.isEmpty())

        val fetchedReply = history.data.first { it.content == "Replying via REST" }
        assertFalse(fetchedReply.isDeleted)
        assertEquals("", fetchedReply.replyTo?.content)

        // Cannot edit or react to deleted message
        val editDeleted = client.patch("/v1/conversations/${conv.id}/messages/${origMsg.id}") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"Resurrect"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, editDeleted.status)

        val reactDeleted = client.post("/v1/conversations/${conv.id}/messages/${origMsg.id}/reactions") {
            header(HttpHeaders.Authorization, "Bearer $tokenB")
            contentType(ContentType.Application.Json)
            setBody("""{"emoji":"😢"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, reactDeleted.status)
    }

    @Test
    fun `sharing images videos and audio enforces 100MB video cap and supports reactions and replies`() = testChatApp { tokenFor ->
        val tokenA = tokenFor(userA)
        val tokenB = tokenFor(userB)

        val createRes = client.post("/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"DIRECT","participantIds":["$userB"]}""")
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val conv = ChatJson.decodeFromString<Conversation>(createRes.bodyAsText())

        // Video exceeding 100 MB is rejected
        val oversizedVideoRes = client.post("/v1/conversations/${conv.id}/messages") {
            header(HttpHeaders.Authorization, "Bearer $tokenA")
            contentType(ContentType.Application.Json)
            setBody(
                """{"content":"Too big","type":"VIDEO","mediaUrl":"/uploads/$userA/chat/1/big.mp4","fileSizeBytes":${100L * 1024 * 1024 + 1}}"""
            )
        }
        assertEquals(HttpStatusCode.BadRequest, oversizedVideoRes.status)

        val wsClientA = createClient { install(ClientWebSockets) }
        val wsClientB = createClient { install(ClientWebSockets) }
        val bothConnected = CompletableDeferred<Unit>()
        val aConnected = CompletableDeferred<Unit>()
        val bFinished = CompletableDeferred<Unit>()

        coroutineScope {
            val bJob = async {
                wsClientB.webSocket("/v1/chat/ws", request = {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                }) {
                    assertTrue(
                        ChatJson.decodeFromString(
                            SocketEvent.serializer(),
                            (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                        ) is SocketEvent.Connected
                    )
                    bothConnected.complete(Unit)
                    aConnected.await()

                    // Receive IMAGE, VIDEO, AUDIO messages + 3 reaction events
                    val imgEv = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.NewMessage
                    assertEquals(MessageType.IMAGE, imgEv.message.type)
                    assertEquals("/uploads/$userA/chat/1/pic.jpg", imgEv.message.mediaUrl)

                    val vidEv = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.NewMessage
                    assertEquals(MessageType.VIDEO, vidEv.message.type)
                    assertEquals("Watch this!", vidEv.message.content)
                    assertEquals("/uploads/$userA/chat/1/clip.mp4", vidEv.message.mediaUrl)
                    assertEquals(50L * 1024 * 1024, vidEv.message.fileSizeBytes)

                    val audEv = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.NewMessage
                    assertEquals(MessageType.AUDIO, audEv.message.type)
                    assertEquals(8500L, audEv.message.durationMs)
                    assertEquals(vidEv.message.id, audEv.message.replyTo?.messageId)
                    assertEquals(MessageType.VIDEO, audEv.message.replyTo?.type)

                    // Receive reaction updates on IMAGE, VIDEO, AUDIO
                    val imgReact = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.MessageReactionUpdated
                    assertEquals(imgEv.message.id, imgReact.messageId)
                    assertEquals(listOf(MessageReaction("😍", listOf(userB))), imgReact.reactions)

                    val vidReact = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.MessageReactionUpdated
                    assertEquals(vidEv.message.id, vidReact.messageId)
                    assertEquals(listOf(MessageReaction("🔥", listOf(userB))), vidReact.reactions)

                    val audReact = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.MessageReactionUpdated
                    assertEquals(audEv.message.id, audReact.messageId)
                    assertEquals(listOf(MessageReaction("🎧", listOf(userA))), audReact.reactions)

                    bFinished.complete(Unit)
                }
            }

            wsClientA.webSocket("/v1/chat/ws", request = {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
            }) {
                assertTrue(
                    ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) is SocketEvent.Connected
                )
                aConnected.complete(Unit)
                bothConnected.await()

                // 1. Share IMAGE via REST (content holds /uploads/... path)
                val imgRes = client.post("/v1/conversations/${conv.id}/messages") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody("""{"content":"/uploads/$userA/chat/1/pic.jpg","type":"IMAGE","mimeType":"image/jpeg"}""")
                }
                assertEquals(HttpStatusCode.Created, imgRes.status, imgRes.bodyAsText())
                val imgMsg = ChatJson.decodeFromString<Message>(imgRes.bodyAsText())
                ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )

                // 2. Share VIDEO (50 MB <= 100 MB) via WebSocket with caption + mediaUrl
                send(
                    Frame.Text(
                        ChatJson.encodeToString(
                            SocketCommand.serializer(),
                            SocketCommand.SendMessage(
                                conversationId = conv.id,
                                content = "Watch this!",
                                messageType = MessageType.VIDEO,
                                mediaUrl = "/uploads/$userA/chat/1/clip.mp4",
                                thumbnailUrl = "/uploads/$userA/chat/1/thumb.jpg",
                                mimeType = "video/mp4",
                                fileSizeBytes = 50L * 1024 * 1024,
                                durationMs = 15_000L
                            )
                        )
                    )
                )
                val vidEv = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                ) as SocketEvent.NewMessage

                // 3. Share AUDIO replying to VIDEO via REST
                val audRes = client.post("/v1/conversations/${conv.id}/messages") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody(
                        """{"type":"AUDIO","mediaUrl":"/uploads/$userB/chat/1/voice.m4a","mimeType":"audio/mp4","durationMs":8500,"replyToMessageId":"${vidEv.message.id}"}"""
                    )
                }
                assertEquals(HttpStatusCode.Created, audRes.status, audRes.bodyAsText())
                val audMsg = ChatJson.decodeFromString<Message>(audRes.bodyAsText())
                ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )

                // 4. React to IMAGE (REST), VIDEO (REST), AUDIO (WebSocket)
                val imgReactRes = client.post("/v1/conversations/${conv.id}/messages/${imgMsg.id}/reactions") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody("""{"emoji":"😍"}""")
                }
                assertEquals(HttpStatusCode.OK, imgReactRes.status)
                ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )

                val vidReactRes = client.post("/v1/conversations/${conv.id}/messages/${vidEv.message.id}/reactions") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                    contentType(ContentType.Application.Json)
                    setBody("""{"emoji":"🔥"}""")
                }
                assertEquals(HttpStatusCode.OK, vidReactRes.status)
                ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                )

                send(
                    Frame.Text(
                        ChatJson.encodeToString(
                            SocketCommand.serializer(),
                            SocketCommand.ToggleReaction(conv.id, audMsg.id, "🎧")
                        )
                    )
                )
                val audReactEv = ChatJson.decodeFromString(
                    SocketEvent.serializer(),
                    (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                ) as SocketEvent.MessageReactionUpdated
                assertEquals(listOf(MessageReaction("🎧", listOf(userA))), audReactEv.reactions)

                bFinished.await()
            }

            bJob.await()
        }
    }

    @Test
    fun `e2ee x25519 aes-gcm encrypts chat messages and images end to end and blocks non-participants`() {
        val storedObjects = ConcurrentHashMap<String, ByteArray>()
        testChatApp(storedObjects = storedObjects) { tokenFor ->
            val tokenA = tokenFor(userA)
            val tokenB = tokenFor(userB)
            val tokenC = tokenFor(userC)

            val rng = SecureRandom()
            val b64 = Base64.getEncoder()
            val b64Dec = Base64.getDecoder()

            fun generateX25519() = KeyPairGenerator.getInstance("X25519").generateKeyPair()

            fun deriveAesKey(privateKey: PrivateKey, peerPubBase64: String): SecretKey {
                val peerPub = KeyFactory.getInstance("X25519")
                    .generatePublic(X509EncodedKeySpec(b64Dec.decode(peerPubBase64)))
                val agreement = KeyAgreement.getInstance("X25519")
                agreement.init(privateKey)
                agreement.doPhase(peerPub, true)
                val digest = MessageDigest.getInstance("SHA-256").digest(agreement.generateSecret())
                return SecretKeySpec(digest, "AES")
            }

            fun aesGcmEncrypt(key: SecretKey, plaintext: ByteArray): Pair<String, String> {
                val nonce = ByteArray(12).also { rng.nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
                val ct = cipher.doFinal(plaintext)
                return b64.encodeToString(ct) to b64.encodeToString(nonce)
            }

            fun aesGcmDecrypt(key: SecretKey, ciphertextB64: String, nonceB64: String): ByteArray {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, b64Dec.decode(nonceB64)))
                return cipher.doFinal(b64Dec.decode(ciphertextB64))
            }

            // 1. Alice and Bob generate X25519 device keypairs and register public keys on server
            val aliceKp = generateX25519()
            val bobKp = generateX25519()
            val alicePubB64 = b64.encodeToString(aliceKp.public.encoded)
            val bobPubB64 = b64.encodeToString(bobKp.public.encoded)

            val regA = client.put("/v1/chat/keys") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody("""{"deviceId":"alice-ios","publicKey":"$alicePubB64"}""")
            }
            assertEquals(HttpStatusCode.OK, regA.status, regA.bodyAsText())

            val regB = client.put("/v1/chat/keys") {
                header(HttpHeaders.Authorization, "Bearer $tokenB")
                contentType(ContentType.Application.Json)
                setBody("""{"deviceId":"bob-android","publicKey":"$bobPubB64"}""")
            }
            assertEquals(HttpStatusCode.OK, regB.status, regB.bodyAsText())

            // Batch lookup returns both Alice and Bob public keys
            val batchKeysRes = client.post("/v1/chat/keys/batch") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody("""{"userIds":["$userA","$userB"]}""")
            }
            assertEquals(HttpStatusCode.OK, batchKeysRes.status)
            val keys = ChatJson.decodeFromString<List<DevicePublicKey>>(batchKeysRes.bodyAsText())
            assertEquals(2, keys.size)

            // 2. Create DIRECT conversation
            val convRes = client.post("/v1/conversations") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody("""{"type":"DIRECT","participantIds":["$userB"]}""")
            }
            assertEquals(HttpStatusCode.Created, convRes.status)
            val conv = ChatJson.decodeFromString<Conversation>(convRes.bodyAsText())

            // 3. Alice encrypts an image on device and uploads ONLY encrypted bytes to /v1/conversations/{id}/media
            val rawImageBytes = "PNG_SECRET_IMAGE_PAYLOAD_123456789".toByteArray(Charsets.UTF_8)
            val mediaKeyBytes = ByteArray(32).also { rng.nextBytes(it) }
            val mediaKey = SecretKeySpec(mediaKeyBytes, "AES")
            val (encImageB64, mediaNonceB64) = aesGcmEncrypt(mediaKey, rawImageBytes)
            val encryptedBlobBytes = b64Dec.decode(encImageB64)
            assertFalse(encryptedBlobBytes.contentEquals(rawImageBytes))

            val uploadRes = client.submitFormWithBinaryData(
                url = "/v1/conversations/${conv.id}/media",
                formData = formData {
                    append(
                        key = "file",
                        value = encryptedBlobBytes,
                        headers = Headers.build {
                            append(HttpHeaders.ContentType, "application/octet-stream")
                            append(HttpHeaders.ContentDisposition, "filename=\"encrypted.enc\"")
                        }
                    )
                }
            ) {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
            }
            assertEquals(HttpStatusCode.Created, uploadRes.status, uploadRes.bodyAsText())
            val uploadedMedia = ChatJson.decodeFromString<ChatMediaUploadResponse>(uploadRes.bodyAsText())

            // Verify server storage holds encrypted bytes, NOT plaintext image bytes
            val storedEntry = storedObjects.values.single()
            assertContentEquals(encryptedBlobBytes, storedEntry)

            // Non-participant Charlie cannot upload or download chat media -> 403 Forbidden
            val charlieDownload = client.get(uploadedMedia.mediaUrl) {
                header(HttpHeaders.Authorization, "Bearer $tokenC")
            }
            assertEquals(HttpStatusCode.Forbidden, charlieDownload.status)

            // 4. Alice encrypts the message envelope (including mediaKey inside ciphertext!) using CEK wrapped for Alice & Bob
            val cekBytes = ByteArray(32).also { rng.nextBytes(it) }
            val cek = SecretKeySpec(cekBytes, "AES")
            val plaintextPayload = "Secret photo caption|mediaKey=${b64.encodeToString(mediaKeyBytes)}"
            val (msgCiphertext, msgNonce) = aesGcmEncrypt(cek, plaintextPayload.toByteArray(Charsets.UTF_8))

            fun wrapCekFor(recipientUserId: String, recipientDeviceId: String, recipientPubB64: String): EncryptedKeyEnvelope {
                val eph = generateX25519()
                val kek = deriveAesKey(eph.private, recipientPubB64)
                val (wrappedKey, keyNonce) = aesGcmEncrypt(kek, cekBytes)
                return EncryptedKeyEnvelope(
                    recipientUserId = recipientUserId,
                    recipientDeviceId = recipientDeviceId,
                    wrappedKey = wrappedKey,
                    ephemeralPublicKey = b64.encodeToString(eph.public.encoded),
                    keyNonce = keyNonce
                )
            }

            val envelopes = listOf(
                wrapCekFor(userA, "alice-ios", alicePubB64),
                wrapCekFor(userB, "bob-android", bobPubB64)
            )

            val wsClientA = createClient { install(ClientWebSockets) }
            val wsClientB = createClient { install(ClientWebSockets) }
            val bConnected = CompletableDeferred<Unit>()
            val aDone = CompletableDeferred<Unit>()
            var sentMsgId: String? = null

            coroutineScope {
                val bJob = async {
                    wsClientB.webSocket("/v1/chat/ws", request = {
                        header(HttpHeaders.Authorization, "Bearer $tokenB")
                    }) {
                        assertTrue(
                            ChatJson.decodeFromString(
                                SocketEvent.serializer(),
                                (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                            ) is SocketEvent.Connected
                        )
                        bConnected.complete(Unit)

                        // Bob receives encrypted image message over WebSocket
                        val ev = ChatJson.decodeFromString(
                            SocketEvent.serializer(),
                            (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                        ) as SocketEvent.NewMessage
                        val msg = ev.message
                        assertTrue(msg.isEncrypted)
                        assertEquals("", msg.content)
                        assertEquals(MessageType.IMAGE, msg.type)
                        assertEquals(uploadedMedia.mediaUrl, msg.mediaUrl)
                        assertEquals(mediaNonceB64, msg.mediaNonce)

                        // Bob unwraps CEK with Bob's X25519 private key & decrypts message
                        val bobEnv = msg.recipientKeys.first { it.recipientUserId == userB && it.recipientDeviceId == "bob-android" }
                        val bobKek = deriveAesKey(bobKp.private, bobEnv.ephemeralPublicKey!!)
                        val unwrappedCekBytes = aesGcmDecrypt(bobKek, bobEnv.wrappedKey, bobEnv.keyNonce!!)
                        val decryptedText = String(
                            aesGcmDecrypt(SecretKeySpec(unwrappedCekBytes, "AES"), msg.ciphertext!!, msg.nonce!!),
                            Charsets.UTF_8
                        )
                        assertEquals(plaintextPayload, decryptedText)

                        // Bob downloads encrypted media blob and decrypts original image bytes
                        val dlRes = client.get(msg.mediaUrl!!) {
                            header(HttpHeaders.Authorization, "Bearer $tokenB")
                        }
                        assertEquals(HttpStatusCode.OK, dlRes.status)
                        val downloadedEnc = dlRes.bodyAsBytes()
                        val extractedMediaKeyB64 = decryptedText.substringAfter("mediaKey=")
                        val decryptedImg = aesGcmDecrypt(
                            SecretKeySpec(b64Dec.decode(extractedMediaKeyB64), "AES"),
                            b64.encodeToString(downloadedEnc),
                            msg.mediaNonce!!
                        )
                        assertContentEquals(rawImageBytes, decryptedImg)

                        // Bob reacts to the encrypted image
                        val reactRes = client.post("/v1/conversations/${conv.id}/messages/${msg.id}/reactions") {
                            header(HttpHeaders.Authorization, "Bearer $tokenB")
                            contentType(ContentType.Application.Json)
                            setBody("""{"emoji":"🔒"}""")
                        }
                        assertEquals(HttpStatusCode.OK, reactRes.status)
                        val reactEv = ChatJson.decodeFromString(
                            SocketEvent.serializer(),
                            (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                        ) as SocketEvent.MessageReactionUpdated
                        assertEquals(listOf(MessageReaction("🔒", listOf(userB))), reactEv.reactions)

                        aDone.await()
                    }
                }

                wsClientA.webSocket("/v1/chat/ws", request = {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                }) {
                    assertTrue(
                        ChatJson.decodeFromString(
                            SocketEvent.serializer(),
                            (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                        ) is SocketEvent.Connected
                    )
                    bConnected.await()

                    // Send encrypted image message over WebSocket
                    send(
                        Frame.Text(
                            ChatJson.encodeToString(
                                SocketCommand.serializer(),
                                SocketCommand.SendMessage(
                                    conversationId = conv.id,
                                    content = "",
                                    messageType = MessageType.IMAGE,
                                    mediaUrl = uploadedMedia.mediaUrl,
                                    mimeType = "image/png",
                                    fileSizeBytes = uploadedMedia.sizeBytes,
                                    isEncrypted = true,
                                    senderDeviceId = "alice-ios",
                                    senderPublicKey = alicePubB64,
                                    ciphertext = msgCiphertext,
                                    nonce = msgNonce,
                                    recipientKeys = envelopes,
                                    mediaNonce = mediaNonceB64
                                )
                            )
                        )
                    )

                    val echoEv = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.NewMessage
                    sentMsgId = echoEv.message.id
                    assertTrue(echoEv.message.isEncrypted)
                    assertEquals("", echoEv.message.content)

                    // Wait for Bob's reaction event
                    val reactEv = ChatJson.decodeFromString(
                        SocketEvent.serializer(),
                        (withTimeout(5_000) { incoming.receive() as Frame.Text }).readText()
                    ) as SocketEvent.MessageReactionUpdated
                    assertEquals(sentMsgId, reactEv.messageId)

                    aDone.complete(Unit)
                }

                bJob.await()
            }

            // 5. Verify server DB never stores plaintext content
            val dbRowCount = org.jetbrains.exposed.sql.transactions.transaction {
                val row = MessageTable.selectAll().where { MessageTable.id eq sentMsgId!! }.single()
                assertEquals("", row[MessageTable.content])
                assertTrue(row[MessageTable.isEncrypted])
                assertNotEquals(plaintextPayload, row[MessageTable.ciphertext])
                MessageRecipientKeyTable.selectAll().where { MessageRecipientKeyTable.messageId eq sentMsgId!! }.count()
            }
            assertEquals(2L, dbRowCount)

            // 6. Send & edit an encrypted TEXT message (and verify plaintext edit on encrypted message is rejected)
            val (txtCt, txtNonce) = aesGcmEncrypt(cek, "Encrypted hello".toByteArray(Charsets.UTF_8))
            val encTextPayload = ChatJson.encodeToString(
                com.ranjan.chat.domain.model.SendMessageRequest.serializer(),
                com.ranjan.chat.domain.model.SendMessageRequest(
                    type = MessageType.TEXT,
                    isEncrypted = true,
                    senderDeviceId = "alice-ios",
                    senderPublicKey = alicePubB64,
                    ciphertext = txtCt,
                    nonce = txtNonce,
                    recipientKeys = envelopes
                )
            )
            val encTextRes = client.post("/v1/conversations/${conv.id}/messages") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody(encTextPayload)
            }
            assertEquals(HttpStatusCode.Created, encTextRes.status)
            val encTextMsg = ChatJson.decodeFromString<Message>(encTextRes.bodyAsText())

            // Unencrypted edit on an encrypted message is rejected
            val badPlainEdit = client.patch("/v1/conversations/${conv.id}/messages/${encTextMsg.id}") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody("""{"content":"Plaintext override"}""")
            }
            assertEquals(HttpStatusCode.BadRequest, badPlainEdit.status)

            // Encrypted edit succeeds
            val (editedCt, editedNonce) = aesGcmEncrypt(cek, "Encrypted edited".toByteArray(Charsets.UTF_8))
            val goodEncEdit = client.patch("/v1/conversations/${conv.id}/messages/${encTextMsg.id}") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
                contentType(ContentType.Application.Json)
                setBody(
                    ChatJson.encodeToString(
                        com.ranjan.chat.domain.model.EditMessageRequest.serializer(),
                        com.ranjan.chat.domain.model.EditMessageRequest(
                            isEncrypted = true,
                            senderDeviceId = "alice-ios",
                            senderPublicKey = alicePubB64,
                            ciphertext = editedCt,
                            nonce = editedNonce,
                            recipientKeys = envelopes
                        )
                    )
                )
            }
            assertEquals(HttpStatusCode.OK, goodEncEdit.status, goodEncEdit.bodyAsText())
            val editedMsg = ChatJson.decodeFromString<Message>(goodEncEdit.bodyAsText())
            assertEquals(editedCt, editedMsg.ciphertext)
            assertNotNull(editedMsg.editedAt)

            // Deleting encrypted message wipes ciphertext and recipient keys
            val delRes = client.delete("/v1/conversations/${conv.id}/messages/${encTextMsg.id}") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
            }
            assertEquals(HttpStatusCode.OK, delRes.status)
            val remainingKeys = org.jetbrains.exposed.sql.transactions.transaction {
                MessageRecipientKeyTable.selectAll().where { MessageRecipientKeyTable.messageId eq encTextMsg.id }.count()
            }
            assertEquals(0L, remainingKeys)

            // Revoke Alice's key -> no longer returned in GET /v1/chat/keys/{userId}
            val revokeRes = client.delete("/v1/chat/keys/alice-ios") {
                header(HttpHeaders.Authorization, "Bearer $tokenA")
            }
            assertEquals(HttpStatusCode.OK, revokeRes.status)
            val aliceKeysAfterRevoke = client.get("/v1/chat/keys/$userA") {
                header(HttpHeaders.Authorization, "Bearer $tokenB")
            }
            assertEquals("[]", aliceKeysAfterRevoke.bodyAsText().replace("\\s".toRegex(), ""))
        }
    }
}
