package com.aaya.assistant.engine.shield

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OtpRecord(
    val code: String,
    val senderOrApp: String,
    val packageName: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val notificationKey: String? = null
)

data class DigestNotification(
    val id: String,
    val appName: String,
    val packageName: String,
    val title: String,
    val text: String,
    val category: String, // "VIP", "URGENT", "GROUP", "PROMO", "GENERAL"
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * 100% On-Device Privacy Vault for OTPs, VIP Haptics, and Local Notification Digest.
 * Privacy guarantee: OTP codes are NEVER logged to cloud, NEVER stored in Room/disk,
 * and NEVER sent to Gemini AI memory.
 */
object OtpAndVipShieldManager {

    private const val OTP_EXPIRY_MS = 10 * 60 * 1000L // 10 minutes ephemeral TTL
    private const val MAX_DIGEST_ITEMS = 100

    private val _latestOtp = MutableStateFlow<OtpRecord?>(null)
    val latestOtp: StateFlow<OtpRecord?> = _latestOtp.asStateFlow()

    private val _digestItems = MutableStateFlow<List<DigestNotification>>(emptyList())
    val digestItems: StateFlow<List<DigestNotification>> = _digestItems.asStateFlow()

    private var activeServiceRef: AayaNotificationListenerService? = null

    fun attachService(service: AayaNotificationListenerService?) {
        activeServiceRef = service
    }

    fun recordOtp(record: OtpRecord) {
        _latestOtp.value = record
    }

    fun getValidOtp(): OtpRecord? {
        val current = _latestOtp.value ?: return null
        if (System.currentTimeMillis() - current.timestampMs > OTP_EXPIRY_MS) {
            _latestOtp.value = null
            return null
        }
        return current
    }

    fun clearOtpAndNotification() {
        val key = _latestOtp.value?.notificationKey
        _latestOtp.value = null
        if (key != null) {
            try {
                activeServiceRef?.cancelNotification(key)
            } catch (_: Exception) {}
        }
    }

    fun cancelNotificationByKey(key: String?) {
        if (key == null) return
        try {
            activeServiceRef?.cancelNotification(key)
        } catch (_: Exception) {}
    }

    fun addToDigest(item: DigestNotification) {
        val updated = (_digestItems.value + item).takeLast(MAX_DIGEST_ITEMS)
        _digestItems.value = updated
    }

    fun clearDigest() {
        _digestItems.value = emptyList()
    }

    fun isDeviceUnlocked(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return true
        return !km.isKeyguardLocked
    }

    fun isHeadsetConnected(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    fun triggerVipVibration(context: Context, patternType: String) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) return

        val timings = when (patternType.uppercase()) {
            "DOUBLE_PULSE" -> longArrayOf(0, 180, 110, 180)
            "HEARTBEAT" -> longArrayOf(0, 100, 90, 220, 250, 100, 90, 220)
            "STEADY" -> longArrayOf(0, 450)
            "URGENT" -> longArrayOf(0, 200, 80, 200, 80, 200, 80, 350)
            else -> longArrayOf(0, 150, 100, 150)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(timings, -1)
        }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val pkgName = context.packageName
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        if (!TextUtils.isEmpty(flat)) {
            val names = flat.split(":")
            for (name in names) {
                val cn = ComponentName.unflattenFromString(name)
                if (cn != null && TextUtils.equals(pkgName, cn.packageName)) {
                    return true
                }
            }
        }
        return false
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
