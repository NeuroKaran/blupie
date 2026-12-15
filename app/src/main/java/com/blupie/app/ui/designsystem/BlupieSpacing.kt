package com.blupie.app.ui.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Disciplined 4dp-based spacing scale for consistent vertical rhythm and equal screen edges.
 * Mirrors the layout rhythm scale: 4, 8, 12, 16, 20, 24, 32, 48.
 */
@Immutable
data class BlupieSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 48.dp,
    val screenHorizontal: Dp = 24.dp,
    val screenTop: Dp = 16.dp,
    val bottomDockClearance: Dp = 116.dp,
    val cardPaddingHorizontal: Dp = 18.dp,
    val cardPaddingVertical: Dp = 16.dp,
    val rowPaddingVertical: Dp = 15.dp,
    val cardRadius: Dp = 24.dp,
    val controlRadius: Dp = 16.dp,
)

val LocalBlupieSpacing = staticCompositionLocalOf { BlupieSpacing() }

