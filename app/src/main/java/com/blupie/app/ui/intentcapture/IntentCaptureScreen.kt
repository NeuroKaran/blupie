package com.blupie.app.ui.intentcapture

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.ui.common.categoryIconForKey
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSubpageHeader
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieEntrance
import com.blupie.app.ui.designsystem.blupieTactilePress

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntentCaptureScreen(
    onBack: () -> Unit,
    onDraftCreated: (expenseId: String, isManualLog: Boolean, scanAfter: Boolean) -> Unit,
    viewModel: IntentCaptureViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is IntentCaptureEffect.DraftCreated -> {
                    onDraftCreated(effect.expenseId, effect.isManualLog, effect.scanAfter)
                }
            }
        }
    }

    val quickPrompts = listOf(
        "Chai & snacks",
        "Groceries",
        "Cab / Metro",
        "Dinner with friends",
        "Monthly bill",
    )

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
                eyebrow = "Manual spend",
                title = "What did you spend on?",
                onBack = onBack,
                modifier = Modifier.blupieEntrance(index = 0),
            )

            Spacer(modifier = Modifier.height(spacing.xl))

            // 1. Intent reason & quick prompts
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 1),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = "Spend intent",
                    style = type.sectionTitle,
                    color = Color.White,
                )

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = viewModel::onReasonChanged,
                    placeholder = { Text("e.g., Filter coffee before work", style = type.bodyMedium) },
                    textStyle = type.bodyLarge.copy(color = colors.inkPrimary),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(spacing.controlRadius),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.cobaltPrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.65f),
                        focusedContainerColor = Color.White.copy(alpha = 0.86f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.74f),
                    ),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickPrompts.forEach { prompt ->
                        val selected = state.reason.equals(prompt, ignoreCase = true)
                        Surface(
                            color = if (selected) colors.cobaltPrimary else Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp),
                            onClick = { viewModel.onReasonChanged(prompt) },
                        ) {
                            Text(
                                text = prompt,
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            // 2. Category Selection
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 2),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = "Category",
                    style = type.sectionTitle,
                    color = Color.White,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { cat ->
                        val selected = cat.id == state.selectedCategoryId
                        Row(
                            modifier = Modifier
                                .blupieTactilePress()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) colors.cobaltPrimary else Color.White.copy(alpha = 0.15f),
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { viewModel.onCategorySelected(cat.id) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                imageVector = categoryIconForKey(cat.iconKey),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = cat.name,
                                style = type.chipLabel.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = Color.White,
                            )
                        }
                    }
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
                text = "Next · Amount",
                enabled = state.canProceed,
                onClick = viewModel::onSubmit,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}
