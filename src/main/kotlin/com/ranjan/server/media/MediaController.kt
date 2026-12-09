package com.ranjan.server.media

import com.ranjan.core.model.ErrorResponse
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.storage.stratus.StratusHttpException
import com.ranjan.core.util.TimeProvider
import com.ranjan.domain.auth.repository.UserRepository
import com.ranjan.domain.auth.services.SignupTokenService
import com.ranjan.server.common.extension.baseUrl
import com.ranjan.server.common.extension.getExtension
import com.ranjan.server.common.extension.userIdOrNull
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.io.FileNotFoundException

class MediaController(
    private val mediaStorageService: MediaStorageService,
    private val userRepository: UserRepository,
    private val timeProvider: TimeProvider,
    private val signupTokenService: SignupTokenService,
) {
    private val logger = LoggerFactory.getLogger(MediaController::class.java)

    suspend fun uploadMedia(call: ApplicationCall) {
        val userId = call.userIdOrNull()
        val type = call.request.queryParameters["type"]

        val postTimePrefix = timeProvider.nowMillis().toString()
        val subDir: String
        if (userId != null) {
            val user = userRepository.findById(userId)
            if (user == null) {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("User not found"))
                return
            }
            subDir = if (type == "profile_pic") {
                "${user.username}/profile_pic"
            } else {
                "${user.username}/posts/$postTimePrefix"
            }
        } else {
            val token = call.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
            val claims = token?.let { signupTokenService.parseSignupToken(it) }
            if (claims == null) {
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Login required to upload"))
                return
            }
            if (type != "profile_pic") {
                call.respond(
                    HttpStatusCode.Forbidden,
                    ErrorResponse("Signup token is only valid for profile picture upload")
                )
                return
            }
            val phoneClean = claims.phone.filter { it.isLetterOrDigit() }
            subDir = "signup/$phoneClean/profile_pic"
        }

        var fileName: String? = null
        var errorMessage: String? = null

        try {
            val multipart = call.receiveMultipart()
            multipart.forEachPart { part ->
                when (part) {
                    is PartData.FileItem -> {
                        try {
                            val ext = part.getExtension()
                            part.provider().toInputStream().use { stream ->
                                fileName = mediaStorageService.saveStream(stream, ext, subDir)
                            }
                        } catch (e: Exception) {
                            logger.error("Media upload FileItem failed for subDir={}", subDir, e)
                            errorMessage = e.message ?: "Upload failed"
                        } finally {
                            part.dispose()
                        }
                    }

                    else -> part.dispose()
                }
            }
        } catch (e: Exception) {
            logger.error("Media upload failed parsing multipart", e)
            errorMessage = e.message ?: "Invalid multipart request"
        }

        when {
            errorMessage != null -> {
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse(errorMessage)
                )
            }

            fileName == null -> {
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse("No file in request. Use multipart form field 'file'.")
                )
            }

            else -> {
                val url = mediaStorageService.getUrlForFile(call.baseUrl(), subDir, fileName)
                call.respond(HttpStatusCode.Created, UploadResponse(url))
            }
        }
    }

    suspend fun serveMedia(call: ApplicationCall) {
        val segments = call.parameters.getAll("path").orEmpty()
        if (segments.isEmpty() || segments.any { it.isBlank() || it == "." || it == ".." || it.contains('\\') }) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid media path"))
            return
        }
        val objectKey = segments.joinToString("/")
        val etag = "\"$objectKey\""

        try {
            when (val result = mediaStorageService.fetchObject(objectKey)) {
                is MediaFetchResult.Redirect -> {
                    call.response.header(HttpHeaders.CacheControl, "public, max-age=${result.maxAgeSeconds}")
                    call.respondRedirect(result.url, permanent = false)
                }

                is MediaFetchResult.Bytes -> {
                    if (call.request.header(HttpHeaders.IfNoneMatch) == etag) {
                        call.respond(HttpStatusCode.NotModified)
                        return
                    }
                    call.response.header(HttpHeaders.ETag, etag)
                    call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
                    call.respondBytes(
                        bytes = result.bytes,
                        contentType = ContentType.parse(result.contentType)
                    )
                }
            }
        } catch (e: StratusHttpException) {
            if (e.status == HttpStatusCode.NotFound) {
                call.respond(HttpStatusCode.NotFound, ErrorResponse("Media not found"))
            } else {
                logger.error("Failed to fetch media from Stratus for key={}", objectKey, e)
                call.respond(HttpStatusCode.BadGateway, ErrorResponse("Failed to fetch media"))
            }
        } catch (_: FileNotFoundException) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse("Media not found"))
        } catch (e: Exception) {
            logger.error("Failed to serve media for key={}", objectKey, e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to fetch media"))
        }
    }
}

@Serializable
private data class UploadResponse(val url: String)
