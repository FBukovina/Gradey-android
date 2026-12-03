package com.bukovinafilip.gradey.model

import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Parsed `gradey://pair?v=1&c=<uuid>&t=<secret>` QR payload shown by Gradey for Web.
 * Rejects unexpected or credential-like query parameters before any network call is made.
 */
@Serializable
data class WebPairingPayload(
    val version: Int = 1,
    val challengeID: String,
    val qrSecret: String,
) {
    companion object {
        private val AllowedQueryKeys = setOf("v", "c", "t")

        fun parse(raw: String?): WebPairingPayload? {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 } ?: return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase()
            if (scheme != "gradey" && scheme != "gradely") return null
            val isPairRoute = uri.host?.lowercase() == "pair" || (uri.host.isNullOrEmpty() && uri.path == "/pair")
            if (!isPairRoute) return null

            val rawQuery = uri.rawQuery?.takeIf { it.isNotEmpty() } ?: return null
            val params = LinkedHashMap<String, String>()
            for (part in rawQuery.split('&')) {
                val eq = part.indexOf('=')
                if (eq <= 0) return null
                val key = runCatching { URLDecoder.decode(part.substring(0, eq), "UTF-8") }.getOrNull() ?: return null
                if (key !in AllowedQueryKeys || params.containsKey(key)) return null
                val value = runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrNull() ?: return null
                params[key] = value
            }

            val parsedVersion = (params["v"] ?: "1").toIntOrNull() ?: return null
            if (parsedVersion != 1) return null

            val rawChallenge = params["c"]?.trim() ?: return null
            val canonicalChallenge = runCatching { UUID.fromString(rawChallenge).toString().lowercase() }.getOrNull() ?: return null
            if (!rawChallenge.equals(canonicalChallenge, ignoreCase = true)) return null

            val secret = params["t"]?.trim() ?: return null
            if (secret.length !in 24..128) return null
            if (!secret.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null

            return WebPairingPayload(
                version = parsedVersion,
                challengeID = canonicalChallenge,
                qrSecret = secret,
            )
        }
    }
}

@Serializable
data class WebPairingChallengePreview(
    @SerialName("challengeId")
    val challengeID: String,
    val browserName: String,
    val osName: String,
    val deviceLabel: String,
    val createdAt: String,
    val expiresAt: String,
)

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
    val browserAndDeviceTitle: String
        get() = deviceLabel.trim().ifEmpty { browserName }

    val hugeiconName: String
        get() {
            val lower = osName.lowercase()
            return when {
                lower.contains("ios") || lower.contains("android") -> "smart-phone-01"
                lower.contains("ipados") || lower.contains("mac") || lower.contains("windows") ||
                    lower.contains("linux") || lower.contains("chrome") -> "laptop"
                else -> "browser"
            }
        }
}
