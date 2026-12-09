package com.ranjan.core.storage.stratus

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Resolves and caches the Catalyst project ID for Stratus API calls. */
class CatalystProjectResolver(
    private val httpClient: HttpClient,
    private val endpoint: StratusEndpoint,
    configuredProjectId: String? = null
) {
    private val configured = configuredProjectId?.trim()?.takeIf { it.isNotEmpty() }
    private val mutex = Mutex()

    @Volatile
    private var cached: String? = null

    suspend fun resolve(token: String): String {
        configured?.let { return it }
        cached?.let { return it }

        return mutex.withLock {
            cached?.let { return@withLock it }

            val root = runCatching {
                httpClient.get("${endpoint.apiDomain}/baas/v1/project") {
                    header(HttpHeaders.Authorization, "Zoho-oauthtoken $token")
                }.parseSuccessJsonObject("Stratus project lookup")
            }.getOrElse { error("${it.message}. Set STRATUS_PROJECT_ID explicitly.") }

            val projectIds = extractProjectIds(root)
            val resolved = when (projectIds.size) {
                0 -> error("No Catalyst projects found for token. Set STRATUS_PROJECT_ID explicitly.")
                1 -> projectIds.first()
                else -> findProjectForBucket(token, projectIds)
                    ?: error("Multiple Catalyst projects found; set STRATUS_PROJECT_ID explicitly.")
            }
            cached = resolved
            resolved
        }
    }

    private suspend fun findProjectForBucket(token: String, projectIds: List<String>): String? {
        for (pid in projectIds) {
            val response = httpClient.get("${endpoint.projectUrl(pid)}/bucket") {
                header(HttpHeaders.Authorization, "Zoho-oauthtoken $token")
                header("Environment", endpoint.environment)
            }
            if (!response.status.isSuccess()) continue

            val root = runCatching { stratusJson.parseToJsonElement(response.bodyAsText()).jsonObject }.onFailure {
                if (it is CancellationException) {
                    currentCoroutineContext().ensureActive()
                }
            }.getOrNull() ?: continue
            val buckets = root["data"] as? JsonArray ?: continue
            val matches = buckets.any { element ->
                val obj = element as? JsonObject ?: return@any false
                val name = obj["bucket_name"]?.jsonPrimitive?.content
                    ?: obj["bucket_details"]?.jsonObject?.get("bucket_name")?.jsonPrimitive?.content
                name.equals(endpoint.bucketName, ignoreCase = true)
            }
            if (matches) return pid
        }
        return null
    }

    private fun extractProjectIds(root: JsonObject): List<String> {
        val data = root["data"]?.jsonArray ?: return emptyList()
        return data.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            obj["id"]?.jsonPrimitive?.content
                ?: obj["project_details"]?.jsonObject?.get("id")?.jsonPrimitive?.content
        }
    }
}
