package com.bukovinafilip.gradey

import android.content.Context
import com.bukovinafilip.gradey.data.AndroidGradeyGraph
import com.bukovinafilip.gradey.domain.AccountFailureException
import com.bukovinafilip.gradey.domain.AccountFailureReason
import com.bukovinafilip.gradey.feature.account.PendingWebDeviceApproval
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LinkedDevicesUiState(
    val devices: List<LinkedWebDevice> = emptyList(),
    val loading: Boolean = false,
    val inspectingQr: Boolean = false,
    val approving: Boolean = false,
    val revokingIDs: Set<String> = emptySet(),
    val revokingAll: Boolean = false,
    val pendingApproval: PendingWebDeviceApproval? = null,
    val error: String? = null,
)

/**
 * Coordinates Gradey for Web device linking and active browser sessions (mirroring iOS `LinkedDevicesViewModel`).
 */
internal class LinkedDevicesController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val graphProvider: () -> AndroidGradeyGraph,
    private val schoolProvider: () -> Pair<StoredSession?, UserResponse?>,
) {
    private val context get() = AppLanguages.localizedContext(appContext)
    private val mutableState = MutableStateFlow(LinkedDevicesUiState())
    val state: StateFlow<LinkedDevicesUiState> = mutableState.asStateFlow()
    private var refreshJob: Job? = null

    fun restoreCached(isGuest: Boolean) {
        refreshJob?.cancel()
        if (isGuest) {
            mutableState.value = LinkedDevicesUiState()
            return
        }
        val repo = graphProvider().linkedWebDeviceRepository
        scope.launch {
            val cached = withContext(Dispatchers.IO) { runCatching { repo.cachedDevices() }.getOrDefault(emptyList()) }
            mutableState.update { it.copy(devices = cached) }
        }
    }

    fun refresh(isGuest: Boolean) {
        if (isGuest) {
            mutableState.update { it.copy(devices = emptyList(), loading = false) }
            return
        }
        refreshJob?.cancel()
        val repo = graphProvider().linkedWebDeviceRepository
        mutableState.update { it.copy(loading = true) }
        refreshJob = scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { repo.fetchDevices() }
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update { it.copy(devices = fresh, loading = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    val ignore = (error as? AccountFailureException)?.failureReason == AccountFailureReason.NOT_CONFIGURED
                    mutableState.update {
                        it.copy(loading = false, error = if (ignore) it.error else safeError(error, context))
                    }
                }
            }
        }
    }

    suspend fun handleScannedCode(rawCode: String): Boolean {
        val payload = WebPairingPayload.parse(rawCode) ?: return false
        return inspect(payload)
    }

    fun inspectPayload(payload: WebPairingPayload) {
        scope.launch { inspect(payload) }
    }

    suspend fun inspect(payload: WebPairingPayload): Boolean {
        val repo = graphProvider().linkedWebDeviceRepository
        mutableState.update { it.copy(inspectingQr = true, error = null) }
        return try {
            val preview = withContext(Dispatchers.IO) { repo.inspectChallenge(payload) }
            mutableState.update {
                it.copy(
                    inspectingQr = false,
                    pendingApproval = PendingWebDeviceApproval(payload, preview),
                )
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.update {
                it.copy(inspectingQr = false, error = safeError(error, context))
            }
            false
        }
    }

    fun cancelPendingApproval() {
        val current = state.value.pendingApproval ?: return
        val repo = graphProvider().linkedWebDeviceRepository
        mutableState.update { it.copy(pendingApproval = null, error = null) }
        scope.launch(Dispatchers.IO) {
            runCatching { repo.rejectChallenge(current.payload) }
        }
    }

    fun approvePending() {
        val current = state.value.pendingApproval ?: return
        if (state.value.approving) return
        val (school, user) = schoolProvider()
        if (school == null) {
            mutableState.update {
                it.copy(error = context.getString(R.string.app_error_school_sign_in_required))
            }
            return
        }
        val repo = graphProvider().linkedWebDeviceRepository
        mutableState.update { it.copy(approving = true, error = null) }
        scope.launch {
            try {
                val created = withContext(Dispatchers.IO) {
                    repo.approveChallenge(current.payload, school, user)
                }
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update {
                        it.copy(
                            approving = false,
                            pendingApproval = null,
                            devices = listOf(created) + it.devices.filterNot { existing -> existing.id == created.id },
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update {
                        it.copy(approving = false, error = safeError(error, context))
                    }
                }
            }
        }
    }

    fun revoke(device: LinkedWebDevice) {
        if (device.id in state.value.revokingIDs) return
        val repo = graphProvider().linkedWebDeviceRepository
        mutableState.update { it.copy(revokingIDs = it.revokingIDs + device.id, error = null) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { repo.revokeDevice(device.id) }
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update {
                        it.copy(
                            revokingIDs = it.revokingIDs - device.id,
                            devices = it.devices.filterNot { existing -> existing.id == device.id },
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update {
                        it.copy(
                            revokingIDs = it.revokingIDs - device.id,
                            error = safeError(error, context),
                        )
                    }
                }
            }
        }
    }

    fun revokeAll() {
        if (state.value.revokingAll) return
        val repo = graphProvider().linkedWebDeviceRepository
        mutableState.update { it.copy(revokingAll = true, error = null) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { repo.revokeAllDevices() }
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update { it.copy(revokingAll = false, devices = emptyList()) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (graphProvider().linkedWebDeviceRepository === repo) {
                    mutableState.update {
                        it.copy(revokingAll = false, error = safeError(error, context))
                    }
                }
            }
        }
    }

    fun dismissError() {
        mutableState.update { it.copy(error = null) }
    }

    suspend fun clearSignedOut(signingOutGraph: AndroidGradeyGraph) {
        refreshJob?.cancel()
        withContext(Dispatchers.IO) {
            runCatching { signingOutGraph.linkedWebDeviceRepository.clearLocalDevices() }
        }
        mutableState.value = LinkedDevicesUiState()
    }
}
