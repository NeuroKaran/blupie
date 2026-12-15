package com.blupie.app.ui.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.ui.common.ExpenseRowCard
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieBottomDock
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieHeaderCircleAction
import com.blupie.app.ui.designsystem.BlupieMotion
import com.blupie.app.ui.designsystem.BlupieNavTab
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieEntrance
import com.blupie.app.ui.designsystem.rememberReducedMotionEnabled
import com.blupie.app.ui.home.EditExpenseTitleDialog
import com.blupie.app.ui.home.ExpenseDetailDialog
import com.blupie.app.ui.vault.LedgerFilter
import com.blupie.app.ui.vault.LedgerVaultViewModel
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InsightsScreen(
    onNavigateTab: (BlupieNavTab) -> Unit,
    onPayClick: () -> Unit,
    onOpenReconcile: (expenseId: String) -> Unit,
    onOpenAiChat: () -> Unit = {},
    showBottomDock: Boolean = true,
    viewModel: InsightsViewModel = hiltViewModel(),
    historyViewModel: LedgerVaultViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val historyState by historyViewModel.historyState.collectAsStateWithLifecycle()
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    var selectedDetail by remember { mutableStateOf<ExpenseWithCategory?>(null) }
    var editingTitleItem by remember { mutableStateOf<ExpenseWithCategory?>(null) }
    var filterExpanded by remember { mutableStateOf(false) }

    val selectedBar = state.selectedDayIndex?.let { state.weeklyBars.getOrNull(it) }
    LaunchedEffect(selectedBar?.date) {
        historyViewModel.onDateSelected(selectedBar?.date)
    }

    BlupieAtmosphericBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                    top = spacing.screenTop,
                    bottom = spacing.bottomDockClearance,
                ),
            ) {
                // 1. Edge-aligned header with crisp month switcher
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blupieEntrance(index = 0),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Insights",
                            style = type.brandMark,
                            color = Color.White,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BlupieHeaderCircleAction(
                                onClick = viewModel::onPreviousMonth,
                                darkContent = false,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Previous month",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Text(
                                text = state.monthLabel,
                                style = type.cardTitle,
                                color = Color.White,
                            )
                            BlupieHeaderCircleAction(
                                onClick = viewModel::onNextMonth,
                                darkContent = false,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Next month",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.lg))
                }

                // 1b. Ask Blupie AI Insights & Chat Launcher
                item {
                    BlupieGroupedCard(
                        modifier = Modifier.blupieEntrance(index = 1),
                        contentPadding = PaddingValues(
                            horizontal = spacing.cardPaddingHorizontal,
                            vertical = 15.dp,
                        ),
                        onClick = onOpenAiChat,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.cobaltPrimary.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "Ask Blupie AI",
                                        style = type.cardTitle.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                    )
                                    Surface(
                                        color = colors.cobaltPrimary.copy(alpha = 0.85f),
                                        contentColor = Color.White,
                                        shape = RoundedCornerShape(999.dp),
                                    ) {
                                        Text(
                                            text = "Offline CPU",
                                            style = type.badgeLabel,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "Chat about ${state.monthLabel.ifBlank { "your" }} spending, patterns & savings",
                                    style = type.caption,
                                    color = Color.White.copy(alpha = 0.74f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Open AI Chat",
                                tint = Color.White.copy(alpha = 0.78f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.xl))
                }

                // 2. Daily Spend Pace Section
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blupieEntrance(index = 1),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Daily spend pace",
                                style = type.sectionTitle,
                                color = Color.White,
                            )
                            if (selectedBar != null) {
                                Text(
                                    text = "${selectedBar.date.format(DateTimeFormatter.ofPattern("dd MMM"))} · ${selectedBar.totalPaise.toRupeesFormatted(false)}",
                                    style = type.caption.copy(fontWeight = FontWeight.Medium),
                                    color = Color.White.copy(alpha = 0.88f),
                                )
                            }
                        }

                        BlupieGroupedCard(
                            contentPadding = PaddingValues(
                                horizontal = spacing.cardPaddingHorizontal,
                                vertical = spacing.cardPaddingVertical,
                            ),
                        ) {
                            DailySpendBarChart(
                                bars = state.weeklyBars,
                                selectedIndex = state.selectedDayIndex,
                                selectedMonth = state.selectedMonth,
                                isCurrentMonth = state.isCurrentMonth,
                                onSelectBar = viewModel::onSelectDayBar,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.xl))
                }

                // 5. History Header, Search & Filter
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (selectedBar != null) {
                                    "History · ${selectedBar.date.format(DateTimeFormatter.ofPattern("dd MMM"))}"
                                } else {
                                    "History"
                                },
                                style = type.sectionTitle,
                                color = Color.White,
                            )
                            Surface(
                                color = if (filterExpanded || historyState.activeFilter != LedgerFilter.ALL) {
                                    colors.cobaltPrimary
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                contentColor = Color.White,
                                shape = RoundedCornerShape(999.dp),
                                onClick = { filterExpanded = !filterExpanded },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterList,
                                        contentDescription = "Filter",
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (historyState.activeFilter == LedgerFilter.ALL) {
                                            "Filter"
                                        } else {
                                            historyState.activeFilter.label
                                        },
                                        style = type.chipLabel,
                                    )
                                    Icon(
                                        imageVector = if (filterExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = filterExpanded,
                            enter = expandVertically(
                                animationSpec = tween(durationMillis = 240, easing = BlupieMotion.EaseEnter),
                                expandFrom = Alignment.Top,
                            ) + fadeIn(tween(durationMillis = 200, easing = BlupieMotion.EaseEnter)),
                            exit = shrinkVertically(
                                animationSpec = tween(durationMillis = 200, easing = BlupieMotion.EaseUi),
                                shrinkTowards = Alignment.Top,
                            ) + fadeOut(tween(durationMillis = 160, easing = BlupieMotion.EaseUi)),
                        ) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = spacing.sm, bottom = spacing.xxs),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LedgerFilter.entries.forEach { filter ->
                                    val selected = historyState.activeFilter == filter
                                    Surface(
                                        color = if (selected) colors.cobaltPrimary else Color.White.copy(alpha = 0.68f),
                                        contentColor = if (selected) Color.White else colors.inkPrimary,
                                        shape = RoundedCornerShape(999.dp),
                                        onClick = {
                                            historyViewModel.onFilterSelected(filter)
                                            filterExpanded = false
                                        },
                                    ) {
                                        Text(
                                            text = filter.label,
                                            style = type.chipLabel,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.sm))

                        OutlinedTextField(
                            value = historyState.searchQuery,
                            onValueChange = historyViewModel::onSearchQueryChanged,
                            placeholder = {
                                Text(
                                    text = "Search reason, note, or UPI ID",
                                    style = type.bodyMedium,
                                )
                            },
                            textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = colors.inkSecondary,
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(spacing.controlRadius),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.cobaltPrimary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.65f),
                                focusedContainerColor = Color.White.copy(alpha = 0.84f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.72f),
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.height(spacing.md))
                }

                // 6. Grouped History Ledger List
                item {
                    BlupieGroupedCard {
                        if (historyState.items.isEmpty()) {
                            Text(
                                text = if (selectedBar != null) {
                                    "No entries on ${selectedBar.date.format(DateTimeFormatter.ofPattern("dd MMM"))}."
                                } else {
                                    "No entries yet."
                                },
                                style = type.bodyMedium,
                                color = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.padding(
                                    horizontal = spacing.cardPaddingHorizontal,
                                    vertical = spacing.xl,
                                ),
                            )
                        } else {
                            historyState.items.forEachIndexed { idx, ledgerItem ->
                                ExpenseRowCard(
                                    item = ledgerItem,
                                    showDivider = idx < historyState.items.lastIndex,
                                    insetHorizontalPadding = true,
                                    onEditClick = { editingTitleItem = ledgerItem },
                                    onClick = {
                                        when (ledgerItem.expense.state) {
                                            ExpenseState.HANDOFF_LAUNCHED,
                                            ExpenseState.PENDING_BANK,
                                            -> onOpenReconcile(ledgerItem.expense.id)
                                            else -> selectedDetail = ledgerItem
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (showBottomDock) {
                BlupieBottomDock(
                    activeTab = BlupieNavTab.INSIGHTS,
                    onSelectTab = onNavigateTab,
                    onPayClick = onPayClick,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = spacing.md, vertical = 14.dp),
                )
            }
        }
    }

    selectedDetail?.let { detail ->
        ExpenseDetailDialog(
            item = detail,
            onDismiss = { selectedDetail = null },
            onEditTitle = {
                editingTitleItem = detail
                selectedDetail = null
            },
            onRetryOrConfirm = {
                selectedDetail = null
                onOpenReconcile(detail.expense.id)
            },
            onDelete = {
                historyViewModel.deleteExpense(detail.expense.id)
                selectedDetail = null
            },
        )
    }

    editingTitleItem?.let { item ->
        EditExpenseTitleDialog(
            item = item,
            onDismiss = { editingTitleItem = null },
            onSave = { newTitle ->
                historyViewModel.updateExpenseTitle(item.expense.id, newTitle)
                editingTitleItem = null
            },
        )
    }
}

@Composable
private fun DailySpendBarChart(
    bars: List<DayBarEntry>,
    selectedIndex: Int?,
    selectedMonth: java.time.YearMonth,
    isCurrentMonth: Boolean,
    onSelectBar: (Int) -> Unit,
) {
    val type = BlupieTheme.typography
    val reducedMotion = rememberReducedMotionEnabled()
    if (bars.isEmpty()) return

    val listState = rememberLazyListState()
    LaunchedEffect(selectedMonth, bars.isNotEmpty()) {
        if (bars.isNotEmpty()) {
            val targetIndex = if (isCurrentMonth) bars.lastIndex else 0
            listState.scrollToItem(targetIndex)
        }
    }

    val maxPaise = bars.maxOf { it.totalPaise.value }.coerceAtLeast(1L)

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(
            items = bars,
            key = { _, entry -> entry.date.toString() },
        ) { idx, entry ->
            val isSelected = idx == selectedIndex
            val targetFraction = if (entry.totalPaise.value == 0L) {
                0.07f
            } else {
                (entry.totalPaise.value.toFloat() / maxPaise.toFloat()).coerceIn(0.14f, 1f)
            }

            val animatedFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = tween(
                    durationMillis = if (reducedMotion) 0 else 480,
                    delayMillis = if (reducedMotion) 0 else (idx % 7) * 30,
                    easing = BlupieMotion.EaseEnter,
                ),
                label = "barHeight_${entry.date}",
            )

            val targetBarColor = when {
                entry.totalPaise.value == 0L -> Color.White.copy(alpha = 0.16f)
                isSelected -> Color.White
                else -> Color.White.copy(alpha = 0.54f)
            }
            val barColor by animateColorAsState(
                targetValue = targetBarColor,
                animationSpec = tween(durationMillis = 180, easing = BlupieMotion.EaseUi),
                label = "barColor_${entry.date}",
            )

            Column(
                modifier = Modifier.width(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectBar(idx) },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(106.dp),
                    ) {
                        val barH = size.height * animatedFraction
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(0f, size.height - barH),
                            size = Size(size.width, barH),
                            cornerRadius = CornerRadius(14f, 14f),
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = entry.shortDayLabel,
                        style = type.caption.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.68f),
                    )
                    Text(
                        text = entry.date.dayOfMonth.toString(),
                        style = type.caption.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.50f),
                    )
                }
            }
        }
    }
}
