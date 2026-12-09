package com.ranjan.core.storage.stratus

import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.util.FileFormatDetector
import com.ranjan.core.util.MimeTypeResolver
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.InputStream
import java.util.UUID

class StratusMediaStorageService(
    private val stratusClient: StratusClient
) : MediaStorageService {
    private val logger = LoggerFactory.getLogger(StratusMediaStorageService::class.java)

    override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String {
        val bytes = withContext(Dispatchers.IO) { inputStream.readBytes() }
        val cleanExt = FileFormatDetector.detectExtensionOrNull(bytes)
            ?: ext.trim().removePrefix(".").ifEmpty { "jpg" }
        val fileName = "${UUID.randomUUID()}.$cleanExt"
        val key = MediaPaths.objectKey(subDir, fileName)

        stratusClient.upload(key, bytes, MimeTypeResolver.resolveContentType(cleanExt))
        return fileName
    }

    override suspend fun saveBytes(bytes: ByteArray, subDir: String): String {
        val ext = FileFormatDetector.detectExtension(bytes)
        val fileName = "${UUID.randomUUID()}.$ext"
        val key = MediaPaths.objectKey(subDir, fileName)

        stratusClient.upload(key, bytes, MimeTypeResolver.resolveContentType(ext))
        return fileName
    }

    override suspend fun getFileBytes(subDir: String, fileName: String): ByteArray {
        return stratusClient.download(MediaPaths.objectKey(subDir, fileName))
    }

    override suspend fun fetchObject(objectKey: String): MediaFetchResult {
        val cleanKey = objectKey.trimStart('/')
        try {
            val signedUrl = stratusClient.getPresignedDownloadUrl(cleanKey)
            return MediaFetchResult.Redirect(
                url = signedUrl,
                maxAgeSeconds = REDIRECT_CACHE_MAX_AGE_SECONDS
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: StratusHttpException) {
            if (e.status == HttpStatusCode.NotFound) throw e
            logger.warn("Presigned download URL failed for key={}, falling back to direct download: {}", cleanKey, e.message)
        } catch (e: Exception) {
            logger.warn("Presigned download URL failed for key={}, falling back to direct download: {}", cleanKey, e.message)
        }

        val bytes = stratusClient.download(cleanKey)
        val ext = cleanKey.substringAfterLast('.', "")
        val contentType = MimeTypeResolver.resolveContentType(ext)
        return MediaFetchResult.Bytes(bytes = bytes, contentType = contentType)
    }

    private companion object {
        const val REDIRECT_CACHE_MAX_AGE_SECONDS = 2700L
    }
}
