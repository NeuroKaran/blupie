package com.blupie.app.ui.pay

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.platform.upi.DiscoveredUpiApp
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieHeaderCircleAction
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieEntrance
import com.blupie.app.ui.designsystem.blupieTactilePress

@Composable
fun PayAppsScreen(
    onBack: () -> Unit,
    viewModel: PayAppsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PayAppsEffect.LaunchApp -> {
                    runCatching { context.startActivity(effect.intent) }
                        .onFailure { viewModel.onLaunchFailed(effect.expenseId, effect.appLabel) }
                }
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 0),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BlupieHeaderCircleAction(onClick = onBack, darkContent = false) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blupieEntrance(index = 1),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = "Choose an app",
                    style = type.editorialHero.copy(
                        fontSize = 36.sp,
                        lineHeight = 42.sp,
                        letterSpacing = (-0.7).sp,
                    ),
                    color = Color.White,
                )
                Text(
                    text = "Scan and pay, then return to confirm the amount.",
                    style = type.bodyLarge.copy(
                        fontSize = 17.sp,
                        lineHeight = 24.sp,
                    ),
                    color = Color.White.copy(alpha = 0.80f),
                )
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            BlupieGroupedCard(
                modifier = Modifier.blupieEntrance(index = 2),
            ) {
                when {
                    state.isLoading -> {
                        Text(
                            text = "Loading apps…",
                            style = type.bodyLarge,
                            color = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.padding(
                                horizontal = spacing.cardPaddingHorizontal,
                                vertical = spacing.cardPaddingVertical,
                            ),
                        )
                    }
                    state.apps.isEmpty() -> {
                        Text(
                            text = "No UPI apps found.",
                            style = type.bodyLarge,
                            color = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.padding(
                                horizontal = spacing.cardPaddingHorizontal,
                                vertical = spacing.cardPaddingVertical,
                            ),
                        )
                    }
                    else -> {
                        state.apps.forEachIndexed { idx, app ->
                            PayAppItemRow(
                                app = app,
                                enabled = !state.isLaunching,
                                showDivider = idx < state.apps.lastIndex,
                                onClick = { viewModel.onSelectApp(app) },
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

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}

@Composable
private fun PayAppItemRow(
    app: DiscoveredUpiApp,
    enabled: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    val bitmap = remember(app.packageName) {
        app.icon?.toBitmap(width = 96, height = 96)?.asImageBitmap()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .blupieTactilePress(enabled = enabled)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = spacing.cardPaddingHorizontal,
                    vertical = spacing.rowPaddingVertical,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalanceWallet,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = app.label,
                style = type.cardTitle.copy(fontSize = 16.5.sp),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${app.label}",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(22.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = spacing.cardPaddingHorizontal),
                color = Color.White.copy(alpha = 0.10f),
            )
        }
    }
}

