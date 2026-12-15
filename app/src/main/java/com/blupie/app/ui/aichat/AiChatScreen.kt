package com.blupie.app.ui.aichat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.core.model.AiChatMessage
import com.blupie.app.core.model.AiChatSessionPreview
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.platform.ai.AiEngineStatus
import com.blupie.app.ui.common.formatTimestampShort
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieHeaderCircleAction
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.blupieTactilePress

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiChatScreen(
    onBack: () -> Unit,
    viewModel: AiChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    val listState = rememberLazyListState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onScreenResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importModelFromUri(uri)
        }
    }

    val totalScrollItems = state.messages.size + if (state.streamingText != null) 1 else 0
    LaunchedEffect(totalScrollItems) {
        if (totalScrollItems > 0) {
            listState.animateScrollToItem(totalScrollItems - 1)
        }
    }
    LaunchedEffect(state.streamingText?.length) {
        if (state.streamingText != null && totalScrollItems > 0) {
            listState.scrollToItem(totalScrollItems - 1)
        }
    }

    BlupieAtmosphericBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // 1. Header with live CPU runtime status + Saved Chats + Delete Chat
            AiChatHeader(
                status = state.engineStatus,
                hasMessages = state.messages.isNotEmpty(),
                hasSavedChats = state.sessionPreviews.isNotEmpty(),
                onBack = onBack,
                onOpenHistory = { viewModel.setHistorySheetVisible(true) },
                onNewChat = viewModel::startNewChat,
                onDeleteChat = viewModel::requestDeleteCurrentChat,
            )

            // 2. Anti-context-rot & RAM optimization strip
            ContextAndRuntimeStrip(
                activeTopic = state.activeSession?.activeTopic,
                hasRollingMemory = !state.activeSession?.rollingMemory.isNullOrBlank(),
                status = state.engineStatus,
                onResetContext = viewModel::requestResetCurrentContext,
                onUnloadNow = viewModel::unloadModelNow,
            )

            // 3. Error banner if recoverable failure occurs
            AnimatedVisibility(
                visible = state.errorMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                state.errorMessage?.let { err ->
                    Surface(
                        color = colors.failureContainer.copy(alpha = 0.96f),
                        contentColor = colors.failureContent,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.md, vertical = spacing.xs),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = err,
                                style = type.caption,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = viewModel::dismissError,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss error",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 4. Model setup / import card when .litertlm isn't connected yet
            if (state.engineStatus is AiEngineStatus.ModelMissing || state.importProgress != null) {
                ModelConnectBanner(
                    importProgress = state.importProgress,
                    onPickModel = { modelPickerLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                )
            }

            // 5. Chat transcript or welcoming starter state
            Box(modifier = Modifier.weight(1f)) {
                if (state.messages.isEmpty() && state.streamingText == null) {
                    AiEmptyWelcomeState(
                        modelConnected = state.modelInfo != null,
                        onPickSuggestion = viewModel::sendSuggestedPrompt,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = spacing.md,
                            vertical = spacing.md,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(
                            items = state.messages,
                            key = { it.id },
                        ) { msg ->
                            AiChatMessageBubble(
                                message = msg,
                                onCopy = { text ->
                                    copyToClipboard(context, text)
                                },
                            )
                        }

                        if (state.streamingText != null) {
                            item(key = "streaming_bubble") {
                                AiStreamingBubble(
                                    text = state.streamingText.orEmpty(),
                                    engineStatus = state.engineStatus,
                                )
                            }
                        }
                    }
                }
            }

            // 6. Sticky input composer
            AiChatInputBar(
                inputText = state.inputText,
                isGenerating = state.isGenerating,
                canSend = state.inputText.isNotBlank() &&
                    state.modelInfo != null &&
                    state.importProgress == null,
                modelConnected = state.modelInfo != null,
                onInputChanged = viewModel::onInputChanged,
                onSend = viewModel::sendCurrentMessage,
                onStop = viewModel::stopGenerating,
                onConnectModel = { modelPickerLauncher.launch(arrayOf("*/*")) },
            )
        }
    }

    // Saved Chats Bottom Sheet
    if (state.isHistorySheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.setHistorySheetVisible(false) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.skyCeruleanDeep,
            contentColor = Color.White,
        ) {
            AiSavedChatsSheetContent(
                previews = state.sessionPreviews,
                activeSessionId = state.activeSession?.id,
                onNewChat = viewModel::startNewChat,
                onSelectChat = viewModel::selectSession,
                onDeleteChat = { preview ->
                    viewModel.requestDeleteSession(preview.session.id, preview.session.title)
                },
                onDeleteAllChats = viewModel::requestDeleteAllChats,
            )
        }
    }

    // Confirmation Dialog for Delete Chat / Delete All / Context Reset
    state.pendingDelete?.let { pending ->
        val (title, body, confirmLabel) = when (pending) {
            is PendingDeleteAction.SingleChat -> Triple(
                "Delete chat?",
                "\"${pending.title}\" will be permanently deleted. Your Blupie expense ledger stays untouched.",
                "Delete",
            )
            PendingDeleteAction.AllChats -> Triple(
                "Delete all chats?",
                "All saved AI conversations will be permanently removed. Your expense ledger stays untouched.",
                "Delete all",
            )
            PendingDeleteAction.ResetCurrentContext -> Triple(
                "Reset topic memory?",
                "Clears the AI's rolling topic memory so your next question starts completely fresh without removing messages on screen.",
                "Reset",
            )
        }

        AlertDialog(
            onDismissRequest = viewModel::dismissPendingDelete,
            containerColor = colors.skyHighlight,
            title = {
                Text(
                    text = title,
                    style = type.editorialTitle,
                    color = colors.inkPrimary,
                )
            },
            text = {
                Text(
                    text = body,
                    style = type.bodyMedium,
                    color = colors.inkSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingDelete) {
                    Text("Cancel", style = type.buttonLabel, color = colors.inkSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmPendingDelete) {
                    Text(
                        text = confirmLabel,
                        style = type.buttonLabel,
                        color = colors.failureContent,
                    )
                }
            },
        )
    }
}

@Composable
private fun AiChatHeader(
    status: AiEngineStatus,
    hasMessages: Boolean,
    hasSavedChats: Boolean,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onNewChat: () -> Unit,
    onDeleteChat: () -> Unit,
) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    val (statusLabel, dotColor) = when (status) {
        AiEngineStatus.ModelMissing -> "Model needed · CPU offline" to Color(0xFFFDECC8)
        is AiEngineStatus.Unloaded -> "CPU standby · Auto-loads on send" to Color(0xFFD9E4FF)
        is AiEngineStatus.Loading -> "Loading Gemma 3 on CPU…" to Color(0xFFFDECC8)
        is AiEngineStatus.Ready -> {
            val mins = status.idleSecondsRemaining / 60
            val secs = status.idleSecondsRemaining % 60
            val timer = if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
            "CPU active · Unloads in $timer" to Color(0xFF7CE8AE)
        }
        is AiEngineStatus.Generating -> "Thinking on CPU…" to Color(0xFF7CE8AE)
        AiEngineStatus.Unloading -> "Unloading CPU memory…" to Color(0xFFD9E4FF)
        is AiEngineStatus.Error -> "Runtime notice" to Color(0xFFFFB4AB)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
            Text(
                text = "Ask Blupie",
                style = type.editorialTitle,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = statusLabel,
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasSavedChats || hasMessages) {
                BlupieHeaderCircleAction(onClick = onOpenHistory, darkContent = false) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "Saved chats",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (hasMessages) {
                BlupieHeaderCircleAction(onClick = onNewChat, darkContent = false) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New chat",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                BlupieHeaderCircleAction(onClick = onDeleteChat, darkContent = false) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete chat",
                        tint = Color(0xFFFFB4AB),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextAndRuntimeStrip(
    activeTopic: String?,
    hasRollingMemory: Boolean,
    status: AiEngineStatus,
    onResetContext: () -> Unit,
    onUnloadNow: () -> Unit,
) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing
    val canUnload = status is AiEngineStatus.Ready

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md)
            .padding(top = 2.dp, bottom = spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White.copy(alpha = 0.90f),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = Color(0xFF9AC5FF),
                )
                Text(
                    text = if (!activeTopic.isNullOrBlank()) {
                        "Anti-rot focus: $activeTopic"
                    } else {
                        "Anti-rot: Fresh ledger grounding"
                    },
                    style = type.badgeLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasRollingMemory) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reset topic memory",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(14.dp)
                            .clickable(onClick = onResetContext),
                    )
                }
            }
        }

        if (canUnload) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White,
                shape = RoundedCornerShape(999.dp),
                onClick = onUnloadNow,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Unload CPU model",
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Unload",
                        style = type.badgeLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelConnectBanner(
    importProgress: Float?,
    onPickModel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    BlupieGroupedCard(
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = spacing.cardPaddingHorizontal,
            vertical = spacing.cardPaddingVertical,
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.cobaltPrimary.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (importProgress != null) {
                            "Importing Gemma 3 1B model…"
                        } else {
                            "Connect gemma3-1b-it-int4.litertlm"
                        },
                        style = type.cardTitle,
                        color = Color.White,
                    )
                    Text(
                        text = "Runs 100% offline on CPU. Auto-loads on message and unloads after 2.5 min idle.",
                        style = type.caption,
                        color = Color.White.copy(alpha = 0.74f),
                    )
                }
            }

            if (importProgress != null) {
                LinearProgressIndicator(
                    progress = { importProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = colors.cobaltPrimary,
                    trackColor = Color.White.copy(alpha = 0.16f),
                )
                Text(
                    text = "${(importProgress * 100).toInt()}% copied safely to app storage",
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.80f),
                )
            } else {
                BlupiePrimaryButton(
                    text = "Select model from Downloads",
                    onClick = onPickModel,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiEmptyWelcomeState(
    modelConnected: Boolean,
    onPickSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    val suggestions = listOf(
        "Where did most of my money go this month?",
        "How much did I save by pausing?",
        "Which impulse spends could I cut next?",
        "Compare this month vs last month",
    )

    Column(
        modifier = modifier.padding(horizontal = spacing.screenHorizontal, vertical = spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }

        Spacer(modifier = Modifier.height(spacing.md))

        Text(
            text = "Ask anything about your money.",
            style = type.editorialTitle,
            color = Color.White,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(spacing.xs))

        Text(
            text = if (modelConnected) {
                "Private on-device CPU assistant. Model auto-loads when you ask and unloads after 2.5 min idle."
            } else {
                "Select your downloaded Gemma 3 1B model above to chat privately offline."
            },
            style = type.bodyMedium,
            color = Color.White.copy(alpha = 0.76f),
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(spacing.xl))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            suggestions.forEach { prompt ->
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(18.dp),
                    enabled = modelConnected,
                    onClick = { onPickSuggestion(prompt) },
                    modifier = Modifier.blupieTactilePress(enabled = modelConnected),
                ) {
                    Text(
                        text = prompt,
                        style = type.chipLabel,
                        color = if (modelConnected) Color.White else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChatMessageBubble(
    message: AiChatMessage,
    onCopy: (String) -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val isUser = message.role == AiMessageRole.USER

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        if (isUser) {
            val userShape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 6.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp,
            )
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(userShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF2871F5), colors.cobaltPrimary),
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.24f), userShape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = message.content,
                    style = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                    color = Color.White,
                )
            }
        } else {
            val assistantShape = RoundedCornerShape(
                topStart = 6.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(assistantShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.skyCeruleanDeep.copy(alpha = 0.54f),
                                colors.skyCeruleanDeep.copy(alpha = 0.68f),
                            ),
                        ),
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.08f),
                            ),
                            start = Offset.Zero,
                            end = Offset(400f, 600f),
                        ),
                        shape = assistantShape,
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = message.content,
                    style = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 23.sp),
                    color = Color.White,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val timingPart = message.generationMs?.let { ms ->
                        val sec = ms / 1000.0
                        " · %.1fs".format(sec)
                    }.orEmpty()
                    Text(
                        text = (message.groundingSummary ?: "Grounded offline") + timingPart,
                        style = type.badgeLabel,
                        color = Color.White.copy(alpha = 0.58f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy response",
                        tint = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onCopy(message.content) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AiStreamingBubble(
    text: String,
    engineStatus: AiEngineStatus,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val pulse = rememberInfiniteTransition(label = "aiStreamPulse")
    val alpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(650),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aiPulseAlpha",
    )

    val assistantShape = RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 20.dp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .clip(assistantShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.skyCeruleanDeep.copy(alpha = 0.54f),
                        colors.skyCeruleanDeep.copy(alpha = 0.68f),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.22f), assistantShape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (text.isBlank()) {
            val statusLine = when (engineStatus) {
                is AiEngineStatus.Loading -> "Auto-loading Gemma 3 on CPU…"
                else -> "Analyzing your Blupie ledger…"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.alpha(alpha),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Color(0xFF9AC5FF),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = statusLine,
                    style = type.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
        } else {
            Text(
                text = text,
                style = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 23.sp),
                color = Color.White,
            )
            Text(
                text = "Streaming on CPU…",
                style = type.badgeLabel,
                color = Color(0xFF9AC5FF),
                modifier = Modifier.alpha(alpha),
            )
        }
    }
}

@Composable
private fun AiChatInputBar(
    inputText: String,
    isGenerating: Boolean,
    canSend: Boolean,
    modelConnected: Boolean,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onConnectModel: () -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    Surface(
        color = colors.skyCeruleanDeep.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = 12.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onInputChanged,
                enabled = !isGenerating,
                placeholder = {
                    Text(
                        text = if (modelConnected) {
                            "Ask about food, savings, or habits…"
                        } else {
                            "Connect gemma3-1b-it-int4.litertlm first"
                        },
                        style = type.bodyMedium,
                        color = colors.inkMuted,
                    )
                },
                textStyle = type.bodyMedium.copy(color = colors.inkPrimary, fontSize = 15.sp),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(
                    onSend = { if (canSend) onSend() },
                ),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.cobaltPrimary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                    disabledBorderColor = Color.White.copy(alpha = 0.30f),
                    focusedContainerColor = Color.White.copy(alpha = 0.90f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.82f),
                    disabledContainerColor = Color.White.copy(alpha = 0.60f),
                ),
            )

            val buttonBg = when {
                isGenerating -> colors.failureContainer
                !modelConnected -> Color.White.copy(alpha = 0.18f)
                canSend -> colors.cobaltPrimary
                else -> Color.White.copy(alpha = 0.16f)
            }
            val buttonFg = when {
                isGenerating -> colors.failureContent
                canSend || !modelConnected -> Color.White
                else -> Color.White.copy(alpha = 0.45f)
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .blupieTactilePress(enabled = isGenerating || canSend || !modelConnected)
                    .clip(CircleShape)
                    .background(buttonBg)
                    .clickable(
                        enabled = isGenerating || canSend || !modelConnected,
                        onClick = {
                            when {
                                isGenerating -> onStop()
                                !modelConnected -> onConnectModel()
                                canSend -> onSend()
                            }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        isGenerating -> Icons.Rounded.Stop
                        !modelConnected -> Icons.Rounded.FolderOpen
                        else -> Icons.AutoMirrored.Rounded.Send
                    },
                    contentDescription = when {
                        isGenerating -> "Stop generation"
                        !modelConnected -> "Select model"
                        else -> "Send message"
                    },
                    tint = buttonFg,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun AiSavedChatsSheetContent(
    previews: List<AiChatSessionPreview>,
    activeSessionId: String?,
    onNewChat: () -> Unit,
    onSelectChat: (String) -> Unit,
    onDeleteChat: (AiChatSessionPreview) -> Unit,
    onDeleteAllChats: () -> Unit,
) {
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.screenHorizontal)
            .padding(bottom = spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Saved chats",
                    style = type.editorialTitle,
                    color = Color.White,
                )
                Text(
                    text = "${previews.size} conversation${if (previews.size == 1) "" else "s"}",
                    style = type.caption,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = colors.cobaltPrimary,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(999.dp),
                    onClick = onNewChat,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text("New", style = type.chipLabel)
                    }
                }
                if (previews.isNotEmpty()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        contentColor = Color(0xFFFFB4AB),
                        shape = RoundedCornerShape(999.dp),
                        onClick = onDeleteAllChats,
                    ) {
                        Text(
                            text = "Clear all",
                            style = type.chipLabel,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        if (previews.isEmpty()) {
            Text(
                text = "No saved chats yet. Ask Blupie a question to start one.",
                style = type.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.padding(vertical = spacing.lg),
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(
                    items = previews,
                    key = { it.session.id },
                ) { preview ->
                    val isSelected = preview.session.id == activeSessionId
                    Surface(
                        color = if (isSelected) {
                            colors.cobaltPrimary.copy(alpha = 0.34f)
                        } else {
                            Color.White.copy(alpha = 0.10f)
                        },
                        contentColor = Color.White,
                        shape = RoundedCornerShape(18.dp),
                        onClick = { onSelectChat(preview.session.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = preview.session.title,
                                    style = type.cardTitle.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                preview.lastMessagePreview?.let { last ->
                                    Text(
                                        text = last.replace('\n', ' '),
                                        style = type.caption,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${preview.messageCount} msgs · ${formatTimestampShort(preview.session.updatedAt)}",
                                    style = type.badgeLabel,
                                    color = Color.White.copy(alpha = 0.56f),
                                )
                            }

                            IconButton(
                                onClick = { onDeleteChat(preview) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete chat",
                                    tint = Color(0xFFFFB4AB),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Blupie AI", text))
    Toast.makeText(context, "Copied response", Toast.LENGTH_SHORT).show()
}
