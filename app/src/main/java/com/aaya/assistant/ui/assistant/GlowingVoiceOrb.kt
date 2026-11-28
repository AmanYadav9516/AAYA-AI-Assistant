package com.aaya.assistant.ui.assistant

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aaya.assistant.ui.theme.ElectricViolet
import com.aaya.assistant.ui.theme.GoldAccent
import com.aaya.assistant.ui.theme.NeonCyan
import com.aaya.assistant.ui.theme.RadiantPurple
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class CloudParticle(
    val theta: Float,
    val phi: Float,
    val layerScale: Float,
    val phaseOffset: Float,
    val colorIndex: Int
)

/**
 * Jarvis-style 3D Particle Cloud Orb.
 * Renders freely floating mini glowing dots arranged in a 3D spherical cloud
 * that smoothly orbits and reacts dynamically to live voice beats (audioLevelRms).
 */
@Composable
fun GlowingVoiceOrb(
    isListening: Boolean,
    audioLevelRms: Float = 0f,
    size: Dp = 200.dp,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "JarvisCloud")

    val rotationPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 6000 else 11000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "CloudRotation"
    )

    val breathingScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Breathing"
    )

    // Smoothly interpolate voice beat intensity so particle bursts feel liquid
    val targetBeat = if (isListening) (audioLevelRms.coerceIn(0f, 16f) / 16f) else 0f
    val smoothBeat by animateFloatAsState(
        targetValue = targetBeat,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "VoiceBeat"
    )

    // Precompute 90 Fibonacci-sphere particles for uniform, organic Jarvis cloud distribution
    val particles = remember {
        val count = 90
        val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
        List(count) { i ->
            val y = 1f - (i / (count - 1f)) * 2f
            val phi = acos(y.coerceIn(-1f, 1f))
            val theta = goldenAngle * i
            val layer = 0.68f + ((i % 5) * 0.09f)
            CloudParticle(
                theta = theta,
                phi = phi,
                layerScale = layer,
                phaseOffset = (i * 0.27f),
                colorIndex = i % 4
            )
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxRadius = (this.size.minDimension / 2.2f) * breathingScale * (1f + smoothBeat * 0.28f)

            // Ambient liquid-neon halo behind particle cloud
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonCyan.copy(alpha = if (isListening) 0.34f + smoothBeat * 0.2f else 0.16f),
                        ElectricViolet.copy(alpha = if (isListening) 0.20f else 0.09f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius * 1.25f
                ),
                radius = maxRadius * 1.25f,
                center = center
            )

            // Render freely floating 3D cloud dots reacting to voice beat
            for (p in particles) {
                val wobble = sin(rotationPhase * 2f + p.phaseOffset) * (0.06f + smoothBeat * 0.18f)
                val r = maxRadius * (p.layerScale + wobble)
                val rotTheta = p.theta + rotationPhase + (smoothBeat * 0.35f)
                val tiltPhi = p.phi + sin(rotationPhase + p.phaseOffset) * 0.12f

                val x3d = r * sin(tiltPhi) * cos(rotTheta)
                val y3d = r * cos(tiltPhi)
                val z3d = r * sin(tiltPhi) * sin(rotTheta)

                // Perspective depth factor [0.35 .. 1.0]
                val depthNorm = ((z3d / maxRadius) + 1f) * 0.5f
                val alpha = (0.28f + depthNorm * 0.72f).coerceIn(0.2f, 1f)
                val dotRadius = (1.8.dp.toPx() + depthNorm * 2.8.dp.toPx()) * (1f + smoothBeat * 0.55f)

                val dotColor = when (p.colorIndex) {
                    0 -> NeonCyan
                    1 -> RadiantPurple
                    2 -> ElectricViolet
                    else -> if (isListening) GoldAccent else Color.White
                }

                val pos = Offset(center.x + x3d, center.y + y3d)

                // Soft glow around foreground dots
                if (depthNorm > 0.55f) {
                    drawCircle(
                        color = dotColor.copy(alpha = alpha * 0.28f),
                        radius = dotRadius * 2.1f,
                        center = pos
                    )
                }

                drawCircle(
                    color = dotColor.copy(alpha = alpha),
                    radius = dotRadius,
                    center = pos
                )
            }
        }
    }
}
