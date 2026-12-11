package com.bukovinafilip.gradey.feature.account

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.bukovinafilip.gradey.domain.LinkedWebDevices
import com.bukovinafilip.gradey.domain.WebPairingPayload
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.UserResponse
import com.bukovinafilip.gradey.model.WebPairingApproval
import com.bukovinafilip.gradey.model.WebPairingPreview
import com.bukovinafilip.gradey.ui.GradeyDialog
import com.bukovinafilip.gradey.ui.GradeyPrimaryButton
import com.bukovinafilip.gradey.ui.GradeySpacing
import com.bukovinafilip.gradey.ui.GradeyTonalButton
import com.bukovinafilip.gradey.ui.GradeyType
import com.bukovinafilip.gradey.ui.SectionHeader
import com.bukovinafilip.gradey.ui.SettingsGroup
import com.bukovinafilip.gradey.ui.gradeyColors
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class PendingWebApproval(
    val payload: WebPairingPayload,
    val preview: WebPairingPreview,
    val fromLink: Boolean,
)

@Composable
internal fun LinkedDevicesPage(
    repository: LinkedWebDevices,
    school: StoredSession?,
    user: UserResponse?,
    isGuest: Boolean,
    isDemo: Boolean,
    entry: WebPairingPayload?,
    onEntryHandled: (WebPairingPayload) -> Unit,
    onSignIn: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<LinkedWebDevice>?>(null) }
    var pending by remember { mutableStateOf<PendingWebApproval?>(null) }
    var confirmation by remember { mutableStateOf<WebPairingApproval?>(null) }
    var revokeDevice by remember { mutableStateOf<LinkedWebDevice?>(null) }
    var revokeAll by remember { mutableStateOf(false) }
    var cameraDenied by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun refresh() {
        if (isGuest || loading || busy) return
        loading = true
        listError = false
        scope.launch {
            try {
                devices = repository.list()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                listError = true
            } finally {
                loading = false
            }
        }
    }

    fun perform(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = R.string.linked_devices_request_failed
            } finally {
                busy = false
            }
        }
    }

    fun inspect(payload: WebPairingPayload, fromLink: Boolean) {
        if (isGuest || pending != null || confirmation != null || revokeDevice != null || revokeAll) return
        if (school == null) {
            error = R.string.linked_devices_error_missing_school
            return
        }
        perform {
            pending = PendingWebApproval(payload, repository.inspect(payload), fromLink)
        }
    }

    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { raw ->
            val payload = WebPairingPayload.parse(raw)
            if (payload == null) error = R.string.linked_devices_error_invalid_qr
            else inspect(payload, fromLink = false)
        }
    }
    val scanPrompt = stringResource(R.string.linked_devices_scanner_hint)
    val openScanner = {
        scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(scanPrompt).setBeepEnabled(false).setOrientationLocked(false))
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openScanner() else cameraDenied = true
    }
    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(entry) {
        if (entry != null) {
            inspect(entry, fromLink = true)
            onEntryHandled(entry)
        }
    }

    val requestError = error?.let { stringResource(it) }
    val dialogOpen = pending != null || confirmation != null || revokeDevice != null || revokeAll
    val listErrorMessage = if (listError) stringResource(R.string.linked_devices_request_failed) else null
    val formatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(ZoneId.systemDefault())
    }
    SettingsDetailPage(
        stringResource(R.string.linked_devices_title), onBack, loading || busy, listErrorMessage, ::refresh,
    ) {
        if (isGuest) {
            item("guest") {
                SettingsGroup {
                    AvailabilityMessage(stringResource(R.string.linked_devices_guest_message))
                    if (onSignIn != null) {
                        GradeyPrimaryButton(stringResource(R.string.linked_devices_sign_in), onSignIn,
                            Modifier.fillMaxWidth().testTag("linkedDevicesSignInButton"))
                    }
                }
            }
        } else {
            if (!dialogOpen && requestError != null) item("requestError") { AvailabilityMessage(requestError) }
            item("link") {
                SettingsGroup {
                    Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.md)) {
                        SectionHeader(stringResource(R.string.linked_devices_heading))
                        Text(stringResource(R.string.linked_devices_instructions), style = GradeyType.subheadline)
                        GradeyPrimaryButton(
                            stringResource(R.string.linked_devices_link_action),
                            onClick = {
                                error = null
                                when {
                                    isDemo -> inspect(demoPairing, fromLink = false)
                                    !context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ->
                                        error = R.string.linked_devices_request_failed
                                    context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> openScanner()
                                    else -> cameraPermission.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("linkWebDeviceButton"),
                            enabled = school != null && !busy && !loading,
                        )
                        if (school == null && error != R.string.linked_devices_error_missing_school) {
                            AvailabilityMessage(stringResource(R.string.linked_devices_error_missing_school))
                        }
                    }
                }
            }
            item("active") { SectionHeader(stringResource(R.string.linked_devices_active_section)) }
            if (devices?.isEmpty() == true) item("empty") {
                SettingsGroup {
                    Column(Modifier.testTag("linkedDevicesEmptyState"), verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm)) {
                        Text(stringResource(R.string.linked_devices_empty_title), style = GradeyType.headline)
                        Text(stringResource(R.string.linked_devices_empty_message), style = GradeyType.subheadline)
                    }
                }
            }
            items(devices.orEmpty(), key = { it.id }) { device ->
                SettingsGroup {
                    Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm)) {
                        Text(device.title, style = GradeyType.headline)
                        Text(listOfNotNull(device.schoolName, device.studentName, device.className).filter(String::isNotBlank).joinToString(" · "),
                            style = GradeyType.subheadline)
                        for ((label, timestamp) in listOf(
                            R.string.linked_devices_first_login to device.firstLoginAt,
                            R.string.linked_devices_last_active to device.lastActiveAt,
                        )) {
                            runCatching { formatter.format(Instant.parse(timestamp)) }.getOrNull()?.let { date ->
                                Text("${stringResource(label)} · $date", style = GradeyType.footnote)
                            }
                        }
                        GradeyTonalButton(
                            stringResource(R.string.linked_devices_revoke_button),
                            onClick = { error = null; revokeDevice = device },
                            modifier = Modifier.testTag("linkedDevicesRevoke-${device.id}"),
                            enabled = !busy && !loading, color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (!devices.isNullOrEmpty()) item("revokeAll") {
                GradeyTonalButton(
                    stringResource(R.string.linked_devices_revoke_all_action),
                    onClick = { error = null; revokeAll = true },
                    modifier = Modifier.fillMaxWidth().testTag("linkedDevicesRevokeAllButton"),
                    enabled = !busy && !loading, color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (cameraDenied) {
        GradeyDialog(
            title = stringResource(R.string.linked_devices_scanner_denied_title),
            text = stringResource(R.string.linked_devices_scanner_denied_message),
            onDismiss = { cameraDenied = false },
            dismissLabel = stringResource(R.string.settings_cancel),
            confirmLabel = stringResource(R.string.settings_permission_open_settings),
            onConfirm = {
                cameraDenied = false
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
        )
    }
    pending?.let { approval ->
        GradeyDialog(
            title = stringResource(R.string.linked_devices_confirm_title),
            onDismiss = {
                perform {
                    pending = null
                    repository.reject(approval.payload)
                }
            },
            dismissLabel = stringResource(R.string.settings_cancel),
            confirmLabel = stringResource(R.string.linked_devices_confirm_approve),
            confirmEnabled = !busy && !loading && school != null,
            modifier = Modifier.testTag("linkedDevicesApproval"),
            onConfirm = {
                if (school != null) perform {
                    val result = repository.approve(approval.payload, school, user)
                    devices = listOf(result.device) + devices.orEmpty().filterNot { it.id == result.device.id }
                    pending = null
                    if (!result.confirmationCode.isNullOrBlank()) confirmation = result
                }
            },
        ) {
            if (approval.fromLink) Text(stringResource(R.string.linked_devices_confirm_link_warning), color = MaterialTheme.gradeyColors.orange)
            Text("${stringResource(R.string.linked_devices_confirm_browser)}: ${approval.preview.browserName}")
            Text("${stringResource(R.string.linked_devices_confirm_os)}: ${approval.preview.osName}")
            val student = school?.eduPage?.activeStudent?.fullName ?: user?.fullName ?: school?.linkedAccountDisplayName ?: school?.provider?.displayName
            if (student != null) Text("${stringResource(R.string.linked_devices_confirm_account)}: $student")
            Text(stringResource(R.string.linked_devices_confirm_security_note))
            if (requestError != null) Text(requestError, color = MaterialTheme.colorScheme.error)
        }
    }
    confirmation?.let { approval ->
        GradeyDialog(
            title = stringResource(R.string.linked_devices_code_title),
            onDismiss = { if (!busy) { confirmation = null; error = null } },
            confirmLabel = stringResource(R.string.linked_devices_done),
            onConfirm = { confirmation = null; error = null },
            confirmEnabled = !busy,
        ) {
            Text(stringResource(R.string.linked_devices_code_body))
            Text(approval.confirmationCode.orEmpty(), Modifier.testTag("webPairingConfirmationCode"),
                style = GradeyType.display(36).copy(fontFamily = FontFamily.Monospace))
            Text(stringResource(R.string.linked_devices_code_warning), color = MaterialTheme.gradeyColors.orange)
            if (requestError != null) Text(requestError, color = MaterialTheme.colorScheme.error)
            GradeyTonalButton(
                stringResource(R.string.linked_devices_code_unlink),
                onClick = {
                    perform {
                        repository.revoke(approval.device.id)
                        devices = devices.orEmpty().filterNot { it.id == approval.device.id }
                        confirmation = null
                    }
                },
                modifier = Modifier.testTag("webPairingCodeUnlinkButton"),
                enabled = !busy, color = MaterialTheme.colorScheme.error,
            )
        }
    }
    val target = revokeDevice
    if (target != null || revokeAll) {
        GradeyDialog(
            title = stringResource(if (target == null) R.string.linked_devices_revoke_all_title else R.string.linked_devices_revoke_title),
            text = if (target == null) stringResource(R.string.linked_devices_revoke_all_message)
                else stringResource(R.string.linked_devices_revoke_message, target.title),
            onDismiss = { if (!busy) { revokeDevice = null; revokeAll = false; error = null } },
            dismissLabel = stringResource(R.string.settings_cancel),
            confirmLabel = stringResource(if (target == null) R.string.linked_devices_revoke_all_confirm else R.string.linked_devices_revoke_confirm),
            modifier = Modifier.testTag("linkedDevicesRevokeDialog"),
            destructive = true,
            confirmEnabled = !busy,
            onConfirm = {
                perform {
                    if (target == null) {
                        repository.revokeAll()
                        devices = emptyList()
                    } else {
                        repository.revoke(target.id)
                        devices = devices.orEmpty().filterNot { it.id == target.id }
                    }
                    revokeDevice = null
                    revokeAll = false
                }
            },
        ) {
            if (requestError != null) Text(requestError, color = MaterialTheme.colorScheme.error)
        }
    }
}

private val demoPairing = requireNotNull(WebPairingPayload.parse(
    "gradey://pair?v=1&c=0d0e582f-9ea4-4f47-ad5d-5821e0d35500&t=demo_pairing_code_0123456789",
))
