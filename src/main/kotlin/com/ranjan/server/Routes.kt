package com.ranjan.server

import com.ranjan.chat.api.chatKeyRoutes
import com.ranjan.chat.api.chatMediaRoutes
import com.ranjan.chat.api.chatSocketRoutes
import com.ranjan.chat.api.conversationRoutes
import com.ranjan.chat.api.messageRoutes
import com.ranjan.core.config.JwtConfig
import com.ranjan.server.account.accountRoutes
import com.ranjan.server.auth.authRoutes
import com.ranjan.server.collection.collectionRoutes
import com.ranjan.server.comment.commentRoutes
import com.ranjan.server.media.mediaRoutes
import com.ranjan.server.notification.notificationRoutes
import com.ranjan.server.post.postRoutes
import com.ranjan.server.reel.reelRoutes
import com.ranjan.server.search.searchRoutes
import com.ranjan.server.story.storyRoutes
import com.ranjan.server.system.systemRoutes
import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

fun Application.configureRoutes() {
    systemRoutes()
    authRoutes()
    mediaRoutes()
    postRoutes()
    reelRoutes()
    commentRoutes()
    notificationRoutes()
    storyRoutes()
    collectionRoutes()
    searchRoutes()
    accountRoutes()

    routing {
        authenticate(JwtConfig.NAME) {
            route("/v1") {
                chatSocketRoutes()
                chatKeyRoutes()
                chatMediaRoutes()
                conversationRoutes()
                messageRoutes()
            }
        }
    }
}
