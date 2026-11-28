package com.aaya.assistant.engine.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.aaya.assistant.AayaApplication
import com.aaya.assistant.engine.shield.DigestNotification
import com.aaya.assistant.engine.shield.OtpAndVipShieldManager
import java.util.concurrent.ConcurrentHashMap

class CallStateReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        val app = context.applicationContext as? AayaApplication ?: return
        val prefs = app.preferenceManager
        val tts = app.ttsManager

        when (stateStr) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                wasRinging = true
                wasOffhook = false
                if (!incomingNumber.isNullOrBlank()) {
                    lastRingingNumber = incomingNumber
                }

                if (prefs.isDrivingCallAnnounceEnabled) {
                    val callerName = getContactName(context, incomingNumber) ?: "Unknown Caller"
                    val announcement = if (callerName != "Unknown Caller") {
                        "$callerName is calling. Say 'Uthao' or press answer."
                    } else {
                        "Call from an unknown number. Say 'Uthao' to answer."
                    }

                    Handler(Looper.getMainLooper()).postDelayed({
                        tts.speak(announcement)
                    }, 800)

                    if (prefs.isAutoAnswerSpeakerEnabled) {
                        Handler(Looper.getMainLooper()).postDelayed({
                            answerOnSpeakerphone(context)
                        }, 2500)
                    }
                }
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                wasOffhook = true
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (wasRinging && !wasOffhook) {
                    val number = lastRingingNumber
                    val callerLabel = getContactName(context, number) ?: number ?: "Unknown Caller"
                    OtpAndVipShieldManager.addToDigest(
                        DigestNotification(
                            id = "missed_${System.currentTimeMillis()}",
                            appName = "Phone",
                            packageName = "com.android.dialer",
                            title = "Missed Call: $callerLabel",
                            text = number ?: "Private Number",
                            category = "MISSED_CALL"
                        )
                    )

                    if (prefs.missedCallAutoReplyEnabled && !number.isNullOrBlank()) {
                        sendAutoReplyIfEligible(context, number, prefs.missedCallReplyText)
                    }
                }
                wasRinging = false
                wasOffhook = false
                lastRingingNumber = null
            }
        }
    }

    private fun sendAutoReplyIfEligible(context: Context, phoneNumber: String, replyText: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val clean = phoneNumber.replace("[^0-9+]".toRegex(), "")
        if (clean.length < 7) return

        val now = System.currentTimeMillis()
        val lastSent = recentAutoReplies[clean] ?: 0L
        if (now - lastSent < AUTO_REPLY_COOLDOWN_MS) return // Anti-duplicate guard

        recentAutoReplies[clean] = now
        try {
            val smsManager = context.getSystemService(SmsManager::class.java)
                ?: @Suppress("DEPRECATION") SmsManager.getDefault()
            smsManager.sendTextMessage(clean, null, replyText, null, null)
        } catch (_: Exception) {}
    }

    private fun getContactName(context: Context, phoneNumber: String?): String? {
        if (phoneNumber.isNullOrBlank()) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber))
        val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)

        return try {
            val cursor: Cursor? = context.contentResolver.query(uri, projection, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    it.getString(it.getColumnIndexOrThrow(ContactsContract.PhoneLookup.DISPLAY_NAME))
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private var wasRinging = false
        private var wasOffhook = false
        private var lastRingingNumber: String? = null
        private val recentAutoReplies = ConcurrentHashMap<String, Long>()
        private const val AUTO_REPLY_COOLDOWN_MS = 30 * 60 * 1000L

        @SuppressLint("MissingPermission")
        fun answerOnSpeakerphone(context: Context): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    telecomManager.acceptRingingCall()

                    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    Handler(Looper.getMainLooper()).postDelayed({
                        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                        audioManager.isSpeakerphoneOn = true
                    }, 500)
                    true
                } else {
                    false
                }
            } catch (e: Exception) {
                false
            }
        }
    }
}
