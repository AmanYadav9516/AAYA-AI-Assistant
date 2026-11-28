package com.aaya.assistant.ui.shield

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aaya.assistant.data.local.AayaDatabase
import com.aaya.assistant.data.local.PreferenceManager
import com.aaya.assistant.data.model.VipContact
import com.aaya.assistant.engine.shield.OtpAndVipShieldManager
import com.aaya.assistant.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun AayaShieldDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferenceManager(context) }
    val db = remember { AayaDatabase.getInstance(context) }

    var hasNotifPermission by remember {
        mutableStateOf(OtpAndVipShieldManager.isNotificationListenerEnabled(context))
    }
    var otpEnabled by remember { mutableStateOf(prefs.isOtpReaderEnabled) }
    var autoClearOtp by remember { mutableStateOf(prefs.autoClearOtpEnabled) }
    var vipShieldEnabled by remember { mutableStateOf(prefs.vipShieldEnabled) }
    var emergencyBypass by remember { mutableStateOf(prefs.emergencyKeywordBypassEnabled) }
    var vipWhatsApp by remember { mutableStateOf(prefs.vipWhatsAppAllowed) }
    var vipSms by remember { mutableStateOf(prefs.vipSmsAllowed) }

    val latestOtp by OtpAndVipShieldManager.latestOtp.collectAsState()
    val vipContacts by db.aayaDao().getAllVipContacts().collectAsState(initial = emptyList())

    var showAddVipForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newRelation by remember { mutableStateOf("Father") }
    var newVibPattern by remember { mutableStateOf("DOUBLE_PULSE") }

    val relations = listOf("Father", "Mother", "Boss", "Best Friend", "Spouse", "Doctor", "Professor")
    val vibPatterns = listOf("DOUBLE_PULSE", "HEARTBEAT", "STEADY", "URGENT")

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
            border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "🛡️ OTP & VIP Shield",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary
                        )
                        Text(
                            text = "100% On-Device Privacy • Intelligent Filter",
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
                    // 1. Notification Access Banner
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (hasNotifPermission) Color(0xFF00E676).copy(alpha = 0.12f)
                                else Color(0xFFFF5252).copy(alpha = 0.14f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (hasNotifPermission) Color(0xFF00E676).copy(alpha = 0.45f)
                                    else Color(0xFFFF5252).copy(alpha = 0.5f),
                                    RoundedCornerShape(16.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (hasNotifPermission) Icons.Default.VerifiedUser else Icons.Default.NotificationsOff,
                                    contentDescription = null,
                                    tint = if (hasNotifPermission) Color(0xFF00E676) else Color(0xFFFF5252)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (hasNotifPermission) "Notification Shield Active" else "Notification Access Needed",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (hasNotifPermission) "Listening locally for OTPs & VIP alerts"
                                        else "Grant access to detect OTPs & filter VIP messages",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                                TextButton(onClick = {
                                    OtpAndVipShieldManager.openNotificationListenerSettings(context)
                                    hasNotifPermission = OtpAndVipShieldManager.isNotificationListenerEnabled(context)
                                }) {
                                    Text(
                                        text = if (hasNotifPermission) "Refresh" else "Enable",
                                        color = NeonCyan,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // 2. Smart OTP Vault Card
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, NeonCyan.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🔐 Smart OTP Vault", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF00E676).copy(alpha = 0.16f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text("ZERO CLOUD", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF00E676))
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                val activeOtp = latestOtp
                                if (activeOtp != null) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NeonCyan.copy(alpha = 0.12f))
                                            .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(activeOtp.senderOrApp, fontSize = 11.sp, color = TextSecondary)
                                            Text(
                                                text = activeOtp.code,
                                                fontSize = 22.sp,
                                                fontWeight = FontWeight.Black,
                                                color = NeonCyan,
                                                letterSpacing = 4.sp
                                            )
                                        }
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("AAYA OTP", activeOtp.code))
                                            Toast.makeText(context, "OTP ${activeOtp.code} copied!", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy OTP", tint = NeonCyan)
                                        }
                                        IconButton(onClick = { OtpAndVipShieldManager.clearOtpAndNotification() }) {
                                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear OTP", tint = Color(0xFFFF5252))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                ShieldToggleRow(
                                    title = "Detect Incoming OTPs",
                                    subtitle = "Identifies banking & delivery codes locally",
                                    checked = otpEnabled,
                                    onCheckedChange = {
                                        otpEnabled = it
                                        prefs.isOtpReaderEnabled = it
                                    }
                                )
                                ShieldToggleRow(
                                    title = "Auto-Clear Old OTP Notifications",
                                    subtitle = "Removes OTP banner from status bar after 2 min",
                                    checked = autoClearOtp,
                                    onCheckedChange = {
                                        autoClearOtp = it
                                        prefs.autoClearOtpEnabled = it
                                    }
                                )
                            }
                        }
                    }

                    // 3. VIP Notification Shield Card
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, RadiantPurple.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("⭐ VIP Notification Shield", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                Text(
                                    text = "Silence distracting alerts, allow VIPs & urgent messages",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                ShieldToggleRow(
                                    title = "VIP Shield Mode",
                                    subtitle = "Mute non-VIP notifications (saves them to Digest)",
                                    checked = vipShieldEnabled,
                                    onCheckedChange = {
                                        vipShieldEnabled = it
                                        prefs.vipShieldEnabled = it
                                    }
                                )
                                ShieldToggleRow(
                                    title = "Emergency Keyword Bypass",
                                    subtitle = "Allow urgent/hospital/SOS alerts even in silent mode",
                                    checked = emergencyBypass,
                                    onCheckedChange = {
                                        emergencyBypass = it
                                        prefs.emergencyKeywordBypassEnabled = it
                                    }
                                )
                                ShieldToggleRow(
                                    title = "WhatsApp VIP Rules",
                                    subtitle = "Apply VIP & custom vibration to WhatsApp",
                                    checked = vipWhatsApp,
                                    onCheckedChange = {
                                        vipWhatsApp = it
                                        prefs.vipWhatsAppAllowed = it
                                    }
                                )
                                ShieldToggleRow(
                                    title = "SMS VIP Rules",
                                    subtitle = "Apply VIP & custom vibration to SMS",
                                    checked = vipSms,
                                    onCheckedChange = {
                                        vipSms = it
                                        prefs.vipSmsAllowed = it
                                    }
                                )
                            }
                        }
                    }

                    // 4. VIP & Relationship Contacts Section
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "👥 VIP & Relationship Contacts (${vipContacts.size})",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            TextButton(onClick = { showAddVipForm = !showAddVipForm }) {
                                Text(
                                    text = if (showAddVipForm) "Cancel" else "+ Add VIP",
                                    color = NeonCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (showAddVipForm) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newName,
                                        onValueChange = { newName = it },
                                        label = { Text("Contact Name (e.g. Papa, Sahil)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = newPhone,
                                        onValueChange = { newPhone = it },
                                        label = { Text("Phone Number (Optional)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text("Relationship:", fontSize = 12.sp, color = TextSecondary)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        relations.forEach { rel ->
                                            FilterChip(
                                                selected = newRelation == rel,
                                                onClick = { newRelation = rel },
                                                label = { Text(rel, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                    Text("Haptic Vibration Signature:", fontSize = 12.sp, color = TextSecondary)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        vibPatterns.forEach { pat ->
                                            FilterChip(
                                                selected = newVibPattern == pat,
                                                onClick = {
                                                    newVibPattern = pat
                                                    OtpAndVipShieldManager.triggerVipVibration(context, pat)
                                                },
                                                label = { Text(pat, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            if (newName.isNotBlank()) {
                                                scope.launch {
                                                    db.aayaDao().insertVipContact(
                                                        VipContact(
                                                            name = newName.trim(),
                                                            phoneNumber = newPhone.trim(),
                                                            relationship = newRelation,
                                                            vibrationPattern = newVibPattern
                                                        )
                                                    )
                                                    newName = ""
                                                    newPhone = ""
                                                    showAddVipForm = false
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Save VIP Contact", color = DeepIndigoBg, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    items(vipContacts, key = { it.id }) { vip ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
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
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(RadiantPurple.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = vip.name.take(1).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        color = NeonCyan
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(vip.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                    Text(
                                        text = "${vip.relationship} • ${vip.vibrationPattern}",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                                IconButton(onClick = {
                                    OtpAndVipShieldManager.triggerVipVibration(context, vip.vibrationPattern)
                                }) {
                                    Icon(Icons.Default.Vibration, contentDescription = "Test Vibration", tint = NeonCyan)
                                }
                                IconButton(onClick = {
                                    scope.launch { db.aayaDao().deleteVipContact(vip) }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove VIP", tint = Color(0xFFFF5252))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(subtitle, fontSize = 11.sp, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = DeepIndigoBg,
                checkedTrackColor = NeonCyan
            )
        )
    }
}
