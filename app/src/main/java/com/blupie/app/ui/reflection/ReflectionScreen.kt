package com.blupie.app.ui.reflection

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieMotion
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieSubpageHeader
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.SilverRupeeCoin
import com.blupie.app.ui.designsystem.blupieEntrance

@Composable
fun ReflectionScreen(
    onBack: () -> Unit,
    viewModel: ReflectionViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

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
                eyebrow = "Future Me reflection",
                title = "Notes from past self",
                onBack = onBack,
                modifier = Modifier.blupieEntrance(index = 0),
                trailingContent = if (state.queue.isNotEmpty() && state.currentCard != null) {
                    {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "${state.currentIndex + 1} / ${state.queue.size}",
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                } else {
                    null
                },
            )

            Spacer(modifier = Modifier.height(spacing.xxl))

            val card = state.currentCard
            if (card == null && !state.isLoading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.lg)
                        .blupieEntrance(index = 1),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SilverRupeeCoin(size = 132.dp)

                    Spacer(modifier = Modifier.height(spacing.xl))

                    Text(
                        text = if (state.completedCount > 0) "All caught up!" else "No reflections due yet",
                        style = type.editorialHero,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(spacing.xs))

                    Text(
                        text = if (state.completedCount > 0) {
                            "You reviewed ${state.completedCount} past spending note${if (state.completedCount == 1) "" else "s"}."
                        } else {
                            "When you add a \"Note to Future Me\" on a spend, it returns here after 7 or 30 days."
                        },
                        style = type.bodyLarge,
                        color = Color.White.copy(alpha = 0.80f),
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(spacing.xxl))

                    BlupiePrimaryButton(
                        text = "Back to Home",
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (card != null) {
                AnimatedContent(
                    targetState = card,
                    transitionSpec = {
                        (
                            slideInVertically(
                                animationSpec = tween(360, easing = BlupieMotion.EaseEnter),
                                initialOffsetY = { it / 8 },
                            ) + fadeIn(tween(300, easing = BlupieMotion.EaseEnter))
                        ) togetherWith (
                            slideOutVertically(
                                animationSpec = tween(220, easing = BlupieMotion.EaseUi),
                                targetOffsetY = { -it / 10 },
                            ) + fadeOut(tween(180))
                        )
                    },
                    label = "reflectionCardTransition",
                ) { activeCard ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BlupieGroupedCard(
                            contentPadding = PaddingValues(
                                horizontal = spacing.xl,
                                vertical = spacing.xl,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        text = "${activeCard.daysAgo} day${if (activeCard.daysAgo == 1L) "" else "s"} ago · ${activeCard.categoryName}",
                                        style = type.chipLabel,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                    )
                                }

                                Spacer(modifier = Modifier.height(spacing.lg))

                                Text(
                                    text = "\"${activeCard.expense.futureMeNote.orEmpty()}\"",
                                    style = type.editorialQuoteItalic,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )

                                Spacer(modifier = Modifier.height(spacing.lg))
                                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                                Spacer(modifier = Modifier.height(spacing.md))

                                Text(
                                    text = activeCard.expense.reason,
                                    style = type.cardTitle,
                                    color = Color.White.copy(alpha = 0.88f),
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = activeCard.expense.amountPaise.toRupeesFormatted(alwaysShowPaise = false),
                                    style = type.rupeeLarge,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.xl))

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            BlupiePrimaryButton(
                                text = "Worth It",
                                onClick = { viewModel.onSubmitVerdict(ReflectionVerdict.WORTH_IT) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            BlupieSecondaryGlassButton(
                                text = "Neutral",
                                leadingIcon = Icons.Rounded.AutoAwesome,
                                onClick = { viewModel.onSubmitVerdict(ReflectionVerdict.NEUTRAL) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            BlupieSecondaryGlassButton(
                                text = "Could Skip Next Time",
                                leadingIcon = Icons.Rounded.ThumbDown,
                                onClick = { viewModel.onSubmitVerdict(ReflectionVerdict.COULD_SKIP) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}
