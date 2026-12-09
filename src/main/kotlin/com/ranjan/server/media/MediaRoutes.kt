package com.ranjan.server.media

import com.ranjan.core.config.JwtConfig
import com.ranjan.core.config.StorageConfig
import com.ranjan.core.storage.MediaPaths
import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.http.content.staticFiles
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.koin.ktor.ext.inject
import java.io.File

fun Application.mediaRoutes() {
    val mediaController by inject<MediaController>()
    val storageConfig by inject<StorageConfig>()
    routing {
        route("/v1/media") {
            authenticate(JwtConfig.NAME, JwtConfig.SIGNUP_NAME, optional = true) {
                post("/upload") { mediaController.uploadMedia(call) }
            }
        }
        // Serve uploaded files (no auth required for reads)
        when (storageConfig) {
            StorageConfig.Local -> staticFiles(MediaPaths.ROUTE_PREFIX, File(MediaPaths.UPLOADS_DIR))
            is StorageConfig.Stratus,
            is StorageConfig.Gcs -> {
                get("${MediaPaths.ROUTE_PREFIX}/{path...}") { mediaController.serveMedia(call) }
            }
        }
    }
}
