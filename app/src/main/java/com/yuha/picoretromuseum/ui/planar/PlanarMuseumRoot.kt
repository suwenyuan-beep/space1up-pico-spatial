package com.yuha.picoretromuseum.ui.planar

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.geometry.DpOffset3D
import com.pico.spatial.ui.foundation.geometry.NormalizedPoint3D
import com.pico.spatial.ui.foundation.geometry.Rotation3D
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.foundation.window.Augment
import com.pico.spatial.ui.foundation.window.AugmentContentAlignment
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.openStage
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.spatial3d.SplashGatePhase
import com.yuha.picoretromuseum.spatial3d.VOLUMETRIC_TV_SKINS
import com.yuha.picoretromuseum.spatial3d.volumetricTvWindowId
import com.yuha.picoretromuseum.state.DOCK_CONTROL_WINDOW_ID
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_MAIN_WINDOW_ID
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_STAGE_ID
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Root entry point for Space 1UP's detached 4-panel PICO Planar 2D Spatial Window Mode.
 * - Center Stage occupies the 880x560 dp Form.Planar DefaultWindowContainer.
 * - Left Rail (88x560), Top Bar (880x76/116), and Right Info (340x560) float outside as detached Augments.
 * - Switching to 3D Stage or 2D Volumetric TV CLOSES (not minimizes) this Planar container so no ghost grab bar remains.
 */
@Composable
fun PlanarMuseumRoot(controller: MuseumController) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()

    var animPhase by remember { mutableFloatStateOf(0f) }
    var homePlatform by remember {
        mutableStateOf(
            if (controller.selectedPlatform == PlatformType.ALL) PlatformType.FC else controller.selectedPlatform,
        )
    }
    LaunchedEffect(controller.selectedPlatform) {
        if (controller.selectedPlatform != PlatformType.ALL) {
            homePlatform = controller.selectedPlatform
        }
    }
    var activeVolumetricTvId by remember { mutableStateOf<String?>(null) }
    var isHandingOffTo3D by remember { mutableStateOf(false) }

    // When returning from 3D Stage -> 2D (restored from minimized container), re-enable 2D UI immediately
    LaunchedEffect(controller.isImmersiveStageOpen) {
        if (!controller.isImmersiveStageOpen) {
            isHandingOffTo3D = false
            controller.isProgrammatic2DClose = false
        }
    }

    val closeAllVolumetricTvs: suspend () -> Unit = {
        val knownIds = buildSet {
            activeVolumetricTvId?.let(::add)
            controller.activeVolumetricTvWindowId?.let(::add)
        }
        knownIds.forEach { id ->
            runCatching { navigator.closeWindowContainer(id, null) }
        }
        activeVolumetricTvId = null
        controller.activeVolumetricTvWindowId = null
    }

    val openImmersiveStage: () -> Unit = {
        scope.launch {
            if (isHandingOffTo3D) return@launch
            closeAllVolumetricTvs()
            runCatching { navigator.closeWindowContainer(DOCK_CONTROL_WINDOW_ID, null) }
            controller.dockControlWindowOpen = false
            controller.tvWingsVisible = false
            controller.inGameMenuOpen = false
            // 1. Unmount 2D SpatialView GLBs & textures FIRST to free RAM before Stage allocation
            isHandingOffTo3D = true
            controller.isConsoleShowcaseOpen = false
            controller.isProgrammatic2DClose = true
            delay(150L)
            // 2. Open 3D Stage and strictly verify OpenStageResult.Allowed
            val openResult = runCatching {
                navigator.openStage(
                    RETRO_MUSEUM_STAGE_ID,
                    style = StageStyle.Mixed,
                    upperLimbRenderMode = UpperLimbRenderMode.Visible,
                )
            }.onFailure { err ->
                Log.e("Space1UPHandoff", "openStage threw exception", err)
            }.getOrNull()
            Log.i("Space1UPHandoff", "openStage($RETRO_MUSEUM_STAGE_ID) result=$openResult")
            if (openResult is OpenStageResult.Allowed) {
                controller.isImmersiveStageOpen = true
                delay(350L)
                // Minimize (do NOT close!) the main Planar Activity container so LaunchActivity stays alive
                // and Android ActivityManager does not drop the process to importance=400 (CACHED -> LMKD SIGKILL).
                val minimized = runCatching {
                    navigator.minimizeWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null)
                }.getOrDefault(false)
                controller.isMain2DWindowMinimized = minimized
                Log.i("Space1UPHandoff", "minimizeWindowContainer($RETRO_MUSEUM_MAIN_WINDOW_ID) -> $minimized")
            } else {
                isHandingOffTo3D = false
                controller.isProgrammatic2DClose = false
            }
        }
    }

    // Cold-launch routing: ALWAYS enter 3D Museum Gate first; 2D mode is entered from the 3D Dock.
    LaunchedEffect(Unit) {
        if (!controller.hasShownSplash) {
            if (SpatialBuild.isSpatialPlatform()) {
                controller.splashGatePhase = SplashGatePhase.ENTERING
                openImmersiveStage()
            } else {
                controller.hasShownSplash = true
                controller.splashGatePhase = SplashGatePhase.COMPLETED
                controller.startBgmAfterSplash()
            }
        }
        if (controller.hasShownSplash) {
            controller.startBgmAfterSplash()
        }
        while (isActive) {
            animPhase = (animPhase + 0.016f) % 100f
            if (controller.windowNavLevel == WindowNavLevel.PLAYING_2D && !controller.isImmersiveStageOpen) {
                controller.stepGameplayFrame()
            } else if (!controller.isImmersiveStageOpen && controller.previewVideoActive) {
                controller.previewTick++
            }
            delay(16L)
        }
    }

    // Open the TV-specific size-matched 3D Volumetric container when playing in 2D mode, and minimize this 2D Hall container
    LaunchedEffect(controller.windowNavLevel, controller.isImmersiveStageOpen, controller.tvSkin) {
        if (!SpatialBuild.isSpatialPlatform()) return@LaunchedEffect
        val shouldShowVolumetricTv = controller.windowNavLevel == WindowNavLevel.PLAYING_2D &&
            !controller.isImmersiveStageOpen
        if (shouldShowVolumetricTv) {
            val targetId = volumetricTvWindowId(controller.tvSkin)
            // Global single-instance guard: never spawn a duplicate Volumetric TV if already opened
            if (controller.activeVolumetricTvWindowId == targetId) return@LaunchedEffect
            val prevId = controller.activeVolumetricTvWindowId ?: activeVolumetricTvId
            if (prevId != null && prevId != targetId) {
                runCatching { navigator.closeWindowContainer(prevId, null) }
            }
            activeVolumetricTvId = targetId
            controller.activeVolumetricTvWindowId = targetId
            controller.tvWingsVisible = false
            controller.isProgrammatic2DClose = true
            runCatching { navigator.openWindowContainer(targetId, null, null) }
            delay(200L)
            // Try minimizing first; if PICO OS declines minimize while TV is focused, close cleanly so ZERO ghost 2D window remains
            val minimized = runCatching {
                navigator.minimizeWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null)
            }.getOrDefault(false)
            controller.isMain2DWindowMinimized = minimized
            if (!minimized) {
                runCatching { navigator.closeWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null) }
            }
        } else {
            closeAllVolumetricTvs()
        }
    }

    // Trigger 1.2s auto-preview countdown on Level 3 / Favorites / History selection changes
    val rootContext = LocalContext.current
    LaunchedEffect(controller.selectedGameId, controller.windowNavLevel, controller.autoPlayVideoEnabled) {
        val inGameDetail = controller.windowNavLevel in listOf(
            WindowNavLevel.GAME_DETAIL,
            WindowNavLevel.FAVORITES_LIST,
            WindowNavLevel.HISTORY_LIST,
        )
        val selGame = controller.currentSelectedGame()
        val hasLocalMp4 = selGame != null && runCatching {
            rootContext.assets.openFd("game_videos/${selGame.id}.mp4").close()
            true
        }.getOrDefault(false)
        if (inGameDetail && controller.autoPlayVideoEnabled && hasLocalMp4) {
            controller.previewVideoActive = false
            delay(1200L)
            controller.previewVideoActive = true
        } else {
            controller.previewVideoActive = false
        }
    }

    DisposableEffect(Unit) {
        controller.isMain2DWindowMounted = true
        controller.isMain2DWindowMinimized = false
        controller.isProgrammatic2DClose = false
        onDispose {
            controller.isMain2DWindowMounted = false
            controller.isMain2DWindowMinimized = false
            controller.isConsoleShowcaseOpen = false
            // If the user manually closed the 2D Main Hall Planar window (not switching to 3D or Volumetric TV),
            // cleanly exit the entire application.
            val userClosedMain2D = !controller.isProgrammatic2DClose &&
                !controller.isImmersiveStageOpen &&
                controller.windowNavLevel != WindowNavLevel.PLAYING_2D &&
                controller.hasShownSplash
            if (userClosedMain2D) {
                runCatching { controller.emulator.unloadCartridge() }
                runCatching { controller.audio.close() }
                com.yuha.picoretromuseum.platform.LaunchActivity.findActivity(rootContext)?.finishAffinity()
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isHandingOffTo3D || (controller.isImmersiveStageOpen && !controller.isConsoleShowcaseOpen)) {
            return@Box
        }
        if (!controller.hasShownSplash) {
            if (!SpatialBuild.isSpatialPlatform()) {
                Space1UpSplashScreen(
                    onStart = { controller.playSplashBootChime() },
                    onFinished = {
                        controller.hasShownSplash = true
                        controller.splashGatePhase = SplashGatePhase.COMPLETED
                        controller.startBgmAfterSplash()
                    },
                )
            }
            return@Box
        }
        if (controller.windowNavLevel == WindowNavLevel.PLAYING_2D) {
            Box(modifier = Modifier.fillMaxSize())
        } else {
            CenterStagePanel(
                controller = controller,
                homePlatform = homePlatform,
                animPhase = animPhase,
                onSelectHomePlatform = { homePlatform = it },
            )

            // Left Detached Navigation Rail (88x560 dp: 主机 / 收藏 / 历史 | 宇宙卡带 3D / 设置)
            Augment(
                anchor = NormalizedPoint3D.Left,
                alignment = AugmentContentAlignment.CenterRight,
                offset = DpOffset3D(x = -PlanarLayoutSpec.SIDE_GAP, y = 0.dp, z = 0.dp),
                cornerRadius = 44.dp,
                enableMaterialBackground = false,
            ) {
                LeftIconRailPanel(
                    controller = controller,
                    onEnterImmersive = openImmersiveStage,
                )
            }

            // Top Detached Toolbar (880x76 dp, expands cleanly to 116dp when A-Z is opened)
            Augment(
                anchor = NormalizedPoint3D.Top,
                alignment = AugmentContentAlignment.BottomCenter,
                offset = DpOffset3D(x = 0.dp, y = -PlanarLayoutSpec.TOP_GAP, z = 0.dp),
                cornerRadius = 24.dp,
                enableMaterialBackground = false,
            ) {
                TopBarPanel(
                    controller = controller,
                    homePlatform = homePlatform,
                    onSelectHomePlatform = { homePlatform = it },
                )
            }

            // Right Detached Info Card (340x560 dp, angled inward -22°) — hidden on Genre Amiibos
            val showRightInfoPanel = !(
                controller.windowNavLevel == WindowNavLevel.CATEGORY_AMIIBO &&
                    controller.activeTab == com.yuha.picoretromuseum.model.LeftNavTab.GENRE
                )
            val rightWingRot = remember { Rotation3D(-22f, RotationAxis3D.Y, NormalizedPoint3D.Left) }
            if (showRightInfoPanel) {
                Augment(
                    anchor = NormalizedPoint3D.Right,
                    alignment = AugmentContentAlignment.CenterLeft,
                    offset = DpOffset3D(x = PlanarLayoutSpec.SIDE_GAP, y = 0.dp, z = 0.dp),
                    rotation3D = rightWingRot,
                    cornerRadius = 28.dp,
                    enableMaterialBackground = false,
                ) {
                    RightInfoPanel(
                        controller = controller,
                        homePlatform = homePlatform,
                        animPhase = animPhase,
                        onReturnTo3D = openImmersiveStage,
                    )
                }
            }
        }
    }
}
