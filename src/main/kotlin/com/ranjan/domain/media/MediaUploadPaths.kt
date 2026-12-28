package com.ranjan.domain.media

import java.util.UUID

/** Somiq-specific media upload subdirectories under the storage root. */
object MediaUploadPaths {
    const val TYPE_PROFILE_PIC = "profile_pic"
    const val TYPE_CHAT = "chat"
    private const val PROFILE_PIC_DIR = "profile_pic"
    private const val POSTS_DIR = "posts"
    private const val CHAT_DIR = "chat"
    private const val SIGNUP_DIR = "signup"

    fun profilePicSubDir(userId: UUID): String = "$userId/$PROFILE_PIC_DIR"

    fun postSubDir(userId: UUID, timestampPrefix: String): String =
        "$userId/$POSTS_DIR/${timestampPrefix.trim('/')}"

    fun chatSubDir(userId: UUID, timestampPrefix: String): String =
        "$userId/$CHAT_DIR/${timestampPrefix.trim('/')}"

    fun signupProfilePicSubDir(phone: String): String {
        val phoneClean = phone.filter { it.isLetterOrDigit() }
        return "$SIGNUP_DIR/$phoneClean/$PROFILE_PIC_DIR"
    }

    fun forAuthenticatedUser(userId: UUID, type: String?, timestampPrefix: String): String =
        when (type) {
            TYPE_PROFILE_PIC -> profilePicSubDir(userId)
            TYPE_CHAT -> chatSubDir(userId, timestampPrefix)
            else -> postSubDir(userId, timestampPrefix)
        }
}
