package com.bukovinafilip.gradey.network

import com.bukovinafilip.gradey.domain.AccountFailureException
import com.bukovinafilip.gradey.domain.AccountFailureReason
import com.bukovinafilip.gradey.domain.BakalariClient
import com.bukovinafilip.gradey.domain.GradeyAuthRepository
import com.bukovinafilip.gradey.domain.LinkedWebDevices
import com.bukovinafilip.gradey.domain.WebPairingPayload
import com.bukovinafilip.gradey.model.GradeyAuthSession
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingApproval
import com.bukovinafilip.gradey.model.WebPairingPreview
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class LinkedWebDeviceClient(
    private val configuration: SupabaseConfiguration,
    private val auth: GradeyAuthRepository,
    private val bakalari: BakalariClient = BakalariNetworkClient(),
    private val webBaseURL: String = "",
    client: OkHttpClient = OkHttpClient(),
    private val now: () -> Instant = Instant::now,
) : LinkedWebDevices {
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    override suspend fun list(): List<LinkedWebDevice> =
        decodeSupabaseResponse<DeviceList>(send(Endpoint.LIST)).devices

    override suspend fun inspect(payload: WebPairingPayload): WebPairingPreview =
        decodeSupabaseResponse(send(Endpoint.INSPECT, GradeyJson.encodeToString(payload.request())))

    override suspend fun reject(payload: WebPairingPayload) {
        send(Endpoint.REJECT, GradeyJson.encodeToString(payload.request()))
    }

    override suspend fun approve(payload: WebPairingPayload, school: StoredSession, user: UserResponse?): WebPairingApproval {
        val owner = auth.validSession()
        val tokenPayload = if (school.provider == SchoolProvider.BAKALARI) {
            val credentials = school.bakalari?.takeIf { it.username.isNotBlank() && it.password.isNotEmpty() }
                ?: throw AccountFailureException(AccountFailureReason.SCHOOL_RECONNECT_REQUIRED)
            val schoolURL = school.baseURL.toHttpUrlOrNull()
            if (schoolURL?.isHttps != true || schoolURL.username.isNotEmpty() || schoolURL.password.isNotEmpty()) {
                throw AccountFailureException(AccountFailureReason.REQUEST_REJECTED)
            }
            val login = bakalari.login(school.baseURL, credentials.username, credentials.password)
            if (login.accessToken.isBlank() || login.refreshToken.isBlank() || login.refreshToken == school.refreshToken) {
                throw AccountFailureException(AccountFailureReason.SCHOOL_RECONNECT_REQUIRED)
            }
            val timestamp = now()
            SchoolSecretPayload.fromSession(school.copy(
                accessToken = login.accessToken,
                refreshToken = login.refreshToken,
                tokenType = login.tokenType,
                expiresAtEpochMillis = timestamp.plusSeconds(login.expiresIn).toEpochMilli(),
            )).copy(webSessionEstablishedAt = timestamp.toString())
        } else SchoolSecretPayload.fromSession(school)
        val student = school.eduPage?.activeStudent
        val body = ApproveRequest(
            payload.challengeId, payload.qrSecret, school.linkedAccountID, school.provider,
            user?.userUID ?: student?.id ?: school.eduPage?.userID, school.baseURL,
            user?.fullName ?: student?.fullName ?: school.linkedAccountDisplayName ?: school.provider.displayName,
            user?.classAbbrev ?: student?.className, user?.schoolName ?: school.linkedAccountSchoolName, tokenPayload,
        )
        return decodeSupabaseResponse(send(Endpoint.APPROVE, GradeyJson.encodeToString(body), owner))
    }

    override suspend fun revoke(id: String) {
        send(Endpoint.REVOKE, GradeyJson.encodeToString(RevokeRequest(id)))
    }

    override suspend fun revokeAll() {
        send(Endpoint.REVOKE_ALL, "{}")
    }

    private suspend fun send(endpoint: Endpoint, body: String? = null, owner: GradeyAuthSession? = null): String {
        val request = Request.Builder()
        val url = if (webBaseURL.isBlank()) {
            if (!configuration.isConfigured) throw AccountFailureException(AccountFailureReason.NOT_CONFIGURED)
            request.header("apikey", configuration.anonKey)
            configuration.url.appendPath("functions/v1/web-linked-devices").toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("action", endpoint.action)?.build()
        } else webBaseURL.appendPath(endpoint.path).toHttpUrlOrNull()
        if (url == null || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            !url.isHttps && (webBaseURL.isNotBlank() || url.host !in setOf("localhost", "127.0.0.1", "::1"))
        ) throw AccountFailureException(AccountFailureReason.NOT_CONFIGURED)
        request.url(url)
            .header("Authorization", (owner ?: auth.validSession()).authorizationHeader)
            .header("Accept", "application/json")
            .header("x-gradey-provider-session", "tokens-only-v1")
            .header("x-gradey-pairing-confirm", "code-v1")
        if (body != null) request.post(jsonBody(body)) else request.get()
        return safeSupabaseResponse(client, request.build())
    }

    private enum class Endpoint(val action: String, val path: String) {
        LIST("list", "api/mobile/devices"),
        INSPECT("inspect", "api/mobile/qr/inspect"),
        REJECT("reject", "api/mobile/qr/reject"),
        APPROVE("approve", "api/mobile/qr/approve"),
        REVOKE("revoke", "api/mobile/devices/revoke"),
        REVOKE_ALL("revoke-all", "api/mobile/devices/revoke-all"),
    }

    private fun WebPairingPayload.request() = ChallengeRequest(challengeId, qrSecret)

    @Serializable private data class DeviceList(val devices: List<LinkedWebDevice>)
    @Serializable private data class ChallengeRequest(val challengeId: String, val qrSecret: String)
    @Serializable private data class RevokeRequest(val sessionId: String)

    @Serializable
    private data class ApproveRequest(
        val challengeId: String,
        val qrSecret: String,
        @SerialName("linked_account_id") val linkedAccountId: String?,
        val provider: SchoolProvider,
        @SerialName("provider_user_id") val providerUserId: String?,
        @SerialName("base_url") val baseURL: String,
        @SerialName("student_name") val studentName: String,
        @SerialName("class_name") val className: String?,
        @SerialName("school_name") val schoolName: String?,
        @SerialName("token_payload") val tokenPayload: SchoolSecretPayload,
    )
}
