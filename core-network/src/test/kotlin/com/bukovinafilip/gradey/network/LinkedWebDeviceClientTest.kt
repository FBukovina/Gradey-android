package com.bukovinafilip.gradey.network

import com.bukovinafilip.gradey.domain.BakalariClient
import com.bukovinafilip.gradey.domain.WebPairingPayload
import com.bukovinafilip.gradey.model.BakalariCredentials
import com.bukovinafilip.gradey.model.EduPageSessionData
import com.bukovinafilip.gradey.model.GradeyAccount
import com.bukovinafilip.gradey.model.GradeyAuthSession
import com.bukovinafilip.gradey.model.LoginResponse
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.StoredSession
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class LinkedWebDeviceClientTest {
    private val instant = Instant.parse("2026-12-10T12:00:00Z")
    private val challenge = "0d0e582f-9ea4-4f47-ad5d-5821e0d35500"
    private val pairing = requireNotNull(WebPairingPayload.parse("gradey://pair?c=$challenge&t=sample_secret-0123456789AB"))
    private val school = StoredSession("phone-access", "phone-refresh", "Bearer", 0, "https://school.example.org",
        bakalari = BakalariCredentials("sample-student", "local-school-password"))
    private val device = """{"id":"device","provider":"bakalari","studentName":"Student","browserName":"Firefox","osName":"Linux","deviceLabel":"Firefox on Linux","firstLoginAt":"$instant","lastActiveAt":"$instant","expiresAt":"$instant"}"""

    private fun client(server: MockWebServer, refreshToken: String = "web-refresh"): LinkedWebDeviceClient {
        val configuration = SupabaseConfiguration(server.url("/").toString(), "test-public-key")
        val auth = SupabaseGradeyAuthRepository(configuration, {},
            { GradeyAuthSession("account-token", expiresAtEpochMillis = Long.MAX_VALUE, account = GradeyAccount("owner")) })
        val bakalari = object : BakalariClient by DemoBakalariClient() {
            override suspend fun login(baseURL: String, username: String, password: String): LoginResponse {
                assertEquals(school.baseURL, baseURL)
                assertEquals(school.bakalari?.password, password)
                return LoginResponse("web-access", refreshToken, "Bearer", 3600)
            }
        }
        return LinkedWebDeviceClient(configuration, auth, bakalari, now = { instant })
    }

    @Test fun listsAndRevokesThroughAuthenticatedEdgeActions() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"devices":[$device]}"""))
            repeat(2) { server.enqueue(MockResponse().setBody("{}")) }
            val client = client(server)
            assertEquals("device", client.list().single().id)
            client.revoke("device")
            client.revokeAll()
            val list = server.takeRequest()
            assertEquals("GET", list.method)
            assertEquals("/functions/v1/web-linked-devices?action=list", list.path)
            assertEquals("Bearer account-token", list.getHeader("Authorization"))
            val revoke = server.takeRequest()
            assertEquals("revoke", revoke.requestUrl?.queryParameter("action"))
            assertEquals("""{"sessionId":"device"}""", revoke.body.readUtf8())
            assertEquals("revoke-all", server.takeRequest().requestUrl?.queryParameter("action"))
        }
    }

    @Test fun approvalUsesDedicatedSessionAndNeverSendsSchoolPassword() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"device":$device,"confirmationCode":"012345"}"""))
            assertEquals("012345", client(server).approve(pairing, school, null).confirmationCode)
            val request = server.takeRequest()
            assertEquals("approve", request.requestUrl?.queryParameter("action"))
            assertEquals("tokens-only-v1", request.getHeader("x-gradey-provider-session"))
            assertEquals("code-v1", request.getHeader("x-gradey-pairing-confirm"))
            val raw = request.body.readUtf8()
            assertFalse(raw.contains("password"))
            assertFalse(raw.contains("phone-refresh"))
            val token = GradeyJson.parseToJsonElement(raw).jsonObject["token_payload"]!!.jsonObject
            assertEquals("web-refresh", token["refreshToken"]?.jsonPrimitive?.content)
            assertEquals(instant.toString(), token["webSessionEstablishedAt"]?.jsonPrimitive?.content)
        }
    }

    @Test fun inspectAndRejectSendTheExactChallenge() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"challengeId":"$challenge","browserName":"Firefox","osName":"Linux","deviceLabel":"Firefox on Linux","createdAt":"$instant","expiresAt":"$instant"}"""))
            server.enqueue(MockResponse().setBody("{}"))
            val client = client(server)
            assertEquals("Firefox", client.inspect(pairing).browserName)
            client.reject(pairing)
            for (action in listOf("inspect", "reject")) {
                val request = server.takeRequest()
                assertEquals(action, request.requestUrl?.queryParameter("action"))
                val body = GradeyJson.parseToJsonElement(request.body.readUtf8()).jsonObject
                assertEquals(challenge, body["challengeId"]?.jsonPrimitive?.content)
                assertEquals(pairing.qrSecret, body["qrSecret"]?.jsonPrimitive?.content)
            }
        }
    }

    @Test fun rejectsSharedBakalariRefreshFamilyAndOmitsEduPagePassword() = runTest {
        MockWebServer().use { server ->
            val client = client(server, refreshToken = "phone-refresh")
            assertTrue(runCatching { client.approve(pairing, school, null) }.isFailure)
            assertEquals(0, server.requestCount)
            server.enqueue(MockResponse().setBody("""{"device":$device,"confirmationCode":"123456"}"""))
            client.approve(pairing, school.copy(provider = SchoolProvider.EDU_PAGE, bakalari = null,
                eduPage = EduPageSessionData("edu-session", "student", "edu-private-password", "gsec", "1")), null)
            val raw = server.takeRequest().body.readUtf8()
            assertTrue(raw.contains("edu-session"))
            assertFalse(raw.contains("password"))
        }
    }
}
