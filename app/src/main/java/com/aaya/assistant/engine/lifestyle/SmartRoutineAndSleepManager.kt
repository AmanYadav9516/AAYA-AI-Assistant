package com.aaya.assistant.engine.lifestyle

import android.content.Context
import android.media.AudioManager
import com.aaya.assistant.data.local.PreferenceManager
import com.aaya.assistant.engine.device.BatteryIntelligenceEngine
import com.aaya.assistant.engine.router.DeviceController

object SmartRoutineAndSleepManager {

    fun activateClassRoutine(context: Context): String {
        val prefs = PreferenceManager(context)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val deviceController = DeviceController(context)

        if (prefs.activeRoutineMode == "NONE") {
            prefs.prevRingerMode = audioManager.ringerMode
            prefs.prevVipShieldState = prefs.vipShieldEnabled
        }

        prefs.activeRoutineMode = "CLASS"
        prefs.vipShieldEnabled = true
        deviceController.setDoNotDisturb(true)

        return "Class Mode activated. Non-essential notifications are silenced, VIP exceptions remain active. Say 'Class ended' anytime to restore your previous settings."
    }

    fun activateSleepMode(
        context: Context,
        alarmHour: Int? = null,
        alarmMinute: Int? = null
    ): String {
        val prefs = PreferenceManager(context)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val deviceController = DeviceController(context)

        if (prefs.activeRoutineMode == "NONE") {
            prefs.prevRingerMode = audioManager.ringerMode
            prefs.prevVipShieldState = prefs.vipShieldEnabled
        }

        prefs.activeRoutineMode = "SLEEP"
        prefs.vipShieldEnabled = true
        deviceController.setDoNotDisturb(true)

        val batteryInfo = BatteryIntelligenceEngine.getLiveBatteryInfo(context)
        val batteryNote = if (batteryInfo.levelPct in 1..24 && !batteryInfo.isCharging) {
            " Also, your battery is at ${batteryInfo.levelPct}% and unplugged — please connect your charger so you don't miss your morning alarm."
        } else {
            ""
        }

        val alarmNote = if (alarmHour != null && alarmMinute != null) {
            deviceController.setAlarm(alarmHour, alarmMinute, "AAYA Wake Up")
            val formatted = String.format("%02d:%02d", alarmHour, alarmMinute)
            " Morning alarm set for $formatted."
        } else {
            ""
        }

        return "Good night ${prefs.userName}. Sleep Mode is active — distractions are silenced while emergency callers and VIPs can still reach you.$alarmNote$batteryNote"
    }

    fun restorePreviousState(context: Context): String {
        val prefs = PreferenceManager(context)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val deviceController = DeviceController(context)

        val prevMode = prefs.activeRoutineMode
        deviceController.setDoNotDisturb(false)
        prefs.vipShieldEnabled = prefs.prevVipShieldState

        if (prefs.prevRingerMode in 0..2) {
            try {
                audioManager.ringerMode = prefs.prevRingerMode
            } catch (_: SecurityException) {}
        }

        prefs.activeRoutineMode = "NONE"
        prefs.prevRingerMode = -1

        return when (prevMode) {
            "CLASS" -> "Class Mode ended. Your previous sound and notification settings have been restored."
            "SLEEP" -> "Good morning ${prefs.userName}! Sleep Mode ended and your previous sound settings are restored."
            else -> "Previous sound and notification settings restored."
        }
    }
}
