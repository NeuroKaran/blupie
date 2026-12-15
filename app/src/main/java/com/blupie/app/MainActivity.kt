package com.blupie.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.blupie.app.platform.security.BiometricLockHelper
import com.blupie.app.platform.workers.BlupieNotifications
import com.blupie.app.ui.aichat.AiChatScreen
import com.blupie.app.ui.amountpayee.AmountPayeeScreen
import com.blupie.app.ui.designsystem.BlupieAtmosphericBackground
import com.blupie.app.ui.designsystem.BlupieBottomDock
import com.blupie.app.ui.designsystem.BlupieLogo
import com.blupie.app.ui.designsystem.BlupieNavTab
import com.blupie.app.ui.designsystem.BlupiePrimaryButton
import com.blupie.app.ui.designsystem.BlupieTheme
import com.blupie.app.ui.designsystem.LocalHasAtmosphericBackgroundHost
import kotlinx.coroutines.launch
import com.blupie.app.ui.handoff.HandoffScreen
import com.blupie.app.ui.home.HomeScreen
import com.blupie.app.ui.insights.InsightsScreen
import com.blupie.app.ui.intentcapture.IntentCaptureScreen
import com.blupie.app.ui.navigation.BlupieRoutes
import com.blupie.app.ui.onboarding.OnboardingScreen
import com.blupie.app.ui.pay.PayAppsScreen
import com.blupie.app.ui.pay.PayScreen
import com.blupie.app.ui.reconcile.ReconcileScreen
import com.blupie.app.ui.vault.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { !mainViewModel.uiState.value.isReady }
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            splashScreenView.view.animate()
                .alpha(0f)
                .setDuration(260L)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        splashScreenView.remove()
                    }
                })
                .start()
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        handleDeepLinkIntent(intent)

        setContent {
            val appState by mainViewModel.uiState.collectAsStateWithLifecycle()

            BlupieTheme {
                if (appState.isReady) {
                    val navController = rememberNavController()

                    LaunchedEffect(Unit) {
                        mainViewModel.pendingRoute.collect { route ->
                            navController.navigate(route) {
                                launchSingleTop = true
                            }
                        }
                    }

                    BlupieAtmosphericBackground(forceRender = true) {
                        CompositionLocalProvider(LocalHasAtmosphericBackgroundHost provides true) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                BlupieNavHost(
                                    navController = navController,
                                    startDestination = appState.startDestination,
                                    onCompleteOnboarding = mainViewModel::markOnboardingCompleted,
                                )

                                if (appState.biometricLockEnabled && !appState.isUnlocked) {
                                    val lifecycleOwner = LocalLifecycleOwner.current
                                    LaunchedEffect(appState.biometricLockEnabled, appState.isUnlocked) {
                                        if (!mainViewModel.uiState.value.hasPromptedForCurrentLock) {
                                            lifecycleOwner.withResumed {
                                                val latest = mainViewModel.uiState.value
                                                if (latest.biometricLockEnabled &&
                                                    !latest.isUnlocked &&
                                                    !latest.hasPromptedForCurrentLock
                                                ) {
                                                    mainViewModel.markPromptedForCurrentLock()
                                                    triggerBiometricUnlock()
                                                }
                                            }
                                        }
                                    }
                                    AppLockOverlay(onUnlockClick = ::triggerBiometricUnlock)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        BlupieNotifications.cancelPayAssistNotification(this)
        mainViewModel.checkActiveHandoffOnResume()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !BiometricLockHelper.isPromptActive) {
            mainViewModel.lockOnBackgroundIfEnabled()
        }
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val reconcileId = intent?.getStringExtra(BlupieNotifications.EXTRA_EXPENSE_ID)
        if (!reconcileId.isNullOrBlank()) {
            intent.removeExtra(BlupieNotifications.EXTRA_EXPENSE_ID)
            mainViewModel.enqueueDeepLinkRoute(BlupieRoutes.confirm(reconcileId))
        }
    }

    private fun triggerBiometricUnlock() {
        if (!BiometricLockHelper.canAuthenticate(this)) {
            mainViewModel.onUnlocked()
            return
        }
        BiometricLockHelper.authenticate(
            activity = this,
            onSuccess = mainViewModel::onUnlocked,
            onError = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            },
            onCanceled = {},
        )
    }
}

@Composable
private fun BlupieNavHost(
    navController: NavHostController,
    startDestination: String,
    onCompleteOnboarding: () -> Unit,
) {
    val goHomeClearingFlow: () -> Unit = {
        navController.navigate(BlupieRoutes.HOME) {
            popUpTo(BlupieRoutes.HOME) { inclusive = true }
            launchSingleTop = true
        }
    }

    val tabRoutes = setOf(BlupieRoutes.HOME, BlupieRoutes.INSIGHTS)
    val smoothEasing = FastOutSlowInEasing
    var activeHomeTab by remember { mutableStateOf(BlupieNavTab.HOME) }
    var payStartedFromInsights by remember { mutableStateOf(false) }

    val openPayScreen: () -> Unit = {
        payStartedFromInsights = activeHomeTab == BlupieNavTab.INSIGHTS
        navController.navigate(BlupieRoutes.PAY)
    }

    val startManualIntent: () -> Unit = {
        navController.navigate(BlupieRoutes.intentNew(manual = true, scanAfter = false))
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = {
            val from = initialState.destination.route
            val to = targetState.destination.route
            when {
                payStartedFromInsights && to == BlupieRoutes.PAY -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.30f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                from == BlupieRoutes.HOME && to == BlupieRoutes.INSIGHTS -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> (fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                from == BlupieRoutes.INSIGHTS && to == BlupieRoutes.HOME -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                to in tabRoutes && from in tabRoutes -> {
                    fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                else -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> (fullWidth * 0.24f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
            }
        },
        exitTransition = {
            val from = initialState.destination.route
            val to = targetState.destination.route
            when {
                payStartedFromInsights && to == BlupieRoutes.PAY -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> (fullWidth * 0.24f).toInt() },
                        animationSpec = tween(500, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                from == BlupieRoutes.HOME && to == BlupieRoutes.INSIGHTS -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                from == BlupieRoutes.INSIGHTS && to == BlupieRoutes.HOME -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> (fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                to in tabRoutes && from in tabRoutes -> {
                    fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                else -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.14f).toInt() },
                        animationSpec = tween(500, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
            }
        },
        popEnterTransition = {
            val from = initialState.destination.route
            val to = targetState.destination.route
            when {
                payStartedFromInsights && from == BlupieRoutes.PAY -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> (fullWidth * 0.24f).toInt() },
                        animationSpec = tween(500, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(460, easing = smoothEasing))
                }
                from == BlupieRoutes.INSIGHTS && to == BlupieRoutes.HOME -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                from == BlupieRoutes.HOME && to == BlupieRoutes.INSIGHTS -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> (fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                to in tabRoutes && from in tabRoutes -> {
                    fadeIn(animationSpec = tween(480, easing = smoothEasing))
                }
                else -> {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.20f).toInt() },
                        animationSpec = tween(500, easing = smoothEasing),
                    ) + fadeIn(animationSpec = tween(460, easing = smoothEasing))
                }
            }
        },
        popExitTransition = {
            val from = initialState.destination.route
            val to = targetState.destination.route
            when {
                payStartedFromInsights && from == BlupieRoutes.PAY -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.30f).toInt() },
                        animationSpec = tween(500, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                from == BlupieRoutes.INSIGHTS && to == BlupieRoutes.HOME -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> (fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                from == BlupieRoutes.HOME && to == BlupieRoutes.INSIGHTS -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.35f).toInt() },
                        animationSpec = tween(520, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                to in tabRoutes && from in tabRoutes -> {
                    fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
                else -> {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> (fullWidth * 0.24f).toInt() },
                        animationSpec = tween(500, easing = smoothEasing),
                    ) + fadeOut(animationSpec = tween(440, easing = smoothEasing))
                }
            }
        },
    ) {
        composable(BlupieRoutes.ONBOARDING) {
            OnboardingScreen(
                onGetStarted = {
                    onCompleteOnboarding()
                    navController.navigate(BlupieRoutes.HOME) {
                        popUpTo(BlupieRoutes.ONBOARDING) { inclusive = true }
                    }
                },
                onQuickLogSpend = {
                    onCompleteOnboarding()
                    navController.navigate(BlupieRoutes.HOME) {
                        popUpTo(BlupieRoutes.ONBOARDING) { inclusive = true }
                    }
                    navController.navigate(BlupieRoutes.PAY)
                },
            )
        }

        composable(BlupieRoutes.HOME) {
            MainTabsScreen(
                initialTab = BlupieNavTab.HOME,
                onActiveTabChanged = { activeHomeTab = it },
                onPayClick = openPayScreen,
                onStartManual = startManualIntent,
                onOpenReconcile = { expenseId ->
                    navController.navigate(BlupieRoutes.confirm(expenseId))
                },
                onOpenSettings = {
                    navController.navigate(BlupieRoutes.SETTINGS)
                },
                onOpenAiChat = {
                    navController.navigate(BlupieRoutes.AI_CHAT) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(BlupieRoutes.PAY) {
            PayScreen(
                onBack = { navController.popBackStack() },
                onProceedToApps = {
                    navController.navigate(BlupieRoutes.payApps())
                },
                onSkipToHome = goHomeClearingFlow,
            )
        }

        composable(
            route = BlupieRoutes.PAY_APPS,
            arguments = listOf(
                navArgument("retryId") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) {
            PayAppsScreen(
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = BlupieRoutes.INTENT_NEW,
            arguments = listOf(
                navArgument("manual") {
                    type = NavType.BoolType
                    defaultValue = true
                },
                navArgument("scanAfter") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) {
            IntentCaptureScreen(
                onBack = { navController.popBackStack() },
                onDraftCreated = { expenseId, _, _ ->
                    navController.navigate(BlupieRoutes.amountPayee(expenseId, manual = true)) {
                        popUpTo(BlupieRoutes.HOME)
                    }
                },
            )
        }

        composable(
            route = BlupieRoutes.AMOUNT_PAYEE,
            arguments = listOf(
                navArgument("expenseId") { type = NavType.StringType },
                navArgument("manual") {
                    type = NavType.BoolType
                    defaultValue = true
                },
            ),
        ) {
            AmountPayeeScreen(
                onBack = { navController.popBackStack() },
                onOpenHandoff = {},
                onManualSpendLogged = { expenseId ->
                    navController.navigate(BlupieRoutes.confirm(expenseId)) {
                        popUpTo(BlupieRoutes.HOME)
                    }
                },
                onCompletedToHome = goHomeClearingFlow,
            )
        }

        composable(
            route = BlupieRoutes.HANDOFF,
            arguments = listOf(navArgument("expenseId") { type = NavType.StringType }),
        ) {
            HandoffScreen(
                onBack = { navController.popBackStack() },
                onGoToConfirm = { expenseId ->
                    navController.navigate(BlupieRoutes.confirm(expenseId)) {
                        launchSingleTop = true
                    }
                },
                onPausedToHome = goHomeClearingFlow,
            )
        }

        composable(
            route = BlupieRoutes.CONFIRM,
            arguments = listOf(navArgument("expenseId") { type = NavType.StringType }),
        ) {
            ReconcileScreen(
                onBackToHome = goHomeClearingFlow,
                onRetryHandoff = { expenseId ->
                    navController.navigate(BlupieRoutes.payApps(retryId = expenseId)) {
                        popUpTo(BlupieRoutes.HOME)
                    }
                },
            )
        }

        composable(BlupieRoutes.INSIGHTS) {
            MainTabsScreen(
                initialTab = BlupieNavTab.INSIGHTS,
                onActiveTabChanged = { activeHomeTab = it },
                onPayClick = openPayScreen,
                onStartManual = startManualIntent,
                onOpenReconcile = { expenseId ->
                    navController.navigate(BlupieRoutes.confirm(expenseId))
                },
                onOpenSettings = {
                    navController.navigate(BlupieRoutes.SETTINGS)
                },
                onOpenAiChat = {
                    navController.navigate(BlupieRoutes.AI_CHAT) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(BlupieRoutes.AI_CHAT) {
            AiChatScreen(onBack = { navController.popBackStack() })
        }

        composable(BlupieRoutes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}

@Composable
private fun MainTabsScreen(
    initialTab: BlupieNavTab,
    onActiveTabChanged: (BlupieNavTab) -> Unit,
    onPayClick: () -> Unit,
    onStartManual: () -> Unit,
    onOpenReconcile: (expenseId: String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAiChat: () -> Unit,
) {
    val spacing = BlupieTheme.spacing
    val pagerState = rememberPagerState(
        initialPage = if (initialTab == BlupieNavTab.INSIGHTS) 1 else 0,
        pageCount = { 2 },
    )
    LaunchedEffect(pagerState.currentPage) {
        onActiveTabChanged(if (pagerState.currentPage == 1) BlupieNavTab.INSIGHTS else BlupieNavTab.HOME)
    }
    val coroutineScope = rememberCoroutineScope()
    val navigateToTab: (BlupieNavTab) -> Unit = { tab ->
        val targetPage = if (tab == BlupieNavTab.INSIGHTS) 1 else 0
        if (pagerState.currentPage != targetPage) {
            coroutineScope.launch {
                pagerState.animateScrollToPage(
                    page = targetPage,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    BackHandler(enabled = pagerState.currentPage == 1) {
        navigateToTab(BlupieNavTab.HOME)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                0 -> HomeScreen(
                    onNavigateTab = navigateToTab,
                    onPayClick = onPayClick,
                    onStartManual = onStartManual,
                    onOpenReconcile = onOpenReconcile,
                    onOpenSettings = onOpenSettings,
                    onOpenAiChat = onOpenAiChat,
                    showBottomDock = false,
                )
                else -> InsightsScreen(
                    onNavigateTab = navigateToTab,
                    onPayClick = onPayClick,
                    onOpenReconcile = onOpenReconcile,
                    onOpenAiChat = onOpenAiChat,
                    showBottomDock = false,
                )
            }
        }

        BlupieBottomDock(
            activeTab = if (pagerState.targetPage == 1) BlupieNavTab.INSIGHTS else BlupieNavTab.HOME,
            onSelectTab = navigateToTab,
            onPayClick = onPayClick,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = spacing.md, vertical = 14.dp),
        )
    }
}

@Composable
private fun AppLockOverlay(onUnlockClick: () -> Unit) {
    val type = BlupieTheme.typography
    val spacing = BlupieTheme.spacing

    BlupieAtmosphericBackground(forceRender = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xl),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                BlupieLogo(size = 124.dp)
                Text(
                    text = "Blupie is locked",
                    style = type.editorialHero,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Unlock with biometrics or device PIN.",
                    style = type.bodyLarge,
                    color = Color.White.copy(alpha = 0.80f),
                    textAlign = TextAlign.Center,
                )
                BlupiePrimaryButton(
                    text = "Unlock",
                    onClick = onUnlockClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.xs),
                )
            }
        }
    }
}
