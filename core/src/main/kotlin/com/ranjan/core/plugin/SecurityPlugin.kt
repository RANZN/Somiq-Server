package com.ranjan.core.plugin

import com.ranjan.core.config.JwtConfig
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*

fun Application.configureSecurity(config: JwtConfig) {
    install(Authentication) {
        jwt(JwtConfig.NAME) {
            verifier(config.verifier)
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