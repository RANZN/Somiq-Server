package com.ranjan.chat.api

import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

fun Route.conversationRoutes() {
    val controller by inject<ConversationController>()

    route("/conversations") {
        get { controller.getConversations(call) }
        get("/{id}") { controller.getConversation(call) }
        post { controller.createConversation(call) }
        post("/{id}/read") { controller.markAsRead(call) }
    }
}
