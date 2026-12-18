package com.yuha.picoretromuseum.spatial3d

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.view.Choreographer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.controller.ControllerActionData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.geometry.DpOffset3D
import com.pico.spatial.ui.foundation.geometry.NormalizedPoint3D
import com.pico.spatial.ui.foundation.geometry.Rotation3D
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.foundation.window.Augment
import com.pico.spatial.ui.foundation.window.AugmentContentAlignment
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.WindowContainerScope
import com.pico.spatial.ui.platform.containers.openStage
import com.yuha.picoretromuseum.audio.SfxKind
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.state.DOCK_CONTROL_WINDOW_ID
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_MAIN_WINDOW_ID
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_STAGE_ID
import com.yuha.picoretromuseum.state.TV_LEFT_WING_WINDOW_ID
import com.yuha.picoretromuseum.state.TV_RIGHT_WING_WINDOW_ID
import com.yuha.picoretromuseum.ui.ingame.InGameLeftControlWing
import com.yuha.picoretromuseum.ui.ingame.InGameRightUtilityWing
import com.yuha.picoretromuseum.ui.planar.PlanarLayoutSpec
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val VOLUMETRIC_TV_WINDOW_ID = "Space1UPVolumetricTv"

/** All 3D TV / Handheld / Switch / Arcade skins that each get a dedicated size-matched Form.Volumetric container. */
val VOLUMETRIC_TV_SKINS: List<TvSkinStyle> = TvSkinStyle.entries.filter { it != TvSkinStyle.BORDERLESS_2D }

/** Stable PICO WindowContainer ID for a specific 3D TV skin's dedicated Form.Volumetric container. */
fun volumetricTvWindowId(skin: TvSkinStyle): String = "${VOLUMETRIC_TV_WINDOW_ID}_${skin.name}"

/**
 * Pure-Kotlin helper computing the uniform 3D fit scale so any TV, Giant Handheld (GBC/GBA),
 * 4:3 Switch, Tabletop Arcade, or Projector Screen fills a Volumetric container tightly and
 * scales proportionally (等比放大) as the user resizes the PICO Volumetric window.
 */
object VolumetricTvFitMath {
    fun computeUniformFitScale(
        skin: TvSkinStyle,
        containerWidthM: Float,
        containerHeightM: Float,
        containerDepthM: Float,
        fillRatio: Float = 0.94f,
    ): Float {
        val wRatio = containerWidthM / skin.widthMeters.coerceAtLeast(0.10f)
        val hRatio = containerHeightM / skin.heightMeters.coerceAtLeast(0.10f)
        val dRatio = containerDepthM / skin.depthMeters.coerceAtLeast(0.06f)
        return (min(wRatio, min(hRatio, dRatio)) * fillRatio).coerceIn(0.28f, 2.80f)
    }
}

/**
 * 2D-Mode Volumetric 3D TV Window (`Form.Volumetric`, `ContainerResizeRestriction.UniformResizable`).
 * Renders the real 3D TV / Giant GBC / Giant GBA / 4:3 Switch / Tabletop Arcade / Projector Screen
 * `.glb` with live emulator gameplay screen inside a PICO Volumetric container whose bounds match
 * the active display device and support smooth proportional scaling (等比放大/缩小).
 */
@Composable
fun WindowContainerScope.VolumetricTvWindow(
    controller: MuseumController,
    fixedSkin: TvSkinStyle? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lengthConverter = LocalPhysicalLengthConverter.current
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val skin = fixedSkin ?: controller.tvSkin
    val windowCloseState = remember {
        object {
            var isSwitchingTvSkin = false
            var isSwitchingTo3D = false
        }
    }

    // Close this Volumetric TV and restore the unique 2D Planar Hall (or switch to another TV skin) automatically
    LaunchedEffect(controller.windowNavLevel, controller.tvSkin, controller.isImmersiveStageOpen) {
        if (controller.isImmersiveStageOpen) {
            windowCloseState.isSwitchingTo3D = true
            controller.tvWingsVisible = false
            controller.activeVolumetricTvWindowId = null
            runCatching { navigator.closeWindowContainer() }
        } else if (controller.windowNavLevel != WindowNavLevel.PLAYING_2D || controller.tvSkin == TvSkinStyle.BORDERLESS_2D) {
            controller.tvWingsVisible = false
            controller.activeVolumetricTvWindowId = null
            when {
                controller.isMain2DWindowMounted && !controller.isMain2DWindowMinimized -> {
                    // Main 2D window is already mounted & visible — never spawn a duplicate!
                }
                controller.isMain2DWindowMinimized -> {
                    val restored = runCatching {
                        navigator.restoreWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null)
                    }.getOrDefault(false)
                    if (restored) {
                        controller.isMain2DWindowMinimized = false
                    } else if (!controller.isMain2DWindowMounted) {
                        runCatching { navigator.openWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null, null) }
                    }
                }
                else -> {
                    runCatching { navigator.openWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null, null) }
                }
            }
            runCatching { navigator.closeWindowContainer() }
        } else if (fixedSkin != null && controller.tvSkin != fixedSkin) {
            windowCloseState.isSwitchingTvSkin = true
            val nextId = volumetricTvWindowId(controller.tvSkin)
            controller.activeVolumetricTvWindowId = nextId
            runCatching { navigator.openWindowContainer(nextId, null, null) }
            runCatching { navigator.closeWindowContainer() }
        }
    }

    // Dynamic uniform window constraints matched to active TV / Handheld / Arcade / Projector proportions
    val (baseW, baseH, baseD) = skin.volumetricContainerSizeMeters(1.0f)
    val minW = (baseW * 0.55f).coerceAtLeast(0.28f)
    val minH = (baseH * 0.55f).coerceAtLeast(0.26f)
    val maxW = (baseW * 2.20f).coerceAtMost(2.60f)
    val maxH = (baseH * 2.20f).coerceAtMost(2.20f)
    val minWdp = runCatching { lengthConverter.lengthToDp(minW, LengthUnit.Meters) }.getOrDefault(320.dp)
    val minHdp = runCatching { lengthConverter.lengthToDp(minH, LengthUnit.Meters) }.getOrDefault(260.dp)
    val maxWdp = runCatching { lengthConverter.lengthToDp(maxW, LengthUnit.Meters) }.getOrDefault(2200.dp)
    val maxHdp = runCatching { lengthConverter.lengthToDp(maxH, LengthUnit.Meters) }.getOrDefault(1800.dp)

    var rigState by remember { mutableStateOf<ImmersiveSceneRig?>(null) }
    var liveContainerWidthM by remember { mutableFloatStateOf(baseW) }
    var liveContainerHeightM by remember { mutableFloatStateOf(baseH) }

    val stateHolder = remember {
        object {
            var isDisposed = false
            var rig: ImmersiveSceneRig? = null
            var lastBuiltSkin: TvSkinStyle? = null
            var lastBitmapRef: Bitmap? = null
            var showingNoSignal = true
            val texQueue = ArrayDeque<TextureResource>()
            var frameCb: Choreographer.FrameCallback? = null
        }
    }

    // Async load detailed 3D TV / Handheld / Switch / Arcade / Projector .glb on skin change
    LaunchedEffect(skin, rigState) {
        val rig = rigState ?: stateHolder.rig ?: return@LaunchedEffect
        val activeSkin = skin
        val glbName = activeSkin.glbAssetName ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/$glbName") }.onFailure { err ->
                Log.e("Space1UPVolTv", "Failed loading volumetric TV $glbName", err)
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (stateHolder.isDisposed || (fixedSkin == null && controller.tvSkin != activeSkin)) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyTvChassisGlb(activeSkin, loaded)
    }

    // Bind PICO Spatial Audio directly to this 2D Volumetric TV's tvRoot entity so game audio
    // follows the Volumetric TV wherever the user moves/places it in the room.
    LaunchedEffect(rigState, controller.audioRoute, controller.emulator.activeGame?.id) {
        val rig = rigState ?: stateHolder.rig ?: return@LaunchedEffect
        controller.emulator.attachSpatialEntity(
            entity = rig.tvRoot,
            enabled = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
        )
    }

    // Register PICO 6DoF controllers directly inside VolumetricTvWindow so 2D gameplay works seamlessly with PICO controllers!
    DisposableEffect(Unit) {
        val ctrlTracking = if (SpatialBuild.isSpatialPlatform()) {
            runCatching { ControllerTrackingProvider() }.getOrNull()
        } else {
            null
        }
        val actionListener = ControllerTrackingProvider.ControllerActionListener { actionData: ControllerActionData ->
            val emu = controller.emulator
            if (controller.windowNavLevel == WindowNavLevel.PLAYING_2D &&
                !controller.isImmersiveStageOpen &&
                emu.isRunningRealCore &&
                !emu.isPaused
            ) {
                emu.inputMapper.onPicoControllerAction(actionData)
            }
        }
        val ctrlStarted = if (ctrlTracking != null) {
            runCatching {
                val started = if (ctrlTracking.supportState == DataProvider.SupportState.SUPPORTED) {
                    ctrlTracking.start()
                    true
                } else {
                    false
                }
                ctrlTracking.addControllerActionListener(actionListener)
                started
            }.getOrDefault(false)
        } else {
            false
        }
        onDispose {
            stateHolder.isDisposed = true
            if (ctrlTracking != null) {
                runCatching { ctrlTracking.removeControllerActionListener(actionListener) }
                if (ctrlStarted) runCatching { ctrlTracking.stop() }
            }
            stateHolder.frameCb?.let { cb ->
                runCatching { Choreographer.getInstance().removeFrameCallback(cb) }
            }
            stateHolder.rig?.release()
            stateHolder.texQueue.forEach { runCatching { it.close() } }
            stateHolder.texQueue.clear()
            runCatching { navigator.closeWindowContainer(TV_LEFT_WING_WINDOW_ID, null) }
            runCatching { navigator.closeWindowContainer(TV_RIGHT_WING_WINDOW_ID, null) }

            // If user closed the Volumetric TV window directly via OS grab bar while playing in 2D,
            // treat it as exiting the game and restore the unique 2D Main Hall at the matching prior level!
            if (!windowCloseState.isSwitchingTvSkin &&
                !windowCloseState.isSwitchingTo3D &&
                !controller.isImmersiveStageOpen &&
                controller.windowNavLevel == WindowNavLevel.PLAYING_2D
            ) {
                controller.tvWingsVisible = false
                controller.activeVolumetricTvWindowId = null
                controller.exit2DWindowGameplay()
                when {
                    controller.isMain2DWindowMounted && !controller.isMain2DWindowMinimized -> {
                        // Already visible — do NOT spawn a 2nd 2D window!
                    }
                    controller.isMain2DWindowMinimized -> {
                        val restored = runCatching {
                            navigator.restoreWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null)
                        }.getOrDefault(false)
                        if (restored) {
                            controller.isMain2DWindowMinimized = false
                        } else if (!controller.isMain2DWindowMounted) {
                            runCatching { navigator.openWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null, null) }
                        }
                    }
                    else -> {
                        val openedByNav = runCatching {
                            navigator.openWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null, null)
                            true
                        }.getOrDefault(false)
                        if (!openedByNav) {
                            runCatching {
                                val appCtx = context.applicationContext
                                val intent = Intent(appCtx, com.yuha.picoretromuseum.platform.LaunchActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                appCtx.startActivity(intent)
                            }
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowConstraints(
                minWidth = minWdp,
                minHeight = minHdp,
                maxWidth = maxWdp,
                maxHeight = maxHdp,
            ),
    ) {
        val curW = runCatching {
            lengthConverter.dpToLength(maxWidth, LengthUnit.Meters)
        }.getOrDefault(baseW)
        val curH = runCatching {
            lengthConverter.dpToLength(maxHeight, LengthUnit.Meters)
        }.getOrDefault(baseH)
        if (curW > 0.10f && curH > 0.10f) {
            liveContainerWidthM = curW
            liveContainerHeightM = curH
        }

        if (SpatialBuild.isSpatialPlatform()) {
            SpatialView(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                controller.tvWingsVisible = !controller.tvWingsVisible
                                controller.audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
                            },
                        )
                    },
                initial = { content, _ ->
                    // Studio directional light for crisp volumetric TV materials
                    Entity().apply {
                        components.set(TransformComponent())
                        components.set(DirectionalLightComponent(Color4(1f, 0.98f, 0.94f, 1f), 2.6f, false))
                        components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-34f, 28f, 0f))
                    }.also(content::addEntity)
                    Entity().apply {
                        setName("vol_tv_fill_light")
                        components.set(TransformComponent())
                        components.set(DirectionalLightComponent(Color4(0.92f, 0.95f, 1.0f, 1f), 1.7f, false))
                        components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-26f, -40f, 0f))
                    }.also(content::addEntity)
                    Entity().apply {
                        setName("vol_tv_rim_light")
                        components.set(TransformComponent())
                        components.set(DirectionalLightComponent(Color4(0.95f, 0.93f, 0.90f, 1f), 1.35f, false))
                        components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-24f, 160f, 0f))
                    }.also(content::addEntity)

                    val rig = ImmersiveSceneRig(assetManager = context.assets) { ent -> content.addEntity(ent) }
                    rig.buildBaseRig(skin, controller.dockSkin)
                    // Only display the 3D TV inside this Volumetric TV container
                    rig.dockRoot.enabled = false
                    rig.marioBlockRoot.enabled = false
                    stateHolder.rig = rig
                    rigState = rig

                    val cb = object : Choreographer.FrameCallback {
                        override fun doFrame(frameTimeNanos: Long) {
                            if (stateHolder.isDisposed) return
                            Choreographer.getInstance().postFrameCallback(this)

                            val activeSkin = fixedSkin ?: controller.tvSkin
                            if (stateHolder.lastBuiltSkin != activeSkin) {
                                stateHolder.lastBuiltSkin = activeSkin
                                stateHolder.lastBitmapRef = null
                                stateHolder.showingNoSignal = true
                            }

                            val isPlaying = controller.windowNavLevel == WindowNavLevel.PLAYING_2D
                            if (isPlaying && !controller.isImmersiveStageOpen) {
                                controller.stepGameplayFrame()
                            }
                            val bmp = if (isPlaying) controller.liveFrameBitmap else null
                            val frameAspect = bmp?.let { it.width.toFloat() / it.height.coerceAtLeast(1).toFloat() } ?: (4f / 3f)

                            // Proportional uniform scale matched to current Volumetric container bounds
                            val proportionalDepthM = baseD * (liveContainerWidthM / baseW.coerceAtLeast(0.10f))
                            val fitScale = VolumetricTvFitMath.computeUniformFitScale(
                                skin = activeSkin,
                                containerWidthM = liveContainerWidthM,
                                containerHeightM = liveContainerHeightM,
                                containerDepthM = proportionalDepthM,
                                fillRatio = 0.94f,
                            )

                            rig.tvRoot.enabled = activeSkin != TvSkinStyle.BORDERLESS_2D
                            rig.syncTvAppearance(
                                skin = activeSkin,
                                pos = Vec3(0f, 0f, 0f),
                                yawDeg = 0f,
                                scale = fitScale,
                                aspectMode = controller.aspectMode,
                                frameAspect = frameAspect,
                                isPlayingVideo = bmp != null,
                                rotQuat = null,
                                eulerAngles = EulerAngles(0f, 0f, 0f),
                                activePlatform = controller.emulator.activeGame?.platform
                                    ?: controller.currentSelectedGame()?.platform
                                    ?: controller.selectedPlatform,
                            )

                            if (bmp != null) {
                                if (bmp !== stateHolder.lastBitmapRef) {
                                    stateHolder.lastBitmapRef = bmp
                                    stateHolder.showingNoSignal = false
                                    runCatching {
                                        val tex = TextureResource.create(bmp)
                                        rig.tvScreenMat.setBaseColorTexture(tex)
                                        stateHolder.texQueue.addLast(tex)
                                        while (stateHolder.texQueue.size > 3) {
                                            runCatching { stateHolder.texQueue.removeFirst().close() }
                                        }
                                    }
                                }
                            } else if (!stateHolder.showingNoSignal) {
                                stateHolder.showingNoSignal = true
                                stateHolder.lastBitmapRef = null
                                rig.showNoSignalScreen()
                            }
                        }
                    }
                    stateHolder.frameCb = cb
                    Choreographer.getInstance().postFrameCallback(cb)
                },
            )
        }

        // Open / close 2 independent Form.Planar windows (Space1UPTvLeftWing & Space1UPTvRightWing) when tapping the 2D Volumetric TV!
        LaunchedEffect(controller.tvWingsVisible) {
            if (controller.tvWingsVisible) {
                runCatching { navigator.openWindowContainer(TV_LEFT_WING_WINDOW_ID, null, null) }
                runCatching { navigator.openWindowContainer(TV_RIGHT_WING_WINDOW_ID, null, null) }
            } else {
                runCatching { navigator.closeWindowContainer(TV_LEFT_WING_WINDOW_ID, null) }
                runCatching { navigator.closeWindowContainer(TV_RIGHT_WING_WINDOW_ID, null) }
            }
        }
    }
}
