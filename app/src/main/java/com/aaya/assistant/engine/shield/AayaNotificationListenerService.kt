package com.aaya.assistant.engine.shield

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.aaya.assistant.data.local.AayaDatabase
import com.aaya.assistant.data.local.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AayaNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val TAG = "AayaNotifShield"

        private val OTP_KEYWORDS = listOf(
            "otp", "one time password", "one-time password", "verification code",
            "security code", "login code", "passcode", "auth code", "confirm code",
            "is your code", "code is", "use code", "pin is"
        )

        private val EMERGENCY_KEYWORDS = listOf(
            "urgent", "emergency", "hospital", "accident", "ambulance",
            "jaldi", "help me", "call back now", "call immediately", "sos", "critical"
        )

        private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
        private val SMS_PACKAGES = setOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging"
        )
        private val SYSTEM_IGNORED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.aaya.assistant"
        )

        // Matches 4 to 8 digit codes not prefixed by currency symbols
        private val OTP_DIGIT_REGEX = Regex("(?<![₹$€£.\\d])\\b(\\d{4,8})\\b(?![.\\d])")
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        OtpAndVipShieldManager.attachService(this)
        Log.d(TAG, "AAYA Notification Shield connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        OtpAndVipShieldManager.attachService(null)
    }

    override fun onDestroy() {
        super.onDestroy()
        OtpAndVipShieldManager.attachService(null)
        serviceScope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (SYSTEM_IGNORED_PACKAGES.contains(pkg)) return
        if ((sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?: ""

        if (title.isBlank() && text.isBlank()) return

        val prefs = PreferenceManager(applicationContext)
        val combinedLower = "$title $text".lowercase()
        val appLabel = getAppLabel(pkg)

        // 1. Smart OTP Detection (100% On-Device, Zero Cloud Storage)
        if (prefs.isOtpReaderEnabled && isLikelyOtp(combinedLower)) {
            val match = OTP_DIGIT_REGEX.find("$title $text")
            val code = match?.groupValues?.getOrNull(1)
            if (code != null) {
                val record = OtpRecord(
                    code = code,
                    senderOrApp = if (title.isNotBlank()) "$title ($appLabel)" else appLabel,
                    packageName = pkg,
                    notificationKey = sbn.key
                )
                OtpAndVipShieldManager.recordOtp(record)

                if (prefs.autoClearOtpEnabled) {
                    val notifKey = sbn.key
                    serviceScope.launch {
                        delay(120_000L) // Auto-clear after 2 minutes
                        OtpAndVipShieldManager.cancelNotificationByKey(notifKey)
                    }
                }
                return
            }
        }

        // 2. VIP Notification Manager & Local Digest Logging
        serviceScope.launch {
            try {
                val db = AayaDatabase.getInstance(applicationContext)
                val vips = db.aayaDao().getAllVipContacts().first()

                val matchedVip = vips.firstOrNull { vip ->
                    title.contains(vip.name, ignoreCase = true) ||
                        title.contains(vip.relationship, ignoreCase = true) ||
                        (vip.phoneNumber.length >= 6 && title.replace("[^0-9]".toRegex(), "")
                            .endsWith(vip.phoneNumber.takeLast(6)))
                }

                val isWhatsApp = WHATSAPP_PACKAGES.contains(pkg)
                val isSms = SMS_PACKAGES.contains(pkg)
                val isUrgent = prefs.emergencyKeywordBypassEnabled &&
                    EMERGENCY_KEYWORDS.any { combinedLower.contains(it) }

                val category = when {
                    matchedVip != null -> "VIP"
                    isUrgent -> "URGENT"
                    title.contains("group", ignoreCase = true) || text.contains(":") -> "GROUP"
                    combinedLower.contains("off") || combinedLower.contains("sale") ||
                        combinedLower.contains("discount") || combinedLower.contains("offer") -> "PROMO"
                    else -> "GENERAL"
                }

                // Store into local Notification Digest for "AAYA, tell me what I missed"
                OtpAndVipShieldManager.addToDigest(
                    DigestNotification(
                        id = sbn.key,
                        appName = appLabel,
                        packageName = pkg,
                        title = title,
                        text = text,
                        category = category
                    )
                )

                if (matchedVip != null) {
                    val channelAllowed = when {
                        isWhatsApp -> matchedVip.allowWhatsApp && prefs.vipWhatsAppAllowed
                        isSms -> matchedVip.allowSms && prefs.vipSmsAllowed
                        else -> true
                    }

                    if (channelAllowed) {
                        OtpAndVipShieldManager.triggerVipVibration(
                            applicationContext,
                            matchedVip.vibrationPattern
                        )
                    } else if (prefs.vipShieldEnabled) {
                        cancelNotification(sbn.key)
                    }
                    return@launch
                }

                if (isUrgent) {
                    OtpAndVipShieldManager.triggerVipVibration(applicationContext, "URGENT")
                    return@launch
                }

                // If VIP Shield is active, silence non-VIP & non-urgent notifications
                if (prefs.vipShieldEnabled) {
                    val userName = prefs.userName.lowercase()
                    val isDirectMention = userName.isNotBlank() && combinedLower.contains("@$userName")
                    if (!isDirectMention) {
                        cancelNotification(sbn.key)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error evaluating notification shield", e)
            }
        }
    }

    private fun isLikelyOtp(lowerText: String): Boolean {
        return OTP_KEYWORDS.any { lowerText.contains(it) }
    }

    private fun getAppLabel(packageName: String): String {
        return try {
            val ai = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName.substringAfterLast('.')
        }
    }
}
