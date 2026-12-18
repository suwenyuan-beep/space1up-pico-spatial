package com.yuha.picoretromuseum.ui.ingame

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.geometry.DpOffset3D
import com.pico.spatial.ui.foundation.geometry.NormalizedPoint3D
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.window.Augment
import com.pico.spatial.ui.foundation.window.AugmentContentAlignment
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.yuha.picoretromuseum.emulator.RomResolver
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.ImmersiveStage
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.platform.LaunchActivity
import com.yuha.picoretromuseum.spatial3d.BundledGlbCatalog
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import com.yuha.picoretromuseum.ui.planar.PlanarPillButton
import com.yuha.picoretromuseum.ui.planar.planarGlassCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

private const val DOCK_PREVIEW_TAG = "Space1UPDockPreview"

private data class HardwarePreviewSpec(
    val glbAsset: String,
    val maxSpanMeters: Float,
    val centerY: Float,
    val initialPitchDeg: Float,
    val initialYawDeg: Float,
    val fillRatio: Float = 0.72f,
)

private fun previewSpecForTv(skin: TvSkinStyle): HardwarePreviewSpec = when (skin.glbAssetName) {
    "tv_pvm_1341.glb" -> HardwarePreviewSpec("tv_pvm_1341.glb", 0.739f, 0.0f, 8f, -18f, 0.74f)
    "tv_crt_wood_80s.glb" -> HardwarePreviewSpec("tv_crt_wood_80s.glb", 0.780f, 0.0f, 8f, -18f, 0.74f)
    "tv_crt_29.glb" -> HardwarePreviewSpec("tv_crt_29.glb", 0.845f, 0.0f, 8f, -18f, 0.72f)
    "tv_trinitron.glb" -> HardwarePreviewSpec("tv_trinitron.glb", 0.757f, 0.0f, 8f, -18f, 0.74f)
    "tv_modern_slim_43.glb" -> HardwarePreviewSpec("tv_modern_slim_43.glb", 1.280f, 0.0f, 6f, -16f, 0.80f)
    "tv_gbc_giant.glb" -> HardwarePreviewSpec("tv_gbc_giant.glb", 0.758f, 0.173f, 6f, -16f, 0.76f)
    "tv_gba_giant.glb" -> HardwarePreviewSpec("tv_gba_giant.glb", 0.901f, 0.187f, 6f, -16f, 0.78f)
    "tv_psp_giant.glb" -> HardwarePreviewSpec("tv_psp_giant.glb", 1.060f, 0.0f, 6f, -16f, 0.80f)
    "tv_switch_43.glb" -> HardwarePreviewSpec("tv_switch_43.glb", 1.120f, 0.0f, 6f, -16f, 0.80f)
    "tv_tabletop_arcade.glb" -> HardwarePreviewSpec("tv_tabletop_arcade.glb", 1.008f, 0.230f, 8f, -20f, 0.74f)
    else -> HardwarePreviewSpec(skin.glbAssetName ?: "tv_pvm_1341.glb", 0.76f, 0.0f, 8f, -18f, 0.74f)
}

private fun previewSpecForDock(skin: DockSkinStyle): HardwarePreviewSpec = HardwarePreviewSpec(
    glbAsset = skin.glbAssetName,
    maxSpanMeters = 0.466f,
    centerY = 0.0f,
    initialPitchDeg = 24f,
    initialYawDeg = -22f,
    fillRatio = 0.82f,
)

private fun dockSubtitleFor(skin: DockSkinStyle): String = when (skin) {
    DockSkinStyle.ORBITAL_RING -> "经典红白双色主机造型"
    DockSkinStyle.RETRO_HIFI_WALNUT -> "超任四色彩条复古基座"
    DockSkinStyle.FAMICOM_TECH -> "半透明原子紫掌机风格"
    DockSkinStyle.CRYSTAL_PCB_GLASS -> "曜石黑竖纹经典主机基座"
}

/**
 * Music-Player-inspired Spatial Dock Control Center:
 * - Detached left vertical capsule nav rail (`Augment`): 电视 / 基座 / 拔出 / 按键 / 设置 + 2D 展厅
 * - TV & Dock tabs use the 2-step "Click thumbnail -> Interactive 3D Preview -> Confirm Apply" workflow
 * - Key Mapping is separated into its own dedicated tab independent from System Settings
 * - Styled 1:1 with the Nocturnal Starlight & Champagne-Gold spatial glass palette
 */
@Composable
fun DockControlPlanarWindow(controller: MuseumController) {
    val ctx = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val activeTab = controller.dockControlActiveTab.coerceIn(0, 4)

    var hasStoragePerm by remember { mutableStateOf(RomResolver.hasAllFilesPermission()) }
    var hasHandPerm by remember { mutableStateOf(LaunchActivity.isHandTrackingGranted(ctx)) }

    var previewTvSkin by remember { mutableStateOf(controller.tvSkin) }
    var previewDockSkin by remember { mutableStateOf(controller.dockSkin) }

    LaunchedEffect(controller.tvSkin) {
        if (controller.tvSkin != TvSkinStyle.BORDERLESS_2D) {
            previewTvSkin = controller.tvSkin
        }
    }
    LaunchedEffect(controller.dockSkin) {
        previewDockSkin = controller.dockSkin
    }

    DisposableEffect(Unit) {
        controller.dockControlWindowOpen = true
        onDispose {
            controller.dockControlWindowOpen = false
        }
    }

    LaunchedEffect(controller.isImmersiveStageOpen) {
        if (!controller.isImmersiveStageOpen) {
            runCatching { navigator.closeWindowContainer() }
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            hasStoragePerm = RomResolver.hasAllFilesPermission()
            hasHandPerm = LaunchActivity.isHandTrackingGranted(ctx)
            delay(800L)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Detached Left Vertical Capsule Navigation Rail (Music Player style)
        if (SpatialBuild.isSpatialPlatform()) {
            Augment(
                anchor = NormalizedPoint3D.Left,
                alignment = AugmentContentAlignment.CenterRight,
                offset = DpOffset3D(x = -20.dp, y = 0.dp, z = 0.dp),
                cornerRadius = 38.dp,
                enableMaterialBackground = false,
            ) {
                DockLeftCapsuleRail(
                    activeTab = activeTab,
                    onSelectTab = { controller.dockControlActiveTab = it },
                    onSwitchTo2D = {
                        controller.dockSwitchTo2DTick++
                        runCatching { navigator.closeWindowContainer() }
                    },
                )
            }
        }

        // Center Main Operation Panel
        Row(
            modifier = Modifier
                .fillMaxSize()
                .planarGlassCard(cornerRadius = 30.dp)
                .padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Fallback inline rail for non-spatial preview builds
            if (!SpatialBuild.isSpatialPlatform()) {
                DockLeftCapsuleRail(
                    activeTab = activeTab,
                    onSelectTab = { controller.dockControlActiveTab = it },
                    onSwitchTo2D = {
                        controller.dockSwitchTo2DTick++
                        runCatching { navigator.closeWindowContainer() }
                    },
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Clean section header
                val (sectionTitle, sectionSubtitle) = when (activeTab) {
                    0 -> "📺 3D 电视陈列" to "点击右侧图片预览 3D 电视模型，确认后应用到客厅"
                    1 -> "🎛 3D 基座陈列" to "点击右侧图片预览 3D 基座模型，确认后应用到展台"
                    2 -> "⏏ 快捷操作" to "查看当前已装载的主机、手办与游戏，并按安全顺序快捷拔出"
                    3 -> "🎮 手柄按键设置" to "独立配置蓝牙手柄与 PICO 手柄的模拟器按键映射"
                    else -> "⚙ 系统与展厅设置" to "ROM 目录权限、演示模式、背景音乐与空间声场"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = sectionTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = PlanarColors.TextPrimary,
                        )
                        Text(
                            text = sectionSubtitle,
                            fontSize = 11.5.sp,
                            color = PlanarColors.TextMuted,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(PlanarColors.Surface)
                            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(99.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        val badgeText = when (activeTab) {
                            0 -> "当前：${controller.tvSkin.displayName}"
                            1 -> "当前：${controller.dockSkin.displayName}"
                            3 -> "双柄独立映射"
                            else -> if (controller.demoModeEnabled) "演示模式" else "普通模式"
                        }
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PlanarColors.AccentGold,
                        )
                    }
                }

                // Active Tab Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        0 -> {
                            // TV Selector: Left 3D Preview + Confirm | Right Thumbnail Grid + Quick Scale Bar
                            val tvList = remember { TvSkinStyle.entries.filter { it != TvSkinStyle.BORDERLESS_2D } }
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Hardware3DPreviewCard(
                                    title = previewTvSkin.displayName,
                                    subtitle = previewTvSkin.eraTag,
                                    spec = previewSpecForTv(previewTvSkin),
                                    thumbAssetPath = previewTvSkin.thumbAssetPath(),
                                    isApplied = previewTvSkin == controller.tvSkin,
                                    confirmLabel = "确认切换电视",
                                    onConfirm = { controller.selectTvSkin(previewTvSkin) },
                                    modifier = Modifier
                                        .weight(0.42f)
                                        .fillMaxHeight(),
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(0.58f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    val tvScroll = rememberScrollState()
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .verticalScroll(tvScroll),
                                        verticalArrangement = Arrangement.spacedBy(9.dp),
                                    ) {
                                        tvList.chunked(3).forEach { rowSkins ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                            ) {
                                                rowSkins.forEach { style ->
                                                    SelectorThumbCard(
                                                        title = style.displayName,
                                                        subtitle = style.eraTag,
                                                        thumbAssetPath = style.thumbAssetPath(),
                                                        isPreviewing = style == previewTvSkin,
                                                        isApplied = style == controller.tvSkin,
                                                        cardHeight = 116.dp,
                                                        modifier = Modifier.weight(1f),
                                                        onClick = { previewTvSkin = style },
                                                    )
                                                }
                                                repeat(3 - rowSkins.size) {
                                                    Box(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }

                                    // Compact TV scale & aspect bar
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(PlanarColors.Surface)
                                            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            PlanarPillButton("− 缩小") { controller.dockScaleDownTick++ }
                                            PlanarPillButton("+ 放大") { controller.dockScaleUpTick++ }
                                            PlanarPillButton("↺ 居中") { controller.dockRecenterTvTick++ }
                                        }
                                        PlanarPillButton(
                                            label = "📐 ${controller.aspectMode.label}",
                                            selected = true,
                                        ) { controller.cycleAspectRatio() }
                                    }
                                }
                            }
                        }
                        1 -> {
                            // Dock Selector: Left 3D Preview + Confirm | Right 2x2 Thumbnail Grid
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Hardware3DPreviewCard(
                                    title = previewDockSkin.displayName,
                                    subtitle = dockSubtitleFor(previewDockSkin),
                                    spec = previewSpecForDock(previewDockSkin),
                                    thumbAssetPath = previewDockSkin.thumbAssetPath(),
                                    isApplied = previewDockSkin == controller.dockSkin,
                                    confirmLabel = "确认切换基座",
                                    onConfirm = { controller.selectDockSkin(previewDockSkin) },
                                    modifier = Modifier
                                        .weight(0.44f)
                                        .fillMaxHeight(),
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(0.56f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                                ) {
                                    DockSkinStyle.entries.chunked(2).forEach { rowSkins ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            rowSkins.forEach { style ->
                                                SelectorThumbCard(
                                                    title = style.displayName,
                                                    subtitle = dockSubtitleFor(style),
                                                    thumbAssetPath = style.thumbAssetPath(),
                                                    isPreviewing = style == previewDockSkin,
                                                    isApplied = style == controller.dockSkin,
                                                    cardHeight = 196.dp,
                                                    imagePadding = 0.dp,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight(),
                                                    onClick = { previewDockSkin = style },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        2 -> {
                            // 3-Slot Hardware Quick Actions with real Console / Amiibo / Game Cover artwork!
                            val dock = controller.immersiveDockState
                            val hasCart = dock.insertedGameId != null || dock.stage == ImmersiveStage.PLAYING
                            val hasAmiibo = dock.dockedAmiibo != null
                            val hasConsole = dock.dockedConsole != null
                            val activeGame = controller.emulator.activeGame
                                ?: dock.insertedGameId?.let { gid -> controller.games.firstOrNull { it.id == gid } }
                            val consoleThumbPath = dock.dockedConsole?.let { plat ->
                                if (plat == PlatformType.ARCADE) {
                                    "ui_thumbs/tv_tabletop_arcade.png"
                                } else {
                                    "console_previews/${plat.name.lowercase()}.png"
                                }
                            }
                            val amiiboThumbPath = dock.dockedAmiibo?.dioramaTheme?.let { theme ->
                                val stem = BundledGlbCatalog.dioramaGlbName(theme).removeSuffix(".glb")
                                "diorama_previews/$stem.png"
                            }
                            val gameCoverPath = activeGame?.let { g ->
                                resolveGameCoverAssetPath(ctx, g)
                            }
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    DockSlotControlCard(
                                        slotIndex = "01",
                                        slotTitle = "主机槽",
                                        itemLabel = dock.dockedConsole?.displayName ?: "空槽位",
                                        filled = hasConsole,
                                        previewAssetPath = consoleThumbPath,
                                        emptyEmoji = "🕹",
                                        buttonLabel = "⏏ 拔出主机",
                                        buttonEnabled = hasConsole && !hasAmiibo && !hasCart,
                                        hint = if (hasConsole && (hasAmiibo || hasCart)) "请先取下卡带与手办" else "点击取下当前主机",
                                        accentColor = PlanarColors.PillActive,
                                        modifier = Modifier.weight(1f),
                                    ) { controller.tryRemoveConsoleInImmersive() }

                                    DockSlotControlCard(
                                        slotIndex = "02",
                                        slotTitle = "手办槽",
                                        itemLabel = dock.dockedAmiibo?.label ?: "空槽位",
                                        filled = hasAmiibo,
                                        previewAssetPath = amiiboThumbPath,
                                        emptyEmoji = "🏆",
                                        buttonLabel = "⏏ 拔出手办",
                                        buttonEnabled = hasAmiibo && !hasCart,
                                        hint = if (hasAmiibo && hasCart) "请先弹出卡带/光盘" else "点击取下当前分类手办",
                                        accentColor = PlanarColors.PillActive,
                                        modifier = Modifier.weight(1f),
                                    ) { controller.tryRemoveAmiiboInImmersive() }

                                    DockSlotControlCard(
                                        slotIndex = "03",
                                        slotTitle = "卡带 / 光盘槽",
                                        itemLabel = activeGame?.title ?: "未插入",
                                        filled = hasCart,
                                        previewAssetPath = gameCoverPath,
                                        emptyEmoji = "💾",
                                        buttonLabel = "⏏ 弹卡退出",
                                        buttonEnabled = hasCart,
                                        hint = if (hasCart) "退出游戏并弹出介质" else "拖入卡带或光盘即可游玩",
                                        accentColor = PlanarColors.Danger,
                                        modifier = Modifier.weight(1f),
                                    ) { controller.dockEjectCartTick++ }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(PlanarColors.Surface)
                                        .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                ) {
                                    Text(
                                        text = "顺序安全锁：拔出顺序为 卡带/光盘 → 手办 → 主机",
                                        fontSize = 11.5.sp,
                                        color = PlanarColors.TextMuted,
                                    )
                                }
                            }
                        }
                        3 -> {
                            // Dedicated Standalone Key Mapping Tab (independent from System Settings!)
                            val scroll = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scroll),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GamepadMappingCard(controller = controller)
                            }
                        }
                        else -> {
                            // Dedicated System Settings Tab (ROM, Permissions, Demo, Audio, Launch Mode)
                            val scroll = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scroll),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LocalRomImportStatusCard(
                                    controller = controller,
                                    hasStoragePerm = hasStoragePerm,
                                    hasHandPerm = hasHandPerm,
                                    onRequestStoragePerm = { openAllFilesStoragePermissionSettings(ctx) },
                                    onRequestHandPerm = {
                                        controller.dockRequestHandPermTick++
                                        hasHandPerm = LaunchActivity.isHandTrackingGranted(ctx)
                                    },
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SystemToggleTile(
                                        icon = if (controller.demoModeEnabled) "🎭" else "📂",
                                        title = if (controller.demoModeEnabled) "演示模式" else "普通模式",
                                        active = true,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        hasStoragePerm = RomResolver.hasAllFilesPermission()
                                        controller.toggleDemoMode()
                                    }
                                    SystemToggleTile(
                                        icon = if (controller.ambientBgmEnabled) "🎵" else "🔇",
                                        title = if (controller.ambientBgmEnabled) "音乐：开" else "音乐：关",
                                        active = controller.ambientBgmEnabled,
                                        modifier = Modifier.weight(1f),
                                    ) { controller.toggleAmbientBgm() }
                                    SystemToggleTile(
                                        icon = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "🔊" else "🎧",
                                        title = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "空间声场" else "耳机直出",
                                        active = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
                                        modifier = Modifier.weight(1f),
                                    ) { controller.toggleAudioRoute() }
                                    SystemToggleTile(
                                        icon = if (controller.rememberLaunchMode) "📌" else "🚪",
                                        title = if (controller.rememberLaunchMode) "记住模式" else "门头开场",
                                        active = controller.rememberLaunchMode,
                                        modifier = Modifier.weight(1f),
                                    ) { controller.toggleRememberLaunchMode() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockLeftCapsuleRail(
    activeTab: Int,
    onSelectTab: (Int) -> Unit,
    onSwitchTo2D: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(76.dp)
            .planarGlassCard(cornerRadius = 38.dp)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val navItems = listOf(
            Triple(0, "📺", "电视"),
            Triple(1, "🎛", "基座"),
            Triple(2, "⏏", "操作"),
            Triple(3, "🎮", "按键"),
            Triple(4, "⚙", "设置"),
        )
        navItems.forEach { (idx, icon, label) ->
            val selected = activeTab == idx
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .spatialHoverEffect(SpatialHoverStyle.Highlight)
                    .background(if (selected) PlanarColors.SurfaceSelected else Color.Transparent)
                    .border(
                        width = if (selected) 1.2.dp else 0.dp,
                        color = if (selected) PlanarColors.BorderActive else Color.Transparent,
                        shape = RoundedCornerShape(22.dp),
                    )
                    .clickable { onSelectTab(idx) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = icon, fontSize = 18.sp)
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) PlanarColors.AccentGold else PlanarColors.TextSecondary,
                )
            }
        }

        Box(
            modifier = Modifier
                .width(34.dp)
                .height(1.dp)
                .background(PlanarColors.BorderSoft),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .spatialHoverEffect(SpatialHoverStyle.Highlight)
                .background(PlanarColors.PillIdle)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(22.dp))
                .clickable(onClick = onSwitchTo2D)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = "🪟", fontSize = 16.sp)
            Text(
                text = "2D展厅",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PlanarColors.TextPrimary,
            )
        }
    }
}

/**
 * Interactive 3D Hardware Preview Stage (ported from Music Player's Model3DLiveShowcase):
 * Loads the real .glb model inside SpatialView with gentle auto-turntable + hand/controller drag rotation,
 * followed by a clear "确认应用" confirmation CTA button.
 */
@Composable
private fun Hardware3DPreviewCard(
    title: String,
    subtitle: String,
    spec: HardwarePreviewSpec,
    thumbAssetPath: String,
    isApplied: Boolean,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(22.dp)

    Column(
        modifier = modifier
            .clip(shape)
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.Border, shape)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 3D Live Turntable Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.radialGradient(
                        listOf(Color(0x28FFFFFF), Color(0x14FFFFFF)),
                    ),
                )
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            // Subtle luminous white pedestal halo
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .width(170.dp)
                    .height(26.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0x38FFFFFF), Color.Transparent),
                        ),
                    ),
            )

            if (SpatialBuild.isSpatialPlatform()) {
                key(spec.glbAsset) {
                    var rootEnt by remember { mutableStateOf<Entity?>(null) }
                    var pivotEnt by remember { mutableStateOf<Entity?>(null) }
                    var dragYawDeg by remember { mutableFloatStateOf(spec.initialYawDeg) }
                    var dragPitchDeg by remember { mutableFloatStateOf(spec.initialPitchDeg) }
                    var isDragging by remember { mutableStateOf(false) }

                    LaunchedEffect(spec.glbAsset, pivotEnt, isDragging) {
                        val piv = pivotEnt ?: return@LaunchedEffect
                        var lastNanos = 0L
                        while (!isDragging) {
                            withFrameNanos { nanos ->
                                if (lastNanos != 0L) {
                                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                    dragYawDeg = (dragYawDeg + 20f * dt) % 360f
                                }
                                lastNanos = nanos
                                piv.components[TransformComponent::class.java]?.setEulerAngles(
                                    EulerAngles(dragPitchDeg, dragYawDeg, 0f),
                                )
                            }
                        }
                    }

                    DisposableEffect(Unit) {
                        onDispose {
                            runCatching { rootEnt?.destroy(true) }
                            rootEnt = null
                            pivotEnt = null
                        }
                    }

                    SpatialView(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(spec.glbAsset) {
                                detectSpatialDragGesture(
                                    targetedToEntity = TargetEntity.any(),
                                    context = context,
                                    onDragEnd = { isDragging = false },
                                    onDrag = { dragVal ->
                                        isDragging = true
                                        val delta = dragVal.dragAmount
                                        dragYawDeg = (dragYawDeg + delta.x * 0.45f) % 360f
                                        dragPitchDeg = (dragPitchDeg + delta.y * 0.35f).coerceIn(-35f, 45f)
                                        pivotEnt?.components?.get(TransformComponent::class.java)?.setEulerAngles(
                                            EulerAngles(dragPitchDeg, dragYawDeg, 0f),
                                        )
                                    },
                                )
                            },
                        initial = { content, _ ->
                            val loaded = withContext(Dispatchers.IO) {
                                runCatching {
                                    Entity.load("asset://models/${spec.glbAsset}")
                                }.onFailure { err ->
                                    Log.e(DOCK_PREVIEW_TAG, "Failed to load 3D preview ${spec.glbAsset}", err)
                                }.getOrNull()
                            } ?: return@SpatialView

                            val offsetHolder = Entity().apply {
                                setName("dock_preview_offset_${spec.glbAsset}")
                                components.set(
                                    TransformComponent(
                                        Vector3(0f, -spec.centerY, 0f),
                                        EulerAngles(0f, 0f, 0f),
                                        Vector3(1f, 1f, 1f),
                                    ),
                                )
                                addChild(loaded)
                            }
                            val pivot = Entity().apply {
                                setName("dock_preview_pivot_${spec.glbAsset}")
                                components.set(
                                    TransformComponent(
                                        Vector3.ZERO,
                                        EulerAngles(spec.initialPitchDeg, spec.initialYawDeg, 0f),
                                        Vector3(1f, 1f, 1f),
                                    ),
                                )
                                addChild(offsetHolder)
                            }
                            val root = Entity().apply {
                                setName("dock_preview_root_${spec.glbAsset}")
                                components.set(TransformComponent())
                                addChild(pivot)
                            }

                            val backCorner = runCatching {
                                content.convertPosition(
                                    Vector3.ZERO,
                                    ViewCoordinateSpace.Local,
                                    content.localSpatialCoordinateSpace,
                                )
                            }.getOrNull()
                            applyPreviewFitTransform(backCorner, root, spec)

                            // Balanced 3-point preview lighting
                            content.addEntity(
                                Entity().apply {
                                    setName("dock_preview_key_light")
                                    components.set(TransformComponent(Vector3(0.4f, 0.7f, 1.0f), EulerAngles(-24f, -18f, 0f), Vector3(1f, 1f, 1f)))
                                    components.set(DirectionalLightComponent(Color4(1.0f, 0.98f, 0.94f, 1f), 2.8f, false))
                                },
                            )
                            content.addEntity(
                                Entity().apply {
                                    setName("dock_preview_fill_light")
                                    components.set(TransformComponent(Vector3(-0.7f, 0.3f, 0.8f), EulerAngles(-12f, 34f, 0f), Vector3(1f, 1f, 1f)))
                                    components.set(DirectionalLightComponent(Color4(0.92f, 0.95f, 1.0f, 1f), 1.8f, false))
                                },
                            )
                            content.addEntity(
                                Entity().apply {
                                    setName("dock_preview_rim_light")
                                    components.set(TransformComponent(Vector3(0f, 0.5f, -0.8f), EulerAngles(-20f, 180f, 0f), Vector3(1f, 1f, 1f)))
                                    components.set(DirectionalLightComponent(Color4(1.0f, 0.94f, 0.82f, 1f), 1.5f, false))
                                },
                            )
                            content.addEntity(root)
                            rootEnt = root
                            pivotEnt = pivot
                        },
                        update = { content, _ ->
                            val r = rootEnt ?: return@SpatialView
                            val backCorner = runCatching {
                                content.convertPosition(
                                    Vector3.ZERO,
                                    ViewCoordinateSpace.Local,
                                    content.localSpatialCoordinateSpace,
                                )
                            }.getOrNull()
                            applyPreviewFitTransform(backCorner, r, spec)
                        },
                    )
                }
            } else {
                val bmp = rememberUiThumbBitmap(thumbAssetPath)
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                    )
                }
            }

            Text(
                text = "可拖拽旋转预览",
                fontSize = 10.sp,
                color = PlanarColors.TextMuted,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Title + Subtitle
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = PlanarColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = PlanarColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Confirm / Applied Action Button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .spatialHoverEffect(SpatialHoverStyle.Highlight)
                .background(if (isApplied) PlanarColors.SurfaceSelected else PlanarColors.PillActive)
                .border(
                    width = 1.2.dp,
                    color = PlanarColors.BorderActive,
                    shape = RoundedCornerShape(14.dp),
                )
                .clickable(enabled = !isApplied, onClick = onConfirm)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isApplied) "✓ 当前使用中" else confirmLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isApplied) PlanarColors.AccentGold else PlanarColors.PillActiveContent,
            )
        }
    }
}

private fun applyPreviewFitTransform(
    backCorner: Vector3?,
    root: Entity,
    spec: HardwarePreviewSpec,
) {
    if (backCorner == null) return
    val halfW = abs(backCorner.x)
    val halfH = abs(backCorner.y)
    if (halfW <= 0.01f || halfH <= 0.01f) return
    val targetDiameter = minOf(halfW * 2f, halfH * 2f) * spec.fillRatio
    val scale = (targetDiameter / spec.maxSpanMeters.coerceAtLeast(0.05f)).coerceIn(0.05f, 3.0f)
    val forwardZ = backCorner.z + (spec.maxSpanMeters * scale * 0.55f) + 0.018f
    root.components[TransformComponent::class.java]?.apply {
        setPosition(Vector3(0f, 0f, forwardZ))
        setScaleVector(Vector3(scale, scale, scale))
    }
}

@Composable
private fun SelectorThumbCard(
    title: String,
    subtitle: String,
    thumbAssetPath: String,
    isPreviewing: Boolean,
    isApplied: Boolean,
    cardHeight: Dp,
    imagePadding: Dp = 3.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bmp = rememberUiThumbBitmap(thumbAssetPath)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .height(cardHeight)
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(
                if (isPreviewing) {
                    Brush.verticalGradient(listOf(PlanarColors.SurfaceSelected, PlanarColors.Surface))
                } else {
                    Brush.verticalGradient(listOf(PlanarColors.Surface, PlanarColors.SurfaceSoft))
                },
            )
            .border(
                width = if (isPreviewing) 1.8.dp else 1.dp,
                color = if (isPreviewing) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(PlanarColors.SurfaceSoft),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(imagePadding),
                )
            }
            if (isApplied) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(PlanarColors.PillActive)
                        .padding(horizontal = 6.dp, vertical = 1.5.dp),
                ) {
                    Text(
                        text = "使用中",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = PlanarColors.PillActiveContent,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = if (isPreviewing) FontWeight.Bold else FontWeight.SemiBold,
                color = PlanarColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 9.sp,
                    color = if (isPreviewing) PlanarColors.AccentGold else PlanarColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun resolveGameCoverAssetPath(context: android.content.Context, game: RetroGame): String? {
    val candidates = listOf(
        "game_covers/${game.id}_front.webp",
        "game_covers/${game.id}_front.jpg",
        "game_covers/${game.id}_front.png",
        "game_covers/${game.id}_label.webp",
        "game_covers/${game.id}_label.jpg",
        "game_covers/${game.id}_label.png",
    )
    return candidates.firstOrNull { path ->
        runCatching { context.assets.open(path).close(); true }.getOrDefault(false)
    }
}

@Composable
private fun DockSlotControlCard(
    slotIndex: String,
    slotTitle: String,
    itemLabel: String,
    filled: Boolean,
    previewAssetPath: String?,
    emptyEmoji: String,
    buttonLabel: String,
    buttonEnabled: Boolean,
    hint: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val previewBmp = previewAssetPath?.let { rememberUiThumbBitmap(it) }
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(PlanarColors.Surface)
            .border(
                width = if (filled) 1.3.dp else 1.dp,
                color = if (filled) PlanarColors.Border else PlanarColors.BorderSoft,
                shape = shape,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(slotTitle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PlanarColors.TextSecondary)
            Text(slotIndex, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PlanarColors.TextMuted)
        }

        // Visual artwork preview box (Console / Amiibo / Game Cover)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(PlanarColors.SurfaceSoft)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (filled && previewBmp != null) {
                Image(
                    bitmap = previewBmp,
                    contentDescription = itemLabel,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                )
            } else {
                Text(
                    text = emptyEmoji,
                    fontSize = 36.sp,
                    color = PlanarColors.TextMuted,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = itemLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (filled) PlanarColors.TextPrimary else PlanarColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hint,
                fontSize = 10.5.sp,
                color = PlanarColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .spatialHoverEffect(SpatialHoverStyle.Highlight)
                .background(if (buttonEnabled) accentColor else PlanarColors.SurfaceSoft)
                .border(
                    1.dp,
                    if (buttonEnabled) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                    RoundedCornerShape(12.dp),
                )
                .clickable(enabled = buttonEnabled, onClick = onClick)
                .padding(vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = buttonLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    !buttonEnabled -> PlanarColors.TextMuted
                    accentColor == PlanarColors.PillActive -> PlanarColors.PillActiveContent
                    else -> PlanarColors.TextPrimary
                },
            )
        }
    }
}

@Composable
private fun SystemToggleTile(
    icon: String,
    title: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (active) PlanarColors.SurfaceSelected else PlanarColors.Surface)
            .border(
                width = 1.dp,
                color = if (active) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(icon, fontSize = 18.sp)
        Text(
            text = title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) PlanarColors.AccentGold else PlanarColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
