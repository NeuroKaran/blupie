package com.blupie.app.ui.pay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieHeaderCircleAction
import com.blupie.app.ui.designsystem.BlupieMotion
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.SilverCoinConfettiOverlay
import com.blupie.app.ui.designsystem.SilverRupeeCoin
import com.blupie.app.ui.designsystem.blupieEntrance

@Composable
fun PayScreen(
    onBack: () -> Unit,
    onProceedToApps: () -> Unit,
    onSkipToHome: () -> Unit,
) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    val haptics = LocalHapticFeedback.current
    var showSavedCelebration by rememberSaveable { mutableStateOf(false) }

    BlupieAtmosphericBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenTop),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blupieEntrance(index = 0),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BlupieHeaderCircleAction(
                        onClick = if (showSavedCelebration) onSkipToHome else onBack,
                        darkContent = false,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                AnimatedContent(
                    targetState = showSavedCelebration,
                    transitionSpec = {
                        (
                            fadeIn(tween(340, easing = BlupieMotion.EaseEnter)) +
                                scaleIn(initialScale = 0.94f, animationSpec = tween(340, easing = BlupieMotion.EaseEnter))
                            ) togetherWith fadeOut(tween(200, easing = BlupieMotion.EaseUi))
                    },
                    modifier = Modifier.weight(1f),
                    label = "payQuestionTransition",
                ) { saved ->
                    if (!saved) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Spacer(modifier = Modifier.height(spacing.lg))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .blupieEntrance(index = 1),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.md),
                            ) {
                                Text(
                                    text = "Do you really need to spend on this?",
                                    style = type.editorialHero.copy(
                                        fontSize = 42.sp,
                                        lineHeight = 48.sp,
                                        letterSpacing = (-0.8).sp,
                                    ),
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Pause for a moment.",
                                    style = type.bodyLarge.copy(
                                        fontSize = 18.sp,
                                        lineHeight = 26.sp,
                                    ),
                                    color = Color.White.copy(alpha = 0.80f),
                                    textAlign = TextAlign.Center,
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = spacing.md)
                                    .blupieEntrance(index = 2),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                BlupiePrimaryButton(
                                    text = "Yes, continue",
                                    onClick = onProceedToApps,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp),
                                )
                                BlupieSecondaryGlassButton(
                                    text = "No, skip",
                                    leadingIcon = Icons.Rounded.Close,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        showSavedCelebration = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp),
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(modifier = Modifier.height(spacing.lg))

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.md),
                            ) {
                                SilverRupeeCoin(size = 136.dp)

                                Spacer(modifier = Modifier.height(spacing.xs))

                                Text(
                                    text = "You saved your money!",
                                    style = type.editorialHero.copy(
                                        fontSize = 40.sp,
                                        lineHeight = 46.sp,
                                        letterSpacing = (-0.7).sp,
                                    ),
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Nice call.",
                                    style = type.bodyLarge.copy(
                                        fontSize = 18.sp,
                                        lineHeight = 26.sp,
                                    ),
                                    color = Color.White.copy(alpha = 0.82f),
                                    textAlign = TextAlign.Center,
                                )
                            }

                            BlupiePrimaryButton(
                                text = "Done",
                                onClick = onSkipToHome,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = spacing.md)
                                    .height(56.dp),
                            )
                        }
                    }
                }
            }

            if (showSavedCelebration) {
                SilverCoinConfettiOverlay()
            }
        }
    }
}
