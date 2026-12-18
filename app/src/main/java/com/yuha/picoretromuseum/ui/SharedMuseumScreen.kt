package com.yuha.picoretromuseum.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.layout.zOffset
import com.yuha.picoretromuseum.spatial3d.Diorama3DContainer
import com.yuha.picoretromuseum.spatial3d.Showcase3DContainer
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.openStage
import com.yuha.picoretromuseum.emulator.PadInput
import com.yuha.picoretromuseum.model.EjectState
import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.SettingsSection
import com.yuha.picoretromuseum.model.SpaceDisplayMode
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import com.yuha.picoretromuseum.spatial3d.SmallHudPill
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_STAGE_ID
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun SharedMuseumScreen(controller: MuseumController) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    var animPhase by remember { mutableFloatStateOf(0f) }

    // Continuous 60fps animation phase + 2.5s opening ceremony progression + Shared Easter Eggs
    LaunchedEffect(Unit) {
        controller.startAudioOnLaunch()
        var eggTimerTicks = 0
        while (isActive) {
            animPhase = (animPhase + 0.016f) % 100f
            if (!controller.openingCompleted) {
                val next = controller.openingPhaseSeconds + 0.016f
                if (next >= 2.5f) {
                    controller.openingPhaseSeconds = 2.5f
                    controller.openingCompleted = true
                } else {
                    controller.openingPhaseSeconds = next
                }
            }
            if (controller.displayMode == SpaceDisplayMode.PLAYING_SHARED_DOCKED) {
                controller.stepGameplayFrame()
            }
            if (controller.tvTopDrawerExpanded && controller.displayMode == SpaceDisplayMode.PLAYING_SHARED_DOCKED) {
                controller.tvTopDrawerAutoHideTick++
                if (controller.tvTopDrawerAutoHideTick >= 150) {
                    controller.tvTopDrawerExpanded = false
                    controller.tvTopDrawerAutoHideTick = 0
                }
            }
            if (controller.openingCompleted && controller.easterEggsEnabled &&
                (controller.displayMode == SpaceDisplayMode.HOME_WALL_SHARED || controller.displayMode == SpaceDisplayMode.LIBRARY_SHARED)
            ) {
                eggTimerTicks++
                if (eggTimerTicks % 1500 == 0) controller.triggerRandomEasterEgg()
            }
            controller.activeEasterEgg?.let {
                val p = controller.easterEggProgress + 0.008f
                if (p >= 1f) {
                    controller.activeEasterEgg = null
                    controller.easterEggProgress = 0f
                } else {
                    controller.easterEggProgress = p
                }
            }
            delay(16L)
        }
    }

    // 2s delayed auto-switch to live gameplay preview video when selecting a game
    LaunchedEffect(controller.selectedGameId, controller.activeTab, controller.autoPlayVideoEnabled, controller.displayMode) {
        controller.previewVideoActive = false
        controller.audio.isPreviewVideoPlaying = false
        if (controller.displayMode == SpaceDisplayMode.LIBRARY_SHARED &&
            controller.activeTab in listOf(LeftNavTab.ALL_GAMES, LeftNavTab.FAVORITES, LeftNavTab.RECENT) &&
            controller.autoPlayVideoEnabled
        ) {
            delay(2000L)
            controller.triggerPreviewVideoIfEligible()
        }
    }

    LaunchedEffect(controller.previewVideoActive) {
        while (isActive && controller.previewVideoActive) {
            controller.previewTick = (controller.previewTick + 1) % 3600
            delay(33L)
        }
    }

    val openFullStage: () -> Unit = {
        scope.launch {
            runCatching {
                navigator.openStage(
                    RETRO_MUSEUM_STAGE_ID,
                    style = StageStyle.Mixed,
                    upperLimbRenderMode = UpperLimbRenderMode.Visible,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
    ) {
        when (controller.displayMode) {
            SpaceDisplayMode.PLAYING_SHARED_DOCKED -> {
                SchemeADockedSharedPlayer(
                    controller = controller,
                    onReturnFull = {
                        controller.switchSharedDockedToFull(openFullStage)
                    },
                    onEjectExit = {
                        controller.ejectAndExitGameplay()
                    },
                )
            }
            SpaceDisplayMode.HOME_WALL_SHARED -> {
                HomeHardwareWallScreen(
                    controller = controller,
                    animPhase = animPhase,
                    onOpenStage = openFullStage,
                )
            }
            else -> {
                LibraryThreePanelScreen(
                    controller = controller,
                    animPhase = animPhase,
                    onOpenStage = openFullStage,
                )
            }
        }

        // Act 4 Shared Mode 3D Spatial Easter Eggs (non-blocking overlay across window volume edges)
        if (controller.openingCompleted && controller.displayMode != SpaceDisplayMode.PLAYING_SHARED_DOCKED) {
            SpatialEasterEggsOverlay(
                eggType = controller.activeEasterEgg,
                progress = controller.easterEggProgress,
            )
        }

        // 2.5s Opening Ceremony Overlay
        if (!controller.openingCompleted) {
            OpeningCeremonyOverlay(
                seconds = controller.openingPhaseSeconds,
                onSkip = { controller.skipOpeningCeremony() },
            )
        }
    }
}

@Composable
private fun OpeningCeremonyOverlay(
    seconds: Float,
    onSkip: () -> Unit,
) {
    val phaseLabel = when {
        seconds < 1.0f -> "0.0s~1.0s · 金色回忆卡带凝聚与和弦启动"
        seconds < 2.0f -> "1.0s~2.0s · 弧形 10 硬件展仓逐一点亮"
        else -> "2.0s~2.5s · 导览栏浮现 · 馆藏 BGM 渐起"
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0A0F1A))
            .clickable { onSkip() }
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Canvas(modifier = Modifier.size(220.dp)) {
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val rot = seconds * 2.2f
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0x88FDE047), Color.Transparent), c, size.minDimension * 0.48f),
                    radius = size.minDimension * 0.48f,
                    center = c,
                )
                // Swirling golden memory cartridge
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(Color(0xFFFEF08A), Color(0xFFD97706))),
                    topLeft = Offset(c.x - 56f, c.y - 68f + sin(rot) * 8f),
                    size = Size(112f, 136f),
                    cornerRadius = CornerRadius(14f, 14f),
                )
                drawRoundRect(
                    color = Color(0xFF78350F),
                    topLeft = Offset(c.x - 42f, c.y - 44f + sin(rot) * 8f),
                    size = Size(84f, 52f),
                    cornerRadius = CornerRadius(8f, 8f),
                )
                for (i in 0 until 10) {
                    val lit = seconds >= 1.0f + i * 0.09f
                    val angle = -PI + PI * i / 9.0
                    val sx = c.x + cos(angle).toFloat() * 96f
                    val sy = c.y + 72f + sin(angle).toFloat() * 14f
                    drawCircle(if (lit) Color(0xFFFDE047) else Color(0x33FFFFFF), radius = 6f, center = Offset(sx, sy))
                }
            }
            Text("PICO Retro Museum", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFEF3C7))
            Text(phaseLabel, fontSize = 14.sp, color = Color(0xFF7DD3FC))
            Text("轻点任意处立即跳过", fontSize = 12.sp, color = Color(0xFF94A3B8))
        }
    }
}

@Composable
private fun HomeHardwareWallScreen(
    controller: MuseumController,
    animPhase: Float,
    @Suppress("UNUSED_PARAMETER") onOpenStage: () -> Unit,
) {
    val density = LocalDensity.current
    val frontWallOffsetZPx = with(density) { 322.dp.toPx() }
    var hoveredPlatform by remember { mutableStateOf<PlatformType?>(null) }

    val slots: List<PlatformType> = remember {
        listOf(PlatformType.ALL) + PlatformType.hardwareBays
    }

    val wallPadH = 18.dp
    val wallPadV = 26.dp
    val gridGap = 16.dp
    val cellInnerPad = 6.dp
    val bayInnerGap = 5.dp
    val plaqueHeight = 36.dp

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 26.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left 7-Button Pure-Icon Compact Translucent Capsule Rail on Front Plane (Z = +90dp)
        LeftCapsuleRail(
            items = LeftNavTab.homeOrder,
            activeTab = null,
            onClickTab = { tab ->
                controller.enterLibraryFromHome(tab, PlatformType.ALL)
            },
            modifier = Modifier.zOffset { frontWallOffsetZPx },
        )

        // Main Volumetric Showcase Wall:
        // - Back Layer (Z behind glass wall): 2x5 grid of 3D Alcove Chambers & 3D Consoles
        // - Front Layer (Z = +90dp in front): Punched 10-Hole Frosted Glass Wall + Borders + Spec Card + Plaques
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            // 1. BACK LAYER: 10 Real 3D Showcase Alcoves & Consoles recessed behind the frosted glass wall
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = wallPadH, vertical = wallPadV),
                verticalArrangement = Arrangement.spacedBy(gridGap),
            ) {
                for (rowIdx in 0..1) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gridGap),
                    ) {
                        for (colIdx in 0..4) {
                            val idx = rowIdx * 5 + colIdx
                            val bayPlatform = slots.getOrNull(idx)
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                if (bayPlatform != null) {
                                    val isGazed = hoveredPlatform == bayPlatform
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(cellInnerPad),
                                        verticalArrangement = Arrangement.spacedBy(bayInnerGap),
                                    ) {
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            if (SpatialBuild.isSpatialPlatform()) {
                                                Showcase3DContainer(
                                                    platform = bayPlatform,
                                                    isGazeActive = isGazed,
                                                    animPhase = animPhase,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                ShowcaseBayFallbackCanvas(
                                                    platform = bayPlatform,
                                                    isStarVault = bayPlatform == PlatformType.ALL,
                                                    animPhase = animPhase,
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(plaqueHeight))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. FRONT LAYER (Z = +90dp): Frosted Glass Wall with 10 Square Cutouts + Frames + Plaques
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zOffset { frontWallOffsetZPx },
            ) {
                // Punched Frosted Glass Wall (10 open transparent square holes revealing 3D chambers behind)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val outerRadius = CornerRadius(36.dp.toPx(), 36.dp.toPx())
                    val holeRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    val padHPx = wallPadH.toPx()
                    val padVPx = wallPadV.toPx()
                    val gapPx = gridGap.toPx()
                    val cellPadPx = cellInnerPad.toPx()
                    val bayGapPx = bayInnerGap.toPx()
                    val plaqueHPx = plaqueHeight.toPx()

                    val cellW = (size.width - 2f * padHPx - 4f * gapPx) / 5f
                    val cellH = (size.height - 2f * padVPx - gapPx) / 2f
                    val holeW = (cellW - 2f * cellPadPx).coerceAtLeast(8f)
                    val holeH = (cellH - 2f * cellPadPx - bayGapPx - plaqueHPx).coerceAtLeast(8f)

                    val outerWallPath = Path().apply {
                        addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height), outerRadius))
                    }
                    val holesPath = Path()
                    for (r in 0..1) {
                        for (c in 0..4) {
                            val hx = padHPx + c * (cellW + gapPx) + cellPadPx
                            val hy = padVPx + r * (cellH + gapPx) + cellPadPx
                            holesPath.addRoundRect(
                                RoundRect(Rect(hx, hy, hx + holeW, hy + holeH), holeRadius),
                            )
                        }
                    }
                    val punchedWall = Path.combine(PathOperation.Difference, outerWallPath, holesPath)
                    drawPath(
                        path = punchedWall,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(0x88E2E8F0),
                                Color(0x72CBD5E1),
                                Color(0x8094A3B8),
                            ),
                        ),
                    )
                    drawPath(
                        path = outerWallPath,
                        color = Color(0x99FFFFFF),
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }

                // 2x5 Cutout Frames + Gaze Highlight + Floating Spec Card + Brushed Metal Plaques
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = wallPadH, vertical = wallPadV),
                    verticalArrangement = Arrangement.spacedBy(gridGap),
                ) {
                    for (rowIdx in 0..1) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gridGap),
                        ) {
                            for (colIdx in 0..4) {
                                val idx = rowIdx * 5 + colIdx
                                val bayPlatform = slots.getOrNull(idx)
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    if (bayPlatform != null) {
                                        val bayCount = if (bayPlatform == PlatformType.ALL) {
                                            controller.games.size
                                        } else {
                                            controller.games.count { it.platform == bayPlatform }
                                        }
                                        FrontAlcoveCell(
                                            platform = bayPlatform,
                                            gameCount = bayCount,
                                            plaqueHeight = plaqueHeight,
                                            bayInnerGap = bayInnerGap,
                                            cellInnerPad = cellInnerPad,
                                            onHoverChanged = { active ->
                                                if (active) {
                                                    hoveredPlatform = bayPlatform
                                                } else if (hoveredPlatform == bayPlatform) {
                                                    hoveredPlatform = null
                                                }
                                            },
                                            onClick = {
                                                controller.enterLibraryFromHome(LeftNavTab.ALL_GAMES, bayPlatform)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun getPlatformIntroduction(platform: PlatformType): String = platformIntroductionText(platform)

@Composable
private fun rememberGazeHovered(): Pair<MutableInteractionSource, Boolean> {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    return interactionSource to (isHovered || isFocused)
}

@Composable
private fun FrontAlcoveCell(
    platform: PlatformType,
    gameCount: Int,
    plaqueHeight: androidx.compose.ui.unit.Dp,
    bayInnerGap: androidx.compose.ui.unit.Dp,
    cellInnerPad: androidx.compose.ui.unit.Dp,
    onHoverChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val isStarVault = platform == PlatformType.ALL
    val (interactionSource, gazeActive) = rememberGazeHovered()

    LaunchedEffect(gazeActive) {
        onHoverChanged(gazeActive)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(cellInnerPad),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(bayInnerGap),
    ) {
        // Transparent Cutout Aperture on Front Frosted Glass Wall
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (gazeActive) {
                        Modifier.border(4.5.dp, Color(0x55DDD6FE), RoundedCornerShape(16.dp))
                    } else {
                        Modifier
                    },
                )
                .border(
                    width = if (gazeActive) 2.8.dp else 1.4.dp,
                    color = if (gazeActive) Color(0xFFC084FC) else Color(0x88FFFFFF),
                    shape = RoundedCornerShape(14.dp),
                ),
        ) {
            // Floating Holographic Spec Card ONLY when gaze targets this cutout!
            if (gazeActive && !isStarVault) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 6.dp, top = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xAA1E1B4B))
                        .border(0.9.dp, Color(0x99DDD6FE), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                        Text(platform.displayName, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF5F3FF))
                        Text(getPlatformIntroduction(platform), fontSize = 7.sp, color = Color(0xFFE2E8F0), maxLines = 1)
                        Text("$gameCount 款馆藏游戏已收录", fontSize = 7.5.sp, color = Color(0xFFFDE047))
                    }
                }
            }
        }

        // Plaque Badge below Cutout on Front Wall with Console Title + Historical Introduction
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(plaqueHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (isStarVault) {
                        Brush.verticalGradient(listOf(Color(0xEEFEF3C7), Color(0xCCD97706)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xF0F8FAFC), Color(0xDDD1D5DB)))
                    },
                )
                .border(
                    width = 0.8.dp,
                    color = if (isStarVault) Color(0x88FDE047) else Color(0x6694A3B8),
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(vertical = 3.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (isStarVault) "★ 全部游戏" else platform.displayName,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isStarVault) Color(0xFF78350F) else Color(0xFF0F172A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = getPlatformIntroduction(platform),
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (isStarVault) Color(0xFF92400E) else Color(0xFF334155),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ShowcaseBayFallbackCanvas(
    platform: PlatformType,
    isStarVault: Boolean,
    animPhase: Float,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val c = Offset(w * 0.5f, h * 0.54f)

        val insetX = w * 0.14f
        val insetTop = h * 0.08f
        val insetBot = h * 0.84f
        drawRect(
            color = if (isStarVault) Color(0x28451A03) else Color(0x14000000),
            topLeft = Offset(insetX, insetTop),
            size = Size(w - insetX * 2f, insetBot - insetTop),
        )
        val wallLineColor = if (isStarVault) Color(0x55FDE047) else Color(0x2864748B)
        drawLine(wallLineColor, Offset(0f, 0f), Offset(insetX, insetTop), strokeWidth = 1.5f)
        drawLine(wallLineColor, Offset(w, 0f), Offset(w - insetX, insetTop), strokeWidth = 1.5f)
        drawLine(wallLineColor, Offset(0f, h), Offset(insetX, insetBot), strokeWidth = 1.5f)
        drawLine(wallLineColor, Offset(w, h), Offset(w - insetX, insetBot), strokeWidth = 1.5f)
        drawRect(
            color = wallLineColor,
            topLeft = Offset(insetX, insetTop),
            size = Size(w - insetX * 2f, insetBot - insetTop),
            style = Stroke(width = 1.2f),
        )

        val conePath = Path().apply {
            moveTo(w * 0.36f, 0f)
            lineTo(w * 0.64f, 0f)
            lineTo(w * 0.88f, h * 0.90f)
            lineTo(w * 0.12f, h * 0.90f)
            close()
        }
        drawPath(
            path = conePath,
            brush = Brush.verticalGradient(
                listOf(Color(0x55FBBF24), Color.Transparent),
            ),
        )

        val pedY = h * 0.76f
        drawOval(color = Color(0x440F172A), topLeft = Offset(c.x - w * 0.34f, pedY + 4f), size = Size(w * 0.68f, h * 0.14f))
        drawOval(color = if (isStarVault) Color(0xFFD97706) else Color(0xFFE2E8F0), topLeft = Offset(c.x - w * 0.32f, pedY), size = Size(w * 0.64f, h * 0.12f))
        drawOval(color = if (isStarVault) Color(0xFFFEF08A) else Color(0xFFFFFFFF), topLeft = Offset(c.x - w * 0.30f, pedY - 3f), size = Size(w * 0.60f, h * 0.10f))

        if (isStarVault) {
            val pulse = 1f + sin(animPhase * 2.4f) * 0.06f
            drawCircle(Color(0x66FDE047), radius = size.minDimension * 0.36f * pulse, center = c)
            drawFaceted3DStarTrophy(c, size.minDimension * 0.30f)
        } else {
            drawConsoleShowcaseArtwork(platform, c, size.minDimension)
        }
    }
}

/** Draws Faceted 3D Golden Star Trophy with specular lighting facets. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFaceted3DStarTrophy(center: Offset, radius: Float) {
    val lightGold = Color(0xFFFEF08A)
    val midGold = Color(0xFFFACC15)
    val darkGold = Color(0xFFB45309)

    for (i in 0 until 5) {
        val tipAngle = -PI / 2.0 + i * 2.0 * PI / 5.0
        val rightInnerAngle = tipAngle + PI / 5.0
        val leftInnerAngle = tipAngle - PI / 5.0

        val tipX = center.x + (radius * cos(tipAngle)).toFloat()
        val tipY = center.y + (radius * sin(tipAngle)).toFloat()

        val rInner = radius * 0.42f
        val rX = center.x + (rInner * cos(rightInnerAngle)).toFloat()
        val rY = center.y + (rInner * sin(rightInnerAngle)).toFloat()
        val lX = center.x + (rInner * cos(leftInnerAngle)).toFloat()
        val lY = center.y + (rInner * sin(leftInnerAngle)).toFloat()

        // Left facet (Light gold highlight)
        val leftFacet = androidx.compose.ui.graphics.Path().apply {
            moveTo(center.x, center.y)
            lineTo(lX, lY)
            lineTo(tipX, tipY)
            close()
        }
        drawPath(leftFacet, lightGold)

        // Right facet (Dark gold shade)
        val rightFacet = androidx.compose.ui.graphics.Path().apply {
            moveTo(center.x, center.y)
            lineTo(tipX, tipY)
            lineTo(rX, rY)
            close()
        }
        drawPath(rightFacet, darkGold)
    }

    drawCircle(midGold, radius = radius * 0.18f, center = center)
}

@Composable
private fun LibraryThreePanelScreen(
    controller: MuseumController,
    animPhase: Float,
    onOpenStage: () -> Unit,
) {
    var platformMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 1. LEFT CAPSULE RAIL (8 items with 返回 pinned top)
        LeftCapsuleRail(
            items = LeftNavTab.libraryOrder,
            activeTab = controller.activeTab,
            onClickTab = { tab -> controller.switchLeftTab(tab) },
        )

        // 2. CENTER PANEL (Platform selector + Multi-letter A-Z + 2x4 Grid + Pagination)
        Column(
            modifier = Modifier
                .weight(1.45f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xD4111827), Color(0xCC1E293B)),
                    ),
                )
                .border(1.2.dp, Color(0x44FFFFFF), RoundedCornerShape(28.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top Controls Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    SmallHudPill("🎮 ${controller.selectedPlatform.displayName} ▾", Color(0x2EFFFFFF)) {
                        platformMenuOpen = !platformMenuOpen
                    }
                    if (platformMenuOpen) {
                        Row(
                            modifier = Modifier
                                .padding(top = 38.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xF20F172A))
                                .border(1.dp, Color(0x557DD3FC), RoundedCornerShape(16.dp))
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            (listOf(PlatformType.ALL) + PlatformType.hardwareBays).forEach { p ->
                                SmallHudPill(
                                    label = p.shortCode,
                                    bgColor = if (controller.selectedPlatform == p) Color(0xFF0284C7) else Color(0x22FFFFFF),
                                ) {
                                    controller.selectPlatform(p)
                                    platformMenuOpen = false
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallHudPill(if (controller.bgmEnabled) "● BGM" else "○ 静音", Color(0x2A22C55E)) {
                        controller.toggleBgm()
                    }
                    // System Virtual Keyboard + Accumulated A-Z Search Field
                    Box(modifier = Modifier.width(210.dp).height(36.dp)) {
                        TextField(
                            value = controller.keywordQuery,
                            onValueChange = { controller.updateKeywordQuery(it) },
                            placeholder = {
                                val azText = if (controller.azBuffer.isEmpty()) "搜索/系统键盘" else "已选: ${controller.azBuffer}"
                                Text(azText, fontSize = 11.5.sp, color = Color(0xFFBAE6FD))
                            },
                            singleLine = true,
                        )
                    }
                    if (controller.azBuffer.isNotEmpty() || controller.keywordQuery.isNotEmpty()) {
                        SmallHudPill("⌫", Color(0x38EF4444)) { controller.backspaceSearch() }
                    }
                    SmallHudPill("🪐 星环模式", Color(0x3338BDF8)) {
                        controller.enterStarRingMode(onOpenStage)
                    }
                }
            }

            val activeLetters = remember(controller.games, controller.selectedPlatform) {
                val platformGames = if (controller.selectedPlatform == PlatformType.ALL) {
                    controller.games
                } else {
                    controller.games.filter { it.platform == controller.selectedPlatform }
                }
                platformGames.mapNotNull { it.title.firstOrNull()?.uppercaseChar()?.toString() }.toSet()
            }

            // Full-Width Multi-Letter A-Z Index Bar with Backspace & All Reset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x36000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AzChip("全部", controller.azBuffer.isEmpty()) { controller.appendAzLetter("全部") }
                ('A'..'Z').forEach { ch ->
                    val letter = ch.toString()
                    val highlighted = controller.azBuffer.contains(letter) || letter in activeLetters
                    AzChip(letter, highlighted) { controller.appendAzLetter(letter) }
                }
                AzChip("⌫", false) { controller.backspaceSearch() }
            }

            // Main Grid Content depending on LeftTab (Unified PICO-style horizontal drag paging)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (controller.activeTab) {
                    LeftNavTab.SETTINGS -> SettingsMenuPanel(controller)
                    LeftNavTab.SERIES -> {
                        val seriesItems = MuseumCatalogRepository.filterSeries(
                            controller.games, controller.selectedPlatform, controller.azBuffer, controller.keywordQuery,
                        )
                        SwipeableGrid2x4(
                            items = seriesItems,
                            controller = controller,
                            filterKey = Triple(controller.activeTab, controller.selectedPlatform, controller.azBuffer + controller.keywordQuery),
                            emptyMessage = "暂无匹配的系列合集",
                            animPhase = animPhase,
                            monitorTitle = { it.first.name },
                            monitorBadge = { "${it.second} 款" },
                            monitorColorHex = { it.first.accentColorHex },
                            isItemSelected = { it.first.id == controller.selectedSeriesId },
                            onSelectItem = { controller.selectedSeriesId = it.first.id },
                        ) { entry ->
                            CategoryCardCell(
                                selected = entry.first.id == controller.selectedSeriesId,
                                title = entry.first.name,
                                sub = "${entry.second} 款",
                                theme = entry.first.dioramaTheme,
                                animTag = entry.first.animLabel,
                                animPhase = animPhase,
                                onClick = { controller.selectedSeriesId = entry.first.id },
                            )
                        }
                    }
                    LeftNavTab.GENRE -> {
                        val genreItems = MuseumCatalogRepository.filterGenres(
                            controller.games, controller.selectedPlatform, controller.azBuffer, controller.keywordQuery,
                        )
                        SwipeableGrid2x4(
                            items = genreItems,
                            controller = controller,
                            filterKey = Triple(controller.activeTab, controller.selectedPlatform, controller.azBuffer + controller.keywordQuery),
                            emptyMessage = "暂无匹配的游戏类型",
                            animPhase = animPhase,
                            monitorTitle = { it.first.name },
                            monitorBadge = { "${it.second} 款" },
                            monitorColorHex = { it.first.accentColorHex },
                            isItemSelected = { it.first.id == controller.selectedGenreId },
                            onSelectItem = { controller.selectedGenreId = it.first.id },
                        ) { entry ->
                            CategoryCardCell(
                                selected = entry.first.id == controller.selectedGenreId,
                                title = entry.first.name,
                                sub = "${entry.second} 款",
                                theme = entry.first.dioramaTheme,
                                animTag = entry.first.animLabel,
                                animPhase = animPhase,
                                onClick = { controller.selectedGenreId = entry.first.id },
                            )
                        }
                    }
                    LeftNavTab.PUBLISHER -> {
                        val publisherItems = MuseumCatalogRepository.filterPublishers(
                            controller.games, controller.selectedPlatform, controller.azBuffer, controller.keywordQuery,
                        )
                        SwipeableGrid2x4(
                            items = publisherItems,
                            controller = controller,
                            filterKey = Triple(controller.activeTab, controller.selectedPlatform, controller.azBuffer + controller.keywordQuery),
                            emptyMessage = "暂无匹配的游戏厂商",
                            animPhase = animPhase,
                            monitorTitle = { it.first.name },
                            monitorBadge = { it.first.shortBadge },
                            monitorColorHex = { it.first.accentColorHex },
                            isItemSelected = { it.first.id == controller.selectedPublisherId },
                            onSelectItem = { controller.selectedPublisherId = it.first.id },
                        ) { entry ->
                            CategoryCardCell(
                                selected = entry.first.id == controller.selectedPublisherId,
                                title = entry.first.name,
                                sub = "${entry.second} 款",
                                theme = entry.first.dioramaTheme,
                                animTag = entry.first.animLabel,
                                animPhase = animPhase,
                                onClick = { controller.selectedPublisherId = entry.first.id },
                            )
                        }
                    }
                    else -> {
                        val gameItems = controller.filteredGames()
                        SwipeableGrid2x4(
                            items = gameItems,
                            controller = controller,
                            filterKey = Triple(controller.activeTab, controller.selectedPlatform, controller.azBuffer + controller.keywordQuery),
                            emptyMessage = "当前筛选条件下暂无匹配游戏",
                            animPhase = animPhase,
                            monitorTitle = { it.title },
                            monitorBadge = { it.platform.shortCode },
                            monitorColorHex = { it.accentColorHex },
                            isItemSelected = { it.id == controller.selectedGameId },
                            onSelectItem = { controller.selectGame(it.id) },
                        ) { game ->
                            val selected = game.id == controller.selectedGameId
                            val (cardInteraction, cardGaze) = rememberGazeHovered()
                            val cardScale = if (cardGaze) 1.04f else 1.0f
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(scaleX = cardScale, scaleY = cardScale)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        when {
                                            selected -> Color(0x3D38BDF8)
                                            cardGaze -> Color(0x2EFFFFFF)
                                            else -> Color(0x16FFFFFF)
                                        },
                                    )
                                    .border(
                                        width = if (selected || cardGaze) 1.6.dp else 1.dp,
                                        color = when {
                                            cardGaze -> Color(0xCCE0F2FE)
                                            selected -> Color(0xAA7DD3FC)
                                            else -> Color(0x28FFFFFF)
                                        },
                                        shape = RoundedCornerShape(20.dp),
                                    )
                                    .hoverable(interactionSource = cardInteraction)
                                    .clickable(
                                        interactionSource = cardInteraction,
                                        indication = LocalIndication.current,
                                        role = Role.Button,
                                    ) { controller.selectGame(game.id) }
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    CollectorOpenBoxArtwork(game = game, isOpen = selected, animPhase = if (selected) animPhase else 0f)
                                }
                                Text(game.title, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 3. RIGHT DETAIL PANEL
        RightDetailPanel(
            controller = controller,
            animPhase = animPhase,
            onOpenStage = onOpenStage,
        )
    }
}

@Composable
private fun RightDetailPanel(
    controller: MuseumController,
    animPhase: Float,
    onOpenStage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(385.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD90F172A), Color(0xD41E293B)),
                ),
            )
            .border(1.2.dp, Color(0x48FFFFFF), RoundedCornerShape(28.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        when (controller.activeTab) {
            LeftNavTab.SERIES -> {
                val item = MuseumCatalogRepository.seriesList.firstOrNull { it.id == controller.selectedSeriesId }
                    ?: MuseumCatalogRepository.seriesList.first()
                CategoryDetailView(
                    title = item.name,
                    badge = item.animLabel,
                    description = item.description,
                    theme = item.dioramaTheme,
                    captions = item.sampleCaptions,
                    primaryButtonText = "▶ 展开本系列游戏",
                    animPhase = animPhase,
                    onExpand = { controller.expandCategoryToAllGames(seriesId = item.id) },
                    onStarRing = { controller.enterStarRingMode(onOpenStage) },
                )
            }
            LeftNavTab.GENRE -> {
                val item = MuseumCatalogRepository.genreList.firstOrNull { it.id == controller.selectedGenreId }
                    ?: MuseumCatalogRepository.genreList.first()
                CategoryDetailView(
                    title = item.name,
                    badge = item.animLabel,
                    description = item.description,
                    theme = item.dioramaTheme,
                    captions = item.sampleCaptions,
                    primaryButtonText = "▶ 展开本类游戏",
                    animPhase = animPhase,
                    onExpand = { controller.expandCategoryToAllGames(genreId = item.id) },
                    onStarRing = { controller.enterStarRingMode(onOpenStage) },
                )
            }
            LeftNavTab.PUBLISHER -> {
                val item = MuseumCatalogRepository.publisherList.firstOrNull { it.id == controller.selectedPublisherId }
                    ?: MuseumCatalogRepository.publisherList.first()
                CategoryDetailView(
                    title = item.name,
                    badge = item.animLabel,
                    description = item.description,
                    theme = item.dioramaTheme,
                    captions = item.sampleCaptions,
                    primaryButtonText = "▶ 展开本厂游戏",
                    animPhase = animPhase,
                    onExpand = { controller.expandCategoryToAllGames(publisherId = item.id) },
                    onStarRing = { controller.enterStarRingMode(onOpenStage) },
                )
            }
            LeftNavTab.SETTINGS -> {
                SettingsDetailPanel(controller)
            }
            else -> {
                val game = controller.currentSelectedGame()
                if (game == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("当前筛选条件下暂无匹配游戏", fontSize = 14.sp, color = Color(0xFF94A3B8))
                            Button(onClick = { controller.clearAllFilters() }) { Text("重置筛选条件") }
                        }
                    }
                } else {
                    GameDetailContent(
                        game = game,
                        controller = controller,
                        animPhase = animPhase,
                        onOpenStage = onOpenStage,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryDetailView(
    title: String,
    badge: String,
    description: String,
    theme: com.yuha.picoretromuseum.model.DioramaTheme,
    captions: List<String>,
    primaryButtonText: String,
    animPhase: Float,
    onExpand: () -> Unit,
    onStarRing: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SmallHudPill("● $badge", Color(0x2838BDF8)) {}
            Text("四层生态大舞台", fontSize = 11.5.sp, color = Color(0xFF94A3B8))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0x400F172A)),
        ) {
            Diorama3DContainer(
                theme = theme,
                isFocused = true,
                animPhase = animPhase,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(description, fontSize = 12.5.sp, color = Color(0xFFCBD5E1), maxLines = 3)
            Text("代表画面横向滚动预览（左右滑动）", fontSize = 11.5.sp, color = Color(0xFF7DD3FC))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(captions) { cap ->
                    Box(
                        modifier = Modifier
                            .size(124.dp, 68.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0F172A))))
                            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(12.dp))
                            .padding(8.dp),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        Text(cap, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.weight(1.25f)) {
                Button(onClick = onExpand) { Text(primaryButtonText) }
            }
            Box(modifier = Modifier.weight(0.95f)) {
                Button(onClick = onStarRing) { Text("🪐 本组开星环") }
            }
        }
    }
}

@Composable
private fun GameDetailContent(
    game: com.yuha.picoretromuseum.model.RetroGame,
    controller: MuseumController,
    animPhase: Float,
    onOpenStage: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        // Auto-Play Video Toggle Row (aligned with layout_02_minimal_three_panel.png)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x2810B981))
                    .border(1.dp, Color(0x6634D399), RoundedCornerShape(99.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF34D399)))
                Text(
                    text = when {
                        !game.hasPreviewVideo -> "静态展示 (无视频)"
                        controller.previewVideoActive -> "实机视频预览中"
                        else -> "2s 后自动切入视频"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF86EFAC),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("自动播放视频", fontSize = 11.sp, color = Color.White)
                Switch(checked = controller.autoPlayVideoEnabled, onCheckedChange = {
                    controller.autoPlayVideoEnabled = it
                    if (!it) {
                        controller.previewVideoActive = false
                        controller.audio.isPreviewVideoPlaying = false
                    }
                })
            }
        }

        // Main Preview Stage (High-tech CRT Screen with scanlines, timer & corner PIP)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1E1B4B), Color(0xFF0F172A)),
                    ),
                )
                .border(1.2.dp, Color(0x557DD3FC), RoundedCornerShape(20.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = controller.previewTick.toFloat() * 0.08f
                // CRT Scanlines & Background Silhouette
                drawRect(Color(0xFF18153A), topLeft = Offset(0f, 0f), size = size)
                // Gameplay background hills / castle silhouette
                drawRect(Color(0xFF0A081D), topLeft = Offset(0f, size.height * 0.65f), size = Size(size.width, size.height * 0.35f))
                drawRect(Color(0xFF131131), topLeft = Offset(size.width * 0.15f, size.height * 0.45f), size = Size(size.width * 0.22f, size.height * 0.55f))
                drawRect(Color(0xFF131131), topLeft = Offset(size.width * 0.55f, size.height * 0.50f), size = Size(size.width * 0.26f, size.height * 0.50f))

                // Floating player character & glowing orb
                val orbY = size.height * 0.40f + sin(t * 1.5f) * 12f
                drawCircle(Color(0xFFEF4444), radius = 28f, center = Offset(size.width * 0.72f, orbY))
                drawCircle(Color(0xFFFDE047), radius = 14f, center = Offset(size.width * 0.72f, orbY))

                // Hero jumper
                val jumperX = size.width * (0.28f + 0.20f * absSin(t * 0.5f))
                val jumperY = size.height * 0.62f - absSin(t * 1.8f) * 36f
                drawRoundRect(
                    color = Color(0xFF38BDF8),
                    topLeft = Offset(jumperX, jumperY),
                    size = Size(26f, 32f),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                // Sword slash arc
                drawArc(
                    color = Color(0xFFFDE047),
                    startAngle = 200f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(jumperX - 10f, jumperY - 14f),
                    size = Size(46f, 46f),
                    style = Stroke(width = 3.5f),
                )

                // Subtly overlaid CRT Scanlines
                for (lineY in 0 until size.height.toInt() step 6) {
                    drawLine(
                        color = Color(0x18000000),
                        start = Offset(0f, lineY.toFloat()),
                        end = Offset(size.width, lineY.toFloat()),
                        strokeWidth = 1.5f,
                    )
                }
            }

            // Top-Left Badge: ● GAMEPLAY PREVIEW
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x99000000))
                    .border(0.8.dp, Color(0x44FFFFFF), RoundedCornerShape(99.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                    Text("GAMEPLAY PREVIEW", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            // Corner Collector Open-Box PIP
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(68.dp, 60.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xCC0F172A))
                    .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp)),
            ) {
                CollectorOpenBoxArtwork(game = game, isOpen = true, animPhase = animPhase)
            }

            // Bottom Video Progress Bar + Caption & Time
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xBB0A0F1D))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                // Progress Line
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0x33FFFFFF)),
                ) {
                    val progressFraction = ((controller.previewTick % 600) / 600f).coerceIn(0.15f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF67E8F9)))),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("实机预览视频 (无视频时自动仅显示静图)", fontSize = 9.5.sp, color = Color(0xFF94A3B8))
                    Text("00:14 / 00:45", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFCBD5E1))
                }
            }
        }

        // Game Meta (Aligned with layout_02)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = game.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                // Circular Golden Star Button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0x28FFFFFF))
                        .border(1.dp, if (game.isFavorite) Color(0xFFFACC15) else Color(0x44FFFFFF), CircleShape)
                        .clickable { controller.toggleFavorite(game.id) },
                ) {
                    Text(
                        text = if (game.isFavorite) "★" else "☆",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (game.isFavorite) Color(0xFFFACC15) else Color(0xFF94A3B8),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${game.releaseYear} · ${MuseumCatalogRepository.publisherNameById(game.publisherId)} · ${MuseumCatalogRepository.genreNameById(game.genreId)}",
                    fontSize = 11.5.sp,
                    color = Color(0xFF94A3B8),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x2638BDF8))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text("内置只读属性", fontSize = 9.5.sp, color = Color(0xFF7DD3FC), fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                text = game.description,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Color(0xFFCBD5E1),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Dual Launch Rituals: [ ▶ 开始游戏 ] (White Pill) + [ 📺 客厅插卡 ] (Dark Pill)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (startInteraction, startGaze) = rememberGazeHovered()
            val startScale = if (startGaze) 1.04f else 1.0f
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1.15f)
                    .height(44.dp)
                    .graphicsLayer(scaleX = startScale, scaleY = startScale)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White)
                    .hoverable(startInteraction)
                    .clickable(
                        interactionSource = startInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                    ) { controller.launchQuickStart(game, onOpenStage) },
            ) {
                Text("▶ 开始游戏", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
            }

            val (insertInteraction, insertGaze) = rememberGazeHovered()
            val insertScale = if (insertGaze) 1.04f else 1.0f
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .graphicsLayer(scaleX = insertScale, scaleY = insertScale)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x35FFFFFF))
                    .border(1.2.dp, if (insertGaze) Color(0xFFBAE6FD) else Color(0x66FFFFFF), RoundedCornerShape(99.dp))
                .hoverable(insertInteraction)
                .clickable(
                    interactionSource = insertInteraction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) { controller.launchLivingRoomWaitInsert(game, onOpenStage) },
            ) {
                Text("📺 客厅插卡", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

/**
 * Scheme A Full -> Share Switch Result inside DefaultWindowContainer:
 * 1m 3D TV stays in upper zone (with collapsible Top-of-TV 5-skin drawer & adaptive distance),
 * and the 3D Console (with locked cartridge) automatically flies up to dock neatly right beneath the TV!
 */
@Composable
private fun SchemeADockedSharedPlayer(
    controller: MuseumController,
    onReturnFull: () -> Unit,
    onEjectExit: () -> Unit,
) {
    val game = controller.currentSelectedGame()
    val skin = controller.tvSkin
    val bmp = controller.liveFrameBitmap
    val dist = String.format(Locale.US, "%.2fm", controller.tvPlacements.distanceMetersFor(skin))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Collapsible Top-of-TV Skin Drawer (normally slim pill above TV)
        if (!controller.tvTopDrawerExpanded) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x33FFFFFF))
                    .border(1.dp, Color(0x4DFFFFFF), RoundedCornerShape(99.dp))
                    .clickable {
                        controller.tvTopDrawerExpanded = true
                        controller.tvTopDrawerAutoHideTick = 0
                    }
                    .padding(horizontal = 24.dp, vertical = 5.dp),
            ) {
                Text("─── 📺 换电视 (${skin.displayName} · 视距 $dist) ───", fontSize = 12.sp, color = Color(0xFFE0F2FE))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xD81E293B))
                    .border(1.dp, Color(0x887DD3FC), RoundedCornerShape(18.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TvSkinStyle.entries.chunked(4).forEach { rowSkins ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowSkins.forEach { style ->
                            val sel = style == skin
                            SmallHudPill(
                                label = if (style.eraTag.isNotBlank()) "${style.displayName} (${style.eraTag})" else style.displayName,
                                bgColor = if (sel) Color(0xFF0284C7) else Color(0x22FFFFFF),
                            ) { controller.selectTvSkin(style) }
                        }
                    }
                }
            }
        }

        // Upper 3D TV Window + Live 60fps Framebuffer
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1.4f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(skin.bodyColorHex))
                    .border(3.dp, Color(skin.accentColorHex), RoundedCornerShape(24.dp))
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "方案 A · 共享立体合体窗 (${game?.title ?: ""}) · SCORE ${controller.gameScore}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    SmallHudPill("⏏ 拔卡退出", Color(0x55EF4444), onClick = onEjectExit)
                }

                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Retro Live Screen",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }

                // Docked 3D Console directly under the 3D TV base!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF312E81))
                        .border(1.5.dp, Color(0xFFA5B4FC), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (controller.ejectState == EjectState.SUSPENDED_15CM_PAUSED) {
                            "3D 主机已停靠下方 · 卡带悬停 +15cm (暂停)"
                        } else {
                            "3D 主机已飞上电视正下方合体停靠 (${game?.platform?.shortCode ?: "GBA"})"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE0E7FF),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (controller.ejectState == EjectState.SUSPENDED_15CM_PAUSED) {
                            SmallHudPill("推回续玩", Color(0x4522C55E)) { controller.pushSuspendedCartBackIn() }
                        } else {
                            SmallHudPill("⏏ 弹出 (+15cm)", Color(0x45F59E0B)) { controller.triggerCouchRemoteEject() }
                        }
                        SmallHudPill("🌌 切回 Full 客厅", Color(0xFF10B981), onClick = onReturnFull)
                    }
                }
            }

            // Right Side Compact Gamepad + Save/Load + Browser Guide Info
            Column(
                modifier = Modifier
                    .width(290.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0x990F172A))
                    .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(24.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("共享多窗手牌控制 & 攻略共存提示", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7DD3FC))
                Text("当前已收敛在 WindowContainer 安全边界内，可在右侧直接打开 PICO 浏览器查图文攻略；点「🌌 切回 Full 客厅」后主机自动飞回您身前 0.5m 原位！", fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallHudPill("◀", Color(0x28FFFFFF)) { controller.stepGameplayFrame(PadInput.LEFT) }
                    SmallHudPill("▲", Color(0x28FFFFFF)) { controller.stepGameplayFrame(PadInput.UP) }
                    SmallHudPill("▶", Color(0x28FFFFFF)) { controller.stepGameplayFrame(PadInput.RIGHT) }
                    SmallHudPill("A 跳", Color(0x5522C55E)) { controller.stepGameplayFrame(PadInput.BTN_A) }
                    SmallHudPill("B 攻", Color(0x55F59E0B)) { controller.stepGameplayFrame(PadInput.BTN_B) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallHudPill("滤镜:${controller.filterMode.label}", Color(0x28FFFFFF)) { controller.cycleFilterMode() }
                    SmallHudPill("${controller.speedMultiplier}x", Color(0x28FFFFFF)) { controller.cycleSpeedMultiplier() }
                }
            }
        }
    }
}

@Composable
private fun LeftCapsuleRail(
    items: List<LeftNavTab>,
    activeTab: LeftNavTab?,
    onClickTab: (LeftNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(58.dp)
            .wrapContentHeight()
            .clip(RoundedCornerShape(99.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0x80334155),
                        Color(0x681E293B),
                        Color(0x78334155),
                    ),
                ),
            )
            .border(1.4.dp, Color(0xAAFFFFFF), RoundedCornerShape(99.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { tab ->
            if (tab == LeftNavTab.SETTINGS || (tab != LeftNavTab.BACK && items.first() == LeftNavTab.BACK && tab == LeftNavTab.SERIES)) {
                Box(modifier = Modifier.width(22.dp).height(1.dp).background(Color(0x55FFFFFF)))
            }
            val selected = tab == activeTab
            val (tabInteraction, tabGaze) = rememberGazeHovered()
            val tabScale = if (tabGaze) 1.08f else 1.0f
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .graphicsLayer(scaleX = tabScale, scaleY = tabScale)
                    .clip(CircleShape)
                    .background(
                        when {
                            selected -> Color(0x52FFFFFF)
                            tabGaze -> Color(0x36FFFFFF)
                            else -> Color.Transparent
                        },
                    )
                    .border(
                        width = if (tabGaze || selected) 1.2.dp else 0.dp,
                        color = when {
                            tabGaze -> Color(0xFFDDD6FE)
                            selected -> Color(0xCCFFFFFF)
                            else -> Color.Transparent
                        },
                        shape = CircleShape,
                    )
                    .hoverable(interactionSource = tabInteraction)
                    .clickable(
                        interactionSource = tabInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                    ) { onClickTab(tab) },
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (selected || tabGaze) Color.White else Color(0xEEFFFFFF)
                Canvas(modifier = Modifier.size(19.dp)) {
                    drawNavVectorIcon(tab = tab, tint = tint)
                }
            }
        }
    }
}

private fun DrawScope.drawNavVectorIcon(tab: LeftNavTab, tint: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (tab) {
        LeftNavTab.BACK -> {
            drawLine(tint, Offset(w * 0.78f, cy), Offset(w * 0.22f, cy), strokeWidth = stroke.width, cap = StrokeCap.Round)
            val head = Path().apply {
                moveTo(w * 0.45f, h * 0.26f)
                lineTo(w * 0.22f, cy)
                lineTo(w * 0.45f, h * 0.74f)
            }
            drawPath(head, tint, style = stroke)
        }
        LeftNavTab.SERIES -> {
            // Overlapping stacked collection cards
            drawRoundRect(tint, Offset(w * 0.16f, h * 0.28f), Size(w * 0.52f, h * 0.54f), CornerRadius(w * 0.08f), style = stroke)
            val backCard = Path().apply {
                moveTo(w * 0.34f, h * 0.18f)
                lineTo(w * 0.78f, h * 0.18f)
                lineTo(w * 0.78f, h * 0.66f)
            }
            drawPath(backCard, tint, style = stroke)
            drawLine(tint, Offset(w * 0.28f, h * 0.44f), Offset(w * 0.56f, h * 0.44f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.28f, h * 0.60f), Offset(w * 0.48f, h * 0.60f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
        LeftNavTab.GENRE -> {
            // 4-point diamond / geometric category symbol
            val r = w * 0.14f
            drawCircle(tint, radius = r, center = Offset(cx, h * 0.24f), style = stroke)
            drawCircle(tint, radius = r, center = Offset(cx, h * 0.76f), style = stroke)
            drawCircle(tint, radius = r, center = Offset(w * 0.24f, cy), style = stroke)
            drawCircle(tint, radius = r, center = Offset(w * 0.76f, cy), style = stroke)
        }
        LeftNavTab.PUBLISHER -> {
            // Classical museum columns facade
            val roof = Path().apply {
                moveTo(w * 0.14f, h * 0.32f)
                lineTo(cx, h * 0.14f)
                lineTo(w * 0.86f, h * 0.32f)
                close()
            }
            drawPath(roof, tint, style = stroke)
            drawLine(tint, Offset(w * 0.26f, h * 0.36f), Offset(w * 0.26f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(cx, h * 0.36f), Offset(cx, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.74f, h * 0.36f), Offset(w * 0.74f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.14f, h * 0.80f), Offset(w * 0.86f, h * 0.80f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
        LeftNavTab.ALL_GAMES -> {
            // Clean 2x2 rounded grid
            val boxSize = Size(w * 0.28f, h * 0.28f)
            val r = CornerRadius(w * 0.06f)
            drawRoundRect(tint, Offset(w * 0.16f, h * 0.16f), boxSize, r, style = stroke)
            drawRoundRect(tint, Offset(w * 0.56f, h * 0.16f), boxSize, r, style = stroke)
            drawRoundRect(tint, Offset(w * 0.16f, h * 0.56f), boxSize, r, style = stroke)
            drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), boxSize, r, style = stroke)
        }
        LeftNavTab.FAVORITES -> {
            // Crisp 5-point star outline
            val star = Path()
            val outer = w * 0.40f
            val inner = w * 0.17f
            for (i in 0 until 10) {
                val angle = -PI / 2.0 + i * PI / 5.0
                val rad = if (i % 2 == 0) outer else inner
                val px = cx + (rad * cos(angle)).toFloat()
                val py = cy + (rad * sin(angle)).toFloat()
                if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
            }
            star.close()
            drawPath(star, tint, style = stroke)
        }
        LeftNavTab.RECENT -> {
            // Clock circle + hands
            drawCircle(tint, radius = w * 0.36f, center = Offset(cx, cy), style = stroke)
            drawLine(tint, Offset(cx, cy), Offset(cx, h * 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(cx, cy), Offset(w * 0.68f, h * 0.58f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
        LeftNavTab.SETTINGS -> {
            // Gear cogwheel outline + center ring
            drawCircle(tint, radius = w * 0.14f, center = Offset(cx, cy), style = stroke)
            drawCircle(tint, radius = w * 0.28f, center = Offset(cx, cy), style = stroke)
            for (i in 0 until 8) {
                val angle = i * PI / 4.0
                val x0 = cx + (w * 0.28f * cos(angle)).toFloat()
                val y0 = cy + (w * 0.28f * sin(angle)).toFloat()
                val x1 = cx + (w * 0.39f * cos(angle)).toFloat()
                val y1 = cy + (w * 0.39f * sin(angle)).toFloat()
                drawLine(tint, Offset(x0, y0), Offset(x1, y1), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun <T> SwipeableGrid2x4(
    items: List<T>,
    controller: MuseumController,
    filterKey: Any,
    emptyMessage: String,
    animPhase: Float = 0f,
    monitorTitle: ((T) -> String)? = null,
    monitorBadge: ((T) -> String)? = null,
    monitorColorHex: ((T) -> Long)? = null,
    isItemSelected: ((T) -> Boolean)? = null,
    onSelectItem: ((T) -> Unit)? = null,
    cardContent: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyMessage, fontSize = 13.5.sp, color = Color(0xFF94A3B8))
        }
        return
    }

    val pages = remember(items) { items.chunked(MuseumCatalogRepository.PAGE_SIZE) }
    val pagerState = rememberPagerState(
        initialPage = controller.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
        pageCount = { pages.size },
    )
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(filterKey, pages.size) {
        val target = controller.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        if (pagerState.currentPage != target) {
            pagerState.scrollToPage(target)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (controller.currentPage != pagerState.currentPage) {
            controller.currentPage = pagerState.currentPage
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (monitorTitle != null) {
            val currentPageItems = pages.getOrElse(pagerState.currentPage) { emptyList() }
            TopFourMonitorArcadeStrip(
                pageItems = currentPageItems,
                animPhase = animPhase,
                getTitle = monitorTitle,
                getBadge = monitorBadge ?: { "" },
                getColorHex = monitorColorHex ?: { 0xFF38BDF8 },
                isSelected = isItemSelected ?: { false },
                onSelect = onSelectItem ?: {},
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
        ) { pageIndex ->
            val pageItems = pages.getOrElse(pageIndex) { emptyList() }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (r in 0..1) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (c in 0..3) {
                            val item = pageItems.getOrNull(r * 4 + c)
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                if (item != null) {
                                    cardContent(item)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimal Capsule Pagination matching layout_02: [ ‹ 上一页 ] [ 01 / 12 ] [ 下一页 › ]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x38000000))
                    .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(99.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val canPrev = pagerState.currentPage > 0
                val (prevInteraction, prevGaze) = rememberGazeHovered()
                Text(
                    text = "‹ 上一页",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canPrev) (if (prevGaze) Color(0xFF7DD3FC) else Color.White) else Color(0x55FFFFFF),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .hoverable(prevInteraction)
                        .clickable(enabled = canPrev) {
                            coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )

                Text(
                    text = String.format(
                        Locale.US,
                        "%02d / %02d",
                        pagerState.currentPage + 1,
                        pages.size.coerceAtLeast(1),
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFEF3C7),
                )

                val canNext = pagerState.currentPage < pages.size - 1
                val (nextInteraction, nextGaze) = rememberGazeHovered()
                Text(
                    text = "下一页 ›",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canNext) (if (nextGaze) Color(0xFF7DD3FC) else Color.White) else Color(0x55FFFFFF),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .hoverable(nextInteraction)
                        .clickable(enabled = canNext) {
                            coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun <T> TopFourMonitorArcadeStrip(
    pageItems: List<T>,
    animPhase: Float,
    getTitle: (T) -> String,
    getBadge: (T) -> String,
    getColorHex: (T) -> Long,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
) {
    // 1-to-1 aligned with the 4 columns of the 2x4 grid below;
    // Only 1 column runs LIVE animated playback (single-decoder budget), the other 3 show low-power scanline stills.
    val colItems = List(4) { col ->
        val bottom = pageItems.getOrNull(4 + col)
        val top = pageItems.getOrNull(col)
        if (bottom != null && isSelected(bottom)) bottom else top
    }
    val selectedCol = colItems.indexOfFirst { it != null && isSelected(it) }
    val activeCol = if (selectedCol >= 0) selectedCol else ((animPhase * 0.35f).toInt().mod(4))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        colItems.forEachIndexed { col, item ->
            if (item == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x660B0F19))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("NO SIGNAL", fontSize = 9.sp, color = Color(0xFF475569))
                }
            } else {
                val isLive = col == activeCol
                val accentColor = Color(getColorHex(item))
                val (monInteraction, monGaze) = rememberGazeHovered()
                val monScale = if (monGaze) 1.03f else 1.0f
                val effectivePhase = if (isLive) animPhase else (col * 1.15f)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer(scaleX = monScale, scaleY = monScale)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F19))
                        .border(
                            width = if (isLive || monGaze) 1.5.dp else 1.dp,
                            color = when {
                                monGaze -> Color(0xFFE0F2FE)
                                isLive -> Color(0xFF38BDF8)
                                else -> Color(0x33FFFFFF)
                            },
                            shape = RoundedCornerShape(10.dp),
                        )
                        .hoverable(monInteraction)
                        .clickable(
                            interactionSource = monInteraction,
                            indication = LocalIndication.current,
                            role = Role.Button,
                        ) { onSelect(item) }
                        .padding(4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(accentColor.copy(alpha = 0.25f), Color(0xFF0F172A)),
                                ),
                            ),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            // Retro CRT pixel mountains / stage blocks
                            drawRect(accentColor.copy(alpha = 0.22f), Offset(0f, h * 0.72f), Size(w, h * 0.28f))
                            drawRect(accentColor.copy(alpha = 0.45f), Offset(w * 0.10f, h * 0.48f), Size(w * 0.14f, h * 0.24f))
                            drawRect(accentColor.copy(alpha = 0.35f), Offset(w * 0.70f, h * 0.42f), Size(w * 0.18f, h * 0.30f))
                            // Animated pixel hero / projectile (runs smoothly when LIVE, frozen still frame otherwise)
                            val heroX = w * 0.25f + (sin(effectivePhase * 1.6f) * 0.16f + 0.16f) * w
                            val heroY = h * 0.44f - abs(sin(effectivePhase * 3.1f)) * (h * 0.16f)
                            drawRoundRect(
                                color = if (isLive) Color(0xFFFEF08A) else accentColor.copy(alpha = 0.85f),
                                topLeft = Offset(heroX, heroY),
                                size = Size(h * 0.24f, h * 0.24f),
                                cornerRadius = CornerRadius(3f, 3f),
                            )
                            if (isLive) {
                                val shotX = (heroX + h * 0.28f + ((effectivePhase * 0.9f) % 1f) * w * 0.45f) % w
                                drawCircle(Color(0xFF38BDF8), radius = 3.2f, center = Offset(shotX, heroY + h * 0.11f))
                            }
                            // Subtle CRT horizontal scanlines
                            var y = 2f
                            while (y < h) {
                                drawLine(Color(0x28000000), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                                y += 4f
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isLive) "● LIVE" else "PAUSE",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isLive) Color(0xFF4ADE80) else Color(0xFF94A3B8),
                            )
                            val badge = getBadge(item)
                            if (badge.isNotEmpty()) {
                                Text(
                                    text = badge,
                                    fontSize = 8.sp,
                                    color = Color(0xFFBAE6FD),
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        text = getTitle(item),
                        fontSize = 9.5.sp,
                        fontWeight = if (isLive) FontWeight.Bold else FontWeight.Medium,
                        color = if (isLive) Color(0xFFE0F2FE) else Color(0xFFCBD5E1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryCardCell(
    selected: Boolean,
    title: String,
    sub: String,
    theme: com.yuha.picoretromuseum.model.DioramaTheme,
    animTag: String,
    animPhase: Float,
    onClick: () -> Unit,
) {
    val (interactionSource, gazeActive) = rememberGazeHovered()
    val scale = if (gazeActive) 1.04f else 1.0f
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(RoundedCornerShape(20.dp))
            .background(
                when {
                    selected -> Color(0x3D38BDF8)
                    gazeActive -> Color(0x2EFFFFFF)
                    else -> Color(0x16FFFFFF)
                },
            )
            .border(
                width = if (selected || gazeActive) 1.6.dp else 1.dp,
                color = when {
                    gazeActive -> Color(0xCCE0F2FE)
                    selected -> Color(0xAA7DD3FC)
                    else -> Color(0x28FFFFFF)
                },
                shape = RoundedCornerShape(20.dp),
            )
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (selected) {
            Text(animTag, fontSize = 9.5.sp, color = Color(0xFF7DD3FC), fontWeight = FontWeight.Bold)
        } else {
            Spacer(modifier = Modifier.height(10.dp))
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            MiniatureDioramaArtwork(theme = theme, animPhase = if (selected) animPhase else 0f)
        }
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, fontSize = 10.sp, color = Color(0xFF94A3B8))
    }
}

@Composable
private fun SettingsMenuPanel(controller: MuseumController) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x220F172A))
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("⚙ 系统设置", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("选择设置项，在右侧面板配置目录或查看应用介绍", fontSize = 12.sp, color = Color(0xFF94A3B8))

        SettingsSection.entries.forEach { section ->
            val selected = controller.activeSettingsSection == section
            val previewText = when (section) {
                SettingsSection.ROM_DIR -> controller.romDirectoryPath
                SettingsSection.MEDIA_DIR -> controller.mediaPackDirectoryPath
                SettingsSection.ABOUT -> "PICO 复古游戏博物馆 · v1.0.0"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) Color(0x380EA5E9) else Color(0x24FFFFFF))
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) Color(0xFF38BDF8) else Color(0x33FFFFFF),
                        shape = RoundedCornerShape(16.dp),
                    )
                    .clickable { controller.selectSettingsSection(section) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${section.icon} ${section.title}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color(0xFFE0F2FE) else Color.White,
                    )
                    Text(
                        text = if (selected) "当前查看 ›" else "点开 ›",
                        fontSize = 11.5.sp,
                        color = if (selected) Color(0xFF7DD3FC) else Color(0xFF94A3B8),
                    )
                }
                Text(section.subtitle, fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
                Text(
                    text = previewText,
                    fontSize = 11.sp,
                    color = Color(0xFF7DD3FC),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x1EFFFFFF))
                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("快捷体验开关", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Shared / Full 空间彩蛋", fontSize = 12.5.sp, color = Color.White)
                Switch(checked = controller.easterEggsEnabled, onCheckedChange = { controller.easterEggsEnabled = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("详情页 2 秒自动播放预览视频", fontSize = 12.5.sp, color = Color.White)
                Switch(checked = controller.autoPlayVideoEnabled, onCheckedChange = { controller.autoPlayVideoEnabled = it })
            }
            Text(
                text = "固定背景音乐目录（免设置自动乱序）：/sdcard/PicoRetroMuseum/bgm/",
                fontSize = 11.sp,
                color = Color(0xFF94A3B8),
            )
        }
    }
}

@Composable
private fun SettingsDetailPanel(controller: MuseumController) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (controller.activeSettingsSection) {
            SettingsSection.ROM_DIR -> RomDirSettingsDetail(controller)
            SettingsSection.MEDIA_DIR -> MediaDirSettingsDetail(controller)
            SettingsSection.ABOUT -> AboutSettingsDetail()
        }
    }
}

@Composable
private fun RomDirSettingsDetail(controller: MuseumController) {
    var draftPath by remember(controller.romDirectoryPath) {
        mutableStateOf(controller.romDirectoryPath)
    }
    Text("💾 ROM 目录", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Text(
        "设置本地复古游戏 ROM 的根目录。应用会按主机平台子文件夹（如 nes/、sfc/、gba/、ps1/、md/、pce/）索引游戏镜像。",
        fontSize = 12.sp,
        color = Color(0xFFCBD5E1),
    )
    TextField(
        value = draftPath,
        onValueChange = { draftPath = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(MuseumController.DEFAULT_ROM_DIR) },
        singleLine = true,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            controller.updateRomDirectory(draftPath)
            controller.scanRomDirectory()
        }) {
            Text("保存并扫描")
        }
        Button(onClick = { controller.resetRomDirectory() }) {
            Text("恢复默认")
        }
    }
    Text("常用路径快捷选择：", fontSize = 11.5.sp, color = Color(0xFF94A3B8))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            MuseumController.DEFAULT_ROM_DIR,
            "/sdcard/ROMs/",
            "/sdcard/Download/roms/",
        ).forEach { preset ->
            SmallHudPill(preset.removePrefix("/sdcard"), Color(0x2838BDF8)) {
                draftPath = preset
                controller.updateRomDirectory(preset)
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x220EA5E9))
            .border(1.dp, Color(0x4438BDF8), RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Text("状态：${controller.romScanSummary}", fontSize = 12.sp, color = Color(0xFFBAE6FD))
    }
    Text(
        "支持格式：.nes / .sfc / .smc / .gb / .gbc / .gba / .md / .gen / .bin / .cue / .iso / .chd / .pce / .zip",
        fontSize = 11.sp,
        color = Color(0xFF94A3B8),
    )
}

@Composable
private fun MediaDirSettingsDetail(controller: MuseumController) {
    var draftPath by remember(controller.mediaPackDirectoryPath) {
        mutableStateOf(controller.mediaPackDirectoryPath)
    }
    Text("🎞 媒体包目录", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Text(
        "配置游戏封面、3D 包装盒贴图、2 秒实机预览视频与厂商徽标的本地媒体包路径。",
        fontSize = 12.sp,
        color = Color(0xFFCBD5E1),
    )
    TextField(
        value = draftPath,
        onValueChange = { draftPath = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(MuseumController.DEFAULT_MEDIA_DIR) },
        singleLine = true,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            controller.updateMediaPackDirectory(draftPath)
            controller.scanMediaPackDirectory()
        }) {
            Text("保存并扫描")
        }
        Button(onClick = { controller.resetMediaPackDirectory() }) {
            Text("恢复默认")
        }
    }
    Text("常用路径快捷选择：", fontSize = 11.5.sp, color = Color(0xFF94A3B8))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            MuseumController.DEFAULT_MEDIA_DIR,
            "/sdcard/RetroArch/thumbnails/",
            "/sdcard/Download/media/",
        ).forEach { preset ->
            SmallHudPill(preset.removePrefix("/sdcard"), Color(0x28A855F7)) {
                draftPath = preset
                controller.updateMediaPackDirectory(preset)
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x228B5CF6))
            .border(1.dp, Color(0x44A855F7), RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Text("状态：${controller.mediaScanSummary}", fontSize = 12.sp, color = Color(0xFFE9D5FF))
    }
    Text(
        "推荐子目录结构：\n• covers/  游戏海报与封面图（PNG / JPG）\n• boxes/   3D 盒装外封与卡带贴图\n• videos/  详情页 2 秒自动预览短片（MP4）\n• logos/   系列与厂商透明徽标",
        fontSize = 11.5.sp,
        color = Color(0xFF94A3B8),
    )
}

@Composable
private fun AboutSettingsDetail() {
    Text("🏛 关于 PICO Retro Museum", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x2A1E293B))
            .border(1.dp, Color(0x44FACC15), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("PICO 复古游戏博物馆（PICO Retro Museum）", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFEF08A))
            Text("版本：v1.0.0 · 基于 PICO Spatial SDK 6.2.8 构建", fontSize = 12.sp, color = Color(0xFFCBD5E1))
        }
    }
    Text(
        "应用介绍：\nPICO Retro Museum 是一款专为 PICO OS 6 空间计算打造的沉浸式复古游戏藏品馆与 MR 客厅游乐空间。它将实体电玩收藏的仪式感带入混合现实——在 Shared 模式下以立体展柜与 4 层 Amiibo 生态箱陈列历代名作；进入 Full MR 模式后，您可以亲手拿起卡带插入主机、在随年代演变的电视机前畅玩经典。",
        fontSize = 12.sp,
        color = Color(0xFFE2E8F0),
    )
    Text(
        "核心特性：\n• 9 大经典主机展区 + 金色五角星「★ 全部游戏」总馆\n• 年代自适应电视机（1983 CRT → 1996 特丽珑 → 2005 等离子 → 2018 OLED → 2024 120 寸激光巨幕）与原力拖拽摆放\n• 双模物理退卡（12cm 拔出与远程一键退卡）及 Shared ⇄ Full 方案 A 无缝合体窗\n• 星环 ↔ 3 秒复古炸弹 ↔ 零重力漂浮 ↔ 搓手黑洞空间彩蛋\n• 固定目录 /sdcard/PicoRetroMuseum/bgm/ 乱序背景音乐",
        fontSize = 11.5.sp,
        color = Color(0xFFCBD5E1),
    )
    Text(
        "技术栈：Kotlin · Jetpack Compose for XR · PICO Spatial UI & 3D Scene",
        fontSize = 11.sp,
        color = Color(0xFF94A3B8),
    )
}

@Composable
private fun AzChip(label: String, highlighted: Boolean, onClick: () -> Unit) {
    val (interactionSource, gazeActive) = rememberGazeHovered()
    val isCircle = label.length == 1

    val bgColor = when {
        highlighted -> Color(0xFFFACC15)
        gazeActive -> Color(0x6638BDF8)
        else -> Color.Transparent
    }
    val borderColor = when {
        gazeActive && highlighted -> Color(0xFFFFFFFF)
        gazeActive -> Color(0xCCBAE6FD)
        else -> Color.Transparent
    }
    val textColor = when {
        highlighted -> Color(0xFF0F172A)
        gazeActive -> Color(0xFFFEF08A)
        else -> Color(0xFFCBD5E1)
    }
    val scale = if (gazeActive) 1.22f else 1.0f

    val chipShape = if (isCircle) CircleShape else RoundedCornerShape(99.dp)
    val boxModifier = if (isCircle) {
        Modifier
            .size(24.dp)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(chipShape)
            .background(bgColor)
            .border(1.dp, borderColor, chipShape)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
    } else {
        Modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(chipShape)
            .background(bgColor)
            .border(1.dp, borderColor, chipShape)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = boxModifier,
    ) {
        Text(
            text = label,
            fontSize = if (isCircle) 11.sp else 10.5.sp,
            fontWeight = if (highlighted || gazeActive) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = textColor,
        )
    }
}

private fun absSin(rad: Float): Float {
    val s = sin(rad)
    return if (s < 0f) -s else s
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStarTrophy(center: Offset, radius: Float, color: Color) {
    val path = androidx.compose.ui.graphics.Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.44f
        val angle = -PI / 2.0 + i * PI / 5.0
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
    drawPath(path, Color(0xFFFEF08A), style = Stroke(width = 3f))
}
