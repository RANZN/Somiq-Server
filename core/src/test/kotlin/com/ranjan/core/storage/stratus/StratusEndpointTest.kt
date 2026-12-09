package com.ranjan.core.storage.stratus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StratusEndpointTest {

    @Test
    fun `resolve derives development bucket, DC api domain, and environment`() {
        val endpoint = StratusEndpoint.resolve("https://somiq-uploads-development.zohostratus.in/")

        assertEquals("https://somiq-uploads-development.zohostratus.in", endpoint.bucketUrl)
        assertEquals("https://api.catalyst.zoho.in", endpoint.apiDomain)
        assertEquals("somiq-uploads", endpoint.bucketName)
        assertEquals("Development", endpoint.environment)
        assertEquals(
            "https://somiq-uploads-development.zohostratus.in/user1/pic.jpg",
            endpoint.objectUrl("user1/pic.jpg")
        )
    }

    @Test
    fun `resolve derives production bucket and honors overrides`() {
        val endpoint = StratusEndpoint.resolve(
            bucketUrl = "https://somiq-uploads.zohostratus.com",
            bucketNameOverride = "custom-bucket",
            environmentOverride = "Development",
            apiDomainOverride = "https://custom.catalyst.local/"
        )

        assertEquals("https://custom.catalyst.local", endpoint.apiDomain)
        assertEquals("custom-bucket", endpoint.bucketName)
        assertEquals("Development", endpoint.environment)
    }

    @Test
    fun `resolve rejects invalid bucketUrl`() {
        assertFailsWith<IllegalArgumentException> {
            StratusEndpoint.resolve("not-a-url")
        }
    }
}
