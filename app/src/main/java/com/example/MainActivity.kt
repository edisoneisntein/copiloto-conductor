package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.LogComponent
import com.example.model.LogLevel
import com.example.service.CaptureService
import com.example.ui.AppDestination
import com.example.ui.MainViewModel
import com.example.ui.screens.ControlScreen
import com.example.ui.screens.HonorGuideScreen
import com.example.ui.screens.LogsAndHistoryScreen
import com.example.ui.screens.RulesScreen
import com.example.ui.screens.TestModeScreen
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CopilotoConductorTheme
import com.example.ui.theme.ElectricAmber
import com.example.ui.theme.ElectricAmberDark
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val app = application as CopilotoApplication
        app.refreshSystemPermissionStates()

        setContent {
            CopilotoConductorTheme {
                val viewModel: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(
                        repository = app.offerRepository,
                        rulesRepository = app.rulesRepository,
                        parser = app.offerParser,
                        profitabilityCalculator = app.profitabilityCalculator,
                        comparisonEngine = app.offerComparisonEngine,
                        honorCompatibilityManager = app.honorCompatibilityManager
                    )
                )
                CopilotoRootScaffold(app = app, viewModel = viewModel)
            }
        }
    }
}

private data class NavItemSpec(
    val destination: AppDestination,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
private fun CopilotoRootScaffold(
    app: CopilotoApplication,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.CONTROL) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                app.refreshSystemPermissionStates()
                viewModel.refreshHonorDiagnostic()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            CaptureService.startWithProjection(context, result.resultCode, data)
            viewModel.refreshHonorDiagnostic()
        } else {
            viewModel.logUiMessage(
                level = LogLevel.WARN,
                component = LogComponent.CAPTURE,
                message = "El usuario canceló la autorización explícita de MediaProjection."
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        app.refreshSystemPermissionStates()
        viewModel.refreshHonorDiagnostic()
        viewModel.logUiMessage(
            level = if (granted) LogLevel.INFO else LogLevel.WARN,
            component = LogComponent.SYSTEM,
            message = if (granted) {
                "Permiso de notificaciones concedido para visibilidad del servicio en primer plano."
            } else {
                "Permiso de notificaciones denegado. Algunas alertas visibles del lector pueden no mostrarse."
            }
        )
    }

    fun requestMediaProjection() {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = manager.createScreenCaptureIntent()
        projectionLauncher.launch(captureIntent)
    }

    fun openAccessibilitySettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            viewModel.logUiMessage(
                level = LogLevel.ERROR,
                component = LogComponent.ACCESSIBILITY,
                message = "No se pudo abrir Ajustes de Accesibilidad: ${err.message}"
            )
        }
    }

    fun openOverlaySettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            viewModel.logUiMessage(
                level = LogLevel.ERROR,
                component = LogComponent.OVERLAY,
                message = "No se pudo abrir permiso de ventana flotante: ${err.message}"
            )
        }
    }

    fun openAppDetailsSettings() {
        runCatching {
            context.startActivity(app.honorCompatibilityManager.buildAppDetailsIntent())
        }.onFailure { err ->
            viewModel.logUiMessage(
                level = LogLevel.ERROR,
                component = LogComponent.COMPATIBILITY,
                message = "No se pudo abrir Información de la aplicación: ${err.message}"
            )
        }
    }

    fun openBatterySettings() {
        runCatching {
            context.startActivity(app.honorCompatibilityManager.buildBatteryOptimizationSettingsIntent())
        }.onFailure { err ->
            viewModel.logUiMessage(
                level = LogLevel.ERROR,
                component = LogComponent.COMPATIBILITY,
                message = "No se pudo abrir ajustes de optimización de batería: ${err.message}"
            )
        }
    }

    fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            app.refreshSystemPermissionStates()
            viewModel.refreshHonorDiagnostic()
        }
    }

    fun activateReader() {
        app.refreshSystemPermissionStates()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.runtime.isNotificationPermissionGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        CaptureService.startAccessibilityOnly(context)
    }

    BackHandler(enabled = currentDestination != AppDestination.CONTROL) {
        currentDestination = AppDestination.CONTROL
    }

    val navItems = listOf(
        NavItemSpec(
            destination = AppDestination.CONTROL,
            labelRes = R.string.nav_control,
            selectedIcon = Icons.Filled.Radar,
            unselectedIcon = Icons.Outlined.Radar,
            testTag = "nav_control"
        ),
        NavItemSpec(
            destination = AppDestination.RULES,
            labelRes = R.string.nav_rules,
            selectedIcon = Icons.Filled.Tune,
            unselectedIcon = Icons.Outlined.Tune,
            testTag = "nav_rules"
        ),
        NavItemSpec(
            destination = AppDestination.TEST_MODE,
            labelRes = R.string.nav_test,
            selectedIcon = Icons.Filled.Science,
            unselectedIcon = Icons.Outlined.Science,
            testTag = "nav_test"
        ),
        NavItemSpec(
            destination = AppDestination.LOGS_HISTORY,
            labelRes = R.string.nav_history,
            selectedIcon = Icons.Filled.ListAlt,
            unselectedIcon = Icons.Outlined.ListAlt,
            testTag = "nav_history"
        ),
        NavItemSpec(
            destination = AppDestination.HONOR_GUIDE,
            labelRes = R.string.nav_guide,
            selectedIcon = Icons.Filled.PhoneAndroid,
            unselectedIcon = Icons.Outlined.PhoneAndroid,
            testTag = "nav_guide"
        )
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = CockpitSurface) {
                        navItems.forEach { item ->
                            val selected = currentDestination == item.destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = item.destination },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricAmber,
                                    selectedTextColor = ElectricAmber,
                                    indicatorColor = ElectricAmberDark,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = CockpitSurface) {
                        navItems.forEach { item ->
                            val selected = currentDestination == item.destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = item.destination },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes), color = if (selected) ElectricAmber else TextPrimary) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricAmber,
                                    indicatorColor = ElectricAmberDark,
                                    unselectedIconColor = TextMuted
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    val rules = uiState.settings.rules
                    when (currentDestination) {
                        AppDestination.CONTROL -> ControlScreen(
                            uiState = uiState,
                            onActivateReader = ::activateReader,
                            onStopReader = { CaptureService.stop(context) },
                            onRequestMediaProjection = ::requestMediaProjection,
                            onCaptureOcrOnce = { CaptureService.requestSingleOcrCapture(context) },
                            onPreviewLatestOverlay = {
                                val eval = uiState.latestEvaluation ?: return@ControlScreen
                                app.overlayManager.showOfferAlert(
                                    evaluation = eval,
                                    comparison = uiState.recentComparison,
                                    maxOfferAgeSeconds = rules.maxOfferAgeSeconds,
                                    persistentWhileActive = rules.overlayPersistentWhileActive,
                                    optionalAutoHideSeconds = rules.overlayAutoHideSeconds,
                                    isOcrReady = uiState.runtime.isMediaProjectionActive
                                )
                            },
                            onOpenAccessibilitySettings = ::openAccessibilitySettings,
                            onOpenOverlaySettings = ::openOverlaySettings,
                            onRequestNotificationPermission = ::requestNotificationsIfNeeded,
                            onNavigateToAllLogs = { currentDestination = AppDestination.LOGS_HISTORY },
                            onNavigateToTestMode = { currentDestination = AppDestination.TEST_MODE }
                        )

                        AppDestination.RULES -> RulesScreen(
                            rules = rules,
                            validationError = uiState.rulesErrorMessage,
                            onSaveRules = viewModel::saveProfitabilityRules,
                            onResetDefaults = viewModel::resetProfitabilityRules,
                            onClearError = viewModel::clearRulesError
                        )

                        AppDestination.TEST_MODE -> TestModeScreen(
                            state = uiState.testMode,
                            canShowOverlay = uiState.runtime.isOverlayPermissionGranted,
                            maxOfferAgeSeconds = rules.maxOfferAgeSeconds,
                            onInputChange = viewModel::updateTestInput,
                            onRunParser = viewModel::runManualParser,
                            onRunDualComparison = viewModel::runDualPlatformTestComparison,
                            onPreviewInOverlay = {
                                val eval = uiState.testMode.parsedEvaluation ?: return@TestModeScreen
                                app.overlayManager.showOfferAlert(
                                    evaluation = eval,
                                    comparison = uiState.testMode.comparisonPreview,
                                    maxOfferAgeSeconds = rules.maxOfferAgeSeconds,
                                    persistentWhileActive = rules.overlayPersistentWhileActive,
                                    optionalAutoHideSeconds = rules.overlayAutoHideSeconds,
                                    isOcrReady = uiState.runtime.isMediaProjectionActive
                                )
                            },
                            onClear = viewModel::clearTestInput,
                            onSaveResult = viewModel::saveCurrentTestOfferToHistory
                        )

                        AppDestination.LOGS_HISTORY -> LogsAndHistoryScreen(
                            offers = uiState.offerHistory,
                            offerEvaluations = uiState.offerEvaluations,
                            logs = uiState.eventLogs,
                            selectedLogFilter = uiState.selectedLogFilter,
                            onSelectLogFilter = viewModel::selectLogFilter,
                            onDeleteOffer = viewModel::deleteOffer,
                            onClearOffers = viewModel::clearAllOffers,
                            onClearLogs = viewModel::clearAllLogs
                        )

                        AppDestination.HONOR_GUIDE -> HonorGuideScreen(
                            settings = uiState.settings,
                            diagnostic = uiState.honorDiagnostic,
                            onRefreshDiagnostic = {
                                app.refreshSystemPermissionStates()
                                viewModel.refreshHonorDiagnostic()
                            },
                            onOpenAppDetails = ::openAppDetailsSettings,
                            onOpenBatterySettings = ::openBatterySettings,
                            onOpenAccessibilitySettings = ::openAccessibilitySettings,
                            onOpenOverlaySettings = ::openOverlaySettings,
                            onDebounceChange = viewModel::setDebounceMillis,
                            onAutoOcrChange = viewModel::setAutoOcrFallbackEnabled,
                            onOverlayToggle = { enabled ->
                                viewModel.setOverlayEnabled(enabled)
                                if (!enabled) {
                                    app.overlayManager.hide()
                                }
                            },
                            onIncludeRawLogsToggle = viewModel::setIncludeRawDumpInLogs
                        )
                    }
                }
            }
        }
    }
}
