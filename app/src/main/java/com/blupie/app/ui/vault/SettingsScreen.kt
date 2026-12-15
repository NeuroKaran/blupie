package com.blupie.app.ui.vault

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.platform.ai.AiEngineStatus
import com.blupie.app.platform.notifications.NotificationListenerHelper
import com.blupie.app.platform.security.BiometricLockHelper
import com.blupie.app.platform.workers.BlupieNotifications
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieSubpageHeader
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieEntrance

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: LedgerVaultViewModel = hiltViewModel(),
) {
    val state by viewModel.vaultState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    var hasNotifPerm by remember { mutableStateOf(BlupieNotifications.hasNotificationPermission(context)) }
    var hasListenerAccess by remember { mutableStateOf(NotificationListenerHelper.isNotificationAccessGranted(context)) }
    var canAuthenticate by remember { mutableStateOf(BiometricLockHelper.canAuthenticate(context)) }
    var showLicenses by remember { mutableStateOf(false) }
    var confirmRemoveAiModel by remember { mutableStateOf(false) }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importAiModel(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPerm = BlupieNotifications.hasNotificationPermission(context)
                hasListenerAccess = NotificationListenerHelper.isNotificationAccessGranted(context)
                canAuthenticate = BiometricLockHelper.canAuthenticate(context)
                viewModel.refreshAiModel()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val toggleAppLock: (Boolean) -> Unit = { targetEnabled ->
        if (targetEnabled && !canAuthenticate) {
            Toast.makeText(
                context,
                "Set up biometrics or a device screen lock first",
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            val activity = context.findFragmentActivity()
            if (activity != null && canAuthenticate) {
                BiometricLockHelper.authenticate(
                    activity = activity,
                    title = if (targetEnabled) "Enable app lock" else "Disable app lock",
                    subtitle = if (targetEnabled) {
                        "Confirm your biometrics or device PIN"
                    } else {
                        "Confirm your identity to turn off app lock"
                    },
                    onSuccess = { viewModel.setBiometricLockEnabled(targetEnabled) },
                    onError = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    onCanceled = {},
                )
            } else {
                viewModel.setBiometricLockEnabled(targetEnabled)
            }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted
        val msg = if (granted) "Notifications enabled" else "Notifications remain disabled"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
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
                eyebrow = "Preferences",
                title = "Settings",
                onBack = onBack,
                modifier = Modifier.blupieEntrance(index = 0),
            )

            Spacer(modifier = Modifier.height(spacing.md))

            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 4),
                contentPadding = PaddingValues(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.cardPaddingVertical,
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "On-device AI · Ask Blupie",
                            style = type.sectionTitle,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val aiModel = state.aiModelInfo
                        val aiSubtitle = if (aiModel != null) {
                            val mb = aiModel.sizeBytes / (1024 * 1024)
                            "${aiModel.displayName} (${mb} MB) · CPU-only · 2.5m idle unload"
                        } else {
                            "No .litertlm model connected yet. Select gemma3-1b-it-int4.litertlm."
                        }
                        Text(
                            text = aiSubtitle,
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }

                state.aiImportProgress?.let { progress ->
                    Spacer(modifier = Modifier.height(spacing.sm))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = colors.cobaltPrimary,
                        trackColor = Color.White.copy(alpha = 0.16f),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = colors.cobaltPrimary.copy(alpha = 0.85f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(999.dp),
                        onClick = { modelPickerLauncher.launch(arrayOf("*/*")) },
                    ) {
                        Text(
                            text = if (state.aiModelInfo != null) "Replace Model" else "Select Model",
                            style = type.chipLabel,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    if (state.aiStatus is AiEngineStatus.Ready) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp),
                            onClick = { viewModel.unloadAiModelNow() },
                        ) {
                            Text(
                                text = "Unload CPU",
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (state.aiModelInfo?.isManagedInternalCopy == true) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color(0xFFFFB4AB),
                            shape = RoundedCornerShape(999.dp),
                            onClick = { confirmRemoveAiModel = true },
                        ) {
                            Text(
                                text = "Remove Copy",
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 1),
                contentPadding = PaddingValues(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.cardPaddingVertical,
                ),
                onClick = { toggleAppLock(!state.prefs.biometricLockEnabled) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App lock",
                            style = type.sectionTitle,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (canAuthenticate) {
                                "Use biometrics or device PIN"
                            } else {
                                "Set up a screen lock in device Settings first"
                            },
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    Switch(
                        checked = state.prefs.biometricLockEnabled,
                        onCheckedChange = toggleAppLock,
                        enabled = canAuthenticate || state.prefs.biometricLockEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.cobaltPrimary,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                            uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                            uncheckedBorderColor = Color.White.copy(alpha = 0.32f),
                            disabledCheckedThumbColor = Color.White.copy(alpha = 0.6f),
                            disabledCheckedTrackColor = colors.cobaltPrimary.copy(alpha = 0.45f),
                            disabledUncheckedThumbColor = Color.White.copy(alpha = 0.4f),
                            disabledUncheckedTrackColor = Color.White.copy(alpha = 0.10f),
                            disabledUncheckedBorderColor = Color.White.copy(alpha = 0.18f),
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 3),
                contentPadding = PaddingValues(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.cardPaddingVertical,
                ),
                onClick = {
                    if (hasListenerAccess) {
                        viewModel.setNotificationAutoCaptureEnabled(!state.prefs.notificationAutoCaptureEnabled)
                    } else {
                        NotificationListenerHelper.openNotificationAccessSettings(context)
                    }
                },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-track UPI notifications",
                            style = type.sectionTitle,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                !hasListenerAccess ->
                                    "Auto-log UPI & bank notifications offline. No SMS."
                                state.prefs.notificationAutoCaptureEnabled ->
                                    "Active · Listening on-device."
                                else ->
                                    "Paused."
                            },
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    Switch(
                        checked = hasListenerAccess && state.prefs.notificationAutoCaptureEnabled,
                        onCheckedChange = { enabled ->
                            if (hasListenerAccess) {
                                viewModel.setNotificationAutoCaptureEnabled(enabled)
                            } else {
                                NotificationListenerHelper.openNotificationAccessSettings(context)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.cobaltPrimary,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                            uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                            uncheckedBorderColor = Color.White.copy(alpha = 0.32f),
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.sm))
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                Spacer(modifier = Modifier.height(spacing.sm))

                Text(
                    text = if (!hasListenerAccess) {
                        "If greyed out: App Info → ⋮ → Allow restricted settings."
                    } else {
                        "Allow Autostart & unrestricted battery for reliable capture."
                    },
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.65f),
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = colors.cobaltPrimary.copy(alpha = 0.85f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(999.dp),
                        onClick = { NotificationListenerHelper.openNotificationAccessSettings(context) },
                    ) {
                        Text(
                            text = if (hasListenerAccess) "Notification Access ✓" else "Grant Access",
                            style = type.chipLabel,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(999.dp),
                        onClick = { NotificationListenerHelper.openAppDetailsSettings(context) },
                    ) {
                        Text(
                            text = "App Info & Battery",
                            style = type.chipLabel,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 4),
                contentPadding = PaddingValues(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.cardPaddingVertical,
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "On-device AI · Ask Blupie",
                            style = type.sectionTitle,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val aiModel = state.aiModelInfo
                        val aiSubtitle = if (aiModel != null) {
                            val mb = aiModel.sizeBytes / (1024 * 1024)
                            "${aiModel.displayName} (${mb} MB) · CPU-only · 2.5m idle unload"
                        } else {
                            "No .litertlm model connected yet. Select gemma3-1b-it-int4.litertlm."
                        }
                        Text(
                            text = aiSubtitle,
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }

                state.aiImportProgress?.let { progress ->
                    Spacer(modifier = Modifier.height(spacing.sm))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = colors.cobaltPrimary,
                        trackColor = Color.White.copy(alpha = 0.16f),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = colors.cobaltPrimary.copy(alpha = 0.85f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(999.dp),
                        onClick = { modelPickerLauncher.launch(arrayOf("*/*")) },
                    ) {
                        Text(
                            text = if (state.aiModelInfo != null) "Replace Model" else "Select Model",
                            style = type.chipLabel,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    if (state.aiStatus is AiEngineStatus.Ready) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp),
                            onClick = { viewModel.unloadAiModelNow() },
                        ) {
                            Text(
                                text = "Unload CPU",
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (state.aiModelInfo?.isManagedInternalCopy == true) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color(0xFFFFB4AB),
                            shape = RoundedCornerShape(999.dp),
                            onClick = { confirmRemoveAiModel = true },
                        ) {
                            Text(
                                text = "Remove Copy",
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 3),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                BlupieSecondaryGlassButton(
                    text = "Open Source Licenses",
                    leadingIcon = Icons.Rounded.Description,
                    onClick = { showLicenses = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            containerColor = colors.skyHighlight,
            title = { Text("Open Source & Asset Licenses", style = type.editorialTitle, color = colors.inkPrimary) },
            text = {
                Text(
                    text = "• Newsreader & Geist — SIL Open Font License (OFL)\n" +
                        "• AndroidX (Compose, Room, WorkManager, CameraX, Biometric, Hilt) — Apache 2.0\n" +
                        "• Google LiteRT-LM (On-device CPU LLM runtime) — Apache 2.0\n" +
                        "• Material Icons — Apache 2.0\n" +
                        "• Rangoli geometry & 3D Silver Rupee Coin — 100% original procedural Compose Canvas\n" +
                        "• UPI app icons & labels — loaded dynamically from Android PackageManager at runtime",
                    style = type.bodyMedium,
                    color = colors.inkSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) {
                    Text("Close", style = type.buttonLabel, color = colors.cobaltPrimary)
                }
            },
        )
    }

    if (confirmRemoveAiModel) {
        AlertDialog(
            onDismissRequest = { confirmRemoveAiModel = false },
            containerColor = colors.skyHighlight,
            title = {
                Text("Remove local model copy?", style = type.editorialTitle, color = colors.inkPrimary)
            },
            text = {
                Text(
                    text = "Deletes Blupie's internal copy of the model to free storage. Your Downloads file and saved chats stay safe.",
                    style = type.bodyMedium,
                    color = colors.inkSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveAiModel = false }) {
                    Text("Cancel", style = type.buttonLabel, color = colors.inkSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoveAiModel = false
                        viewModel.removeLocalAiModelCopy()
                    },
                ) {
                    Text("Remove", style = type.buttonLabel, color = colors.failureContent)
                }
            },
        )
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
