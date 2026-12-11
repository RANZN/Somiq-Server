package com.ranjan.server.comment

import com.ranjan.core.exception.ForbiddenException
import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.core.exception.ValidationException
import com.ranjan.core.model.ErrorResponse
import com.ranjan.domain.comment.model.CreateCommentRequest
import com.ranjan.domain.comment.model.UpdateCommentRequest
import com.ranjan.domain.comment.usecase.*
import com.ranjan.domain.common.model.PaginationRequest
import com.ranjan.server.common.extension.userId
import com.ranjan.server.common.extension.userIdOrNull
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import org.slf4j.LoggerFactory

class CommentController(
    private val createCommentUseCase: CreateCommentUseCase,
    private val getCommentsUseCase: GetCommentsUseCase,
    private val updateCommentUseCase: UpdateCommentUseCase,
    private val deleteCommentUseCase: DeleteCommentUseCase,
    private val toggleLikeUseCase: ToggleCommentLikeUseCase,
) {
    private val logger = LoggerFactory.getLogger(CommentController::class.java)

    suspend fun getComments(call: ApplicationCall) {
        val params = call.request.queryParameters
        val postId = params["postId"]?.takeIf { it.isNotBlank() }
        val reelId = params["reelId"]?.takeIf { it.isNotBlank() }
        val parentCommentId = params["parentCommentId"]?.takeIf { it.isNotBlank() }
        val viewerId = call.userIdOrNull()

        if (postId == null && reelId == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Either postId or reelId is required"))
            return
        }

        val pagination = PaginationRequest(
            cursor = params["after"]?.takeIf { it.isNotBlank() },
            limit = (params["limit"]?.toIntOrNull() ?: 20).coerceIn(1, 100)
        )

        val result = getCommentsUseCase.execute(postId, reelId, parentCommentId, viewerId, pagination)

        result.onSuccess { page ->
            call.respond(HttpStatusCode.OK, page)
        }.onFailure { ex ->
            when (ex) {
                is IllegalArgumentException, is ValidationException ->
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse(ex.message ?: "Invalid request"))
                else ->
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        ErrorResponse("Failed to load comments")
                    )
            }
        }
    }

    suspend fun createComment(call: ApplicationCall) {
        val userId = try {
            call.userId()
        } catch (_: Exception) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Login required to comment"))
            return
        }

        val commentRequest = try {
            call.receive<CreateCommentRequest>()
        } catch (_: Exception) {
            call.respond(
                HttpStatusCode.BadRequest,
                ErrorResponse("Invalid request format")
            )
            return
        }

        val postId = call.request.queryParameters["postId"]?.takeIf { it.isNotBlank() }
            ?: commentRequest.postId?.takeIf { it.isNotBlank() }
        val reelId = call.request.queryParameters["reelId"]?.takeIf { it.isNotBlank() }
            ?: commentRequest.reelId?.takeIf { it.isNotBlank() }

        if (postId == null && reelId == null) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Either postId or reelId is required"))
            return
        }

        val result = createCommentUseCase.execute(userId, postId, reelId, commentRequest)

        result.onSuccess {
            call.respond(HttpStatusCode.Created, it)
        }.onFailure { ex ->
            when (ex) {
                is ForbiddenException, is ResourceNotFoundException -> throw ex
                is IllegalArgumentException, is ValidationException ->
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse(ex.message ?: "Invalid comment request")
                    )
                else ->
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        ErrorResponse("Failed to create comment")
                    )
            }
        }
    }

    suspend fun updateComment(call: ApplicationCall) {
        val userId = try {
            call.userId()
        } catch (_: Exception) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Login required"))
            return
        }

        val commentId = call.parameters["commentId"]
        if (commentId.isNullOrEmpty()) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Comment id required"))
            return
        }

        val updateRequest = try {
            call.receive<UpdateCommentRequest>()
        } catch (_: Exception) {
            call.respond(
                HttpStatusCode.BadRequest,
                ErrorResponse("Invalid request format")
            )
            return
        }

        val result = updateCommentUseCase.execute(userId, commentId, updateRequest)

        result.onSuccess {
            call.respond(HttpStatusCode.OK, it)
        }.onFailure { ex ->
            when (ex) {
                is ForbiddenException, is ResourceNotFoundException -> throw ex
                is IllegalArgumentException, is ValidationException ->
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse(ex.message ?: "Failed to update comment")
                    )
                else ->
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        ErrorResponse("Failed to update comment")
                    )
            }
        }
    }

    suspend fun deleteComment(call: ApplicationCall) {
        val userId = try {
            call.userId()
        } catch (_: Exception) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Login required"))
            return
        }

        val commentId = call.parameters["commentId"]
        if (commentId.isNullOrEmpty()) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Comment id required"))
            return
        }

        val result = deleteCommentUseCase.execute(userId, commentId)

        result.onSuccess {
            call.respond(HttpStatusCode.OK, mapOf("message" to "Comment deleted"))
        }.onFailure { ex ->
            when (ex) {
                is ForbiddenException, is ResourceNotFoundException -> throw ex
                else ->
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        ErrorResponse("Failed to delete comment")
                    )
            }
        }
    }

    suspend fun toggleLike(call: ApplicationCall) {
        val userId = try {
            call.userId()
        } catch (_: Exception) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Login required to like"))
            return
        }

        val commentId = call.parameters["commentId"]
        if (commentId.isNullOrEmpty()) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Comment id required"))
            return
        }

        val result = toggleLikeUseCase.execute(userId, commentId)

        result.onSuccess {
            call.respond(HttpStatusCode.OK, it)
        }.onFailure { ex ->
            when (ex) {
                is ResourceNotFoundException -> throw ex
                else -> {
                    logger.error("Failed to toggle comment like for commentId={}", commentId, ex)
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        ErrorResponse("Failed to update like status")
                    )
                }
            }
        }
    }
}