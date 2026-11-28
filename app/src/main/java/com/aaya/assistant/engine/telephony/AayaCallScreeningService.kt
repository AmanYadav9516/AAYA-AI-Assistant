package com.aaya.assistant.engine.telephony

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.aaya.assistant.data.local.AayaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.Q)
class AayaCallScreeningService : CallScreeningService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onScreenCall(callDetails: Call.Details) {
        val rawNumber = callDetails.handle?.schemeSpecificPart ?: ""
        val cleanIncoming = rawNumber.replace("[^0-9]".toRegex(), "")

        if (cleanIncoming.length < 6) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        scope.launch {
            try {
                val db = AayaDatabase.getInstance(applicationContext)
                val blockedList = db.aayaDao().getAllBlockedContactsSync()
                val now = System.currentTimeMillis()

                var isBlocked = false
                for (blocked in blockedList) {
                    if (blocked.expiresAtMs != null && now > blocked.expiresAtMs) {
                        db.aayaDao().deleteBlockedContact(blocked)
                        continue
                    }
                    val cleanBlocked = blocked.phoneNumber.replace("[^0-9]".toRegex(), "")
                    if (cleanBlocked.length >= 6 &&
                        (cleanIncoming.endsWith(cleanBlocked.takeLast(8)) ||
                            cleanBlocked.endsWith(cleanIncoming.takeLast(8)))
                    ) {
                        isBlocked = true
                        break
                    }
                }

                val response = if (isBlocked) {
                    CallResponse.Builder()
                        .setDisallowCall(true)
                        .setRejectCall(true)
                        .setSkipCallLog(false)
                        .setSkipNotification(true)
                        .build()
                } else {
                    CallResponse.Builder().build()
                }
                respondToCall(callDetails, response)
            } catch (_: Exception) {
                respondToCall(callDetails, CallResponse.Builder().build())
            }
        }
    }
}
