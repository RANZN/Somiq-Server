package com.ranjan.chat.api

import com.ranjan.chat.domain.model.ChatMediaUploadResponse
import com.ranjan.chat.domain.usecase.DownloadEncryptedChatMediaUseCase
import com.ranjan.chat.domain.usecase.UploadEncryptedChatMediaUseCase
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.storage.MediaFetchResult
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.utils.io.jvm.javaio.toInputStream

class ChatMediaController(
    private val uploadEncryptedChatMediaUseCase: UploadEncryptedChatMediaUseCase,
    private val downloadEncryptedChatMediaUseCase: DownloadEncryptedChatMediaUseCase
) {
    suspend fun uploadMedia(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.parameters["conversationId"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("Conversation id is required")

        var uploadResult: Result<ChatMediaUploadResponse>? = null
        val multipart = call.receiveMultipart(
            formFieldLimit = UploadEncryptedChatMediaUseCase.MAX_ENCRYPTED_MEDIA_BYTES
        )

        multipart.forEachPart { part ->
            when (part) {
                is PartData.FileItem -> {
                    try {
                        if (uploadResult == null) {
                            uploadResult = part.provider().toInputStream().use { stream ->
                                uploadEncryptedChatMediaUseCase.execute(conversationId, userId, stream)
                            }
                        }
                    } finally {
                        part.dispose()
                    }
                }
                else -> part.dispose()
            }
        }

        val result = uploadResult
            ?: throw ValidationException("No encrypted media file in request")

        result
            .onSuccess { response -> call.respond(HttpStatusCode.Created, response) }
            .onFailure { ex -> call.handleFailure(ex, "Failed to upload encrypted media") }
    }

    suspend fun downloadMedia(call: ApplicationCall) {
        val userId = call.requireChatUserId()
        val conversationId = call.parameters["conversationId"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("Conversation id is required")
        val mediaId = call.parameters["mediaId"]?.takeIf { it.isNotBlank() }
            ?: throw ValidationException("Media id is required")

        downloadEncryptedChatMediaUseCase.execute(conversationId, userId, mediaId)
            .onSuccess { result ->
                when (result) {
                    is MediaFetchResult.Redirect -> {
                        call.response.header(HttpHeaders.CacheControl, "private, max-age=${result.maxAgeSeconds}")
                        call.respondRedirect(result.url, permanent = false)
                    }
                    is MediaFetchResult.Bytes -> {
                        call.response.header(HttpHeaders.CacheControl, "private, no-store")
                        call.respondBytes(
                            bytes = result.bytes,
                            contentType = ContentType.Application.OctetStream
                        )
                    }
                }
            }
            .onFailure { ex -> call.handleFailure(ex, "Failed to fetch encrypted media") }
    }
}
