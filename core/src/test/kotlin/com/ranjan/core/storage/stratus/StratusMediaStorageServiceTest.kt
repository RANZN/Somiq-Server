package com.ranjan.core.storage.stratus

import com.ranjan.core.config.StorageConfig
import com.ranjan.core.storage.MediaFetchResult
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StratusMediaStorageServiceTest {

    private val oauth = StorageConfig.ZohoOAuth(
        accountsUrl = "https://accounts.zoho.in",
        clientId = "cid",
        clientSecret = "csec",
        refreshToken = "rtok"
    )

    private fun createService(
        bucketUrl: String,
        projectId: String? = null,
        handler: (io.ktor.client.request.HttpRequestData, ByteArray) -> Pair<HttpStatusCode, String>
    ): Pair<StratusMediaStorageService, MutableList<RecordedRequest>> {
        val (client, requests) = fakeHttpClient(handler)
        val endpoint = StratusEndpoint.resolve(bucketUrl)
        val stratusClient = StratusClient(
            httpClient = client,
            endpoint = endpoint,
            tokenProvider = ZohoTokenProvider(client, oauth),
            projectResolver = CatalystProjectResolver(client, endpoint, projectId)
        )
        val service = StratusMediaStorageService(
            stratusClient = stratusClient,
            urlResolver = StratusStorageUrlResolver(bucketUrl)
        )
        return service to requests
    }

    @Test
    fun `upload requests signed PUT URL with Catalyst headers and uploads raw bytes without auth header`() = runBlocking {
        val bucketUrl = "https://somiq-uploads-development.zohostratus.in"
        val signedPutUrl = "https://somiq-uploads-development.zohostratus.in/_signed/user1/posts/test.jpg?stsSignature=abc"
        val (service, requests) = createService(bucketUrl, projectId = "99887766") { req, _ ->
            when {
                req.url.encodedPath == "/oauth/v2/token" ->
                    HttpStatusCode.OK to """{"access_token":"zoho-access-123","expires_in":3600}"""

                req.url.encodedPath.endsWith("/bucket/object/signed-url") ->
                    HttpStatusCode.OK to """{"status":"success","data":{"signature":"$signedPutUrl"}}"""

                req.url.toString() == signedPutUrl ->
                    HttpStatusCode.OK to ""

                else -> HttpStatusCode.NotFound to "unexpected url ${req.url}"
            }
        }

        val payload = byteArrayOf(1, 2, 3, 4)
        val fileName = service.saveStream(ByteArrayInputStream(payload), "jpg", "user1/posts")

        assertTrue(fileName.endsWith(".jpg"))
        assertEquals(3, requests.size)

        val signedUrlReq = requests[1]
        assertEquals(HttpMethod.Put, signedUrlReq.method)
        assertTrue(signedUrlReq.url.startsWith("https://api.catalyst.zoho.in/baas/v1/project/99887766/bucket/object/signed-url"))
        assertTrue(signedUrlReq.url.contains("bucket_name=somiq-uploads"))
        assertTrue(signedUrlReq.url.contains("object_key=user1%2Fposts%2F$fileName"))
        assertEquals("Zoho-oauthtoken zoho-access-123", signedUrlReq.headers[HttpHeaders.Authorization])
        assertEquals("Development", signedUrlReq.headers["Environment"])

        val putReq = requests[2]
        assertEquals(HttpMethod.Put, putReq.method)
        assertEquals(signedPutUrl, putReq.url)
        assertNull(putReq.headers[HttpHeaders.Authorization])
        assertNull(putReq.headers["overwrite"])
        assertEquals("image/jpeg", putReq.contentType)
        assertEquals(payload.toList(), putReq.bodyBytes.toList())
    }

    @Test
    fun `upload auto-discovers single projectId and caches it across uploads`() = runBlocking {
        val bucketUrl = "https://somiq-uploads.zohostratus.com"
        val (service, requests) = createService(bucketUrl) { req, _ ->
            when {
                req.url.encodedPath == "/oauth/v2/token" ->
                    HttpStatusCode.OK to """{"access_token":"tok","expires_in":3600}"""

                req.url.encodedPath == "/baas/v1/project" ->
                    HttpStatusCode.OK to """{"status":"success","data":[{"id":"55443322","project_name":"Somiq"}]}"""

                req.url.encodedPath == "/baas/v1/project/55443322/bucket/object/signed-url" ->
                    HttpStatusCode.OK to """{"status":"success","data":{"signature":"https://somiq-uploads.zohostratus.com/_signed/ok"}}"""

                req.url.encodedPath.startsWith("/_signed/") ->
                    HttpStatusCode.OK to ""

                else -> HttpStatusCode.NotFound to "unexpected ${req.url}"
            }
        }

        service.saveStream(ByteArrayInputStream(byteArrayOf(1)), "png", "dir")
        service.saveStream(ByteArrayInputStream(byteArrayOf(2)), "png", "dir")

        val projectLookups = requests.count { it.url.endsWith("/baas/v1/project") }
        assertEquals(1, projectLookups)
        val signedCalls = requests.filter { it.url.contains("/signed-url") }
        assertEquals(2, signedCalls.size)
        assertEquals("Production", signedCalls[0].headers["Environment"])
        assertTrue(signedCalls[0].url.contains("bucket_name=somiq-uploads"))
    }

    @Test
    fun `token provider surfaces HTTP status when OAuth refresh fails`() = runBlocking {
        val (client, _) = fakeHttpClient { _, _ ->
            HttpStatusCode.BadRequest to """{"error":"invalid_client"}"""
        }
        val provider = ZohoTokenProvider(client, oauth)

        val ex = assertFailsWith<IllegalStateException> {
            provider.token()
        }
        assertTrue(ex.message!!.contains("400"))
        assertTrue(ex.message!!.contains("invalid_client"))
    }

    @Test
    fun `client invalidates cached token and retries once on 401`() = runBlocking {
        var tokenCounter = 0
        val bucketUrl = "https://somiq-uploads-development.zohostratus.in"
        val (service, requests) = createService(bucketUrl, projectId = "99887766") { req, _ ->
            when {
                req.url.encodedPath == "/oauth/v2/token" -> {
                    tokenCounter += 1
                    HttpStatusCode.OK to """{"access_token":"tok-$tokenCounter","expires_in":3600}"""
                }

                req.url.encodedPath.endsWith("/bucket/object/signed-url") -> {
                    val auth = req.headers[HttpHeaders.Authorization]
                    if (auth == "Zoho-oauthtoken tok-1") {
                        HttpStatusCode.Unauthorized to """{"status":"failure","message":"expired"}"""
                    } else {
                        HttpStatusCode.OK to """{"status":"success","data":{"signature":"https://somiq-uploads-development.zohostratus.in/_signed/retry"}}"""
                    }
                }

                req.url.encodedPath.startsWith("/_signed/") ->
                    HttpStatusCode.OK to ""

                else -> HttpStatusCode.NotFound to "unexpected ${req.url}"
            }
        }

        service.saveStream(ByteArrayInputStream(byteArrayOf(7, 8)), "jpg", "dir")

        assertEquals(2, tokenCounter)
        val signedCalls = requests.filter { it.url.contains("/signed-url") }
        assertEquals(2, signedCalls.size)
        assertEquals("Zoho-oauthtoken tok-1", signedCalls[0].headers[HttpHeaders.Authorization])
        assertEquals("Zoho-oauthtoken tok-2", signedCalls[1].headers[HttpHeaders.Authorization])
    }

    @Test
    fun `fetchObject returns cached presigned GET redirect URL and avoids repeated Catalyst calls`() = runBlocking {
        var now = 1_000_000L
        var signCount = 0
        val bucketUrl = "https://somiq-uploads-development.zohostratus.in"
        val (client, requests) = fakeHttpClient { req, _ ->
            when {
                req.url.encodedPath == "/oauth/v2/token" ->
                    HttpStatusCode.OK to """{"access_token":"tok","expires_in":3600}"""

                req.url.encodedPath.endsWith("/bucket/object/signed-url") -> {
                    signCount += 1
                    HttpStatusCode.OK to """{"status":"success","data":{"signature":"$bucketUrl/_signed/user1/pic.jpg?sig=$signCount"}}"""
                }

                else -> HttpStatusCode.NotFound to "unexpected ${req.url}"
            }
        }

        val endpoint = StratusEndpoint.resolve(bucketUrl)
        val stratusClient = StratusClient(
            httpClient = client,
            endpoint = endpoint,
            tokenProvider = ZohoTokenProvider(client, oauth, nowMillis = { now }),
            projectResolver = CatalystProjectResolver(client, endpoint, "99887766"),
            nowMillis = { now }
        )
        val service = StratusMediaStorageService(
            stratusClient = stratusClient,
            urlResolver = StratusStorageUrlResolver(bucketUrl)
        )

        val first = service.fetchObject("user1/pic.jpg")
        val second = service.fetchObject("user1/pic.jpg")

        assertEquals(1, signCount)
        assertEquals(first, second)
        val redirect = first as MediaFetchResult.Redirect
        assertEquals("$bucketUrl/_signed/user1/pic.jpg?sig=1", redirect.url)
        assertEquals(HttpMethod.Get, requests[1].method)

        // Advance past cached TTL (3600s - 300s = 3300s) -> refreshes presigned URL
        now += 3_400_000L
        val third = service.fetchObject("user1/pic.jpg") as MediaFetchResult.Redirect
        assertEquals(2, signCount)
        assertEquals("$bucketUrl/_signed/user1/pic.jpg?sig=2", third.url)
    }

    @Test
    fun `fetchObject falls back to authenticated Stratus download when presigned GET fails`() = runBlocking {
        val bucketUrl = "https://somiq-uploads-development.zohostratus.in"
        val (service, requests) = createService(bucketUrl, projectId = "99887766") { req, _ ->
            when {
                req.url.encodedPath == "/oauth/v2/token" ->
                    HttpStatusCode.OK to """{"access_token":"tok","expires_in":3600}"""

                req.url.encodedPath.endsWith("/bucket/object/signed-url") ->
                    HttpStatusCode.Forbidden to """{"status":"failure","message":"signed-url disabled"}"""

                req.url.toString() == "$bucketUrl/user1/photo.png" ->
                    HttpStatusCode.OK to "PNGDATA"

                else -> HttpStatusCode.NotFound to "unexpected ${req.url}"
            }
        }

        val result = service.fetchObject("user1/photo.png") as MediaFetchResult.Bytes
        assertEquals("image/png", result.contentType)
        assertEquals("PNGDATA", result.bytes.decodeToString())
        assertEquals("Zoho-oauthtoken tok", requests.last().headers[HttpHeaders.Authorization])
    }
}
