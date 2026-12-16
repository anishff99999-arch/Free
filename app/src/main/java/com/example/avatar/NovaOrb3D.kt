package com.example.avatar

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.OrbState
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure volumetric 3D glowing AI orb rendered with multi-layer radial/sweep shaders,
 * glass specular reflections, and orbital light rings. Never renders human or character geometry.
 */
@Composable
fun NovaOrb3D(
    orbState: OrbState,
    audioLevel: Float = 0f,
    animationsEnabled: Boolean = true,
    size: Dp = 72.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "nova_orb_anim")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val rotationDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (orbState == OrbState.THINKING) 1800 else 6500,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val pulseWave by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.SPEAKING -> 720
                    OrbState.LISTENING -> 950
                    OrbState.SUCCESS -> 1100
                    OrbState.ERROR -> 650
                    else -> 2200
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val smoothAudio by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 450f, dampingRatio = 0.7f),
        label = "audio_level"
    )

    val stateScale = when (orbState) {
        OrbState.IDLE -> 1f + (if (animationsEnabled) breathPhase * 0.04f else 0f)
        OrbState.LISTENING -> 1.04f + smoothAudio * 0.16f + (if (animationsEnabled) pulseWave * 0.04f else 0f)
        OrbState.THINKING -> 1.02f + (if (animationsEnabled) pulseWave * 0.06f else 0f)
        OrbState.SPEAKING -> 1.03f + (if (animationsEnabled) pulseWave * 0.14f else 0f)
        OrbState.SUCCESS -> 1.08f
        OrbState.ERROR -> 1f + (if (animationsEnabled) pulseWave * 0.05f else 0f)
    }

    val floatOffsetY = if (animationsEnabled && orbState == OrbState.IDLE) {
        (breathPhase - 0.5f) * 0.06f
    } else {
        0f
    }

    val (coreColor, midColor, rimColor, ringAccent) = when (orbState) {
        OrbState.IDLE -> listOf(
            Color(0xFFC4B5FD),
            Color(0xFF7C3AED),
            Color(0xFF1D4ED8),
            Color(0xFF22D3EE)
        )
        OrbState.LISTENING -> listOf(
            Color(0xFFA5F3FC),
            Color(0xFF06B6D4),
            Color(0xFF4F46E5),
            Color(0xFF38BDF8)
        )
        OrbState.THINKING -> listOf(
            Color(0xFFE9D5FF),
            Color(0xFF8B5CF6),
            Color(0xFF0EA5E9),
            Color(0xFF67E8F9)
        )
        OrbState.SPEAKING -> listOf(
            Color(0xFFDDD6FE),
            Color(0xFF6366F1),
            Color(0xFF0284C7),
            Color(0xFF22D3EE)
        )
        OrbState.SUCCESS -> listOf(
            Color(0xFFA7F3D0),
            Color(0xFF10B981),
            Color(0xFF0284C7),
            Color(0xFF34D399)
        )
        OrbState.ERROR -> listOf(
            Color(0xFFFECACA),
            Color(0xFFEF4444),
            Color(0xFF991B1B),
            Color(0xFFF59E0B)
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "Nova Flow AI 3D glowing orb in ${orbState.name.lowercase()} state"
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(
                x = this.size.width / 2f,
                y = this.size.height / 2f + minDim * floatOffsetY
            )
            val baseRadius = minDim * 0.31f * stateScale

            // 1. Soft Ambient Atmospheric Halo (transparent outside)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringAccent.copy(alpha = if (orbState == OrbState.SPEAKING) 0.42f else 0.28f),
                        midColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 1.95f
                ),
                radius = baseRadius * 1.95f,
                center = center
            )

            // 2. Reactive Outer Shockwave Ring for Listening / Speaking / Success / Error
            if (orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING ||
                orbState == OrbState.SUCCESS || orbState == OrbState.ERROR
            ) {
                val waveRadius = baseRadius * (1.22f + pulseWave * 0.36f + smoothAudio * 0.25f)
                drawCircle(
                    color = ringAccent.copy(alpha = (1f - pulseWave) * 0.55f),
                    radius = waveRadius,
                    center = center,
                    style = Stroke(width = minDim * 0.025f)
                )
            }

            // 3. Tilted 3D Orbital Energy Ring #1
            val effectiveRot = if (animationsEnabled) rotationDeg else 28f
            rotate(degrees = effectiveRot, pivot = center) {
                scale(scaleX = 1.0f, scaleY = 0.36f, pivot = center) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                ringAccent.copy(alpha = 0.85f),
                                Color(0xFFA855F7).copy(alpha = 0.75f),
                                Color.Transparent
                            ),
                            center = center
                        ),
                        radius = baseRadius * 1.38f,
                        center = center,
                        style = Stroke(width = minDim * 0.045f, cap = StrokeCap.Round)
                    )
                }
            }

            // 4. Tilted 3D Orbital Energy Ring #2 (counter-angle)
            rotate(degrees = -effectiveRot * 0.75f + 60f, pivot = center) {
                scale(scaleX = 1.0f, scaleY = 0.42f, pivot = center) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF60A5FA).copy(alpha = 0.75f),
                                Color.Transparent
                            ),
                            center = center
                        ),
                        radius = baseRadius * 1.28f,
                        center = center,
                        style = Stroke(width = minDim * 0.032f, cap = StrokeCap.Round)
                    )
                }
            }

            // 5. 3D Volumetric Sphere Body (offset light focal point for real 3D depth)
            val lightOrigin = Offset(
                x = center.x - baseRadius * 0.34f,
                y = center.y - baseRadius * 0.36f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor,
                        midColor,
                        rimColor,
                        Color(0xFF0A0C24)
                    ),
                    center = lightOrigin,
                    radius = baseRadius * 1.45f
                ),
                radius = baseRadius,
                center = center
            )

            // 6. Internal Plasma Core Swirl
            val swirlRad = Math.toRadians(effectiveRot.toDouble())
            val plasmaCenter = Offset(
                x = center.x + (cos(swirlRad) * baseRadius * 0.16f).toFloat(),
                y = center.y + (sin(swirlRad) * baseRadius * 0.16f).toFloat()
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.72f),
                        ringAccent.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = plasmaCenter,
                    radius = baseRadius * 0.72f
                ),
                radius = baseRadius * 0.72f,
                center = plasmaCenter
            )

            // 7. Fresnel Glass Rim Highlight
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        ringAccent.copy(alpha = 0.5f),
                        Color(0xFF8B5CF6).copy(alpha = 0.4f),
                        Color.White.copy(alpha = 0.65f)
                    ),
                    center = center
                ),
                radius = baseRadius,
                center = center,
                style = Stroke(width = minDim * 0.022f)
            )

            // 8. Top-Left 3D Glass Specular Reflection Crescent
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f),
                        Color.White.copy(alpha = 0.0f)
                    ),
                    center = Offset(center.x - baseRadius * 0.36f, center.y - baseRadius * 0.38f),
                    radius = baseRadius * 0.42f
                ),
                radius = baseRadius * 0.42f,
                center = Offset(center.x - baseRadius * 0.36f, center.y - baseRadius * 0.38f)
            )
        }
    }
}
