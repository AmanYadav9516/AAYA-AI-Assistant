package com.aaya.assistant.ui.autocare

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.aaya.assistant.data.local.PreferenceManager
import com.aaya.assistant.engine.device.BatteryIntelligenceEngine
import com.aaya.assistant.engine.device.NetworkIntelligenceEngine
import com.aaya.assistant.engine.lifestyle.SmartRoutineAndSleepManager
import com.aaya.assistant.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun AutoCareHubDialog(
    onDismiss: () -> Unit,
    onSpeakText: (String) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager(context) }

    LaunchedEffect(Unit) {
        BatteryIntelligenceEngine.getLiveBatteryInfo(context)
        NetworkIntelligenceEngine.refreshCurrentStatus(context)
    }

    val batteryState by BatteryIntelligenceEngine.state.collectAsState()
    val networkState by NetworkIntelligenceEngine.state.collectAsState()

    var activeMode by remember { mutableStateOf(prefs.activeRoutineMode) }
    var thresholdPct by remember { mutableFloatStateOf(prefs.batteryAlertThreshold.toFloat()) }
    var healthAlert by remember { mutableStateOf(prefs.batteryHealthAlertEnabled) }
    var fastDrainAlert by remember { mutableStateOf(prefs.fastDrainAlertEnabled) }
    var networkMonitor by remember { mutableStateOf(prefs.networkMonitorEnabled) }
    var networkHistory by remember { mutableStateOf(prefs.networkLocalHistoryEnabled) }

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
            border = androidx.compose.foundation.BorderStroke(1.dp, RadiantPurple.copy(alpha = 0.5f))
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
                            text = "⚡ Routines & Auto-Care",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary
                        )
                        Text(
                            text = "Smart Routines • Sleep • Battery & Network Intel",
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
                    // 1. Smart Routines & Sleep Card
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, RadiantPurple.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🎯 Smart Routines & Sleep", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(NeonCyan.copy(alpha = 0.16f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(activeMode, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = NeonCyan)
                                    }
                                }
                                Text(
                                    text = "Automatically saves & restores your previous ringer/DND state",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            val msg = SmartRoutineAndSleepManager.activateClassRoutine(context)
                                            activeMode = prefs.activeRoutineMode
                                            onSpeakText(msg)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = RadiantPurple),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text("🎓 Class", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = {
                                            val msg = SmartRoutineAndSleepManager.activateSleepMode(context)
                                            activeMode = prefs.activeRoutineMode
                                            onSpeakText(msg)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3949AB)),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text("🌙 Sleep", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val msg = SmartRoutineAndSleepManager.restorePreviousState(context)
                                            activeMode = prefs.activeRoutineMode
                                            Toast.makeText(context, "Restored!", Toast.LENGTH_SHORT).show()
                                            onSpeakText(msg)
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text("🔄 Restore", fontSize = 12.sp, color = NeonCyan)
                                    }
                                }
                            }
                        }
                    }

                    // 2. Battery Intelligence Card
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF00E676).copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🔋 Battery Intelligence", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    Text(
                                        text = "${batteryState.levelPct}% • ${batteryState.statusSummary}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (batteryState.isFastDrainWarning) Color(0xFFFF5252) else Color(0xFF00E676)
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Low Battery Alert Threshold: ${thresholdPct.roundToInt()}%",
                                    fontSize = 12.sp,
                                    color = TextPrimary
                                )
                                Slider(
                                    value = thresholdPct,
                                    onValueChange = { thresholdPct = it },
                                    onValueChangeFinished = {
                                        prefs.batteryAlertThreshold = thresholdPct.roundToInt()
                                    },
                                    valueRange = 10f..40f,
                                    steps = 5,
                                    colors = SliderDefaults.colors(
                                        thumbColor = NeonCyan,
                                        activeTrackColor = NeonCyan
                                    )
                                )

                                AutoCareToggleRow(
                                    title = "85% Battery Health Alert",
                                    subtitle = "Notify when charging reaches 85% to extend battery life",
                                    checked = healthAlert,
                                    onCheckedChange = {
                                        healthAlert = it
                                        prefs.batteryHealthAlertEnabled = it
                                    }
                                )
                                AutoCareToggleRow(
                                    title = "Fast Drain Detector",
                                    subtitle = "Warn when battery drops faster than 18%/hr",
                                    checked = fastDrainAlert,
                                    onCheckedChange = {
                                        fastDrainAlert = it
                                        prefs.fastDrainAlertEnabled = it
                                    }
                                )
                            }
                        }
                    }

                    // 3. Network Intelligence Card
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = GlassSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, NeonCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("📶 Network Intelligence", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    Text(
                                        text = "${networkState.transport} • ${if (networkState.isWeakOrPoor) "Weak" else "Strong"}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (networkState.isWeakOrPoor) Color(0xFFFFB74D) else NeonCyan
                                    )
                                }
                                Text(
                                    text = "Distinguishes signal bars from actual validated internet throughput",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                AutoCareToggleRow(
                                    title = "Weak Signal & Recovery Alerts",
                                    subtitle = "Notify on prolonged poor signal and when it recovers",
                                    checked = networkMonitor,
                                    onCheckedChange = {
                                        networkMonitor = it
                                        prefs.networkMonitorEnabled = it
                                    }
                                )
                                AutoCareToggleRow(
                                    title = "Local Weak-Zone History",
                                    subtitle = "Log poor connectivity times locally on-device",
                                    checked = networkHistory,
                                    onCheckedChange = {
                                        networkHistory = it
                                        prefs.networkLocalHistoryEnabled = it
                                    }
                                )

                                if (networkHistory && networkState.recentWeakEvents.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("Recent Weak Events:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                    networkState.recentWeakEvents.take(4).forEach { log ->
                                        Text("• $log", fontSize = 11.sp, color = Color(0xFFFFB74D))
                                    }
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
private fun AutoCareToggleRow(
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
