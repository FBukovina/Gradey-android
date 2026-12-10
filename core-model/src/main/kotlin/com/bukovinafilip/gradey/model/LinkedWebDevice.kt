package com.bukovinafilip.gradey.model

import kotlinx.serialization.Serializable

@Serializable
data class LinkedWebDevice(
    val id: String,
    val provider: SchoolProvider,
    val studentName: String,
    val className: String? = null,
    val schoolName: String? = null,
    val browserName: String,
    val osName: String,
    val deviceLabel: String,
    val firstLoginAt: String,
    val lastActiveAt: String,
    val expiresAt: String,
) {
    val title: String get() = deviceLabel.trim().ifEmpty { browserName }
}

@Serializable
data class WebPairingPreview(
    val challengeId: String,
    val browserName: String,
    val osName: String,
    val deviceLabel: String,
    val createdAt: String,
    val expiresAt: String,
)

@Serializable
class WebPairingApproval(val device: LinkedWebDevice, val confirmationCode: String? = null)
