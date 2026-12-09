package com.ranjan.core.storage.stratus

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.Job
import kotlinx.coroutines.job

internal data class RecordedRequest(
    val method: HttpMethod,
    val url: String,
    val headers: Headers,
    val contentType: String?,
    val bodyBytes: ByteArray
)

@OptIn(InternalAPI::class)
internal fun fakeHttpClient(
    handler: (HttpRequestData, ByteArray) -> Pair<HttpStatusCode, String>
): Pair<HttpClient, MutableList<RecordedRequest>> {
    val recorded = mutableListOf<RecordedRequest>()
    val engine = object : HttpClientEngineBase("test-engine") {
        override val config = HttpClientEngineConfig()

        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            val bytes = when (val body = data.body) {
                is ByteArrayContent -> body.bytes()
                is OutgoingContent.ByteArrayContent -> body.bytes()
                else -> ByteArray(0)
            }
            recorded += RecordedRequest(
                method = data.method,
                url = data.url.toString(),
                headers = data.headers,
                contentType = data.body.contentType?.toString(),
                bodyBytes = bytes
            )
            val (status, responseText) = handler(data, bytes)
            return HttpResponseData(
                statusCode = status,
                requestTime = GMTDate(),
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                version = HttpProtocolVersion.HTTP_1_1,
                body = ByteReadChannel(responseText.toByteArray()),
                callContext = Job(data.executionContext.job)
            )
        }
    }
    return HttpClient(engine) to recorded
}
