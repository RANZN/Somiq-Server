package com.ranjan.server.media

import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.PayloadTooLargeException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.UnauthorizedException
import com.ranjan.core.model.ErrorResponse
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.stratus.StratusHttpException
import com.ranjan.domain.media.MediaUploadPolicy
import com.ranjan.domain.media.model.UploadResponse
import com.ranjan.domain.media.usecase.UploadMediaUseCase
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
import org.slf4j.LoggerFactory
import java.io.FileNotFoundException

class MediaController(
    private val uploadMediaUseCase: UploadMediaUseCase,
) {
    private val logger = LoggerFactory.getLogger(MediaController::class.java)

    suspend fun uploadMedia(call: ApplicationCall) {
        val userId = call.userIdOrNull()
        val type = call.request.queryParameters["type"]
        val signupToken = call.request.header("Authorization")?.removePrefix("Bearer ")?.trim()

        val subDir = try {
            uploadMediaUseCase.resolveUploadSubDir(
                userId = userId,
                signupToken = signupToken,
                type = type
            )
        } catch (_: UnauthorizedException) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Login required to upload"))
            return
        } catch (e: ForbiddenException) {
            call.respond(HttpStatusCode.Forbidden, ErrorResponse(e.message ?: "Forbidden"))
            return
        } catch (e: ResourceNotFoundException) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse(e.message ?: "User not found"))
            return
        }

        var uploadedUrl: String? = null
        var errorMessage: String? = null
        var tooLargeMessage: String? = null

        try {
            val multipart = call.receiveMultipart(formFieldLimit = MediaUploadPolicy.MAX_VIDEO_BYTES)
            multipart.forEachPart { part ->
                when (part) {
                    is PartData.FileItem -> {
                        try {
                            val ext = part.getExtension()
                            val partContentType = part.contentType?.let { "${it.contentType}/${it.contentSubtype}" }
                            part.provider().toInputStream().use { stream ->
                                uploadedUrl = uploadMediaUseCase.saveStream(stream, ext, subDir, partContentType)
                            }
                        } catch (e: PayloadTooLargeException) {
                            tooLargeMessage = e.message ?: "File exceeds maximum allowed size"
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
            tooLargeMessage != null -> {
                call.respond(
                    HttpStatusCode.PayloadTooLarge,
                    ErrorResponse(tooLargeMessage)
                )
            }

            errorMessage != null -> {
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse(errorMessage)
                )
            }

            uploadedUrl == null -> {
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse("No file in request. Use multipart form field 'file'.")
                )
            }

            else -> {
                call.respond(HttpStatusCode.Created, UploadResponse(uploadedUrl))
            }
        }
    }

    suspend fun serveMedia(call: ApplicationCall) {
        val segments = call.parameters.getAll("path").orEmpty()
        if (segments.isEmpty() || segments.any { it.isBlank() || it == "." || it == ".." || it.contains('\\') }) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid media path"))
            return
        }
        if (segments.firstOrNull() == "private-chat") {
            call.respond(HttpStatusCode.Forbidden, ErrorResponse("Use conversation media endpoint for chat media"))
            return
        }
        val objectKey = MediaPaths.objectKey("", segments.joinToString("/"))
        val etag = "\"$objectKey\""

        try {
            when (val result = uploadMediaUseCase.fetchMedia(objectKey)) {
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
