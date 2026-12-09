package com.ranjan.core.storage.stratus

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap

/** HTTP client for uploading and downloading objects in Zoho Catalyst Stratus. */
class StratusClient(
    private val httpClient: HttpClient,
    private val endpoint: StratusEndpoint,
    private val tokenProvider: ZohoTokenProvider,
    private val projectResolver: CatalystProjectResolver,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val signedDownloadUrlCache = ConcurrentHashMap<String, CachedSignedUrl>()
    private val signedUrlLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun upload(key: String, bytes: ByteArray, contentType: String) {
        val signedUrl = withAuthRetry { token ->
            val projectId = projectResolver.resolve(token)
            httpClient.put("${endpoint.projectUrl(projectId)}/bucket/object/signed-url") {
                parameter("bucket_name", endpoint.bucketName)
                parameter("object_key", key)
                parameter("expiry_in_seconds", SIGNED_URL_EXPIRY_SECONDS)
                header(HttpHeaders.Authorization, "Zoho-oauthtoken $token")
                header("Environment", endpoint.environment)
            }
        }.decodeSuccessJson<SignedUrlEnvelope>("Stratus signed-url for '$key'")
            .data?.signature?.takeIf { it.isNotBlank() }
            ?: error("Stratus signed-url missing signature for '$key'")

        httpClient.put(signedUrl) {
            contentType(ContentType.parse(contentType))
            setBody(bytes)
        }.requireSuccess("Stratus upload for '$key'")
    }

    suspend fun download(key: String): ByteArray {
        val cleanKey = key.trimStart('/')
        val response = withAuthRetry { token ->
            httpClient.get(endpoint.objectUrl(cleanKey)) {
                header(HttpHeaders.Authorization, "Zoho-oauthtoken $token")
            }
        }
        response.requireSuccess("Stratus download for '$cleanKey'")
        return response.bodyAsBytes()
    }

    /**
     * Returns a cached or freshly generated Stratus presigned GET URL for [key].
     * Coalesces concurrent requests for the same key and caches slightly below the URL expiry.
     */
    suspend fun getPresignedDownloadUrl(
        key: String,
        expirySeconds: Long = DOWNLOAD_SIGNED_URL_EXPIRY_SECONDS
    ): String {
        val cleanKey = key.trimStart('/')
        val now = nowMillis()
        signedDownloadUrlCache[cleanKey]?.takeIf { now < it.expiresAtMs }?.let {
            return it.url
        }

        val lock = signedUrlLocks.computeIfAbsent(cleanKey) { Mutex() }
        return lock.withLock {
            val currentNow = nowMillis()
            signedDownloadUrlCache[cleanKey]?.takeIf { currentNow < it.expiresAtMs }?.let {
                return@withLock it.url
            }

            val signedUrl = withAuthRetry { token ->
                val projectId = projectResolver.resolve(token)
                httpClient.get("${endpoint.projectUrl(projectId)}/bucket/object/signed-url") {
                    parameter("bucket_name", endpoint.bucketName)
                    parameter("object_key", cleanKey)
                    parameter("expiry_in_seconds", expirySeconds.toString())
                    header(HttpHeaders.Authorization, "Zoho-oauthtoken $token")
                    header("Environment", endpoint.environment)
                }
            }.decodeSuccessJson<SignedUrlEnvelope>("Stratus presigned GET URL for '$cleanKey'")
                .data?.signature?.takeIf { it.isNotBlank() }
                ?: error("Stratus presigned GET URL missing signature for '$cleanKey'")

            val ttlMs = (expirySeconds - DOWNLOAD_SIGNED_URL_SKEW_SECONDS).coerceAtLeast(30L) * 1000L
            pruneCacheIfNeeded(currentNow)
            signedDownloadUrlCache[cleanKey] = CachedSignedUrl(
                url = signedUrl,
                expiresAtMs = currentNow + ttlMs
            )
            signedUrl
        }
    }

    private fun pruneCacheIfNeeded(now: Long) {
        if (signedDownloadUrlCache.size < MAX_SIGNED_URL_CACHE_ENTRIES) return
        signedDownloadUrlCache.entries.removeIf { it.value.expiresAtMs <= now }
        if (signedDownloadUrlCache.size >= MAX_SIGNED_URL_CACHE_ENTRIES) {
            signedDownloadUrlCache.clear()
            signedUrlLocks.clear()
        }
    }

    private suspend inline fun withAuthRetry(request: (token: String) -> HttpResponse): HttpResponse {
        val first = request(tokenProvider.token())
        if (first.status != HttpStatusCode.Unauthorized) return first
        tokenProvider.invalidate()
        return request(tokenProvider.token())
    }

    @Serializable
    private data class SignedUrlEnvelope(
        val status: String? = null,
        val data: SignedUrlData? = null
    )

    @Serializable
    private data class SignedUrlData(
        val signature: String? = null
    )

    private data class CachedSignedUrl(
        val url: String,
        val expiresAtMs: Long
    )

    private companion object {
        const val SIGNED_URL_EXPIRY_SECONDS = "300"
        const val DOWNLOAD_SIGNED_URL_EXPIRY_SECONDS = 3600L
        const val DOWNLOAD_SIGNED_URL_SKEW_SECONDS = 300L
        const val MAX_SIGNED_URL_CACHE_ENTRIES = 2048
    }
}
