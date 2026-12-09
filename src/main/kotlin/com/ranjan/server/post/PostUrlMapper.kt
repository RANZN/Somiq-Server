package com.ranjan.server.post

import com.ranjan.core.storage.MediaStorageService
import com.ranjan.domain.common.model.PaginationResult
import com.ranjan.domain.post.model.PostResponse
import com.ranjan.server.common.mapper.mapItems
import com.ranjan.server.common.mapper.withAbsoluteUrls as mapPostUrls

fun PostResponse.withAbsoluteUrls(baseUrl: String, mediaStorageService: MediaStorageService): PostResponse =
    mapPostUrls(baseUrl, mediaStorageService)

fun PaginationResult<PostResponse>.withAbsoluteUrls(
    baseUrl: String,
    mediaStorageService: MediaStorageService
): PaginationResult<PostResponse> = mapItems { it.mapPostUrls(baseUrl, mediaStorageService) }
