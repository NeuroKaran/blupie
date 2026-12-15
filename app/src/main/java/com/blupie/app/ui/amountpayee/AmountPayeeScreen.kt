package com.blupie.app.ui.amountpayee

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieSubpageHeader
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.RollingRupeeText
import com.blupie.app.ui.designsystem.blupieEntrance
import com.blupie.app.ui.designsystem.blupieTactilePress

@Composable
fun AmountPayeeScreen(
    onBack: () -> Unit,
    onOpenHandoff: (expenseId: String) -> Unit,
    onManualSpendLogged: (expenseId: String) -> Unit,
    onCompletedToHome: () -> Unit,
    viewModel: AmountPayeeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recentPayees by viewModel.recentPayees.collectAsStateWithLifecycle()
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AmountPayeeEffect.OpenQrScanner -> Unit
                is AmountPayeeEffect.OpenHandoff -> onOpenHandoff(effect.expenseId)
                is AmountPayeeEffect.ManualSpendLogged -> onManualSpendLogged(effect.expenseId)
                AmountPayeeEffect.CompletedToHome -> onCompletedToHome()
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
                eyebrow = if (state.isManualLog) "Manual spend entry" else "Amount & payee",
                title = state.expense?.reason ?: "Loading intent…",
                onBack = onBack,
                modifier = Modifier.blupieEntrance(index = 0),
            )

            Spacer(modifier = Modifier.height(spacing.xl))

            // 1. Hero Amount & Quick Add Pills
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 1),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val displayAmount = if (state.amountInput.isEmpty()) "₹0" else "₹${state.amountInput}"
                RollingRupeeText(
                    text = displayAmount,
                    style = type.rupeeHero,
                    color = Color.White,
                    slotSpin = false,
                )

                Spacer(modifier = Modifier.height(spacing.md))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100L, 500L, 1000L).forEach { add ->
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp),
                            onClick = { viewModel.onAddQuickAmount(add) },
                        ) {
                            Text(
                                text = "+₹$add",
                                style = type.chipLabel.copy(fontWeight = FontWeight.Medium),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.lg))

                NumericKeypad(
                    onDigit = viewModel::onKeypadDigit,
                    onBackspace = viewModel::onBackspace,
                )
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            // 2. Payee Details inside Grouped Card
            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 2),
                contentPadding = PaddingValues(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.cardPaddingVertical,
                ),
            ) {
                Text(
                    text = "Payee (optional)",
                    style = type.sectionTitle,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(spacing.sm))

                if (recentPayees.isNotEmpty()) {
                    Text(
                        text = "Recent payees",
                        style = type.caption,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentPayees, key = { it.vpa }) { payee ->
                            val selected = state.recipientVpa.equals(payee.vpa, ignoreCase = true)
                            Surface(
                                color = if (selected) colors.cobaltPrimary else Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White,
                                shape = RoundedCornerShape(999.dp),
                                onClick = { viewModel.onSelectRecentPayee(payee) },
                            ) {
                                Text(
                                    text = payee.displayName?.takeIf { it.isNotBlank() } ?: payee.vpa,
                                    style = type.chipLabel,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.md))
                }

                OutlinedTextField(
                    value = state.recipientVpa,
                    onValueChange = viewModel::onVpaChanged,
                    label = {
                        Text(
                            text = if (state.isManualLog) "Payee UPI ID (optional)" else "Payee UPI ID (e.g. chai@okaxis)",
                            style = type.caption,
                        )
                    },
                    textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                    singleLine = true,
                    isError = !state.isVpaValidOrEmpty,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(spacing.controlRadius),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.cobaltPrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                        focusedContainerColor = Color.White.copy(alpha = 0.84f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.72f),
                    ),
                )

                Spacer(modifier = Modifier.height(spacing.sm))

                OutlinedTextField(
                    value = state.recipientName,
                    onValueChange = viewModel::onNameChanged,
                    label = { Text("Payee name (optional)", style = type.caption) },
                    textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(spacing.controlRadius),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.cobaltPrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                        focusedContainerColor = Color.White.copy(alpha = 0.84f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.72f),
                    ),
                )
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

            val proceedButtonText = when {
                state.isManualLog -> "Save Spend"
                state.parsedPaise.value <= 0L && state.recipientVpa.isNotBlank() -> "Pay · Enter Amount in UPI App"
                else -> "Proceed to UPI"
            }

            BlupiePrimaryButton(
                text = proceedButtonText,
                enabled = !state.isBusy,
                onClick = if (state.isManualLog) viewModel::onSaveManualSpend else viewModel::onProceedToUpi,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(spacing.sm))

            BlupieSecondaryGlassButton(
                text = "Pause & Skip this spend",
                leadingIcon = Icons.Rounded.Pause,
                onClick = viewModel::onPauseAndSkip,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}

@Composable
private fun NumericKeypad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
) {
    val type = BlupieTheme.typography
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "BACK"),
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { key ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .blupieTactilePress()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                if (key == "BACK") onBackspace() else onDigit(key.first())
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key == "BACK") {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Text(
                                text = key,
                                style = type.sectionTitle.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}
