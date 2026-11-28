package com.aaya.assistant.ui.systum

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aaya.assistant.ui.theme.*

private data class FeatureHighlight(
    val title: String,
    val description: String,
    val badge: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun WhatsNewAndUpcomingDialog(
    initialTab: Int = 0, // 0 = What's New, 1 = Upcoming Updates
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(initialTab) }

    val infiniteTransition = rememberInfiniteTransition(label = "UpcomingGlow")
    val shimmerAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ShimmerAlpha"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "GlowPulse"
    )

    val currentModelFeatures = remember {
        listOf(
            FeatureHighlight(
                "Jarvis 3D Particle Cloud",
                "Freely floating mini neon dots on Home that orbit in 3D and react live to your voice beat.",
                "NEW UI",
                Icons.Default.AutoAwesome,
                NeonCyan
            ),
            FeatureHighlight(
                "Smart OTP Vault (Zero Cloud)",
                "Detects banking & app OTPs 100% on-device with 1-tap copy, headset privacy & auto-clear.",
                "PHASE 1",
                Icons.Default.Security,
                Color(0xFF00E676)
            ),
            FeatureHighlight(
                "VIP Shield & Custom Haptics",
                "Silence distractions while Parents, Boss & Urgent messages break through with custom vibrations.",
                "PHASE 1",
                Icons.Default.Star,
                GoldAccent
            ),
            FeatureHighlight(
                "Relationship-Aware Contacts",
                "Natural Hindi & English mapping for Papa, Mummy, Boss, Best Friend & Professor.",
                "PHASE 1",
                Icons.Default.People,
                RadiantPurple
            ),
            FeatureHighlight(
                "Smart Routines & Sleep Manager",
                "1-command Class & Sleep modes that snapshot & restore your exact previous audio settings.",
                "PHASE 2",
                Icons.Default.Bedtime,
                Color(0xFF7986CB)
            ),
            FeatureHighlight(
                "Battery & Network Intelligence",
                "Custom low-battery thresholds, 85% health alerts, fast-drain detector & poor network recovery.",
                "PHASE 2",
                Icons.Default.BatteryChargingFull,
                Color(0xFF00E676)
            ),
            FeatureHighlight(
                "Smart Call Blocker & Missed Call SMS",
                "Android CallScreeningService blocking (permanent/temporary) + anti-duplicate missed call replies.",
                "PHASE 3",
                Icons.Default.PhoneInTalk,
                Color(0xFFFF5252)
            ),
            FeatureHighlight(
                "AI Notification Digest & Reply Studio",
                "\"Tell me what I missed\" summaries + glowing liquid-glass draft popup (Professional/Hindi/Short).",
                "PHASE 3",
                Icons.Default.MarkChatRead,
                NeonCyan
            )
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF090C22).copy(alpha = 0.97f),
            border = androidx.compose.foundation.BorderStroke(
                1.5.dp,
                Brush.linearGradient(listOf(NeonCyan, RadiantPurple, ElectricViolet))
            )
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
                            text = "AAYA NEURAL v3.5.0",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonCyan,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            text = if (selectedTab == 0) "What's New in Current Model" else "Upcoming Lab & Updates",
                            fontFamily = FontFamily.Serif,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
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

                // Liquid Glass Segmented Switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(GlassSurface)
                        .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("✨ What's New", "🚀 Upcoming Updates").forEachIndexed { idx, label ->
                        val active = selectedTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (active) Brush.horizontalGradient(listOf(NeonCyan.copy(alpha = 0.25f), RadiantPurple.copy(alpha = 0.35f)))
                                    else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                )
                                .border(
                                    width = if (active) 1.dp else 0.dp,
                                    color = if (active) NeonCyan.copy(alpha = 0.7f) else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedTab = idx }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                                color = if (active) NeonCyan else TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (selectedTab == 0) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(currentModelFeatures) { feat ->
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = GlassSurface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, feat.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(feat.accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(feat.icon, contentDescription = null, tint = feat.accent, modifier = Modifier.size(22.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = feat.title,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(feat.accent.copy(alpha = 0.18f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = feat.badge,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = feat.accent
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(feat.description, fontSize = 11.sp, color = TextSecondary, lineHeight = 15.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Animated Hero Banner
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                ElectricViolet.copy(alpha = 0.25f),
                                                NeonCyan.copy(alpha = 0.15f),
                                                RadiantPurple.copy(alpha = 0.25f)
                                            )
                                        )
                                    )
                                    .border(
                                        1.5.dp,
                                        Brush.horizontalGradient(listOf(NeonCyan, GoldAccent, RadiantPurple)),
                                        RoundedCornerShape(22.dp)
                                    )
                                    .padding(22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "✨ SPECIAL FEATURE INCOMING ✨",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = GoldAccent,
                                        letterSpacing = 1.5.sp,
                                        modifier = Modifier.alpha(shimmerAlpha)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "A New Special Feature Is Getting Ready For You...",
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = (20 * glowPulse).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.alpha(shimmerAlpha)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Our next neural wave is under active lab calibration for zero-lag real-world magic.",
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        // Mini Details of AAYA Audio Jam
                        item {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = GlassSurface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, NeonCyan.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Podcasts, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(24.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("📡 AAYA Audio Jam (Mini Overview)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                            Text("STATUS: DIRECT BYTE STREAMING UPGRADE IN PROGRESS", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = GoldAccent)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "• Zero-App WebCast: Friends scan QR or open local Wi-Fi link in Chrome/Safari.\n" +
                                            "• Unlimited Receivers: Connect multiple phones, laptops & tablets simultaneously.\n" +
                                            "• Upcoming Upgrade: Direct socket byte-buffering for local MP3/MPEG playback + 1-tap browser audio unlock.",
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }

                        // Other Upcoming Specials
                        item {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = GlassSurface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, RadiantPurple.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("🔮 On the Horizon", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                    Text("🎵 Shazam-Style Music Recognition — Identify any song playing nearby in 3 seconds.", fontSize = 12.sp, color = TextSecondary)
                                    Text("🗣️ 99% Natural Human Voice — Ultra-realistic conversational voice with live emotion & breathing.", fontSize = 12.sp, color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
