package com.example.compat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.CopilotoApplication
import com.example.accessibility.AccessibilityReader
import java.util.Locale

data class InstalledPlatformCheck(
    val platformName: String,
    val referencePackage: String,
    val isInstalled: Boolean,
    val installedVersionName: String?
)

data class HonorDiagnosticReport(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val isHonorDevice: Boolean,
    val magicOsVersion: String?,
    val isAccessibilityEnabled: Boolean,
    val isOverlayPermissionGranted: Boolean,
    val isNotificationPermissionGranted: Boolean,
    val isBatteryOptimizationIgnored: Boolean,
    val isMediaProjectionActive: Boolean,
    val uberPackageCheck: InstalledPlatformCheck,
    val inDrivePackageCheck: InstalledPlatformCheck,
    val recommendations: List<String>
)

/**
 * Diagnóstico real de compatibilidad para dispositivos Android y HONOR MagicOS 8.
 * Verifica estado de permisos, optimización de batería y presencia instalada de paquetes de referencia
 * sin declarar compatibilidad comprobada hasta probar en dispositivo físico.
 */
class HonorCompatibilityManager(private val context: Context) {

    fun runDiagnostic(isMediaProjectionActive: Boolean): HonorDiagnosticReport {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val model = Build.MODEL.orEmpty()
        val isHonor = manufacturer.lowercase(Locale.ROOT).contains("honor") ||
            brand.lowercase(Locale.ROOT).contains("honor")

        val magicOs = readSystemProperty("ro.build.version.magic")
            ?: readSystemProperty("ro.build.version.emui")

        val accessibilityEnabled = CopilotoApplication.isAccessibilityServiceEnabled(context)
        val overlayGranted = Settings.canDrawOverlays(context)
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryIgnored = pm.isIgnoringBatteryOptimizations(context.packageName)

        val uberCheck = checkPackageInstalled("Uber Driver", AccessibilityReader.PACKAGE_UBER_DRIVER)
        val inDriveCheck = checkPackageInstalled("inDrive", AccessibilityReader.PACKAGE_INDRIVE)

        val recs = mutableListOf<String>()
        if (!accessibilityEnabled) {
            recs += "Activa Accesibilidad. En Android 14 / MagicOS 8 por APK, habilita primero 'Permitir ajustes restringidos' en Información de la app."
        }
        if (!overlayGranted) {
            recs += "Concede 'Mostrar sobre otras aplicaciones' para visualizar la tarjeta inteligente sobre Uber e inDrive."
        }
        if (!notificationsGranted) {
            recs += "Permite notificaciones para mantener visible el servicio en primer plano exigido por Android."
        }
        if (!batteryIgnored) {
            recs += "Desactiva la optimización de batería y en HONOR MagicOS 8 fija Inicio de aplicaciones en Manual (Inicio automático, secundario y segundo plano)."
        }
        if (!uberCheck.isInstalled && !inDriveCheck.isInstalled) {
            recs += "No se detectaron los paquetes de referencia (com.ubercab.driver / sinet.startup.inDriver) en este dispositivo. Verifica el nombre real de paquete si usas otra variante."
        }
        if (isHonor) {
            recs += "Dispositivo HONOR detectado: bloquea la app con el candado en Recientes para evitar cierres agresivos de MagicOS."
        } else {
            recs += "Ejecutando en $manufacturer $model (Android ${Build.VERSION.RELEASE}): la compatibilidad específica con HONOR MagicOS 8 requiere verificación en teléfono físico HONOR."
        }

        return HonorDiagnosticReport(
            manufacturer = manufacturer.ifBlank { "Desconocido" },
            model = model.ifBlank { "Desconocido" },
            androidRelease = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            isHonorDevice = isHonor,
            magicOsVersion = magicOs,
            isAccessibilityEnabled = accessibilityEnabled,
            isOverlayPermissionGranted = overlayGranted,
            isNotificationPermissionGranted = notificationsGranted,
            isBatteryOptimizationIgnored = batteryIgnored,
            isMediaProjectionActive = isMediaProjectionActive,
            uberPackageCheck = uberCheck,
            inDrivePackageCheck = inDriveCheck,
            recommendations = recs
        )
    }

    fun buildAppDetailsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    fun buildBatteryOptimizationSettingsIntent(): Intent = Intent(
        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    private fun checkPackageInstalled(label: String, packageName: String): InstalledPlatformCheck {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            InstalledPlatformCheck(
                platformName = label,
                referencePackage = packageName,
                isInstalled = true,
                installedVersionName = info.versionName
            )
        } catch (_: PackageManager.NameNotFoundException) {
            InstalledPlatformCheck(
                platformName = label,
                referencePackage = packageName,
                isInstalled = false,
                installedVersionName = null
            )
        }
    }

    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            val value = getMethod.invoke(null, key, "") as? String
            value?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
