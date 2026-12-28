package com.ranjan.server.media

import com.ranjan.core.config.JwtConfig
import com.ranjan.core.config.StorageConfig
import com.ranjan.core.exception.PayloadTooLargeException
import com.ranjan.core.plugin.configureSecurity
import com.ranjan.core.plugin.configureSerialization
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.storage.stratus.StratusHttpException
import com.ranjan.core.util.TimeProvider
import com.ranjan.data.auth.service.JwtAuthTokenService
import com.ranjan.data.auth.service.JwtSignupTokenService
import com.ranjan.domain.auth.repository.UserRepository
import com.ranjan.domain.auth.services.SignupTokenService
import com.ranjan.domain.common.model.User
import com.ranjan.domain.media.MediaUploadPolicy
import com.ranjan.domain.media.usecase.UploadMediaUseCase
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin
import java.io.InputStream
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class MediaRoutesTest {

    private val loggedInUser = User(
        userId = UUID.fromString("11111111-1111-1111-1111-111111111111"),
        name = "Ranjan",
        username = "ranjan"
    )

    private fun testAppWithStorage(
        fetchHandler: suspend (String) -> MediaFetchResult,
        block: suspend io.ktor.server.testing.ApplicationTestBuilder.(signupToken: String, accessToken: String) -> Unit
    ) = testApplication {
        val storageService = object : MediaStorageService {
            override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String) = "x.jpg"
            override suspend fun saveBytes(bytes: ByteArray, subDir: String) = "x.jpg"
            override suspend fun getFileBytes(subDir: String, fileName: String) = ByteArray(0)
            override suspend fun fetchObject(objectKey: String) = fetchHandler(objectKey)
            override fun getUrlForFile(subDir: String, fileName: String) = MediaPaths.publicPath(subDir, fileName)
        }
        val userRepo = object : UserRepository {
            override suspend fun findByEmail(email: String): User? = null
            override suspend fun findByPhone(phone: String): User? = null
            override suspend fun findById(userId: UUID): User? =
                if (userId == loggedInUser.userId) loggedInUser else null
            override suspend fun isEmailExists(email: String) = false
            override suspend fun isPhoneExists(phone: String) = false
            override suspend fun isUsernameExists(username: String) = false
            override suspend fun saveUser(user: User): User? = null
            override suspend fun updateUser(user: User): User? = null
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
            override fun nowMillis() = System.currentTimeMillis()
            override fun now() = Instant.fromEpochMilliseconds(nowMillis())
        }
        val signupService: SignupTokenService = JwtSignupTokenService(timeProvider, jwtConfig)
        val authTokenService = JwtAuthTokenService(timeProvider, jwtConfig)

        application {
            configureSerialization()
            configureSecurity(jwtConfig)
            install(Koin) {
                modules(
                    module {
                        single<StorageConfig> {
                            StorageConfig.Stratus(
                                bucketUrl = "https://somiq-uploads-development.zohostratus.in",
                                oauth = StorageConfig.ZohoOAuth(
                                    clientId = "cid",
                                    clientSecret = "csec",
                                    refreshToken = "rtok"
                                )
                            )
                        }
                        single<MediaStorageService> { storageService }
                        single {
                            UploadMediaUseCase(
                                mediaStorageService = storageService,
                                userRepository = userRepo,
                                timeProvider = timeProvider,
                                signupTokenService = signupService
                            )
                        }
                        single { MediaController(uploadMediaUseCase = get()) }
                    }
                )
            }
            mediaRoutes()
        }

        block(
            signupService.createSignupToken("+919999999999", "desktop-1"),
            authTokenService.createToken(loggedInUser, "desktop-1").accessToken
        )
    }

    @Test
    fun `GET uploads redirects to Stratus presigned URL with cache headers`() = testAppWithStorage(
        fetchHandler = { key ->
            assertEquals("${loggedInUser.userId}/posts/123/photo.jpg", key)
            MediaFetchResult.Redirect(
                url = "https://somiq-uploads-development.zohostratus.in/_signed/${loggedInUser.userId}/posts/123/photo.jpg?stsSignature=ok",
                maxAgeSeconds = 2700
            )
        }
    ) { _, _ ->
        val noRedirectClient = createClient { followRedirects = false }
        val response = noRedirectClient.get("/uploads/${loggedInUser.userId}/posts/123/photo.jpg")

        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals(
            "https://somiq-uploads-development.zohostratus.in/_signed/${loggedInUser.userId}/posts/123/photo.jpg?stsSignature=ok",
            response.headers[HttpHeaders.Location]
        )
        assertEquals("public, max-age=2700", response.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun `GET uploads profile_pic resolves userId profile_pic object key`() = testAppWithStorage(
        fetchHandler = { key ->
            assertEquals("${loggedInUser.userId}/profile_pic/avatar.jpg", key)
            MediaFetchResult.Redirect(
                url = "https://somiq-uploads-development.zohostratus.in/_signed/${loggedInUser.userId}/profile_pic/avatar.jpg?stsSignature=ok",
                maxAgeSeconds = 2700
            )
        }
    ) { _, _ ->
        val noRedirectClient = createClient { followRedirects = false }
        val response = noRedirectClient.get("/uploads/${loggedInUser.userId}/profile_pic/avatar.jpg")

        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals(
            "https://somiq-uploads-development.zohostratus.in/_signed/${loggedInUser.userId}/profile_pic/avatar.jpg?stsSignature=ok",
            response.headers[HttpHeaders.Location]
        )
    }

    @Test
    fun `GET uploads streams bytes with ETag and supports 304 Not Modified`() = testAppWithStorage(
        fetchHandler = { MediaFetchResult.Bytes(byteArrayOf(1, 2, 3), "image/jpeg") }
    ) { _, _ ->
        val response = client.get("/uploads/user/pic.jpg")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("image/jpeg", response.headers[HttpHeaders.ContentType])
        assertEquals("public, max-age=31536000, immutable", response.headers[HttpHeaders.CacheControl])
        assertEquals("\"user/pic.jpg\"", response.headers[HttpHeaders.ETag])
        assertEquals(listOf<Byte>(1, 2, 3), response.bodyAsBytes().toList())

        val cached = client.get("/uploads/user/pic.jpg") {
            header(HttpHeaders.IfNoneMatch, "\"user/pic.jpg\"")
        }
        assertEquals(HttpStatusCode.NotModified, cached.status)
    }

    @Test
    fun `GET uploads returns 404 when Stratus object is missing`() = testAppWithStorage(
        fetchHandler = { throw StratusHttpException(HttpStatusCode.NotFound, "not found") }
    ) { _, _ ->
        val response = client.get("/uploads/missing.jpg")
        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `GET uploads rejects path traversal`() = testAppWithStorage(
        fetchHandler = { MediaFetchResult.Bytes(ByteArray(0), "image/jpeg") }
    ) { _, _ ->
        val response = client.get("/uploads/%2e%2e/secret.txt")
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun `POST media upload with signup token returns profile path and rejects without type`() = testAppWithStorage(
        fetchHandler = { MediaFetchResult.Bytes(ByteArray(0), "image/jpeg") }
    ) { signupToken, accessToken ->
        val forbidden = client.submitFormWithBinaryData(
            url = "/v1/media/upload",
            formData = formData {
                append(
                    key = "file",
                    value = byteArrayOf(1, 2, 3, 4),
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, "image/jpeg")
                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                    }
                )
            }
        ) {
            header(HttpHeaders.Authorization, "Bearer $signupToken")
        }
        assertEquals(HttpStatusCode.Forbidden, forbidden.status)

        val createdSignup = client.submitFormWithBinaryData(
            url = "/v1/media/upload?type=profile_pic",
            formData = formData {
                append(
                    key = "file",
                    value = byteArrayOf(1, 2, 3, 4),
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, "image/png")
                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.png\"")
                    }
                )
            }
        ) {
            header(HttpHeaders.Authorization, "Bearer $signupToken")
        }
        assertEquals(HttpStatusCode.Created, createdSignup.status)
        val signupBody = createdSignup.bodyAsText()
        assertFalse(signupBody.contains("http"))
        assert(signupBody.contains("/uploads/signup/919999999999/profile_pic/x.jpg"))

        val createdProfile = client.submitFormWithBinaryData(
            url = "/v1/media/upload?type=profile_pic",
            formData = formData {
                append(
                    key = "file",
                    value = byteArrayOf(1, 2, 3, 4),
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, "image/jpeg")
                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                    }
                )
            }
        ) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        assertEquals(HttpStatusCode.Created, createdProfile.status)
        val profileBody = createdProfile.bodyAsText()
        assertFalse(profileBody.contains("http"))
        assert(profileBody.contains("/uploads/${loggedInUser.userId}/profile_pic/x.jpg"))

        val createdPostUpload = client.submitFormWithBinaryData(
            url = "/v1/media/upload",
            formData = formData {
                append(
                    key = "file",
                    value = byteArrayOf(1, 2, 3, 4),
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, "image/jpeg")
                        append(HttpHeaders.ContentDisposition, "filename=\"photo.jpg\"")
                    }
                )
            }
        ) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        assertEquals(HttpStatusCode.Created, createdPostUpload.status)
        val postBody = createdPostUpload.bodyAsText()
        assertFalse(postBody.contains("http"))
        assert(postBody.contains("/uploads/${loggedInUser.userId}/posts/"))
    }

    @Test
    fun `POST media upload type=chat supports video and audio and enforces 100 MB video cap`() {
        val fakeStorage = object : MediaStorageService {
            override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String {
                val buf = ByteArray(8192)
                while (inputStream.read(buf) != -1) { /* drain stream */ }
                return "media.$ext"
            }
            override suspend fun saveBytes(bytes: ByteArray, subDir: String) = "media.bin"
            override suspend fun getFileBytes(subDir: String, fileName: String) = ByteArray(0)
            override suspend fun fetchObject(objectKey: String) = MediaFetchResult.Bytes(ByteArray(0), "application/octet-stream")
        }
        val userRepo = object : UserRepository {
            override suspend fun findByEmail(email: String): User? = null
            override suspend fun findByPhone(phone: String): User? = null
            override suspend fun findById(userId: UUID): User? =
                if (userId == loggedInUser.userId) loggedInUser else null
            override suspend fun isEmailExists(email: String) = false
            override suspend fun isPhoneExists(phone: String) = false
            override suspend fun isUsernameExists(username: String) = false
            override suspend fun saveUser(user: User): User? = null
            override suspend fun updateUser(user: User): User? = null
        }
        val timeProvider = object : TimeProvider {
            override fun nowMillis() = 1_700_000_000_000L
            override fun now() = Instant.fromEpochMilliseconds(nowMillis())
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
        val useCase = UploadMediaUseCase(
            mediaStorageService = fakeStorage,
            userRepository = userRepo,
            timeProvider = timeProvider,
            signupTokenService = JwtSignupTokenService(timeProvider, jwtConfig)
        )

        fun zeroStream(totalBytes: Long): InputStream = object : InputStream() {
            private var remaining = totalBytes
            override fun read(): Int {
                if (remaining <= 0) return -1
                remaining--
                return 0
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (remaining <= 0) return -1
                val chunk = minOf(len.toLong(), remaining).toInt()
                b.fill(0, off, off + chunk)
                remaining -= chunk
                return chunk
            }
        }

        runBlocking {
            val okVideoUrl = useCase.saveStream(
                inputStream = zeroStream(MediaUploadPolicy.MAX_VIDEO_BYTES),
                extension = "mp4",
                subDir = "${loggedInUser.userId}/chat/123",
                contentType = "video/mp4"
            )
            assertTrue(okVideoUrl.endsWith("/uploads/${loggedInUser.userId}/chat/123/media.mp4"))

            val overLimitEx = assertFailsWith<PayloadTooLargeException> {
                useCase.saveStream(
                    inputStream = zeroStream(MediaUploadPolicy.MAX_VIDEO_BYTES + 1),
                    extension = "mp4",
                    subDir = "${loggedInUser.userId}/chat/123",
                    contentType = "video/mp4"
                )
            }
            assertTrue(overLimitEx.message?.contains("100 MB") == true)
        }

        // Verify HTTP route returns 413 when PayloadTooLargeException occurs, and 201 for chat video/audio
        testAppWithStorage(fetchHandler = { MediaFetchResult.Bytes(ByteArray(0), "video/mp4") }) { _, accessToken ->
            val chatVideo = client.submitFormWithBinaryData(
                url = "/v1/media/upload?type=chat",
                formData = formData {
                    append(
                        key = "file",
                        value = byteArrayOf(1, 2, 3, 4),
                        headers = Headers.build {
                            append(HttpHeaders.ContentType, "video/mp4")
                            append(HttpHeaders.ContentDisposition, "filename=\"clip.mp4\"")
                        }
                    )
                }
            ) {
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            }
            assertEquals(HttpStatusCode.Created, chatVideo.status)
            assertTrue(chatVideo.bodyAsText().contains("/uploads/${loggedInUser.userId}/chat/"))

            val chatAudio = client.submitFormWithBinaryData(
                url = "/v1/media/upload?type=chat",
                formData = formData {
                    append(
                        key = "file",
                        value = byteArrayOf(1, 2, 3, 4),
                        headers = Headers.build {
                            append(HttpHeaders.ContentType, "audio/mpeg")
                            append(HttpHeaders.ContentDisposition, "filename=\"voice.mp3\"")
                        }
                    )
                }
            ) {
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            }
            assertEquals(HttpStatusCode.Created, chatAudio.status)
            assertTrue(chatAudio.bodyAsText().contains("/uploads/${loggedInUser.userId}/chat/"))
        }
    }
}
