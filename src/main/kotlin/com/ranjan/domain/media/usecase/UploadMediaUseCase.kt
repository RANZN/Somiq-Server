package com.ranjan.domain.media.usecase

import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.PayloadTooLargeException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.UnauthorizedException
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.storage.SizeLimitedInputStream
import com.ranjan.core.util.FileFormatDetector
import com.ranjan.core.util.TimeProvider
import com.ranjan.domain.auth.repository.UserRepository
import com.ranjan.domain.auth.services.SignupTokenService
import com.ranjan.domain.media.MediaUploadPaths
import com.ranjan.domain.media.MediaUploadPolicy
import java.io.InputStream
import java.util.UUID

/** Resolves canonical upload directories, enforces size policies, stores media, and fetches objects. */
class UploadMediaUseCase(
    private val mediaStorageService: MediaStorageService,
    private val userRepository: UserRepository,
    private val timeProvider: TimeProvider,
    private val signupTokenService: SignupTokenService,
) {
    suspend fun resolveUploadSubDir(
        userId: UUID?,
        signupToken: String?,
        type: String?,
    ): String {
        if (userId != null) {
            userRepository.findById(userId)
                ?: throw ResourceNotFoundException("User not found")
            return MediaUploadPaths.forAuthenticatedUser(
                userId = userId,
                type = type,
                timestampPrefix = timeProvider.nowMillis().toString()
            )
        }

        val claims = signupToken?.let { signupTokenService.parseSignupToken(it) }
            ?: throw UnauthorizedException()
        if (type != MediaUploadPaths.TYPE_PROFILE_PIC) {
            throw ForbiddenException("Signup token is only valid for profile picture upload")
        }
        return MediaUploadPaths.signupProfilePicSubDir(claims.phone)
    }

    fun newPostSubDir(userId: UUID): String =
        MediaUploadPaths.postSubDir(userId, timeProvider.nowMillis().toString())

    suspend fun saveStream(
        inputStream: InputStream,
        extension: String,
        subDir: String,
        contentType: String? = null,
    ): String {
        val category = MediaUploadPolicy.resolveCategory(extension, contentType)
        val maxBytes = MediaUploadPolicy.maxBytesFor(category)
        val limitMessage = MediaUploadPolicy.limitMessageFor(category)
        val boundedStream = SizeLimitedInputStream(inputStream, maxBytes, limitMessage)
        val fileName = mediaStorageService.saveStream(boundedStream, extension, subDir)
        return mediaStorageService.getUrlForFile(subDir, fileName)
    }

    suspend fun saveBytes(
        bytes: ByteArray,
        subDir: String,
    ): String {
        val ext = FileFormatDetector.detectExtension(bytes)
        val category = MediaUploadPolicy.resolveCategory(ext)
        val maxBytes = MediaUploadPolicy.maxBytesFor(category)
        if (bytes.size > maxBytes) {
            throw PayloadTooLargeException(MediaUploadPolicy.limitMessageFor(category))
        }
        val fileName = mediaStorageService.saveBytes(bytes, subDir)
        return mediaStorageService.getUrlForFile(subDir, fileName)
    }

    suspend fun fetchMedia(objectKey: String): MediaFetchResult =
        mediaStorageService.fetchObject(objectKey)
}
