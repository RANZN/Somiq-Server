package com.ranjan.server.common.mapper

import com.ranjan.core.storage.MediaStorageService
import com.ranjan.domain.account.model.ProfileResponse
import com.ranjan.domain.auth.model.AuthResponse
import com.ranjan.domain.auth.model.VerifyOtpResponse
import com.ranjan.domain.comment.model.CommentResponse
import com.ranjan.domain.common.model.PaginationResult
import com.ranjan.domain.common.model.UserResponse
import com.ranjan.domain.notification.model.NotificationResponse
import com.ranjan.domain.post.model.PostResponse
import com.ranjan.domain.reel.model.ReelResponse
import com.ranjan.domain.search.model.SearchResult
import com.ranjan.domain.story.model.StoryResponse

private fun String?.resolveMediaUrl(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): String? = this?.takeIf { it.isNotBlank() }?.let {
    mediaStorageService.getUrlForRelativePath(baseUrl, it)
}

fun UserResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): UserResponse = copy(
    profilePictureUrl = profilePictureUrl.resolveMediaUrl(baseUrl, mediaStorageService)
)

fun AuthResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): AuthResponse = copy(
    user = user.withAbsoluteUrls(baseUrl, mediaStorageService)
)

fun VerifyOtpResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): VerifyOtpResponse = copy(
    user = user?.withAbsoluteUrls(baseUrl, mediaStorageService)
)

fun ProfileResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): ProfileResponse = copy(
    user = user.withAbsoluteUrls(baseUrl, mediaStorageService)
)

fun PostResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): PostResponse = copy(
    authorProfilePictureUrl = authorProfilePictureUrl.resolveMediaUrl(baseUrl, mediaStorageService),
    mediaUrls = mediaUrls.map { mediaStorageService.getUrlForRelativePath(baseUrl, it) }
)

fun StoryResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): StoryResponse = copy(
    mediaUrl = mediaStorageService.getUrlForRelativePath(baseUrl, mediaUrl),
    authorProfilePictureUrl = authorProfilePictureUrl.resolveMediaUrl(baseUrl, mediaStorageService)
)

fun ReelResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): ReelResponse = copy(
    videoUrl = mediaStorageService.getUrlForRelativePath(baseUrl, videoUrl),
    thumbnailUrl = thumbnailUrl.resolveMediaUrl(baseUrl, mediaStorageService),
    authorProfilePictureUrl = authorProfilePictureUrl.resolveMediaUrl(baseUrl, mediaStorageService)
)

fun CommentResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): CommentResponse = copy(
    authorProfilePictureUrl = authorProfilePictureUrl.resolveMediaUrl(baseUrl, mediaStorageService)
)

fun NotificationResponse.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): NotificationResponse = copy(
    actorProfilePictureUrl = actorProfilePictureUrl.resolveMediaUrl(baseUrl, mediaStorageService)
)

fun SearchResult.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): SearchResult = copy(
    users = users.map { it.withAbsoluteUrls(baseUrl, mediaStorageService) },
    posts = posts.map { it.withAbsoluteUrls(baseUrl, mediaStorageService) },
    reels = reels.map { it.withAbsoluteUrls(baseUrl, mediaStorageService) }
)

inline fun <T> PaginationResult<T>.mapItems(transform: (T) -> T): PaginationResult<T> = copy(
    data = data.map(transform)
)
