package com.blupie.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.ui.designsystem.BlupieStatusBadge
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieTactilePress
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun categoryIconForKey(iconKey: String): ImageVector = when (iconKey) {
    "utensils" -> Icons.Rounded.Restaurant
    "car" -> Icons.Rounded.DirectionsCar
    "shopping_bag" -> Icons.Rounded.ShoppingBag
    "receipt" -> Icons.AutoMirrored.Rounded.ReceiptLong
    "heart_pulse" -> Icons.Rounded.FavoriteBorder
    "sparkles" -> Icons.Rounded.AutoAwesome
    else -> Icons.Rounded.MoreHoriz
}

private val shortDateTimeFormatter = DateTimeFormatter
    .ofPattern("dd MMM · h:mm a")
    .withZone(ZoneId.systemDefault())

fun formatTimestampShort(epochMillis: Long): String =
    shortDateTimeFormatter.format(Instant.ofEpochMilli(epochMillis))

fun monthBoundsEpoch(yearMonth: YearMonth): Pair<Long, Long> {
    val zone = ZoneId.systemDefault()
    val start = yearMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
    return start to end
}

/**
 * Formats an expense amount for compact ledger rows per PRD Section 3.3 #5:
 * - Omits `.00` when paise are zero (`alwaysShowPaise = false`).
 * - Confirmed spends have a leading minus sign (`-₹250`).
 * - Paused & Skipped rows omit the leading minus sign (`₹2,999`).
 */
fun formatRowAmount(expense: ExpenseIntent): String {
    val formatted = expense.amountPaise.toRupeesFormatted(alwaysShowPaise = false)
    return when (expense.state) {
        ExpenseState.CONFIRMED_SUCCESS -> "-$formatted"
        else -> formatted
    }
}

@Composable
fun ExpenseRowCard(
    item: ExpenseWithCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
    insetHorizontalPadding: Boolean = true,
    onEditClick: (() -> Unit)? = null,
) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    val expense = item.expense

    Column(
        modifier = modifier
            .fillMaxWidth()
            .blupieTactilePress()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (insetHorizontalPadding) spacing.cardPaddingHorizontal else 0.dp,
                    vertical = spacing.rowPaddingVertical,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIconForKey(item.category.iconKey),
                    contentDescription = item.category.name,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = expense.reason,
                    style = type.cardTitle,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val payeePart = expense.spentOn?.takeIf { it.isNotBlank() }
                    ?: expense.recipientName
                    ?: expense.recipientVpa
                    ?: item.category.name
                val ts = expense.resolvedAt ?: expense.updatedAt
                Text(
                    text = "$payeePart · ${formatTimestampShort(ts)}",
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.70f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (expense.state != ExpenseState.CONFIRMED_SUCCESS) {
                    Spacer(modifier = Modifier.size(2.dp))
                    BlupieStatusBadge(state = expense.state)
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (expense.amountPaise == MoneyPaise.ZERO) "₹0" else formatRowAmount(expense),
                    style = type.rupeeRow,
                    color = when (expense.state) {
                        ExpenseState.PAUSED_SKIPPED -> Color(0xFFB7D1FF)
                        ExpenseState.CONFIRMED_FAILED -> Color(0xFFFFB4AB)
                        else -> Color.White
                    },
                )
            }

            if (onEditClick != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onEditClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit title",
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    horizontal = if (insetHorizontalPadding) spacing.cardPaddingHorizontal else 0.dp,
                ),
                color = Color.White.copy(alpha = 0.10f),
            )
        }
    }
}
