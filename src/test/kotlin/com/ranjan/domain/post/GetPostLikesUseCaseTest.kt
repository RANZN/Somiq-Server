package com.ranjan.domain.post

import com.ranjan.core.exception.ResourceNotFoundException
import com.ranjan.domain.common.model.PaginationRequest
import com.ranjan.domain.common.model.PaginationResult
import com.ranjan.domain.common.model.UserResponse
import com.ranjan.domain.post.model.PostResponse
import com.ranjan.domain.post.model.ToggleResponse
import com.ranjan.domain.post.model.UpdatePostRequest
import com.ranjan.domain.post.repository.PostRepository
import com.ranjan.domain.post.usecase.GetPostLikesUseCase
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GetPostLikesUseCaseTest {

    @Test
    fun `getPostLikes returns likers when post exists and ResourceNotFoundException when missing`() = runBlocking {
        val likers = listOf(
            UserResponse(
                userId = "11111111-1111-1111-1111-111111111111",
                name = "Ranjan",
                username = "ranjan",
                profilePictureUrl = "/uploads/11111111-1111-1111-1111-111111111111/profile_pic/a.jpg"
            )
        )
        val repo = object : PostRepository {
            override suspend fun exists(postId: String) = postId == "post-1"
            override suspend fun getPostLikes(postId: String, pagination: PaginationRequest) =
                PaginationResult(likers, null)

            override suspend fun createPost(userId: UUID, caption: String, mediaUrls: List<String>): PostResponse =
                error("unused")
            override suspend fun getPosts(userId: UUID?, pagination: PaginationRequest): PaginationResult<PostResponse> =
                error("unused")
            override suspend fun getPostsByAuthor(authorId: UUID, viewerId: UUID?, pagination: PaginationRequest): PaginationResult<PostResponse> =
                error("unused")
            override suspend fun getBookmarkedPosts(userId: UUID, pagination: PaginationRequest): PaginationResult<PostResponse> =
                error("unused")
            override suspend fun getPostById(id: String): PostResponse? = error("unused")
            override suspend fun updatePost(postId: String, request: UpdatePostRequest): PostResponse = error("unused")
            override suspend fun deletePost(postId: String) = Unit
            override suspend fun toggleLike(userId: UUID, postId: String): ToggleResponse = error("unused")
            override suspend fun toggleBookmark(userId: UUID, postId: String): ToggleResponse = error("unused")
        }

        val useCase = GetPostLikesUseCase(repo)
        val ok = useCase.execute("post-1", PaginationRequest(limit = 30))
        assertTrue(ok.isSuccess)
        assertEquals(likers, ok.getOrThrow().data)

        val missing = useCase.execute("missing", PaginationRequest(limit = 30))
        assertTrue(missing.exceptionOrNull() is ResourceNotFoundException)
    }
}
