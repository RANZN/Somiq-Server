package com.ranjan.core.storage

import com.ranjan.core.storage.gcs.GcsStorageUrlResolver
import com.ranjan.core.storage.local.LocalStorageUrlResolver
import com.ranjan.core.storage.stratus.StratusStorageUrlResolver
import kotlin.test.Test
import kotlin.test.assertEquals

class StorageUrlResolverTest {

    @Test
    fun `test LocalStorageUrlResolver buildFileUrl and resolveRelativePath`() {
        val resolver = LocalStorageUrlResolver(uploadsDir = "uploads")

        assertEquals(
            "https://api.example.com/uploads/user/profile.jpg",
            resolver.buildFileUrl("https://api.example.com", "user", "profile.jpg")
        )
        assertEquals(
            "https://api.example.com/uploads/user/profile.jpg",
            resolver.buildFileUrl("https://api.example.com/", "/user/", "/profile.jpg")
        )

        // Relative path resolution
        assertEquals(
            "https://api.example.com/uploads/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com", "uploads/user/post.jpg")
        )
        assertEquals(
            "https://api.example.com/uploads/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com/", "/uploads/user/post.jpg")
        )

        // Absolute URLs remain unchanged
        assertEquals(
            "https://cdn.example.com/photo.jpg",
            resolver.resolveRelativePath("https://api.example.com", "https://cdn.example.com/photo.jpg")
        )
    }

    @Test
    fun `test GcsStorageUrlResolver buildFileUrl and resolveRelativePath`() {
        val resolver = GcsStorageUrlResolver("https://storage.googleapis.com/somiq-bucket")

        assertEquals(
            "https://storage.googleapis.com/somiq-bucket/user/profile.jpg",
            resolver.buildFileUrl("https://api.example.com", "user", "profile.jpg")
        )

        // Stripping legacy uploads prefix (with or without leading slash)
        assertEquals(
            "https://storage.googleapis.com/somiq-bucket/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com", "uploads/user/post.jpg")
        )
        assertEquals(
            "https://storage.googleapis.com/somiq-bucket/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com", "/uploads/user/post.jpg")
        )
        assertEquals(
            "https://storage.googleapis.com/somiq-bucket/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com", "user/post.jpg")
        )

        // Absolute URLs remain unchanged
        assertEquals(
            "https://custom-domain.com/photo.jpg",
            resolver.resolveRelativePath("https://api.example.com", "https://custom-domain.com/photo.jpg")
        )
    }

    @Test
    fun `test StratusStorageUrlResolver routes through server uploads when publicRead is false`() {
        val resolver = StratusStorageUrlResolver(
            bucketUrl = "https://somiq-uploads-development.zohostratus.in",
            publicRead = false
        )

        assertEquals(
            "https://api.example.com/uploads/user/profile.jpg",
            resolver.buildFileUrl("https://api.example.com/", "user", "profile.jpg")
        )
        assertEquals(
            "https://api.example.com/uploads/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com", "uploads/user/post.jpg")
        )
        // Legacy persisted direct Stratus URLs and signed URLs are normalized to canonical server route
        assertEquals(
            "https://api.example.com/uploads/user/profile.jpg",
            resolver.resolveRelativePath(
                "https://api.example.com",
                "https://somiq-uploads-development.zohostratus.in/user/profile.jpg"
            )
        )
        assertEquals(
            "https://api.example.com/uploads/user/profile.jpg",
            resolver.resolveRelativePath(
                "https://api.example.com",
                "https://somiq-uploads-development.zohostratus.in/_signed/user/profile.jpg?stsSignature=abc"
            )
        )
        // Stale host /uploads/ URLs are normalized to current baseUrl
        assertEquals(
            "https://api.example.com/uploads/user/profile.jpg",
            resolver.resolveRelativePath("https://api.example.com", "http://localhost:9000/uploads/user/profile.jpg")
        )
        // External URLs remain untouched
        assertEquals(
            "https://cdn.example.com/avatar.png",
            resolver.resolveRelativePath("https://api.example.com", "https://cdn.example.com/avatar.png")
        )
    }

    @Test
    fun `test StratusStorageUrlResolver uses direct bucket URL when publicRead is true`() {
        val resolver = StratusStorageUrlResolver(
            bucketUrl = "https://somiq-uploads-development.zohostratus.in/",
            publicRead = true
        )

        assertEquals(
            "https://somiq-uploads-development.zohostratus.in/user/profile.jpg",
            resolver.buildFileUrl("https://api.example.com", "user", "profile.jpg")
        )
        assertEquals(
            "https://somiq-uploads-development.zohostratus.in/user/post.jpg",
            resolver.resolveRelativePath("https://api.example.com", "uploads/user/post.jpg")
        )
    }
}
