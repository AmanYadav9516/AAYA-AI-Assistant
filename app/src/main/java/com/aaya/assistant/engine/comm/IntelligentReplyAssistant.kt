package com.aaya.assistant.engine.comm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReplyDraftRequest(
    val recipientName: String,
    val phoneNumber: String,
    val contextHint: String,
    val drafts: Map<String, String>
)

object IntelligentReplyAssistant {

    private val _pendingReplyPopup = MutableStateFlow<ReplyDraftRequest?>(null)
    val pendingReplyPopup: StateFlow<ReplyDraftRequest?> = _pendingReplyPopup.asStateFlow()

    fun openDraftPopup(recipientName: String, phoneNumber: String, contextHint: String = "") {
        val drafts = buildContextualDrafts(recipientName, contextHint)
        _pendingReplyPopup.value = ReplyDraftRequest(
            recipientName = recipientName,
            phoneNumber = phoneNumber,
            contextHint = contextHint,
            drafts = drafts
        )
    }

    fun dismissDraftPopup() {
        _pendingReplyPopup.value = null
    }

    fun buildContextualDrafts(recipientName: String, contextHint: String): Map<String, String> {
        val isFormal = recipientName.contains("prof", ignoreCase = true) ||
            recipientName.contains("sir", ignoreCase = true) ||
            recipientName.contains("boss", ignoreCase = true) ||
            recipientName.contains("dr", ignoreCase = true)

        val topic = if (contextHint.isNotBlank()) " regarding $contextHint" else ""

        return mapOf(
            "Professional" to if (isFormal) {
                "Respected $recipientName, thank you for reaching out$topic. I have noted this and will follow up promptly."
            } else {
                "Hi $recipientName, thanks for the update$topic. I'll get back to you shortly."
            },
            "Short" to "Got it $recipientName, will update you soon!",
            "Hindi / Polite" to if (isFormal) {
                "Namaste $recipientName ji, aapka message mil gaya$topic. Main thodi der me aapko update karta hu."
            } else {
                "Haan $recipientName, message mil gaya. Abhi thoda busy hu, thodi der me baat karte hain."
            },
            "Friendly" to "Hey $recipientName! Saw your message$topic — let's catch up in a bit!"
        )
    }
}
