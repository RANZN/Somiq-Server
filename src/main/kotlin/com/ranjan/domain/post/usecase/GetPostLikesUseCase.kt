package com.ranjan.domain.post.usecase

import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.domain.common.model.PaginationRequest
import com.ranjan.domain.common.model.PaginationResult
import com.ranjan.domain.common.model.UserResponse
import com.ranjan.domain.post.repository.PostRepository

/** Returns the paginated list of users who liked a post. */
class GetPostLikesUseCase(
    private val postRepository: PostRepository
) {
    suspend fun execute(
        postId: String,
        pagination: PaginationRequest
    ): Result<PaginationResult<UserResponse>> = runCatching {
        if (!postRepository.exists(postId)) {
            throw ResourceNotFoundException("Post not found")
        }
        postRepository.getPostLikes(postId, pagination)
    }
}
