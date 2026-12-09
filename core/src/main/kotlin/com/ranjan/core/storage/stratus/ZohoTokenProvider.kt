package com.ranjan.core.storage.stratus

import com.ranjan.core.config.StorageConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.http.parameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory

class ZohoTokenProvider(
    private val httpClient: HttpClient,
    private val oauth: StorageConfig.ZohoOAuth,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val logger = LoggerFactory.getLogger(ZohoTokenProvider::class.java)
    private val mutex = Mutex()

    @Volatile
    private var cachedToken: CachedToken? = null

    private val accountsUrl = oauth.accountsUrl.trim().trimEnd('/')
    private val clientId = oauth.clientId.trim()
    private val clientSecret = oauth.clientSecret.trim()
    private val refreshToken = oauth.refreshToken.trim()
    private val tokenUrl = "$accountsUrl/oauth/v2/token"

    suspend fun token(): String {
        cachedToken?.takeIf { nowMillis() < it.expiresAtMs }?.let { return it.value }

        return mutex.withLock {
            val now = nowMillis()
            cachedToken?.takeIf { now < it.expiresAtMs }?.let { return@withLock it.value }

            val parsed = httpClient.submitForm(
                url = tokenUrl,
                formParameters = parameters {
                    append("refresh_token", refreshToken)
                    append("client_id", clientId)
                    append("client_secret", clientSecret)
                    append("grant_type", "refresh_token")
                }
            ).decodeSuccessJson<TokenResponse>("Zoho token refresh")

            val accessToken = parsed.accessToken ?: run {
                val reason = parsed.error ?: "missing access_token"
                logger.error("Zoho token refresh failed: {}", reason)
                error("Zoho token refresh failed: $reason")
            }

            val expiresAtMs = now + (parsed.expiresIn - REFRESH_SKEW_SECONDS).coerceAtLeast(0) * 1000
            cachedToken = CachedToken(accessToken, expiresAtMs)
            accessToken
        }
    }

    fun invalidate() {
        cachedToken = null
    }

    private data class CachedToken(
        val value: String,
        val expiresAtMs: Long
    )

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long = 3600,
        val error: String? = null
    )

    private companion object {
        const val REFRESH_SKEW_SECONDS = 60L
    }
}
