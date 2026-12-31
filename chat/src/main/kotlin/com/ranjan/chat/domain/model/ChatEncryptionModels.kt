package com.ranjan.chat.domain.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

object ChatEncryptionDefaults {
    const val ALGORITHM_X25519_AES_GCM = "X25519-AES-256-GCM"
}

@Serializable
data class DevicePublicKey(
    val userId: String,
    val deviceId: String,
    val publicKey: String,
    val algorithm: String = ChatEncryptionDefaults.ALGORITHM_X25519_AES_GCM,
    val keyVersion: Int = 1,
    val updatedAt: Instant
)

@Serializable
data class RegisterPublicKeyRequest(
    val deviceId: String,
    val publicKey: String,
    val algorithm: String = ChatEncryptionDefaults.ALGORITHM_X25519_AES_GCM
)

@Serializable
data class BatchKeyLookupRequest(
    val userIds: List<String>
)

@Serializable
data class EncryptedKeyEnvelope(
    val recipientUserId: String,
    val recipientDeviceId: String = "",
    val wrappedKey: String,
    val ephemeralPublicKey: String? = null,
    val keyNonce: String? = null
)

@Serializable
data class ChatMediaUploadResponse(
    val mediaId: String,
    val mediaUrl: String,
    val sizeBytes: Long
)
