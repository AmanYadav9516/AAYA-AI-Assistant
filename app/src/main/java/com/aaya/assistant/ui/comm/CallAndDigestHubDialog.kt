package com.aaya.assistant.ui.comm

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aaya.assistant.data.local.AayaDatabase
import com.aaya.assistant.data.local.PreferenceManager
import com.aaya.assistant.data.model.BlockedContact
import com.aaya.assistant.engine.comm.IntelligentReplyAssistant
import com.aaya.assistant.engine.shield.OtpAndVipShieldManager
import com.aaya.assistant.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun CallAndDigestHubDialog(
    onDismiss: () -> Unit,
    onSpeakText: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferenceManager(context) }
    val db = remember { AayaDatabase.getInstance(context) }

    val blockedContacts by db.aayaDao().getAllBlockedContacts().collectAsState(initial = emptyList())
    val digestItems by OtpAndVipShieldManager.digestItems.collectAsState()

    var missedAutoReply by remember { mutableStateOf(prefs.missedCallAutoReplyEnabled) }
    var missedReplyText by remember { mutableStateOf(prefs.missedCallReplyText) }

    var showBlockForm by remember { mutableStateOf(false) }
    var blockName by remember { mutableStateOf("") }
    var blockPhone by remember { mutableStateOf("") }
    var isTemp2Hours by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(26.dp),
            color = DeepIndigoBg,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                Brush.linearGradient(listOf(NeonCyan, ElectricViolet))
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "📞 Call, Digest & Reply Hub",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary
                        )
                        Text(
                            text = "Call Blocker • Missed Call Auto-SMS • AI Digest",
                            fontSize = 11.sp,
                            color = NeonCyan
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. AI Notification Digest ("What I Missed")
                    item {
                        val vipCount = digestItems.count { it.category == "VIP" || it.category == "URGENT" }
                        val groupCount = digestItems.count { it.category == "GROUP" }
                        val missedCount = digestItems.count { it.category == "MISSED_CALL" }
                        val promoCount = digestItems.count { it.category == "PROMO" }

                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("📰 What You Missed (${digestItems.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    TextButton(onClick = {
                                        val summary = if (digestItems.isEmpty()) {
                                            "You haven't missed any notifications yet."
                                        } else {
                                            "Here is your digest: $vipCount VIP or urgent messages, $missedCount missed calls, $groupCount group messages, and $promoCount promotional alerts."
                                        }
                                        onSpeakText(summary)
                                    }) {
                                        Text("Speak 🔊", color = NeonCyan, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(
                                    text = "VIP/Urgent: $vipCount  •  Missed Calls: $missedCount  •  Groups: $groupCount  •  Promo: $promoCount",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                                if (digestItems.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    digestItems.takeLast(4).reversed().forEach { item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "[${item.category}] ${item.title}",
                                                fontSize = 12.sp,
                                                color = TextPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    IntelligentReplyAssistant.openDraftPopup(item.title, "", item.text)
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                            ) {
                                                Text("Reply", fontSize = 11.sp, color = NeonCyan)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Smart Missed Call Assistant
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, RadiantPurple.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("📲 Missed Call Auto-Reply", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                        Text("Sends SMS automatically on missed calls (30m cooldown)", fontSize = 11.sp, color = TextSecondary)
                                    }
                                    Switch(
                                        checked = missedAutoReply,
                                        onCheckedChange = {
                                            missedAutoReply = it
                                            prefs.missedCallAutoReplyEnabled = it
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = DeepIndigoBg, checkedTrackColor = NeonCyan)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = missedReplyText,
                                    onValueChange = {
                                        missedReplyText = it
                                        prefs.missedCallReplyText = it
                                    },
                                    label = { Text("Auto-Reply Message") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    // 3. Smart Call Manager & Blocklist
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFFFF5252).copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🚫 Smart Call Blocker (${blockedContacts.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    TextButton(onClick = { showBlockForm = !showBlockForm }) {
                                        Text(if (showBlockForm) "Cancel" else "+ Block", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(
                                    text = "Set AAYA as Caller ID & Spam App in Android settings for automatic blocking",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    TextButton(onClick = {
                                        val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                                        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                                            val intent = rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "Open Settings -> Default Apps -> Caller ID & Spam", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }) {
                                        Text("Enable Call Screening Role →", color = NeonCyan, fontSize = 12.sp)
                                    }
                                }

                                if (showBlockForm) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = blockName,
                                        onValueChange = { blockName = it },
                                        label = { Text("Name (e.g. Sahil)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = blockPhone,
                                        onValueChange = { blockPhone = it },
                                        label = { Text("Phone Number") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = isTemp2Hours, onCheckedChange = { isTemp2Hours = it })
                                        Text("Temporary Block (2 Hours)", fontSize = 12.sp, color = TextPrimary)
                                    }
                                    Button(
                                        onClick = {
                                            if (blockName.isNotBlank() && blockPhone.isNotBlank()) {
                                                scope.launch {
                                                    val exp = if (isTemp2Hours) System.currentTimeMillis() + 2 * 3600_000L else null
                                                    db.aayaDao().insertBlockedContact(
                                                        BlockedContact(
                                                            name = blockName.trim(),
                                                            phoneNumber = blockPhone.trim(),
                                                            blockType = if (isTemp2Hours) "TEMPORARY" else "PERMANENT",
                                                            expiresAtMs = exp
                                                        )
                                                    )
                                                    blockName = ""
                                                    blockPhone = ""
                                                    showBlockForm = false
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Add to Blocklist", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    items(blockedContacts, key = { it.id }) { blocked ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Block, contentDescription = null, tint = Color(0xFFFF5252))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(blocked.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                    Text("${blocked.phoneNumber} • ${blocked.blockType}", fontSize = 11.sp, color = TextSecondary)
                                }
                                IconButton(onClick = {
                                    scope.launch { db.aayaDao().deleteBlockedContact(blocked) }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Unblock", tint = NeonCyan)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
