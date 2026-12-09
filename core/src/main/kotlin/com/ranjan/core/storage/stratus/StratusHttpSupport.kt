package com.ranjan.core.storage.stratus

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.slf4j.LoggerFactory

private val stratusHttpLogger = LoggerFactory.getLogger("com.ranjan.core.storage.stratus.Http")

internal val stratusJson = Json { ignoreUnknownKeys = true }

class StratusHttpException(
    val status: HttpStatusCode,
    message: String
) : IllegalStateException(message)

internal suspend fun HttpResponse.requireSuccess(context: String): String {
    val body = bodyAsText()
    if (!status.isSuccess()) {
        stratusHttpLogger.error("{} failed: status={}, body={}", context, status, body)
        throw StratusHttpException(status, "$context failed ($status): $body")
    }
    return body
}

internal suspend inline fun <reified T> HttpResponse.decodeSuccessJson(context: String): T {
    val body = requireSuccess(context)
    return runCatching { stratusJson.decodeFromString<T>(body) }
        .getOrElse { error("$context returned invalid JSON: $body") }
}

internal suspend fun HttpResponse.parseSuccessJsonObject(context: String): JsonObject {
    val body = requireSuccess(context)
    return runCatching { stratusJson.parseToJsonElement(body).jsonObject }
        .getOrElse { error("$context returned invalid JSON: $body") }
}
