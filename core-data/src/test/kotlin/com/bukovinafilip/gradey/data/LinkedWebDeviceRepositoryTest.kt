package com.bukovinafilip.gradey.data

import com.bukovinafilip.gradey.domain.GradeyAuthRepository
import com.bukovinafilip.gradey.domain.GradeySessionExpiredException
import com.bukovinafilip.gradey.model.GradeyAccount
import com.bukovinafilip.gradey.model.GradeyAuthSession
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingChallengePreview
import com.bukovinafilip.gradey.model.WebPairingPayload
import com.bukovinafilip.gradey.network.WebLinkedDevicesClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkedWebDeviceRepositoryTest {
    private class Store : JsonStore {
        val content = mutableMapOf<String, String>()
        override fun <T> load(key: String, serializer: KSerializer<T>): T? =
            content[key]?.let { Json.decodeFromString(serializer, it) }

        override fun <T> save(key: String, value: T?, serializer: KSerializer<T>) {
            if (value == null) content.remove(key) else content[key] = Json.encodeToString(serializer, value)
        }

        override fun clear(key: String) {
            content.remove(key)
        }

        override fun clearPrefix(prefix: String) {
            content.keys.filter { it.startsWith(prefix) }.forEach(content::remove)
        }
    }

    private class Auth : GradeyAuthRepository {
        var session: GradeyAuthSession? = GradeyAuthSession("token", account = GradeyAccount("owner-a"))
        override suspend fun bootstrapSession() = session
        override suspend fun cachedSession() = session
        override suspend fun refreshAccount() = session!!.account
        override suspend fun updateFullName(fullName: String) = session!!.account
        override suspend fun signInWithGoogle(idToken: String, accessToken: String?, fullName: String?) = session!!
        override suspend fun signOut() {
            session = null
        }
    }

    private class FakeClient : WebLinkedDevicesClient {
        var devices = mutableListOf<LinkedWebDevice>()
        var afterApprove: (() -> Unit)? = null

        override suspend fun fetchDevices(auth: GradeyAuthSession): List<LinkedWebDevice> = devices.toList()
        override suspend fun inspectChallenge(auth: GradeyAuthSession, payload: WebPairingPayload) =
            WebPairingChallengePreview(payload.challengeID, "Safari", "macOS", "Safari · macOS", "2026-11-25T10:00:00Z", "2026-11-25T10:01:00Z")

        override suspend fun rejectChallenge(auth: GradeyAuthSession, payload: WebPairingPayload) = Unit
        override suspend fun approveChallenge(
            auth: GradeyAuthSession,
            payload: WebPairingPayload,
            schoolSession: StoredSession,
            user: UserResponse?,
        ): LinkedWebDevice = LinkedWebDevice(
            id = payload.challengeID,
            provider = schoolSession.provider,
            studentName = user?.fullName ?: "Student",
            browserName = "Safari",
            osName = "macOS",
            deviceLabel = "Safari · macOS",
            firstLoginAt = "2026-11-25T10:00:00Z",
            lastActiveAt = "2026-11-25T10:00:00Z",
            expiresAt = "2026-12-25T10:00:00Z",
        ).also {
            devices.add(0, it)
            afterApprove?.invoke()
        }

        override suspend fun revokeDevice(auth: GradeyAuthSession, sessionID: String) {
            devices.removeAll { it.id == sessionID }
        }

        override suspend fun revokeAllDevices(auth: GradeyAuthSession): Int {
            val count = devices.size
            devices.clear()
            return count
        }
    }

    private val payload = WebPairingPayload(1, "550e8400-e29b-41d4-a716-446655440000", "AbCdEfGhIjKlMnOpQrStUvWxYz012345_-ab")
    private val school = StoredSession("access", "refresh", "Bearer", 10_000L, "https://bakalari.school.cz/", SchoolProvider.BAKALARI)

    @Test
    fun ownerCachesStayIsolatedAndRevokeUpdatesSavedList() = runTest {
        val client = FakeClient()
        val auth = Auth()
        val store = Store()
        val repo = SupabaseLinkedWebDeviceRepository(client, auth, store)

        val approved = repo.approveChallenge(payload, school, UserResponse("Jan Novák"))
        assertEquals(listOf(approved), repo.cachedDevices())

        val ownerA = auth.session
        auth.session = ownerA!!.copy(account = GradeyAccount("owner-b"))
        assertTrue(repo.cachedDevices().isEmpty())

        auth.session = ownerA
        repo.revokeDevice(approved.id)
        assertTrue(repo.cachedDevices().isEmpty())
    }

    @Test
    fun signOutDuringApproveCannotWriteStaleCache() = runTest {
        val auth = Auth()
        val store = Store()
        val client = FakeClient().apply { afterApprove = { auth.session = null } }
        val repo = SupabaseLinkedWebDeviceRepository(client, auth, store)

        val result = runCatching { repo.approveChallenge(payload, school) }
        assertTrue(result.exceptionOrNull() is GradeySessionExpiredException)
        assertTrue(store.content.isEmpty())
        assertTrue(repo.cachedDevices().isEmpty())
    }
}
