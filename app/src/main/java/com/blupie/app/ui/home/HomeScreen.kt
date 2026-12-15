package com.blupie.app.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.platform.notifications.NotificationListenerHelper
import com.blupie.app.ui.common.ExpenseRowCard
import com.blupie.app.ui.common.formatTimestampShort
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieBottomDock
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieHeaderCircleAction
import com.blupie.app.ui.designsystem.BlupieLogo
import com.blupie.app.ui.designsystem.BlupieNavTab
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieStatusBadge
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.BlupieWordmark
import com.blupie.app.ui.designsystem.RollingRupeeText
import com.blupie.app.ui.designsystem.SilverRupeeCoin
import com.blupie.app.ui.designsystem.blupieEntrance
import com.blupie.app.ui.designsystem.blupieTactilePress
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    onNavigateTab: (BlupieNavTab) -> Unit,
    onPayClick: () -> Unit,
    onStartManual: () -> Unit,
    onOpenReconcile: (expenseId: String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAiChat: () -> Unit = {},
    showBottomDock: Boolean = true,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    var selectedDetail by remember { mutableStateOf<ExpenseWithCategory?>(null) }
    var editingTitleItem by remember { mutableStateOf<ExpenseWithCategory?>(null) }
    var hasListenerAccess by remember {
        mutableStateOf(NotificationListenerHelper.isNotificationAccessGranted(context))
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isHomeResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isHomeResumed = true
                    hasListenerAccess = NotificationListenerHelper.isNotificationAccessGranted(context)
                }
                Lifecycle.Event.ON_PAUSE -> isHomeResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var displayedTotalPaise by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(state.monthlyTotalPaise.value, isHomeResumed) {
        val latest = state.monthlyTotalPaise.value
        if (displayedTotalPaise == null) {
            displayedTotalPaise = latest
        } else if (isHomeResumed && displayedTotalPaise != latest) {
            delay(200)
            displayedTotalPaise = latest
        }
    }

    BlupieAtmosphericBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                    top = spacing.screenTop,
                    bottom = spacing.bottomDockClearance,
                ),
            ) {
                // 1. Clean edge-aligned top bar
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blupieEntrance(index = 0),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BlupieLogo(size = 32.dp)
                            BlupieWordmark(
                                style = type.brandMark,
                                color = Color.White,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BlupieHeaderCircleAction(
                                onClick = onOpenAiChat,
                                darkContent = false,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Ask Blupie AI",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            BlupieHeaderCircleAction(
                                onClick = onOpenSettings,
                                darkContent = false,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.lg))
                }

                // 2. Attention banners (pending confirmations / auto-track opt-in) grouped cleanly
                val showAutoTrackPrompt = !hasListenerAccess && !state.notificationPromptDismissed
                if (state.pendingReconciliations.isNotEmpty() || showAutoTrackPrompt) {
                    item {
                        BlupieGroupedCard(
                            modifier = Modifier.blupieEntrance(index = 1),
                        ) {
                            if (showAutoTrackPrompt) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            NotificationListenerHelper.openNotificationAccessSettings(context)
                                        }
                                        .padding(
                                            horizontal = spacing.cardPaddingHorizontal,
                                            vertical = 14.dp,
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(colors.cobaltPrimary.copy(alpha = 0.25f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "Auto-track UPI spends",
                                            style = type.cardTitle,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "Enable Notification Access · offline, no SMS",
                                            style = type.caption,
                                            color = Color.White.copy(alpha = 0.74f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Surface(
                                            color = Color.White.copy(alpha = 0.14f),
                                            contentColor = Color.White.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(999.dp),
                                            onClick = { viewModel.dismissNotificationPrompt() },
                                        ) {
                                            Text(
                                                text = "Later",
                                                style = type.caption,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                        Surface(
                                            color = colors.cobaltPrimary,
                                            contentColor = Color.White,
                                            shape = RoundedCornerShape(999.dp),
                                            onClick = {
                                                NotificationListenerHelper.openNotificationAccessSettings(context)
                                            },
                                        ) {
                                            Text(
                                                text = "Enable",
                                                style = type.caption,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }

                                if (state.pendingReconciliations.isNotEmpty()) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = spacing.cardPaddingHorizontal),
                                        color = Color.White.copy(alpha = 0.10f),
                                    )
                                }
                            }

                            if (state.pendingReconciliations.isNotEmpty()) {
                                val topPending = state.pendingReconciliations.first()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenReconcile(topPending.id) }
                                        .padding(
                                            horizontal = spacing.cardPaddingHorizontal,
                                            vertical = 14.dp,
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(colors.pendingContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Schedule,
                                            contentDescription = null,
                                            tint = colors.pendingContent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "${state.pendingReconciliations.size} pending confirmation",
                                            style = type.cardTitle,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "Confirm \"${topPending.reason}\"",
                                            style = type.caption,
                                            color = Color.White.copy(alpha = 0.74f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.6f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(spacing.lg))
                    }
                }

                // 3. Editorial Hero Balance + Decorative Coin (zero overlap with large figures)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blupieEntrance(index = 1),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = state.currentMonthLabel.ifBlank { "This month" },
                                    style = type.editorialEyebrow,
                                    color = Color.White,
                                )
                            }

                            SilverRupeeCoin(size = 104.dp)
                        }

                        RollingRupeeText(
                            text = MoneyPaise(displayedTotalPaise ?: state.monthlyTotalPaise.value)
                                .toRupeesFormatted(alwaysShowPaise = true),
                            style = type.rupeeHero,
                            color = Color.White,
                        )

                        if (state.pausedSavings.count > 0) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            Surface(
                                color = colors.pausedContainer.copy(alpha = 0.92f),
                                contentColor = colors.pausedContent,
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                val pausedText = if (state.pausedSavings.totalPaise.value > 0L) {
                                    "${state.pausedSavings.totalPaise.toRupeesFormatted()} saved · ${state.pausedSavings.count} skipped"
                                } else {
                                    "${state.pausedSavings.count} spend${if (state.pausedSavings.count == 1) "" else "s"} skipped"
                                }
                                Text(
                                    text = pausedText,
                                    style = type.chipLabel,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.lg))

                        BlupieSecondaryGlassButton(
                            text = "Manual",
                            leadingIcon = Icons.Rounded.EditNote,
                            onClick = onStartManual,
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.xxl))
                }

                // 4. Recent Activity Section Header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blupieEntrance(index = 2),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent activity",
                            style = type.sectionTitle,
                            color = Color.White,
                        )
                        if (state.recentSpends.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .blupieTactilePress()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onNavigateTab(BlupieNavTab.INSIGHTS) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "See all",
                                    style = type.caption,
                                    color = Color.White.copy(alpha = 0.80f),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                }

                // 5. Grouped Activity List Card
                item {
                    BlupieGroupedCard(
                        modifier = Modifier.blupieEntrance(index = 3),
                    ) {
                        if (state.recentSpends.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.xl, vertical = spacing.xxl),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Payments,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.88f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(spacing.xxs))
                                Text(
                                    text = "No spends yet",
                                    style = type.cardTitle,
                                    color = Color.White,
                                )
                                Text(
                                    text = "Tap Pay before spending, or Manual to log.",
                                    style = type.bodyMedium,
                                    color = Color.White.copy(alpha = 0.72f),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            state.recentSpends.forEachIndexed { idx, spendItem ->
                                ExpenseRowCard(
                                    item = spendItem,
                                    showDivider = idx < state.recentSpends.lastIndex,
                                    insetHorizontalPadding = true,
                                    onEditClick = { editingTitleItem = spendItem },
                                    onClick = {
                                        when (spendItem.expense.state) {
                                            ExpenseState.HANDOFF_LAUNCHED,
                                            ExpenseState.PENDING_BANK,
                                            -> onOpenReconcile(spendItem.expense.id)
                                            else -> selectedDetail = spendItem
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (showBottomDock) {
                BlupieBottomDock(
                    activeTab = BlupieNavTab.HOME,
                    onSelectTab = onNavigateTab,
                    onPayClick = onPayClick,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = spacing.md, vertical = 14.dp),
                )
            }
        }
    }

    selectedDetail?.let { detail ->
        ExpenseDetailDialog(
            item = detail,
            onDismiss = { selectedDetail = null },
            onEditTitle = {
                editingTitleItem = detail
                selectedDetail = null
            },
            onRetryOrConfirm = {
                selectedDetail = null
                onOpenReconcile(detail.expense.id)
            },
            onDelete = {
                viewModel.deleteExpense(detail.expense.id)
                selectedDetail = null
            },
        )
    }

    editingTitleItem?.let { item ->
        EditExpenseTitleDialog(
            item = item,
            onDismiss = { editingTitleItem = null },
            onSave = { newTitle ->
                viewModel.updateExpenseTitle(item.expense.id, newTitle)
                editingTitleItem = null
            },
        )
    }
}

@Composable
fun ExpenseDetailDialog(
    item: ExpenseWithCategory,
    onDismiss: () -> Unit,
    onEditTitle: (() -> Unit)? = null,
    onRetryOrConfirm: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val e = item.expense

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.skyHighlight,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = e.reason,
                        style = type.editorialTitle,
                        color = colors.inkPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (onEditTitle != null) {
                        IconButton(
                            onClick = onEditTitle,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit title",
                                tint = colors.cobaltPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                BlupieStatusBadge(state = e.state)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = e.amountPaise.toRupeesFormatted(alwaysShowPaise = true),
                    style = type.rupeeLarge,
                    color = colors.inkPrimary,
                )
                Text("Category: ${item.category.name}", style = type.bodyMedium, color = colors.inkSecondary)
                if (!e.spentOn.isNullOrBlank()) {
                    Text("Spent on: ${e.spentOn}", style = type.bodyMedium, color = colors.inkSecondary)
                }
                if (!e.recipientName.isNullOrBlank() || !e.recipientVpa.isNullOrBlank()) {
                    Text(
                        text = "Payee: ${e.recipientName ?: ""} ${e.recipientVpa?.let { "($it)" } ?: ""}".trim(),
                        style = type.bodyMedium,
                        color = colors.inkSecondary,
                    )
                }
                if (!e.savingAlternative.isNullOrBlank()) {
                    Surface(
                        color = colors.cobaltSoft.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            text = "Could have saved by: \"${e.savingAlternative}\"",
                            style = type.bodyMedium,
                            color = colors.inkPrimary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                val sourceLabel = when (e.verificationSource) {
                    VerificationSource.NOTIFICATION_AUTO_CAPTURED -> "Auto-tracked from UPI notification"
                    VerificationSource.CALLBACK_PREFILLED_USER_CONFIRMED -> "UPI callback + confirmed"
                    VerificationSource.MANUAL_NO_HANDOFF -> "Manual log"
                    VerificationSource.USER_CONFIRMED -> "User confirmed"
                }
                Text(
                    text = "Source: $sourceLabel",
                    style = type.caption,
                    color = colors.inkMuted,
                )
                if (!e.upiTxnRef.isNullOrBlank()) {
                    Text("Ref: ${e.upiTxnRef}", style = type.caption, color = colors.inkMuted)
                }
                Text(
                    text = "Created: ${formatTimestampShort(e.createdAt)}",
                    style = type.caption,
                    color = colors.inkMuted,
                )
            }
        },
        dismissButton = if (onDelete != null) {
            {
                TextButton(onClick = onDelete) {
                    Text("Delete", style = type.buttonLabel, color = colors.failureContent)
                }
            }
        } else {
            null
        },
        confirmButton = {
            if (onRetryOrConfirm != null && (e.state == ExpenseState.CONFIRMED_FAILED || e.state == ExpenseState.PENDING_BANK || e.state == ExpenseState.HANDOFF_LAUNCHED)) {
                TextButton(onClick = onRetryOrConfirm) {
                    Text("Resolve / Retry", style = type.buttonLabel, color = colors.cobaltPrimary)
                }
            }
            TextButton(onClick = onDismiss) {
                Text("Close", style = type.buttonLabel, color = colors.inkPrimary)
            }
        },
    )
}

@Composable
fun EditExpenseTitleDialog(
    item: ExpenseWithCategory,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    var titleText by remember(item.expense.id) { mutableStateOf(item.expense.reason) }
    val canSave = titleText.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.skyHighlight,
        title = {
            Text(
                text = "Edit title",
                style = type.editorialTitle,
                color = colors.inkPrimary,
            )
        },
        text = {
            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it },
                placeholder = {
                    Text(
                        text = "What was this spend for?",
                        style = type.bodyMedium,
                        color = colors.inkMuted,
                    )
                },
                textStyle = type.bodyLarge.copy(color = colors.inkPrimary),
                maxLines = 2,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.cobaltPrimary,
                    unfocusedBorderColor = colors.inkMuted.copy(alpha = 0.45f),
                    focusedTextColor = colors.inkPrimary,
                    unfocusedTextColor = colors.inkPrimary,
                    cursorColor = colors.cobaltPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = type.buttonLabel, color = colors.inkSecondary)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(titleText.trim()) },
                enabled = canSave,
            ) {
                Text(
                    text = "Save",
                    style = type.buttonLabel,
                    color = if (canSave) colors.cobaltPrimary else colors.inkMuted,
                )
            }
        },
    )
}
