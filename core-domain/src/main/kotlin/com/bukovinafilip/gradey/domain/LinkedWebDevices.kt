package com.bukovinafilip.gradey.domain

import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingApproval
import com.bukovinafilip.gradey.model.WebPairingPreview
import java.net.URI
import java.util.UUID

class WebPairingPayload private constructor(val challengeId: String, val qrSecret: String) {
    companion object {
        fun parse(raw: String): WebPairingPayload? {
            if (raw.length > 1024) return null
            val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase() !in listOf("gradey", "gradely") || uri.rawFragment != null ||
                uri.rawUserInfo != null || uri.port != -1 ||
                !(uri.host.equals("pair", ignoreCase = true) && uri.rawPath.orEmpty() in listOf("", "/") ||
                    uri.rawAuthority == null && uri.rawPath == "/pair")
            ) return null

            val parameters = mutableMapOf<String, String>()
            for (parameter in uri.rawQuery?.split('&') ?: return null) {
                val pair = parameter.split('=', limit = 2)
                if (pair.size != 2 || pair[0] !in setOf("v", "c", "t") || parameters.put(pair[0], pair[1]) != null) return null
            }
            if ((parameters["v"] ?: "1") != "1") return null
            val challenge = parameters["c"] ?: return null
            val uuid = runCatching { UUID.fromString(challenge).toString() }.getOrNull() ?: return null
            if (!uuid.equals(challenge, ignoreCase = true)) return null
            val secret = parameters["t"]?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{24,128}")) } ?: return null
            return WebPairingPayload(uuid, secret)
        }
    }
}

interface LinkedWebDevices {
    suspend fun list(): List<LinkedWebDevice>
    suspend fun inspect(payload: WebPairingPayload): WebPairingPreview
    suspend fun reject(payload: WebPairingPayload)
    suspend fun approve(payload: WebPairingPayload, school: StoredSession, user: UserResponse?): WebPairingApproval
    suspend fun revoke(id: String)
    suspend fun revokeAll()
}
