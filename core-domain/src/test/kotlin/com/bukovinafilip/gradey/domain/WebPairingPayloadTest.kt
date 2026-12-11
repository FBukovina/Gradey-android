package com.bukovinafilip.gradey.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebPairingPayloadTest {
    private val id = "0d0e582f-9ea4-4f47-ad5d-5821e0d35500"
    private val secret = "sample_secret-0123456789AB"
    private val query = "v=1&c=$id&t=$secret"

    @Test fun acceptsBrowserQrAndLegacyScheme() {
        for (url in listOf("gradey://pair?$query", "gradely:/pair?$query")) {
            val pairing = WebPairingPayload.parse(url)
            assertEquals(id, pairing?.challengeId)
            assertEquals(secret, pairing?.qrSecret)
        }
    }

    @Test fun rejectsMalformedAmbiguousAndNonPairingLinks() {
        listOf(
            "https://pair?$query", "gradey://settings/pair?$query", "gradey://pair/admin?$query",
            "gradey://pair?$query&t=$secret", "gradey://pair?$query&password=extra",
            "gradey://pair?v=2&c=$id&t=$secret", "gradey://pair?c=1-1-1-1-1&t=$secret",
            "gradey://pair?c=$id&t=short", "gradey://pair?$query#fragment",
        ).forEach { assertNull(it, WebPairingPayload.parse(it)) }
    }
}
