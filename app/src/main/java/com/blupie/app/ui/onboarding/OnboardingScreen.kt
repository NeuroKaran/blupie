package com.blupie.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieLogo
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.BlupieWordmark
import com.blupie.app.ui.designsystem.blupieEntrance

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onGetStarted: () -> Unit,
    onQuickLogSpend: () -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    BlupieAtmosphericBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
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

                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = "Offline Ledger",
                        style = type.chipLabel,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            BlupieLogo(
                size = 172.dp,
                modifier = Modifier
                    .padding(vertical = spacing.md)
                    .blupieEntrance(index = 1),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.xs)
                    .blupieEntrance(index = 2),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Pause before you pay.",
                    style = type.editorialHero,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = "Check if you need it, then track spends offline.",
                    style = type.bodyLarge,
                    color = Color.White.copy(alpha = 0.84f),
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(spacing.md))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    listOf("Mindful Pause", "Auto-Track", "100% Offline").forEach { tag ->
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = tag,
                                style = type.chipLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.xl))

                BlupiePrimaryButton(
                    text = "Get Started",
                    onClick = onGetStarted,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                BlupieSecondaryGlassButton(
                    text = "Pay Now",
                    leadingIcon = Icons.Rounded.CurrencyRupee,
                    onClick = onQuickLogSpend,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
