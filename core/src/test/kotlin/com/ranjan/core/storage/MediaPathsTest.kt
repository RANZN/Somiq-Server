package com.ranjan.core.storage

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaPathsTest {

    @Test
    fun `objectKey normalizes leading and trailing slashes`() {
        assertEquals("user/profile.jpg", MediaPaths.objectKey("user", "profile.jpg"))
        assertEquals("user/posts/123/img.png", MediaPaths.objectKey("/user/posts/123/", "/img.png"))
        assertEquals("avatar.webp", MediaPaths.objectKey("", "/avatar.webp"))
    }

    @Test
    fun `publicPath builds canonical uploads route path`() {
        assertEquals("/uploads/user/profile.jpg", MediaPaths.publicPath("user", "profile.jpg"))
        assertEquals("/uploads/user/posts/img.png", MediaPaths.publicPath("/user/posts/", "/img.png"))
        assertEquals("/custom/user/img.png", MediaPaths.publicPath("user", "img.png", prefix = "custom/"))
    }
}
