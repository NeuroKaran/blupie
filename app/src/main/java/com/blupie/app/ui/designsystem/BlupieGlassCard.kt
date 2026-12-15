package com.blupie.app.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class GlassIntensity {
    Subtle,
    Card,
    Prominent,
}

/**
 * Frosted ice-white glass surface primitive with top-left specular edge highlight.
 * Uses translucent gradients + specular borders rather than per-item live blur
 * to guarantee 60/120fps scrolling inside LazyColumn lists.
 */
@Composable
fun BlupieGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    intensity: GlassIntensity = GlassIntensity.Card,
    elevation: Dp = 12.dp,
    borderWidth: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = BlupieTheme.colors

    val fillBrush = when (intensity) {
        GlassIntensity.Subtle -> Brush.linearGradient(
            colors = listOf(colors.glassFillSubtleTop, colors.glassFillSubtleBottom),
            start = Offset.Zero,
            end = Offset(600f, 800f),
        )
        GlassIntensity.Card -> Brush.linearGradient(
            colors = listOf(colors.glassFillTop, colors.glassFillBottom),
            start = Offset.Zero,
            end = Offset(600f, 800f),
        )
        GlassIntensity.Prominent -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.80f),
                Color(0xFFEAF2FC).copy(alpha = 0.58f),
            ),
            start = Offset.Zero,
            end = Offset(600f, 800f),
        )
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            colors.glassBorderTopLeft,
            Color.White.copy(alpha = 0.48f),
            colors.glassBorderBottomRight,
        ),
        start = Offset.Zero,
        end = Offset(600f, 800f),
    )

    val clickModifier = if (onClick != null) {
        Modifier
            .blupieTactilePress()
            .clickable(onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = colors.glassShadow,
                spotColor = colors.glassShadow,
            )
            .clip(shape)
            .background(brush = fillBrush, shape = shape)
            .border(width = borderWidth, brush = borderBrush, shape = shape)
            .then(clickModifier)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Deep midnight-cerulean translucent container for grouped lists, summaries, and form panels.
 * Keeps Blupie's exact skyCeruleanDeep/Mid palette while creating clean visual hierarchy and
 * generous internal breathing room.
 */
@Composable
fun BlupieGroupedCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = BlupieTheme.colors

    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            colors.skyCeruleanDeep.copy(alpha = 0.44f),
            colors.skyCeruleanDeep.copy(alpha = 0.56f),
        ),
    )
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.22f),
            Color.White.copy(alpha = 0.08f),
        ),
        start = Offset.Zero,
        end = Offset(400f, 600f),
    )

    val clickModifier = if (onClick != null) {
        Modifier
            .blupieTactilePress()
            .clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(brush = fillBrush, shape = shape)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(clickModifier)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun BlupieGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = RoundedCornerShape(14.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    BlupieGlassCard(
        modifier = modifier.size(size),
        shape = shape,
        intensity = GlassIntensity.Card,
        elevation = 8.dp,
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier.align(Alignment.Center),
            content = content,
        )
    }
}

@Composable
fun BlupieGlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    BlupieGlassIconButton(
        onClick = onClick,
        modifier = modifier,
        size = size,
        shape = CircleShape,
        content = content,
    )
}
