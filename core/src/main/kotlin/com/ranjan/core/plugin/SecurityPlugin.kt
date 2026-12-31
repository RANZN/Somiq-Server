package com.ranjan.core.plugin

import com.ranjan.core.config.JwtConfig
import io.ktor.http.HttpHeaders
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.request.path

fun Application.configureSecurity(config: JwtConfig) {
    install(Authentication) {
        jwt(JwtConfig.NAME) {
            verifier(config.verifier)
            authHeader { call ->
                call.request.parseAuthorizationHeader()
                    ?: call.takeIf {
                        it.request.headers[HttpHeaders.Upgrade].equals("websocket", ignoreCase = true) ||
                            it.request.path().endsWith("/chat/ws")
                    }
                        ?.request?.queryParameters?.get("token")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { HttpAuthHeader.Single("Bearer", it) }
            }
            validate { credential ->
                val userId = credential.payload.getClaim(JwtConfig.Claims.USER_ID).asString()
                if (userId != null) JWTPrincipal(credential.payload)
                else null
            }
        }
        jwt(JwtConfig.SIGNUP_NAME) {
            verifier(config.signupVerifier)
            validate { credential ->
                val phone = credential.payload.getClaim(JwtConfig.Claims.PHONE).asString()
                if (phone != null) JWTPrincipal(credential.payload)
                else null
            }
        }
    }
}