package com.ranjan.server.media

import com.ranjan.core.config.JwtConfig
import com.ranjan.core.config.StorageConfig
import com.ranjan.core.plugin.configureSecurity
import com.ranjan.core.plugin.configureSerialization
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.storage.stratus.StratusHttpException
import com.ranjan.core.util.TimeProvider
import com.ranjan.data.auth.service.JwtSignupTokenService
import com.ranjan.domain.auth.repository.UserRepository
import com.ranjan.domain.auth.services.SignupTokenService
import com.ranjan.domain.common.model.User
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
import kotlinx.datetime.Instant
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin
import java.io.InputStream
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class MediaRoutesTest {

    private fun testAppWithStorage(
        fetchHandler: suspend (String) -> MediaFetchResult,
        block: suspend io.ktor.server.testing.ApplicationTestBuilder.(signupToken: String) -> Unit
    ) = testApplication {
        val storageService = object : MediaStorageService {
            override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String) = "x.jpg"
            override suspend fun saveBytes(bytes: ByteArray, subDir: String) = "x.jpg"
            override suspend fun getFileBytes(subDir: String, fileName: String) = ByteArray(0)
            override suspend fun fetchObject(objectKey: String) = fetchHandler(objectKey)
            override fun getUrlForFile(baseUrl: String, subDir: String, fileName: String) = "$baseUrl/uploads/$subDir/$fileName"
            override fun getUrlForRelativePath(baseUrl: String, relativePath: String) = relativePath
        }
        val userRepo = object : UserRepository {
            override suspend fun findByEmail(email: String): User? = null
            override suspend fun findByPhone(phone: String): User? = null
            override suspend fun findById(userId: UUID): User? = null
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
                            MediaController(
                                mediaStorageService = storageService,
                                userRepository = userRepo,
                                timeProvider = timeProvider,
                                signupTokenService = signupService
                            )
                        }
                    }
                )
            }
            mediaRoutes()
        }

        block(signupService.createSignupToken("+919999999999", "desktop-1"))
    }

    @Test
    fun `GET uploads redirects to Stratus presigned URL with cache headers`() = testAppWithStorage(
        fetchHandler = { key ->
            assertEquals("ranjan/posts/123/photo.jpg", key)
            MediaFetchResult.Redirect(
                url = "https://somiq-uploads-development.zohostratus.in/_signed/ranjan/posts/123/photo.jpg?stsSignature=ok",
                maxAgeSeconds = 2700
            )
        }
    ) {
        val noRedirectClient = createClient { followRedirects = false }
        val response = noRedirectClient.get("/uploads/ranjan/posts/123/photo.jpg")

        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals(
            "https://somiq-uploads-development.zohostratus.in/_signed/ranjan/posts/123/photo.jpg?stsSignature=ok",
            response.headers[HttpHeaders.Location]
        )
        assertEquals("public, max-age=2700", response.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun `GET uploads streams bytes with ETag and supports 304 Not Modified`() = testAppWithStorage(
        fetchHandler = { MediaFetchResult.Bytes(byteArrayOf(1, 2, 3), "image/jpeg") }
    ) {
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
    ) {
        val response = client.get("/uploads/missing.jpg")
        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `GET uploads rejects path traversal`() = testAppWithStorage(
        fetchHandler = { MediaFetchResult.Bytes(ByteArray(0), "image/jpeg") }
    ) {
        val response = client.get("/uploads/%2e%2e/secret.txt")
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun `POST media upload with signup token succeeds for profile_pic and rejects without type`() = testAppWithStorage(
        fetchHandler = { MediaFetchResult.Bytes(ByteArray(0), "image/jpeg") }
    ) { signupToken ->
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

        val created = client.submitFormWithBinaryData(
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
        assertEquals(HttpStatusCode.Created, created.status)
        val body = created.bodyAsText()
        assert(body.contains("/uploads/signup/919999999999/profile_pic/x.jpg"))
    }
}
