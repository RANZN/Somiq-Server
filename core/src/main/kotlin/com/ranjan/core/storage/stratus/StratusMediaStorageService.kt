package com.ranjan.core.storage.stratus

import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.storage.StorageUrlResolver
import com.ranjan.core.util.FileFormatDetector
import com.ranjan.core.util.MimeTypeResolver
import com.ranjan.core.util.impl.DefaultMimeTypeResolver
import com.ranjan.core.util.impl.MagicByteFileFormatDetector
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.InputStream
import java.util.UUID

class StratusMediaStorageService(
    private val stratusClient: StratusClient,
    private val urlResolver: StorageUrlResolver,
    private val mimeTypeResolver: MimeTypeResolver = DefaultMimeTypeResolver(),
    private val fileFormatDetector: FileFormatDetector = MagicByteFileFormatDetector()
) : MediaStorageService {
    private val logger = LoggerFactory.getLogger(StratusMediaStorageService::class.java)

    override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String {
        val bytes = withContext(Dispatchers.IO) { inputStream.readBytes() }
        val cleanExt = fileFormatDetector.detectExtensionOrNull(bytes)
            ?: ext.trim().removePrefix(".").ifEmpty { "jpg" }
        val fileName = "${UUID.randomUUID()}.$cleanExt"
        val key = buildObjectKey(subDir, fileName)

        stratusClient.upload(key, bytes, mimeTypeResolver.resolveContentType(cleanExt))
        return fileName
    }

    override suspend fun saveBytes(bytes: ByteArray, subDir: String): String {
        val ext = fileFormatDetector.detectExtension(bytes)
        val fileName = "${UUID.randomUUID()}.$ext"
        val key = buildObjectKey(subDir, fileName)

        stratusClient.upload(key, bytes, mimeTypeResolver.resolveContentType(ext))
        return fileName
    }

    override suspend fun getFileBytes(subDir: String, fileName: String): ByteArray {
        return stratusClient.download(buildObjectKey(subDir, fileName))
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
        val contentType = mimeTypeResolver.resolveContentType(ext)
        return MediaFetchResult.Bytes(bytes = bytes, contentType = contentType)
    }

    override fun getUrlForFile(baseUrl: String, subDir: String, fileName: String): String {
        return urlResolver.buildFileUrl(baseUrl, subDir, fileName)
    }

    override fun getUrlForRelativePath(baseUrl: String, relativePath: String): String {
        return urlResolver.resolveRelativePath(baseUrl, relativePath)
    }

    private fun buildObjectKey(subDir: String, fileName: String): String {
        val cleanSubDir = subDir.trim('/')
        val cleanFileName = fileName.trimStart('/')
        return if (cleanSubDir.isEmpty()) cleanFileName else "$cleanSubDir/$cleanFileName"
    }

    private companion object {
        const val REDIRECT_CACHE_MAX_AGE_SECONDS = 2700L
    }
}