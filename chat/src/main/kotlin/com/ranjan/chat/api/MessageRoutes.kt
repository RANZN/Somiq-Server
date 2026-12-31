package com.ranjan.chat.api

import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

fun Route.messageRoutes() {
    val controller by inject<MessageController>()

    route("/conversations/{conversationId}/messages") {
        get { controller.getMessages(call) }
        post { controller.sendMessage(call) }
        patch("/{messageId}") { controller.editMessage(call) }
        delete("/{messageId}") { controller.deleteMessage(call) }
        post("/{messageId}/reactions") { controller.toggleReaction(call) }
    }
}
