package com.ranjan.server.common.extension

import com.ranjan.core.config.JwtConfig
import com.ranjan.core.exception.InvalidUserIdException
import com.ranjan.core.exception.UnauthorizedException
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import java.util.*
import io.ktor.server.plugins.origin
import io.ktor.server.request.host
import io.ktor.server.request.port
import io.ktor.http.content.PartData

fun ApplicationCall.userId(): UUID {
    val principal = this.principal<JWTPrincipal>()
        ?: throw IllegalStateException("Invalid or missing authentication token")

    val id = principal.payload
        .getClaim(JwtConfig.Claims.USER_ID)
        .asString()
        ?: throw IllegalStateException("Invalid authentication token")

    return try {
        UUID.fromString(id)
    } catch (_: IllegalArgumentException) {
        throw IllegalStateException("Invalid user ID in token")
    }
}

fun ApplicationCall.userIdOrNull(): UUID? {
    val principal = this.principal<JWTPrincipal>() ?: return null
    val id = principal.payload.getClaim(JwtConfig.Claims.USER_ID).asString() ?: return null
    return try {
        UUID.fromString(id)
    } catch (_: IllegalArgumentException) {
        null
    }
}

fun ApplicationCall.getUserIdAndViewerId(): Pair<UUID, UUID?> {

    val viewerId = userIdOrNull()

    val userId = parameters["userId"]?.let {
        runCatching { UUID.fromString(it) }
            .getOrElse { throw InvalidUserIdException() }
    } ?: runCatching { userId() }
        .getOrElse { throw UnauthorizedException() }

    return userId to viewerId
}

fun ApplicationCall.baseUrl(): String {
    val headers = request.headers

    val forwardedHost = headers["X-Forwarded-Host"]?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
    val hostHeader = headers["Host"]?.trim()?.takeIf { it.isNotEmpty() }
    val forwardedProto = headers["X-Forwarded-Proto"]?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
    val forwardedPortHeader = headers["X-Forwarded-Port"]?.substringBefore(',')?.trim()?.toIntOrNull()
    val sslOn = headers["X-Forwarded-Ssl"].equals("on", ignoreCase = true) ||
        headers["Front-End-Https"].equals("on", ignoreCase = true)

    val isForwarded = forwardedProto != null ||
        forwardedHost != null ||
        forwardedPortHeader != null ||
        sslOn

    val hostSource = forwardedHost ?: hostHeader ?: request.host()
    val hasExplicitPort = !hostSource.startsWith("[") && hostSource.contains(':')
    val cleanHost = if (hasExplicitPort) hostSource.substringBefore(':').trim() else hostSource
    val hostPort = if (hasExplicitPort) hostSource.substringAfter(':').trim().toIntOrNull() else null

    val effectivePort = forwardedPortHeader
        ?: hostPort
        ?: if (!isForwarded) request.port() else null

    val scheme = when {
        forwardedProto != null -> forwardedProto.lowercase()
        sslOn -> "https"
        effectivePort == 443 -> "https"
        else -> request.origin.scheme
    }
    val defaultPort = if (scheme == "https") 443 else 80

    return buildString {
        append(scheme)
        append("://")
        append(cleanHost)
        effectivePort
            ?.takeUnless { it == defaultPort }
            ?.let { append(":$it") }
    }
}

fun PartData.FileItem.getExtension(): String {
    val originalName = this.originalFileName
    return if (originalName != null && originalName.contains('.')) {
        originalName.substringAfterLast('.').lowercase()
    } else {
        val contentType = this.contentType
        if (contentType != null) {
            val subtype = contentType.contentSubtype.lowercase()
            when (contentType.contentType.lowercase()) {
                "video" -> when (subtype) {
                    "quicktime" -> "mov"
                    "x-matroska" -> "mkv"
                    "3gpp" -> "3gp"
                    "x-m4v" -> "m4v"
                    else -> subtype.takeIf { it.isNotEmpty() } ?: "mp4"
                }
                "audio" -> when (subtype) {
                    "mpeg" -> "mp3"
                    "x-m4a", "mp4" -> "m4a"
                    "x-wav" -> "wav"
                    else -> subtype.takeIf { it.isNotEmpty() } ?: "m4a"
                }
                "image" -> if (subtype == "jpeg") "jpg" else subtype.takeIf { it.isNotEmpty() } ?: "jpg"
                else -> subtype.takeIf { it.isNotEmpty() } ?: "jpg"
            }
        } else {
            "jpg"
        }
    }
}
