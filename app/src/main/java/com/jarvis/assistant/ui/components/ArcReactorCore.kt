package com.jarvis.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisPalette
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArcReactorCore(
    status: AssistantStatus,
    modifier: Modifier = Modifier,
    ambientAlpha: Float = 1f
) {
    val palette = JarvisPalette.colors
    val targetCoreColor = when (status) {
        AssistantStatus.READY -> palette.neonCyan
        AssistantStatus.THINKING -> palette.electricBlue
        AssistantStatus.IDLE_NO_KEY -> palette.warningAmber
        AssistantStatus.ERROR -> MaterialTheme.colorScheme.error
        AssistantStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val coreColor by animateColorAsState(
        targetValue = targetCoreColor,
        animationSpec = tween(durationMillis = if (palette.animationsEnabled) 450 else 0),
        label = "reactorCoreColor"
    )

    val secondaryColor by animateColorAsState(
        targetValue = if (status == AssistantStatus.THINKING) palette.neonCyan else palette.electricBlue,
        animationSpec = tween(durationMillis = if (palette.animationsEnabled) 450 else 0),
        label = "reactorSecondaryColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "arcReactorTransition")

    val animatedOuter by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 2800 else 9000,
                easing = LinearEasing
            )
        ),
        label = "outerRotation"
    )

    val animatedInner by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 1800 else 6500,
                easing = LinearEasing
            )
        ),
        label = "innerRotation"
    )

    val animatedPulse by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 650 else 1900,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val rotationOuter = if (palette.animationsEnabled) animatedOuter else 18f
    val rotationInner = if (palette.animationsEnabled) animatedInner else -24f
    val pulse = if (palette.animationsEnabled) animatedPulse else 0.9f
    val haloFactor = if (palette.glowEffectsEnabled) 1f else 0.35f

    val reactorDesc = stringResource(R.string.cd_reactor_core)

    Box(
        modifier = modifier.semantics { contentDescription = reactorDesc },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = minDim * 0.46f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = 0.28f * pulse * ambientAlpha * haloFactor),
                        secondaryColor.copy(alpha = 0.10f * ambientAlpha * haloFactor),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f
                ),
                radius = minDim * 0.50f,
                center = center
            )

            drawCircle(
                color = coreColor.copy(alpha = 0.22f * ambientAlpha),
                radius = outerRadius,
                center = center,
                style = Stroke(width = minDim * 0.012f)
            )

            rotate(degrees = rotationOuter, pivot = center) {
                val arcRadius = outerRadius * 0.90f
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val strokeWidth = minDim * 0.022f

                for (i in 0 until 4) {
                    drawArc(
                        color = coreColor.copy(alpha = 0.80f * ambientAlpha),
                        startAngle = i * 90f + 10f,
                        sweepAngle = 62f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                val tickOuter = outerRadius * 0.98f
                val tickInner = outerRadius * 0.92f
                for (deg in 0 until 360 step 30) {
                    val rad = Math.toRadians(deg.toDouble())
                    val start = Offset(
                        center.x + (cos(rad) * tickInner).toFloat(),
                        center.y + (sin(rad) * tickInner).toFloat()
                    )
                    val end = Offset(
                        center.x + (cos(rad) * tickOuter).toFloat(),
                        center.y + (sin(rad) * tickOuter).toFloat()
                    )
                    drawLine(
                        color = secondaryColor.copy(alpha = 0.65f * ambientAlpha),
                        start = start,
                        end = end,
                        strokeWidth = minDim * 0.010f,
                        cap = StrokeCap.Round
                    )
                }
            }

            rotate(degrees = rotationInner, pivot = center) {
                val midRadius = outerRadius * 0.68f
                val midSize = Size(midRadius * 2f, midRadius * 2f)
                val midTopLeft = Offset(center.x - midRadius, center.y - midRadius)
                val strokeWidth = minDim * 0.018f

                for (i in 0 until 3) {
                    drawArc(
                        color = secondaryColor.copy(alpha = 0.85f * ambientAlpha),
                        startAngle = i * 120f + 16f,
                        sweepAngle = 82f,
                        useCenter = false,
                        topLeft = midTopLeft,
                        size = midSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }

            drawCircle(
                color = coreColor.copy(alpha = 0.72f * pulse * ambientAlpha),
                radius = outerRadius * 0.44f,
                center = center,
                style = Stroke(width = minDim * 0.016f)
            )

            val innerCoreRadius = outerRadius * 0.25f * (0.90f + 0.14f * pulse)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f * ambientAlpha),
                        coreColor.copy(alpha = 0.90f * ambientAlpha),
                        secondaryColor.copy(alpha = 0.20f * ambientAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = innerCoreRadius * 1.45f
                ),
                radius = innerCoreRadius * 1.45f,
                center = center
            )
        }
    }
}
