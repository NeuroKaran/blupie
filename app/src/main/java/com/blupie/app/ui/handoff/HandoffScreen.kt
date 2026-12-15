package com.blupie.app.ui.handoff

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.platform.qr.QrCodeExporter
import com.blupie.app.platform.upi.DiscoveredUpiApp
import com.blupie.app.platform.upi.UpiHandoffLauncher
import com.blupie.app.platform.workers.BlupieNotifications
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieSubpageHeader
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.RollingRupeeText
import com.blupie.app.ui.designsystem.blupieEntrance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HandoffScreen(
    onBack: () -> Unit,
    onGoToConfirm: (expenseId: String) -> Unit,
    onPausedToHome: () -> Unit,
    viewModel: HandoffViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    var hasNotifPerm by remember { mutableStateOf(BlupieNotifications.hasNotificationPermission(context)) }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted
        val msg = if (granted) "Floating copy helper enabled" else "Notification permission denied"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    val upiResultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onActivityResultReturned(result.data)
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HandoffEffect.LaunchForResult -> {
                    runCatching { upiResultLauncher.launch(effect.intent) }
                        .onFailure {
                            viewModel.onLaunchDispatchFailed(
                                "No UPI app available for this link. Switch to Guided QR Pay.",
                            )
                        }
                }
                is HandoffEffect.LaunchDirect -> {
                    val savedUri = if (effect.saveQrToGallery && !effect.qrPayload.isNullOrBlank()) {
                        QrCodeExporter.saveQrToGallery(
                            context = context,
                            payload = effect.qrPayload,
                            payeeLabel = effect.payeeDisplay,
                            amountFormatted = effect.amountFormatted,
                        ).getOrNull()
                    } else {
                        null
                    }
                    BlupieNotifications.postPayAssistNotification(
                        context = context,
                        expenseId = viewModel.expenseId,
                        payeeDisplay = effect.payeeDisplay,
                        payeeVpa = effect.payeeVpa,
                        amountParam = effect.amountParam,
                        amountFormatted = effect.amountFormatted,
                        qrSavedToGallery = savedUri != null,
                    )
                    val toastMsg = if (savedUri != null) {
                        "QR saved to Gallery & UPI ID copied — tap Scan QR → Upload from gallery in ${effect.targetAppLabel}"
                    } else {
                        effect.toastMessage
                    }
                    Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                    runCatching { context.startActivity(effect.intent) }
                        .onFailure {
                            BlupieNotifications.cancelPayAssistNotification(context)
                            viewModel.onLaunchDispatchFailed("Could not open the selected UPI app.")
                        }
                }
                is HandoffEffect.CallbackRecordedToConfirm -> onGoToConfirm(effect.expenseId)
                HandoffEffect.PausedToHome -> onPausedToHome()
            }
        }
    }

    val isModeA = state.selectedMode == HandoffMode.APP_LAUNCH_ONLY || state.hasSignedQrConflict
    val appsForCurrentMode = remember(state.installedApps, isModeA) {
        if (isModeA) {
            state.installedApps.filter { it.hasLaunchIntent }
        } else {
            state.installedApps.filter { it.handlesUpiPayUri }
        }
    }
    val selectedAppLabel = remember(state.installedApps, state.selectedPackage) {
        state.installedApps.firstOrNull { it.packageName == state.selectedPackage }?.label
    }
    val qrBitmap by produceState<ImageBitmap?>(initialValue = null, state.qrPayloadForDisplay) {
        val payload = state.qrPayloadForDisplay
        value = if (payload.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                QrCodeExporter.generateQrBitmap(payload, sizePx = 560)?.asImageBitmap()
            }
        }
    }

    BlupieAtmosphericBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenTop),
        ) {
            BlupieSubpageHeader(
                eyebrow = "UPI handoff",
                title = "Pay via UPI",
                onBack = onBack,
                modifier = Modifier.blupieEntrance(index = 0),
            )

            Spacer(modifier = Modifier.height(spacing.xl))

            state.expense?.let { expense ->
                BlupieGroupedCard(
                    modifier = Modifier.blupieEntrance(index = 1),
                    contentPadding = PaddingValues(
                        horizontal = spacing.lg,
                        vertical = spacing.lg,
                    ),
                ) {
                    Text(
                        text = "Ready to pay",
                        style = type.editorialEyebrow,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (expense.amountPaise.value > 0L) {
                        RollingRupeeText(
                            text = expense.amountPaise.toRupeesFormatted(alwaysShowPaise = true),
                            style = type.rupeeHero,
                            color = Color.White,
                        )
                    } else {
                        Text(
                            text = "Enter amount in UPI app",
                            style = type.editorialTitle,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "You'll enter the exact ₹ paid when you return.",
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.md))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(spacing.md))

                    Text(
                        text = expense.reason,
                        style = type.sectionTitle,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val payeeDisplay = listOfNotNull(expense.recipientName, expense.recipientVpa)
                        .joinToString(" · ")
                        .ifBlank { "UPI payee" }
                    Text(
                        text = payeeDisplay,
                        style = type.bodyMedium,
                        color = Color.White.copy(alpha = 0.74f),
                    )

                    if (!expense.recipientVpa.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White,
                                shape = RoundedCornerShape(999.dp),
                                onClick = {
                                    if (viewModel.onCopyVpa()) {
                                        Toast.makeText(context, "Copied ${expense.recipientVpa}", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text("Copy UPI ID", style = type.chipLabel)
                                }
                            }
                            if (expense.amountPaise.value > 0L) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    shape = RoundedCornerShape(999.dp),
                                    onClick = {
                                        if (viewModel.onCopyAmount()) {
                                            Toast.makeText(
                                                context,
                                                "Copied ${expense.amountPaise.toRupeesFormatted()}",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text("Copy amount", style = type.chipLabel)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 2),
                contentPadding = PaddingValues(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.cardPaddingVertical,
                ),
            ) {
                Text(
                    text = "Payment method",
                    style = type.sectionTitle,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(spacing.sm))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val uriModeSelected = !isModeA
                    Surface(
                        color = if (uriModeSelected) colors.cobaltPrimary else Color.White.copy(alpha = 0.14f),
                        contentColor = if (state.hasSignedQrConflict) Color.White.copy(alpha = 0.45f) else Color.White,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.onSelectMode(HandoffMode.UPI_CHOOSER_URI) },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "UPI Link",
                                style = type.chipLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        color = if (isModeA) colors.cobaltPrimary else Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.onSelectMode(HandoffMode.APP_LAUNCH_ONLY) },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Guided QR Pay",
                                style = type.chipLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.sm))

                val hasOpenAmountQr = state.hasScannedQr && (state.expense?.amountPaise?.value ?: 0L) == 0L
                val guidanceText = when {
                    state.hasSignedQrConflict ->
                        "Signed QR detected. Changing or adding an amount breaks the QR signature in external links — save or scan this QR inside your UPI app."
                    state.isLikelyMerchantQr && isModeA ->
                        "Merchant QRs fail unsigned upi://pay links on most UPI apps. Save the QR to Gallery & open your UPI app (Scan QR → Upload from gallery)."
                    state.isRetryAfterFailure ->
                        "Last UPI link attempt did not complete. Guided QR Pay saves the QR to Gallery & copies the UPI ID so your UPI app won't block the payment."
                    isModeA ->
                        "Saves a crisp QR to Gallery, copies the UPI ID, and pins a floating copy helper notification while you pay inside your UPI app."
                    hasOpenAmountQr ->
                        "Launches the unmodified QR payload into your UPI app so its signature stays intact. Enter the amount there, pay, then confirm here."
                    else ->
                        "Tries a upi://pay deep link. Note: GPay, PhonePe, Paytm & merchant QRs often fail risk checks here — use Guided QR Pay instead."
                }
                Text(
                    text = guidanceText,
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.78f),
                )

                if (isModeA && qrBitmap != null && state.qrPayloadForDisplay != null) {
                    Spacer(modifier = Modifier.height(spacing.md))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(spacing.md))

                    val payload = state.qrPayloadForDisplay.orEmpty()
                    val payeeLabel = state.expense?.recipientName?.takeIf { it.isNotBlank() }
                        ?: state.expense?.recipientVpa
                    val amountLabel = state.expense?.amountPaise?.takeIf { it.value > 0L }?.toRupeesFormatted()

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(172.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            qrBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "UPI payment QR code",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    shape = RoundedCornerShape(999.dp),
                                    onClick = {
                                        scope.launch {
                                            QrCodeExporter.saveQrToGallery(
                                                context = context,
                                                payload = payload,
                                                payeeLabel = payeeLabel,
                                                amountFormatted = amountLabel,
                                            ).onSuccess {
                                                Toast.makeText(
                                                    context,
                                                    "Saved to Pictures/Blupie",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: "Could not save QR",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text("Save QR", style = type.chipLabel)
                                    }
                                }
                            }

                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White,
                                shape = RoundedCornerShape(999.dp),
                                onClick = {
                                    scope.launch {
                                        QrCodeExporter.createShareQrIntent(
                                            context = context,
                                            payload = payload,
                                            payeeLabel = payeeLabel,
                                            amountFormatted = amountLabel,
                                        ).onSuccess { shareIntent ->
                                            runCatching { context.startActivity(shareIntent) }
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.message ?: "Could not share QR",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text("Share QR", style = type.chipLabel)
                                }
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
                            Surface(
                                color = colors.pendingContainer.copy(alpha = 0.92f),
                                contentColor = colors.pendingContent,
                                shape = RoundedCornerShape(999.dp),
                                onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text("Enable floating copy helper", style = type.chipLabel)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.md))
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                Spacer(modifier = Modifier.height(spacing.md))

                Text(
                    text = if (isModeA) "Choose UPI app to open" else "Choose UPI app",
                    style = type.cardTitle,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(spacing.sm))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isModeA) {
                        SystemChooserRow(
                            selected = state.selectedMode == HandoffMode.UPI_CHOOSER_URI,
                            onSelect = { viewModel.onSelectApp(UpiHandoffLauncher.SYSTEM_CHOOSER_PKG) },
                        )
                    }

                    if (appsForCurrentMode.isEmpty()) {
                        Text(
                            text = if (isModeA) {
                                "No installed UPI apps detected on this device."
                            } else {
                                "No UPI link handlers detected; switch to Guided QR Pay or install a UPI app."
                            },
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    } else {
                        appsForCurrentMode.forEach { app ->
                            val isSelected = state.selectedPackage == app.packageName &&
                                (isModeA || state.selectedMode == HandoffMode.UPI_TARGETED_URI)
                            UpiAppRow(
                                app = app,
                                selected = isSelected,
                                isDefault = state.defaultUpiPkg == app.packageName,
                                isGuidedMode = isModeA,
                                onSelect = { viewModel.onSelectApp(app.packageName) },
                                onTogglePin = { viewModel.onSetDefaultApp(app.packageName) },
                            )
                        }
                    }
                }
            }

            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(spacing.md))
                Surface(
                    color = colors.failureContainer,
                    contentColor = colors.failureContent,
                    shape = RoundedCornerShape(spacing.controlRadius),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.errorMessage.orEmpty(),
                        style = type.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            val canSaveQrToGallery = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                !state.qrPayloadForDisplay.isNullOrBlank()
            val primaryCtaLabel = when {
                isModeA && canSaveQrToGallery && !selectedAppLabel.isNullOrBlank() ->
                    "Save QR & Open $selectedAppLabel"
                isModeA && !selectedAppLabel.isNullOrBlank() ->
                    "Open $selectedAppLabel & Copy VPA"
                isModeA -> "Open UPI App & Copy VPA"
                state.selectedMode == HandoffMode.UPI_TARGETED_URI && !selectedAppLabel.isNullOrBlank() ->
                    "Pay via $selectedAppLabel"
                else -> "Pay with UPI"
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 3),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                BlupiePrimaryButton(
                    text = primaryCtaLabel,
                    enabled = !state.isLaunching && state.expense != null,
                    onClick = { viewModel.onLaunchUpi(saveQrToGallery = canSaveQrToGallery) },
                    modifier = Modifier.fillMaxWidth(),
                )

                BlupieSecondaryGlassButton(
                    text = "Pause & Skip this spend",
                    leadingIcon = Icons.Rounded.Pause,
                    onClick = viewModel::onPauseAndSkip,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}

@Composable
private fun SystemChooserRow(
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) colors.cobaltPrimary.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.08f),
            )
            .border(
                width = 1.dp,
                color = if (selected) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Ask every time (System Chooser)",
                style = type.cardTitle.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                color = Color.White,
            )
            Text(
                text = "Pick from installed UPI link handlers",
                style = type.caption,
                color = Color.White.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun UpiAppRow(
    app: DiscoveredUpiApp,
    selected: Boolean,
    isDefault: Boolean,
    isGuidedMode: Boolean,
    onSelect: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val bitmap = remember(app.packageName) {
        app.icon?.toBitmap(width = 96, height = 96)?.asImageBitmap()
    }
    val isStrictIntentBlocker = app.packageName in UpiHandoffLauncher.STRICT_INTENT_BLOCKER_PACKAGES
    val subtitle = when {
        isGuidedMode -> "Save QR to Gallery + Copy VPA + Open"
        isStrictIntentBlocker -> "Often blocks upi://pay links — try Guided QR Pay"
        app.handlesUpiPayUri -> "Supports upi://pay & Guided QR Pay"
        else -> "Direct open with Guided QR Pay"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) colors.cobaltPrimary.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.08f),
            )
            .border(
                width = 1.dp,
                color = if (selected) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = app.label,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = null,
                    tint = Color.White,
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = type.cardTitle.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                color = Color.White,
            )
            Text(
                text = subtitle,
                style = type.caption,
                color = Color.White.copy(alpha = 0.72f),
            )
        }

        IconButton(onClick = onTogglePin) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = "Pin as default",
                tint = if (isDefault) Color.White else Color.White.copy(alpha = 0.45f),
            )
        }
    }
}
