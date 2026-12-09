package com.ranjan.domain.media

import java.util.UUID

/** Somiq-specific media upload subdirectories under the storage root. */
object MediaUploadPaths {
    const val TYPE_PROFILE_PIC = "profile_pic"
    private const val PROFILE_PIC_DIR = "profile_pic"
    private const val POSTS_DIR = "posts"
    private const val SIGNUP_DIR = "signup"

    fun profilePicSubDir(userId: UUID): String = "$userId/$PROFILE_PIC_DIR"

    fun postSubDir(userId: UUID, timestampPrefix: String): String =
        "$userId/$POSTS_DIR/${timestampPrefix.trim('/')}"

    fun signupProfilePicSubDir(phone: String): String {
        val phoneClean = phone.filter { it.isLetterOrDigit() }
        return "$SIGNUP_DIR/$phoneClean/$PROFILE_PIC_DIR"
    }

    fun forAuthenticatedUser(userId: UUID, type: String?, timestampPrefix: String): String =
        if (type == TYPE_PROFILE_PIC) {
            profilePicSubDir(userId)
        } else {
            postSubDir(userId, timestampPrefix)
        }
}
