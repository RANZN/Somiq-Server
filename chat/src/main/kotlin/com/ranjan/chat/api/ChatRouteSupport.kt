package com.ranjan.chat.api

import com.ranjan.core.config.JwtConfig
import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.PayloadTooLargeException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.UnauthorizedException
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.model.ErrorResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond

internal fun ApplicationCall.requireChatUserId(): String {
    return principal<JWTPrincipal>()
        ?.payload
        ?.getClaim(JwtConfig.Claims.USER_ID)
        ?.asString()
        ?.takeIf { it.isNotBlank() }
        ?: throw UnauthorizedException()
}

internal suspend inline fun <reified T : Any> ApplicationCall.receiveValidated(): T {
    return try {
        receive<T>()
    } catch (_: Exception) {
        throw ValidationException("Invalid request format")
    }
}

internal suspend fun ApplicationCall.handleFailure(ex: Throwable, fallbackMessage: String) {
    when (ex) {
        is UnauthorizedException,
        is ForbiddenException,
        is ResourceNotFoundException,
        is ValidationException,
        is PayloadTooLargeException -> throw ex
        is IllegalArgumentException -> throw ValidationException(ex.message ?: "Invalid request")
        else -> respond(HttpStatusCode.InternalServerError, ErrorResponse(fallbackMessage))
    }
}
