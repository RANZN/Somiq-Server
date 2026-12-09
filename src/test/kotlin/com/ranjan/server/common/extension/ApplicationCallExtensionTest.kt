package com.ranjan.server.common.extension

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationCallExtensionTest {

    @Test
    fun `test baseUrl behind reverse proxy returns https and strips internal container port`() = testApplication {
        routing {
            get("/test-base-url") {
                call.respondText(call.baseUrl())
            }
        }

        val response = client.get("/test-base-url") {
            header("X-Forwarded-Proto", "https")
            header("X-Forwarded-Host", "somiq-backend.catalyst.zohoscratch.com")
        }

        assertEquals("https://somiq-backend.catalyst.zohoscratch.com", response.bodyAsText())
    }

    @Test
    fun `test baseUrl behind reverse proxy with non-standard forwarded port preserves port`() = testApplication {
        routing {
            get("/test-base-url") {
                call.respondText(call.baseUrl())
            }
        }

        val response = client.get("/test-base-url") {
            header("X-Forwarded-Proto", "https")
            header("X-Forwarded-Host", "api.example.com")
            header("X-Forwarded-Port", "8443")
        }

        assertEquals("https://api.example.com:8443", response.bodyAsText())
    }

    @Test
    fun `test baseUrl behind reverse proxy with port in host header strips standard 443`() = testApplication {
        routing {
            get("/test-base-url") {
                call.respondText(call.baseUrl())
            }
        }

        val response = client.get("/test-base-url") {
            header("X-Forwarded-Proto", "https")
            header("X-Forwarded-Host", "somiq-backend.catalyst.zohoscratch.com:443")
        }

        assertEquals("https://somiq-backend.catalyst.zohoscratch.com", response.bodyAsText())
    }

    @Test
    fun `test baseUrl infers https when proxy passes port 443 without X-Forwarded-Proto`() = testApplication {
        routing {
            get("/test-base-url") {
                call.respondText(call.baseUrl())
            }
        }

        val response = client.get("/test-base-url") {
            header("X-Forwarded-Host", "somiq.development.catalystappsail.in")
            header("X-Forwarded-Port", "443")
        }

        assertEquals("https://somiq.development.catalystappsail.in", response.bodyAsText())
    }

    @Test
    fun `test baseUrl infers https when Host includes 443 without forwarded proto`() = testApplication {
        routing {
            get("/test-base-url") {
                call.respondText(call.baseUrl())
            }
        }

        val response = client.get("/test-base-url") {
            header("Host", "somiq.development.catalystappsail.in:443")
        }

        assertEquals("https://somiq.development.catalystappsail.in", response.bodyAsText())
    }
}
