package com.ranjan.core.storage.gcs

import com.google.cloud.storage.BlobId
import com.google.cloud.storage.BlobInfo
import com.google.cloud.storage.Storage
import com.google.cloud.storage.StorageException
import com.ranjan.core.storage.MediaFetchResult
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GcsMediaStorageServiceTest {

    @Test
    fun `saveStream detects magic-byte extension while streaming and sets content type`() = runBlocking {
        var uploadedBlobInfo: BlobInfo? = null
        var uploadedBytes: ByteArray? = null

        val fakeStorage = Proxy.newProxyInstance(
            Storage::class.java.classLoader,
            arrayOf(Storage::class.java)
        ) { _, method, args ->
            when (method.name) {
                "createFrom" -> {
                    uploadedBlobInfo = args[0] as BlobInfo
                    uploadedBytes = (args[1] as InputStream).readBytes()
                    null
                }
                else -> throw UnsupportedOperationException("Unexpected method: ${method.name}")
            }
        } as Storage

        val service = GcsMediaStorageService("somiq-bucket", fakeStorage)
        val pngPayload = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)

        val fileName = service.saveStream(ByteArrayInputStream(pngPayload), "jpg", "user1/posts")

        assertTrue(fileName.endsWith(".png"))
        assertEquals("image/png", uploadedBlobInfo?.contentType)
        assertEquals("user1/posts/$fileName", uploadedBlobInfo?.blobId?.name)
        assertEquals(pngPayload.toList(), uploadedBytes?.toList())
        assertEquals("/uploads/user1/posts/$fileName", service.getUrlForFile("user1/posts", fileName))
    }

    @Test
    fun `fetchObject maps 404 StorageException to FileNotFoundException`() {
        runBlocking {
            val fakeStorage = Proxy.newProxyInstance(
                Storage::class.java.classLoader,
                arrayOf(Storage::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "readAllBytes" -> {
                        val blobId = args[0] as BlobId
                        if (blobId.name == "missing.jpg") {
                            throw StorageException(404, "No such object")
                        }
                        "OK".toByteArray()
                    }
                    else -> throw UnsupportedOperationException("Unexpected method: ${method.name}")
                }
            } as Storage

            val service = GcsMediaStorageService("somiq-bucket", fakeStorage)

            val present = service.fetchObject("/found.webp") as MediaFetchResult.Bytes
            assertEquals("image/webp", present.contentType)
            assertEquals("OK", present.bytes.decodeToString())

            assertFailsWith<FileNotFoundException> {
                service.fetchObject("missing.jpg")
            }
        }
    }
}
