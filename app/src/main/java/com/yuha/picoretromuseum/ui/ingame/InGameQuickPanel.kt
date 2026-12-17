package com.yuha.picoretromuseum.ui.ingame

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import com.yuha.picoretromuseum.ui.planar.PlanarPillButton
import com.yuha.picoretromuseum.ui.planar.planarGlassCard

/**
 * Unified PICO Spatial Frosted-Glass In-Game Quick Panel floating to the right of the 3D TV.
 * Shares the exact same color, opacity, and ergonomic pill sizing as 2D Planar mode.
 */
@Composable
fun InGameQuickPanel(
    controller: MuseumController,
    onEjectCartridge: () -> Unit,
    onSwitchTo2DWindow: () -> Unit,
    onClosePanel: () -> Unit,
) {
    val game = controller.emulator.activeGame
    val isFav = controller.games.firstOrNull { it.id == game?.id }?.isFavorite == true
    val activeTab = controller.quickPanelTabIndex.coerceIn(0, 3)

    Column(
        modifier = Modifier
            .size(660.dp, 320.dp)
            .planarGlassCard(cornerRadius = 26.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header: Game Title + High-frequency actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = game?.title ?: "正在游玩",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = PlanarColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${game?.platform?.shortCode ?: "RETRO"} · ${controller.speedMultiplier}x · ${controller.aspectMode.label}",
                    fontSize = 11.sp,
                    color = PlanarColors.TextMuted,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PlanarPillButton(
                    label = if (controller.isGamePaused) "▶ 继续" else "❚❚ 暂停",
                    selected = controller.isGamePaused,
                ) {
                    controller.emulator.isPaused = !controller.isGamePaused
                    controller.isGamePaused = controller.emulator.isPaused
                }
                PlanarPillButton(label = "倍速 ${controller.speedMultiplier}x") {
                    controller.cycleSpeedMultiplier()
                }
                if (game != null) {
                    PlanarPillButton(
                        label = if (isFav) "⭐ 已收藏" else "☆ 收藏",
                        selected = isFav,
                        accentColor = PlanarColors.AccentGold.copy(alpha = 0.80f),
                    ) {
                        controller.toggleFavorite(game.id)
                    }
                }
                if (game?.isMultiDisc == true) {
                    PlanarPillButton(label = "💿 换盘 ${controller.activeDiscIndex}/${game.totalDiscs}") {
                        controller.swapNextDisc()
                    }
                }
                PlanarPillButton(
                    label = "⏏ 弹卡",
                    selected = true,
                    accentColor = PlanarColors.Danger,
                    onClick = onEjectCartridge,
                )
                PlanarPillButton(label = "✕", onClick = onClosePanel)
            }
        }

        // Segmented PICO Spatial Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PlanarColors.SurfaceSoft)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("💾 即时存档", "🖥 画面与音频", "🎮 金手指", "📺 电视与 2D").forEachIndexed { idx, title ->
                val selected = activeTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .spatialHoverEffect(SpatialHoverStyle.Highlight)
                        .background(if (selected) PlanarColors.PillActive else Color.Transparent)
                        .clickable { controller.quickPanelTabIndex = idx }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = Color.White,
                    )
                }
            }
        }

        // Active Tab Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                0 -> {
                    // 6 Save Slots in clean horizontal strip
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (slotIdx in 0 until 6) {
                            val slot = controller.saveSlots.getOrNull(slotIdx)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(PlanarColors.Surface)
                                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SaveSlotThumbnailBox(
                                    thumbnailPath = slot?.thumbnailPath,
                                    savedAtLabel = slot?.savedAtLabel,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(74.dp),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    MiniSlotAction("存", PlanarColors.PillActive, Modifier.weight(1f)) {
                                        controller.saveToSlot(slotIdx)
                                    }
                                    MiniSlotAction(
                                        label = "读",
                                        bg = if (slot != null) PlanarColors.SurfaceSelected else PlanarColors.SurfaceSoft,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (slot != null) controller.loadFromSlot(slotIdx)
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    // Display Shaders, Aspect Ratio & Spatial Audio
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("画面着色器", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterMode.entries.forEach { mode ->
                                    PlanarPillButton(
                                        label = mode.label,
                                        selected = controller.filterMode == mode,
                                    ) { controller.filterMode = mode }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("画面比例", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                                PlanarPillButton(
                                    label = controller.aspectMode.label,
                                    selected = true,
                                ) { controller.cycleAspectRatio() }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("音频输出", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                                PlanarPillButton(
                                    label = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "🔊 电视空间声场" else "🎧 耳机直出",
                                    selected = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
                                ) { controller.toggleAudioRoute() }
                            }
                        }
                    }
                }
                2 -> {
                    // Real Cheats bound to controller.activeCheats + Rewind
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            controller.activeCheats.forEach { cheat ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (cheat.enabled) PlanarColors.SurfaceSelected else PlanarColors.Surface)
                                        .border(
                                            1.dp,
                                            if (cheat.enabled) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                                            RoundedCornerShape(14.dp),
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = cheat.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                                    )
                                    Switch(
                                        checked = cheat.enabled,
                                        onCheckedChange = { controller.toggleCheat(cheat.id) },
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "开启金手指后即刻生效，可随时关闭",
                                fontSize = 11.5.sp,
                                color = PlanarColors.TextMuted,
                            )
                            PlanarPillButton(label = "💾 快速存到槽 1", selected = true) {
                                controller.saveToSlot(0)
                            }
                        }
                    }
                }
                else -> {
                    // Switch 3D TV Skin or return to 2D Planar Window
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("切换当前 3D 电视外观", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                            TvSkinStyle.entries
                                .filter { it != TvSkinStyle.BORDERLESS_2D }
                                .chunked(3)
                                .forEach { rowSkins ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rowSkins.forEach { style ->
                                            PlanarPillButton(
                                                label = style.displayName,
                                                selected = controller.tvSkin == style,
                                            ) { controller.selectTvSkin(style) }
                                        }
                                    }
                                }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            PlanarPillButton(
                                label = "🪟 切换到 2D 展厅模式",
                                selected = true,
                                onClick = onSwitchTo2DWindow,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniSlotAction(
    label: String,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
fun SaveSlotThumbnailBox(
    thumbnailPath: String?,
    savedAtLabel: String?,
    modifier: Modifier = Modifier,
) {
    val bmp = remember(thumbnailPath) {
        if (thumbnailPath.isNullOrBlank()) null
        else runCatching { BitmapFactory.decodeFile(thumbnailPath)?.asImageBitmap() }.getOrNull()
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B101B))
            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = savedAtLabel ?: "Save Slot",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(savedAtLabel ?: "空槽", fontSize = 10.5.sp, color = PlanarColors.TextMuted)
        }
    }
}
