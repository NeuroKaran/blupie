package com.blupie.app.ui.reconcile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.platform.workers.BlupieNotifications
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieSubpageHeader
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieEntrance

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReconcileScreen(
    onBackToHome: () -> Unit,
    onRetryHandoff: (expenseId: String) -> Unit,
    viewModel: ReconcileViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    LaunchedEffect(Unit) {
        BlupieNotifications.cancelPayAssistNotification(context)
        viewModel.effects.collect { effect ->
            when (effect) {
                ReconcileEffect.DoneToHome -> onBackToHome()
                is ReconcileEffect.RetryHandoff -> onRetryHandoff(effect.expenseId)
            }
        }
    }

    BlupieAtmosphericBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenTop),
        ) {
            BlupieSubpageHeader(
                eyebrow = if (state.showPostConfirmQuestions) "Payment saved" else "Payment confirmation",
                title = if (state.showPostConfirmQuestions) "Quick check-in" else "How did it go?",
                onBack = onBackToHome,
                modifier = Modifier.blupieEntrance(index = 0),
            )

            Spacer(modifier = Modifier.height(spacing.xl))

            if (state.showPostConfirmQuestions) {
                state.expense?.let { expense ->
                    BlupieGroupedCard(
                        modifier = Modifier.blupieEntrance(index = 1),
                        contentPadding = PaddingValues(
                            horizontal = spacing.cardPaddingHorizontal,
                            vertical = spacing.cardPaddingVertical,
                        ),
                    ) {
                        Text(
                            text = expense.amountPaise.toRupeesFormatted(),
                            style = type.rupeeLarge,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(spacing.md))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(spacing.md))

                        // Question 1: Why did you spend on this?
                        Text(
                            text = "Why did you spend on this?",
                            style = type.sectionTitle.copy(fontSize = 18.sp),
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Be specific about what triggered it.",
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))

                        OutlinedTextField(
                            value = state.whyInput,
                            onValueChange = viewModel::onWhyChanged,
                            placeholder = {
                                Text(
                                    "e.g., Bought 2 bananas because I'm hungry",
                                    style = type.bodyMedium,
                                )
                            },
                            textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(spacing.controlRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.cobaltPrimary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                                focusedContainerColor = Color.White.copy(alpha = 0.88f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.76f),
                            ),
                        )

                        Spacer(modifier = Modifier.height(spacing.lg))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(spacing.lg))

                        // Question 2: On whom did you spend it?
                        Text(
                            text = "On whom did you spend it?",
                            style = type.sectionTitle.copy(fontSize = 18.sp),
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.spentOnPresets.forEach { person ->
                                val selected = state.spentOnInput.equals(person, ignoreCase = true)
                                Surface(
                                    color = if (selected) colors.cobaltPrimary else Color.White.copy(alpha = 0.16f),
                                    contentColor = Color.White,
                                    shape = RoundedCornerShape(999.dp),
                                    onClick = { viewModel.onSpentOnSelected(person) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            start = 14.dp,
                                            end = if (state.spentOnPresets.size > 1) 8.dp else 14.dp,
                                            top = 7.dp,
                                            bottom = 7.dp,
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(text = person, style = type.chipLabel)
                                        if (state.spentOnPresets.size > 1) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove $person",
                                                tint = Color.White.copy(alpha = 0.65f),
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clickable { viewModel.onRemoveSpentOnPreset(person) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.sm))

                        OutlinedTextField(
                            value = state.customSpentOnInput,
                            onValueChange = viewModel::onCustomSpentOnChanged,
                            placeholder = {
                                Text(
                                    "Type a name (e.g., Rahul) to add chip",
                                    style = type.bodyMedium,
                                )
                            },
                            textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { viewModel.onSubmitCustomSpentOn() },
                            ),
                            trailingIcon = if (state.customSpentOnInput.isNotBlank()) {
                                {
                                    IconButton(onClick = viewModel::onSubmitCustomSpentOn) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add chip",
                                            tint = colors.cobaltPrimary,
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(spacing.controlRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.cobaltPrimary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                                focusedContainerColor = Color.White.copy(alpha = 0.88f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.76f),
                            ),
                        )

                        Spacer(modifier = Modifier.height(spacing.lg))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(spacing.lg))

                        // Question 3: What else could you have done to save money?
                        Text(
                            text = "What else could you have done to save money?",
                            style = type.sectionTitle.copy(fontSize = 18.sp),
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Don't speed-run this — think of a real smarter move.",
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.76f),
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))

                        OutlinedTextField(
                            value = state.savingAlternativeInput,
                            onValueChange = viewModel::onSavingAlternativeChanged,
                            placeholder = {
                                Text(
                                    "e.g., Had lunch on time / carried fruit from home",
                                    style = type.bodyMedium,
                                )
                            },
                            textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(spacing.controlRadius),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.cobaltPrimary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                                focusedContainerColor = Color.White.copy(alpha = 0.88f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.76f),
                            ),
                        )
                    }
                }

                if (state.errorMessage != null) {
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Text(
                        text = state.errorMessage.orEmpty(),
                        style = type.bodyMedium,
                        color = colors.failureContent,
                    )
                }

                Spacer(modifier = Modifier.height(spacing.xl))

                BlupiePrimaryButton(
                    text = "Save & Finish",
                    enabled = state.canSaveSpendContext,
                    onClick = viewModel::onSaveSpendContext,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .blupieEntrance(index = 2),
                )
                if (!state.canSaveSpendContext && !state.isSubmitting) {
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(
                        text = "Fill both thoughts above to finish.",
                        style = type.caption,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.md))

                return@Column
            }

            if (state.prefilledStatus != null && state.prefilledStatus != "NO_CALLBACK") {
                val (bg, fg, label) = when (state.prefilledStatus) {
                    "SUCCESS" -> Triple(colors.successContainer, colors.successContent, "Payment succeeded — enter or confirm amount")
                    "FAILURE" -> Triple(colors.failureContainer, colors.failureContent, "Payment failed — confirm or retry")
                    "SUBMITTED" -> Triple(colors.pendingContainer, colors.pendingContent, "Payment submitted / pending")
                    else -> Triple(colors.cobaltSoft, colors.inkPrimary, "Confirm payment status")
                }
                Surface(
                    color = bg,
                    contentColor = fg,
                    shape = RoundedCornerShape(spacing.controlRadius),
                    modifier = Modifier
                        .fillMaxWidth()
                        .blupieEntrance(index = 1),
                ) {
                    Text(
                        text = label,
                        style = type.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
                Spacer(modifier = Modifier.height(spacing.lg))
            }

            state.expense?.let { expense ->
                BlupieGroupedCard(
                    modifier = Modifier.blupieEntrance(index = 1),
                    contentPadding = PaddingValues(
                        horizontal = spacing.cardPaddingHorizontal,
                        vertical = spacing.cardPaddingVertical,
                    ),
                ) {
                    Text(
                        text = expense.reason,
                        style = type.sectionTitle,
                        color = Color.White,
                    )
                    if (!expense.recipientName.isNullOrBlank() || !expense.recipientVpa.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Payee: ${listOfNotNull(expense.recipientName, expense.recipientVpa).joinToString(" · ")}",
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.md))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(spacing.md))

                    OutlinedTextField(
                        value = state.editableAmountInput,
                        onValueChange = viewModel::onAmountChanged,
                        label = { Text("Amount paid (₹)", style = type.caption) },
                        prefix = { Text("₹ ", style = type.sectionTitle.copy(fontSize = 20.sp)) },
                        textStyle = type.sectionTitle.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(spacing.controlRadius),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.cobaltPrimary,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                            focusedContainerColor = Color.White.copy(alpha = 0.86f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.74f),
                        ),
                    )

                    Spacer(modifier = Modifier.height(spacing.sm))

                    OutlinedTextField(
                        value = state.txnRefInput,
                        onValueChange = viewModel::onTxnRefChanged,
                        label = { Text("UPI Ref / UTR (optional)", style = type.caption) },
                        textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(spacing.controlRadius),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.cobaltPrimary,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                            focusedContainerColor = Color.White.copy(alpha = 0.86f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.74f),
                        ),
                    )
                }
            }

            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = state.errorMessage.orEmpty(),
                    style = type.bodyMedium,
                    color = colors.failureContent,
                )
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            if (state.showRetryChoice) {
                BlupieGroupedCard(
                    contentPadding = PaddingValues(
                        horizontal = spacing.cardPaddingHorizontal,
                        vertical = spacing.cardPaddingVertical,
                    ),
                ) {
                    Text(
                        text = "Marked as Failed / Cancelled",
                        style = type.sectionTitle,
                        color = Color(0xFFFFB4AB),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Not counted in totals.",
                        style = type.bodyMedium,
                        color = Color.White.copy(alpha = 0.80f),
                    )
                }
                Spacer(modifier = Modifier.height(spacing.lg))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    BlupiePrimaryButton(
                        text = "Retry Payment",
                        onClick = viewModel::onRetryPayment,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    BlupieSecondaryGlassButton(
                        text = "Back to Home",
                        leadingIcon = Icons.Rounded.Refresh,
                        onClick = viewModel::onDone,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blupieEntrance(index = 2),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    BlupiePrimaryButton(
                        text = "Paid (Done)",
                        enabled = state.canConfirmSuccess,
                        onClick = viewModel::onConfirmSuccess,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.parsedAmount.value == 0L) {
                        Text(
                            text = "Enter an amount above ₹0.",
                            style = type.caption,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }

                    val currentState = state.expense?.state
                    if (currentState == ExpenseState.HANDOFF_LAUNCHED) {
                        BlupieSecondaryGlassButton(
                            text = "Pending (Bank)",
                            leadingIcon = Icons.Rounded.Schedule,
                            onClick = viewModel::onMarkPendingBank,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (currentState == ExpenseState.HANDOFF_LAUNCHED || currentState == ExpenseState.PENDING_BANK) {
                        BlupieSecondaryGlassButton(
                            text = "Failed / Cancelled",
                            leadingIcon = Icons.Rounded.Close,
                            onClick = viewModel::onMarkFailed,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (currentState == ExpenseState.HANDOFF_LAUNCHED || currentState == ExpenseState.DRAFT) {
                        BlupieSecondaryGlassButton(
                            text = "Didn't pay — Skip",
                            leadingIcon = Icons.Rounded.Pause,
                            onClick = viewModel::onPauseAndSkip,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}
