package com.aaya.assistant.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "aaya_blocked_contacts")
data class BlockedContact(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val phoneNumber: String,
    val blockType: String = "PERMANENT", // PERMANENT, TEMPORARY, SCHEDULED
    val expiresAtMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)
