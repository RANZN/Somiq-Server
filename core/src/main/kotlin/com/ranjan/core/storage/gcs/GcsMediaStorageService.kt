package com.ranjan.core.storage.gcs

import com.google.cloud.storage.BlobId
import com.google.cloud.storage.BlobInfo
import com.google.cloud.storage.Storage
import com.google.cloud.storage.StorageException
import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.util.FileFormatDetector
import com.ranjan.core.util.MimeTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.UUID

class GcsMediaStorageService(
    private val bucketName: String,
    private val storage: Storage
) : MediaStorageService {

    override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String = withContext(Dispatchers.IO) {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(HEADER_PEEK_BYTES)
        val header = buffered.readNBytes(HEADER_PEEK_BYTES)
        buffered.reset()

        val detectedExt = if (header.isNotEmpty()) {
            FileFormatDetector.detectExtensionOrNull(header)
        } else {
            null
        }
        val cleanExt = detectedExt ?: ext.trim().removePrefix(".").ifEmpty { "jpg" }
        val fileName = "${UUID.randomUUID()}.$cleanExt"
        val blobInfo = buildBlobInfo(subDir, fileName, cleanExt)

        storage.createFrom(blobInfo, buffered)
        fileName
    }

    override suspend fun saveBytes(bytes: ByteArray, subDir: String): String = withContext(Dispatchers.IO) {
        val ext = FileFormatDetector.detectExtension(bytes)
        val fileName = "${UUID.randomUUID()}.$ext"
        val blobInfo = buildBlobInfo(subDir, fileName, ext)

        storage.create(blobInfo, bytes)
        fileName
    }

    override suspend fun getFileBytes(subDir: String, fileName: String): ByteArray = withContext(Dispatchers.IO) {
        readBlobBytes(MediaPaths.objectKey(subDir, fileName))
    }

    override suspend fun fetchObject(objectKey: String): MediaFetchResult = withContext(Dispatchers.IO) {
        val cleanKey = objectKey.trimStart('/')
        val bytes = readBlobBytes(cleanKey)
        val ext = cleanKey.substringAfterLast('.', "")
        MediaFetchResult.Bytes(bytes, MimeTypeResolver.resolveContentType(ext))
    }

    private fun readBlobBytes(key: String): ByteArray {
        return try {
            storage.readAllBytes(BlobId.of(bucketName, key))
        } catch (e: StorageException) {
            if (e.code == 404) {
                throw FileNotFoundException("Media not found: $key")
            }
            throw e
        }
    }

    private fun buildBlobInfo(subDir: String, fileName: String, ext: String): BlobInfo {
        val key = MediaPaths.objectKey(subDir, fileName)
        val blobId = BlobId.of(bucketName, key)
        val contentType = MimeTypeResolver.resolveContentType(ext)

        return BlobInfo.newBuilder(blobId)
            .setContentType(contentType)
            .build()
    }

    private companion object {
        const val HEADER_PEEK_BYTES = 16
    }
}
