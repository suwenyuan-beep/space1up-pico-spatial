package com.yuha.picoretromuseum.ui.planar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.Window2DLeftTab
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.ingame.rememberUiThumbBitmap

/**
 * Compact detached far-left vertical Planar navigation capsule (86dp wide, tight wrapContentHeight, zero dead space).
 */
@Composable
fun LeftIconRailPanel(
    controller: MuseumController,
    onEnterImmersive: () -> Unit,
) {
    val galaxyCartIcon = rememberUiThumbBitmap("ui_thumbs/icon_3d_galaxy_cart.png")

    Column(
        modifier = Modifier
            .width(86.dp)
            .wrapContentHeight()
            .planarGlassCard(cornerRadius = 43.dp)
            .padding(vertical = 16.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Upper Global Navigation: 主机 / 收藏 / 历史
        RailLabeledButton(
            glyph = "🎮",
            label = "主机",
            selected = controller.windowLeftTab == Window2DLeftTab.PLATFORMS &&
                controller.windowNavLevel != WindowNavLevel.SETTINGS,
            onClick = {
                controller.windowLeftTab = Window2DLeftTab.PLATFORMS
                controller.activeTab = LeftNavTab.ALL_GAMES
                controller.clearAllFilters()
                controller.windowNavLevel = WindowNavLevel.HOME_TIMELINE
            },
        )
        RailLabeledButton(
            glyph = "⭐",
            label = "收藏",
            selected = controller.windowNavLevel == WindowNavLevel.FAVORITES_LIST ||
                controller.windowLeftTab == Window2DLeftTab.FAVORITES,
            onClick = {
                controller.windowLeftTab = Window2DLeftTab.FAVORITES
                controller.selectedPlatform = PlatformType.ALL
                controller.clearAllFilters()
                controller.switchLeftTab(LeftNavTab.FAVORITES)
                controller.windowNavLevel = WindowNavLevel.FAVORITES_LIST
            },
        )
        RailLabeledButton(
            glyph = "🕒",
            label = "历史",
            selected = controller.windowNavLevel == WindowNavLevel.HISTORY_LIST ||
                controller.windowLeftTab == Window2DLeftTab.HISTORY,
            onClick = {
                controller.windowLeftTab = Window2DLeftTab.HISTORY
                controller.selectedPlatform = PlatformType.ALL
                controller.clearAllFilters()
                controller.switchLeftTab(LeftNavTab.RECENT)
                controller.windowNavLevel = WindowNavLevel.HISTORY_LIST
            },
        )

        // Subtle divider
        Box(
            modifier = Modifier
                .padding(vertical = 2.dp)
                .width(38.dp)
                .height(1.dp)
                .background(PlanarColors.BorderSoft),
        )

        // Custom 3D Galaxy Cartridge button
        val pill3dShape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .size(width = 64.dp, height = 66.dp)
                .clip(pill3dShape)
                .spatialHoverEffect(SpatialHoverStyle.Highlight)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xE038BDF8), Color(0xE06D28D9)),
                    ),
                )
                .border(1.4.dp, Color(0xCCBAE6FD), pill3dShape)
                .clickable {
                    controller.sync2DToImmersiveState()
                    onEnterImmersive()
                }
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (galaxyCartIcon != null) {
                Image(
                    bitmap = galaxyCartIcon,
                    contentDescription = "进入 3D 空间",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(36.dp),
                )
            } else {
                Text(text = "🌌", fontSize = 20.sp, color = Color.White)
            }
            Text(
                text = "3D",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }

        RailLabeledButton(
            glyph = "⚙️",
            label = "设置",
            selected = controller.windowNavLevel == WindowNavLevel.SETTINGS,
            onClick = { controller.openSettings2D() },
        )
    }
}

@Composable
private fun RailLabeledButton(
    glyph: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .size(width = 64.dp, height = 58.dp)
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (selected) PlanarColors.SurfaceSelected else PlanarColors.SurfaceSoft)
            .border(
                width = if (selected) 1.4.dp else 1.dp,
                color = if (selected) PlanarColors.BorderActive else Color(0x28FFFFFF),
                shape = shape,
            )
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = glyph,
            fontSize = 19.sp,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.88f),
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else PlanarColors.TextMuted,
        )
    }
}
