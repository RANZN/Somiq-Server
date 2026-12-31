package com.ranjan.chat.api

import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

fun Route.chatMediaRoutes() {
    val controller by inject<ChatMediaController>()

    route("/conversations/{conversationId}/media") {
        post { controller.uploadMedia(call) }
        get("/{mediaId}") { controller.downloadMedia(call) }
    }
}
