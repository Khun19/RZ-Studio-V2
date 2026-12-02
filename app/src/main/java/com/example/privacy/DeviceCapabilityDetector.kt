package com.example.privacy

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager

class DeviceCapabilityDetector(private val context: Context) {

    fun detect(): DeviceCapabilities {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)

        val pm = context.packageManager
        val hasLowLatency = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        val hasProAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val hwSampleRate = audioManager
            .getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            ?.toIntOrNull()
            ?: 48000

        val tier = when {
            memInfo.lowMemory || totalRamMb < 4096L -> DeviceCapabilityTier.LOW_RAM_LITE
            totalRamMb >= 7500L && (hasLowLatency || hasProAudio) -> DeviceCapabilityTier.HIGH_PERFORMANCE
            else -> DeviceCapabilityTier.BALANCED
        }

        return DeviceCapabilities(
            tier = tier,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            hasLowLatencyAudio = hasLowLatency,
            hasProAudio = hasProAudio,
            hardwareSampleRateHz = hwSampleRate
        )
    }
}
