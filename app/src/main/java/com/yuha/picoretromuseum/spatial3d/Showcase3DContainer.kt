package com.yuha.picoretromuseum.spatial3d

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.yuha.picoretromuseum.model.PlatformType
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "Showcase3DContainer"
private const val ALCOVE_MODEL_SPAN_M = 0.236f
private const val ALCOVE_HALF_DEPTH_M = 0.055f
private const val PEDESTAL_TOP_Y_M = -0.100f
private const val SPOTLIGHT_MOUNT_Y_M = 0.102f
private const val SPOTLIGHT_LENS_Y_M = 0.111f
private const val SPOTLIGHT_CENTER_Z_M = 0.0f

/**
 * 3D Recessed Showcase Alcove Container sitting behind the front frosted glass wall:
 * - Loads Blender-exported 3D Alcove (`asset://models/showcase_alcove.glb`) and 3D Console/Trophy `.glb`
 * - Runs file I/O on Dispatchers.IO, then binds ECS components strictly on MainThread
 * - Real physical SpotLightComponent mounted at top ceiling fixture (NO extra DirectionalLight blowout):
 *   - Unselected: soft warm yellow light (8 lumen) + warm yellow fixture lens
 *   - Gaze/Hovered: bright crisp white light (22 lumen) + crisp white fixture lens + console levitates +3.2cm
 */
@Composable
fun Showcase3DContainer(
    platform: PlatformType,
    isGazeActive: Boolean,
    animPhase: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val lengthConverter = LocalPhysicalLengthConverter.current

    var viewWidthMeters by remember { mutableFloatStateOf(0.24f) }
    var viewHeightMeters by remember { mutableFloatStateOf(0.24f) }

    var alcoveRootEntity by remember { mutableStateOf<Entity?>(null) }
    var spotLightComp by remember { mutableStateOf<SpotLightComponent?>(null) }
    var lensEntity by remember { mutableStateOf<Entity?>(null) }
    var lensIndicatorMat by remember { mutableStateOf<UnlitMaterial?>(null) }
    var lensMeshRes by remember { mutableStateOf<MeshResource?>(null) }
    var consoleEntity by remember { mutableStateOf<Entity?>(null) }

    // Smoothly transition between soft warm yellow (unselected) and crisp bright white (selected)
    val gazeBlend by animateFloatAsState(
        targetValue = if (isGazeActive) 1f else 0f,
        animationSpec = tween(durationMillis = 280),
        label = "gazeBlend",
    )
    val animatedIntensity = 8f + (22f - 8f) * gazeBlend
    val animatedSpotColor = Color4(
        1.0f,
        0.78f + (0.99f - 0.78f) * gazeBlend,
        0.32f + (1.00f - 0.32f) * gazeBlend,
        1.0f,
    )
    val animatedLensColor = Color4(
        1.0f,
        0.82f + (1.00f - 0.82f) * gazeBlend,
        0.35f + (1.00f - 0.35f) * gazeBlend,
        1.0f,
    )
    val animatedLevitateM = 0.032f * gazeBlend

    DisposableEffect(platform) {
        onDispose {
            runCatching { alcoveRootEntity?.destroy() }
            runCatching { lensMeshRes?.close() }
            alcoveRootEntity = null
            consoleEntity = null
            lensEntity = null
            spotLightComp = null
            lensIndicatorMat = null
            lensMeshRes = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { intSize ->
                if (intSize.width > 0 && intSize.height > 0) {
                    with(density) {
                        viewWidthMeters = lengthConverter.dpToLength(intSize.width.toDp(), LengthUnit.Meters)
                        viewHeightMeters = lengthConverter.dpToLength(intSize.height.toDp(), LengthUnit.Meters)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (SpatialBuild.isSpatialPlatform()) {
            SpatialView(
                modifier = Modifier
                    .fillMaxSize()
                    .requiredDepth(640.dp),
                initial = { content, _ ->
                    // Step 1: Load 3D .glb assets off the main thread
                    val (alcove, loadedConsole, ps1OpaqueLid) = withContext(Dispatchers.IO) {
                        val alcoveRes = runCatching {
                            Entity.load("asset://models/showcase_alcove.glb")
                        }.onFailure { err ->
                            Log.e(TAG, "Failed to load showcase_alcove.glb", err)
                        }.getOrNull()

                        val modelFile = "${platform.name.lowercase()}.glb"
                        val consoleRes = runCatching {
                            Entity.load("asset://models/$modelFile")
                        }.onFailure { err ->
                            Log.e(TAG, "Failed to load console model $modelFile", err)
                        }.getOrNull()
                        val ps1LidRes = if (platform == PlatformType.PS1 && consoleRes != null) {
                            runCatching { Entity.load("asset://models/ps1_lid_opaque.glb") }.getOrNull()
                        } else {
                            null
                        }

                        Triple(alcoveRes, consoleRes, ps1LidRes)
                    }

                    // Step 2: Construct ECS hierarchy and components strictly on MainThread
                    if (loadedConsole != null && ps1OpaqueLid != null) {
                        ps1OpaqueLid.components.set(
                            TransformComponent(
                                Vector3(-0.0001f, 0.0266f, -0.0503f),
                                EulerAngles(0f, 0f, 0f),
                                Vector3(1f, 1f, 1f),
                            ),
                        )
                        loadedConsole.addChild(ps1OpaqueLid)
                    }
                    val root = alcove ?: ProceduralMeshFactory.boxEntity(
                        name = "alcove_fallback_${platform.name.lowercase()}",
                        width = 0.24f,
                        height = 0.24f,
                        depth = 0.11f,
                        colorHex = 0xFF857866,
                    ).first

                    val scaleX = (viewWidthMeters / ALCOVE_MODEL_SPAN_M).coerceIn(0.45f, 1.45f)
                    val scaleY = (viewHeightMeters / ALCOVE_MODEL_SPAN_M).coerceIn(0.45f, 1.45f)
                    val scaleZ = min(scaleX, scaleY)
                    val alcoveOffsetZ = -ALCOVE_HALF_DEPTH_M * scaleZ
                    val uniformChildScale = Vector3(scaleZ / scaleX, scaleZ / scaleY, 1f)
                    root.components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0f, 0f, alcoveOffsetZ))
                        setScaleVector(Vector3(scaleX, scaleY, scaleZ))
                    }

                    // Real 3D Ceiling SpotLightComponent shining straight down onto the console
                    val spotEntity = Entity().apply {
                        val spot = SpotLightComponent(
                            color = animatedSpotColor,
                            intensity = animatedIntensity,
                            attenuationRadius = 0.55f,
                            innerAngle = 22f,
                            outerAngle = 52f,
                            castsShadowEnabled = false,
                        )
                        components.set(spot)
                        spotLightComp = spot
                        components[TransformComponent::class.java]?.apply {
                            setPosition(Vector3(0f, SPOTLIGHT_MOUNT_Y_M, SPOTLIGHT_CENTER_Z_M))
                            setEulerAngles(EulerAngles(-90f, 0f, 0f))
                        }
                    }
                    root.addChild(spotEntity)

                    // Emissive Unlit Indicator Puck for ceiling lens (warm yellow when idle, crisp white when gazed)
                    val puckMesh = MeshResource.createCylinder(height = 0.003f, radius = 0.017f)
                    val puckMat = UnlitMaterial.create().apply {
                        setBaseColor(animatedLensColor)
                    }
                    val lensIndicatorEntity = ModelEntity(puckMesh, puckMat).apply {
                        components[TransformComponent::class.java]?.apply {
                            setPosition(Vector3(0f, SPOTLIGHT_LENS_Y_M, SPOTLIGHT_CENTER_Z_M))
                            setScaleVector(uniformChildScale)
                        }
                    }
                    root.addChild(lensIndicatorEntity)
                    lensEntity = lensIndicatorEntity
                    lensMeshRes = puckMesh
                    lensIndicatorMat = puckMat

                    // 3D Console or Trophy model sitting on the pedestal
                    val console = loadedConsole ?: createProceduralConsoleEntity(platform)
                    console.components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0f, PEDESTAL_TOP_Y_M + animatedLevitateM, SPOTLIGHT_CENTER_Z_M))
                        setEulerAngles(consolePresentationAngles(platform, animPhase, isGazeActive))
                        setScaleVector(uniformChildScale)
                    }
                    root.addChild(console)

                    content.addEntity(root)
                    alcoveRootEntity = root
                    consoleEntity = console
                    Log.i(TAG, "Mounted 3D Showcase bay for ${platform.name} at scale=($scaleX,$scaleY,$scaleZ), z=$alcoveOffsetZ")
                },
                update = { _, _ ->
                    val scaleX = (viewWidthMeters / ALCOVE_MODEL_SPAN_M).coerceIn(0.45f, 1.45f)
                    val scaleY = (viewHeightMeters / ALCOVE_MODEL_SPAN_M).coerceIn(0.45f, 1.45f)
                    val scaleZ = min(scaleX, scaleY)
                    val alcoveOffsetZ = -ALCOVE_HALF_DEPTH_M * scaleZ
                    val uniformChildScale = Vector3(scaleZ / scaleX, scaleZ / scaleY, 1f)
                    alcoveRootEntity?.components?.get(TransformComponent::class.java)?.apply {
                        setPosition(Vector3(0f, 0f, alcoveOffsetZ))
                        setScaleVector(Vector3(scaleX, scaleY, scaleZ))
                    }
                    lensEntity?.components?.get(TransformComponent::class.java)?.apply {
                        setScaleVector(uniformChildScale)
                    }

                    // Update real ceiling spotlight color & soft intensity (yellow 8lm -> white 22lm)
                    spotLightComp?.apply {
                        color = animatedSpotColor
                        intensity = animatedIntensity
                    }
                    lensIndicatorMat?.setBaseColor(animatedLensColor)

                    // Update 3D console levitation (0cm at rest, +3.2cm when gazed) + subtle hover sway
                    val bobOffset = if (isGazeActive) sin(animPhase * 2.2f) * 0.004f else 0f
                    consoleEntity?.components?.get(TransformComponent::class.java)?.apply {
                        setPosition(Vector3(0f, PEDESTAL_TOP_Y_M + animatedLevitateM + bobOffset, SPOTLIGHT_CENTER_Z_M))
                        setEulerAngles(consolePresentationAngles(platform, animPhase, isGazeActive))
                        setScaleVector(uniformChildScale)
                    }
                },
            )
        }
    }
}

private fun consolePresentationAngles(
    platform: PlatformType,
    animPhase: Float,
    isGazeActive: Boolean,
): EulerAngles {
    val hoverYaw = if (isGazeActive) sin(animPhase * 1.4f) * 8f else 0f
    return when (platform) {
        PlatformType.GB, PlatformType.GBA, PlatformType.GBC -> EulerAngles(4f, -12f + hoverYaw, 0f)
        PlatformType.ALL, PlatformType.ARCADE -> EulerAngles(4f, -14f + hoverYaw, 0f)
        else -> EulerAngles(12f, -15f + hoverYaw, 0f)
    }
}

/**
 * Guaranteed procedural 3D mesh fallback if a `.glb` asset is missing.
 */
private fun createProceduralConsoleEntity(platform: PlatformType): Entity {
    val (colorHex, w, h, d) = when (platform) {
        PlatformType.FC -> ConsoleBoxSpec(0xFFB91C1C, 0.12f, 0.04f, 0.10f)
        PlatformType.GB -> ConsoleBoxSpec(0xFF94A3B8, 0.07f, 0.11f, 0.03f)
        PlatformType.GBA -> ConsoleBoxSpec(0xFF4338CA, 0.12f, 0.06f, 0.03f)
        PlatformType.SFC -> ConsoleBoxSpec(0xFF64748B, 0.12f, 0.04f, 0.10f)
        PlatformType.MD -> ConsoleBoxSpec(0xFF18181B, 0.13f, 0.04f, 0.10f)
        PlatformType.PS1 -> ConsoleBoxSpec(0xFF94A3B8, 0.12f, 0.04f, 0.10f)
        PlatformType.N64 -> ConsoleBoxSpec(0xFF1E293B, 0.12f, 0.05f, 0.10f)
        PlatformType.GBC -> ConsoleBoxSpec(0xFF6D28D9, 0.06f, 0.11f, 0.03f)
        PlatformType.ARCADE -> ConsoleBoxSpec(0xFF991B1B, 0.08f, 0.14f, 0.08f)
        PlatformType.ALL -> ConsoleBoxSpec(0xFFD97706, 0.09f, 0.10f, 0.05f)
    }
    return ProceduralMeshFactory.boxEntity(
        name = "console_fallback_${platform.name.lowercase()}",
        width = w,
        height = h,
        depth = d,
        colorHex = colorHex,
    ).first
}

private data class ConsoleBoxSpec(val colorHex: Long, val w: Float, val h: Float, val d: Float)
