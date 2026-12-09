package com.ranjan.core.storage

/** Canonical route prefix and path builders for stored media files. */
object MediaPaths {
    const val UPLOADS_DIR = "uploads"
    const val ROUTE_PREFIX = "/$UPLOADS_DIR"

    fun objectKey(subDir: String, fileName: String): String {
        val cleanSubDir = subDir.trim('/')
        val cleanFileName = fileName.trimStart('/')
        return when {
            cleanSubDir.isEmpty() -> cleanFileName
            cleanFileName.isEmpty() -> cleanSubDir
            else -> "$cleanSubDir/$cleanFileName"
        }
    }

    fun publicPath(
        subDir: String,
        fileName: String,
        prefix: String = ROUTE_PREFIX
    ): String {
        val cleanPrefix = "/${prefix.trim('/')}"
        return "$cleanPrefix/${objectKey(subDir, fileName)}"
    }
}
