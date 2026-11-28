package com.aaya.assistant.engine.router

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.aaya.assistant.data.local.AayaDatabase
import com.aaya.assistant.data.local.PreferenceManager
import com.aaya.assistant.data.local.QuoteLibrary
import com.aaya.assistant.data.model.AuditLogItem
import com.aaya.assistant.data.model.ExpenseItem
import com.aaya.assistant.data.model.MemoryItem
import com.aaya.assistant.data.model.NoteItem
import com.aaya.assistant.data.model.ScheduledTask
import com.aaya.assistant.data.remote.FunctionCallRequest
import com.aaya.assistant.data.remote.GeminiClient
import com.aaya.assistant.data.remote.GeminiResult
import com.aaya.assistant.engine.audio.TextToSpeechManager
import com.aaya.assistant.engine.contacts.MultilingualContactMatcher
import com.aaya.assistant.engine.festival.FestivalManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

data class ExecutionResult(
    val speechResponse: String,
    val actionSummary: String? = null,
    val handledLocally: Boolean = false,
    val requiresFollowupAnswer: Boolean = false
)

class CommandRouter(
    private val context: Context,
    private val ttsManager: TextToSpeechManager,
    private val geminiClient: GeminiClient,
    private val contactMatcher: MultilingualContactMatcher
) {
    private val deviceController = DeviceController(context)
    private val db = AayaDatabase.getInstance(context)
    private val prefs = PreferenceManager(context)
    private val usagePoliceManager = com.aaya.assistant.engine.wellness.UsagePoliceManager(context)

    sealed class PendingAction {
        data class ConfirmCall(val contactName: String, val phoneNumber: String) : PendingAction()
        data class DisambiguateCall(val candidates: List<Pair<String, String>>) : PendingAction()
    }

    private var activePendingAction: PendingAction? = null

    fun hasPendingClarification(): Boolean = activePendingAction != null
    fun clearPendingClarification() { activePendingAction = null }

    suspend fun routeAndExecute(rawSpokenText: String): ExecutionResult = withContext(Dispatchers.IO) {
        val query = rawSpokenText.trim()
        if (query.isBlank()) {
            return@withContext ExecutionResult("I am listening. How can I help you?", "Idle", handledLocally = true)
        }

        // Multi-Command Queue / Chained Execution (e.g. "Set reminder for 5 min AND call Mom")
        val conjunctionRegex = "(?i)\\s+(?:and\\s+then|and\\s+after|and|aur|phir|ke\\s+baad|then)\\s+".toRegex()
        if (query.contains(conjunctionRegex)) {
            val subCommands = query.split(conjunctionRegex).map { it.trim() }.filter { it.isNotBlank() }
            if (subCommands.size > 1) {
                val results = mutableListOf<ExecutionResult>()
                for (sub in subCommands) {
                    val res = executeSingleRoute(sub)
                    results.add(res)
                    delay(400)
                }
                val combinedSpeech = results.joinToString(". ") { it.speechResponse }
                val combinedSummary = results.mapNotNull { it.actionSummary }.filter { it.isNotBlank() }.joinToString(" + ")
                return@withContext ExecutionResult(combinedSpeech, combinedSummary, handledLocally = true)
            }
        }

        return@withContext executeSingleRoute(query)
    }

    private suspend fun executeSingleRoute(query: String): ExecutionResult = withContext(Dispatchers.IO) {
        val lower = query.lowercase()

        // -1. Check Active Pending Clarification (Disambiguate Call or Confirm Action)
        activePendingAction?.let { pending ->
            when (pending) {
                is PendingAction.DisambiguateCall -> {
                    val q = lower.trim()
                    val selectedIndex = when {
                        q.contains("first") || q.contains("pehla") || q.contains("1") || q.contains("one") -> 0
                        q.contains("second") || q.contains("dusra") || q.contains("2") || q.contains("two") -> 1
                        q.contains("third") || q.contains("teesra") || q.contains("3") || q.contains("three") -> 2
                        q.contains("fourth") || q.contains("chautha") || q.contains("4") || q.contains("four") -> 3
                        else -> {
                            pending.candidates.indexOfFirst { candidate ->
                                q.contains(candidate.first.lowercase()) || candidate.first.lowercase().contains(q)
                            }
                        }
                    }

                    if (selectedIndex in pending.candidates.indices) {
                        val chosen = pending.candidates[selectedIndex]
                        activePendingAction = null
                        val msg = "Calling ${chosen.first}."
                        speak(msg)
                        deviceController.placeCall(chosen.second)
                        logAudit("CALL", "Placed call to ${chosen.first}")
                        return@withContext ExecutionResult(msg, "Call -> ${chosen.first}", handledLocally = true)
                    } else if (q.contains("cancel") || q.contains("nahi") || q.contains("no") || q.contains("stop") || q.contains("mat")) {
                        activePendingAction = null
                        val msg = "Call cancel kar di."
                        speak(msg)
                        return@withContext ExecutionResult(msg, "Call Canceled", handledLocally = true)
                    }
                }
                is PendingAction.ConfirmCall -> {
                    val q = lower.trim()
                    if (q.contains("yes") || q.contains("haan") || q.contains("ha") || q.contains("call") || q.contains("laga do") || q.contains("kar do")) {
                        activePendingAction = null
                        val msg = "Calling ${pending.contactName}."
                        speak(msg)
                        deviceController.placeCall(pending.phoneNumber)
                        logAudit("CALL", "Placed call to ${pending.contactName}")
                        return@withContext ExecutionResult(msg, "Call -> ${pending.contactName}", handledLocally = true)
                    } else if (q.contains("no") || q.contains("nahi") || q.contains("cancel") || q.contains("mat")) {
                        activePendingAction = null
                        val msg = "Call cancel kar di."
                        speak(msg)
                        return@withContext ExecutionResult(msg, "Call Canceled", handledLocally = true)
                    }
                }
            }
        }

        // 0. Voice Screenshot & Global Navigation Actions
        if (lower.contains("screenshot") || lower.contains("screen shot")) {
            val success = com.aaya.assistant.engine.service.HardwareKeyAccessibilityService.takeScreenshot()
            val msg = if (success) {
                "Screenshot captured."
            } else {
                "Please enable AAYA in Accessibility Settings to take screenshots."
            }
            speak(msg)
            logAudit("ACCESSIBILITY", if (success) "Captured screenshot" else "Failed screenshot - permission needed")
            return@withContext ExecutionResult(msg, "Voice Screenshot", handledLocally = true)
        }
        if (lower.contains("go home") || lower.contains("home screen") || lower.contains("home jao")) {
            val success = com.aaya.assistant.engine.service.HardwareKeyAccessibilityService.pressHome()
            val msg = if (success) "Going home." else "Returning to home screen."
            speak(msg)
            return@withContext ExecutionResult(msg, "Go Home", handledLocally = true)
        }

        // 0. PHASE 1 FAST LOCAL ROUTE: Smart OTP Reader (100% On-Device Privacy)
        if (lower.contains("otp") && (lower.contains("tell") || lower.contains("read") || lower.contains("batao") ||
                lower.contains("kya") || lower.contains("what") || lower.contains("clear") || lower.contains("delete"))) {
            if (lower.contains("clear") || lower.contains("delete") || lower.contains("hatao")) {
                com.aaya.assistant.engine.shield.OtpAndVipShieldManager.clearOtpAndNotification()
                val msg = "OTP cleared from memory and notification bar."
                speak(msg)
                return@withContext ExecutionResult(msg, "OTP Cleared", handledLocally = true)
            }
            if (!com.aaya.assistant.engine.shield.OtpAndVipShieldManager.isNotificationListenerEnabled(context)) {
                val msg = "Please enable AAYA Notification Shield access in AAYA's Systum first so I can detect OTPs privately on your device."
                speak(msg)
                return@withContext ExecutionResult(msg, "Need Notification Access", handledLocally = true)
            }
            if (!com.aaya.assistant.engine.shield.OtpAndVipShieldManager.isDeviceUnlocked(context)) {
                val msg = "For your security, please unlock your phone before I read your OTP."
                speak(msg)
                return@withContext ExecutionResult(msg, "Device Locked", handledLocally = true)
            }
            val otp = com.aaya.assistant.engine.shield.OtpAndVipShieldManager.getValidOtp()
            if (otp == null) {
                val msg = "No recent OTP found on your device."
                speak(msg)
                return@withContext ExecutionResult(msg, "No OTP", handledLocally = true)
            }
            val spacedDigits = otp.code.toCharArray().joinToString(" ")
            val isHeadset = com.aaya.assistant.engine.shield.OtpAndVipShieldManager.isHeadsetConnected(context)
            val msg = if (isHeadset) {
                "Your OTP from ${otp.senderOrApp} is $spacedDigits."
            } else {
                "OTP from ${otp.senderOrApp} is $spacedDigits. Be careful, speaker is active."
            }
            speak(msg)
            return@withContext ExecutionResult(msg, "OTP: ${otp.senderOrApp}", handledLocally = true)
        }

        // 0.5 PHASE 1 FAST LOCAL ROUTE: VIP Notification Shield & Relationship VIP
        if (lower.contains("vip") && (lower.contains("enable") || lower.contains("on") || lower.contains("start") ||
                lower.contains("silent") || lower.contains("except") || lower.contains("chalu"))) {
            prefs.vipShieldEnabled = true
            deviceController.setDoNotDisturb(true)
            val msg = "VIP Notification Shield activated. Non-essential alerts are silenced; only VIPs and urgent messages will come through."
            speak(msg)
            logAudit("MODE", "Activated VIP Notification Shield")
            return@withContext ExecutionResult(msg, "VIP Shield ON", handledLocally = true)
        }
        if (lower.contains("vip") && (lower.contains("disable") || lower.contains("off") || lower.contains("stop") || lower.contains("band"))) {
            prefs.vipShieldEnabled = false
            deviceController.setDoNotDisturb(false)
            val msg = "VIP Notification Shield disabled. Normal notifications restored."
            speak(msg)
            logAudit("MODE", "Disabled VIP Notification Shield")
            return@withContext ExecutionResult(msg, "VIP Shield OFF", handledLocally = true)
        }
        if (lower.contains("vip") && (lower.contains("add") || lower.contains("make") || lower.contains("banao"))) {
            val targetName = query
                .replace("add", "", ignoreCase = true)
                .replace("make", "", ignoreCase = true)
                .replace("to vip", "", ignoreCase = true)
                .replace("vip", "", ignoreCase = true)
                .replace("aaya", "", ignoreCase = true)
                .trim()
            val match = contactMatcher.resolveAndFindContact(targetName)
            if (match != null) {
                db.aayaDao().insertVipContact(
                    com.aaya.assistant.data.model.VipContact(
                        name = match.contactName,
                        phoneNumber = match.phoneNumber,
                        relationship = match.relationshipMatched?.replaceFirstChar { it.uppercase() } ?: "VIP"
                    )
                )
                val msg = "${match.contactName} has been added to your VIP Shield list."
                speak(msg)
                return@withContext ExecutionResult(msg, "Added VIP: ${match.contactName}", handledLocally = true)
            }
        }

        // 0.7 PHASE 2 FAST LOCAL ROUTE: Smart Routines & Sleep Manager
        if (lower.contains("going to class") || lower.contains("class mode") || lower.contains("going to lecture")) {
            val msg = com.aaya.assistant.engine.lifestyle.SmartRoutineAndSleepManager.activateClassRoutine(context)
            speak(msg)
            logAudit("MODE", "Activated Class Routine")
            return@withContext ExecutionResult(msg, "Class Mode ON", handledLocally = true)
        }
        if (lower.contains("going to sleep") || lower.contains("good night") || lower.contains("sone ja raha")) {
            val msg = com.aaya.assistant.engine.lifestyle.SmartRoutineAndSleepManager.activateSleepMode(context)
            speak(msg)
            logAudit("MODE", "Activated Sleep Mode")
            return@withContext ExecutionResult(msg, "Sleep Mode ON", handledLocally = true)
        }
        if (lower.contains("class ended") || lower.contains("class khatam") || lower.contains("restore settings") ||
            lower.contains("i'm awake") || lower.contains("im awake") || lower.contains("utha gaya")) {
            val msg = com.aaya.assistant.engine.lifestyle.SmartRoutineAndSleepManager.restorePreviousState(context)
            speak(msg)
            logAudit("MODE", "Restored Previous Settings")
            return@withContext ExecutionResult(msg, "Settings Restored", handledLocally = true)
        }

        // 0.8 PHASE 2 FAST LOCAL ROUTE: Battery & Network Intelligence
        if (lower.contains("battery") && (lower.contains("notify") || lower.contains("warn") || lower.contains("alert") || lower.contains("reaches"))) {
            val numMatch = Regex("(\\d{1,2})").find(lower)
            val pct = numMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(5, 95) ?: 20
            prefs.batteryAlertThreshold = pct
            val msg = "Got it. I will notify you whenever your battery reaches $pct percent."
            speak(msg)
            return@withContext ExecutionResult(msg, "Battery Alert: $pct%", handledLocally = true)
        }
        if (lower.contains("battery status") || lower.contains("battery kitni")) {
            val info = com.aaya.assistant.engine.device.BatteryIntelligenceEngine.getLiveBatteryInfo(context)
            val msg = "Your battery is at ${info.levelPct} percent (${info.statusSummary})."
            speak(msg)
            return@withContext ExecutionResult(msg, "Battery ${info.levelPct}%", handledLocally = true)
        }
        if (lower.contains("network") && (lower.contains("warn") || lower.contains("poor") || lower.contains("status") || lower.contains("kaisa"))) {
            prefs.networkMonitorEnabled = true
            val net = com.aaya.assistant.engine.device.NetworkIntelligenceEngine.refreshCurrentStatus(context)
            val quality = if (net.isWeakOrPoor) "weak or unvalidated" else "strong and validated"
            val msg = "Network monitoring is active. You are currently on ${net.transport} and internet connectivity is $quality."
            speak(msg)
            return@withContext ExecutionResult(msg, "Network: ${net.transport}", handledLocally = true)
        }

        // 0.9 PHASE 3 FAST LOCAL ROUTE: Smart Call Blocking, Notification Digest & Intelligent Reply
        if (lower.contains("unblock") && (lower.contains("call") || lower.contains("from") || lower.split(" ").size <= 4)) {
            val targetName = query
                .replace("unblock calls from", "", ignoreCase = true)
                .replace("unblock", "", ignoreCase = true)
                .replace("aaya", "", ignoreCase = true)
                .trim()
            val removed = if (targetName.isNotBlank()) db.aayaDao().unblockByNameOrPhone(targetName) else 0
            val msg = if (removed > 0) "Unblocked calls from $targetName." else "Could not find $targetName in your blocked list."
            speak(msg)
            return@withContext ExecutionResult(msg, "Unblocked: $targetName", handledLocally = true)
        }

        if (lower.contains("block") && (lower.contains("call") || lower.contains("number") || lower.contains("from"))) {
            val targetName = query
                .replace("block calls from", "", ignoreCase = true)
                .replace("block call from", "", ignoreCase = true)
                .replace("block", "", ignoreCase = true)
                .replace("for 2 hours", "", ignoreCase = true)
                .replace("for 1 hour", "", ignoreCase = true)
                .replace("aaya", "", ignoreCase = true)
                .trim()
            val match = contactMatcher.resolveAndFindContact(targetName)
            if (match != null) {
                val hoursMatch = Regex("(\\d+)\\s*hour").find(lower)
                val hours = hoursMatch?.groupValues?.getOrNull(1)?.toLongOrNull()
                val expires = if (hours != null) System.currentTimeMillis() + hours * 3600_000L else null
                db.aayaDao().insertBlockedContact(
                    com.aaya.assistant.data.model.BlockedContact(
                        name = match.contactName,
                        phoneNumber = match.phoneNumber,
                        blockType = if (expires != null) "TEMPORARY" else "PERMANENT",
                        expiresAtMs = expires
                    )
                )
                val durationStr = if (hours != null) " for $hours hours" else ""
                val msg = "Blocked calls from ${match.contactName}$durationStr."
                speak(msg)
                logAudit("CALL_BLOCK", msg)
                return@withContext ExecutionResult(msg, "Blocked: ${match.contactName}", handledLocally = true)
            }
        }

        if (lower.contains("what i missed") || lower.contains("what did i miss") || lower.contains("kya miss hua")) {
            val items = com.aaya.assistant.engine.shield.OtpAndVipShieldManager.digestItems.value
            val msg = if (items.isEmpty()) {
                "You're all caught up! No missed notifications or calls recorded."
            } else {
                val vips = items.count { it.category == "VIP" || it.category == "URGENT" }
                val missed = items.count { it.category == "MISSED_CALL" }
                val groups = items.count { it.category == "GROUP" }
                val promos = items.count { it.category == "PROMO" }
                "Here is what you missed: $vips VIP or urgent messages, $missed missed calls, $groups group messages, and $promos promotional notifications."
            }
            speak(msg)
            return@withContext ExecutionResult(msg, "Digest: ${items.size} items", handledLocally = true)
        }

        if ((lower.contains("prepare a reply") || lower.contains("draft a reply") || lower.contains("reply to")) &&
            !lower.contains("missed call")) {
            val targetName = query
                .replace("prepare a reply to my", "", ignoreCase = true)
                .replace("prepare a reply to", "", ignoreCase = true)
                .replace("draft a reply to my", "", ignoreCase = true)
                .replace("draft a reply to", "", ignoreCase = true)
                .replace("reply to", "", ignoreCase = true)
                .replace("aaya", "", ignoreCase = true)
                .trim()
            val match = contactMatcher.resolveAndFindContact(targetName)
            val resolvedName = match?.contactName ?: targetName.ifBlank { "Contact" }
            val resolvedPhone = match?.phoneNumber ?: ""
            com.aaya.assistant.engine.comm.IntelligentReplyAssistant.openDraftPopup(resolvedName, resolvedPhone, "")
            val msg = "I've prepared smart reply drafts for $resolvedName. You can review, edit, and send from the popup."
            speak(msg)
            return@withContext ExecutionResult(msg, "Reply Draft: $resolvedName", handledLocally = true)
        }

        // 1. FAST LOCAL ROUTE: Flashlight / Torch (100% Offline)
        val isTorchCommand = lower.contains("torch") || lower.contains("flashlight")
        if (isTorchCommand) {
            val isOff = lower.contains("off") || lower.contains("band") || lower.contains("stop") || lower.contains("close")
            val isOn = lower.contains("on") || lower.contains("turn on") || lower.contains("jalao") || lower.contains("chalu") || lower.contains("start") || !isOff
            val ok = deviceController.toggleFlashlight(isOn)
            val msg = if (isOn) {
                if (ok) "Flashlight turned on." else "Flashlight couldn't be turned on."
            } else {
                if (ok) "Flashlight turned off." else "Flashlight couldn't be turned off."
            }
            logAudit("MODE", if (isOn) "Turned flashlight ON" else "Turned flashlight OFF")
            speak(msg)
            return@withContext ExecutionResult(msg, if (isOn) "Flashlight ON" else "Flashlight OFF", handledLocally = true)
        }

        // 2. FAST LOCAL ROUTE: Camera Assistant
        if (lower.contains("take a photo") || lower.contains("open camera") || lower.contains("camera kholo") ||
            lower.contains("take a selfie") || lower.contains("selfie lo") || lower.contains("record a video") || lower.contains("video banao")) {
            
            if (!deviceController.hasCameraPermission()) {
                val msg = "I need Camera permission to open the camera. You can enable it from the Permissions tab."
                speak(msg)
                return@withContext ExecutionResult(msg, "Missing Camera Permission", handledLocally = true)
            }

            if (lower.contains("10 second") || lower.contains("10 sec") || lower.contains("timer")) {
                speak("Taking photo in 10 seconds.")
                delay(10000)
                deviceController.openCamera()
                logAudit("CAMERA", "Took photo with 10s timer")
                return@withContext ExecutionResult("Photo captured.", "Camera 10s Timer", handledLocally = true)
            } else if (lower.contains("selfie")) {
                deviceController.takeSelfie()
                val msg = "Opening front camera."
                speak(msg)
                logAudit("CAMERA", "Opened Selfie Camera")
                return@withContext ExecutionResult(msg, "Selfie Camera", handledLocally = true)
            } else if (lower.contains("video")) {
                deviceController.recordVideo()
                val msg = "Opening video recorder."
                speak(msg)
                logAudit("CAMERA", "Opened Video Camera")
                return@withContext ExecutionResult(msg, "Video Camera", handledLocally = true)
            } else {
                deviceController.openCamera()
                val msg = "Opening camera."
                speak(msg)
                logAudit("CAMERA", "Opened Camera")
                return@withContext ExecutionResult(msg, "Open Camera", handledLocally = true)
            }
        }

        // 3. FAST LOCAL ROUTE: "What Did You Do?" (Audit & Trust Log)
        if (lower.contains("what did you do") || lower.contains("aaj kya kiya") || lower.contains("activity log") || lower.contains("show audit")) {
            val startOfDay = getStartOfDayMillis()
            val logs = db.aayaDao().getAuditLogsSince(startOfDay)
            val alarmCount = logs.count { it.actionType == "ALARM" }
            val remCount = logs.count { it.actionType == "REMINDER" }
            val noteCount = logs.count { it.actionType == "NOTE" }
            val modeCount = logs.count { it.actionType == "MODE" }
            val aiCount = logs.count { it.actionType == "AI_REQUEST" }

            val msg = buildString {
                append("Today, ")
                val parts = mutableListOf<String>()
                if (alarmCount > 0) parts.add("I set $alarmCount alarm${if (alarmCount > 1) "s" else ""}")
                if (remCount > 0) parts.add("created $remCount reminder${if (remCount > 1) "s" else ""}")
                if (modeCount > 0) parts.add("activated focus/sleep modes $modeCount time${if (modeCount > 1) "s" else ""}")
                if (noteCount > 0) parts.add("saved $noteCount note${if (noteCount > 1) "s" else ""}")
                if (aiCount > 0) parts.add("processed $aiCount AI requests")
                if (parts.isEmpty()) {
                    append("I haven't performed any actions yet today.")
                } else {
                    append(parts.joinToString(", "))
                    append(".")
                }
            }
            speak(msg)
            return@withContext ExecutionResult(msg, "Audit: ${logs.size} actions today", handledLocally = true)
        }

        // 4. FAST LOCAL ROUTE: Shopping List Quick Access
        if (lower.contains("shopping list") || lower.contains("kharidna hai") || lower.contains("bazaar")) {
            if (lower.startsWith("add ") || lower.contains(" add ") || lower.contains("daal do") || lower.contains("jodo")) {
                val itemsRaw = query.substringAfter("add", "").substringBefore("to my shopping", "").trim()
                val items = if (itemsRaw.isNotBlank()) itemsRaw else query.replace("add to shopping list", "", ignoreCase = true).trim()
                val splitItems = items.split(",", " and ", " aur ").map { it.trim() }.filter { it.isNotBlank() }
                for (item in splitItems) {
                    db.aayaDao().insertNote(
                        NoteItem(
                            title = item,
                            content = item,
                            category = "Shopping",
                            isCompleted = false
                        )
                    )
                }
                val msg = "Added ${splitItems.joinToString(", ")} to your shopping list."
                logAudit("NOTE", "Added items to Shopping list: ${splitItems.joinToString(", ")}")
                speak(msg)
                return@withContext ExecutionResult(msg, "Shopping: +${splitItems.size} items", handledLocally = true)
            } else if (lower.contains("what is on") || lower.contains("kya hai") || lower.contains("show") || lower.contains("read")) {
                val shoppingItems = db.aayaDao().getNotesByCategorySync("Shopping").filter { !it.isCompleted }
                val msg = if (shoppingItems.isEmpty()) {
                    "Your shopping list is currently empty."
                } else {
                    "Your shopping list has: ${shoppingItems.joinToString(", ") { it.content }}."
                }
                speak(msg)
                return@withContext ExecutionResult(msg, "Shopping list (${shoppingItems.size} items)", handledLocally = true)
            } else if (lower.contains("remove ") || lower.contains("hatao ") || lower.contains("mark ")) {
                val target = lower.removePrefix("remove ").removePrefix("hatao ").removePrefix("mark ").removeSuffix(" as purchased").removeSuffix(" from shopping list").trim()
                val removed = db.aayaDao().removeShoppingItem(target)
                val msg = if (removed > 0) "Removed $target from shopping list." else "Could not find $target on your shopping list."
                speak(msg)
                return@withContext ExecutionResult(msg, "Shopping: remove $target", handledLocally = true)
            }
        }

        // 5. FAST LOCAL ROUTE: Volume Controls (Checked BEFORE generic settings)
        if (lower.contains("volume up") || lower.contains("awaz badhao") || lower.contains("aawaz badhao") || lower.contains("volume badhao") || lower.contains("volume badha do") || lower.contains("sound up")) {
            deviceController.adjustVolume(increase = true)
            speak("Volume badha di gayi hai.")
            return@withContext ExecutionResult("Volume increased.", "Volume UP", handledLocally = true)
        }
        if (lower.contains("volume down") || lower.contains("awaz kam karo") || lower.contains("aawaz kam karo") || lower.contains("volume kam karo") || lower.contains("volume kam kar do") || lower.contains("sound down") || lower.contains("aawaz dheemi")) {
            deviceController.adjustVolume(increase = false)
            speak("Volume kam kar di gayi hai.")
            return@withContext ExecutionResult("Volume decreased.", "Volume DOWN", handledLocally = true)
        }
        if (lower.contains("mute") || lower.contains("awaz band") || lower.contains("volume zero")) {
            deviceController.muteVolume()
            speak("Volume mute kar di gayi hai.")
            return@withContext ExecutionResult("Volume muted.", "Mute", handledLocally = true)
        }
        if (lower.contains("volume full") || lower.contains("volume 100") || lower.contains("awaz full")) {
            deviceController.setVolumePercent(100)
            speak("Volume full kar di gayi hai.")
            return@withContext ExecutionResult("Volume set to 100%.", "Volume MAX", handledLocally = true)
        }
        val volumePercentMatch = "(?i)(?:volume|sound|awaz|aawaz)\\s*(?:ko|to)?\\s*(\\d{1,3})\\s*(?:%|percent)?".toRegex().find(query)
        if (volumePercentMatch != null) {
            val pct = volumePercentMatch.groupValues[1].toIntOrNull() ?: 50
            deviceController.setVolumePercent(pct)
            speak("Volume $pct% par set kar di hai.")
            return@withContext ExecutionResult("Volume set to $pct%.", "Volume $pct%", handledLocally = true)
        }

        // 5B. FAST LOCAL ROUTE: Screen Brightness Controls (Checked BEFORE generic settings)
        if (lower.contains("brightness up") || lower.contains("brightness badhao") || lower.contains("brightness badha do") || lower.contains("roshni badhao")) {
            val success = deviceController.adjustBrightness(increase = true)
            val msg = if (success) "Brightness badha di gayi hai." else "Please allow Write System Settings permission to adjust brightness."
            speak(msg)
            return@withContext ExecutionResult(msg, "Brightness UP", handledLocally = true)
        }
        if (lower.contains("brightness down") || lower.contains("brightness kam karo") || lower.contains("brightness kam kar do") || lower.contains("roshni kam karo")) {
            val success = deviceController.adjustBrightness(increase = false)
            val msg = if (success) "Brightness kam kar di gayi hai." else "Please allow Write System Settings permission to adjust brightness."
            speak(msg)
            return@withContext ExecutionResult(msg, "Brightness DOWN", handledLocally = true)
        }
        if (lower.contains("brightness full") || lower.contains("brightness 100") || lower.contains("full brightness") || lower.contains("roshni full")) {
            val success = deviceController.setBrightness(100)
            val msg = if (success) "Brightness full 100% kar di hai." else "Please allow Write System Settings permission to adjust brightness."
            speak(msg)
            return@withContext ExecutionResult(msg, "Brightness MAX", handledLocally = true)
        }
        val brightnessPercentMatch = "(?i)(?:brightness|roshni|screen)\\s*(?:ko|to)?\\s*(\\d{1,3})\\s*(?:%|percent)?".toRegex().find(query)
        if (brightnessPercentMatch != null) {
            val pct = brightnessPercentMatch.groupValues[1].toIntOrNull() ?: 50
            val success = deviceController.setBrightness(pct)
            val msg = if (success) "Brightness $pct% par set kar di hai." else "Please allow Write System Settings permission to adjust brightness."
            speak(msg)
            return@withContext ExecutionResult(msg, "Brightness $pct%", handledLocally = true)
        }

        // 5C. FAST LOCAL ROUTE: Visual Photo Search (Google Images Intent)
        if (lower.contains("photo") || lower.contains("photos") || lower.contains("tasveer") || lower.contains("pictures") || lower.contains("images")) {
            val subject = lower
                .replace("(?i)(show me|show|dikhao|photos of|photo of|images of|pictures of|photos|photo|tasveer|image|images|ki photo|ki tasveer)".toRegex(), "")
                .trim()
            if (subject.isNotBlank()) {
                val uri = android.net.Uri.parse("https://www.google.com/search?tbm=isch&q=${android.net.Uri.encode(subject)}")
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                val msg = "Showing photos of $subject."
                speak(msg)
                logAudit("PHOTOS", "Search photos: $subject")
                return@withContext ExecutionResult(msg, "Photos: $subject", handledLocally = true)
            }
        }

        // 5D. FAST LOCAL ROUTE: Maps Turn-by-Turn Route Navigation
        if (lower.contains("route") || lower.contains("rasta") || lower.contains("directions") || lower.contains("raasta")) {
            val cleanRoute = lower
                .replace("(?i)(tell me the best way or root for|tell me the best way or route for|best route for|best route from|route for|route from|rasta batao|ka rasta|ka route|navigation to|navigate to)".toRegex(), "")
                .trim()

            val (origin, destination) = if (cleanRoute.contains(" to ")) {
                val pts = cleanRoute.split(" to ")
                Pair(pts[0].trim(), pts.getOrElse(1) { "" }.trim())
            } else if (cleanRoute.contains(" se ")) {
                val pts = cleanRoute.split(" se ")
                Pair(pts[0].trim(), pts.getOrElse(1) { "" }.replace(" tak", "").trim())
            } else {
                Pair("", cleanRoute)
            }

            if (destination.isNotBlank()) {
                val uri = if (origin.isBlank()) {
                    android.net.Uri.parse("google.navigation:q=${android.net.Uri.encode(destination)}")
                } else {
                    android.net.Uri.parse("https://www.google.com/maps/dir/?api=1&origin=${android.net.Uri.encode(origin)}&destination=${android.net.Uri.encode(destination)}&travelmode=driving")
                }
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.google.android.apps.maps")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {
                    val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(browserIntent)
                }
                val msg = if (origin.isBlank()) "Showing route to $destination on Google Maps." else "Showing route from $origin to $destination on Google Maps."
                speak(msg)
                logAudit("ROUTE", "Maps: $origin -> $destination")
                return@withContext ExecutionResult(msg, "Route: $origin -> $destination", handledLocally = true)
            }
        }

        // 5E. FAST LOCAL ROUTE: Today's Tasks & Scheduled SMS Queries
        if (lower == "todays tasks" || lower == "today tasks" || lower == "tasks" || lower == "aaj ke tasks" || lower.contains("what are my tasks") || lower.contains("mere tasks")) {
            val pendingTasks = db.aayaDao().getPendingScheduledTasksSync()
            val msg = if (pendingTasks.isNotEmpty()) {
                val taskDescriptions = pendingTasks.map { task ->
                    val timeStr = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(task.triggerTimeEpochMs))
                    "${task.title} at $timeStr"
                }
                "Aapke aaj ke tasks hain: " + taskDescriptions.joinToString(", ") + "."
            } else {
                "Aapke paas aaj ke liye koi pending tasks nahi hain."
            }
            speak(msg)
            return@withContext ExecutionResult(msg, "Today's Tasks (${pendingTasks.size})", handledLocally = true)
        }

        if (lower.contains("scheduled sms") || lower.contains("scheduled message") || lower.contains("messages scheduled") || lower.contains("kaunse message schedule")) {
            val pendingSms = db.aayaDao().getPendingScheduledTasksSync().filter { it.taskType == "SEND_SCHEDULED_SMS" }
            val msg = if (pendingSms.isEmpty()) {
                "Aapka koi scheduled message pending nahi hai."
            } else {
                val list = pendingSms.map { task ->
                    val timeStr = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(task.triggerTimeEpochMs))
                    val parts = task.targetData.split("|||")
                    val contact = parts.getOrNull(1) ?: "Contact"
                    "$contact ko $timeStr baje"
                }
                "Aapke scheduled messages hain: " + list.joinToString(", ") + "."
            }
            speak(msg)
            return@withContext ExecutionResult(msg, "Scheduled SMS (${pendingSms.size})", handledLocally = true)
        }

        if (lower.startsWith("cancel message") || lower.contains("cancel scheduled message") || lower.contains("message cancel karo") || lower.contains("sms cancel karo")) {
            val pendingSms = db.aayaDao().getPendingScheduledTasksSync().filter { it.taskType == "SEND_SCHEDULED_SMS" }
            if (pendingSms.isNotEmpty()) {
                for (t in pendingSms) {
                    db.aayaDao().deleteScheduledTask(t)
                }
                val msg = "Scheduled messages cancel kar diye gaye hain."
                speak(msg)
                return@withContext ExecutionResult(msg, "Cancelled scheduled messages", handledLocally = true)
            } else {
                val msg = "Cancel karne ke liye koi scheduled message nahi mila."
                speak(msg)
                return@withContext ExecutionResult(msg, "No scheduled messages to cancel", handledLocally = true)
            }
        }

        // 6. FAST LOCAL ROUTE: Generic Settings & Connectivity (100% Offline)
        if (lower.contains("setting") || lower.contains("settings")) {
            deviceController.openSettings()
            val msg = "Opening Settings."
            speak(msg)
            return@withContext ExecutionResult(msg, "Open Settings", handledLocally = true)
        }

        if (lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("wi fi")) {
            deviceController.openWifiSettings()
            val msg = "Opening Wi-Fi Settings."
            speak(msg)
            return@withContext ExecutionResult(msg, "Wi-Fi Settings", handledLocally = true)
        }

        if (lower.contains("bluetooth") || lower.contains("blutooth") || lower.contains("blooth")) {
            deviceController.openBluetoothSettings()
            val msg = "Opening Bluetooth Settings."
            speak(msg)
            return@withContext ExecutionResult(msg, "Bluetooth Settings", handledLocally = true)
        }

        // 7. FAST LOCAL ROUTE: Permission-Aware Calling & Multilingual Contact Match
        if (lower.startsWith("call") || lower.contains("ko call") || lower.contains("ko phone") || lower.contains("phone lagao")) {
            val target = contactMatcher.extractTargetName(query)

            // Permission-Aware Check
            if (!deviceController.hasContactPermission()) {
                val msg = "I need Contacts access to identify $target. You can enable it from the Permissions tab."
                speak(msg)
                return@withContext ExecutionResult(msg, "Missing Contacts Permission", handledLocally = true)
            }

            if (!deviceController.hasPhonePermission()) {
                val msg = "I need Phone permission to place direct calls. You can enable it from the Permissions tab."
                speak(msg)
                return@withContext ExecutionResult(msg, "Missing Phone Permission", handledLocally = true)
            }

            val match = contactMatcher.resolveAndFindContact(target)
            if (match != null) {
                if (match.candidateList.size > 1) {
                    val candidates = match.candidateList
                    activePendingAction = PendingAction.DisambiguateCall(candidates)
                    val optionsFormatted = candidates.mapIndexed { idx, pair -> "${idx + 1}. ${pair.first}" }.joinToString(", ")
                    val msg = "Mujhe ${candidates.size} contacts mile: $optionsFormatted. Kisse call milau?"
                    speak(msg)
                    return@withContext ExecutionResult(msg, "Select: $optionsFormatted", handledLocally = true, requiresFollowupAnswer = true)
                } else if (match.confidence >= 0.95f) {
                    val msg = "Calling ${match.contactName}."
                    speak(msg)
                    deviceController.placeCall(match.phoneNumber)
                    logAudit("CALL", "Placed call to ${match.contactName}")
                    return@withContext ExecutionResult(msg, "Call -> ${match.contactName}", handledLocally = true)
                } else if (match.needsConfirmation) {
                    activePendingAction = PendingAction.ConfirmCall(match.contactName, match.phoneNumber)
                    val msg = "I found ${match.contactName}. Should I call?"
                    speak(msg)
                    return@withContext ExecutionResult(msg, "Confirm call -> ${match.contactName}", handledLocally = true, requiresFollowupAnswer = true)
                }
            }
        }

        // 8. FAST LOCAL ROUTE: Quick App Launch ("Open WhatsApp", "Open YouTube")
        if (lower.startsWith("open ") || lower.startsWith("kholo ") || lower.startsWith("launch ")) {
            val appName = lower.removePrefix("open ").removePrefix("kholo ").removePrefix("launch ").trim()
            val opened = deviceController.openAppByName(appName)
            if (opened) {
                val msg = "Opening $appName."
                speak(msg)
                logAudit("MODE", "Opened app: $appName")
                return@withContext ExecutionResult(msg, "Open $appName", handledLocally = true)
            }
        }

        // 9. FAST LOCAL ROUTE: Modes (Sleep / Focus / DND / Normal)
        if (lower.contains("sleep mode on") || lower.contains("so raha hu") || lower.contains("sleeping mode")) {
            if (!deviceController.hasDndPermission()) {
                val msg = "I need Do Not Disturb permission to activate Sleep Mode. You can enable it in Permissions."
                speak(msg)
                return@withContext ExecutionResult(msg, "Missing DND Permission", handledLocally = true)
            }
            deviceController.setDoNotDisturb(true)
            val msg = "Sleep mode activated. Alarms and VIP calls remain active."
            logAudit("MODE", "Activated Sleep Mode")
            speak(msg)
            return@withContext ExecutionResult(msg, "Mode: SLEEP", handledLocally = true)
        }

        // 10. FAST LOCAL ROUTE: Study Focus Timer
        if (lower.contains("study session") || lower.contains("start studying") || lower.contains("focus mode")) {
            val durationMinutes = extractMinutes(lower) ?: 45
            deviceController.setTimer(durationMinutes * 60, "AAYA Study Session")
            if (deviceController.hasDndPermission()) {
                deviceController.setDoNotDisturb(true)
            }
            val msg = "Starting a $durationMinutes-minute focused study session. Notifications are silenced."
            logAudit("MODE", "Started $durationMinutes min Study Session")
            speak(msg)
            return@withContext ExecutionResult(msg, "Study Session ($durationMinutes mins)", handledLocally = true)
        }

        // 11. FAST LOCAL ROUTE: Daily Planner
        if (lower.contains("plan my day") || lower.contains("plan my tomorrow") || lower.contains("what is my plan") || lower.contains("aaj ka plan")) {
            val isTomorrow = lower.contains("tomorrow") || lower.contains("kal")
            val targetDay = if (isTomorrow) getTomorrowDayName() else getTodayDayName()
            val timetable = db.aayaDao().getTimetableForDay(targetDay)
            val pendingTasks = db.aayaDao().getPendingScheduledTasksSync()

            val msg = buildString {
                append(if (isTomorrow) "Here is your plan for tomorrow: " else "Here is your plan for today: ")
                val parts = mutableListOf<String>()
                if (timetable.isNotEmpty()) {
                    parts.add("Classes: " + timetable.joinToString(", ") { "${it.subject} at ${it.startTime}" })
                }
                if (pendingTasks.isNotEmpty()) {
                    parts.add("Scheduled Tasks: " + pendingTasks.take(3).joinToString(", ") { it.title })
                }
                if (parts.isEmpty()) {
                    append("You have no scheduled classes or reminders recorded.")
                } else {
                    append(parts.joinToString(". "))
                }
            }
            speak(msg)
            return@withContext ExecutionResult(msg, "Daily Plan ($targetDay)", handledLocally = true)
        }

        // 12. FAST LOCAL ROUTE: Voice Pocket Expense Tracker ("Hisab-Kitab")
        val isExpenseRelated = lower.contains("spent") || lower.contains("kharch") || lower.contains("rupay") ||
                lower.contains("hisab") || lower.contains("expense") || lower.contains("rupees") || lower.contains("₹")
        if (isExpenseRelated) {
            val isQuery = lower.contains("kitna") || lower.contains("how much") || lower.contains("total") ||
                    lower.contains("show") || lower.contains("batao") || lower.contains("kya hisab")
            if (isQuery) {
                val startOfDay = getStartOfDayMillis()
                val totalToday = db.aayaDao().getTotalExpensesSince(startOfDay) ?: 0.0
                val count = db.aayaDao().getExpensesSince(startOfDay).size
                val msg = if (count > 0) {
                    "You have spent ₹${String.format(Locale.US, "%.0f", totalToday)} across $count item${if (count > 1) "s" else ""} today."
                } else {
                    "You haven't recorded any expenses today."
                }
                speak(msg)
                return@withContext ExecutionResult(msg, "Expense Query: ₹$totalToday", handledLocally = true)
            } else {
                val amount = parseExpenseAmount(query)
                if (amount != null && amount > 0) {
                    val category = detectExpenseCategory(query)
                    val desc = query.replace("(?i)(record|add|save|kharcha|kharch|spent|rupay|rs|₹|amount)".toRegex(), "").trim()
                        .ifEmpty { "$category Expense" }
                    db.aayaDao().insertExpense(ExpenseItem(amount = amount, category = category, description = desc))
                    logAudit("EXPENSE", "Recorded: ₹$amount for $desc ($category)")
                    val msg = "Recorded ₹${String.format(Locale.US, "%.0f", amount)} for $desc under $category."
                    speak(msg)
                    return@withContext ExecutionResult(msg, "Expense: ₹$amount ($category)", handledLocally = true)
                }
            }
        }

        // 13. FAST LOCAL ROUTE: Daily Inspirational Quotes (Hindi + English)
        if (lower.contains("quote") || lower.contains("suvichar") || lower.contains("vichar") ||
                lower.contains("motivat") || lower.contains("inspire") || lower.contains("aaj ka gyan")) {
            val quote = QuoteLibrary.getRandomQuote()
            val msg = "${quote.hindiText} — ${quote.author}"
            speak(msg)
            logAudit("INSPIRATION", "Daily Quote by ${quote.author}")
            return@withContext ExecutionResult(
                speechResponse = msg,
                actionSummary = "\"${quote.englishText}\" — ${quote.author}",
                handledLocally = true
            )
        }

        // 14. FAST LOCAL ROUTE: Festival Wishes & Greetings
        if (lower.contains("festival") || lower.contains("tyohar") || lower.contains("diwali") ||
                lower.contains("holi") || lower.contains("raksha bandhan") || lower.contains("eid") ||
                lower.contains("republic day") || lower.contains("independence day")) {
            val fest = FestivalManager.getUpcomingFestival()
            val msg = if (fest != null) {
                "${fest.title}! ${fest.wishesHindi}"
            } else {
                "Wishing you and your family vibrant, prosperous, and joyful celebrations!"
            }
            speak(msg)
            logAudit("FESTIVAL", "Celebrated ${fest?.title ?: "Festivity"}")
            return@withContext ExecutionResult(msg, fest?.title ?: "Festival Wishes", handledLocally = true)
        }

        // 15. FAST LOCAL ROUTE: Emergency SOS Strobe Beacon
        if (lower == "sos" || lower.contains("emergency") || lower.contains("help me") || lower.contains("danger") || lower.contains("bachao")) {
            deviceController.startStrobeBeacon(15)
            val msg = "Emergency SOS beacon activated! Flashlight strobe is blinking."
            speak(msg)
            logAudit("SECURITY", "Emergency SOS Beacon Activated")
            return@withContext ExecutionResult(msg, "SOS STROBE BEACON", handledLocally = true)
        }

        // 16. FAST LOCAL ROUTE: Voice Style Switcher
        if (lower.contains("change voice") || lower.contains("voice change") || lower.contains("voice style") ||
                (lower.contains("voice") && (lower.contains("male") || lower.contains("female") || lower.contains("robot") || lower.contains("child")))) {
            val preset = when {
                lower.contains("robot") -> "ROBOT"
                lower.contains("child") || lower.contains("kid") -> "CHILD"
                lower.contains("old") -> "OLD_MAN"
                lower.contains("male") -> "MALE"
                else -> "FEMALE"
            }
            ttsManager.setVoicePreset(preset)
            val msg = "Voice style updated to $preset."
            speak(msg)
            logAudit("SETTINGS", "Voice Preset: $preset")
            return@withContext ExecutionResult(msg, "Voice: $preset", handledLocally = true)
        }

        // 17. FAST LOCAL ROUTE: WhatsApp Dictation / Sharing
        if (lower.startsWith("whatsapp ") || lower.contains("send whatsapp") || lower.contains("whatsapp message") || lower.contains("whatsapp karo")) {
            val textToSend = query.replace("(?i)^(whatsapp|send whatsapp to|whatsapp karo|send whatsapp message)".toRegex(), "").trim()
            val cleanText = if (textToSend.isNotBlank()) textToSend else "Hello from AAYA!"
            deviceController.openWhatsApp(cleanText)
            val msg = "Opening WhatsApp to send your message."
            speak(msg)
            logAudit("COMMUNICATION", "WhatsApp message launched")
            return@withContext ExecutionResult(msg, "WhatsApp Dictation", handledLocally = true)
        }

        // 18. FAST LOCAL ROUTE: Hands-Free Voice Camera (3s Timer)
        if (lower.contains("photo") || lower.contains("selfie") || lower.contains("kheench") || lower.contains("camera")) {
            com.aaya.assistant.engine.camera.VoiceCameraActivity.launch(context)
            val msg = "Opening camera with a 3-second timer. Smile!"
            speak(msg)
            logAudit("CAMERA", "Hands-free voice camera launched")
            return@withContext ExecutionResult(msg, "Voice Camera 3s", handledLocally = true)
        }

        // 19. FAST LOCAL ROUTE: Last Call Information ("Aakhiri call kiski thi?")
        if (lower.contains("aakhiri call") || lower.contains("last call") || lower.contains("pichli call") || lower.contains("who called")) {
            val callInfo = getLastCallSummary()
            speak(callInfo)
            logAudit("CALL_LOG", "Queried last call")
            return@withContext ExecutionResult(callInfo, "Last Call Query", handledLocally = true)
        }

        // 20. FAST LOCAL ROUTE: AAYA Jam & Audio Streaming Studio (Zero-Lag Sync)
        if (lower.contains("stream my music") || lower.contains("stream music") ||
            lower.contains("start jam") || lower.contains("audio jam") || lower.contains("music jam") ||
            lower.contains("jam session") || lower.contains("jam mode") || lower.contains("connect devices") ||
            lower.contains("multi device audio") || lower.contains("jam chalao")) {
            val isHindi = prefs.selectedLanguage.equals("HINDI", ignoreCase = true)
            val msg = if (isHindi) "AAYA Audio Jam Studio open kar rahi hoon. Wi-Fi broadcast active hai." else "Opening AAYA Audio Jam Studio. Local zero-lag Wi-Fi broadcast is running."
            speak(msg)
            val intent = android.content.Intent(context, com.aaya.assistant.ui.MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("OPEN_SCREEN", "AUDIO_JAM")
            }
            context.startActivity(intent)
            logAudit("JAM", "Audio Jam Studio Started")
            return@withContext ExecutionResult(msg, "Audio Jam Studio", handledLocally = true)
        }

        // 20b. FAST LOCAL ROUTE: AAYA Tunes & Cloud Music
        if (lower.contains("aaya tunes") || lower.contains("aaya music") || lower.contains("cloud music") || lower.contains("online music")) {
            val msg = "Opening AAYA Tunes Music Studio."
            speak(msg)
            val intent = android.content.Intent(context, com.aaya.assistant.ui.MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("OPEN_SCREEN", "AAYA_TUNES")
            }
            context.startActivity(intent)
            logAudit("MEDIA", "Opened AAYA Tunes")
            return@withContext ExecutionResult(msg, "AAYA Tunes", handledLocally = true)
        }

        // 20c. FAST LOCAL ROUTE: Dynamic Wallpaper Studio
        if (lower.contains("wallpaper") || lower.contains("background photo") || lower.contains("lock screen photo")) {
            val isHindi = prefs.selectedLanguage.equals("HINDI", ignoreCase = true)
            val msg = if (isHindi) "AAYA Wallpaper Studio open kar rahi hoon." else "Opening AAYA Wallpaper Studio."
            speak(msg)
            val intent = android.content.Intent(context, com.aaya.assistant.ui.MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("OPEN_SCREEN", "WALLPAPER_STUDIO")
            }
            context.startActivity(intent)
            logAudit("WALLPAPER", "Opened Wallpaper Studio")
            return@withContext ExecutionResult(msg, "Wallpaper Studio", handledLocally = true)
        }

        // 20d. FAST LOCAL ROUTE: AAYA'S SYSTUM Control Center
        if (lower.contains("systum") || lower.contains("system") || lower.contains("control center")) {
            val isHindi = prefs.selectedLanguage.equals("HINDI", ignoreCase = true)
            val msg = if (isHindi) "AAYA'S SYSTUM Control Center open kar rahi hoon." else "Opening AAYA'S SYSTUM Control Center."
            speak(msg)
            val intent = android.content.Intent(context, com.aaya.assistant.ui.MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("OPEN_SCREEN", "AAYA_SYSTUM")
            }
            context.startActivity(intent)
            logAudit("SYSTEM", "Opened AAYA SYSTUM")
            return@withContext ExecutionResult(msg, "AAYA'S SYSTUM", handledLocally = true)
        }

        // 20e. FAST LOCAL ROUTE: Battery & Performance Booster
        if (lower.contains("optimize") || lower.contains("boost") || lower.contains("clean ram") ||
            lower.contains("speed up") || lower.contains("phone saaf") || lower.contains("ram free")) {
            val isHindi = prefs.selectedLanguage.equals("HINDI", ignoreCase = true)
            val res = com.aaya.assistant.engine.device.DeviceBooster.optimizeDevice(context)
            val speech = if (isHindi) res.messageHindi else res.messageEnglish
            speak(speech)
            logAudit("SYSTEM", "Cleaned ${res.freedMemoryMb}MB RAM, Battery ${res.batteryPct}%")
            return@withContext ExecutionResult(speech, "Freed ${res.freedMemoryMb}MB RAM", handledLocally = true)
        }

        // 20f. FAST LOCAL ROUTE: Smart Morning Briefing
        if (lower.contains("good morning") || lower == "morning" || lower.contains("subah bakhair") ||
            lower.contains("shubh prabhat") || lower.contains("morning briefing") || lower.contains("aaj ka din")) {
            val isHindi = prefs.selectedLanguage.equals("HINDI", ignoreCase = true)
            val brief = com.aaya.assistant.engine.briefing.MorningBriefingManager.generateMorningBriefing(context, isHindi)
            speak(brief)
            logAudit("BRIEFING", "Smart Daily Briefing")
            return@withContext ExecutionResult(brief, "Morning Briefing", handledLocally = true)
        }

        // 20c. FAST LOCAL ROUTE: Music Player (Local Library vs YouTube)
        if (lower == "play music" || lower == "music chalao" || lower == "open music" || lower == "local music" ||
            lower == "offline music" || lower.contains("phone ke gaane") || lower.contains("mera gaana") ||
            lower.contains("music player") || lower.contains("phone music")) {
            val ok = deviceController.launchLocalMusicPlayer()
            val msg = if (ok) "Opening your local music player." else "Couldn't open local music player."
            speak(msg)
            logAudit("MEDIA", "Local Music Player")
            return@withContext ExecutionResult(msg, "Music Player", handledLocally = true)
        }

        if (lower.startsWith("play ") || lower.contains("chala do") || lower.contains("chalao") || lower.contains("gaana") || lower.contains("bhajan")) {
            val songName = query.replace("(?i)(play|song|gaana|bhajan|chala do|chalao|suno)".toRegex(), "").trim()
            val targetSong = if (songName.isNotBlank()) songName else "Hanuman Chalisa"
            deviceController.playSongOnYouTube(targetSong)
            val msg = "Playing $targetSong on YouTube."
            speak(msg)
            logAudit("MEDIA", "Playing YouTube: $targetSong")
            return@withContext ExecutionResult(msg, "Play: $targetSong", handledLocally = true)
        }

        // 21. FAST LOCAL ROUTE: Pause / Stop Music
        if (lower.contains("stop music") || lower.contains("pause music") || lower.contains("music band") || lower.contains("gaana band")) {
            deviceController.pauseMusicPlayback()
            val msg = "Music playback stopped."
            speak(msg)
            logAudit("MEDIA", "Music stopped")
            return@withContext ExecutionResult(msg, "Stop Music", handledLocally = true)
        }

        // 22. FAST LOCAL ROUTE: Scheduled DND & Music Timers
        if (lower.contains("dnd after") || lower.contains("minute baad dnd") || lower.contains("min baad dnd")) {
            val mins = extractMinutes(lower) ?: 5
            val triggerMs = System.currentTimeMillis() + (mins * 60 * 1000L)
            deviceController.scheduleExactTask(
                triggerEpochMs = triggerMs,
                title = "Auto DND",
                taskType = "DND_ON"
            )
            val msg = "Do Not Disturb mode will turn on in $mins minutes."
            speak(msg)
            logAudit("SCHEDULE", "Scheduled DND in $mins min")
            return@withContext ExecutionResult(msg, "DND in $mins min", handledLocally = true)
        }

        if (lower.contains("music band kar dena") || lower.contains("stop music after") || lower.contains("minute baad gaana band")) {
            val mins = extractMinutes(lower) ?: 30
            val triggerMs = System.currentTimeMillis() + (mins * 60 * 1000L)
            deviceController.scheduleExactTask(
                triggerEpochMs = triggerMs,
                title = "Stop Music",
                taskType = "STOP_MUSIC"
            )
            val msg = "Music will automatically stop after $mins minutes."
            speak(msg)
            logAudit("SCHEDULE", "Scheduled Music Stop in $mins min")
            return@withContext ExecutionResult(msg, "Music timer: $mins min", handledLocally = true)
        }

        // 23. FAST LOCAL ROUTE: Direct Background SMS without touch
        val isSmsCommand = (lower.startsWith("send sms") || lower.startsWith("sms to ") ||
                            lower.contains("sms bhejo") || lower.contains("sms karo") ||
                            lower.contains("message bhejo") || lower.contains("message bhej do") ||
                            lower.contains("message karo")) && !lower.contains("whatsapp")

        if (isSmsCommand) {
            if (!deviceController.hasSmsPermission()) {
                val msg = "Please grant SMS permission in Permissions tab so I can send messages for you."
                speak(msg)
                return@withContext ExecutionResult(msg, "SMS Permission Required", handledLocally = true)
            }

            var targetName = ""
            var messageBody = ""

            // Pattern 1: Hindi/Hinglish "[Name] ko [sms/message] [bhejo/karo] [ki/that] [message]"
            val hindiKoMatch = Regex("""^(.*?)\s+ko\s+(?:sms|message)\s+(?:bhejo|karo|bhej do|kardo)(?:\s+(?:ki|that)\s+(.*))?$""", RegexOption.IGNORE_CASE).find(query.trim())
            if (hindiKoMatch != null) {
                targetName = hindiKoMatch.groupValues[1].trim()
                messageBody = hindiKoMatch.groupValues.getOrNull(2)?.trim() ?: ""
            } else {
                // Pattern 2: English "send sms to [Name] (that|saying|:)? [Message]"
                val englishToMatch = Regex("""^(?:send\s+sms|sms|send\s+message)\s+to\s+([^\s:]+)(?:\s+(?:that|saying|:|ki)\s+(.*)|\s+(.*))?$""", RegexOption.IGNORE_CASE).find(query.trim())
                if (englishToMatch != null) {
                    targetName = englishToMatch.groupValues[1].trim()
                    messageBody = (englishToMatch.groupValues.getOrNull(2) ?: englishToMatch.groupValues.getOrNull(3) ?: "").trim()
                }
            }

            // Fallback parsing if regex did not capture name
            if (targetName.isBlank()) {
                val parts = query.split(" to ", " ko ", ignoreCase = true)
                if (parts.size > 1) {
                    targetName = parts[0].replace("(?i)(send sms|send message|sms|message)".toRegex(), "").trim()
                    if (targetName.isBlank()) {
                        val subParts = parts[1].split(" ", limit = 2)
                        targetName = subParts[0]
                        messageBody = if (subParts.size > 1) subParts[1] else ""
                    } else {
                        messageBody = parts[1].replace("(?i)(sms|message|bhejo|karo|bhej do|ki )".toRegex(), "").trim()
                    }
                }
            }

            val cleanMsg = if (messageBody.isNotBlank()) messageBody else "Hello from AAYA!"
            val match = if (targetName.isNotBlank()) contactMatcher.resolveAndFindContact(targetName) else null

            if (match != null) {
                val sent = deviceController.sendDirectSms(match.phoneNumber, cleanMsg)
                val msg = if (sent) "Sent SMS to ${match.contactName}: \"$cleanMsg\"" else "Failed to send SMS. Please check SIM balance or permissions."
                speak(msg)
                logAudit("SMS", "Direct SMS to ${match.contactName}")
                return@withContext ExecutionResult(msg, "SMS: ${match.contactName}", handledLocally = true)
            } else {
                val msg = if (targetName.isNotBlank()) "Could not find contact for $targetName." else "Who would you like to send the SMS to?"
                speak(msg)
                return@withContext ExecutionResult(msg, "SMS Target Unknown", handledLocally = true)
            }
        }

        // 24. FAST LOCAL ROUTE: Screen Time & App Usage Tracking
        if (lower.contains("screen time") || lower.contains("app usage") || lower.contains("phone kitna use") ||
            lower.contains("kitna phone chalaya") || lower.contains("usage summary") || lower.contains("phone usage")) {
            val usageSummary = usagePoliceManager.getTodayUsageSummary()
            speak(usageSummary)
            logAudit("WELLNESS", "Screen Time / App Usage Checked")
            return@withContext ExecutionResult(usageSummary, "Screen Time Summary", handledLocally = true)
        }

        // 25. FAST LOCAL ROUTE: Live Location, PIN Code, District, Jaipur Distance, Nearby Places
        if (lower.contains("jaipur se") || lower.contains("from jaipur") || lower.contains("jaipur kitni") ||
            lower.contains("distance from jaipur") || lower.contains("distance to jaipur")) {
            val distKm = deviceController.getDistanceFromJaipur()
            val msg = if (distKm != null) {
                "Aapki current location se Jaipur lagbhag $distKm kilometer door hai."
            } else {
                "Please enable Location permission and GPS to calculate distance from Jaipur."
            }
            speak(msg)
            logAudit("LOCATION", "Jaipur Distance: ${distKm ?: "Unknown"} km")
            return@withContext ExecutionResult(msg, "Jaipur: ${distKm ?: "N/A"} km", handledLocally = true)
        }

        if (lower.contains("pin code") || lower.contains("pincode") || lower.contains("postal code") || lower.contains("zip code")) {
            val loc = deviceController.getLiveLocationDetails()
            val msg = if (loc != null && loc.pinCode.isNotBlank()) {
                "Aapki current location ka PIN code ${loc.pinCode} hai (${loc.district.ifBlank { loc.city }}, ${loc.state})."
            } else if (loc != null) {
                "Aapki location mil gayi hai (${loc.city}, ${loc.state}), par PIN code detect nahi ho paya."
            } else {
                "Please enable Location permission and GPS to check your PIN code."
            }
            speak(msg)
            logAudit("LOCATION", "PIN Code query: ${loc?.pinCode ?: "Unknown"}")
            return@withContext ExecutionResult(msg, "PIN: ${loc?.pinCode ?: "N/A"}", handledLocally = true)
        }

        if (lower.contains("district") || lower.contains("zila") || lower.contains("jila")) {
            val loc = deviceController.getLiveLocationDetails()
            val msg = if (loc != null && loc.district.isNotBlank()) {
                "Aapka current district ${loc.district} hai, ${loc.state}, ${loc.country}."
            } else {
                "Location permission aur GPS on rakhein taaki district pata lag sake."
            }
            speak(msg)
            logAudit("LOCATION", "District: ${loc?.district ?: "Unknown"}")
            return@withContext ExecutionResult(msg, "District: ${loc?.district ?: "N/A"}", handledLocally = true)
        }

        if (lower.contains("live location") || lower.contains("current location") || lower.contains("kahan hoon") ||
            lower.contains("meri location") || lower.contains("where am i") || lower.contains("mera rajya") || lower.contains("mera state")) {
            val loc = deviceController.getLiveLocationDetails()
            val msg = if (loc != null) {
                buildString {
                    append("Aap is samay ")
                    if (loc.area.isNotBlank()) append("${loc.area}, ")
                    if (loc.city.isNotBlank()) append("${loc.city}, ")
                    if (loc.district.isNotBlank() && loc.district != loc.city) append("${loc.district}, ")
                    if (loc.state.isNotBlank()) append("${loc.state}, ")
                    append("${loc.country} mein hain.")
                    if (loc.pinCode.isNotBlank()) append(" PIN code: ${loc.pinCode}.")
                }
            } else {
                "Please enable Location permission and GPS to detect your live location."
            }
            speak(msg)
            logAudit("LOCATION", "Live Location: ${loc?.city ?: "Unknown"}")
            return@withContext ExecutionResult(msg, "Live Location", handledLocally = true)
        }

        if (lower.contains("near me") || lower.contains("nearest") || lower.contains("pass me ") ||
            lower.contains("aas pass") || lower.contains("nearby")) {
            val placeType = query.replace("(?i)(near me|nearest|nearby|pass me|aas pass|dekhao|khojo|batao|kahan hai)".toRegex(), "").trim()
            val target = if (placeType.isNotBlank()) placeType else "coffee shop"
            val ok = deviceController.openNearbySearchInMaps(target)
            val msg = if (ok) "Showing $target near you on Google Maps." else "Could not open Google Maps."
            speak(msg)
            logAudit("LOCATION", "Nearby search: $target")
            return@withContext ExecutionResult(msg, "Near: $target", handledLocally = true)
        }

        // 24. FAST LOCAL ROUTE: Deep Memory & Recall (Timetable, Medicine, Family Names)
        if (lower.contains("kya hai") || lower.contains("batao") || lower.contains("naam") || lower.contains("timetable") || lower.contains("medicine") || lower.contains("dawai")) {
            val memAns = searchSavedMemory(query)
            if (memAns != null) {
                speak(memAns)
                logAudit("MEMORY", "Recalled: $memAns")
                return@withContext ExecutionResult(memAns, "Memory Recall", handledLocally = true)
            }
        }

        // 25. FAST LOCAL ROUTE: Free Web Intelligence (Weather & Instant DuckDuckGo Answers)
        val instantAns = com.aaya.assistant.engine.web.WebIntelligenceEngine.getInstantAnswer(query)
        if (instantAns != null) {
            speak(instantAns)
            logAudit("WEB_INTEL", "Instant answer for: $query")
            return@withContext ExecutionResult(instantAns, "Web Intelligence", handledLocally = true)
        }

        // 26. COMPLEX / AI ROUTE: Forward to Gemini 3.6 Flash AI Brain with Multi-Action Tool Calling
        val allMemories = try {
            db.aayaDao().getAllMemoryList()
        } catch (e: Exception) {
            emptyList()
        }
        val pendingTasks = try {
            db.aayaDao().getPendingScheduledTasksSync()
        } catch (e: Exception) {
            emptyList()
        }
        val contextSummary = buildString {
            append("User Name: ${prefs.userName}. ")
            if (allMemories.isNotEmpty()) {
                append("Saved Memories: " + allMemories.joinToString("; ") { "${it.key}: ${it.value}" } + ". ")
            }
            if (pendingTasks.isNotEmpty()) {
                append("Upcoming Tasks: " + pendingTasks.joinToString("; ") { task ->
                    val t = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(task.triggerTimeEpochMs))
                    "${task.title} at $t"
                } + ". ")
            }
        }

        when (val result = geminiClient.executeVoicePrompt(query, contextSummary)) {
            is GeminiResult.Success -> {
                logAudit("AI_REQUEST", "Query: '$query' (${result.functionCalls.size} tools)")

                val executedSummaries = mutableListOf<String>()

                // MULTI-ACTION EXECUTION LOOP: Execute ALL tools returned by Gemini
                for (tool in result.functionCalls) {
                    executeToolCall(tool, executedSummaries)
                }

                val reply = if (result.responseText.isNotEmpty()) {
                    result.responseText
                } else if (executedSummaries.isNotEmpty()) {
                    executedSummaries.joinToString(". ") + "."
                } else {
                    "Done."
                }

                speak(reply)
                ExecutionResult(
                    speechResponse = reply,
                    actionSummary = if (executedSummaries.isNotEmpty()) executedSummaries.joinToString(" | ") else "Gemini AI Brain",
                    handledLocally = false
                )
            }
            is GeminiResult.Error -> {
                val fallbackMsg = "AI server abhi busy ya high traffic par hai. Kripya kuch second baad dobara koshish karein ya network check karein."
                speak(fallbackMsg)
                ExecutionResult(fallbackMsg, "API Busy: ${result.errorMessage}", handledLocally = false)
            }
        }
    }

    private suspend fun executeToolCall(tool: FunctionCallRequest, executedSummaries: MutableList<String>) {
        when (tool.name) {
            "make_call" -> {
                val contact = tool.args["contact_name"]?.toString() ?: ""
                if (!deviceController.hasContactPermission() || !deviceController.hasPhonePermission()) {
                    executedSummaries.add("Contacts permission needed to call $contact")
                } else {
                    val match = contactMatcher.resolveAndFindContact(contact)
                    if (match != null) {
                        deviceController.placeCall(match.phoneNumber)
                        logAudit("CALL", "Called ${match.contactName}")
                        executedSummaries.add("Calling ${match.contactName}")
                    }
                }
            }
            "open_app" -> {
                val app = tool.args["app_name"]?.toString() ?: ""
                deviceController.openAppByName(app)
                logAudit("MODE", "Opened $app")
                executedSummaries.add("Opened $app")
            }
            "toggle_flashlight" -> {
                val state = tool.args["state"]?.toString() ?: "on"
                val on = state.equals("on", ignoreCase = true)
                deviceController.toggleFlashlight(on)
                logAudit("MODE", "Toggled flashlight $state")
                executedSummaries.add("Flashlight $state")
            }
            "set_smart_alarm" -> {
                val time = tool.args["time_string"]?.toString() ?: "07:00"
                val label = tool.args["label"]?.toString() ?: "AAYA Alarm"
                parseAndSetAlarm(time, label)
                logAudit("ALARM", "Set alarm for $time ($label)")
                executedSummaries.add("Alarm set for $time")
            }
            "set_lifestyle_mode" -> {
                val mode = tool.args["mode"]?.toString() ?: "SLEEP"
                deviceController.setDoNotDisturb(mode != "NORMAL")
                logAudit("MODE", "Set mode: $mode")
                executedSummaries.add("Mode: $mode")
            }
            "remember_fact" -> {
                val k = tool.args["key"]?.toString() ?: "fact"
                val v = tool.args["value"]?.toString() ?: ""
                val cat = tool.args["category"]?.toString() ?: "fact"
                db.aayaDao().insertMemory(MemoryItem(category = cat, key = k, value = v))
                logAudit("NOTE", "Saved memory: $k = $v")
                executedSummaries.add("Saved to memory")
            }
            "save_note" -> {
                val title = tool.args["title"]?.toString() ?: "Note"
                val content = tool.args["content"]?.toString() ?: ""
                val cat = tool.args["category"]?.toString() ?: "Notes"
                db.aayaDao().insertNote(NoteItem(title = title, content = content, category = cat))
                logAudit("NOTE", "Saved note ($cat): $title")
                executedSummaries.add("Saved note under $cat")
            }
            "manage_shopping_list" -> {
                val action = tool.args["action"]?.toString() ?: "add"
                val items = tool.args["items"]?.toString() ?: ""
                when (action) {
                    "add" -> {
                        val list = items.split(",", " and ").map { it.trim() }.filter { it.isNotBlank() }
                        for (item in list) {
                            db.aayaDao().insertNote(NoteItem(title = item, content = item, category = "Shopping"))
                        }
                        logAudit("NOTE", "Added to shopping list: $items")
                        executedSummaries.add("Added to shopping list")
                    }
                    "remove" -> {
                        db.aayaDao().removeShoppingItem(items)
                        executedSummaries.add("Removed $items from shopping")
                    }
                }
            }
            "schedule_action" -> {
                val title = tool.args["title"]?.toString() ?: "Reminder"
                val timeStr = tool.args["time_string"]?.toString() ?: ""
                val type = tool.args["task_type"]?.toString() ?: "CUSTOM_REMINDER"
                val target = tool.args["target_contact"]?.toString() ?: ""
                val triggerEpochMs = parseTimeExpressionToEpoch(timeStr)
                val taskId = db.aayaDao().insertScheduledTask(
                    ScheduledTask(
                        title = title,
                        taskType = type,
                        targetData = target,
                        triggerTimeEpochMs = triggerEpochMs
                    )
                )
                deviceController.scheduleTaskNotification(triggerEpochMs, taskId, title, type, target)
                logAudit("REMINDER", "Scheduled: $title for $timeStr")
                executedSummaries.add("Scheduled $title")
            }
            "start_study_timer" -> {
                val duration = (tool.args["duration_minutes"] as? Number)?.toInt() ?: 45
                deviceController.setTimer(duration * 60, "AAYA Study Session")
                if (deviceController.hasDndPermission()) {
                    deviceController.setDoNotDisturb(true)
                }
                logAudit("MODE", "Started $duration min Study Session")
                executedSummaries.add("Study session ($duration min) started")
            }
            "camera_action" -> {
                val mode = tool.args["mode"]?.toString() ?: "photo"
                when (mode) {
                    "selfie" -> deviceController.takeSelfie()
                    "video" -> deviceController.recordVideo()
                    else -> deviceController.openCamera()
                }
                logAudit("CAMERA", "Triggered camera: $mode")
                executedSummaries.add("Camera: $mode")
            }
            "web_search" -> {
                val query = tool.args["query"]?.toString() ?: ""
                deviceController.searchWeb(query)
                logAudit("AI_REQUEST", "Web Search: $query")
                executedSummaries.add("Searching web for $query")
            }
            "record_expense" -> {
                val amount = (tool.args["amount"] as? Number)?.toDouble() ?: 0.0
                val category = tool.args["category"]?.toString() ?: "Other"
                val desc = tool.args["description"]?.toString() ?: "Expense"
                if (amount > 0) {
                    db.aayaDao().insertExpense(ExpenseItem(amount = amount, category = category, description = desc))
                    logAudit("EXPENSE", "Recorded ₹$amount for $desc ($category)")
                    executedSummaries.add("Recorded ₹$amount for $desc")
                }
            }
            "query_expenses" -> {
                val startOfDay = getStartOfDayMillis()
                val totalToday = db.aayaDao().getTotalExpensesSince(startOfDay) ?: 0.0
                val count = db.aayaDao().getExpensesSince(startOfDay).size
                executedSummaries.add("Spent ₹${String.format(Locale.US, "%.0f", totalToday)} across $count expense(s) today")
            }
            "send_whatsapp_message" -> {
                val msg = tool.args["message_text"]?.toString() ?: ""
                val contact = tool.args["contact_name"]?.toString()
                deviceController.openWhatsApp(msg, contact)
                logAudit("COMMUNICATION", "WhatsApp: $msg")
                executedSummaries.add("Opened WhatsApp message")
            }
            "emergency_sos" -> {
                deviceController.startStrobeBeacon(15)
                logAudit("SECURITY", "Emergency SOS Beacon activated")
                executedSummaries.add("SOS Strobe Beacon activated")
            }
            "change_voice_style" -> {
                val preset = tool.args["preset"]?.toString() ?: "FEMALE"
                ttsManager.setVoicePreset(preset)
                logAudit("SETTINGS", "Voice changed to $preset")
                executedSummaries.add("Voice style set to $preset")
            }
            "get_daily_quote" -> {
                val quote = QuoteLibrary.getRandomQuote()
                executedSummaries.add("\"${quote.hindiText}\" — ${quote.author}")
            }
            "festival_greeting" -> {
                val fest = FestivalManager.getUpcomingFestival()
                if (fest != null) {
                    executedSummaries.add("${fest.title}: ${fest.wishesHindi}")
                } else {
                    executedSummaries.add("Wishing you happy and auspicious festivities!")
                }
            }
            "set_brightness" -> {
                val level = (tool.args["brightness_level"] as? Number)?.toInt() ?: 70
                val ok = deviceController.setBrightness(level)
                executedSummaries.add(if (ok) "Brightness set to $level%" else "Brightness permission needed")
            }
            "adjust_volume" -> {
                val level = (tool.args["volume_level"] as? Number)?.toInt()
                if (level != null) {
                    deviceController.setVolumePercent(level)
                    executedSummaries.add("Volume set to $level%")
                } else {
                    val action = tool.args["action"]?.toString() ?: "up"
                    if (action.contains("mute", ignoreCase = true)) {
                        deviceController.muteVolume()
                        executedSummaries.add("Muted volume")
                    } else {
                        deviceController.adjustVolume(action.equals("up", ignoreCase = true))
                        executedSummaries.add("Volume adjusted")
                    }
                }
            }
            "send_sms" -> {
                val contact = tool.args["contact_name"]?.toString() ?: ""
                val body = tool.args["message_text"]?.toString() ?: "Hello from AAYA!"
                val match = contactMatcher.resolveAndFindContact(contact)
                if (match != null) {
                    val ok = deviceController.sendDirectSms(match.phoneNumber, body)
                    executedSummaries.add(if (ok) "Sent SMS to ${match.contactName}" else "Failed to send SMS")
                } else {
                    executedSummaries.add("Could not find contact $contact")
                }
            }
            "get_screen_time" -> {
                executedSummaries.add(usagePoliceManager.getTodayUsageSummary())
            }
            "get_location" -> {
                val loc = deviceController.getLiveLocationDetails()
                if (loc != null) {
                    executedSummaries.add("Location: ${loc.city}, ${loc.state}, PIN: ${loc.pinCode}")
                } else {
                    executedSummaries.add("Location unavailable - enable GPS")
                }
            }
            "schedule_sms" -> {
                val contact = tool.args["contact_name"]?.toString() ?: ""
                val timeStr = tool.args["scheduled_time"]?.toString() ?: "12:00 AM"
                val message = tool.args["message"]?.toString() ?: "Hello"

                val match = contactMatcher.resolveAndFindContact(contact)
                val phone = match?.phoneNumber ?: contact
                val displayName = match?.contactName ?: contact
                val triggerEpochMs = parseTimeExpressionToEpoch(timeStr)

                val targetData = "$phone|||$displayName|||$message"
                val taskId = db.aayaDao().insertScheduledTask(
                    ScheduledTask(
                        title = "SMS to $displayName: $message",
                        taskType = "SEND_SCHEDULED_SMS",
                        targetData = targetData,
                        triggerTimeEpochMs = triggerEpochMs
                    )
                )
                deviceController.scheduleTaskNotification(triggerEpochMs, taskId, "SMS to $displayName", "SEND_SCHEDULED_SMS", targetData)
                logAudit("SCHEDULED_SMS", "Scheduled SMS for $displayName at $timeStr")
                executedSummaries.add("Scheduled message for $displayName at $timeStr")
            }
            "search_photos" -> {
                val q = tool.args["query"]?.toString() ?: ""
                if (q.isNotBlank()) {
                    val uri = android.net.Uri.parse("https://www.google.com/search?tbm=isch&q=${android.net.Uri.encode(q)}")
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    logAudit("PHOTOS", "Search photos: $q")
                    executedSummaries.add("Showing photos of $q")
                }
            }
            "navigate_route" -> {
                val dest = tool.args["destination"]?.toString() ?: ""
                val orig = tool.args["origin"]?.toString() ?: ""
                if (dest.isNotBlank()) {
                    val uri = if (orig.isBlank()) {
                        android.net.Uri.parse("google.navigation:q=${android.net.Uri.encode(dest)}")
                    } else {
                        android.net.Uri.parse("https://www.google.com/maps/dir/?api=1&origin=${android.net.Uri.encode(orig)}&destination=${android.net.Uri.encode(dest)}&travelmode=driving")
                    }
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        setPackage("com.google.android.apps.maps")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(browserIntent)
                    }
                    logAudit("ROUTE", "Directions: $orig -> $dest")
                    executedSummaries.add("Showing route to $dest")
                }
            }
            "product_recommendation" -> {
                val q = tool.args["query"]?.toString() ?: ""
                val rec = tool.args["recommendation"]?.toString() ?: ""
                val uri = android.net.Uri.parse("https://www.google.com/search?tbm=shop&q=${android.net.Uri.encode(q)}")
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                logAudit("SHOPPING", "Shopping search: $q")
                executedSummaries.add(if (rec.isNotBlank()) rec else "Opening shopping comparison for $q")
            }
        }
    }

    private suspend fun logAudit(type: String, summary: String) {
        try {
            db.aayaDao().insertAuditLog(AuditLogItem(actionType = type, summary = summary))
        } catch (e: Exception) {
            // Ignore DB log failure
        }
    }

    private fun speak(text: String) {
        ttsManager.speak(text)
    }

    private fun parseAndSetAlarm(timeString: String, label: String = "AAYA Alarm") {
        try {
            val parts = timeString.replace("[^0-9:]".toRegex(), "").split(":")
            if (parts.isNotEmpty()) {
                val hour = parts[0].toIntOrNull() ?: 7
                val minute = if (parts.size > 1) parts[1].toIntOrNull() ?: 0 else 0
                deviceController.setAlarm(hour, minute, label)
            }
        } catch (e: Exception) {
            // Ignore parse failure
        }
    }

    private fun parseTimeExpressionToEpoch(timeStr: String): Long {
        val now = Calendar.getInstance()
        val lower = timeStr.lowercase()

        // Handle "in X minutes"
        if (lower.contains("minute")) {
            val mins = extractMinutes(lower) ?: 30
            return System.currentTimeMillis() + (mins * 60 * 1000L)
        }

        // Handle "at 7 PM" or "7:00"
        val isPm = lower.contains("pm")
        val isTomorrow = lower.contains("tomorrow")
        val digits = timeStr.replace("[^0-9:]".toRegex(), "").split(":")

        if (digits.isNotEmpty()) {
            var hour = digits[0].toIntOrNull() ?: 9
            val minute = if (digits.size > 1) digits[1].toIntOrNull() ?: 0 else 0
            if (isPm && hour < 12) hour += 12
            now.set(Calendar.HOUR_OF_DAY, hour)
            now.set(Calendar.MINUTE, minute)
            now.set(Calendar.SECOND, 0)
            if (isTomorrow || now.timeInMillis <= System.currentTimeMillis()) {
                now.add(Calendar.DAY_OF_YEAR, 1)
            }
            return now.timeInMillis
        }

        // Default to 1 hour from now
        return System.currentTimeMillis() + (60 * 60 * 1000L)
    }

    private fun extractMinutes(text: String): Int? {
        val match = Regex("(\\d+)\\s*(min|minute)").find(text)
        return match?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun getStartOfDayMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun getTodayDayName(): String {
        return SimpleDateFormat("EEEE", Locale.getDefault()).format(Date())
    }

    private fun getTomorrowDayName(): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        return SimpleDateFormat("EEEE", Locale.getDefault()).format(cal.time)
    }

    private fun parseExpenseAmount(text: String): Double? {
        val patterns = listOf(
            Regex("(?:spent|paid|kharch(?:a)?|rupay|rupees|rs|₹|cost|didi|diye)\\s*[:=]?\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE),
            Regex("(\\d+(?:\\.\\d+)?)\\s*(?:rupay|rupees|rs|₹|spent|paid|kharch)", RegexOption.IGNORE_CASE),
            Regex("₹\\s*(\\d+(?:\\.\\d+)?)")
        )
        for (pattern in patterns) {
            val match = pattern.find(text)
            if (match != null) {
                return match.groupValues[1].toDoubleOrNull()
            }
        }
        return null
    }

    private fun detectExpenseCategory(text: String): String {
        val lower = text.lowercase()
        return when {
            lower.contains("chai") || lower.contains("tea") || lower.contains("coffee") || lower.contains("food") ||
            lower.contains("samosa") || lower.contains("lunch") || lower.contains("dinner") || lower.contains("breakfast") ||
            lower.contains("canteen") || lower.contains("khana") || lower.contains("burger") || lower.contains("pizza") ||
            lower.contains("snack") -> "Food"

            lower.contains("auto") || lower.contains("cab") || lower.contains("taxi") || lower.contains("bus") ||
            lower.contains("train") || lower.contains("metro") || lower.contains("petrol") || lower.contains("travel") ||
            lower.contains("fare") || lower.contains("kiraya") || lower.contains("uber") || lower.contains("ola") -> "Travel"

            lower.contains("book") || lower.contains("pen") || lower.contains("copy") || lower.contains("college") ||
            lower.contains("assignment") || lower.contains("print") || lower.contains("xerox") || lower.contains("fees") ||
            lower.contains("exam") || lower.contains("notes") -> "College"

            lower.contains("recharge") || lower.contains("bill") || lower.contains("electricity") || lower.contains("wifi") ||
            lower.contains("rent") -> "Bills"

            lower.contains("movie") || lower.contains("game") || lower.contains("party") || lower.contains("cinema") ||
            lower.contains("treat") -> "Entertainment"

            lower.contains("shop") || lower.contains("cloth") || lower.contains("dress") || lower.contains("shoes") ||
            lower.contains("amazon") || lower.contains("flipkart") -> "Shopping"

            else -> "Other"
        }
    }

    suspend fun routeCommand(rawSpokenText: String): ExecutionResult {
        return routeAndExecute(rawSpokenText)
    }

    private fun getLastCallSummary(): String {
        return try {
            val cursor = context.contentResolver.query(
                android.provider.CallLog.Calls.CONTENT_URI,
                arrayOf(
                    android.provider.CallLog.Calls.CACHED_NAME,
                    android.provider.CallLog.Calls.NUMBER,
                    android.provider.CallLog.Calls.TYPE,
                    android.provider.CallLog.Calls.DATE
                ),
                null,
                null,
                "${android.provider.CallLog.Calls.DATE} DESC LIMIT 1"
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val name = it.getString(0)
                    val number = it.getString(1)
                    val type = it.getInt(2)
                    val date = it.getLong(3)

                    val caller = if (!name.isNullOrBlank()) name else number
                    val typeStr = when (type) {
                        android.provider.CallLog.Calls.INCOMING_TYPE -> "incoming"
                        android.provider.CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        android.provider.CallLog.Calls.MISSED_TYPE -> "missed"
                        else -> "call"
                    }
                    val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(date))
                    "Aakhiri call $caller ki $typeStr thi, $timeStr par."
                } else {
                    "Call log me koi recent call nahi mili."
                }
            } ?: "Call log access nahi ho paaya."
        } catch (e: Exception) {
            "Call log dekhne ke liye Call Log permission allow kijiye."
        }
    }

    private suspend fun searchSavedMemory(query: String): String? {
        val lower = query.lowercase(Locale.ROOT)

        // 1. Task check: "todays tasks", "today tasks", "aaj ke tasks", "what are my tasks"
        if (lower.contains("task") || lower.contains("tasks") || lower.contains("to do") || lower.contains("todo") || lower.contains("aaj ka kaam")) {
            val pendingTasks = db.aayaDao().getPendingScheduledTasksSync()
            if (pendingTasks.isNotEmpty()) {
                val taskDescriptions = pendingTasks.map { task ->
                    val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(task.triggerTimeEpochMs))
                    "${task.title} ($timeStr par)"
                }
                return "Aapke aaj ke tasks hain: " + taskDescriptions.joinToString(", ") + "."
            } else {
                return "Aapke paas aaj ke liye koi pending task nahi hai."
            }
        }

        // 2. Multi-Synonym Token Groups
        val synonymLists: List<List<String>> = listOf(
            listOf("mother", "mom", "mummy", "maa", "mataji"),
            listOf("father", "dad", "papa", "pitaji"),
            listOf("college", "collage", "university", "school", "class", "timetable", "schedule"),
            listOf("medicine", "dawai", "goli", "tablet"),
            listOf("brother", "bhai", "bhaiya"),
            listOf("sister", "behen", "didi")
        )

        val searchKeywords = mutableListOf<String>()
        for (group in synonymLists) {
            if (group.any { lower.contains(it) }) {
                searchKeywords.addAll(group)
                break
            }
        }

        if (searchKeywords.isEmpty()) {
            val cleaned = query.replace("(?i)(mera|meri|mere|kya hai|batao|what is|tell me|my|details|information)".toRegex(), "").trim()
            if (cleaned.isNotBlank()) {
                searchKeywords.add(cleaned)
                if (cleaned.contains("collage")) searchKeywords.add(cleaned.replace("collage", "college"))
                if (cleaned.contains("college")) searchKeywords.add(cleaned.replace("college", "collage"))
            }
        }

        for (kw in searchKeywords) {
            val results = db.aayaDao().searchMemory(kw)
            if (results.isNotEmpty()) {
                val item = results.first()
                return "Aapka ${item.key} hai: ${item.value}"
            }

            val notes = db.aayaDao().searchNotes(kw)
            if (notes.isNotEmpty()) {
                val note = notes.first()
                return "Aapke notes me mila: ${note.title} - ${note.content}"
            }
        }

        // 3. Fallback: Check if any stored memory key matches words in user's query
        val allMemories = db.aayaDao().getAllMemoryList()
        for (mem in allMemories) {
            val kLower = mem.key.lowercase(Locale.ROOT)
            if (lower.contains(kLower) || kLower.split(" ").all { lower.contains(it) }) {
                return "Aapka ${mem.key} hai: ${mem.value}"
            }
        }

        return null
    }
}
