package com.bukovinafilip.gradey.network

import com.bukovinafilip.gradey.domain.AccountFailureException
import com.bukovinafilip.gradey.domain.AccountFailureReason
import com.bukovinafilip.gradey.domain.BakalariClient
import com.bukovinafilip.gradey.model.BakalariCredentials
import com.bukovinafilip.gradey.model.EduPageSessionData
import com.bukovinafilip.gradey.model.GradeyAccount
import com.bukovinafilip.gradey.model.GradeyAuthSession
import com.bukovinafilip.gradey.model.LoginResponse
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingPayload
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SupabaseWebLinkedDevicesClientTest {
    private lateinit var server: MockWebServer
    private lateinit var config: SupabaseConfiguration
    private val auth = GradeyAuthSession("gradey-jwt", account = GradeyAccount("owner-1"))
    private val payload = WebPairingPayload(
        version = 1,
        challengeID = "550e8400-e29b-41d4-a716-446655440000",
        qrSecret = "AbCdEfGhIjKlMnOpQrStUvWxYz012345_-ab",
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        config = SupabaseConfiguration(server.url("/").toString(), "anon-public")
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun listDevicesUsesGetActionAndAuthHeaders() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"devices":[{"id":"web-1","provider":"bakalari","studentName":"Jan Novák","className":"4.B","schoolName":"SSŠVT","browserName":"Chrome","osName":"macOS","deviceLabel":"Chrome · macOS","firstLoginAt":"2026-11-25T10:00:00Z","lastActiveAt":"2026-11-25T10:05:00Z","expiresAt":"2026-12-25T10:00:00Z"}]}""",
            ),
        )
        val devices = SupabaseWebLinkedDevicesClient(config).fetchDevices(auth)
        assertEquals(1, devices.size)
        assertEquals("Chrome", devices.single().browserName)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/functions/v1/web-linked-devices?action=list", request.path)
        assertEquals("Bearer gradey-jwt", request.getHeader("Authorization"))
        assertEquals("anon-public", request.getHeader("apikey"))
        assertEquals("tokens-only-v1", request.getHeader("x-gradey-provider-session"))
    }

    @Test
    fun approveMintsDedicatedBakalariTokenFamilyWithoutLeakingPassword() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"device":{"id":"web-2","provider":"bakalari","studentName":"Jan Novák","className":"4.B","schoolName":"SSŠVT","browserName":"Safari","osName":"macOS","deviceLabel":"Safari · macOS","firstLoginAt":"2026-11-25T10:00:00Z","lastActiveAt":"2026-11-25T10:00:00Z","expiresAt":"2026-12-25T10:00:00Z"}}""",
            ),
        )
        val webMintClient = object : BakalariClient by DemoBakalariClient() {
            override suspend fun login(baseURL: String, username: String, password: String): LoginResponse =
                LoginResponse("dedicated-web-access", "dedicated-web-refresh", "Bearer", 3600)
        }
        val now = Instant.parse("2026-11-25T10:00:00Z").toEpochMilli()
        val school = StoredSession(
            accessToken = "phone-access",
            refreshToken = "phone-refresh",
            tokenType = "Bearer",
            expiresAtEpochMillis = now + 1800_000L,
            baseURL = "https://bakalari.school.cz/",
            bakalari = BakalariCredentials("novakj", "super-secret-password"),
            linkedAccountID = "linked-acc-1",
            linkedAccountSchoolName = "SSŠVT",
        )
        val approved = SupabaseWebLinkedDevicesClient(config, bakalariClient = webMintClient, nowProvider = { now })
            .approveChallenge(auth, payload, school, UserResponse("Jan Novák", "SSŠVT", "4.B", "uid-1"))
        assertEquals("web-2", approved.id)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/functions/v1/web-linked-devices?action=approve", request.path)
        assertEquals("tokens-only-v1", request.getHeader("x-gradey-provider-session"))
        val rawBody = request.body.readUtf8()
        assertFalse(rawBody.contains("super-secret-password"))
        assertFalse(rawBody.contains("phone-refresh"))
        val json = GradeyJson.parseToJsonElement(rawBody).jsonObject
        assertEquals("linked-acc-1", json["linked_account_id"]?.jsonPrimitive?.content)
        assertEquals("uid-1", json["provider_user_id"]?.jsonPrimitive?.content)
        val tokenPayload = json.getValue("token_payload").jsonObject
        assertEquals("dedicated-web-access", tokenPayload["accessToken"]?.jsonPrimitive?.content)
        assertEquals("dedicated-web-refresh", tokenPayload["refreshToken"]?.jsonPrimitive?.content)
        assertEquals("2026-11-25T10:00:00Z", tokenPayload["webSessionEstablishedAt"]?.jsonPrimitive?.content)
        assertFalse(tokenPayload.containsKey("bakalari"))
    }

    @Test
    fun approveRejectsSharedRefreshTokenOrMissingCredentialsLocally() = runTest {
        val sharedRefreshClient = object : BakalariClient by DemoBakalariClient() {
            override suspend fun login(baseURL: String, username: String, password: String): LoginResponse =
                LoginResponse("web-access", "phone-refresh", "Bearer", 3600)
        }
        val school = StoredSession(
            accessToken = "phone-access",
            refreshToken = "phone-refresh",
            tokenType = "Bearer",
            expiresAtEpochMillis = 10_000L,
            baseURL = "https://bakalari.school.cz/",
            bakalari = BakalariCredentials("novakj", "pw"),
        )
        val sharedResult = runCatching {
            SupabaseWebLinkedDevicesClient(config, bakalariClient = sharedRefreshClient).approveChallenge(auth, payload, school)
        }
        assertTrue(sharedResult.exceptionOrNull() is AccountFailureException)
        assertEquals(AccountFailureReason.SCHOOL_SIGN_IN_REQUIRED, (sharedResult.exceptionOrNull() as AccountFailureException).failureReason)

        val tokenOnlyResult = runCatching {
            SupabaseWebLinkedDevicesClient(config).approveChallenge(auth, payload, school.copy(bakalari = null))
        }
        assertEquals(AccountFailureReason.SCHOOL_SIGN_IN_REQUIRED, (tokenOnlyResult.exceptionOrNull() as AccountFailureException).failureReason)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun approveSanitizesEduPageSessionWithoutPassword() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"device":{"id":"web-edu","provider":"eduPage","studentName":"Eva","browserName":"Firefox","osName":"Linux","deviceLabel":"Firefox · Linux","firstLoginAt":"2026-11-25T10:00:00Z","lastActiveAt":"2026-11-25T10:00:00Z","expiresAt":"2026-12-25T10:00:00Z"}}""",
            ),
        )
        val eduSession = StoredSession(
            accessToken = "phpsessid",
            refreshToken = "",
            tokenType = "Cookie",
            expiresAtEpochMillis = Long.MAX_VALUE,
            baseURL = "https://gymnazium.edupage.org/",
            provider = SchoolProvider.EDU_PAGE,
            eduPage = EduPageSessionData("phpsessid", "eva", "edu-secret-pw", "gsec", "student-99"),
        )
        SupabaseWebLinkedDevicesClient(config).approveChallenge(auth, payload, eduSession)
        val rawBody = server.takeRequest().body.readUtf8()
        assertFalse(rawBody.contains("edu-secret-pw"))
    }

    @Test
    fun mapsQrStatusesToSafeTypedReasonsWithoutLeakingServerBody() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Invalid QR pairing code. internal-secret"}"""))
        server.enqueue(MockResponse().setResponseCode(410).setBody("""{"error":"QR code has expired."}"""))

        val client = SupabaseWebLinkedDevicesClient(config)
        try {
            client.inspectChallenge(auth, payload)
            fail("403 should fail")
        } catch (error: SupabaseApiException) {
            assertEquals(AccountFailureReason.QR_CODE_INVALID, error.failureReason)
            assertFalse(error.message.orEmpty().contains("internal-secret"))
        }

        try {
            client.inspectChallenge(auth, payload)
            fail("410 should fail")
        } catch (error: SupabaseApiException) {
            assertEquals(AccountFailureReason.QR_CODE_EXPIRED, error.failureReason)
        }
    }
}
