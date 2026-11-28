package com.aaya.assistant.engine.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.aaya.assistant.AayaApplication
import com.aaya.assistant.data.local.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BatteryIntelState(
    val levelPct: Int = 100,
    val isCharging: Boolean = false,
    val drainRatePerHour: Float = 0f,
    val isFastDrainWarning: Boolean = false,
    val statusSummary: String = "Optimal"
)

object BatteryIntelligenceEngine {

    private val _state = MutableStateFlow(BatteryIntelState())
    val state: StateFlow<BatteryIntelState> = _state.asStateFlow()

    private var anchorLevel: Int = -1
    private var anchorTimeMs: Long = 0L

    private var lastThresholdAlertMs = 0L
    private var lastHealthAlertMs = 0L
    private var lastFastDrainAlertMs = 0L

    fun getLiveBatteryInfo(context: Context): BatteryIntelState {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (level >= 0 && scale > 0) {
                val pct = (level * 100f / scale).toInt()
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                return evaluateSample(context, pct, charging, notify = false)
            }
        }
        return _state.value
    }

    fun evaluateSample(
        context: Context,
        levelPct: Int,
        isCharging: Boolean,
        notify: Boolean = true
    ): BatteryIntelState {
        val prefs = PreferenceManager(context)
        val now = System.currentTimeMillis()
        val userName = prefs.userName.ifBlank { "there" }

        var drainRate = 0f
        var fastDrain = false

        if (isCharging) {
            anchorLevel = levelPct
            anchorTimeMs = now
        } else {
            if (anchorLevel == -1 || levelPct > anchorLevel) {
                anchorLevel = levelPct
                anchorTimeMs = now
            } else {
                val drop = anchorLevel - levelPct
                val elapsedMin = (now - anchorTimeMs) / 60_000f
                if (drop >= 3 && elapsedMin >= 2f) {
                    drainRate = (drop / elapsedMin) * 60f
                    if (drainRate > 18f) {
                        fastDrain = true
                    }
                }
            }
        }

        val summary = when {
            isCharging && levelPct >= 100 -> "Fully Charged"
            isCharging && levelPct >= 85 -> "Charging (85%+ Healthy Cap)"
            isCharging -> "Charging"
            fastDrain -> "Fast Drain (${drainRate.toInt()}%/hr)"
            levelPct <= prefs.batteryAlertThreshold -> "Low Battery ($levelPct%)"
            else -> "Optimal"
        }

        val updated = BatteryIntelState(
            levelPct = levelPct,
            isCharging = isCharging,
            drainRatePerHour = drainRate,
            isFastDrainWarning = fastDrain,
            statusSummary = summary
        )
        _state.value = updated

        if (!notify) return updated

        // 1. Custom Threshold Low Alert
        if (!isCharging && levelPct <= prefs.batteryAlertThreshold) {
            if (now - lastThresholdAlertMs > 30 * 60 * 1000L) {
                lastThresholdAlertMs = now
                AayaApplication.instance.showSystemNotification(
                    "🔋 Battery Reached $levelPct%",
                    "Hey $userName, battery reached your ${prefs.batteryAlertThreshold}% threshold. Plug in or enable Battery Saver."
                )
            }
        }

        // 2. 85% Battery Health Alert / 100% Full Alert
        if (isCharging && prefs.batteryHealthAlertEnabled && levelPct in 85..99) {
            if (now - lastHealthAlertMs > 45 * 60 * 1000L) {
                lastHealthAlertMs = now
                AayaApplication.instance.showSystemNotification(
                    "⚡ 85% Battery Health Target",
                    "Hey $userName, battery is at $levelPct%. Unplugging now extends long-term battery health."
                )
            }
        } else if (isCharging && levelPct >= 100) {
            if (now - lastHealthAlertMs > 30 * 60 * 1000L) {
                lastHealthAlertMs = now
                AayaApplication.instance.showSystemNotification(
                    "🔋 Battery 100% Full",
                    "Hey $userName, your phone is 100% charged! Please unplug the charger."
                )
            }
        }

        // 3. Fast Drain Alert
        if (fastDrain && prefs.fastDrainAlertEnabled) {
            if (now - lastFastDrainAlertMs > 25 * 60 * 1000L) {
                lastFastDrainAlertMs = now
                AayaApplication.instance.showSystemNotification(
                    "🔥 Unusual Battery Drain",
                    "Battery is draining at ~${drainRate.toInt()}%/hr. Run AAYA 1-Tap Booster to hibernate background apps."
                )
            }
        }

        return updated
    }
}
