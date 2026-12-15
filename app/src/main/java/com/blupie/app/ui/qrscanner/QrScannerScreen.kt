package com.blupie.app.ui.qrscanner

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blupie.app.platform.qr.UpiQrImageAnalyzer
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieGroupedCard
import com.blupie.app.ui.designsystem.BlupieHeaderCircleAction
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieSecondaryGlassButton
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.RangoliScannerFrame
import java.util.concurrent.Executors

@Composable
fun QrScannerScreen(
    onBack: () -> Unit,
    onQrSaved: (expenseId: String) -> Unit,
    onEnterManualVpa: (expenseId: String) -> Unit,
    viewModel: QrScannerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = BlupieTheme.colors
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pastedUri by remember { mutableStateOf("") }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var isCameraReady by remember { mutableStateOf(false) }
    val loadingOverlayAlpha by animateFloatAsState(
        targetValue = if (hasCameraPermission && isCameraReady) 0f else 1f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "scannerCameraFadeIn",
    )

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onGalleryImagePicked(context, uri)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        viewModel.effects.collect { effect ->
            when (effect) {
                is QrScannerEffect.QrSaved -> onQrSaved(effect.expenseId)
            }
        }
    }

    LaunchedEffect(state.torchEnabled, boundCamera) {
        boundCamera?.cameraControl?.enableTorch(state.torchEnabled)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (hasCameraPermission) {
            CameraPreviewView(
                lifecycleOwner = lifecycleOwner,
                onQrDetected = viewModel::onRawQrDetected,
                onCameraBound = { boundCamera = it },
                onStreamReady = { isCameraReady = true },
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x52091731)),
            )
        }
        if (loadingOverlayAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = loadingOverlayAlpha },
            ) {
                BlupieAtmosphericBackground(forceRender = true) {
                    Box(modifier = Modifier.fillMaxSize())
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenTop),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BlupieHeaderCircleAction(
                    onClick = onBack,
                    darkContent = false,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = "Scan UPI QR",
                    style = type.editorialTitle,
                    color = Color.White,
                )
                BlupieHeaderCircleAction(
                    onClick = viewModel::onToggleTorch,
                    darkContent = false,
                ) {
                    Icon(
                        imageVector = if (state.torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        contentDescription = "Toggle Flashlight",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (hasCameraPermission) {
                Box(
                    modifier = Modifier.size(260.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    RangoliScannerFrame(modifier = Modifier.fillMaxSize())
                    Text(
                        text = "Align UPI QR code",
                        style = type.caption,
                        color = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(modifier = Modifier.height(spacing.md))
                    Text(
                        text = "Camera permission needed",
                        style = type.editorialTitle,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(
                        text = "Allow camera access to scan merchant or personal UPI QR codes, or pick a QR screenshot from Gallery.",
                        style = type.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(spacing.xl))
                    BlupiePrimaryButton(
                        text = "Allow Camera",
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (state.isProcessing) {
                    Surface(
                        color = colors.glassFillTop,
                        contentColor = colors.inkPrimary,
                        shape = RoundedCornerShape(spacing.controlRadius),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Reading UPI QR…",
                            style = type.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
                if (state.scanError != null) {
                    Surface(
                        color = colors.failureContainer,
                        contentColor = colors.failureContent,
                        shape = RoundedCornerShape(spacing.controlRadius),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.scanError.orEmpty(),
                            style = type.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                // Intent reminder (PRD Section 3.3 #4: hide ₹0.00 when amountPaise == 0L)
                state.expense?.let { expense ->
                    BlupieGroupedCard(
                        contentPadding = PaddingValues(
                            horizontal = spacing.cardPaddingHorizontal,
                            vertical = 14.dp,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Your intent",
                                    style = type.caption,
                                    color = Color.White.copy(alpha = 0.72f),
                                )
                                Text(
                                    text = expense.reason,
                                    style = type.cardTitle,
                                    color = Color.White,
                                )
                            }
                            if (expense.amountPaise.value > 0L) {
                                Text(
                                    text = expense.amountPaise.toRupeesFormatted(alwaysShowPaise = false),
                                    style = type.rupeeRow,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    BlupieSecondaryGlassButton(
                        text = "Gallery",
                        leadingIcon = Icons.Rounded.PhotoLibrary,
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    BlupieSecondaryGlassButton(
                        text = "Enter VPA",
                        leadingIcon = Icons.Rounded.Edit,
                        onClick = { onEnterManualVpa(viewModel.expenseId) },
                        modifier = Modifier.weight(1f),
                    )
                }

                Surface(
                    color = colors.glassFillTop,
                    shape = RoundedCornerShape(999.dp),
                    onClick = { showPasteDialog = true },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(
                        text = "Paste UPI QR payload",
                        style = type.chipLabel,
                        color = colors.cobaltPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = colors.skyHighlight,
            title = { Text("Paste UPI QR Payload", style = type.editorialTitle, color = colors.inkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a raw upi://pay?... string if you don't have a physical QR handy.",
                        style = type.bodyMedium,
                        color = colors.inkSecondary,
                    )
                    OutlinedTextField(
                        value = pastedUri,
                        onValueChange = { pastedUri = it },
                        placeholder = { Text("upi://pay?pa=chai@okaxis&pn=Chai&am=20", style = type.bodyMedium) },
                        textStyle = type.bodyMedium.copy(color = colors.inkPrimary),
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPasteDialog = false
                        viewModel.onManualQrPayloadSubmitted(pastedUri)
                    },
                ) {
                    Text("Parse QR", style = type.buttonLabel, color = colors.cobaltPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("Cancel", style = type.buttonLabel, color = colors.inkSecondary)
                }
            },
        )
    }
}

@Composable
private fun CameraPreviewView(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    onQrDetected: (String) -> Unit,
    onCameraBound: (Camera) -> Unit,
    onStreamReady: () -> Unit,
) {
    val context = LocalContext.current
    val previewView = remember { PreviewView(context) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { UpiQrImageAnalyzer(onQrDetected) }

    DisposableEffect(lifecycleOwner) {
        val streamObserver = Observer<PreviewView.StreamState> { streamState ->
            if (streamState == PreviewView.StreamState.STREAMING) {
                onStreamReady()
            }
        }
        previewView.previewStreamState.observe(lifecycleOwner, streamObserver)

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@Runnable
            val preview = Preview.Builder().build().apply {
                surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply {
                    setAnalyzer(analyzerExecutor, analyzer)
                }
            runCatching {
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
                onCameraBound(camera)
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            previewView.previewStreamState.removeObserver(streamObserver)
            runCatching { cameraProviderFuture.get().unbindAll() }
            analyzer.close()
            analyzerExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize(),
    )
}
