package com.example.util

import android.content.Context
import android.os.Build
import com.example.data.model.DeviceInfo
import java.util.UUID

object DeviceInfoHelper {
    private const val PREFS_NAME = "kasirku_device_prefs"
    private const val KEY_DEVICE_ID = "device_id"

    fun getOrCreateDeviceId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank() && existing.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
            return existing
        }
        val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun collectDeviceInfo(context: Context): DeviceInfo {
        val manufacturerRaw = Build.MANUFACTURER.orEmpty().trim()
        val manufacturer = if (manufacturerRaw.isBlank()) {
            "Android"
        } else {
            manufacturerRaw.replaceFirstChar { it.uppercase() }
        }
        val model = Build.MODEL.orEmpty().trim().ifBlank { "Device" }
        val deviceName = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model"
        }
        val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
        val deviceType = if (isTablet) "Tablet" else "Handphone"
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" }
        val sdkInt = Build.VERSION.SDK_INT.toLong().coerceAtLeast(1L)
        val osVersion = "Android $release (API $sdkInt)"
        val appVersion = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        }.getOrDefault("1.0")

        return DeviceInfo(
            deviceName = deviceName.take(150),
            deviceType = deviceType,
            manufacturer = manufacturer.take(80),
            model = model.take(100),
            osName = "Android",
            osVersion = osVersion.take(80),
            sdkInt = sdkInt,
            appVersion = appVersion.take(40),
            lastSeenEpochMillis = System.currentTimeMillis()
        )
    }
}
