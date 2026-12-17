package com.yuha.picoretromuseum.ui.planar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.pico.spatial.ui.design.Text

/**
 * Unified fixed dimensions and spatial offsets for the 4 detached PICO Planar panels.
 * Keeping every panel size and offset locked prevents layout shifts across Level 1, 2, and 3.
 */
object PlanarLayoutSpec {
    val CENTER_WIDTH: Dp = 880.dp
    val CENTER_HEIGHT: Dp = 560.dp

    val LEFT_RAIL_WIDTH: Dp = 88.dp
    val LEFT_RAIL_HEIGHT: Dp = 560.dp
    val SIDE_GAP: Dp = 28.dp

    val TOP_BAR_WIDTH: Dp = 880.dp
    val TOP_BAR_HEIGHT: Dp = 76.dp
    val TOP_BAR_EXPANDED_HEIGHT: Dp = 116.dp
    val TOP_GAP: Dp = 24.dp

    val RIGHT_INFO_WIDTH: Dp = 340.dp
    val RIGHT_INFO_HEIGHT: Dp = 560.dp

    val BOTTOM_CAPSULE_WIDTH: Dp = 820.dp
    val BOTTOM_CAPSULE_HEIGHT: Dp = 56.dp
    val BOTTOM_CAPSULE_GAP: Dp = 20.dp
}

object PlanarColors {
    // Unified Apple Vision Pro default grey-white luminous frosted glass palette (2D & 3D)
    val GlassTop = Color(0x70969EA9)
    val GlassBottom = Color(0x62747C88)
    val GlassSurface = Color(0x6C88909C)
    val TopGleamStart = Color(0x2EFFFFFF)
    val TopGleamMid = Color(0x0EFFFFFF)
    val Border = Color(0x6EFFFFFF)
    val BorderBottom = Color(0x28FFFFFF)
    val BorderSoft = Color(0x30FFFFFF)
    val BorderActive = Color(0xF0FFFFFF)
    val BorderAccent = Color(0xCCFFFFFF)
    val Surface = Color(0x26FFFFFF)
    val SurfaceSoft = Color(0x18FFFFFF)
    val SurfaceSelected = Color(0x3DFFFFFF)
    val PopoverTop = Color(0x9E8A929E)
    val PopoverBottom = Color(0xA66E7682)
    val AccentCyan = Color(0xFFE8EDF5)
    val AccentGold = Color(0xFFFFFFFF)
    val Danger = Color(0xCCDC2626)
    val PillIdle = Color(0x26FFFFFF)
    val PillActive = Color(0xE8FFFFFF)
    val PillActiveContent = Color(0xFF1A1E24)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xE6FFFFFF)
    val TextMuted = Color(0xB8FFFFFF)
}

fun Modifier.planarGlassCard(
    cornerRadius: Dp = 24.dp,
    borderColor: Color = PlanarColors.Border,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            borderColor,
            borderColor.copy(alpha = (borderColor.alpha * 0.42f).coerceIn(0.12f, 0.50f)),
        ),
    )
    return this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(PlanarColors.GlassTop, PlanarColors.GlassBottom)))
        .background(
            Brush.verticalGradient(
                0.0f to PlanarColors.TopGleamStart,
                0.22f to PlanarColors.TopGleamMid,
                0.45f to Color.Transparent,
            ),
        )
        .border(1.dp, rimBrush, shape)
}

@Composable
fun PlanarPillButton(
    label: String,
    selected: Boolean = false,
    accentColor: Color = PlanarColors.PillActive,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (selected) accentColor else PlanarColors.PillIdle)
            .border(
                width = 1.dp,
                color = if (selected) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                shape = RoundedCornerShape(99.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected && accentColor == PlanarColors.PillActive) PlanarColors.PillActiveContent else PlanarColors.TextPrimary,
        )
    }
}
