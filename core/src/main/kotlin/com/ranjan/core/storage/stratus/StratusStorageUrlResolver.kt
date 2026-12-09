package com.ranjan.core.storage.stratus

import com.ranjan.core.storage.StorageUrlResolver
import java.net.URI

class StratusStorageUrlResolver(
    bucketUrl: String,
    private val publicRead: Boolean = false
) : StorageUrlResolver {

    private val basePrefix = bucketUrl.trim().trimEnd('/')

    override fun buildFileUrl(baseUrl: String, subDir: String, fileName: String): String {
        val cleanSubDir = subDir.trim('/')
        val cleanFileName = fileName.trimStart('/')
        val objectKey = if (cleanSubDir.isEmpty()) cleanFileName else "$cleanSubDir/$cleanFileName"
        return formatObjectUrl(baseUrl, objectKey)
    }

    override fun resolveRelativePath(baseUrl: String, relativePath: String): String {
        val trimmed = relativePath.trim()
        if (trimmed.isEmpty()) return trimmed

        val objectKey = extractObjectKey(trimmed) ?: return trimmed
        return formatObjectUrl(baseUrl, objectKey)
    }

    private fun formatObjectUrl(baseUrl: String, objectKey: String): String {
        val cleanKey = objectKey.trimStart('/')
        val cleanBase = baseUrl.trim().trimEnd('/')
        return if (publicRead || cleanBase.isEmpty()) {
            "$basePrefix/$cleanKey"
        } else {
            "$cleanBase/uploads/$cleanKey"
        }
    }

    private fun extractObjectKey(value: String): String? {
        if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
            return value.trimStart('/')
                .removePrefix("uploads/")
                .removePrefix("uploads")
                .trimStart('/')
        }

        val signedPrefix = "$basePrefix/_signed/"
        if (value.startsWith(signedPrefix, ignoreCase = true)) {
            return value.substring(signedPrefix.length).substringBefore('?').trimStart('/')
        }

        val directPrefix = "$basePrefix/"
        if (value.startsWith(directPrefix, ignoreCase = true)) {
            return value.substring(directPrefix.length).substringBefore('?').trimStart('/')
        }

        val uriPath = runCatching { URI(value).path }.getOrNull() ?: return null
        val normalizedPath = uriPath.trimStart('/')
        if (normalizedPath.startsWith("uploads/", ignoreCase = true)) {
            return normalizedPath.removePrefix("uploads/").trimStart('/')
        }
        return null
    }
}