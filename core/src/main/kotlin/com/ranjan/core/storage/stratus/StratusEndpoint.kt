package com.ranjan.core.storage.stratus

import com.ranjan.core.config.StorageConfig
import java.net.URI

data class StratusEndpoint(
    val bucketUrl: String,
    val apiDomain: String,
    val bucketName: String,
    val environment: String
) {
    fun objectUrl(key: String): String = "$bucketUrl/${key.trimStart('/')}"

    fun projectUrl(projectId: String): String = "$apiDomain/baas/v1/project/$projectId"

    companion object {
        private const val STRATUS_DOMAIN_MARKER = ".zohostratus."
        private const val DEV_SUFFIX = "-development"

        fun from(config: StorageConfig.Stratus): StratusEndpoint =
            resolve(
                bucketUrl = config.bucketUrl,
                bucketNameOverride = config.bucketName,
                environmentOverride = config.environment,
                apiDomainOverride = config.apiDomain
            )

        fun resolve(
            bucketUrl: String,
            bucketNameOverride: String? = null,
            environmentOverride: String? = null,
            apiDomainOverride: String? = null
        ): StratusEndpoint {
            val cleanBucketUrl = bucketUrl.trim().trimEnd('/')
            val host = runCatching { URI(cleanBucketUrl).host }.getOrNull().cleanOrNull()
                ?: throw IllegalArgumentException("Invalid Stratus bucketUrl: '$bucketUrl'")

            val markerIndex = host.indexOf(STRATUS_DOMAIN_MARKER, ignoreCase = true)
            val subdomain = if (markerIndex > 0) host.substring(0, markerIndex) else null
            val dcSuffix = if (markerIndex > 0) host.substring(markerIndex + STRATUS_DOMAIN_MARKER.length) else null
            val isDev = subdomain?.endsWith(DEV_SUFFIX, ignoreCase = true) == true

            val resolvedEnv = environmentOverride.cleanOrNull()
                ?: if (isDev) "Development" else "Production"

            val resolvedBucket = bucketNameOverride.cleanOrNull()
                ?: subdomain?.let { if (isDev) it.dropLast(DEV_SUFFIX.length) else it }
                ?: throw IllegalArgumentException(
                    "Cannot derive Stratus bucketName from '$bucketUrl'; set STRATUS_BUCKET_NAME"
                )

            val resolvedApiDomain = (apiDomainOverride.cleanOrNull()
                ?: dcSuffix?.let { "https://api.catalyst.zoho.$it" }
                ?: throw IllegalArgumentException(
                    "Cannot derive Catalyst API domain from '$bucketUrl'; set STRATUS_API_DOMAIN"
                )).trimEnd('/')

            return StratusEndpoint(
                bucketUrl = cleanBucketUrl,
                apiDomain = resolvedApiDomain,
                bucketName = resolvedBucket,
                environment = resolvedEnv
            )
        }

        private fun String?.cleanOrNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
    }
}
