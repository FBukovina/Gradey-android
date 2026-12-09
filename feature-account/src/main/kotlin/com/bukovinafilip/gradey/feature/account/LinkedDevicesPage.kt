package com.bukovinafilip.gradey.feature.account

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.ui.BrandTextField
import com.bukovinafilip.gradey.ui.GradeyColors
import com.bukovinafilip.gradey.ui.GradeyIcon
import com.bukovinafilip.gradey.ui.GradeyMetrics
import com.bukovinafilip.gradey.ui.GradeyPrimaryButton
import com.bukovinafilip.gradey.ui.GradeyRadius
import com.bukovinafilip.gradey.ui.GradeySheet
import com.bukovinafilip.gradey.ui.GradeySpacing
import com.bukovinafilip.gradey.ui.GradeyTonalButton
import com.bukovinafilip.gradey.ui.GradeyType
import com.bukovinafilip.gradey.ui.Hairline
import com.bukovinafilip.gradey.ui.HugeIcons
import com.bukovinafilip.gradey.ui.InlineNotice
import com.bukovinafilip.gradey.ui.ModalCloseButton
import com.bukovinafilip.gradey.ui.PlainLink
import com.bukovinafilip.gradey.ui.SettingsActionRow
import com.bukovinafilip.gradey.ui.SettingsGroup
import com.bukovinafilip.gradey.ui.SettingsIcon
import com.bukovinafilip.gradey.ui.SettingsIconFrame
import com.bukovinafilip.gradey.ui.SettingsRowDivider
import com.bukovinafilip.gradey.ui.SettingsValueRow
import com.bukovinafilip.gradey.ui.gradeyColors
import com.bukovinafilip.gradey.ui.tabular
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.EnumMap
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Linked Devices (`Settings → Linked Devices`, mirroring iOS `LinkedDevicesSettingsDetail`).
 */
internal fun LazyListScope.linkedDevicesPage(
    isGuest: Boolean,
    onGuestSignIn: (() -> Unit)?,
    linkedDevices: SettingsLinkedDevices,
    onOpenScanner: () -> Unit,
    onRequestRevoke: (LinkedWebDevice) -> Unit,
    onRequestRevokeAll: () -> Unit,
) {
    if (linkedDevices.error != null && linkedDevices.pendingApproval == null) {
        item(key = "webError", contentType = "error") {
            InlineNotice(linkedDevices.error) {
                PlainLink(
                    stringResource(R.string.settings_cancel),
                    linkedDevices.onDismissError,
                    showsArrow = false,
                )
            }
        }
    }

    if (isGuest) {
        item(key = "guestPrompt", contentType = "group") {
            SettingsGroup(title = stringResource(R.string.settings_destination_linked_devices_title)) {
                Column(Modifier.surfaceContent(), verticalArrangement = Arrangement.spacedBy(GradeySpacing.md)) {
                    Text(
                        stringResource(R.string.settings_linked_devices_guest_message),
                        style = GradeyType.subheadline,
                        color = MaterialTheme.gradeyColors.secondaryLabel,
                    )
                    if (onGuestSignIn != null) {
                        GradeyTonalButton(
                            stringResource(R.string.settings_guest_account_action),
                            onGuestSignIn,
                            Modifier.fillMaxWidth().testTag("linkedDevicesSignInButton"),
                            icon = HugeIcons.UserCheck02,
                        )
                    }
                }
            }
        }
        return
    }

    item(key = "hero", contentType = "group") {
        Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.md)) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs),
                verticalArrangement = Arrangement.spacedBy(GradeySpacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
                ) {
                    GradeyIcon(HugeIcons.LaptopPhoneSync, size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.settings_linked_devices_heading),
                        style = GradeyType.headline,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    stringResource(R.string.settings_linked_devices_instructions),
                    style = GradeyType.subheadline,
                    color = MaterialTheme.gradeyColors.secondaryLabel,
                )
            }

            GradeyPrimaryButton(
                text = stringResource(R.string.settings_linked_devices_link_action),
                onClick = onOpenScanner,
                modifier = Modifier.testTag("linkWebDeviceButton"),
                enabled = linkedDevices.hasSchoolSession && !linkedDevices.inspectingQr,
                loading = linkedDevices.inspectingQr,
                icon = HugeIcons.QrCodeScan,
            )

            if (!linkedDevices.hasSchoolSession) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
                ) {
                    GradeyIcon(
                        HugeIcons.Alert02,
                        Modifier.padding(top = 1.dp),
                        size = 14.dp,
                        tint = MaterialTheme.gradeyColors.orange,
                    )
                    Text(
                        stringResource(R.string.settings_linked_devices_missing_school),
                        Modifier.weight(1f),
                        style = GradeyType.footnote,
                        color = MaterialTheme.gradeyColors.secondaryLabel,
                    )
                }
            }
        }
    }

    item(key = "activeSessions", contentType = "group") {
        val formatter = rememberDeviceTimestampFormatter()
        Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.md)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DetailSectionTitle(stringResource(R.string.settings_linked_devices_active_section), Modifier.weight(1f))
                if (linkedDevices.loading) {
                    CircularProgressIndicator(
                        Modifier.padding(end = GradeySpacing.xs).size(16.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                    )
                }
            }

            if (linkedDevices.devices.isEmpty() && !linkedDevices.loading) {
                SettingsGroup(Modifier.testTag("linkedDevicesEmptyState")) {
                    Row(
                        Modifier.surfaceContent(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GradeySpacing.md),
                    ) {
                        SettingsIcon(HugeIcons.Laptop, color = MaterialTheme.gradeyColors.secondaryLabel)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.settings_linked_devices_empty_title),
                                style = GradeyType.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                stringResource(R.string.settings_linked_devices_empty_message),
                                style = GradeyType.caption,
                                color = MaterialTheme.gradeyColors.secondaryLabel,
                            )
                        }
                    }
                }
            } else if (linkedDevices.devices.isNotEmpty()) {
                SettingsGroup {
                    linkedDevices.devices.forEachIndexed { index, device ->
                        key(device.id) {
                            if (index > 0) SettingsRowDivider()
                            LinkedWebDeviceRow(
                                device = device,
                                isRevoking = device.id in linkedDevices.revokingIDs,
                                formatter = formatter,
                                onRevoke = { onRequestRevoke(device) },
                            )
                        }
                    }
                }

                val red = MaterialTheme.gradeyColors.red
                SettingsGroup {
                    SettingsActionRow(
                        icon = HugeIcons.Logout01,
                        title = stringResource(R.string.settings_linked_devices_revoke_all_action),
                        onClick = onRequestRevokeAll,
                        modifier = Modifier.testTag("linkedDevicesRevokeAllButton"),
                        titleColor = red,
                        iconColor = red,
                        enabled = !linkedDevices.revokingAll,
                        trailing = if (linkedDevices.revokingAll) {
                            {
                                CircularProgressIndicator(
                                    Modifier.size(16.dp),
                                    color = red,
                                    strokeWidth = 2.dp,
                                )
                            }
                        } else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkedWebDeviceRow(
    device: LinkedWebDevice,
    isRevoking: Boolean,
    formatter: DateTimeFormatter,
    onRevoke: () -> Unit,
) {
    val red = MaterialTheme.gradeyColors.red
    val subtitle = remember(device.osName, device.schoolName, device.studentName) {
        buildList {
            add(device.osName)
            val detail = device.schoolName?.takeIf { it.isNotBlank() } ?: device.studentName.takeIf { it.isNotBlank() }
            if (detail != null) add(detail)
        }.joinToString(" · ")
    }
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = GradeySpacing.xs, vertical = GradeySpacing.md)
            .testTag("linkedDeviceRow-${device.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GradeySpacing.md),
        ) {
            SettingsIcon(device.hugeiconName)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(device.browserName, style = GradeyType.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = GradeyType.caption, color = MaterialTheme.gradeyColors.secondaryLabel)
            }
            if (isRevoking) {
                CircularProgressIndicator(Modifier.size(16.dp), color = red, strokeWidth = 2.dp)
            } else {
                Box(
                    Modifier.heightIn(min = 36.dp)
                        .clip(CircleShape)
                        .background(red.copy(alpha = 0.10f), CircleShape)
                        .clickable(role = Role.Button, onClick = onRevoke)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("linkedDeviceRevoke-${device.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.settings_linked_devices_revoke_button),
                        style = GradeyType.footnoteBold,
                        color = red,
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(start = SettingsIconFrame + GradeySpacing.md),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "${stringResource(R.string.settings_linked_devices_first_login)} · ${formatDeviceTimestamp(device.firstLoginAt, formatter)}",
                style = GradeyType.caption2.tabular(),
                color = MaterialTheme.gradeyColors.secondaryLabel,
            )
            Text(
                "${stringResource(R.string.settings_linked_devices_last_active)} · ${formatDeviceTimestamp(device.lastActiveAt, formatter)}",
                style = GradeyType.caption2.tabular(),
                color = MaterialTheme.gradeyColors.secondaryLabel,
            )
        }
    }
}

@Composable
private fun rememberDeviceTimestampFormatter(): DateTimeFormatter {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(context, locale) {
        val skeleton = if (DateFormat.is24HourFormat(context)) "dMMMHm" else "dMMMhmm"
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .withZone(ZoneId.systemDefault())
    }
}

private fun formatDeviceTimestamp(iso: String, formatter: DateTimeFormatter): String =
    runCatching { formatter.format(Instant.parse(iso)) }.getOrDefault(iso)

// MARK: - Pairing Confirmation Sheet

@Composable
internal fun LinkWebDeviceConfirmationSheet(
    approval: PendingWebDeviceApproval,
    schoolSummary: String?,
    isApproving: Boolean,
    errorMessage: String?,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
) {
    GradeySheet(onDismiss = { if (!isApproving) onCancel() }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GradeySpacing.md),
        ) {
            Text(
                stringResource(R.string.settings_linked_devices_confirm_title),
                Modifier.weight(1f).padding(start = GradeySpacing.xs).semantics { heading() },
                style = GradeyType.headline,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ModalCloseButton(
                onClick = { if (!isApproving) onCancel() },
                contentDescription = stringResource(R.string.settings_cancel),
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GradeySpacing.md),
        ) {
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                GradeyIcon(HugeIcons.LaptopPhoneSync, size = 24.dp, tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(approval.preview.browserName, style = GradeyType.title3, color = MaterialTheme.colorScheme.onSurface)
                Text(approval.preview.osName, style = GradeyType.subheadline, color = MaterialTheme.gradeyColors.secondaryLabel)
            }
        }

        SettingsGroup {
            SettingsValueRow(
                stringResource(R.string.settings_linked_devices_confirm_browser),
                approval.preview.browserName,
            )
            Hairline(Modifier.padding(horizontal = GradeySpacing.xs))
            SettingsValueRow(
                stringResource(R.string.settings_linked_devices_confirm_os),
                approval.preview.osName,
            )
            if (!schoolSummary.isNullOrBlank()) {
                Hairline(Modifier.padding(horizontal = GradeySpacing.xs))
                SettingsValueRow(
                    stringResource(R.string.settings_linked_devices_confirm_account),
                    schoolSummary,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
        ) {
            GradeyIcon(
                HugeIcons.SecurityCheck,
                Modifier.padding(top = 1.dp),
                size = 16.dp,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.settings_linked_devices_confirm_security_note),
                Modifier.weight(1f),
                style = GradeyType.footnote,
                color = MaterialTheme.gradeyColors.secondaryLabel,
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            InlineNotice(errorMessage)
        }

        Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm)) {
            GradeyPrimaryButton(
                text = stringResource(R.string.settings_linked_devices_confirm_approve),
                onClick = onApprove,
                modifier = Modifier.testTag("approveWebDeviceButton"),
                enabled = !isApproving,
                loading = isApproving,
            )
            PlainLink(
                text = stringResource(R.string.settings_cancel),
                onClick = onCancel,
                modifier = Modifier.testTag("cancelWebDeviceButton"),
                enabled = !isApproving,
                color = MaterialTheme.gradeyColors.secondaryLabel,
                showsArrow = false,
                fillWidth = true,
            )
        }
    }
}

// MARK: - QR Camera Scanner Sheet

@Composable
internal fun QRDeviceScannerSheet(
    onScan: suspend (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val hasCameraHardware = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    var cameraGranted by remember(context, windowFocused) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionRequested = true
        cameraGranted = granted
    }
    LaunchedEffect(hasCameraHardware, cameraGranted, permissionRequested) {
        if (hasCameraHardware && !cameraGranted && !permissionRequested) {
            permissionRequested = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val scope = rememberCoroutineScope()
    var processing by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var manualExpanded by rememberSaveable { mutableStateOf(!hasCameraHardware) }
    var manualInput by rememberSaveable { mutableStateOf("") }
    val invalidQrText = stringResource(R.string.settings_linked_devices_scanner_invalid_qr)

    fun submitCode(raw: String, fromCamera: Boolean) {
        if (processing) return
        processing = true
        scanError = null
        scope.launch {
            val accepted = onScan(raw)
            if (accepted) {
                onDismiss()
            } else {
                scanError = invalidQrText
                if (fromCamera) delay(1_200L)
                processing = false
            }
        }
    }

    GradeySheet(onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GradeySpacing.md),
        ) {
            Text(
                stringResource(R.string.settings_linked_devices_link_action),
                Modifier.weight(1f).padding(start = GradeySpacing.xs).semantics { heading() },
                style = GradeyType.headline,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ModalCloseButton(
                onClick = onDismiss,
                contentDescription = stringResource(R.string.settings_cancel),
            )
        }

        when {
            hasCameraHardware && cameraGranted -> {
                Box(
                    Modifier.fillMaxWidth()
                        .height(312.dp)
                        .clip(RoundedCornerShape(GradeyRadius.xl))
                        .background(GradeyColors.Black)
                        .testTag("qrCameraScannerPreview"),
                    contentAlignment = Alignment.Center,
                ) {
                    CameraQrPreview(
                        isPaused = processing,
                        onQrDecoded = { code -> submitCode(code, fromCamera = true) },
                    )
                    Box(
                        Modifier.size(204.dp)
                            .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(GradeyRadius.xl))
                            .background(GradeyColors.Black.copy(alpha = 0.08f), RoundedCornerShape(GradeyRadius.xl)),
                    )
                    Row(
                        Modifier.align(Alignment.BottomCenter)
                            .padding(GradeySpacing.md)
                            .background(GradeyColors.Black.copy(alpha = 0.66f), CircleShape)
                            .padding(horizontal = GradeySpacing.lg, vertical = GradeySpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
                    ) {
                        if (processing) {
                            CircularProgressIndicator(
                                Modifier.size(14.dp),
                                color = GradeyColors.White,
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(
                            scanError ?: stringResource(R.string.settings_linked_devices_scanner_hint),
                            style = GradeyType.footnote,
                            color = GradeyColors.White,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            hasCameraHardware && !permissionRequested -> {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = GradeySpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(GradeySpacing.md),
                ) {
                    CircularProgressIndicator(
                        Modifier.size(26.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        stringResource(R.string.settings_linked_devices_scanner_requesting),
                        style = GradeyType.subheadline,
                        color = MaterialTheme.gradeyColors.secondaryLabel,
                    )
                }
            }

            else -> {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.md, vertical = GradeySpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
                ) {
                    GradeyIcon(HugeIcons.Camera01, size = 30.dp, tint = MaterialTheme.gradeyColors.secondaryLabel)
                    Text(
                        stringResource(R.string.settings_linked_devices_scanner_denied_title),
                        style = GradeyType.headline,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.settings_linked_devices_scanner_denied_message),
                        style = GradeyType.subheadline,
                        color = MaterialTheme.gradeyColors.secondaryLabel,
                        textAlign = TextAlign.Center,
                    )
                    if (hasCameraHardware) {
                        Spacer(Modifier.height(GradeySpacing.xs))
                        GradeyTonalButton(
                            text = stringResource(R.string.settings_permission_open_settings),
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null),
                                        ),
                                    )
                                }
                            },
                            icon = HugeIcons.Settings02,
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm)) {
            if (hasCameraHardware && cameraGranted && !manualExpanded) {
                PlainLink(
                    text = stringResource(R.string.settings_linked_devices_manual_toggle),
                    onClick = { manualExpanded = true },
                    modifier = Modifier.testTag("qrManualLinkToggle"),
                    showsArrow = false,
                    fillWidth = true,
                )
            }
            AnimatedVisibility(visible = manualExpanded || !hasCameraHardware || !cameraGranted) {
                Column(verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm)) {
                    BrandTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it; scanError = null },
                        modifier = Modifier.fillMaxWidth().testTag("qrManualLinkField"),
                        placeholder = stringResource(R.string.settings_linked_devices_manual_placeholder),
                        enabled = !processing,
                        imeAction = ImeAction.Done,
                        onImeAction = { if (manualInput.isNotBlank()) submitCode(manualInput, fromCamera = false) },
                    )
                    if (scanError != null && (!hasCameraHardware || !cameraGranted || manualExpanded)) {
                        InlineNotice(scanError!!)
                    }
                    GradeyTonalButton(
                        text = stringResource(R.string.settings_linked_devices_manual_submit),
                        onClick = { submitCode(manualInput, fromCamera = false) },
                        modifier = Modifier.fillMaxWidth().testTag("qrManualLinkSubmit"),
                        enabled = manualInput.isNotBlank() && !processing,
                        loading = processing,
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraQrPreview(
    isPaused: Boolean,
    onQrDecoded: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentPaused by rememberUpdatedState(isPaused)
    val currentOnDecoded by rememberUpdatedState(onQrDecoded)
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        providerFuture.addListener(
            {
                val cameraProvider = runCatching { providerFuture.get() }.getOrNull() ?: return@addListener
                boundProvider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val reader = QRCodeReader()
                val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                    put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
                    put(DecodeHintType.TRY_HARDER, true)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imageAnalysis ->
                        imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                            proxy.use { frame ->
                                if (!currentPaused) {
                                    decodeQrFromFrame(frame, reader, hints)?.let { rawText ->
                                        mainExecutor.execute {
                                            if (!currentPaused) currentOnDecoded(rawText)
                                        }
                                    }
                                }
                            }
                        }
                    }
                runCatching {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                }
            },
            mainExecutor,
        )
        onDispose {
            runCatching { boundProvider?.unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize(),
    )
}

private fun decodeQrFromFrame(
    image: ImageProxy,
    reader: QRCodeReader,
    hints: Map<DecodeHintType, Any>,
): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    val buffer = plane.buffer
    buffer.rewind()
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val yBytes = ByteArray(width * height)
    if (rowStride == width && pixelStride == 1) {
        buffer.get(yBytes, 0, yBytes.size)
    } else {
        val rowBuffer = ByteArray(rowStride)
        for (row in 0 until height) {
            val remaining = buffer.remaining()
            if (remaining <= 0) break
            val bytesToRead = minOf(rowStride, remaining)
            buffer.get(rowBuffer, 0, bytesToRead)
            val destOffset = row * width
            if (pixelStride == 1) {
                System.arraycopy(rowBuffer, 0, yBytes, destOffset, minOf(width, bytesToRead))
            } else {
                for (col in 0 until width) {
                    val srcIndex = col * pixelStride
                    if (srcIndex < bytesToRead) yBytes[destOffset + col] = rowBuffer[srcIndex]
                }
            }
        }
    }
    val source = PlanarYUVLuminanceSource(yBytes, width, height, 0, 0, width, height, false)
    return tryDecodeSource(source, reader, hints) ?: tryDecodeSource(source.invert(), reader, hints)
}

private fun tryDecodeSource(
    source: com.google.zxing.LuminanceSource,
    reader: QRCodeReader,
    hints: Map<DecodeHintType, Any>,
): String? = try {
    reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text?.takeIf { it.isNotBlank() }
} catch (_: Exception) {
    null
} finally {
    reader.reset()
}
