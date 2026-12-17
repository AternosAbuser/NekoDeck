package com.noescape.nekodeck.ui.theme

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.noescape.nekodeck.constants.LiquidGlassQuality

internal enum class VisualEffects {
    Tonal,
    Frosted,
    Refractive,
}

internal enum class DevicePerformanceTier {
    LOW,
    BALANCED,
    HIGH,
}

internal val LocalVisualEffects = compositionLocalOf { VisualEffects.Tonal }
internal val LocalDevicePerformanceTier = compositionLocalOf { DevicePerformanceTier.BALANCED }
internal val LocalContourGlowEnabled = compositionLocalOf { true }
internal val LocalPowerSaveMode = compositionLocalOf { false }

internal fun shouldAnimateContourGlow(
    contourGlowEnabled: Boolean,
    animationsDisabled: Boolean,
    powerSaveMode: Boolean,
    tier: DevicePerformanceTier,
): Boolean =
    contourGlowEnabled &&
        !animationsDisabled &&
        !powerSaveMode &&
        tier != DevicePerformanceTier.LOW

@Composable
internal fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current.applicationContext
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    var enabled by remember(powerManager) { mutableStateOf(powerManager?.isPowerSaveMode == true) }
    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                enabled = powerManager?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        enabled = powerManager?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return enabled
}

@Composable
internal fun rememberThermalThrottled(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val context = LocalContext.current.applicationContext
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    var throttled by remember(powerManager) {
        mutableStateOf(
            (powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >=
                PowerManager.THERMAL_STATUS_MODERATE,
        )
    }
    DisposableEffect(powerManager) {
        if (powerManager == null) return@DisposableEffect onDispose {}
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            throttled = status >= PowerManager.THERMAL_STATUS_MODERATE
        }
        powerManager.addThermalStatusListener(listener)
        onDispose {
            runCatching { powerManager.removeThermalStatusListener(listener) }
        }
    }
    return throttled
}

@Composable
internal fun rememberDevicePerformanceTier(): DevicePerformanceTier {
    val context = LocalContext.current.applicationContext
    return remember(context) { detectDevicePerformanceTier(context) }
}

internal fun detectDevicePerformanceTier(context: Context): DevicePerformanceTier {
    val activityManager = context.getSystemService(ActivityManager::class.java)
    if (activityManager?.isLowRamDevice == true) {
        return DevicePerformanceTier.LOW
    }

    val memoryInfo = ActivityManager.MemoryInfo()
    activityManager?.getMemoryInfo(memoryInfo)
    val totalRamGb = memoryInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
    if (totalRamGb in 0.1..4.2) {
        return DevicePerformanceTier.LOW
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return DevicePerformanceTier.LOW
    }

    val socModel =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty().uppercase()
        } else {
            ""
        }
    val hardware = Build.HARDWARE.orEmpty().uppercase()
    val board = Build.BOARD.orEmpty().uppercase()
    val chipSignature = "$socModel $hardware $board"

    // Flagship-class GPUs capable of sustained 60/120fps AGSL refractive shaders
    val isFlagshipSoC =
        chipSignature.contains("SM8") || // Snapdragon 8 Gen 1/2/3/Elite (SM8450/8550/8650/8750)
            chipSignature.contains("SM87") ||
            chipSignature.contains("SM86") ||
            chipSignature.contains("SM85") ||
            chipSignature.contains("SM84") ||
            chipSignature.contains("MT69") || // Dimensity 9000/9200/9300/9400
            chipSignature.contains("TENSOR G4") ||
            chipSignature.contains("TENSOR G5") ||
            chipSignature.contains("S5E99") // Exynos 2200/2400/2500

    if (isFlagshipSoC && totalRamGb >= 7.5) {
        return DevicePerformanceTier.HIGH
    }

    // Mid-range SoCs (e.g., Snapdragon 6 Gen 4 / 6xx / 7s, Dimensity 6xxx/7xxx, Helio)
    // Benefit hugely from Optical / light Frosted glass instead of full AGSL refraction.
    val isEntrySoC =
        chipSignature.contains("SM4") || // Snapdragon 4xx / 4 Gen
            chipSignature.contains("HELIO") ||
            chipSignature.contains("MT67") ||
            chipSignature.contains("UNISOC") ||
            chipSignature.contains("SC98")

    return if (isEntrySoC) DevicePerformanceTier.LOW else DevicePerformanceTier.BALANCED
}

internal fun visualEffectsFor(
    sdk: Int,
    lightweight: Boolean,
    disableBlur: Boolean,
    tier: DevicePerformanceTier = DevicePerformanceTier.BALANCED,
    quality: LiquidGlassQuality = LiquidGlassQuality.AUTO,
    thermallyThrottled: Boolean = false,
): VisualEffects {
    if (lightweight || disableBlur || sdk < Build.VERSION_CODES.S) {
        return VisualEffects.Tonal
    }

    return when (quality) {
        LiquidGlassQuality.OPTICAL -> VisualEffects.Tonal
        LiquidGlassQuality.FROSTED -> VisualEffects.Frosted
        LiquidGlassQuality.REFRACTIVE ->
            if (sdk >= Build.VERSION_CODES.TIRAMISU) {
                VisualEffects.Refractive
            } else {
                VisualEffects.Frosted
            }
        LiquidGlassQuality.AUTO -> {
            if (thermallyThrottled) {
                VisualEffects.Tonal
            } else {
                when (tier) {
                    DevicePerformanceTier.LOW -> VisualEffects.Tonal
                    // Balanced SoCs (e.g. Snapdragon 6 Gen 4) use lightweight Frosted live glass
                    // so floating bars remain genuinely translucent & blurred at smooth frame rates.
                    DevicePerformanceTier.BALANCED -> VisualEffects.Frosted
                    DevicePerformanceTier.HIGH ->
                        if (sdk >= Build.VERSION_CODES.TIRAMISU) {
                            VisualEffects.Refractive
                        } else {
                            VisualEffects.Frosted
                        }
                }
            }
        }
    }
}
