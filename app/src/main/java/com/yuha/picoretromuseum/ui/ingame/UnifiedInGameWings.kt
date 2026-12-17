package com.yuha.picoretromuseum.ui.ingame

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.FilterMode
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import com.yuha.picoretromuseum.ui.planar.PlanarPillButton
import com.yuha.picoretromuseum.ui.planar.planarGlassCard
import kotlinx.coroutines.delay

/**
 * Refined VisionOS-grade LEFT angled wing (+20°) shared by BOTH 3D Immersive TV & 2D Volumetric TV.
 * Structured into luminous glass sub-cards with crisp hierarchy; no top-right close X (tap TV to toggle).
 */
@Composable
fun InGameLeftControlWing(
    controller: MuseumController,
    is3DMode: Boolean,
    onEjectOrExit: () -> Unit,
    onSwitchMode: () -> Unit,
    onScaleDownTv: (() -> Unit)? = null,
    onScaleUpTv: (() -> Unit)? = null,
    onRecenterTv: (() -> Unit)? = null,
) {
    val game = controller.emulator.activeGame
    val isFav = controller.games.firstOrNull { it.id == game?.id }?.isFavorite == true
    var confirmReset by remember { mutableStateOf(false) }

    LaunchedEffect(confirmReset) {
        if (confirmReset) {
            delay(2800L)
            confirmReset = false
        }
    }

    Column(
        modifier = Modifier
            .size(348.dp, 486.dp)
            .planarGlassCard(cornerRadius = 28.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        // 1. Sleek Header Card with platform pill + live status dot
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(PlanarColors.Surface)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (controller.isGamePaused) PlanarColors.AccentGold else Color(0xFF34D399)),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = game?.title ?: "待机电视",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PlanarColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${game?.platform?.shortCode ?: "TV"} · ${controller.speedMultiplier}x · ${controller.filterMode.label}",
                    fontSize = 10.5.sp,
                    color = PlanarColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(PlanarColors.SurfaceSelected)
                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(99.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (controller.isGamePaused) "已暂停" else "运行中",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PlanarColors.AccentGold,
                )
            }
        }

        // 2. Primary Gameplay Controls Card (2x2 clean icon tiles)
        WingSectionCard(title = "游玩控制") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                WingTileButton(
                    icon = if (controller.isGamePaused) "▶" else "❚❚",
                    label = if (controller.isGamePaused) "继续游戏" else "暂停游戏",
                    selected = controller.isGamePaused,
                    modifier = Modifier.weight(1f),
                ) {
                    controller.emulator.isPaused = !controller.isGamePaused
                    controller.isGamePaused = controller.emulator.isPaused
                }
                WingTileButton(
                    icon = if (confirmReset) "⚠" else "🔄",
                    label = if (confirmReset) "确认重置" else "重置游戏",
                    selected = confirmReset,
                    accentColor = Color(0xFFD97706),
                    modifier = Modifier.weight(1f),
                ) {
                    if (confirmReset) {
                        confirmReset = false
                        controller.resetActiveGame()
                    } else {
                        confirmReset = true
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                WingTileButton(
                    icon = "⏩",
                    label = "倍速 ${controller.speedMultiplier}x",
                    selected = controller.speedMultiplier > 1.0f,
                    modifier = Modifier.weight(1f),
                ) { controller.cycleSpeedMultiplier() }
                WingTileButton(
                    icon = if (isFav) "⭐" else "☆",
                    label = if (isFav) "已收藏" else "加入收藏",
                    selected = isFav,
                    modifier = Modifier.weight(1f),
                ) { game?.let { controller.toggleFavorite(it.id) } }
            }
        }

        // 3. Display Shaders & Aspect & Audio Card
        WingSectionCard(title = "画面与声场") {
            // 4-option segmented shader pill bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PlanarColors.Surface)
                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                FilterMode.entries.forEach { mode ->
                    val active = controller.filterMode == mode
                    val shortName = when (mode) {
                        FilterMode.CRISP_PIXELS -> "像素"
                        FilterMode.CRT_SCANLINES -> "CRT"
                        FilterMode.PHOSPHOR_GLOW -> "荧光"
                        FilterMode.LCD_DOT_MATRIX -> "点阵"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .spatialHoverEffect(SpatialHoverStyle.Highlight)
                            .background(if (active) PlanarColors.PillActive else Color.Transparent)
                            .clickable { controller.selectFilterMode(mode) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = shortName,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) PlanarColors.PillActiveContent else PlanarColors.TextSecondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                WingTileButton(
                    icon = "📐",
                    label = controller.aspectMode.label,
                    selected = false,
                    modifier = Modifier.weight(1f),
                ) { controller.cycleAspectRatio() }
                WingTileButton(
                    icon = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "🔊" else "🎧",
                    label = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "空间声场" else "耳机直出",
                    selected = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
                    modifier = Modifier.weight(1f),
                ) { controller.toggleAudioRoute() }
            }
        }

        // 4. 3D TV Resize Card OR 2D Mode Bottom Exit Game CTA
        if (is3DMode && onScaleDownTv != null && onScaleUpTv != null) {
            WingSectionCard(title = "电视尺寸") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    WingTileButton(
                        icon = "−",
                        label = "缩小电视",
                        selected = false,
                        modifier = Modifier.weight(1f),
                        onClick = onScaleDownTv,
                    )
                    WingTileButton(
                        icon = "+",
                        label = "放大电视",
                        selected = false,
                        modifier = Modifier.weight(1f),
                        onClick = onScaleUpTv,
                    )
                }
            }
        } else if (!is3DMode) {
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .spatialHoverEffect(SpatialHoverStyle.Highlight)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xB8B91C1C), Color(0xCCDC2626)),
                        ),
                    )
                    .border(1.dp, Color(0x88FCA5A5), RoundedCornerShape(14.dp))
                    .clickable(onClick = onEjectOrExit),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "⏏", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        text = "退出游戏",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

/**
 * Refined VisionOS-grade RIGHT angled wing (-20°) shared by BOTH 3D Immersive TV & 2D Volumetric TV.
 * Hosts 3 polished tabs: 6 Save Slots (live thumbnails), Cheats & Disc Swap, and Visual 3D TV Picker.
 */
@Composable
fun InGameRightUtilityWing(
    controller: MuseumController,
) {
    val activeTab = controller.tvRightWingTab.coerceIn(0, 2)
    val game = controller.emulator.activeGame

    Column(
        modifier = Modifier
            .size(404.dp, 486.dp)
            .planarGlassCard(cornerRadius = 28.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Sleek 3-Tab Segmented Capsule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(PlanarColors.Surface)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            listOf("💾 即时存档", "🎮 金手指", "📺 换电视").forEachIndexed { idx, title ->
                val selected = activeTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .spatialHoverEffect(SpatialHoverStyle.Highlight)
                        .background(if (selected) PlanarColors.PillActive else Color.Transparent)
                        .clickable { controller.tvRightWingTab = idx }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) PlanarColors.PillActiveContent else PlanarColors.TextSecondary,
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                0 -> {
                    // 6 Save Slots in clean 2x3 visual cards
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        (0 until 6).chunked(2).forEach { rowSlots ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                rowSlots.forEach { slotIdx ->
                                    val slot = controller.saveSlots.getOrNull(slotIdx)
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(PlanarColors.Surface)
                                            .border(
                                                1.dp,
                                                if (slot != null) PlanarColors.Border else PlanarColors.BorderSoft,
                                                RoundedCornerShape(16.dp),
                                            )
                                            .padding(7.dp),
                                        verticalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        SaveSlotThumbnailBox(
                                            thumbnailPath = slot?.thumbnailPath,
                                            savedAtLabel = slot?.savedAtLabel ?: "空槽 ${slotIdx + 1}",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            SlotMiniPill(
                                                label = "存",
                                                bg = PlanarColors.PillActive,
                                                modifier = Modifier.weight(1f),
                                            ) { controller.saveToSlot(slotIdx) }
                                            SlotMiniPill(
                                                label = "读",
                                                bg = if (slot != null) Color(0x4538BDF8) else Color(0x18FFFFFF),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                if (slot != null) controller.loadFromSlot(slotIdx)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    // Cheats + Multi-disc swap
                    val scroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "开启金手指后即刻生效，可随时关闭",
                            fontSize = 11.5.sp,
                            color = PlanarColors.TextMuted,
                        )
                        controller.activeCheats.forEach { cheat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (cheat.enabled) Color(0x380284C7) else Color(0x380B1220))
                                    .border(
                                        1.dp,
                                        if (cheat.enabled) PlanarColors.AccentCyan else PlanarColors.BorderSoft,
                                        RoundedCornerShape(16.dp),
                                    )
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = cheat.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Switch(
                                    checked = cheat.enabled,
                                    onCheckedChange = { controller.toggleCheat(cheat.id) },
                                )
                            }
                        }
                        if (game?.isMultiDisc == true) {
                            PlanarPillButton(
                                label = "💿 多盘换盘 (${controller.activeDiscIndex}/${game.totalDiscs})",
                                selected = true,
                            ) { controller.swapNextDisc() }
                        }
                    }
                }
                else -> {
                    // Visual 2-column 3D TV Picker
                    TvSkinThumbnailGrid(
                        selectedSkin = controller.tvSkin,
                        columns = 2,
                        cardHeight = 122.dp,
                        modifier = Modifier.fillMaxSize(),
                        onSelect = { controller.selectTvSkin(it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun WingSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PlanarColors.SurfaceSoft)
            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(16.dp))
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = PlanarColors.AccentGold,
        )
        content()
    }
}

@Composable
private fun WingTileButton(
    icon: String,
    label: String,
    selected: Boolean,
    accentColor: Color = PlanarColors.PillActive,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val contentColor = if (selected && accentColor == PlanarColors.PillActive) {
        PlanarColors.PillActiveContent
    } else {
        PlanarColors.TextPrimary
    }
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (selected) accentColor else PlanarColors.PillIdle)
            .border(
                width = 1.dp,
                color = if (selected) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = icon, fontSize = 13.sp, color = contentColor)
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WingCompactPill(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.BorderSoft, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color.White)
    }
}

@Composable
private fun SlotMiniPill(
    label: String,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (bg == PlanarColors.PillActive) PlanarColors.PillActiveContent else Color.White,
        )
    }
}
