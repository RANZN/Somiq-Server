package com.ranjan.core.storage

import java.io.InputStream

sealed interface MediaFetchResult {
    data class Redirect(val url: String, val maxAgeSeconds: Long) : MediaFetchResult
    data class Bytes(val bytes: ByteArray, val contentType: String) : MediaFetchResult
}

interface MediaStorageService {
    suspend fun saveStream(inputStream: InputStream, ext: String, subDir: String): String
    suspend fun saveBytes(bytes: ByteArray, subDir: String): String
    suspend fun getFileBytes(subDir: String, fileName: String): ByteArray
    suspend fun fetchObject(objectKey: String): MediaFetchResult
    fun getUrlForFile(baseUrl: String, subDir: String, fileName: String): String
    fun getUrlForRelativePath(baseUrl: String, relativePath: String): String
}
