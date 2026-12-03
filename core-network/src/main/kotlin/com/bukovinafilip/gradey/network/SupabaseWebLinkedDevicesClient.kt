package com.bukovinafilip.gradey.network

import com.bukovinafilip.gradey.domain.AccountFailureException
import com.bukovinafilip.gradey.domain.AccountFailureReason
import com.bukovinafilip.gradey.domain.BakalariClient
import com.bukovinafilip.gradey.model.GradeyAuthSession
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingChallengePreview
import com.bukovinafilip.gradey.model.WebPairingPayload
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

interface WebLinkedDevicesClient {
    suspend fun fetchDevices(auth: GradeyAuthSession): List<LinkedWebDevice>
    suspend fun inspectChallenge(auth: GradeyAuthSession, payload: WebPairingPayload): WebPairingChallengePreview
    suspend fun rejectChallenge(auth: GradeyAuthSession, payload: WebPairingPayload)
    suspend fun approveChallenge(
        auth: GradeyAuthSession,
        payload: WebPairingPayload,
        schoolSession: StoredSession,
        user: UserResponse? = null,
    ): LinkedWebDevice
    suspend fun revokeDevice(auth: GradeyAuthSession, sessionID: String)
    suspend fun revokeAllDevices(auth: GradeyAuthSession): Int
}

/**
 * Client for `functions/v1/web-linked-devices`, matching iOS `GradeyLinkedWebDeviceClient`.
 * Mints a dedicated Bakaláři token family on device so neither raw passwords nor the phone's
 * rotating refresh token are ever shared with Gradey for Web.
 */
class SupabaseWebLinkedDevicesClient(
    private val configuration: SupabaseConfiguration,
    okHttpClient: OkHttpClient = OkHttpClient(),
    private val bakalariClient: BakalariClient = BakalariNetworkClient(),
    private val nowProvider: () -> Long = System::currentTimeMillis,
) : WebLinkedDevicesClient {
    private val okHttpClient = okHttpClient.newBuilder().followRedirects(false).followSslRedirects(false).build()

    override suspend fun fetchDevices(auth: GradeyAuthSession): List<LinkedWebDevice> {
        val response: WebDevicesListResponse = sendGet(action = "list", auth = auth)
        return response.devices
    }

    override suspend fun inspectChallenge(auth: GradeyAuthSession, payload: WebPairingPayload): WebPairingChallengePreview =
        sendPost(
            action = "inspect",
            auth = auth,
            body = ChallengeSecretRequest(payload.challengeID, payload.qrSecret),
            isQrAction = true,
        )

    override suspend fun rejectChallenge(auth: GradeyAuthSession, payload: WebPairingPayload) {
        sendPost<ChallengeSecretRequest, JsonObject>(
            action = "reject",
            auth = auth,
            body = ChallengeSecretRequest(payload.challengeID, payload.qrSecret),
            isQrAction = true,
        )
    }

    override suspend fun approveChallenge(
        auth: GradeyAuthSession,
        payload: WebPairingPayload,
        schoolSession: StoredSession,
        user: UserResponse?,
    ): LinkedWebDevice {
        val dedicatedPayload = makeDedicatedWebSessionPayload(schoolSession)
        val studentName = user?.fullName?.takeIf { it.isNotBlank() }
            ?: schoolSession.eduPage?.activeStudent?.fullName?.takeIf { it.isNotBlank() }
            ?: schoolSession.linkedAccountDisplayName?.takeIf { it.isNotBlank() }
            ?: dedicatedPayload.provider.displayName
        val className = user?.classAbbrev?.takeIf { it.isNotBlank() }
            ?: schoolSession.eduPage?.activeStudent?.className?.takeIf { it.isNotBlank() }
        val schoolName = user?.schoolName?.takeIf { it.isNotBlank() }
            ?: schoolSession.linkedAccountSchoolName?.takeIf { it.isNotBlank() }
            ?: schoolSession.eduPage?.schoolName?.takeIf { it.isNotBlank() }
        val providerUserID = schoolSession.eduPage?.activeStudent?.id?.takeIf { it.isNotBlank() }
            ?: user?.userUID?.takeIf { it.isNotBlank() }
            ?: schoolSession.eduPage?.userID?.takeIf { it.isNotBlank() }
            ?: schoolSession.bakalari?.username?.takeIf { it.isNotBlank() }

        val response: ApproveWebDeviceResponse = sendPost(
            action = "approve",
            auth = auth,
            body = ApproveWebPairingRequest(
                challengeID = payload.challengeID,
                qrSecret = payload.qrSecret,
                linkedAccountID = schoolSession.linkedAccountID?.takeIf { it.isNotBlank() },
                provider = dedicatedPayload.provider,
                providerUserID = providerUserID,
                baseURL = dedicatedPayload.baseURL,
                studentName = studentName,
                className = className,
                schoolName = schoolName,
                tokenPayload = dedicatedPayload,
            ),
            isQrAction = true,
        )
        return response.device
    }

    override suspend fun revokeDevice(auth: GradeyAuthSession, sessionID: String) {
        val trimmed = sessionID.trim()
        if (trimmed.isEmpty()) throw AccountFailureException(AccountFailureReason.REQUEST_REJECTED)
        sendPost<RevokeWebSessionRequest, JsonObject>(
            action = "revoke",
            auth = auth,
            body = RevokeWebSessionRequest(trimmed),
            isQrAction = false,
        )
    }

    override suspend fun revokeAllDevices(auth: GradeyAuthSession): Int {
        val response: RevokeAllWebSessionsResponse = sendPost(
            action = "revoke-all",
            auth = auth,
            body = JsonObject(emptyMap()),
            isQrAction = false,
        )
        return response.revokedCount
    }

    private suspend fun makeDedicatedWebSessionPayload(session: StoredSession): SchoolSecretPayload {
        ensureConfigured()
        if (session.provider != SchoolProvider.BAKALARI) return SchoolSecretPayload.fromSession(session)
        val credentials = session.bakalari
        if (credentials == null || credentials.username.isBlank() || credentials.password.isEmpty()) {
            throw AccountFailureException(AccountFailureReason.SCHOOL_SIGN_IN_REQUIRED)
        }
        val response = bakalariClient.login(session.baseURL, credentials.username, credentials.password)
        if (response.accessToken.isBlank() || response.refreshToken.isBlank() || response.refreshToken == session.refreshToken) {
            throw AccountFailureException(AccountFailureReason.SCHOOL_SIGN_IN_REQUIRED)
        }
        val now = nowProvider()
        return SchoolSecretPayload.fromSession(
            session.copy(
                accessToken = response.accessToken,
                refreshToken = response.refreshToken,
                tokenType = response.tokenType,
                expiresAtEpochMillis = now + response.expiresIn * 1000L,
            ),
        ).copy(webSessionEstablishedAt = Instant.ofEpochMilli(now).toString())
    }

    private suspend inline fun <reified Result> sendGet(action: String, auth: GradeyAuthSession): Result {
        ensureConfigured()
        val request = authorize(Request.Builder().url(endpointUrl(action)).get(), auth).build()
        return decodeSupabaseResponse(executeWebDevicesRequest(request, isQrAction = false))
    }

    private suspend inline fun <reified Body, reified Result> sendPost(
        action: String,
        auth: GradeyAuthSession,
        body: Body,
        isQrAction: Boolean,
    ): Result {
        ensureConfigured()
        val request = authorize(
            Request.Builder()
                .url(endpointUrl(action))
                .post(jsonBody(GradeyJson.encodeToString(body))),
            auth,
        ).build()
        return decodeSupabaseResponse(executeWebDevicesRequest(request, isQrAction = isQrAction))
    }

    private suspend fun executeWebDevicesRequest(request: Request, isQrAction: Boolean): String = try {
        okHttpClient.executeString(request)
    } catch (error: GradeyApiException) {
        val reason = when (error.statusCode) {
            401 -> AccountFailureReason.SESSION_EXPIRED
            403 -> if (isQrAction) AccountFailureReason.QR_CODE_INVALID else AccountFailureReason.SESSION_EXPIRED
            404 -> if (isQrAction) AccountFailureReason.QR_CODE_INVALID else AccountFailureReason.ACCOUNT_NOT_FOUND
            409, 410 -> if (isQrAction) AccountFailureReason.QR_CODE_EXPIRED else AccountFailureReason.REQUEST_REJECTED
            400, 422, 426 -> AccountFailureReason.REQUEST_REJECTED
            429 -> AccountFailureReason.RATE_LIMITED
            else -> AccountFailureReason.SERVICE_UNAVAILABLE
        }
        throw SupabaseApiException(error.statusCode, reason)
    }

    private fun endpointUrl(action: String) = configuration.url
        .appendPath("functions/v1/web-linked-devices")
        .toHttpUrl()
        .newBuilder()
        .addQueryParameter("action", action)
        .build()

    private fun authorize(builder: Request.Builder, session: GradeyAuthSession): Request.Builder = builder
        .header("Accept", "application/json")
        .header("apikey", configuration.anonKey)
        .header("Authorization", session.authorizationHeader)
        .header("x-gradey-provider-session", "tokens-only-v1")

    private fun ensureConfigured() {
        if (!configuration.isConfigured) throw AccountFailureException(AccountFailureReason.NOT_CONFIGURED)
    }
}

@Serializable
private data class WebDevicesListResponse(
    val devices: List<LinkedWebDevice> = emptyList(),
)

@Serializable
private data class ApproveWebDeviceResponse(
    val device: LinkedWebDevice,
)

@Serializable
private data class RevokeAllWebSessionsResponse(
    val revokedCount: Int = 0,
)

@Serializable
private data class ChallengeSecretRequest(
    @SerialName("challengeId") val challengeID: String,
    val qrSecret: String,
)

@Serializable
private data class RevokeWebSessionRequest(
    @SerialName("sessionId") val sessionID: String,
)

@Serializable
private data class ApproveWebPairingRequest(
    @SerialName("challengeId") val challengeID: String,
    val qrSecret: String,
    @SerialName("linked_account_id") val linkedAccountID: String? = null,
    val provider: SchoolProvider,
    @SerialName("provider_user_id") val providerUserID: String? = null,
    @SerialName("base_url") val baseURL: String,
    @SerialName("student_name") val studentName: String,
    @SerialName("class_name") val className: String? = null,
    @SerialName("school_name") val schoolName: String? = null,
    @SerialName("token_payload") val tokenPayload: SchoolSecretPayload,
)
