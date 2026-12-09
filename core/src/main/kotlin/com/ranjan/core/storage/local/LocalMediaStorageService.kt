package com.ranjan.core.storage.local

import com.ranjan.core.storage.MediaFetchResult
import com.ranjan.core.storage.MediaPaths
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.util.FileFormatDetector
import com.ranjan.core.util.MimeTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.UUID

class LocalMediaStorageService(
    private val uploadsDir: String = MediaPaths.UPLOADS_DIR
) : MediaStorageService {
    companion object {
        private const val MAX_FILE_SIZE = 10 * 1024 * 1024L // 10 MB
    }

    override suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String = withContext(Dispatchers.IO) {
        val dir = File(uploadsDir, subDir)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val cleanExt = ext.trim().removePrefix(".")
        val name = "${UUID.randomUUID()}.$cleanExt"
        val file = File(dir, name)

        var totalBytesWritten = 0L
        try {
            file.outputStream().buffered().use { outputStream ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = inputStream.read(buffer)
                    if (read == -1) break
                    outputStream.write(buffer, 0, read)
                    totalBytesWritten += read
                    if (totalBytesWritten > MAX_FILE_SIZE) {
                        throw IllegalArgumentException("File too large")
                    }
                }
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        file.name
    }

    override suspend fun saveBytes(bytes: ByteArray, subDir: String): String = withContext(Dispatchers.IO) {
        val dir = File(uploadsDir, subDir)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val ext = FileFormatDetector.detectExtension(bytes)
        val name = "${UUID.randomUUID()}.$ext"
        val file = File(dir, name)

        if (bytes.size > MAX_FILE_SIZE) {
            throw IllegalArgumentException("File too large")
        }
        file.writeBytes(bytes)
        file.name
    }

    override suspend fun getFileBytes(subDir: String, fileName: String): ByteArray = withContext(Dispatchers.IO) {
        File(File(uploadsDir, subDir), fileName).readBytes()
    }

    override suspend fun fetchObject(objectKey: String): MediaFetchResult = withContext(Dispatchers.IO) {
        val baseDir = File(uploadsDir).canonicalFile
        val target = File(baseDir, objectKey.trimStart('/')).canonicalFile
        if (!target.path.startsWith(baseDir.path + File.separator) || !target.isFile) {
            throw FileNotFoundException("Media not found: $objectKey")
        }
        val ext = target.extension
        MediaFetchResult.Bytes(target.readBytes(), MimeTypeResolver.resolveContentType(ext))
    }

    override fun getUrlForFile(subDir: String, fileName: String): String {
        return MediaPaths.publicPath(subDir, fileName, prefix = uploadsDir)
    }
}
