package com.blupie.app.ui.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.blupie.app.R
import com.blupie.app.core.model.ExpenseState
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Renders the circular Blupie medallion logo from the app drawable resource.
 */
@Composable
fun BlupieLogo(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(id = R.drawable.blupie_logo),
        contentDescription = "Blupie logo",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .graphicsLayer {
                scaleX = 1.05f
                scaleY = 1.05f
            },
    )
}

/**
 * Renders the "Blupie" brand wordmark with a miniature [SilverRupeeCoin] replacing the dot (tittle)
 * above the letter `i`.
 */
@Composable
fun BlupieWordmark(
    modifier: Modifier = Modifier,
    style: TextStyle = BlupieTheme.typography.brandMark,
    color: Color = BlupieTheme.colors.inkPrimary,
) {
    val density = LocalDensity.current
    var coinCenter by remember { mutableStateOf<Offset?>(null) }
    val fontSizePx = with(density) { style.fontSize.toPx() }
    val coinSize = with(density) { (fontSizePx * 0.42f).toDp() }
    val coinSizePx = with(density) { coinSize.toPx() }

    Box(
        modifier = modifier.clearAndSetSemantics { contentDescription = "Blupie" },
    ) {
        Text(
            text = "Blup\u0131e",
            style = style,
            color = color,
            onTextLayout = { layoutResult ->
                if (layoutResult.layoutInput.text.length > 4) {
                    val iBox = layoutResult.getBoundingBox(4)
                    val baseline = layoutResult.firstBaseline
                    coinCenter = Offset(
                        x = (iBox.left + iBox.right) / 2f,
                        y = baseline - fontSizePx * 0.78f,
                    )
                }
            },
        )
        coinCenter?.let { center ->
            SilverRupeeCoin(
                size = coinSize,
                animateFloatTilt = false,
                modifier = Modifier.offset {
                    IntOffset(
                        x = (center.x - coinSizePx / 2f).roundToInt(),
                        y = (center.y - coinSizePx / 2f).roundToInt(),
                    )
                },
            )
        }
    }
}

@Composable
fun BlupiePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
) {
    val colors = BlupieTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(52.dp)
            .blupieTactilePress(enabled = enabled),
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.cobaltPrimary,
            contentColor = colors.inkOnPrimary,
            disabledContainerColor = colors.cobaltPrimary.copy(alpha = 0.45f),
            disabledContentColor = colors.inkOnPrimary.copy(alpha = 0.7f),
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 4.dp,
            pressedElevation = 1.dp,
        ),
        contentPadding = contentPadding,
    ) {
        Text(
            text = text,
            style = BlupieTheme.typography.buttonLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun BlupieSecondaryGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    BlupieGlassCard(
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(999.dp),
        intensity = GlassIntensity.Subtle,
        elevation = 2.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = BlupieTheme.typography.buttonLabel,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Compact circular header icon control flush-aligned with screen edges.
 * Uses subtle translucent tint over Blupie's top sky gradient while preserving 44dp touch size.
 */
@Composable
fun BlupieHeaderCircleAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    darkContent: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = BlupieTheme.colors
    val bgColor = if (darkContent) {
        colors.inkPrimary.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }
    val borderColor = if (darkContent) {
        colors.inkPrimary.copy(alpha = 0.12f)
    } else {
        Color.White.copy(alpha = 0.22f)
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .blupieTactilePress()
            .clip(CircleShape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * Consistent edge-aligned sub-page header with circular back control, optional eyebrow,
 * and editorial italic serif title.
 */
@Composable
fun BlupieSubpageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val type = BlupieTheme.typography

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BlupieHeaderCircleAction(onClick = onBack, darkContent = false) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow,
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = title,
                style = type.editorialTitle,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (trailingContent != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = trailingContent,
            )
        }
    }
}

@Composable
fun BlupieStatusBadge(
    state: ExpenseState,
    modifier: Modifier = Modifier,
) {
    val colors = BlupieTheme.colors
    val (label, bg, fg, icon) = when (state) {
        ExpenseState.CONFIRMED_SUCCESS -> Quadruple(
            "Confirmed",
            colors.successContainer,
            colors.successContent,
            Icons.Rounded.Check,
        )
        ExpenseState.PENDING_BANK, ExpenseState.HANDOFF_LAUNCHED -> Quadruple(
            "Pending Bank",
            colors.pendingContainer,
            colors.pendingContent,
            Icons.Rounded.Schedule,
        )
        ExpenseState.PAUSED_SKIPPED -> Quadruple(
            "Paused",
            colors.pausedContainer,
            colors.pausedContent,
            Icons.Rounded.Pause,
        )
        ExpenseState.CONFIRMED_FAILED -> Quadruple(
            "Cancelled",
            colors.failureContainer,
            colors.failureContent,
            Icons.Rounded.Close,
        )
        ExpenseState.DRAFT -> Quadruple(
            "Draft",
            colors.glassFillTop,
            colors.inkSecondary,
            Icons.Rounded.Schedule,
        )
    }

    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = label,
                style = BlupieTheme.typography.badgeLabel,
                maxLines = 1,
            )
        }
    }
}

enum class BlupieNavTab(
    val contentDescription: String,
    val icon: ImageVector,
) {
    HOME("Home", Icons.Rounded.Home),
    INSIGHTS("Insights", Icons.Rounded.BarChart),
}

/**
 * Floating midnight-cerulean navigation dock matching Blupie's grouped cards,
 * with a stretchy sliding pill indicator and Pay action centered among the tabs.
 */
@Composable
fun BlupieBottomDock(
    activeTab: BlupieNavTab,
    onSelectTab: (BlupieNavTab) -> Unit,
    modifier: Modifier = Modifier,
    onPayClick: (() -> Unit)? = null,
) {
    val colors = BlupieTheme.colors
    val activeIndex = when (activeTab) {
        BlupieNavTab.HOME -> 0
        BlupieNavTab.INSIGHTS -> if (onPayClick != null) 2 else 1
    }
    val itemCount = if (onPayClick != null) 3 else 2
    val dockShape = RoundedCornerShape(999.dp)
    val dockFillBrush = Brush.verticalGradient(
        colors = listOf(
            lerp(colors.skyCeruleanDeep, colors.skyCeruleanMid, 0.35f).copy(alpha = 0.86f),
            colors.skyCeruleanDeep.copy(alpha = 0.94f),
        ),
    )
    val dockBorderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.22f),
            Color.White.copy(alpha = 0.08f),
        ),
        start = Offset.Zero,
        end = Offset(400f, 600f),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .shadow(
                elevation = 16.dp,
                shape = dockShape,
                ambientColor = colors.glassShadow,
                spotColor = colors.glassShadow,
            )
            .clip(dockShape)
            .background(brush = dockFillBrush, shape = dockShape)
            .border(width = 1.dp, brush = dockBorderBrush, shape = dockShape)
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val slotWidth = maxWidth / itemCount
            val targetX = slotWidth * activeIndex
            val pillX by animateDpAsState(
                targetValue = targetX,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "dockPillX",
            )
            val stretchFactor = if (slotWidth.value > 0f) {
                (abs(pillX.value - targetX.value) / slotWidth.value).coerceIn(0f, 1f)
            } else {
                0f
            }

            // Sliding pill that stretches as it springs to the tapped tab
            Box(
                modifier = Modifier
                    .offset(x = pillX)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        scaleX = 1f + stretchFactor * 0.36f
                        scaleY = 1f - stretchFactor * 0.08f
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF2871F5), colors.cobaltPrimary),
                        ),
                    ),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockTabIconButton(
                    icon = BlupieNavTab.HOME.icon,
                    contentDescription = BlupieNavTab.HOME.contentDescription,
                    selected = activeTab == BlupieNavTab.HOME,
                    onClick = { onSelectTab(BlupieNavTab.HOME) },
                    modifier = Modifier.weight(1f),
                )

                if (onPayClick != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .height(44.dp)
                                .blupieTactilePress()
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable(onClick = onPayClick)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CurrencyRupee,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Pay",
                                style = BlupieTheme.typography.buttonLabel,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }

                DockTabIconButton(
                    icon = BlupieNavTab.INSIGHTS.icon,
                    contentDescription = BlupieNavTab.INSIGHTS.contentDescription,
                    selected = activeTab == BlupieNavTab.INSIGHTS,
                    onClick = { onSelectTab(BlupieNavTab.INSIGHTS) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DockTabIconButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tintColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
        animationSpec = tween(durationMillis = 220, easing = BlupieMotion.EaseUi),
        label = "dockTabTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.06f else 1.0f,
        animationSpec = tween(durationMillis = 200, easing = BlupieMotion.EaseUi),
        label = "dockTabScale",
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tintColor,
            modifier = Modifier
                .size(26.dp)
                .scale(iconScale),
        )
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
