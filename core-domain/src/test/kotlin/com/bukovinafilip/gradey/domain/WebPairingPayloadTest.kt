package com.bukovinafilip.gradey.domain

import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.WebPairingPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebPairingPayloadTest {
    private val validChallenge = "550e8400-e29b-41d4-a716-446655440000"
    private val validSecret = "AbCdEfGhIjKlMnOpQrStUvWxYz012345_-ab"

    @Test
    fun parsesValidGradeyAndGradelyPairingURIs() {
        val parsed = WebPairingPayload.parse("gradey://pair?v=1&c=${validChallenge.uppercase()}&t=$validSecret")
        assertEquals(WebPairingPayload(1, validChallenge, validSecret), parsed)

        val legacy = WebPairingPayload.parse("gradely:///pair?c=$validChallenge&t=$validSecret")
        assertEquals(WebPairingPayload(1, validChallenge, validSecret), legacy)
    }

    @Test
    fun rejectsMalformedOrCredentialStuffedPayloads() {
        assertNull(WebPairingPayload.parse(null))
        assertNull(WebPairingPayload.parse(""))
        assertNull(WebPairingPayload.parse("https://gradey.app/pair?v=1&c=$validChallenge&t=$validSecret"))
        assertNull(WebPairingPayload.parse("gradey://today?v=1&c=$validChallenge&t=$validSecret"))
        assertNull(WebPairingPayload.parse("gradey://pair?v=2&c=$validChallenge&t=$validSecret"))
        assertNull(WebPairingPayload.parse("gradey://pair?v=1&c=not-a-uuid&t=$validSecret"))
        assertNull(WebPairingPayload.parse("gradey://pair?v=1&c=$validChallenge&t=short"))
        assertNull(WebPairingPayload.parse("gradey://pair?v=1&c=$validChallenge&t=$validSecret&password=leak"))
        assertNull(WebPairingPayload.parse("gradey://pair?v=1&c=$validChallenge&c=$validChallenge&t=$validSecret"))
    }

    @Test
    fun choosesDeviceIconAndTitleCleanly() {
        val mac = LinkedWebDevice(
            id = "s1",
            provider = SchoolProvider.BAKALARI,
            studentName = "Student",
            browserName = "Safari",
            osName = "macOS",
            deviceLabel = "  ",
            firstLoginAt = "2026-11-25T10:00:00Z",
            lastActiveAt = "2026-11-25T10:05:00Z",
            expiresAt = "2026-12-25T10:00:00Z",
        )
        assertEquals("Safari", mac.browserAndDeviceTitle)
        assertEquals("laptop", mac.hugeiconName)
        assertEquals("smart-phone-01", mac.copy(osName = "Android 16").hugeiconName)
        assertEquals("browser", mac.copy(osName = "UnknownOS").hugeiconName)
    }
}
