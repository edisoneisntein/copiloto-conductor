package com.example

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.example.accessibility.AccessibilityReader
import com.example.compat.HonorCompatibilityManager
import com.example.data.OfferRepository
import com.example.data.RulesRepository
import com.example.data.local.AppDatabase
import com.example.data.preferences.SettingsDataStore
import com.example.ocr.OcrProcessor
import com.example.overlay.OverlayManager
import com.example.parser.InDriveOfferParser
import com.example.parser.OfferParser
import com.example.parser.UberOfferParser
import com.example.profitability.OfferComparisonEngine
import com.example.profitability.ProfitabilityCalculator
import com.example.service.CaptureService

class CopilotoApplication : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var settingsDataStore: SettingsDataStore
        private set

    lateinit var offerRepository: OfferRepository
        private set

    lateinit var rulesRepository: RulesRepository
        private set

    lateinit var uberOfferParser: UberOfferParser
        private set

    lateinit var inDriveOfferParser: InDriveOfferParser
        private set

    lateinit var offerParser: OfferParser
        private set

    lateinit var profitabilityCalculator: ProfitabilityCalculator
        private set

    lateinit var offerComparisonEngine: OfferComparisonEngine
        private set

    lateinit var ocrProcessor: OcrProcessor
        private set

    lateinit var overlayManager: OverlayManager
        private set

    lateinit var honorCompatibilityManager: HonorCompatibilityManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        settingsDataStore = SettingsDataStore(this)
        offerRepository = OfferRepository(
            offerDao = database.offerDao(),
            eventLogDao = database.eventLogDao(),
            settingsDataStore = settingsDataStore
        )
        rulesRepository = RulesRepository(settingsDataStore)
        uberOfferParser = UberOfferParser()
        inDriveOfferParser = InDriveOfferParser()
        offerParser = OfferParser(uberOfferParser, inDriveOfferParser)
        profitabilityCalculator = ProfitabilityCalculator()
        offerComparisonEngine = OfferComparisonEngine(profitabilityCalculator)
        ocrProcessor = OcrProcessor()
        honorCompatibilityManager = HonorCompatibilityManager(this)
        overlayManager = OverlayManager(
            context = this,
            onManualOcrTrigger = {
                CaptureService.requestSingleOcrCapture(this)
            },
            onDismissRequested = {
                offerRepository.updateRuntimeState { it.copy(isOverlayVisible = false) }
            },
            onVisibilityChanged = { visible ->
                offerRepository.updateRuntimeState { it.copy(isOverlayVisible = visible) }
            }
        )
    }

    fun refreshSystemPermissionStates() {
        val accessibilityEnabled = isAccessibilityServiceEnabled(this)
        val overlayGranted = Settings.canDrawOverlays(this)
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryIgnored = pm.isIgnoringBatteryOptimizations(packageName)

        offerRepository.updateRuntimeState { current ->
            current.copy(
                isAccessibilityEnabled = accessibilityEnabled,
                isAccessibilityConnected = if (accessibilityEnabled) current.isAccessibilityConnected else false,
                isOverlayPermissionGranted = overlayGranted,
                isNotificationPermissionGranted = notificationsGranted,
                isBatteryOptimizationIgnored = batteryIgnored
            )
        }
    }

    companion object {
        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            val expectedComponent = ComponentName(context, AccessibilityReader::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentNameString = splitter.next()
                val enabledComponent = ComponentName.unflattenFromString(componentNameString)
                if (enabledComponent != null && enabledComponent == expectedComponent) {
                    return true
                }
            }
            return false
        }
    }
}
