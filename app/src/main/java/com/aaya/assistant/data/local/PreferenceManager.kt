package com.aaya.assistant.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

class PreferenceManager(context: Context) {

    private val securePrefs: SharedPreferences = try {
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            "aaya_secure_prefs",
            masterKeyAlias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (t: Throwable) {
        // Fallback for older test environments or devices with Keystore exceptions
        context.getSharedPreferences("aaya_standard_prefs", Context.MODE_PRIVATE)
    }

    var apiKey: String
        get() = securePrefs.getString(KEY_API_KEY, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    var assistantName: String
        get() = securePrefs.getString(KEY_ASSISTANT_NAME, "AAYA") ?: "AAYA"
        set(value) = securePrefs.edit().putString(KEY_ASSISTANT_NAME, value).apply()

    var isShakeEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_SHAKE_ENABLED, true)
        set(value) = securePrefs.edit().putBoolean(KEY_SHAKE_ENABLED, value).apply()

    var shakeSensitivity: Float
        get() = securePrefs.getFloat(KEY_SHAKE_SENSITIVITY, 13.0f)
        set(value) = securePrefs.edit().putFloat(KEY_SHAKE_SENSITIVITY, value).apply()

    var isAutoSleepEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_AUTO_SLEEP, true)
        set(value) = securePrefs.edit().putBoolean(KEY_AUTO_SLEEP, value).apply()

    var isDrivingModeAuto: Boolean
        get() = securePrefs.getBoolean(KEY_DRIVING_AUTO, true)
        set(value) = securePrefs.edit().putBoolean(KEY_DRIVING_AUTO, value).apply()

    var totalApiRequests: Int
        get() = securePrefs.getInt(KEY_TOTAL_API_REQUESTS, 0)
        set(value) = securePrefs.edit().putInt(KEY_TOTAL_API_REQUESTS, value).apply()

    var successfulApiRequests: Int
        get() = securePrefs.getInt(KEY_SUCCESS_API_REQUESTS, 0)
        set(value) = securePrefs.edit().putInt(KEY_SUCCESS_API_REQUESTS, value).apply()

    var lastApiLatencyMs: Long
        get() = securePrefs.getLong(KEY_LAST_LATENCY_MS, 0L)
        set(value) = securePrefs.edit().putLong(KEY_LAST_LATENCY_MS, value).apply()

    var lastApiError: String?
        get() = securePrefs.getString(KEY_LAST_ERROR, null)
        set(value) = securePrefs.edit().putString(KEY_LAST_ERROR, value).apply()

    var userName: String
        get() = securePrefs.getString(KEY_USER_NAME, "Manish") ?: "Manish"
        set(value) = securePrefs.edit().putString(KEY_USER_NAME, value.trim()).apply()

    var voicePitch: Float
        get() = securePrefs.getFloat(KEY_VOICE_PITCH, 1.0f)
        set(value) = securePrefs.edit().putFloat(KEY_VOICE_PITCH, value).apply()

    var voiceSpeed: Float
        get() = securePrefs.getFloat(KEY_VOICE_SPEED, 1.0f)
        set(value) = securePrefs.edit().putFloat(KEY_VOICE_SPEED, value).apply()

    var voicePreset: String
        get() = securePrefs.getString(KEY_VOICE_PRESET, "FEMALE") ?: "FEMALE"
        set(value) = securePrefs.edit().putString(KEY_VOICE_PRESET, value).apply()

    var aiProvider: String
        get() = securePrefs.getString(KEY_AI_PROVIDER, "GEMINI") ?: "GEMINI"
        set(value) = securePrefs.edit().putString(KEY_AI_PROVIDER, value).apply()

    var openRouterApiKey: String
        get() = securePrefs.getString(KEY_OPENROUTER_KEY, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_OPENROUTER_KEY, value.trim()).apply()

    var isWaterReminderEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_WATER_REMINDER, true)
        set(value) = securePrefs.edit().putBoolean(KEY_WATER_REMINDER, value).apply()

    var isInitialSetupDone: Boolean
        get() = securePrefs.getBoolean(KEY_INITIAL_SETUP_DONE, false)
        set(value) = securePrefs.edit().putBoolean(KEY_INITIAL_SETUP_DONE, value).apply()

    var isWakeWordEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_WAKE_WORD_ENABLED, true)
        set(value) = securePrefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    var isDrivingCallAnnounceEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_DRIVING_CALL_ANNOUNCE, true)
        set(value) = securePrefs.edit().putBoolean(KEY_DRIVING_CALL_ANNOUNCE, value).apply()

    var isAutoAnswerSpeakerEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_AUTO_ANSWER_SPEAKER, false)
        set(value) = securePrefs.edit().putBoolean(KEY_AUTO_ANSWER_SPEAKER, value).apply()

    var selectedLanguage: String
        get() = securePrefs.getString(KEY_SELECTED_LANGUAGE, "HINGLISH") ?: "HINGLISH"
        set(value) = securePrefs.edit().putString(KEY_SELECTED_LANGUAGE, value).apply()

    var officeLatitude: Float
        get() = securePrefs.getFloat(KEY_OFFICE_LAT, 0.0f)
        set(value) = securePrefs.edit().putFloat(KEY_OFFICE_LAT, value).apply()

    var officeLongitude: Float
        get() = securePrefs.getFloat(KEY_OFFICE_LNG, 0.0f)
        set(value) = securePrefs.edit().putFloat(KEY_OFFICE_LNG, value).apply()

    var emergencyContactPhone: String
        get() = securePrefs.getString(KEY_EMERGENCY_PHONE, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_EMERGENCY_PHONE, value.trim()).apply()

    var emergencyContactName: String
        get() = securePrefs.getString(KEY_EMERGENCY_NAME, "Mummy") ?: "Mummy"
        set(value) = securePrefs.edit().putString(KEY_EMERGENCY_NAME, value.trim()).apply()

    var instagramDailyLimitMinutes: Int
        get() = securePrefs.getInt(KEY_INSTA_LIMIT, 60)
        set(value) = securePrefs.edit().putInt(KEY_INSTA_LIMIT, value).apply()

    var isVolumeWakeEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_VOLUME_WAKE, false)
        set(value) = securePrefs.edit().putBoolean(KEY_VOLUME_WAKE, value).apply()

    var isNotificationWakeEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_NOTIFICATION_WAKE, true)
        set(value) = securePrefs.edit().putBoolean(KEY_NOTIFICATION_WAKE, value).apply()

    var isTileWakeEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_TILE_WAKE, true)
        set(value) = securePrefs.edit().putBoolean(KEY_TILE_WAKE, value).apply()

    var isBluetoothWakeEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_BLUETOOTH_WAKE, true)
        set(value) = securePrefs.edit().putBoolean(KEY_BLUETOOTH_WAKE, value).apply()

    var isLoggedIn: Boolean
        get() = securePrefs.getBoolean(KEY_IS_LOGGED_IN, false)
        set(value) = securePrefs.edit().putBoolean(KEY_IS_LOGGED_IN, value).apply()

    var isGuestUser: Boolean
        get() = securePrefs.getBoolean(KEY_IS_GUEST, false)
        set(value) = securePrefs.edit().putBoolean(KEY_IS_GUEST, value).apply()

    var userEmail: String
        get() = securePrefs.getString(KEY_USER_EMAIL, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_USER_EMAIL, value).apply()

    var userPhotoUrl: String
        get() = securePrefs.getString(KEY_USER_PHOTO, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_USER_PHOTO, value).apply()

    var userUid: String
        get() = securePrefs.getString(KEY_USER_UID, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_USER_UID, value).apply()

    var isUserBlocked: Boolean
        get() = securePrefs.getBoolean(KEY_IS_BLOCKED, false)
        set(value) = securePrefs.edit().putBoolean(KEY_IS_BLOCKED, value).apply()

    var userBlockedReason: String
        get() = securePrefs.getString(KEY_BLOCKED_REASON, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_BLOCKED_REASON, value).apply()

    var userAge: String
        get() = securePrefs.getString(KEY_USER_AGE, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_USER_AGE, value.trim()).apply()

    var userDob: String
        get() = securePrefs.getString(KEY_USER_DOB, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_USER_DOB, value.trim()).apply()

    var userLocation: String
        get() = securePrefs.getString(KEY_USER_LOCATION, "") ?: ""
        set(value) = securePrefs.edit().putString(KEY_USER_LOCATION, value.trim()).apply()

    var hasAcceptedAgreement: Boolean
        get() = securePrefs.getBoolean(KEY_HAS_ACCEPTED_AGREEMENT, false)
        set(value) = securePrefs.edit().putBoolean(KEY_HAS_ACCEPTED_AGREEMENT, value).apply()

    // Phase 1: Smart OTP & VIP Shield Settings
    var isOtpReaderEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_OTP_READER_ENABLED, true)
        set(value) = securePrefs.edit().putBoolean(KEY_OTP_READER_ENABLED, value).apply()

    var autoClearOtpEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_AUTO_CLEAR_OTP, false)
        set(value) = securePrefs.edit().putBoolean(KEY_AUTO_CLEAR_OTP, value).apply()

    var vipShieldEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_VIP_SHIELD_ENABLED, false)
        set(value) = securePrefs.edit().putBoolean(KEY_VIP_SHIELD_ENABLED, value).apply()

    var emergencyKeywordBypassEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_EMERGENCY_KEYWORD_BYPASS, true)
        set(value) = securePrefs.edit().putBoolean(KEY_EMERGENCY_KEYWORD_BYPASS, value).apply()

    var vipWhatsAppAllowed: Boolean
        get() = securePrefs.getBoolean(KEY_VIP_WHATSAPP_ALLOWED, true)
        set(value) = securePrefs.edit().putBoolean(KEY_VIP_WHATSAPP_ALLOWED, value).apply()

    var vipSmsAllowed: Boolean
        get() = securePrefs.getBoolean(KEY_VIP_SMS_ALLOWED, true)
        set(value) = securePrefs.edit().putBoolean(KEY_VIP_SMS_ALLOWED, value).apply()

    // Phase 2: Smart Routines, Sleep, Battery & Network Intelligence
    var activeRoutineMode: String
        get() = securePrefs.getString(KEY_ACTIVE_ROUTINE_MODE, "NONE") ?: "NONE"
        set(value) = securePrefs.edit().putString(KEY_ACTIVE_ROUTINE_MODE, value).apply()

    var prevRingerMode: Int
        get() = securePrefs.getInt(KEY_PREV_RINGER_MODE, -1)
        set(value) = securePrefs.edit().putInt(KEY_PREV_RINGER_MODE, value).apply()

    var prevVipShieldState: Boolean
        get() = securePrefs.getBoolean(KEY_PREV_VIP_SHIELD_STATE, false)
        set(value) = securePrefs.edit().putBoolean(KEY_PREV_VIP_SHIELD_STATE, value).apply()

    var batteryAlertThreshold: Int
        get() = securePrefs.getInt(KEY_BATTERY_ALERT_THRESHOLD, 20)
        set(value) = securePrefs.edit().putInt(KEY_BATTERY_ALERT_THRESHOLD, value).apply()

    var batteryHealthAlertEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_BATTERY_HEALTH_ALERT, true)
        set(value) = securePrefs.edit().putBoolean(KEY_BATTERY_HEALTH_ALERT, value).apply()

    var fastDrainAlertEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_FAST_DRAIN_ALERT, true)
        set(value) = securePrefs.edit().putBoolean(KEY_FAST_DRAIN_ALERT, value).apply()

    var networkMonitorEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_NETWORK_MONITOR, true)
        set(value) = securePrefs.edit().putBoolean(KEY_NETWORK_MONITOR, value).apply()

    var networkLocalHistoryEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_NETWORK_LOCAL_HISTORY, false)
        set(value) = securePrefs.edit().putBoolean(KEY_NETWORK_LOCAL_HISTORY, value).apply()

    // Phase 3: Missed Call Assistant
    var missedCallAutoReplyEnabled: Boolean
        get() = securePrefs.getBoolean(KEY_MISSED_CALL_AUTO_REPLY, false)
        set(value) = securePrefs.edit().putBoolean(KEY_MISSED_CALL_AUTO_REPLY, value).apply()

    var missedCallReplyText: String
        get() = securePrefs.getString(
            KEY_MISSED_CALL_REPLY_TEXT,
            "Sorry, I couldn't answer your call. I'll get back to you when I'm available."
        ) ?: "Sorry, I couldn't answer your call. I'll get back to you when I'm available."
        set(value) = securePrefs.edit().putString(KEY_MISSED_CALL_REPLY_TEXT, value).apply()

    companion object {
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_ASSISTANT_NAME = "assistant_name"
        private const val KEY_SHAKE_ENABLED = "shake_enabled"
        private const val KEY_SHAKE_SENSITIVITY = "shake_sensitivity"
        private const val KEY_AUTO_SLEEP = "auto_sleep"
        private const val KEY_DRIVING_AUTO = "driving_auto"
        private const val KEY_TOTAL_API_REQUESTS = "total_api_requests"
        private const val KEY_SUCCESS_API_REQUESTS = "success_api_requests"
        private const val KEY_LAST_LATENCY_MS = "last_latency_ms"
        private const val KEY_LAST_ERROR = "last_error"

        private const val KEY_USER_NAME = "user_name"
        private const val KEY_VOICE_PITCH = "voice_pitch"
        private const val KEY_VOICE_SPEED = "voice_speed"
        private const val KEY_VOICE_PRESET = "voice_preset"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_OPENROUTER_KEY = "openrouter_api_key"
        private const val KEY_WATER_REMINDER = "water_reminder_enabled"

        private const val KEY_INITIAL_SETUP_DONE = "initial_setup_done"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_DRIVING_CALL_ANNOUNCE = "driving_call_announce"
        private const val KEY_AUTO_ANSWER_SPEAKER = "auto_answer_speaker"
        private const val KEY_SELECTED_LANGUAGE = "selected_language"
        private const val KEY_OFFICE_LAT = "office_lat"
        private const val KEY_OFFICE_LNG = "office_lng"
        private const val KEY_EMERGENCY_PHONE = "emergency_phone"
        private const val KEY_EMERGENCY_NAME = "emergency_name"
        private const val KEY_INSTA_LIMIT = "insta_limit_minutes"
        private const val KEY_VOLUME_WAKE = "volume_wake_enabled"
        private const val KEY_NOTIFICATION_WAKE = "notification_wake_enabled"
        private const val KEY_TILE_WAKE = "tile_wake_enabled"
        private const val KEY_BLUETOOTH_WAKE = "bluetooth_wake_enabled"

        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_IS_GUEST = "is_guest_user"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_PHOTO = "user_photo_url"
        private const val KEY_USER_UID = "user_uid"
        private const val KEY_IS_BLOCKED = "is_user_blocked"
        private const val KEY_BLOCKED_REASON = "user_blocked_reason"
        private const val KEY_USER_AGE = "user_age"
        private const val KEY_USER_DOB = "user_dob"
        private const val KEY_USER_LOCATION = "user_location"
        private const val KEY_HAS_ACCEPTED_AGREEMENT = "has_accepted_agreement"
        private const val KEY_OTP_READER_ENABLED = "otp_reader_enabled"
        private const val KEY_AUTO_CLEAR_OTP = "auto_clear_otp"
        private const val KEY_VIP_SHIELD_ENABLED = "vip_shield_enabled"
        private const val KEY_EMERGENCY_KEYWORD_BYPASS = "emergency_keyword_bypass"
        private const val KEY_VIP_WHATSAPP_ALLOWED = "vip_whatsapp_allowed"
        private const val KEY_VIP_SMS_ALLOWED = "vip_sms_allowed"
        private const val KEY_ACTIVE_ROUTINE_MODE = "active_routine_mode"
        private const val KEY_PREV_RINGER_MODE = "prev_ringer_mode"
        private const val KEY_PREV_VIP_SHIELD_STATE = "prev_vip_shield_state"
        private const val KEY_BATTERY_ALERT_THRESHOLD = "battery_alert_threshold"
        private const val KEY_BATTERY_HEALTH_ALERT = "battery_health_alert"
        private const val KEY_FAST_DRAIN_ALERT = "fast_drain_alert"
        private const val KEY_NETWORK_MONITOR = "network_monitor"
        private const val KEY_NETWORK_LOCAL_HISTORY = "network_local_history"
        private const val KEY_MISSED_CALL_AUTO_REPLY = "missed_call_auto_reply"
        private const val KEY_MISSED_CALL_REPLY_TEXT = "missed_call_reply_text"
    }
}
