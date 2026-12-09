package com.ranjan.server.post

import com.ranjan.core.config.JwtConfig
import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.koin.ktor.ext.inject


fun Application.postRoutes() {
    val postController by inject<PostController>()
    routing {
        route("/v1/posts") {
            // Requires Auth
            authenticate(JwtConfig.NAME) {
                get { postController.getPosts(call) }
                get("/{id}") { postController.getPost(call) }
                get("bookmarks") { postController.getBookmarkedPosts(call) }
                post { postController.createPost(call) }
                put("/{id}") { postController.updatePost(call) }
                delete("/{id}") { postController.deletePost(call) }

                // Interactions
                get("/{id}/likes") { postController.getPostLikes(call) }
                post("/{id}/like") { postController.toggleLike(call) }
                post("/{id}/bookmark") { postController.toggleBookmark(call) }
            }
        }
    }
}