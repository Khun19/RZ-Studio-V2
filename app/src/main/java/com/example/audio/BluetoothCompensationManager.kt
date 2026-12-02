package com.example.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors audio output devices via Android AudioDeviceCallback:
 * - Auto-enables live monitoring when wired or USB headphones are connected.
 * - Detects Bluetooth headphones, surfaces latency warning, and supports manual ms compensation.
 * - Blocks live monitoring on bare speaker to prevent acoustic feedback howling.
 */
class BluetoothCompensationManager(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _routeStatus = MutableStateFlow(AudioRouteStatus())
    val routeStatus: StateFlow<AudioRouteStatus> = _routeStatus.asStateFlow()

    private var manualMonitoringPreference: Boolean? = null
    private var currentBluetoothOffsetMs: Int = 140

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshRouteState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshRouteState()
        }
    }

    init {
        refreshRouteState()
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    fun refreshRouteState() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        var detectedType = AudioRouteType.INTERNAL_SPEAKER
        var detectedName = "Internal Speaker"

        for (device in outputs) {
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> {
                    detectedType = AudioRouteType.WIRED_HEADSET
                    detectedName = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Wired Headphones"
                    break
                }
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE -> {
                    detectedType = AudioRouteType.USB_AUDIO
                    detectedName = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB Studio Audio"
                    break
                }
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER -> {
                    detectedType = AudioRouteType.BLUETOOTH_HEADPHONES
                    detectedName = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
                }
            }
        }

        val isSpeaker = detectedType == AudioRouteType.INTERNAL_SPEAKER
        val isWired = detectedType == AudioRouteType.WIRED_HEADSET || detectedType == AudioRouteType.USB_AUDIO
        val isBluetooth = detectedType == AudioRouteType.BLUETOOTH_HEADPHONES

        val monitoring = when {
            isSpeaker -> false // Acoustic feedback guard
            isWired -> manualMonitoringPreference ?: true // Auto-enable on wired headphones
            isBluetooth -> manualMonitoringPreference ?: false
            else -> false
        }

        _routeStatus.value = AudioRouteStatus(
            routeType = detectedType,
            deviceName = detectedName,
            liveMonitoringEnabled = monitoring,
            feedbackGuardBlocked = isSpeaker,
            bluetoothLatencyWarning = isBluetooth,
            bluetoothLatencyMs = if (isBluetooth) currentBluetoothOffsetMs else 0
        )
    }

    fun setLiveMonitoring(enabled: Boolean): Boolean {
        val current = _routeStatus.value
        if (current.feedbackGuardBlocked && enabled) {
            return false // Cannot enable monitoring without headphones
        }
        manualMonitoringPreference = enabled
        _routeStatus.value = current.copy(liveMonitoringEnabled = enabled)
        return true
    }

    fun setBluetoothLatencyCompensationMs(ms: Int) {
        currentBluetoothOffsetMs = ms.coerceIn(0, 350)
        _routeStatus.value = _routeStatus.value.copy(
            bluetoothLatencyMs = if (_routeStatus.value.bluetoothLatencyWarning) currentBluetoothOffsetMs else 0
        )
    }

    fun release() {
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
    }
}
