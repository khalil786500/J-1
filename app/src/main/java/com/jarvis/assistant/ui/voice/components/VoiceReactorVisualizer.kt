package com.jarvis.assistant.ui.voice.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.ui.theme.JarvisPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VoiceReactorVisualizer(
    sessionState: VoiceSessionState,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val palette = JarvisPalette.colors

    val primaryColor by animateColorAsState(
        targetValue = when (sessionState) {
            VoiceSessionState.IDLE -> palette.neonCyan
            VoiceSessionState.LISTENING -> palette.successGreen
            VoiceSessionState.PROCESSING -> palette.warningAmber
            VoiceSessionState.THINKING -> palette.electricBlue
            VoiceSessionState.SPEAKING -> palette.neonCyan
            VoiceSessionState.ERROR -> MaterialTheme.colorScheme.error
        },
        animationSpec = tween(durationMillis = if (palette.animationsEnabled) 320 else 0),
        label = "voiceReactorColor"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (sessionState) {
            VoiceSessionState.LISTENING -> palette.neonCyan
            VoiceSessionState.SPEAKING -> palette.electricBlue
            VoiceSessionState.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
            else -> palette.electricBlue
        },
        animationSpec = tween(durationMillis = if (palette.animationsEnabled) 320 else 0),
        label = "voiceSecondaryColor"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 90),
        label = "rmsSmooth"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "voiceReactorLoop")

    val outerRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (sessionState) {
                    VoiceSessionState.THINKING, VoiceSessionState.PROCESSING -> 2200
                    VoiceSessionState.LISTENING, VoiceSessionState.SPEAKING -> 3800
                    else -> 10000
                },
                easing = LinearEasing
            )
        ),
        label = "voiceOuterSpin"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing)
        ),
        label = "voiceWavePhase"
    )

    val corePulse by infiniteTransition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (sessionState == VoiceSessionState.SPEAKING || sessionState == VoiceSessionState.THINKING) 520 else 1500,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voiceCorePulse"
    )

    val animOuter = if (palette.animationsEnabled) outerRotation else 15f
    val animPhase = if (palette.animationsEnabled) wavePhase else 0f
    val animPulse = if (palette.animationsEnabled) corePulse else 0.94f
    val glowFactor = if (palette.glowEffectsEnabled) 1f else 0.3f
    val desc = stringResource(R.string.cd_voice_reactor)

    Box(
        modifier = modifier.semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = minDim * 0.32f

            // Ambient radial reactor aura
            val auraScale = 1f + smoothedRms * 0.25f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.28f * glowFactor * animPulse),
                        secondaryColor.copy(alpha = 0.12f * glowFactor),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f * auraScale
                ),
                radius = minDim * 0.50f * auraScale,
                center = center
            )

            // 36-bar circular audio visualizer ring
            val barCount = 36
            val barStartRadius = baseRadius * 1.06f
            val maxBarLength = minDim * 0.14f

            for (i in 0 until barCount) {
                val angleDeg = i * (360f / barCount)
                val angleRad = Math.toRadians(angleDeg.toDouble())
                val harmonic = (0.5f + 0.5f * sin(animPhase + i * 0.55f)).coerceIn(0f, 1f)

                val energy = when (sessionState) {
                    VoiceSessionState.LISTENING -> (0.22f + smoothedRms * 0.68f * (0.5f + 0.5f * harmonic))
                    VoiceSessionState.SPEAKING -> (0.25f + 0.65f * harmonic)
                    VoiceSessionState.THINKING, VoiceSessionState.PROCESSING -> (0.18f + 0.35f * harmonic)
                    VoiceSessionState.ERROR -> 0.16f
                    VoiceSessionState.IDLE -> 0.10f + 0.06f * harmonic
                }.coerceIn(0.08f, 1f)

                val barLen = maxBarLength * energy
                val start = Offset(
                    center.x + (cos(angleRad) * barStartRadius).toFloat(),
                    center.y + (sin(angleRad) * barStartRadius).toFloat()
                )
                val end = Offset(
                    center.x + (cos(angleRad) * (barStartRadius + barLen)).toFloat(),
                    center.y + (sin(angleRad) * (barStartRadius + barLen)).toFloat()
                )
                drawLine(
                    color = if (i % 2 == 0) primaryColor.copy(alpha = 0.85f) else secondaryColor.copy(alpha = 0.65f),
                    start = start,
                    end = end,
                    strokeWidth = minDim * 0.015f,
                    cap = StrokeCap.Round
                )
            }

            // Rotating segmented tactical ring
            rotate(degrees = animOuter, pivot = center) {
                val arcRadius = baseRadius * 0.94f
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                for (i in 0 until 4) {
                    drawArc(
                        color = primaryColor.copy(alpha = 0.88f),
                        startAngle = i * 90f + 12f,
                        sweepAngle = 60f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = minDim * 0.018f, cap = StrokeCap.Round)
                    )
                }
            }

            // Counter-rotating inner ring
            rotate(degrees = -animOuter * 1.4f, pivot = center) {
                val innerRadius = baseRadius * 0.72f
                val innerSize = Size(innerRadius * 2f, innerRadius * 2f)
                val topLeft = Offset(center.x - innerRadius, center.y - innerRadius)
                for (i in 0 until 3) {
                    drawArc(
                        color = secondaryColor.copy(alpha = 0.80f),
                        startAngle = i * 120f + 18f,
                        sweepAngle = 76f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = innerSize,
                        style = Stroke(width = minDim * 0.014f, cap = StrokeCap.Round)
                    )
                }
            }

            // Luminous center core
            val coreRadius = baseRadius * 0.44f * animPulse * (1f + smoothedRms * 0.16f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        primaryColor.copy(alpha = 0.88f),
                        secondaryColor.copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = coreRadius * 1.35f
                ),
                radius = coreRadius * 1.35f,
                center = center
            )
        }
    }
}
