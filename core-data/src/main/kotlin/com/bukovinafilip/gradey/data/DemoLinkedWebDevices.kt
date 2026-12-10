package com.bukovinafilip.gradey.data

import com.bukovinafilip.gradey.domain.LinkedWebDevices
import com.bukovinafilip.gradey.domain.WebPairingPayload
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingApproval
import com.bukovinafilip.gradey.model.WebPairingPreview
import java.time.Instant
import java.util.UUID

internal class DemoLinkedWebDevices : LinkedWebDevices {
    private val devices = mutableListOf(device("Chrome", "Windows", "Chrome on Windows"))

    override suspend fun list() = devices.toList()

    override suspend fun inspect(payload: WebPairingPayload): WebPairingPreview {
        val now = Instant.now()
        return WebPairingPreview(payload.challengeId, "Firefox", "Linux", "Firefox on Linux", now.toString(), now.plusSeconds(60).toString())
    }

    override suspend fun approve(payload: WebPairingPayload, school: StoredSession, user: UserResponse?): WebPairingApproval {
        val device = device("Firefox", "Linux", "Firefox on Linux").copy(
            provider = school.provider, studentName = user?.fullName ?: "Alex Novak", schoolName = user?.schoolName,
        )
        devices.add(0, device)
        return WebPairingApproval(device, "123456")
    }

    override suspend fun reject(payload: WebPairingPayload) = Unit
    override suspend fun revoke(id: String) { devices.removeAll { it.id == id } }
    override suspend fun revokeAll() { devices.clear() }

    private fun device(browser: String, os: String, label: String): LinkedWebDevice {
        val now = Instant.now()
        return LinkedWebDevice(
            UUID.randomUUID().toString(), SchoolProvider.BAKALARI, "Alex Novak",
            browserName = browser, osName = os, deviceLabel = label, firstLoginAt = now.toString(),
            lastActiveAt = now.toString(), expiresAt = now.plusSeconds(86_400).toString(),
        )
    }
}
