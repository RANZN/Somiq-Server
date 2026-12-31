package com.ranjan.domain.media

import com.ranjan.core.storage.MediaPaths
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class MediaUploadPathsTest {

    @Test
    fun `media upload paths standardize on uploads userId posts and profile_pic`() {
        val userId = UUID.fromString("11111111-1111-1111-1111-111111111111")

        val profileSubDir = MediaUploadPaths.forAuthenticatedUser(userId, MediaUploadPaths.TYPE_PROFILE_PIC, "12345")
        assertEquals(profileSubDir, "$userId/profile_pic")
        assertEquals(
            MediaPaths.publicPath(profileSubDir, "avatar.jpg"),
            "/uploads/$userId/profile_pic/avatar.jpg"
        )

        val postSubDir = MediaUploadPaths.forAuthenticatedUser(userId, null, "12345")
        assertEquals(postSubDir, "$userId/posts/12345")
        assertEquals(
            MediaPaths.publicPath(postSubDir, "photo.png"),
            "/uploads/$userId/posts/12345/photo.png"
        )

        val chatSubDir = MediaUploadPaths.forAuthenticatedUser(userId, MediaUploadPaths.TYPE_CHAT, "12345")
        assertEquals("$userId/chat/12345", chatSubDir)
        assertEquals(
            "/uploads/$userId/chat/12345/clip.mp4",
            MediaPaths.publicPath(chatSubDir, "clip.mp4")
        )

        val signupSubDir = MediaUploadPaths.signupProfilePicSubDir("+91-9999999999")
        assertEquals("signup/919999999999/profile_pic", signupSubDir)
        assertEquals(
            "/uploads/signup/919999999999/profile_pic/avatar.webp",
            MediaPaths.publicPath(signupSubDir, "avatar.webp")
        )
    }
}
