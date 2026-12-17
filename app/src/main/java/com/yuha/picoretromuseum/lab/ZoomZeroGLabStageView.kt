package com.yuha.picoretromuseum.lab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Debug
import android.util.Log
import android.view.Choreographer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTransformGesture
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.closeStage
import com.yuha.picoretromuseum.state.MuseumController
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "ZoomZeroGLab"

/**
 * Isolated Mixed-Reality Experiment Stage (Zoom & Zero-G Lab):
 * - Bright, untouched real living room passthrough (StageStyle.Mixed, NO dark skybox, NO fog).
 * - Exact 2:23~2:26 AstrotouR pure white radial hyperspace streak engine (1 GPU Batch Draw Call).
 * - Zero-G physical 3D consoles (L1), sculpted props & metallic logos (L2), and 24/36/48/64 pooled carts/boxes (L3).
 * - Full 90Hz bare-hand push, soft sphere collisions, single-hand grab/360° rotate, two-hand scale (>2.2x dive),
 *   air-grab roaming with LOD0<->LOD1 starfield, and two-hand inward pinch reverse return.
 * - Built-in Benchmark HUD + ADB Broadcast automation hook for 90fps & 20-cycle memory leak certification.
 */
@Composable
fun ZoomZeroGLabStageView(controller: MuseumController) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lengthConverter = LocalPhysicalLengthConverter.current

    val state = remember { LabControlState() }
    val streakEngine = remember { HyperspaceStreakEngine() }
    val zeroGWorld = remember { ZeroGLabWorld() }

    val hmd = remember { HMDTrackingProvider() }
    val handTracking = remember { HandTrackingProvider() }

    // 120-frame rolling frame time ring buffer for exact Avg & P95 ms measurement
    val frameWindowMs = remember { FloatArray(120) { 11.1f } }
    val frameScratch = remember { FloatArray(120) }
    val metricsHolder = remember {
        object {
            var frameCursor = 0
            var frameCount = 0
            var lastHudPublishNs = 0L
            var lastMemSampleNs = 0L
            var cachedPssMb = 0f
            var cachedJavaHeapMb = 0f
            var pendingTargetLayer: LabLayer? = null
            var warpingFocusBodyId: String? = null
            var soakRunning = false
            var soakTargetCycles = 0
            var soakCompletedSteps = 0 // 1 full cycle = 1 forward + 1 reverse = 2 steps
            var soakCooldownSec = 0f
            var frameCallback: Choreographer.FrameCallback? = null
            var lastFrameTimeNs = 0L
            var isDisposed = false
            var isLifecyclePaused = false
            var sceneLightEntity: Entity? = null
            var fillLightEntity: Entity? = null
            var hudAnchorEntity: Entity? = null
            var controlsAnchorEntity: Entity? = null
            var eyeCalibrated = false
            var eyeOffsetX = 0f
            var eyeOffsetY = 0f
            var autoLoopStep = 0
            var autoLoopWaitSec = 1.60f
            var lastWarpNonce = 0L
            var lastImpulseNonce = 0
            var lastResetNonce = 0
        }
    }

    fun applyEyeOffset(offsetX: Float, offsetY: Float) {
        val clampedX = offsetX.coerceIn(-2.0f, 2.0f)
        val clampedY = offsetY.coerceIn(-0.35f, 0.65f)
        metricsHolder.eyeOffsetX = clampedX
        metricsHolder.eyeOffsetY = clampedY
        zeroGWorld.setEyeOffset(Vector3(clampedX, clampedY, 0f))
        metricsHolder.hudAnchorEntity?.components?.get<TransformComponent>()?.setPosition(
            Vector3(clampedX + 0.50f, 1.72f + clampedY, -1.32f)
        )
        metricsHolder.controlsAnchorEntity?.components?.get<TransformComponent>()?.setPosition(
            Vector3(clampedX - 0.50f, 0.98f + clampedY, -1.24f)
        )
    }

    fun computeForwardDir(): Vector3 {
        val rot = hmd.latestData?.hmdPose?.rotation ?: QuatMath.IDENTITY
        return QuatMath.rotateVector(rot, Vector3(0f, 0f, -1f))
    }

    fun triggerWarpInternal(
        direction: WarpDirection,
        targetLayer: LabLayer,
        origin: Vector3,
        focusBodyId: String? = null,
    ) {
        if (streakEngine.isWarping) return
        metricsHolder.pendingTargetLayer = targetLayer
        metricsHolder.warpingFocusBodyId = focusBodyId
        zeroGWorld.releaseActiveGrab()
        streakEngine.startWarp(
            direction = direction,
            origin = origin,
            forwardDir = computeForwardDir(),
            particleCount = state.particleCount,
            durationSec = state.warpDurationSec,
            streakMult = state.streakMultiplier,
        )
        Log.i(
            TAG,
            "[LAB_WARP_START] dir=$direction from=${state.currentLayer} to=$targetLayer " +
                "particles=${state.particleCount} dur=${state.warpDurationSec}s streak=${state.streakMultiplier}x origin=(${origin.x},${origin.y},${origin.z})",
        )
    }

    fun computeDefaultVanishingPoint(): Vector3 {
        val pose = hmd.latestData?.hmdPose
        val pos = pose?.position ?: Vector3(metricsHolder.eyeOffsetX, 1.35f + metricsHolder.eyeOffsetY, 0f)
        val forward = computeForwardDir()
        val minOriginY = (pos.y - 0.25f).coerceAtLeast(0.75f)
        val maxOriginY = pos.y + 0.35f
        val targetY = (pos.y + forward.y * 1.45f).coerceIn(minOriginY, maxOriginY)
        return Vector3(
            pos.x + forward.x * 1.45f,
            targetY,
            pos.z + forward.z * 1.45f,
        )
    }

    fun requestForwardWarp(focusBody: ZeroGBody? = null) {
        val targetLayer = when {
            focusBody?.diveAction == ExhibitDiveAction.ENTER_L3_DIRECT -> LabLayer.L3_CARTS
            state.currentLayer == LabLayer.L1_CONSOLES -> LabLayer.L2_PROPS
            state.currentLayer == LabLayer.L2_PROPS -> LabLayer.L3_CARTS
            else -> LabLayer.L1_CONSOLES // Cycle smoothly in lab when pressing forward on L3
        }
        val origin = focusBody?.let {
            Vector3(
                it.posX + zeroGWorld.zonePanOffset.x + metricsHolder.eyeOffsetX,
                it.posY + zeroGWorld.zonePanOffset.y + metricsHolder.eyeOffsetY,
                it.posZ + zeroGWorld.zonePanOffset.z,
            )
        } ?: computeDefaultVanishingPoint()

        if (focusBody != null && state.currentLayer == LabLayer.L1_CONSOLES) {
            state.selectedConsoleName = focusBody.label
        }
        state.pendingWarpCommand = WarpCommand(
            direction = WarpDirection.FORWARD,
            targetLayer = targetLayer,
            originX = origin.x,
            originY = origin.y,
            originZ = origin.z,
            targetBodyId = focusBody?.id,
        )
    }

    fun requestReverseWarp() {
        val targetLayer = when (state.currentLayer) {
            LabLayer.L3_CARTS -> LabLayer.L2_PROPS
            LabLayer.L2_PROPS -> LabLayer.L1_CONSOLES
            LabLayer.L1_CONSOLES -> LabLayer.L3_CARTS // Allow reverse testing directly from L1 too
        }
        val origin = computeDefaultVanishingPoint()
        state.pendingWarpCommand = WarpCommand(
            direction = WarpDirection.REVERSE,
            targetLayer = targetLayer,
            originX = origin.x,
            originY = origin.y,
            originZ = origin.z,
            targetBodyId = null,
        )
    }

    // Register ADB automation BroadcastReceiver + release all native GPU/ECS resources cleanly on dispose
    DisposableEffect(Unit) {
        LabSessionBridge.isLabStageActive = true
        // ADB automation BroadcastReceiver for live wireless PICO testing & 20-cycle soak telemetry
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val cmd = intent?.getStringExtra("cmd") ?: return
                Log.i(TAG, "[LAB_CMD] received cmd=$cmd")
                when (cmd) {
                    "warp_forward" -> requestForwardWarp(null)
                    "warp_reverse" -> requestReverseWarp()
                    "set_level" -> {
                        val lv = intent.getIntExtra("level", 1)
                        val target = LabLayer.entries.firstOrNull { it.levelNumber == lv } ?: LabLayer.L1_CONSOLES
                        state.pendingLayerJump = target
                    }
                    "set_stress" -> {
                        val c = intent.getIntExtra("count", 36).coerceIn(24, 64)
                        state.stressCartCount = c
                        zeroGWorld.setStressCartCount(c, state.currentLayer)
                    }
                    "set_particles" -> {
                        val p = intent.getIntExtra("count", 1000).coerceIn(200, 1500)
                        state.particleCount = p
                    }
                    "set_streak" -> {
                        val s = intent.getFloatExtra("mult", 1.25f).coerceIn(0.4f, 3.0f)
                        state.streakMultiplier = s
                    }
                    "set_duration" -> {
                        val d = intent.getFloatExtra("sec", 1.8f).coerceIn(0.8f, 3.0f)
                        state.warpDurationSec = d
                    }
                    "impulse" -> state.impulseTriggerNonce++
                    "reset" -> state.resetLayoutNonce++
                    "toggle_hud" -> state.hudVisible = !state.hudVisible
                    "toggle_controls" -> state.controlsExpanded = !state.controlsExpanded
                    "toggle_loop" -> state.autoLoopWarp = !state.autoLoopWarp
                    "run_soak" -> {
                        val cycles = intent.getIntExtra("cycles", 20).coerceIn(1, 50)
                        state.soakRequestCycles = cycles
                    }
                    "exit_lab" -> {
                        LabSessionBridge.userExitedLab = true
                        scope.launch { runCatching { navigator.closeStage() } }
                    }
                }
            }
        }
        val filter = IntentFilter(LAB_BROADCAST_ACTION)
        runCatching { context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED) }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    metricsHolder.isLifecyclePaused = true
                    metricsHolder.frameCallback?.let { cb ->
                        runCatching { Choreographer.getInstance().removeFrameCallback(cb) }
                    }
                    Log.i(TAG, "[LAB_LIFECYCLE] Paused frame loop ($event)")
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (metricsHolder.isLifecyclePaused && !metricsHolder.isDisposed) {
                        metricsHolder.isLifecyclePaused = false
                        metricsHolder.lastFrameTimeNs = 0L
                        metricsHolder.frameCallback?.let { cb ->
                            runCatching { Choreographer.getInstance().postFrameCallback(cb) }
                        }
                        Log.i(TAG, "[LAB_LIFECYCLE] Resumed 90Hz frame loop")
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            LabSessionBridge.isLabStageActive = false
            metricsHolder.isDisposed = true
            metricsHolder.frameCallback?.let { cb ->
                runCatching { Choreographer.getInstance().removeFrameCallback(cb) }
            }
            metricsHolder.frameCallback = null
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { metricsHolder.sceneLightEntity?.destroy(true) }
            runCatching { metricsHolder.fillLightEntity?.destroy(true) }
            runCatching { metricsHolder.hudAnchorEntity?.destroy(true) }
            runCatching { metricsHolder.controlsAnchorEntity?.destroy(true) }
            streakEngine.release()
            zeroGWorld.release()
            runCatching { hmd.stop() }
            runCatching { handTracking.stop() }
            Log.i(TAG, "[LAB_LIFECYCLE] ZoomZeroGLabStageView cleanly disposed")
        }
    }

    // Attachment Panel 1: Top-Right Benchmark HUD
    val benchmarkHudPanel = attachmentPanelComponent(size = panelSize(560.dp, 268.dp)) {
        PicoTheme {
            LabBenchmarkHudPanel(
                state = state,
                onSelectStressCount = { tier ->
                    state.stressCartCount = tier
                    zeroGWorld.setStressCartCount(tier, state.currentLayer)
                    if (state.currentLayer != LabLayer.L3_CARTS) {
                        state.pendingLayerJump = LabLayer.L3_CARTS
                    }
                },
            )
        }
    }

    // Attachment Panel 2: Bottom-Left Parameter Tuning Deck
    val controlDeckPanel = attachmentPanelComponent(size = panelSize(680.dp, 224.dp)) {
        PicoTheme {
            LabParameterControlPanel(
                state = state,
                onTriggerForwardWarp = { requestForwardWarp(null) },
                onTriggerReverseWarp = { requestReverseWarp() },
                onJumpLayer = { target -> state.pendingLayerJump = target },
                onTriggerImpulse = { state.impulseTriggerNonce++ },
                onResetLayout = { state.resetLayoutNonce++ },
                onStartSoak20 = { state.soakRequestCycles = 20 },
                onExitLab = {
                    LabSessionBridge.userExitedLab = true
                    scope.launch { runCatching { navigator.closeStage() } }
                },
            )
        }
    }

    // Periodically log structured telemetry for ADB verification
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(2000L)
            val t = state.telemetry
            val hp = hmd.latestData?.hmdPose?.position
            Log.i(
                TAG,
                String.format(
                    Locale.US,
                    "[LAB_TELEMETRY] layer=L%d lod0=%d particles=%d fps=%.1f avgMs=%.2f p95Ms=%.2f " +
                        "partCpuMs=%.2f physCpuMs=%.2f pssMb=%.1f heapMb=%.1f warp=%s loop=%s soak=%d/%d hmd=(%.2f,%.2f,%.2f) eyeOffY=%.2f",
                    state.currentLayer.levelNumber,
                    t.lod0EntityCount,
                    t.activeParticleCount,
                    t.fps,
                    t.avgFrameMs,
                    t.p95FrameMs,
                    t.particleUpdateMs,
                    t.physicsUpdateMs,
                    t.pssMb,
                    t.javaHeapMb,
                    t.isWarping,
                    state.autoLoopWarp,
                    t.soakCompletedCycles,
                    t.soakTargetCycles,
                    hp?.x ?: 0f,
                    hp?.y ?: 0f,
                    hp?.z ?: 0f,
                    metricsHolder.eyeOffsetY,
                ),
            )
        }
    }

    if (SpatialBuild.isSpatialPlatform()) {
        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(1280.dp)
                .pointerInput(density, lengthConverter) {
                    detectSpatialTransformGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onTransformEnd = {
                            zeroGWorld.releaseActiveGrab()
                        },
                    ) { gesture ->
                        fun meters(px: Float) = with(density) {
                            lengthConverter.dpToLength(px.toDp(), LengthUnit.Meters)
                        }
                        val drag = gesture.dragAmount
                        val dragM = Vector3(meters(drag.x), -meters(drag.y), meters(drag.z))
                        val rot = gesture.rotation
                        zeroGWorld.applyExternalTransformGesture(
                            targetEntity = gesture.targetEntity,
                            dragMeters = dragM,
                            scaleFactor = gesture.scaleValue,
                            rotAxisX = rot.axis.x,
                            rotAxisY = rot.axis.y,
                            rotAxisZ = rot.axis.z,
                            rotDegree = rot.degree,
                            currentLayer = state.currentLayer,
                            onDiveForward = { body -> requestForwardWarp(body) },
                            onReturnReverse = { requestReverseWarp() },
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                    ) { tap ->
                        val body = zeroGWorld.findBodyByEntity(tap.targetEntity)
                        if (body != null && body.layer == state.currentLayer &&
                            body.diveAction != ExhibitDiveAction.INSPECT_ONLY
                        ) {
                            requestForwardWarp(body)
                        }
                    }
                },
            initial = { content, _ ->
                // 1. Key + fill DirectionalLights so 3D PBR consoles/carts look crisp in real MR living room
                val lightEnt = Entity().apply {
                    components.set(TransformComponent())
                    components.set(
                        DirectionalLightComponent(
                            color = Color4(1.0f, 0.99f, 0.96f, 1.0f),
                            intensity = 4.0f,
                            castsShadowEnabled = false,
                        )
                    )
                    components.get<TransformComponent>()?.setEulerAngles(EulerAngles(-42f, 28f, 0f))
                }.also(content::addEntity)
                metricsHolder.sceneLightEntity = lightEnt

                val fillLightEnt = Entity().apply {
                    components.set(TransformComponent())
                    components.set(
                        DirectionalLightComponent(
                            color = Color4(0.88f, 0.94f, 1.0f, 1.0f),
                            intensity = 2.0f,
                            castsShadowEnabled = false,
                        )
                    )
                    components.get<TransformComponent>()?.setEulerAngles(EulerAngles(30f, -145f, 0f))
                }.also(content::addEntity)
                metricsHolder.fillLightEntity = fillLightEnt

                // 2. Single-Batch Hyperspace Radial Streak Engine (1 GPU Instanced Draw Call)
                val streakEntity = streakEngine.buildEntity()
                content.addEntity(streakEntity)

                // 3. Pre-load & mount all L1 / L2 / L3 pooled exhibits directly onto SpatialView scene
                zeroGWorld.initialize(
                    games = controller.games,
                    addEntity = { entity -> content.addEntity(entity) },
                )

                // 4. Floating Top-Right Benchmark HUD + Bottom-Left Lab Parameter Control Deck
                val hudAnchor = Entity().apply {
                    components.set(
                        TransformComponent(
                            Vector3(metricsHolder.eyeOffsetX + 0.50f, 1.72f + metricsHolder.eyeOffsetY, -1.32f),
                            EulerAngles(4f, -18f, 0f),
                            Vector3(1f, 1f, 1f),
                        )
                    )
                    components.set(benchmarkHudPanel)
                }.also(content::addEntity)
                metricsHolder.hudAnchorEntity = hudAnchor

                val ctrlAnchor = Entity().apply {
                    components.set(
                        TransformComponent(
                            Vector3(metricsHolder.eyeOffsetX - 0.50f, 0.98f + metricsHolder.eyeOffsetY, -1.24f),
                            EulerAngles(-8f, 16f, 0f),
                            Vector3(1f, 1f, 1f),
                        )
                    )
                    components.set(controlDeckPanel)
                }.also(content::addEntity)
                metricsHolder.controlsAnchorEntity = ctrlAnchor

                // Apply initial eye-level alignment
                applyEyeOffset(metricsHolder.eyeOffsetX, metricsHolder.eyeOffsetY)

                // 5. Start FullSpace HMD & Hand Tracking now that Stage is active
                runCatching { hmd.start() }
                runCatching { handTracking.start() }

                // 6. Native VSync-Locked 90Hz Choreographer Loop (zero scene-tree traversal overhead)
                val cb = object : Choreographer.FrameCallback {
                    override fun doFrame(frameTimeNanos: Long) {
                        if (metricsHolder.isDisposed || metricsHolder.isLifecyclePaused) return
                        Choreographer.getInstance().postFrameCallback(this)

                        val dt = if (metricsHolder.lastFrameTimeNs == 0L) {
                            1f / 90f
                        } else {
                            ((frameTimeNanos - metricsHolder.lastFrameTimeNs) / 1_000_000_000f)
                                .coerceIn(0.002f, 0.08f)
                        }
                        metricsHolder.lastFrameTimeNs = frameTimeNanos
                        val frameMs = dt * 1000f

                        // Record frame timing in rolling 120-frame window
                        frameWindowMs[metricsHolder.frameCursor] = frameMs
                        metricsHolder.frameCursor = (metricsHolder.frameCursor + 1) % frameWindowMs.size
                        if (metricsHolder.frameCount < frameWindowMs.size) metricsHolder.frameCount++

                        // Process pending UI / ADB commands cleanly on MainThread
                        state.pendingLayerJump?.let { target ->
                            state.pendingLayerJump = null
                            state.currentLayer = target
                            zeroGWorld.setActiveLayerImmediate(target, state.stressCartCount)
                        }
                        if (state.impulseTriggerNonce != metricsHolder.lastImpulseNonce) {
                            metricsHolder.lastImpulseNonce = state.impulseTriggerNonce
                            zeroGWorld.triggerDemoImpulse(state.currentLayer)
                        }
                        if (state.resetLayoutNonce != metricsHolder.lastResetNonce) {
                            metricsHolder.lastResetNonce = state.resetLayoutNonce
                            zeroGWorld.resetCurrentLayerPositions(state.currentLayer)
                        }
                        if (state.soakRequestCycles > 0 && !metricsHolder.soakRunning) {
                            metricsHolder.soakRunning = true
                            metricsHolder.soakTargetCycles = state.soakRequestCycles
                            metricsHolder.soakCompletedSteps = 0
                            metricsHolder.soakCooldownSec = 0.05f
                            state.soakRequestCycles = 0
                            Log.i(TAG, "[LAB_SOAK_BEGIN] targetCycles=${metricsHolder.soakTargetCycles}")
                        }

                        state.pendingWarpCommand?.let { cmd ->
                            if (cmd.nonce != metricsHolder.lastWarpNonce && !streakEngine.isWarping) {
                                metricsHolder.lastWarpNonce = cmd.nonce
                                state.pendingWarpCommand = null
                                triggerWarpInternal(
                                    direction = cmd.direction,
                                    targetLayer = cmd.targetLayer,
                                    origin = Vector3(cmd.originX, cmd.originY, cmd.originZ),
                                    focusBodyId = cmd.targetBodyId,
                                )
                            }
                        }

                        // Automated 20-cycle forward+reverse soak runner (memory & 90fps endurance test)
                        if (metricsHolder.soakRunning && !streakEngine.isWarping) {
                            metricsHolder.soakCooldownSec -= dt
                            if (metricsHolder.soakCooldownSec <= 0f) {
                                val totalSteps = metricsHolder.soakTargetCycles * 2
                                if (metricsHolder.soakCompletedSteps >= totalSteps) {
                                    metricsHolder.soakRunning = false
                                    Log.i(
                                        TAG,
                                        "[LAB_SOAK_DONE] completedCycles=${metricsHolder.soakTargetCycles} " +
                                            "pssMb=${metricsHolder.cachedPssMb} heapMb=${metricsHolder.cachedJavaHeapMb}",
                                    )
                                } else {
                                    val isForwardStep = metricsHolder.soakCompletedSteps % 2 == 0
                                    val nextLayer = if (isForwardStep) LabLayer.L3_CARTS else LabLayer.L1_CONSOLES
                                    triggerWarpInternal(
                                        direction = if (isForwardStep) WarpDirection.FORWARD else WarpDirection.REVERSE,
                                        targetLayer = nextLayer,
                                        origin = computeDefaultVanishingPoint(),
                                    )
                                    metricsHolder.soakCompletedSteps++
                                    metricsHolder.soakCooldownSec = 0.25f
                                }
                            }
                        }

                        // Auto-calibrate sight-center alignment once from HMD head height (never drop to floor on downward pitch)
                        val hmdPose = hmd.latestData?.hmdPose
                        if (!metricsHolder.eyeCalibrated && hmdPose != null) {
                            val hp = hmdPose.position
                            val rot = hmdPose.rotation
                            val isNonZero = kotlin.math.abs(hp.x) > 0.01f || kotlin.math.abs(hp.y) > 0.01f ||
                                kotlin.math.abs(rot.x) > 0.001f || kotlin.math.abs(rot.y) > 0.001f
                            if (isNonZero) {
                                val horizontalOffsetX = hp.x.coerceIn(-2.0f, 2.0f)
                                val verticalOffsetY = (hp.y - 1.38f).coerceIn(-0.35f, 0.65f)
                                applyEyeOffset(horizontalOffsetX, verticalOffsetY)
                                Log.i(
                                    TAG,
                                    "[LAB_CALIBRATE] hmd=(${hp.x},${hp.y},${hp.z}) applied eyeOff=($horizontalOffsetX,$verticalOffsetY)",
                                )
                                metricsHolder.eyeCalibrated = true
                            }
                        }

                        // Continuous auto-loop: L1 -> Forward -> L2 -> Forward -> L3 -> Reverse -> L2 -> Reverse -> L1
                        if (!metricsHolder.soakRunning && state.autoLoopWarp && !streakEngine.isWarping) {
                            metricsHolder.autoLoopWaitSec -= dt
                            if (metricsHolder.autoLoopWaitSec <= 0f) {
                                val step = metricsHolder.autoLoopStep
                                val (dir, nextLayer) = when (step) {
                                    0 -> WarpDirection.FORWARD to LabLayer.L2_PROPS
                                    1 -> WarpDirection.FORWARD to LabLayer.L3_CARTS
                                    2 -> WarpDirection.REVERSE to LabLayer.L2_PROPS
                                    else -> WarpDirection.REVERSE to LabLayer.L1_CONSOLES
                                }
                                triggerWarpInternal(
                                    direction = dir,
                                    targetLayer = nextLayer,
                                    origin = computeDefaultVanishingPoint(),
                                )
                                metricsHolder.autoLoopStep = (step + 1) % 4
                                metricsHolder.autoLoopWaitSec = 1.60f
                            }
                        }

                        val camPos = hmdPose?.position ?: Vector3(metricsHolder.eyeOffsetX, 1.35f + metricsHolder.eyeOffsetY, 0f)
                        val showLod1 = state.currentLayer == LabLayer.L3_CARTS
                        val lod1PanWithEye = Vector3(
                            zeroGWorld.zonePanOffset.x + metricsHolder.eyeOffsetX,
                            zeroGWorld.zonePanOffset.y + metricsHolder.eyeOffsetY,
                            zeroGWorld.zonePanOffset.z,
                        )

                        // Step 1: Hyperspace Radial Streaks & Distant LOD1 Stars (1 GPU Draw Call)
                        streakEngine.stepFrame(
                            dtRaw = dt,
                            camPos = camPos,
                            showLod1Stars = showLod1,
                            zonePanOffset = lod1PanWithEye,
                            onMidpointLayerSwap = {
                                metricsHolder.pendingTargetLayer?.let { nextLayer ->
                                    state.currentLayer = nextLayer
                                    zeroGWorld.setActiveLayerImmediate(nextLayer, state.stressCartCount)
                                }
                            },
                            onWarpFinished = {
                                metricsHolder.pendingTargetLayer = null
                                metricsHolder.warpingFocusBodyId = null
                                zeroGWorld.bodiesForLayer(state.currentLayer).forEach { b ->
                                    b.applyVisible(true)
                                    b.currentScale = b.baseScale
                                }
                                if (state.autoLoopWarp && state.currentLayer == LabLayer.L3_CARTS) {
                                    zeroGWorld.triggerDemoImpulse(LabLayer.L3_CARTS)
                                }
                                Log.i(TAG, "[LAB_WARP_END] landed=${state.currentLayer}")
                            },
                        )

                        // Step 2: Zero-G Physics + Hand Push/Grab/Scale + Warp Transition Envelope
                        zeroGWorld.stepFrame(
                            dtRaw = dt,
                            currentLayer = state.currentLayer,
                            stressCartCount = state.stressCartCount,
                            handData = handTracking.latestData,
                            isWarping = streakEngine.isWarping,
                            warpDirection = streakEngine.warpDirection,
                            warpProgress = streakEngine.warpProgress,
                            warpingFocusBodyId = metricsHolder.warpingFocusBodyId,
                            onDiveForward = { body -> requestForwardWarp(body) },
                            onReturnReverse = { requestReverseWarp() },
                        )

                        // Step 3: Publish HUD Telemetry at ~5Hz (avoids Compose recomposition overhead at 90Hz!)
                        val nowNs = System.nanoTime()
                        if (nowNs - metricsHolder.lastMemSampleNs >= 1_500_000_000L) {
                            metricsHolder.lastMemSampleNs = nowNs
                            val memInfo = Debug.MemoryInfo()
                            Debug.getMemoryInfo(memInfo)
                            metricsHolder.cachedPssMb = memInfo.totalPss / 1024f
                            val rt = Runtime.getRuntime()
                            metricsHolder.cachedJavaHeapMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
                        }
                        if (nowNs - metricsHolder.lastHudPublishNs >= 200_000_000L) {
                            metricsHolder.lastHudPublishNs = nowNs
                            val n = metricsHolder.frameCount.coerceAtLeast(1)
                            var sum = 0f
                            for (i in 0 until n) {
                                val v = frameWindowMs[i]
                                frameScratch[i] = v
                                sum += v
                            }
                            java.util.Arrays.sort(frameScratch, 0, n)
                            val avgMs = sum / n
                            val p95Idx = ((n - 1) * 0.95f).toInt().coerceIn(0, n - 1)
                            val p95Ms = frameScratch[p95Idx]
                            val fps = (1000f / avgMs.coerceAtLeast(1f)).coerceAtMost(120f)

                            state.telemetry = LabTelemetrySnapshot(
                                fps = fps,
                                avgFrameMs = avgMs,
                                p95FrameMs = p95Ms,
                                particleUpdateMs = streakEngine.lastUpdateCpuMs,
                                physicsUpdateMs = zeroGWorld.lastPhysicsCpuMs,
                                lod0EntityCount = zeroGWorld.activeLod0Count(state.currentLayer, state.stressCartCount),
                                activeParticleCount = streakEngine.activeRenderedQuads,
                                lod1StarCount = if (showLod1) 300 else 0,
                                batchDrawCalls = if (streakEngine.activeRenderedQuads > 0) 1 else 0,
                                pssMb = metricsHolder.cachedPssMb,
                                javaHeapMb = metricsHolder.cachedJavaHeapMb,
                                isWarping = streakEngine.isWarping,
                                warpPhaseLabel = streakEngine.currentPhaseLabel,
                                activeScaleLabel = zeroGWorld.activeScaleReadout,
                                lastGestureHint = zeroGWorld.lastGestureHint,
                                soakRunning = metricsHolder.soakRunning,
                                soakCompletedCycles = metricsHolder.soakCompletedSteps / 2,
                                soakTargetCycles = metricsHolder.soakTargetCycles,
                                zoneLabel = zeroGWorld.currentZoneLabel,
                            )
                        }
                    }
                }
                metricsHolder.frameCallback = cb
                Choreographer.getInstance().postFrameCallback(cb)

                Log.i(TAG, "[LAB_READY] Zoom & Zero-G Lab initialized on PICO Spatial Platform")
            },
            update = { _, _ -> },
        )
    } else {
        // Non-Spatial 2D fallback preview
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B111E))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LabBenchmarkHudPanel(
                    state = state,
                    onSelectStressCount = { state.stressCartCount = it },
                )
                LabParameterControlPanel(
                    state = state,
                    onTriggerForwardWarp = { requestForwardWarp(null) },
                    onTriggerReverseWarp = { requestReverseWarp() },
                    onJumpLayer = { state.currentLayer = it },
                    onTriggerImpulse = { state.impulseTriggerNonce++ },
                    onResetLayout = { state.resetLayoutNonce++ },
                    onStartSoak20 = { state.soakRequestCycles = 20 },
                    onExitLab = { scope.launch { runCatching { navigator.closeStage() } } },
                )
            }
        }
    }
}
