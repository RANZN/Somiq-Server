package com.ranjan.chat.api

import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

fun Route.chatKeyRoutes() {
    val controller by inject<ChatKeyController>()

    route("/chat/keys") {
        put { controller.registerKey(call) }
        get("/{userId}") { controller.getUserKeys(call) }
        post("/batch") { controller.getBatchKeys(call) }
        delete("/{deviceId}") { controller.revokeKey(call) }
    }
}
