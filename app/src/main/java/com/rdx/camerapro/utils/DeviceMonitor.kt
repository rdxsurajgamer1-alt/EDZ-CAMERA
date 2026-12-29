package com.rdx.camerapro.utils

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

data class DeviceStatus(
    val batteryPercent: Int,
    val temperatureCelsius: Float,
    val isOverheating: Boolean
)

class DeviceMonitor(
    private val context: Context,
    private val onUpdate: (DeviceStatus) -> Unit
) {
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = if (level >= 0 && scale > 0) (level * 100f / scale).toInt() else 0
            val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
            val tempC = tempTenths / 10f
            onUpdate(
                DeviceStatus(
                    batteryPercent = pct,
                    temperatureCelsius = tempC,
                    isOverheating = tempC >= 41.0f
                )
            )
        }
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            context.registerReceiver(receiver, filter)
            registered = true
        }
    }

    fun stop() {
        if (registered) {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
            }
            registered = false
        }
    }
}
