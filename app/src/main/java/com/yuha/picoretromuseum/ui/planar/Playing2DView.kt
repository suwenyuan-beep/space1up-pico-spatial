package com.yuha.picoretromuseum.ui.planar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.yuha.picoretromuseum.model.AspectRatioMode
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.FilterMode
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.ingame.SaveSlotThumbnailBox

enum class Playing2DDrawer {
    NONE,
    TV_PICKER,
    SAVES,
    SHADERS,
    CHEATS,
}

/**
 * In-window gameplay inside the 880x560 dp Planar window supporting both framed 3D-styled TVs
 * (Retro CRT, Modern OLED, Giant GBA, Sit-Down Candy Cabinet) and pure Borderless 2D mode.
 */
@Composable
fun Playing2DView(
    controller: MuseumController,
    activeDrawer: Playing2DDrawer,
    onCloseDrawer: () -> Unit,
) {
    val game = controller.emulator.activeGame
    val bmp = controller.liveFrameBitmap
    val skin = controller.tvSkin

    Box(
        modifier = Modifier
            .size(PlanarLayoutSpec.CENTER_WIDTH, PlanarLayoutSpec.CENTER_HEIGHT)
            .planarGlassCard(cornerRadius = if (skin == TvSkinStyle.BORDERLESS_2D) 20.dp else 28.dp),
    ) {
        if (skin == TvSkinStyle.BORDERLESS_2D) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                GameScreenWithAspect(
                    bmp = bmp,
                    aspectMode = controller.aspectMode,
                    contentDescription = "Borderless 2D Game Screen",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0x880F172A))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${game?.title ?: ""} · ${controller.aspectMode.label} · ${controller.speedMultiplier}x · SCORE ${controller.gameScore}",
                        fontSize = 11.sp,
                        color = Color.White,
                    )
                }
            }
        } else {
            FramedTvViewport(
                skin = skin,
                gameTitle = game?.title ?: "Space 1UP",
                score = controller.gameScore,
                speed = controller.speedMultiplier,
                filterLabel = controller.filterMode.label,
                aspectMode = controller.aspectMode,
                bmp = bmp,
            )
        }

        // Expandable inline drawer from the bottom capsule
        if (activeDrawer != Playing2DDrawer.NONE) {
            Playing2DDrawerPanel(
                controller = controller,
                activeDrawer = activeDrawer,
                onCloseDrawer = onCloseDrawer,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(14.dp),
            )
        }
    }
}

@Composable
fun Playing2DDrawerPanel(
    controller: MuseumController,
    activeDrawer: Playing2DDrawer,
    onCloseDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = controller.tvSkin
    val game = controller.emulator.activeGame
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(PlanarColors.PopoverTop, PlanarColors.PopoverBottom)))
            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val drawerTitle = when (activeDrawer) {
                Playing2DDrawer.TV_PICKER -> "手动切换显示终端（与游戏平台解耦）"
                Playing2DDrawer.SAVES -> "即时存档（6 个槽位）"
                Playing2DDrawer.SHADERS -> "着色器 · 画面比例 · 空间音频"
                Playing2DDrawer.CHEATS -> "金手指与模拟控制"
                Playing2DDrawer.NONE -> ""
            }
            Text(drawerTitle, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            PlanarPillButton(label = "收起 ✕", onClick = onCloseDrawer)
        }

        when (activeDrawer) {
            Playing2DDrawer.TV_PICKER -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TvSkinStyle.entries.chunked(4).forEach { rowSkins ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowSkins.forEach { style ->
                                PlanarPillButton(
                                    label = style.displayName,
                                    selected = style == skin,
                                ) {
                                    controller.selectTvSkin(style)
                                }
                            }
                        }
                    }
                }
            }
            Playing2DDrawer.SAVES -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (slotIdx in 0 until 6) {
                        val slot = controller.saveSlots.getOrNull(slotIdx)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(PlanarColors.Surface)
                                        .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(12.dp))
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    SaveSlotThumbnailBox(
                                        thumbnailPath = slot?.thumbnailPath,
                                        savedAtLabel = slot?.savedAtLabel,
                                        modifier = Modifier.fillMaxWidth().height(54.dp),
                                    )
                                    Text("槽位 ${slotIdx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(slot?.savedAtLabel ?: "空", fontSize = 9.5.sp, color = PlanarColors.TextMuted)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        PlanarPillButton(label = "存") { controller.saveToSlot(slotIdx) }
                                        if (slot != null) {
                                            PlanarPillButton(label = "读", selected = true) { controller.loadFromSlot(slotIdx) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Playing2DDrawer.SHADERS -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterMode.entries.forEach { mode ->
                                PlanarPillButton(
                                    label = mode.label,
                                    selected = controller.filterMode == mode,
                                ) {
                                    controller.filterMode = mode
                                    controller.emulator.activeFilter = mode
                                    controller.refreshFramebuffer()
                                }
                            }
                            PlanarPillButton(label = "比例: ${controller.aspectMode.label}") {
                                controller.cycleAspectRatio()
                            }
                            PlanarPillButton(
                                label = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "🔊 空间音频 ON" else "🎧 直出",
                                selected = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
                            ) {
                                controller.toggleAudioRoute()
                            }
                        }
                    }
                    Playing2DDrawer.CHEATS -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                controller.activeCheats.forEach { cheat ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(cheat.label, fontSize = 11.5.sp, color = Color.White)
                                        Switch(
                                            checked = cheat.enabled,
                                            onCheckedChange = { controller.toggleCheat(cheat.id) },
                                        )
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PlanarPillButton(
                                    label = if (controller.isGamePaused) "▶ 继续" else "❚❚ 暂停",
                                    selected = controller.isGamePaused,
                                ) {
                                    controller.emulator.isPaused = !controller.isGamePaused
                                    controller.isGamePaused = controller.emulator.isPaused
                                }
                                if (game?.isMultiDisc == true) {
                                    PlanarPillButton(label = "💿 换盘 (${controller.activeDiscIndex}/${game.totalDiscs})") {
                                        controller.swapNextDisc()
                                    }
                                }
                            }
                        }
                    }
                    Playing2DDrawer.NONE -> Unit
                }
            }
}

@Composable
private fun GameScreenWithAspect(
    bmp: android.graphics.Bitmap?,
    aspectMode: AspectRatioMode,
    contentDescription: String,
) {
    if (bmp == null) return
    val naturalRatio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.4f)
    val targetRatio = when (aspectMode) {
        AspectRatioMode.ORIGINAL, AspectRatioMode.INTEGER_SCALE -> naturalRatio
        AspectRatioMode.RATIO_4_3 -> 4f / 3f
        AspectRatioMode.RATIO_16_9 -> 16f / 9f
    }
    val fillFraction = if (aspectMode == AspectRatioMode.INTEGER_SCALE) 0.85f else 1f
    Box(
        modifier = Modifier.fillMaxSize(fillFraction),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = Modifier
                .aspectRatio(targetRatio, matchHeightConstraintsFirst = false)
                .fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
    }
}

@Composable
private fun FramedTvViewport(
    skin: TvSkinStyle,
    gameTitle: String,
    score: Int,
    speed: Float,
    filterLabel: String,
    aspectMode: AspectRatioMode,
    bmp: android.graphics.Bitmap?,
) {
    val frameColor = Color(skin.bodyColorHex)
    val accent = Color(skin.accentColorHex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 42.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${skin.displayName} · $gameTitle",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = "${speed}x · $filterLabel · SCORE $score",
                fontSize = 11.5.sp,
                color = PlanarColors.TextSecondary,
            )
        }

        // Styled hardware casing around the live emulator screen
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(frameColor, frameColor.copy(alpha = 0.85f))))
                .border(3.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(26.dp))
                .padding(18.dp),
        ) {
            if (skin == TvSkinStyle.TABLETOP_ARCADE) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.5.dp, Color(0xFFF59E0B), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("SPACE 1UP · TABLETOP ARCADE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFCD34D))
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(0.76f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        GameScreenWithAspect(
                            bmp = bmp,
                            aspectMode = aspectMode,
                            contentDescription = "Arcade Live Screen",
                        )
                    }
                    // Sit-down dual stick visual deck
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0xFFE2E8F0)),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFEC4899)))
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF3B82F6)))
                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (skin == TvSkinStyle.GBA_GIANT_CONSOLE || skin == TvSkinStyle.GBC_GIANT_CONSOLE || skin == TvSkinStyle.PSP_GIANT_CONSOLE) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF94A3B8)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✚", fontSize = 18.sp, color = Color(0xFF1E293B))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                            .border(2.dp, Color(0xFF0F172A), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        GameScreenWithAspect(
                            bmp = bmp,
                            aspectMode = aspectMode,
                            contentDescription = "Retro Live Screen",
                        )
                    }

                    if (skin == TvSkinStyle.CRT_29_CLASSIC || skin == TvSkinStyle.CRT_WOOD_80S || skin == TvSkinStyle.CRT_TRINITRON || skin == TvSkinStyle.CRT_PVM_1341) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF1E293B)).border(1.5.dp, Color(0x66FFFFFF), CircleShape))
                            Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF1E293B)).border(1.5.dp, Color(0x66FFFFFF), CircleShape))
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                        }
                    } else if (skin == TvSkinStyle.GBA_GIANT_CONSOLE || skin == TvSkinStyle.GBC_GIANT_CONSOLE || skin == TvSkinStyle.PSP_GIANT_CONSOLE) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFCBD5E1)), contentAlignment = Alignment.Center) {
                                Text("A", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E293B))
                            }
                            Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFCBD5E1)), contentAlignment = Alignment.Center) {
                                Text("B", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E293B))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Detached bottom Planar control capsule anchored beneath the Center Stage during 2D gameplay.
 */
@Composable
fun Playing2DBottomCapsule(
    controller: MuseumController,
    activeDrawer: Playing2DDrawer,
    onToggleDrawer: (Playing2DDrawer) -> Unit,
    onEnterImmersive: () -> Unit,
) {
    Row(
        modifier = Modifier
            .size(PlanarLayoutSpec.BOTTOM_CAPSULE_WIDTH, PlanarLayoutSpec.BOTTOM_CAPSULE_HEIGHT)
            .planarGlassCard(cornerRadius = 99.dp)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlanarPillButton(
            label = "换电视",
            selected = activeDrawer == Playing2DDrawer.TV_PICKER,
        ) { onToggleDrawer(Playing2DDrawer.TV_PICKER) }

        PlanarPillButton(
            label = "存档",
            selected = activeDrawer == Playing2DDrawer.SAVES,
        ) { onToggleDrawer(Playing2DDrawer.SAVES) }

        PlanarPillButton(label = "倍速 ${controller.speedMultiplier}x") {
            controller.cycleSpeedMultiplier()
        }

        PlanarPillButton(
            label = "着色器",
            selected = activeDrawer == Playing2DDrawer.SHADERS,
        ) { onToggleDrawer(Playing2DDrawer.SHADERS) }

        PlanarPillButton(
            label = "金手指",
            selected = activeDrawer == Playing2DDrawer.CHEATS,
        ) { onToggleDrawer(Playing2DDrawer.CHEATS) }

        PlanarPillButton(label = "🌌 沉浸模式", accentColor = Color(0xB87C3AED)) {
            controller.sync2DToImmersiveState()
            onEnterImmersive()
        }

        PlanarPillButton(label = "⏏ 退出", selected = true, accentColor = Color(0xB8DC2626)) {
            controller.exit2DWindowGameplay()
        }
    }
}
