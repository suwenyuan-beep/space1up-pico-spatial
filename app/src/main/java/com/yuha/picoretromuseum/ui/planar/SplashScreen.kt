package com.yuha.picoretromuseum.ui.planar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.yuha.picoretromuseum.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * Custom 2-second non-interactive cinematic opening splash screen for Space 1UP.
 * Features custom deep-space relic key art, Ken Burns motion, cosmic energy ring,
 * diagonal holographic sweep, typography reveal, and boot chime sync.
 */
@Composable
fun Space1UpSplashScreen(
    onStart: () -> Unit = {},
    onFinished: () -> Unit,
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        onStart()
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2000, easing = LinearEasing),
        )
        onFinished()
    }

    val p = progress.value
    val bgAlpha = when {
        p < 0.14f -> (p / 0.14f).coerceIn(0f, 1f)
        p > 0.86f -> ((1f - p) / 0.14f).coerceIn(0f, 1f)
        else -> 1f
    }
    val titleAlpha = when {
        p < 0.20f -> 0f
        p < 0.42f -> ((p - 0.20f) / 0.22f).coerceIn(0f, 1f)
        p > 0.86f -> ((1f - p) / 0.14f).coerceIn(0f, 1f)
        else -> 1f
    }
    val bgScale = 1.08f - 0.08f * p
    val titleScale = 0.94f + 0.06f * titleAlpha

    val stars = remember {
        List(42) { i ->
            val fx = ((i * 73 + 19) % 100) / 100f
            val fy = ((i * 41 + 37) % 100) / 100f
            val r = 1.2f + (i % 3) * 0.8f
            val phase = i * 0.45f
            Triple(Offset(fx, fy), r, phase)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060916)),
        contentAlignment = Alignment.Center,
    ) {
        // Custom generated cosmic relic key art with Ken Burns zoom
        Image(
            painter = painterResource(id = R.drawable.splash_space_1up_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .scale(bgScale)
                .alpha(bgAlpha * 0.92f),
        )

        // Cinematic dark radial + bottom vignette scrim so overlaid text stays razor-sharp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x66060916),
                            Color(0x33060916),
                            Color(0xCC060916),
                        ),
                    ),
                ),
        )

        // Phased cosmic shockwave ring (0.0 -> 0.35), holographic light sweep (0.35 -> 0.95), and stardust
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.45f

            // Stardust particles
            stars.forEach { (norm, radius, phase) ->
                val twinkle = 0.3f + 0.7f * ((sin(p * 2.5f * PI.toFloat() + phase) + 1f) * 0.5f)
                drawCircle(
                    color = Color(0xFFE0F2FE).copy(alpha = twinkle * 0.55f * bgAlpha),
                    radius = radius,
                    center = Offset(norm.x * w, norm.y * h),
                )
            }

            // Phase 1 (0.0 .. 0.38): Expanding portal activation wave
            if (p <= 0.38f) {
                val waveT = (p / 0.38f).coerceIn(0f, 1f)
                val eased = 1f - (1f - waveT) * (1f - waveT)
                val ringAlpha = (1f - waveT) * 0.75f
                drawCircle(
                    color = Color(0xFF38BDF8).copy(alpha = ringAlpha),
                    radius = (44.dp.toPx() + 230.dp.toPx() * eased),
                    center = Offset(cx, cy),
                    style = Stroke(width = (3.dp.toPx() * (1f - waveT * 0.6f))),
                )
                drawCircle(
                    color = Color(0xFFFACC15).copy(alpha = ringAlpha * 0.6f),
                    radius = (26.dp.toPx() + 170.dp.toPx() * eased),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // Phase 2 (0.35 .. 0.95): Diagonal holographic light sweep across viewport
            if (p in 0.35f..0.95f) {
                val sweepT = ((p - 0.35f) / 0.60f).coerceIn(0f, 1f)
                val bandCenterX = -w * 0.35f + (w * 1.7f) * sweepT
                val bandWidth = w * 0.28f
                val sweepAlpha = sin(sweepT * PI.toFloat()).coerceIn(0f, 1f) * 0.22f * bgAlpha
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF38BDF8).copy(alpha = sweepAlpha),
                            Color(0xFFFACC15).copy(alpha = sweepAlpha * 0.7f),
                            Color.Transparent,
                        ),
                        start = Offset(bandCenterX - bandWidth, 0f),
                        end = Offset(bandCenterX + bandWidth, h),
                    ),
                )
            }
        }

        // Bottom-centered typographic title reveal + thin luminous progress hairline
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 44.dp, start = 40.dp, end = 40.dp)
                .alpha(titleAlpha)
                .scale(titleScale),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x880F172A))
                    .border(1.dp, Color(0xAA4ADE80), RoundedCornerShape(99.dp))
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "1UP",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF4ADE80),
                    letterSpacing = 2.sp,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "SPACE 1UP",
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                letterSpacing = 6.sp,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "SPATIAL RETRO MUSEUM · 经典游戏空间博物馆",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFBAE6FD),
                letterSpacing = 1.6.sp,
            )

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .width(260.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x3394A3B8)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = p.coerceIn(0.03f, 1f))
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF38BDF8),
                                    Color(0xFF4ADE80),
                                    Color(0xFFFACC15),
                                ),
                            ),
                        ),
                )
            }
        }
    }
}
