package app.pistelab.android.ui.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import app.pistelab.android.R
import app.pistelab.android.domain.engine.BatteryGuidanceKey

/**
 * Android-layer utilities for inspecting live battery-optimization / permission status and
 * launching manufacturer-safe settings screens without triggering Play/Lint policy errors.
 */
object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredOnboardingPermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    /**
     * Launches the best available system screen to exempt PisteLab from battery optimization:
     * 1. Direct exemption dialog when `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` is granted.
     * 2. System battery optimization list (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`).
     * 3. App Info (`ACTION_APPLICATION_DETAILS_SETTINGS`) fallback.
     */
    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val hasDirectPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasDirectPerm) {
            val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryLaunch(context, directIntent)) return true
        }

        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryLaunch(context, listIntent)) return true

        return openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryLaunch(context, detailsIntent)
    }

    @StringRes
    fun vendorLabelRes(guidanceKey: BatteryGuidanceKey): Int = when (guidanceKey) {
        BatteryGuidanceKey.XIAOMI -> R.string.onboarding_battery_vendor_xiaomi
        BatteryGuidanceKey.SAMSUNG -> R.string.onboarding_battery_vendor_samsung
        BatteryGuidanceKey.HUAWEI_HONOR -> R.string.onboarding_battery_vendor_huawei
        BatteryGuidanceKey.ONEPLUS_OPPO_REALME -> R.string.onboarding_battery_vendor_oneplus
        BatteryGuidanceKey.VIVO -> R.string.onboarding_battery_vendor_vivo
        BatteryGuidanceKey.GENERIC -> R.string.onboarding_battery_vendor_generic
    }

    @StringRes
    fun guidanceBodyRes(guidanceKey: BatteryGuidanceKey): Int = when (guidanceKey) {
        BatteryGuidanceKey.XIAOMI -> R.string.onboarding_battery_tip_xiaomi
        BatteryGuidanceKey.SAMSUNG -> R.string.onboarding_battery_tip_samsung
        BatteryGuidanceKey.HUAWEI_HONOR -> R.string.onboarding_battery_tip_huawei
        BatteryGuidanceKey.ONEPLUS_OPPO_REALME -> R.string.onboarding_battery_tip_oneplus
        BatteryGuidanceKey.VIVO -> R.string.onboarding_battery_tip_vivo
        BatteryGuidanceKey.GENERIC -> R.string.onboarding_battery_tip_generic
    }

    private fun tryLaunch(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
