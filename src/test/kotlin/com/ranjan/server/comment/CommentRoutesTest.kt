package com.ranjan.server.comment

import com.ranjan.core.config.DatabaseConfig
import com.ranjan.core.config.JwtConfig
import com.ranjan.core.db.DatabaseFactory
import com.ranjan.core.plugin.configureExceptionHandling
import com.ranjan.core.plugin.configureSecurity
import com.ranjan.core.plugin.configureSerialization
import com.ranjan.core.util.TimeProvider
import com.ranjan.data.auth.model.UserTable
import com.ranjan.data.auth.service.JwtAuthTokenService
import com.ranjan.data.comment.repository.CommentRepositoryImpl
import com.ranjan.data.sources.db.SchemaInitializer
import com.ranjan.domain.comment.model.CommentResponse
import com.ranjan.domain.comment.repository.CommentRepository
import com.ranjan.domain.comment.usecase.CreateCommentUseCase
import com.ranjan.domain.comment.usecase.DeleteCommentUseCase
import com.ranjan.domain.comment.usecase.GetCommentsUseCase
import com.ranjan.domain.comment.usecase.ToggleCommentLikeUseCase
import com.ranjan.domain.comment.usecase.UpdateCommentUseCase
import com.ranjan.domain.common.model.PaginationResult
import com.ranjan.domain.common.model.User
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.install
import io.ktor.server.testing.testApplication
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class CommentRoutesTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val testUser = User(
        userId = UUID.fromString("11111111-1111-1111-1111-111111111111"),
        name = "Ranjan",
        username = "ranjan"
    )

    private fun testCommentApp(
        block: suspend io.ktor.server.testing.ApplicationTestBuilder.(accessToken: String) -> Unit
    ) = testApplication {
        val dbName = "comment_test_${UUID.randomUUID()}"
        val db = DatabaseFactory.connect(
            DatabaseConfig(
                url = "jdbc:h2:mem:$dbName;DB_CLOSE_DELAY=-1",
                user = "sa",
                password = "",
                maxPoolSize = 2
            )
        )
        SchemaInitializer.init(db)
        transaction(db) {
            UserTable.insert {
                it[userId] = testUser.userId
                it[name] = testUser.name
                it[username] = testUser.username
                it[phone] = "+919999999999"
            }
        }

        val jwtConfig = JwtConfig(
            secret = "test-secret-key-that-is-at-least-32-characters",
            issuer = "somiq-server",
            audience = "somiq-app",
            signupAudience = "somiq-signup",
            accessTokenLifetime = 1.hours,
            refreshTokenLifetime = 7.days,
            signupTokenLifetime = 30.minutes
        )
        val timeProvider = object : TimeProvider {
            private var counter = System.currentTimeMillis()
            override fun nowMillis() = ++counter
            override fun now() = Instant.fromEpochMilliseconds(nowMillis())
        }
        val authTokenService = JwtAuthTokenService(timeProvider, jwtConfig)

        application {
            configureSerialization()
            configureSecurity(jwtConfig)
            install(Koin) {
                modules(
                    module {
                        single<Database> { db }
                        single<TimeProvider> { timeProvider }
                        single<CommentRepository> { CommentRepositoryImpl(get(), get()) }
                        factory { CreateCommentUseCase(get()) }
                        factory { GetCommentsUseCase(get()) }
                        factory { UpdateCommentUseCase(get()) }
                        factory { DeleteCommentUseCase(get()) }
                        factory { ToggleCommentLikeUseCase(get()) }
                        single { CommentController(get(), get(), get(), get(), get()) }
                    }
                )
            }
            commentRoutes()
            configureExceptionHandling()
        }

        block(authTokenService.createToken(testUser, "device-1").accessToken)
    }

    @Test
    fun `create fetch reply like update and delete post comments`() = testCommentApp { token ->
        // 1. Create top-level comment
        val createRes = client.post("/v1/comments?postId=post-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"Nice post!"}""")
        }
        assertEquals(HttpStatusCode.Created, createRes.status, createRes.bodyAsText())
        val created = json.decodeFromString<CommentResponse>(createRes.bodyAsText())
        assertEquals("Nice post!", created.content)
        assertEquals(0L, created.repliesCount)

        // 2. Fetch comments without auth (public)
        val fetchRes = client.get("/v1/comments?postId=post-1&limit=20&after=")
        assertEquals(HttpStatusCode.OK, fetchRes.status, fetchRes.bodyAsText())
        val page = json.decodeFromString<PaginationResult<CommentResponse>>(fetchRes.bodyAsText())
        assertEquals(1, page.data.size)
        assertFalse(page.data.first().isLiked)

        // 3. Create reply with parentCommentId
        val replyRes = client.post("/v1/comments?postId=post-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"Thanks!","parentCommentId":"${created.commentId}"}""")
        }
        assertEquals(HttpStatusCode.Created, replyRes.status, replyRes.bodyAsText())
        val reply = json.decodeFromString<CommentResponse>(replyRes.bodyAsText())
        assertEquals(created.commentId, reply.parentCommentId)

        // 4. Fetch replies
        val repliesRes = client.get("/v1/comments?postId=post-1&parentCommentId=${created.commentId}")
        assertEquals(HttpStatusCode.OK, repliesRes.status, repliesRes.bodyAsText())
        val repliesPage = json.decodeFromString<PaginationResult<CommentResponse>>(repliesRes.bodyAsText())
        assertEquals(1, repliesPage.data.size)
        assertEquals(created.commentId, repliesPage.data.first().parentCommentId)

        // 5. Like comment and verify authenticated GET reflects isLiked and repliesCount
        val likeRes = client.post("/v1/comments/${created.commentId}/like") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, likeRes.status, likeRes.bodyAsText())
        val liked = json.decodeFromString<CommentResponse>(likeRes.bodyAsText())
        assertTrue(liked.isLiked)
        assertEquals(1L, liked.likesCount)
        assertEquals(1L, liked.repliesCount)

        val authFetchRes = client.get("/v1/comments?postId=post-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, authFetchRes.status, authFetchRes.bodyAsText())
        val authPage = json.decodeFromString<PaginationResult<CommentResponse>>(authFetchRes.bodyAsText())
        assertTrue(authPage.data.first().isLiked)
        assertEquals(1L, authPage.data.first().repliesCount)

        // 6. Update comment
        val updateRes = client.put("/v1/comments/${created.commentId}") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"Edited post comment"}""")
        }
        assertEquals(HttpStatusCode.OK, updateRes.status, updateRes.bodyAsText())
        val updated = json.decodeFromString<CommentResponse>(updateRes.bodyAsText())
        assertEquals("Edited post comment", updated.content)

        // 7. Delete comment
        val deleteRes = client.delete("/v1/comments/${created.commentId}") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, deleteRes.status, deleteRes.bodyAsText())

        val afterDeleteRes = client.get("/v1/comments?postId=post-1")
        assertEquals(HttpStatusCode.OK, afterDeleteRes.status)
        val afterDeletePage = json.decodeFromString<PaginationResult<CommentResponse>>(afterDeleteRes.bodyAsText())
        assertEquals(0, afterDeletePage.data.size)
    }

    @Test
    fun `create comment supports body postId reelId and ignores blank query params`() = testCommentApp { token ->
        val bodyReelRes = client.post("/v1/comments") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"Nice reel!","reelId":"reel-1"}""")
        }
        assertEquals(HttpStatusCode.Created, bodyReelRes.status, bodyReelRes.bodyAsText())

        val fetchWithBlankPostId = client.get("/v1/comments?postId=&reelId=reel-1&parentCommentId=")
        assertEquals(HttpStatusCode.OK, fetchWithBlankPostId.status, fetchWithBlankPostId.bodyAsText())
        val page = json.decodeFromString<PaginationResult<CommentResponse>>(fetchWithBlankPostId.bodyAsText())
        assertEquals(1, page.data.size)
        assertEquals("Nice reel!", page.data.first().content)
    }

    @Test
    fun `validation and not found errors return expected status codes`() = testCommentApp { token ->
        val missingIdFetch = client.get("/v1/comments")
        assertEquals(HttpStatusCode.BadRequest, missingIdFetch.status)

        val blankIdFetch = client.get("/v1/comments?postId=&reelId=")
        assertEquals(HttpStatusCode.BadRequest, blankIdFetch.status)

        val missingIdCreate = client.post("/v1/comments") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"No target"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, missingIdCreate.status)

        val emptyContentCreate = client.post("/v1/comments?postId=post-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"content":"   "}""")
        }
        assertEquals(HttpStatusCode.BadRequest, emptyContentCreate.status)

        val likeMissingComment = client.post("/v1/comments/non-existent/like") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.NotFound, likeMissingComment.status)
    }
}
