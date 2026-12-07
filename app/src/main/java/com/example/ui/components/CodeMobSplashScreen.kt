package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CodeMobSplashScreen(
    onFinished: () -> Unit
) {
    val logoScale = remember { Animatable(0.55f) }
    val logoAlpha = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleOffsetY = remember { Animatable(24f) }
    val signatureAlpha = remember { Animatable(0f) }
    val signatureOffsetY = remember { Animatable(18f) }
    val exitAlpha = remember { Animatable(1f) }

    val infinite = rememberInfiniteTransition(label = "splash_living")
    val orbPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_phase"
    )
    val ringRotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo_pulse"
    )

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
            )
        }
        delay(240)
        launch { titleAlpha.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        launch { titleOffsetY.animateTo(0f, tween(520, easing = FastOutSlowInEasing)) }

        delay(420)
        launch { signatureAlpha.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        launch { signatureOffsetY.animateTo(0f, tween(650, easing = FastOutSlowInEasing)) }

        delay(1300)
        exitAlpha.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(exitAlpha.value)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF070B14),
                        Color(0xFF0B1220),
                        Color(0xFF080E18)
                    )
                )
            )
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onFinished
            )
            .testTag("codemob_splash_screen")
    ) {
        // Living Aurora Orbs + Rotating Orbit Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val cyanCenter = Offset(
                x = w * 0.28f + cos(orbPhase) * w * 0.14f,
                y = h * 0.28f + sin(orbPhase) * h * 0.08f
            )
            val emeraldCenter = Offset(
                x = w * 0.76f + sin(orbPhase * 1.15f) * w * 0.12f,
                y = h * 0.64f + cos(orbPhase) * h * 0.09f
            )
            val violetCenter = Offset(
                x = w * 0.52f + cos(orbPhase * 0.8f + 1.4f) * w * 0.16f,
                y = h * 0.44f + sin(orbPhase * 0.9f + 0.8f) * h * 0.07f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x5538BDF8), Color.Transparent),
                    center = cyanCenter,
                    radius = w * 0.58f
                ),
                radius = w * 0.58f,
                center = cyanCenter
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x4D22C55E), Color.Transparent),
                    center = emeraldCenter,
                    radius = w * 0.56f
                ),
                radius = w * 0.56f,
                center = emeraldCenter
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x44A855F7), Color.Transparent),
                    center = violetCenter,
                    radius = w * 0.52f
                ),
                radius = w * 0.52f,
                center = violetCenter
            )

            // Subtle floating spark dots
            val dotColors = listOf(Color(0x8838BDF8), Color(0x8822C55E), Color(0x88C084FC), Color(0x88FACC15))
            for (i in 0 until 14) {
                val angle = orbPhase + i * 0.52f
                val px = (w * ((i * 73 % 100) / 100f)) + sin(angle) * 18f
                val py = (h * ((i * 41 % 100) / 100f)) + cos(angle) * 14f
                drawCircle(
                    color = dotColors[i % dotColors.size],
                    radius = if (i % 3 == 0) 3.5f else 2.2f,
                    center = Offset(px, py)
                )
            }
        }

        // Center Animated Brand Mark & Wordmark
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(118.dp)
                    .scale(logoScale.value)
                    .alpha(logoAlpha.value),
                contentAlignment = Alignment.Center
            ) {
                // Rotating colorful halo ring
                Canvas(modifier = Modifier.fillMaxSize()) {
                    rotate(ringRotation) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color(0xFF38BDF8),
                                    Color(0xFF22C55E),
                                    Color(0xFFA855F7),
                                    Color(0xFFF472B6),
                                    Color(0xFF38BDF8)
                                )
                            ),
                            radius = size.minDimension * 0.45f,
                            style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                // Glowing Emblem Core
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .scale(pulse)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF0EA5E9),
                                    Color(0xFF10B981),
                                    Color(0xFF8B5CF6)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = "CodeMob Logo",
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .alpha(titleAlpha.value)
                    .offset(y = titleOffsetY.value.dp)
            ) {
                Text(
                    text = "CodeMob",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = Color(0xFFF8FAFC)
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(78.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF38BDF8),
                                    Color(0xFF22C55E),
                                    Color(0xFFC084FC)
                                )
                            )
                        )
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "MOBILE CODE IDE",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 3.sp,
                    color = Color(0xFF94A3B8)
                )
            }
        }

        // Subtle animated bottom entrance signature: "Made by Ata"
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp)
                .alpha(signatureAlpha.value)
                .offset(y = signatureOffsetY.value.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(1.5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xAA38BDF8),
                                Color(0xAA22C55E),
                                Color.Transparent
                            )
                        )
                    )
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Made by Ata",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.4.sp,
                color = Color(0xFFCBD5E1).copy(alpha = 0.86f)
            )
        }
    }
}
