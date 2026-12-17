package com.yuha.picoretromuseum.spatial3d

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.content.SpatialView
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.ScreenCurvatureKind
import com.yuha.picoretromuseum.ui.ConsoleShowcaseArtwork
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private const val HOME_SHOWCASE_TAG = "HomeConsole3DShowcase"

data class HomeConsoleDisplaySpec(
    val halfExtentMeters: Float,
    val centerHeightMeters: Float,
    val stageHalfExtentMeters: Float,
    val stageHalfHeightMeters: Float,
    val stageCenterHeightMeters: Float,
    val stageRearDepthMeters: Float,
    val consoleMountPitchDeg: Float,
    val consoleMountOffsetY: Float,
    val consoleMountOffsetZ: Float,
    val basePitchDeg: Float,
    val baseYawDeg: Float,
)

data class HomeStagePlacement(
    val fitScale: Float,
    val zMeters: Float,
    val rearClearanceMeters: Float,
)

private const val PANEL_FRONT_CLEARANCE_METERS = 0.020f

fun homeConsoleDisplaySpec(platform: PlatformType): HomeConsoleDisplaySpec = when (platform) {
    PlatformType.FC -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0800f,
        centerHeightMeters = 0.0250f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 90f,
        consoleMountOffsetY = 0.0f,
        consoleMountOffsetZ = 0.0f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.SFC -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0800f,
        centerHeightMeters = 0.0246f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 90f,
        consoleMountOffsetY = 0.0f,
        consoleMountOffsetZ = 0.0f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.GB -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0575f,
        centerHeightMeters = 0.0575f,
        stageHalfExtentMeters = 0.132f,
        stageHalfHeightMeters = 0.132f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 0f,
        consoleMountOffsetY = -0.0575f,
        consoleMountOffsetZ = 0.0122f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.GBC -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0575f,
        centerHeightMeters = 0.0575f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 0f,
        consoleMountOffsetY = -0.0575f,
        consoleMountOffsetZ = 0.0122f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.GBA -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0650f,
        centerHeightMeters = 0.0369f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 0f,
        consoleMountOffsetY = -0.0369f,
        consoleMountOffsetZ = 0.0133f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.MD -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0800f,
        centerHeightMeters = 0.0218f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 90f,
        consoleMountOffsetY = 0.0f,
        consoleMountOffsetZ = 0.0f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.N64 -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0725f,
        centerHeightMeters = 0.0195f,
        stageHalfExtentMeters = 0.145f,
        stageHalfHeightMeters = 0.120f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 90f,
        consoleMountOffsetY = 0.0f,
        consoleMountOffsetZ = 0.0f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.PS1 -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0800f,
        centerHeightMeters = 0.0232f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 90f,
        consoleMountOffsetY = 0.0f,
        consoleMountOffsetZ = 0.0f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    PlatformType.ARCADE -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0814f,
        centerHeightMeters = 0.0804f,
        stageHalfExtentMeters = 0.215f,
        stageHalfHeightMeters = 0.122f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 0f,
        consoleMountOffsetY = -0.0804f,
        consoleMountOffsetZ = 0.0687f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
    else -> HomeConsoleDisplaySpec(
        halfExtentMeters = 0.0650f,
        centerHeightMeters = 0.0369f,
        stageHalfExtentMeters = 0.145f,
        stageHalfHeightMeters = 0.120f,
        stageCenterHeightMeters = 0.0f,
        stageRearDepthMeters = 0.036f,
        consoleMountPitchDeg = 0f,
        consoleMountOffsetY = -0.0369f,
        consoleMountOffsetZ = 0.0133f,
        basePitchDeg = 0f,
        baseYawDeg = 0f,
    )
}

fun computeHomeStagePlacement(
    platform: PlatformType,
    halfW: Float,
    halfH: Float,
    backZ: Float,
    hasStage: Boolean,
): HomeStagePlacement {
    val spec = homeConsoleDisplaySpec(platform)
    return if (hasStage) {
        val fitScale = min((halfW * 0.86f) / spec.stageHalfExtentMeters, (halfH * 0.80f) / spec.stageHalfHeightMeters)
        val requiredForwardZ = spec.stageRearDepthMeters * fitScale + PANEL_FRONT_CLEARANCE_METERS
        val zMeters = backZ + requiredForwardZ
        val rearClearance = (zMeters - spec.stageRearDepthMeters * fitScale) - backZ
        HomeStagePlacement(fitScale = fitScale, zMeters = zMeters, rearClearanceMeters = rearClearance)
    } else {
        val fitScale = (halfW * 0.78f) / spec.halfExtentMeters
        val requiredForwardZ = spec.halfExtentMeters * fitScale + PANEL_FRONT_CLEARANCE_METERS
        val zMeters = backZ + requiredForwardZ
        val rearClearance = (zMeters - spec.halfExtentMeters * fitScale) - backZ
        HomeStagePlacement(fitScale = fitScale, zMeters = zMeters, rearClearanceMeters = rearClearance)
    }
}

/**
 * Returns the bundled themed 3D stage `.glb` filename for a chronological Home console platform,
 * or null when the platform renders console-only.
 */
fun homeStageAssetFile(platform: PlatformType): String? = when (platform) {
    PlatformType.FC,
    PlatformType.ARCADE,
    PlatformType.MD,
    PlatformType.SFC,
    PlatformType.PS1,
    PlatformType.GBC,
    PlatformType.GBA -> "home_stage_${platform.name.lowercase()}.glb"
    else -> null
}

/**
 * Platforms with a dedicated museum-grade HD console model rendered directly
 * inside the Home Timeline center hero slot.
 */
fun supportsHomeHd3D(platform: PlatformType): Boolean = platform in setOf(
    PlatformType.FC,
    PlatformType.SFC,
    PlatformType.GB,
    PlatformType.GBC,
    PlatformType.GBA,
    PlatformType.MD,
    PlatformType.N64,
    PlatformType.PS1,
    PlatformType.ARCADE,
)

/**
 * Mounts an auto-fitted 3D console `.glb` directly inside a `Form.Planar` window
 * on PICO OS 6 using `ViewCoordinateSpace.Local` bounds conversion, while keeping
 * [ConsoleShowcaseArtwork] visible until async load finishes or on non-spatial / off-page views.
 */
@Composable
fun HomeConsole3DShowcase(
    platform: PlatformType,
    isCurrentPage: Boolean,
    animPhase: Float,
    modifier: Modifier = Modifier,
    isActiveCenterPage: Boolean = isCurrentPage,
    videoPool: List<RetroGame> = emptyList(),
) {
    if (!SpatialBuild.isSpatialPlatform() || !supportsHomeHd3D(platform)) {
        ConsoleShowcaseArtwork(platform = platform, animPhase = animPhase, modifier = modifier)
        return
    }
    if (!isCurrentPage) {
        Box(modifier = modifier)
        return
    }

    val appContext = LocalContext.current.applicationContext
    var rootEntity by remember(platform) { mutableStateOf<Entity?>(null) }
    var pivotEntity by remember(platform) { mutableStateOf<Entity?>(null) }
    var hasStage by remember(platform) { mutableStateOf(false) }
    var stageAnimController by remember(platform) { mutableStateOf<AnimationPlaybackController?>(null) }
    var screenEntity by remember(platform) { mutableStateOf<Entity?>(null) }
    var screenMat by remember(platform) { mutableStateOf<UnlitMaterial?>(null) }
    var screenMesh by remember(platform) { mutableStateOf<MeshResource?>(null) }
    val supportsLiveScreen = platform == PlatformType.ARCADE || platform == PlatformType.GBC || platform == PlatformType.GBA
    val videoPlayer = remember(platform, supportsLiveScreen) {
        if (supportsLiveScreen) TvPreviewVideoPlayer(appContext) else null
    }
    val texQueue = remember(platform) { ArrayDeque<TextureResource>() }

    LaunchedEffect(platform, isActiveCenterPage, screenEntity, screenMat, videoPool) {
        val player = videoPlayer ?: return@LaunchedEffect
        val scrEnt = screenEntity ?: return@LaunchedEffect
        val scrMaterial = screenMat ?: return@LaunchedEffect
        if (!isActiveCenterPage || videoPool.isEmpty()) {
            player.stop()
            scrEnt.enabled = false
            return@LaunchedEffect
        }
        val preferred = when (platform) {
            PlatformType.GBC -> videoPool.filter { it.platform == PlatformType.GBC || it.platform == PlatformType.GB }
            PlatformType.GBA -> videoPool.filter { it.platform == PlatformType.GBA }
            PlatformType.ARCADE -> videoPool.filter { it.platform == PlatformType.ARCADE }
            else -> videoPool
        }.ifEmpty { videoPool }

        var activeGame: RetroGame? = null
        var lastTick = player.completedTick
        var elapsedMs = 0L
        var lastBmpRef: Bitmap? = null

        while (true) {
            val done = player.completedTick != lastTick
            if (activeGame == null || done || elapsedMs >= 12_000L) {
                lastTick = player.completedTick
                elapsedMs = 0L
                val prevId = activeGame?.id
                val choices = if (preferred.size > 1 && prevId != null) {
                    preferred.filterNot { it.id == prevId }
                } else {
                    preferred
                }
                activeGame = choices.random()
                player.playGame(activeGame, muted = true, loop = false)
            }
            val bmp = player.latestFrameBitmap
            if (bmp != null && bmp !== lastBmpRef) {
                lastBmpRef = bmp
                runCatching {
                    val nextTex = TextureResource.create(bmp)
                    scrMaterial.setBaseColorTexture(nextTex)
                    if (!scrEnt.enabled) scrEnt.enabled = true
                    texQueue.addLast(nextTex)
                    while (texQueue.size > 4) {
                        runCatching { texQueue.removeFirst().close() }
                    }
                }
            }
            delay(42L)
            elapsedMs += 42L
        }
    }

    DisposableEffect(platform) {
        onDispose {
            runCatching { videoPlayer?.release() }
            while (texQueue.isNotEmpty()) {
                runCatching { texQueue.removeFirst().close() }
            }
            runCatching { screenMesh?.close() }
            screenMesh = null
            screenEntity = null
            screenMat = null
            runCatching { stageAnimController?.stop() }
            stageAnimController = null
            runCatching { rootEntity?.destroy(true) }
            rootEntity = null
            pivotEntity = null
            hasStage = false
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        SpatialView(
            modifier = Modifier.fillMaxSize(),
            initial = { content, _ ->
                val modelFile = "${platform.name.lowercase()}.glb"
                val stageFile = homeStageAssetFile(platform)
                val (loadedConsole, loadedStage, ps1OpaqueLid) = coroutineScope {
                    val consoleDeferred = async(Dispatchers.IO) {
                        runCatching {
                            Entity.load("asset://models/$modelFile")
                        }.onFailure { err ->
                            Log.e(HOME_SHOWCASE_TAG, "Failed to load home HD console $modelFile", err)
                        }.getOrNull()
                    }
                    val stageDeferred = async(Dispatchers.IO) {
                        stageFile?.let { file ->
                            runCatching {
                                Entity.load("asset://models/$file")
                            }.onFailure { err ->
                                Log.w(HOME_SHOWCASE_TAG, "Failed to load home 3D stage $file", err)
                            }.getOrNull()
                        }
                    }
                    val ps1LidDeferred = async(Dispatchers.IO) {
                        if (platform == PlatformType.PS1) {
                            runCatching { Entity.load("asset://models/ps1_lid_opaque.glb") }.getOrNull()
                        } else {
                            null
                        }
                    }
                    Triple(consoleDeferred.await(), stageDeferred.await(), ps1LidDeferred.await())
                }
                if (loadedConsole == null) return@SpatialView
                if (platform == PlatformType.PS1 && ps1OpaqueLid != null) {
                    ps1OpaqueLid.components.set(
                        TransformComponent(
                            Vector3(-0.0001f, 0.0266f, -0.0503f),
                            EulerAngles(0f, 0f, 0f),
                            Vector3(1f, 1f, 1f),
                        ),
                    )
                    loadedConsole.addChild(ps1OpaqueLid)
                }

                // Attach verified local live video screen for Arcade, GBC, and GBA directly to loadedConsole
                if (platform == PlatformType.ARCADE || platform == PlatformType.GBC || platform == PlatformType.GBA) {
                    data class HomeMiniScreenSpec(val w: Float, val h: Float, val pos: Vector3, val pitchDeg: Float, val curved: Boolean)
                    val specScr = when (platform) {
                        PlatformType.GBC -> HomeMiniScreenSpec(0.0600f, 0.0485f, Vector3(0.0005f, 0.0785f, 0.0158f), 0f, false)
                        PlatformType.GBA -> HomeMiniScreenSpec(0.0556f, 0.0378f, Vector3(0.0001f, 0.0205f, 0.0046f), 0f, false)
                        else -> HomeMiniScreenSpec(0.0740f, 0.0565f, Vector3(0f, 0.0841f, 0.0298f), -20f, true)
                    }
                    val (sEnt, sMesh, sMat) = ProceduralMeshFactory.curvedScreenEntity(
                        name = "home_console_live_screen_${platform.name.lowercase()}",
                        fullWidth = specScr.w,
                        fullHeight = specScr.h,
                        curvature = if (specScr.curved) ScreenCurvatureKind.SPHERICAL_CRT else ScreenCurvatureKind.FLAT,
                        bulgeMeters = if (specScr.curved) 0.003f else 0f,
                        activeScaleX = 1f,
                        activeScaleY = 1f,
                    )
                    sEnt.components.set(TransformComponent(specScr.pos, EulerAngles(specScr.pitchDeg, 0f, 0f), Vector3(1f, 1f, 1f)))
                    sEnt.enabled = false
                    loadedConsole.addChild(sEnt)
                    screenEntity = sEnt
                    screenMesh = sMesh
                    screenMat = sMat
                }

                val stageMounted = loadedStage != null
                val displaySpec = homeConsoleDisplaySpec(platform)

                // Mount console vertically flush against the Z=0 wall-mount plane via consoleMount
                // FC scaled down 1.2x (1.25f), GBA scaled up 1.2x (1.80f), Arcade 1.20f, PS1 & GBC 1.25f, SFC & MD 1.50f
                val consoleScale = when (platform) {
                    PlatformType.FC -> 1.25f
                    PlatformType.GBA -> 1.80f
                    PlatformType.ARCADE -> 1.20f
                    PlatformType.PS1 -> 1.25f
                    PlatformType.GBC -> 1.25f
                    else -> 1.50f
                }
                val extraZ = if (platform == PlatformType.ARCADE) 0f else 0.018f
                val consoleMount = Entity().apply {
                    setName("home_console_wall_mount_${platform.name.lowercase()}")
                    components.set(
                        TransformComponent().apply {
                            setPosition(
                                Vector3(
                                    0f,
                                    displaySpec.consoleMountOffsetY * consoleScale,
                                    displaySpec.consoleMountOffsetZ + extraZ,
                                ),
                            )
                            setEulerAngles(EulerAngles(displaySpec.consoleMountPitchDeg, 0f, 0f))
                            setScaleVector(Vector3(consoleScale, consoleScale, consoleScale))
                        },
                    )
                    addChild(loadedConsole)
                }
                val stageGroup = Entity().apply {
                    setName("home_stage_group_${platform.name.lowercase()}")
                    components.set(TransformComponent().apply { setPosition(Vector3(0f, -displaySpec.stageCenterHeightMeters, 0f)) })
                    addChild(consoleMount)
                    if (loadedStage != null) {
                        addChild(loadedStage)
                    }
                }
                val pivot = Entity().apply {
                    setName("home_console_pivot_${platform.name.lowercase()}")
                    components.set(TransformComponent())
                    addChild(stageGroup)
                }
                val root = Entity().apply {
                    setName("home_console_root_${platform.name.lowercase()}")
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
                applyHomePlanarTransform(platform, backCorner, root, pivot, displaySpec, stageMounted)
                // Balanced 4-point gallery lightbox rig (bright & crisp without blowing out light-grey plastics like SFC)
                content.addEntity(
                    Entity().apply {
                        setName("home_studio_key_light")
                        components.set(TransformComponent(Vector3(0f, 0.8f, 1.0f), EulerAngles(-24f, -18f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(1.0f, 0.99f, 0.96f, 1f), 2.6f, false))
                    },
                )
                content.addEntity(
                    Entity().apply {
                        setName("home_studio_fill_light")
                        components.set(TransformComponent(Vector3(-0.8f, 0.4f, 0.8f), EulerAngles(-14f, 36f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(0.94f, 0.96f, 1.0f, 1f), 1.8f, false))
                    },
                )
                content.addEntity(
                    Entity().apply {
                        setName("home_studio_bounce_light")
                        components.set(TransformComponent(Vector3(0f, -0.7f, 0.9f), EulerAngles(28f, 0f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(0.96f, 0.97f, 1.0f, 1f), 1.2f, false))
                    },
                )
                content.addEntity(
                    Entity().apply {
                        setName("home_studio_rim_light")
                        components.set(TransformComponent(Vector3(0f, 0.6f, -0.9f), EulerAngles(-24f, 180f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(0.98f, 0.96f, 0.93f, 1f), 1.4f, false))
                    },
                )
                content.addEntity(root)
                stageAnimController = loadedStage?.let { startLoopingGlbAnimation(it) }
                rootEntity = root
                pivotEntity = pivot
                hasStage = stageMounted
                Log.i(
                    HOME_SHOWCASE_TAG,
                    "Mounted HD 3D console $modelFile (stage=${stageFile ?: "none"}, loaded=$stageMounted) in Home stage",
                )
            },
            update = { content, _ ->
                val root = rootEntity ?: return@SpatialView
                val pivot = pivotEntity ?: return@SpatialView
                val backCorner = runCatching {
                    content.convertPosition(
                        Vector3.ZERO,
                        ViewCoordinateSpace.Local,
                        content.localSpatialCoordinateSpace,
                    )
                }.getOrNull()
                applyHomePlanarTransform(platform, backCorner, root, pivot, homeConsoleDisplaySpec(platform), hasStage)
            },
        )
    }
}

private fun applyHomePlanarTransform(
    platform: PlatformType,
    backCorner: Vector3?,
    root: Entity,
    pivot: Entity,
    spec: HomeConsoleDisplaySpec,
    hasStage: Boolean,
) {
    if (backCorner != null) {
        val halfW = abs(backCorner.x)
        val halfH = abs(backCorner.y)
        if (halfW > 0.01f && halfH > 0.01f) {
            val placement = computeHomeStagePlacement(
                platform = platform,
                halfW = halfW,
                halfH = halfH,
                backZ = backCorner.z,
                hasStage = hasStage,
            )
            root.components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(0f, 0f, placement.zMeters))
                setScaleVector(Vector3(placement.fitScale, placement.fitScale, placement.fitScale))
            }
        }
    }

    pivot.components[TransformComponent::class.java]?.apply {
        setPosition(Vector3.ZERO)
        setEulerAngles(EulerAngles(spec.basePitchDeg, spec.baseYawDeg, 0f))
    }
}
