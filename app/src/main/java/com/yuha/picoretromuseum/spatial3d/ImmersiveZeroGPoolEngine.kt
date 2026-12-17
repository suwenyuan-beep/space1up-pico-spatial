package com.yuha.picoretromuseum.spatial3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import com.yuha.picoretromuseum.emulator.RomResolver
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.controller.ControllerTrackingData
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingData
import com.yuha.picoretromuseum.model.ConsoleDockProfile
import com.yuha.picoretromuseum.model.DockedAmiiboSelection
import com.yuha.picoretromuseum.model.ImmersiveStage
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.yield
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class PoolItemPayload {
    data class ConsoleItem(val platform: PlatformType, val gameCount: Int = 0) : PoolItemPayload()
    data class AmiiboItem(
        val selection: DockedAmiiboSelection,
        val colorHex: Long,
        val gameCount: Int = 0,
    ) : PoolItemPayload()
    data class MediaItem(val game: RetroGame) : PoolItemPayload()
    data class AmbientToyItem(val toyTitle: String) : PoolItemPayload()
}

/**
 * Scales each floating 3D console from its normalized ~16cm Showcase GLB extents up to real-world
 * physical size in the living room (~20–28cm home consoles, matched Tabletop Arcade, and enlarged
 * GBC/GBA handhelds so every machine feels substantial alongside the life-size hardware).
 */
object ConsolePhysicalScale {
    data class ScaleSpec(
        val visualScale: Float,
        val rawHalfW: Float,
        val rawHalfH: Float,
        val rawHalfD: Float,
    )

    fun specForPlatform(platform: PlatformType): ScaleSpec = when (platform) {
        PlatformType.FC -> ScaleSpec(visualScale = 1.50f, rawHalfW = 0.066f, rawHalfH = 0.025f, rawHalfD = 0.080f)
        PlatformType.SFC -> ScaleSpec(visualScale = 1.55f, rawHalfW = 0.065f, rawHalfH = 0.025f, rawHalfD = 0.080f)
        PlatformType.MD -> ScaleSpec(visualScale = 1.72f, rawHalfW = 0.080f, rawHalfH = 0.025f, rawHalfD = 0.063f)
        PlatformType.PS1 -> ScaleSpec(visualScale = 1.68f, rawHalfW = 0.080f, rawHalfH = 0.023f, rawHalfD = 0.063f)
        PlatformType.ARCADE -> ScaleSpec(visualScale = 1.42f, rawHalfW = 0.057f, rawHalfH = 0.112f, rawHalfD = 0.070f)
        PlatformType.GBC -> ScaleSpec(visualScale = 1.68f, rawHalfW = 0.035f, rawHalfH = 0.079f, rawHalfD = 0.015f)
        PlatformType.GBA -> ScaleSpec(visualScale = 1.92f, rawHalfW = 0.065f, rawHalfH = 0.047f, rawHalfD = 0.015f)
        PlatformType.GB -> ScaleSpec(visualScale = 1.68f, rawHalfW = 0.035f, rawHalfH = 0.079f, rawHalfD = 0.015f)
        PlatformType.N64, PlatformType.ALL -> ScaleSpec(visualScale = 1.60f, rawHalfW = 0.070f, rawHalfH = 0.030f, rawHalfD = 0.070f)
    }

    fun forPlatform(platform: PlatformType): Float = specForPlatform(platform).visualScale
}

/**
 * Pure-Kotlin helper computing sliced batch lists strictly capped at <= MAX_ZERO_G_BATCH_LIMIT (25).
 */
object ZeroGBatchHelper {
    fun <T> sliceBatch(
        items: List<T>,
        batchIndex: Int,
        batchLimit: Int,
        maxLimit: Int = RedesignConstants.MAX_ZERO_G_BATCH_LIMIT,
    ): Pair<List<T>, Int> {
        val clampedLimit = batchLimit.coerceIn(4, maxLimit.coerceAtLeast(4))
        if (items.isEmpty()) return emptyList<T>() to 1
        val totalBatches = ((items.size + clampedLimit - 1) / clampedLimit).coerceAtLeast(1)
        val safeIdx = batchIndex.coerceIn(0, totalBatches - 1)
        val from = safeIdx * clampedLimit
        val to = (from + clampedLimit).coerceAtMost(items.size)
        return items.subList(from, to) to totalBatches
    }
}

/**
 * Kotodama-ported Zero-G spatial manipulation & physics engine for Space 1UP Immersive MR Mode.
 *
 * Ports `pico etango`'s `VoiceCannonController` 6-DOF weightless physics, 12-swatter hand/controller
 * swatting, EMA flick throw momentum, shockwave ripple rings, and bounce chimes, applying them
 * uniformly across Consoles, Cartridges/Discs, Diorama/Amiibo models, and the 3D TV.
 */
class ImmersiveZeroGPoolEngine(
    private val appContext: Context? = null,
    private val addEntity: (Entity) -> Unit,
) {
    companion object {
        private const val MAX_ACTIVE_RIPPLES = 8
        private const val SHOCKWAVE_DURATION_SEC = 0.38f
        private const val GLOBAL_CHIME_COOLDOWN_MS = 150L
        private val RETAIL_BOX_PLATFORMS = setOf(
            PlatformType.GBA,
            PlatformType.GBC,
            PlatformType.GB,
            PlatformType.FC,
            PlatformType.SFC,
            PlatformType.MD,
        )
    }

    private class ManagedZeroGItem(
        val label: String,
        val payload: PoolItemPayload?,
        val entity: Entity,
        val state: KotodamaZeroGBodyState,
        var homePos: Vec3 = Vec3(state.x, state.y, state.z),
        var homeYawDeg: Float = state.yawDeg,
        val boxSubEntity: Entity? = null,
        val cartSubEntity: Entity? = null,
    ) {
        var visible: Boolean = true
        var focusBlend: Float = 0f
        var spawnElapsedSec: Float = 1f
        var spawnDelaySec: Float = 0f
        var spawnBurstEmitted: Boolean = true
        var favoriteStarEntity: Entity? = null
        var isFavorited: Boolean = false
        val tc: TransformComponent? = entity.components.get<TransformComponent>()

        fun applyVisible(show: Boolean) {
            visible = show
            if (entity.enabled != show) entity.enabled = show
        }

        fun stepShowcaseFocus(dt: Float, isFocused: Boolean) {
            if (boxSubEntity == null && cartSubEntity == null) return
            val target = if (isFocused) 1f else 0f
            val alpha = (dt * 8.5f).coerceIn(0f, 1f)
            focusBlend += (target - focusBlend) * alpha
            val t = focusBlend
            if (boxSubEntity != null) {
                boxSubEntity.components.get<TransformComponent>()?.apply {
                    setPosition(Vector3(-0.022f - 0.010f * t, 0.008f + 0.002f * t, -0.018f - 0.008f * t))
                    setEulerAngles(EulerAngles(0f, 9f + 10f * t, 0f))
                }
                cartSubEntity?.components?.get<TransformComponent>()?.apply {
                    setPosition(Vector3(0.046f + 0.020f * t, -0.014f + 0.004f * t, 0.026f + 0.022f * t))
                    setEulerAngles(EulerAngles(-13f + 2f * t, -7f - 11f * t, 0f))
                    val s = 1.08f + 0.20f * t
                    setScaleVector(Vector3(s, s, s))
                }
            } else {
                cartSubEntity?.components?.get<TransformComponent>()?.apply {
                    setPosition(Vector3(0f, 0f, 0.012f * t))
                    setEulerAngles(EulerAngles(-6f + 4f * t, 0f, 0f))
                    val s = 1.0f + 0.14f * t
                    setScaleVector(Vector3(s, s, s))
                }
            }
        }

        fun syncPoolTransform() {
            if (!visible || !entity.valid) return
            tc?.apply {
                setPosition(Vector3(state.x, state.y, state.z))
                setEulerAngles(EulerAngles(state.pitchDeg, state.yawDeg, state.rollDeg))
                setScaleVector(Vector3(state.currentScale, state.currentScale, state.currentScale))
            }
        }
    }

    private data class ActiveTakeoverAnim(
        val item: ManagedZeroGItem,
        val startPos: Vec3,
        val targetPos: Vec3,
        val startPitch: Float,
        val startYaw: Float,
        val startRoll: Float,
        val targetYaw: Float,
        val startScale: Float,
        val targetScale: Float,
        val durationSec: Float,
        var elapsedSec: Float = 0f,
        val onComplete: () -> Unit,
    )

    private data class ShockwaveRing(
        val entity: Entity,
        val material: UnlitMaterial,
        var elapsedSec: Float = 0f,
        val durationSec: Float = SHOCKWAVE_DURATION_SEC,
    )

    val rootEntity: Entity = Entity().apply {
        setName("space1up_zerog_root")
        components.set(TransformComponent())
    }

    private val poolItems = ArrayList<ManagedZeroGItem>()
    private val ambientToys = ArrayList<ManagedZeroGItem>()
    private val entityIdToItem = HashMap<Long, ManagedZeroGItem>()
    private var tvItem: ManagedZeroGItem? = null
    private var dockItem: ManagedZeroGItem? = null
    private var ignoredTvUiSubtree: Entity? = null

    private val managedMeshes = mutableListOf<MeshResource>()
    private val managedTextures = mutableListOf<TextureResource>()
    private val managedShapes = mutableListOf<ShapeResource>()
    private val managedPhysicsMats = mutableListOf<PhysicsMaterialResource>()
    private val ambientShapes = mutableListOf<ShapeResource>()
    private val ambientPhysicsMats = mutableListOf<PhysicsMaterialResource>()
    private val managedAnimControllers = mutableListOf<AnimationPlaybackController>()
    private val loadedConsoles = HashMap<PlatformType, Entity>()
    private var toysSpawned = false

    private val swatters = KotodamaSwatterState.createDefaultSwatters()
    private val activeRipples = ArrayList<ShockwaveRing>()
    private var sharedRippleMesh: MeshResource? = null

    private var draggedItem: ManagedZeroGItem? = null
    private val dragTracker = KotodamaDragTracker()

    data class FocusedPoolTagInfo(
        val title: String,
        val subtitle: String,
        val worldPos: Vec3,
        val isAmiibo: Boolean,
        val isMedia: Boolean = false,
        val isFavorited: Boolean = false,
        val gameId: String? = null,
    )

    data class FistFavoriteUiState(
        val gameId: String,
        val gameTitle: String,
        val currentlyFavorited: Boolean,
        val progress: Float,
    )

    private data class PreloadedMediaBundle(
        val shell: Entity? = null,
        val ps1Case: Entity? = null,
        val front: Bitmap? = null,
        val back: Bitmap? = null,
        val spine: Bitmap? = null,
        val label: Bitmap? = null,
        val favHeart: Entity? = null,
    )

    private val poolRebuildGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    private data class FavoriteBurstParticle(
        val entity: Entity,
        val material: UnlitMaterial?,
        var x: Float,
        var y: Float,
        var z: Float,
        val vx: Float,
        val vy: Float,
        val vz: Float,
        var elapsedSec: Float = 0f,
        val durationSec: Float = 0.78f,
    )

    var activeTotalBatches: Int = 1
        private set
    var gazedItemLabel: String? = null
        private set
    var gazedBodyId: String? = null
        private set
    var focusedTagInfo: FocusedPoolTagInfo? = null
        private set
    var fistFavoriteUiState: FistFavoriteUiState? = null
        private set
    var onToggleFavoriteByFist: ((RetroGame) -> Boolean)? = null
    var magneticPreviewActive: Boolean = false
        private set
    var magneticPreviewGameTitle: String? = null
        private set

    private var fistHoldSec: Float = 0f
    private var fistTargetGameId: String? = null
    private var fistLockedUntilOpen: Boolean = false
    private var sharedFavoriteStarMesh: MeshResource? = null
    private val activeFavoriteParticles = ArrayList<FavoriteBurstParticle>()

    private var systemHoveredBodyId: String? = null
    private var systemHoverTimestampMs: Long = 0L
    private val pendingEjectPosByGameId = mutableMapOf<String, Vec3>()
    private val pendingEjectAngleByGameId = mutableMapOf<String, Pair<Float, Float>>() // (yawDeg, pitchDeg)
    private val pendingEjectPosByConsole = mutableMapOf<PlatformType, Vec3>()
    private val pendingEjectPosByAmiiboId = mutableMapOf<String, Vec3>()
    private var activeTakeover: ActiveTakeoverAnim? = null
    private var handoffHoldEntity: Entity? = null
    private var handoffHoldRemainSec: Float = 0f
    private val activeEjectRises = ArrayList<ActiveEjectRise>()

    private data class CachedStagePool(
        val signature: String,
        val totalBatches: Int,
        val items: MutableList<ManagedZeroGItem>,
    )
    private val stagePoolCache = HashMap<ImmersiveStage, CachedStagePool>()
    private var currentPoolStage: ImmersiveStage? = null
    private var currentPoolSignature: String? = null

    private fun payloadStableKey(payload: PoolItemPayload): String = when (payload) {
        is PoolItemPayload.ConsoleItem -> "C:${payload.platform.name}"
        is PoolItemPayload.AmiiboItem -> "A:${payload.selection.id}"
        is PoolItemPayload.MediaItem -> "M:${payload.game.id}"
        is PoolItemPayload.AmbientToyItem -> "T:${payload.toyTitle}"
    }

    private data class ActiveEjectRise(
        val item: ManagedZeroGItem,
        val startPos: Vec3,
        val targetPos: Vec3,
        val startScale: Float,
        val targetScale: Float,
        var elapsedSec: Float = 0f,
        val durationSec: Float = 1.05f,
    )
    private var pendingTvFollowShift = Vec3()

    var onZeroGBounceChime: ((intensity: Float, pos: Vec3) -> Unit)? = null
    var onPlayGunSfx: ((com.yuha.picoretromuseum.audio.SfxKind, Vec3) -> Unit)? = null

    private val propIoScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate,
    )

    private val fingerGunSystem: FingerGunProjectileSystem by lazy {
        FingerGunProjectileSystem(
            rootEntity = rootEntity,
            onPlayGunSfx = { sfx, pos -> onPlayGunSfx?.invoke(sfx, pos) },
            onHitImpact = { pos, accentCyan ->
                spawnShockwaveRing(pos, intensity = 0.95f, accentCyan = accentCyan)
                triggerBounceChime(0.85f, pos)
            },
            onAttachPropGlb = { assetName, parent, scale, fallback ->
                propIoScope.launch {
                    val ent: Entity = runCatching {
                        withContext(Dispatchers.IO) { Entity.load("asset://models/$assetName") }
                    }.getOrNull() ?: return@launch
                    if (!rootEntity.valid || !parent.valid) {
                        runCatching { ent.destroy(true) }
                        return@launch
                    }
                    ent.components.set(TransformComponent(Vector3(), EulerAngles(), Vector3(scale, scale, scale)))
                    parent.addChild(ent)
                    fallback?.let { fb -> runCatching { fb.enabled = false } }
                }
            },
        )
    }

    private var simTimeSec = 0f
    private var lastDiagLogSec = -10f
    private var lastGlobalChimeMs = 0L

    init {
        runCatching {
            if (rootEntity.valid) {
                addEntity(rootEntity)
            }
        }
    }

    fun worldToRootLocal(worldPos: Vector3): Vector3 {
        if (!rootEntity.valid) return worldPos
        val converted = runCatching {
            rootEntity.convertPositionFrom(worldPos, null)
        }.getOrNull()
        return if (converted != null &&
            converted.x.isFinite() && converted.y.isFinite() && converted.z.isFinite()
        ) {
            converted
        } else {
            worldPos
        }
    }

    fun worldToRootLocalVec3(worldPos: Vec3): Vec3 {
        val v = worldToRootLocal(Vector3(worldPos.x, worldPos.y, worldPos.z))
        return Vec3(v.x, v.y, v.z)
    }

    fun worldDirectionToRootLocal(worldOrigin: Vec3, worldDir: Vec3): Vec3 {
        val p0 = worldToRootLocal(Vector3(worldOrigin.x, worldOrigin.y, worldOrigin.z))
        val p1 = worldToRootLocal(
            Vector3(worldOrigin.x + worldDir.x, worldOrigin.y + worldDir.y, worldOrigin.z + worldDir.z),
        )
        val dx = p1.x - p0.x
        val dy = p1.y - p0.y
        val dz = p1.z - p0.z
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
        return Vec3(dx / len, dy / len, dz / len)
    }

    fun convertPlanesToRootLocal(worldPlanes: List<RoomPlaneBound>): List<RoomPlaneBound> =
        worldPlanes.map { p ->
            RoomPlaneBound(
                center = worldToRootLocalVec3(p.center),
                normal = worldDirectionToRootLocal(p.center, p.normal),
                uAxis = worldDirectionToRootLocal(p.center, p.uAxis),
                vAxis = worldDirectionToRootLocal(p.center, p.vAxis),
                halfExtentU = p.halfExtentU,
                halfExtentV = p.halfExtentV,
                isSemanticFloor = p.isSemanticFloor,
                isHorizontalUpward = p.isHorizontalUpward,
            )
        }

    /** Queues a delayed smooth translation for ALL floating pool items & ambient toys when the TV moves. */
    fun queueDelayedTvFollowShift(delta: Vec3) {
        if (delta.x * delta.x + delta.y * delta.y + delta.z * delta.z < 1e-6f) return
        pendingTvFollowShift = Vec3(
            pendingTvFollowShift.x + delta.x,
            pendingTvFollowShift.y + delta.y,
            pendingTvFollowShift.z + delta.z,
        )
    }

    /** Ensures no floating console, Amiibo, cartridge, or decorative toy spawns occluded by the TV or Dock. */
    private fun pushClearOfTvAndDock(
        rawPos: Vec3,
        dockAnchor: Vec3?,
        stageAnchor: StageFloorAnchor,
        idx: Int,
    ): Vec3 {
        var px = rawPos.x
        var py = rawPos.y
        var pz = rawPos.z

        // 1. Keep clear of 3D TV body + front/back occlusion corridor
        tvItem?.state?.let { tv ->
            val tvPadW = tv.halfW * tv.currentScale + 0.34f
            val tvPadH = tv.halfH * tv.currentScale + 0.24f
            val dx = px - tv.x
            val dz = pz - tv.z
            val sideProj = dx * stageAnchor.rightXZ.x + dz * stageAnchor.rightXZ.z
            val fwdProj = dx * stageAnchor.forwardXZ.x + dz * stageAnchor.forwardXZ.z
            // Reject anywhere in front of, inside, or directly behind the TV screen corridor
            if (kotlin.math.abs(sideProj) < tvPadW && kotlin.math.abs(py - tv.y) < tvPadH && fwdProj > -0.85f && fwdProj < 0.75f) {
                val pushSign = if (sideProj >= 0f || (sideProj == 0f && idx % 2 == 0)) 1f else -1f
                val extraSide = (tvPadW + 0.14f) - kotlin.math.abs(sideProj)
                px += stageAnchor.rightXZ.x * pushSign * extraSide
                pz += stageAnchor.rightXZ.z * pushSign * extraSide
            }
        }

        // 2. Keep clear of Dual-Slot Dock pedestal (0.36m clearance radius)
        if (dockAnchor != null) {
            val ddx = px - dockAnchor.x
            val ddy = py - dockAnchor.y
            val ddz = pz - dockAnchor.z
            val dist = sqrt(ddx * ddx + ddy * ddy + ddz * ddz)
            if (dist < 0.38f) {
                py = (dockAnchor.y + 0.34f).coerceAtMost(stageAnchor.floorY + 1.82f)
                val sideSign = if (idx % 2 == 0) 1f else -1f
                px += stageAnchor.rightXZ.x * sideSign * 0.28f
                pz += stageAnchor.rightXZ.z * sideSign * 0.28f
            }
        }
        return Vec3(px, py, pz)
    }

    private fun computePoolSlotPose(
        idx: Int,
        dockAnchor: Vec3,
        stageAnchor: StageFloorAnchor,
    ): Pair<Vec3, Float> {
        if (currentPoolStage == ImmersiveStage.CARTRIDGE_GALAXY) {
            // Full 360-degree 3-layer golden-angle star-ring surrounding the user (TV & Dock hidden!)
            val angleDeg = (idx * 137.508f) % 360f
            val arc = Math.toRadians(angleDeg.toDouble()).toFloat()
            val layer = idx % 3
            val dist = 1.04f + ((idx / 3) % 4) * 0.20f
            val lateral = sin(arc) * dist
            val forwardDist = cos(arc) * dist
            val rawX = stageAnchor.headPos.x + stageAnchor.rightXZ.x * lateral + stageAnchor.forwardXZ.x * forwardDist
            val rawZ = stageAnchor.headPos.z + stageAnchor.rightXZ.z * lateral + stageAnchor.forwardXZ.z * forwardDist
            val layerOffY = when (layer) {
                0 -> -0.32f
                1 -> 0.04f
                else -> 0.38f
            }
            val staggerY = (((idx / 3) % 3) - 1) * 0.06f
            val rawY = (stageAnchor.headPos.y + layerOffY + staggerY)
                .coerceIn(stageAnchor.floorY + 0.45f, stageAnchor.floorY + 2.08f)
            val yawToUser = Math.toDegrees(
                kotlin.math.atan2(
                    (stageAnchor.headPos.x - rawX).toDouble(),
                    (stageAnchor.headPos.z - rawZ).toDouble(),
                ),
            ).toFloat()
            return Vec3(rawX, rawY, rawZ) to KotodamaZeroGSolver.normalizeDegrees(yawToUser)
        }
        // Dedicated symmetric left/right semicircular layout for SELECT_CONSOLE (7 consoles + 1 Galaxy Amiibo):
        // Left 4 (-36, -52, -68, -84 deg): FC, MD, GBC, GBA
        // Right 4 (+36, +52, +68, +84 deg): SFC, PS1, ARCADE (outer so it never occludes SFC/PS1), Galaxy Universe
        if (currentPoolStage == ImmersiveStage.SELECT_CONSOLE) {
            val slotSpec = when (idx) {
                0 -> Triple(-36f, 0.96f, 0.04f)   // FC (Left inner)
                1 -> Triple(+68f, 1.04f, -0.02f)  // ARCADE (Right outer so bulky cabinet never hides inner consoles)
                2 -> Triple(-52f, 1.02f, -0.10f)  // MD (Left mid-inner)
                3 -> Triple(+36f, 0.96f, 0.06f)   // SFC (Right inner)
                4 -> Triple(+52f, 1.02f, -0.08f)  // PS1 (Right mid-inner)
                5 -> Triple(-68f, 1.04f, 0.12f)   // GBC (Left mid-outer)
                6 -> Triple(-84f, 1.06f, -0.04f)  // GBA (Left outer)
                else -> Triple(+84f, 1.06f, 0.10f) // Galaxy Universe (Right outer)
            }
            val (angleDeg, dist, yOff) = slotSpec
            val arc = Math.toRadians(angleDeg.toDouble()).toFloat()
            val lateral = sin(arc) * dist
            val forwardDist = cos(arc) * dist
            val rawX = stageAnchor.headPos.x + stageAnchor.rightXZ.x * lateral + stageAnchor.forwardXZ.x * forwardDist
            val rawZ = stageAnchor.headPos.z + stageAnchor.rightXZ.z * lateral + stageAnchor.forwardXZ.z * forwardDist
            val eyeY = stageAnchor.headPos.y.coerceIn(stageAnchor.floorY + 0.65f, stageAnchor.floorY + 2.10f)
            // Lower all initial console heights by 30cm for comfortable chest/waist reach
            val rawY = (eyeY - 0.30f + yOff).coerceIn(stageAnchor.floorY + 0.36f, stageAnchor.floorY + 1.85f)
            val safePos = pushClearOfTvAndDock(Vec3(rawX, rawY, rawZ), dockAnchor, stageAnchor, idx)
            val yawDeg = KotodamaZeroGSolver.normalizeDegrees(stageAnchor.yawFacingUserDeg - angleDeg * 0.55f)
            return safePos to yawDeg
        }
        // Wide 180-degree front semicircle (-84 deg to +84 deg), cleanly avoiding the center TV & Dock!
        val sideSign = if (idx % 2 == 0) -1f else 1f
        val rankOnSide = idx / 2
        val angleDeg = sideSign * (34f + (rankOnSide % 5) * 12.5f).coerceAtMost(84f)
        val arc = Math.toRadians(angleDeg.toDouble()).toFloat()
        val dist = 0.88f + (rankOnSide % 3) * 0.26f
        val lateral = sin(arc) * dist
        val forwardDist = cos(arc) * dist
        val rawX = stageAnchor.headPos.x + stageAnchor.rightXZ.x * lateral + stageAnchor.forwardXZ.x * forwardDist
        val rawZ = stageAnchor.headPos.z + stageAnchor.rightXZ.z * lateral + stageAnchor.forwardXZ.z * forwardDist
        val eyeY = stageAnchor.headPos.y.coerceIn(stageAnchor.floorY + 0.65f, stageAnchor.floorY + 2.10f)
        val stagger01 = ((idx * 5) % 9) / 8f
        val rawY = (eyeY - 0.28f + stagger01 * 0.52f)
            .coerceIn(stageAnchor.floorY + 0.42f, stageAnchor.floorY + 2.05f)
        val safePos = pushClearOfTvAndDock(Vec3(rawX, rawY, rawZ), dockAnchor, stageAnchor, idx)
        val yawDeg = KotodamaZeroGSolver.normalizeDegrees(stageAnchor.yawFacingUserDeg - angleDeg * 0.55f)
        return safePos to yawDeg
    }

    private fun computeToySlotPose(
        idx: Int,
        total: Int,
        stageAnchor: StageFloorAnchor,
    ): Pair<Vec3, Float> {
        val safeTotal = total.coerceAtLeast(1)
        // Split decorative toys strictly onto LEFT (-42..-96 deg) and RIGHT (+42..+96 deg) wings so NONE spawn behind the TV!
        val sideSign = if (idx % 2 == 0) -1f else 1f
        val perSide = ((safeTotal + 1) / 2).coerceAtLeast(1)
        val rank = (idx / 2).coerceAtMost(perSide - 1)
        val frac = if (perSide > 1) rank.toFloat() / (perSide - 1).toFloat() else 0.5f
        val angleDeg = sideSign * (42f + frac * 54f)
        val arc = Math.toRadians(angleDeg.toDouble()).toFloat()
        val dist = 1.12f + (rank % 3) * 0.22f
        val lateral = sin(arc) * dist
        val forwardDist = cos(arc) * dist
        val rawX = stageAnchor.headPos.x + stageAnchor.forwardXZ.x * forwardDist + stageAnchor.rightXZ.x * lateral
        val rawZ = stageAnchor.headPos.z + stageAnchor.forwardXZ.z * forwardDist + stageAnchor.rightXZ.z * lateral
        val eyeY = stageAnchor.headPos.y.coerceIn(stageAnchor.floorY + 0.65f, stageAnchor.floorY + 2.10f)
        val rawY = (eyeY - 0.24f + (idx % 5) * 0.15f)
            .coerceIn(stageAnchor.floorY + 0.45f, stageAnchor.floorY + 2.15f)
        val safePos = pushClearOfTvAndDock(Vec3(rawX, rawY, rawZ), null, stageAnchor, idx)
        return safePos to KotodamaZeroGSolver.normalizeDegrees(stageAnchor.yawFacingUserDeg - angleDeg * 0.45f)
    }

    fun reanchorPoolItems(dockAnchor: Vec3, stageAnchor: StageFloorAnchor) {
        poolItems.forEachIndexed { idx, item ->
            if (!item.state.isDragged) {
                val (pos, yawDeg) = computePoolSlotPose(idx, dockAnchor, stageAnchor)
                item.homePos = pos
                item.homeYawDeg = yawDeg
                item.state.x = pos.x
                item.state.y = pos.y
                item.state.z = pos.z
                item.state.vx = 0f
                item.state.vy = 0f
                item.state.vz = 0f
                item.state.yawDeg = yawDeg
                item.syncPoolTransform()
            }
        }
        ambientToys.forEachIndexed { idx, toy ->
            if (!toy.state.isDragged) {
                val (pos, yawDeg) = computeToySlotPose(idx, ambientToys.size, stageAnchor)
                toy.homePos = pos
                toy.homeYawDeg = yawDeg
                toy.state.x = pos.x
                toy.state.y = pos.y
                toy.state.z = pos.z
                toy.state.vx = 0f
                toy.state.vy = 0f
                toy.state.vz = 0f
                toy.state.yawDeg = yawDeg
                toy.syncPoolTransform()
            }
        }
    }

    fun bindTvEntity(
        tvRoot: Entity,
        initialPos: Vec3,
        skin: TvSkinStyle,
        scale: Float,
        headPos: Vec3,
        ignoredUiSubtree: Entity? = null,
    ) {
        ignoredTvUiSubtree = ignoredUiSubtree
        val viewerYaw = (atan2((headPos.x - initialPos.x).toDouble(), (headPos.z - initialPos.z).toDouble()) * 180.0 / PI).toFloat()
        val state = KotodamaZeroGBodyState(
            id = "tv_root",
            isTv = true,
            mass = 4.5f,
            halfW = skin.widthMeters * 0.5f,
            halfH = skin.heightMeters * 0.5f,
            halfD = skin.depthMeters * 0.5f,
            x = initialPos.x,
            y = initialPos.y,
            z = initialPos.z,
            yawDeg = viewerYaw,
            baseScale = 1f,
            userScale = scale,
            currentScale = scale,
        )
        val item = ManagedZeroGItem(
            label = skin.displayName,
            payload = null,
            entity = tvRoot,
            state = state,
        )
        tvItem = item
        entityIdToItem[tvRoot.id] = item
    }

    fun bindDockEntity(
        dockRoot: Entity,
        initialPos: Vec3,
        initialYawDeg: Float,
    ) {
        val state = KotodamaZeroGBodyState(
            id = "dock_root",
            isTv = true, // Heavy spatial fixture: identical 90fps drag, head-facing yaw, zero drift, full 3D OBB collisions!
            mass = 3.5f,
            halfW = 0.235f,
            halfH = 0.065f,
            halfD = 0.130f,
            x = initialPos.x,
            y = initialPos.y,
            z = initialPos.z,
            yawDeg = initialYawDeg,
            baseScale = 1f,
            userScale = 1f,
            currentScale = 1f,
        )
        val item = ManagedZeroGItem(
            label = "双槽底座",
            payload = null,
            entity = dockRoot,
            state = state,
        )
        dockItem = item
        entityIdToItem[dockRoot.id] = item
    }

    fun syncDockPoseFromExternal(pos: Vec3, yawDeg: Float) {
        val dk = dockItem ?: return
        if (draggedItem === dk) return
        val s = dk.state
        s.x = pos.x
        s.y = pos.y
        s.z = pos.z
        s.yawDeg = yawDeg
        s.vx = 0f; s.vy = 0f; s.vz = 0f
        s.pitchDeg = 0f; s.rollDeg = 0f
        s.angVelPitch = 0f; s.angVelYaw = 0f; s.angVelRoll = 0f
    }

    fun currentDockBodyState(): KotodamaZeroGBodyState? = dockItem?.state

    fun isDraggingDock(): Boolean = draggedItem != null && draggedItem === dockItem

    fun updateTvDimensions(skin: TvSkinStyle, scale: Float) {
        val tv = tvItem ?: return
        tv.state.halfW = skin.widthMeters * 0.5f
        tv.state.halfH = skin.heightMeters * 0.5f
        tv.state.halfD = skin.depthMeters * 0.5f
        tv.state.userScale = scale
    }

    fun resetTvPose(pos: Vec3, headPos: Vec3) {
        val tv = tvItem ?: return
        val s = tv.state
        s.x = pos.x
        s.y = pos.y
        s.z = pos.z
        s.vx = 0f
        s.vy = 0f
        s.vz = 0f
        s.angVelPitch = 0f
        s.angVelYaw = 0f
        s.angVelRoll = 0f
        s.pitchDeg = 0f
        s.rollDeg = 0f
        s.yawDeg = (atan2((headPos.x - pos.x).toDouble(), (headPos.z - pos.z).toDouble()) * 180.0 / PI).toFloat()
        s.isDragged = false
        if (draggedItem === tv) {
            draggedItem = null
        }
    }

    fun currentTvBodyState(): KotodamaZeroGBodyState? = tvItem?.state

    fun activeDraggedPayload(): PoolItemPayload? = draggedItem?.payload

    fun isDraggingTv(): Boolean = draggedItem != null && draggedItem === tvItem

    fun isDraggingAmbientToy(): Boolean = draggedItem?.payload is PoolItemPayload.AmbientToyItem

    fun scaleDraggedAmbientToy(factor: Float) {
        val toy = draggedItem ?: return
        if (toy.payload !is PoolItemPayload.AmbientToyItem) return
        toy.state.userScale = (toy.state.userScale * factor).coerceIn(0.45f, 3.2f)
        toy.state.currentScale = toy.state.baseScale * toy.state.userScale
        toy.syncPoolTransform()
    }

    fun setPoolVisible(visible: Boolean) {
        if (rootEntity.enabled != visible) {
            rootEntity.enabled = visible
        }
    }

    fun setAmbientToysVisible(visible: Boolean) {
        for (toy in ambientToys) {
            toy.applyVisible(visible)
        }
    }

    /**
     * Animates the 3D TV and every spawned zero-G console/item swooping outward through
     * the open museum doorway along staggered curved arcs directly into their resting poses.
     */
    fun applySplashFlyoutLerp(
        elapsedSec: Float,
        portalOrigin: Vec3,
        forwardXZ: Vec3,
        rightXZ: Vec3,
        tvTargetPos: Vec3,
        tvTargetYawDeg: Float,
        tvTargetScale: Float,
    ) {
        val hwStart = SplashGateMath.HARDWARE_FLYOUT_START_SEC
        val hwEnd = SplashGateMath.HARDWARE_FLYOUT_END_SEC
        val hwDur = (hwEnd - hwStart).coerceAtLeast(0.4f)

        tvItem?.let { tv ->
            val tvT = ((elapsedSec - hwStart) / (hwDur * 0.85f)).coerceIn(0f, 1f)
            val tvPos = SplashGateMath.sampleFlyoutArc(
                start = Vec3(
                    portalOrigin.x + forwardXZ.x * 0.35f,
                    portalOrigin.y + 0.05f,
                    portalOrigin.z + forwardXZ.z * 0.35f,
                ),
                target = tvTargetPos,
                arcLiftY = 0.24f,
                arcSideOffset = Vec3(0f, 0f, 0f),
                progress01 = tvT,
            )
            val sEased = SplashGateMath.easeOutCubic(tvT)
            tv.state.x = tvPos.x
            tv.state.y = tvPos.y
            tv.state.z = tvPos.z
            tv.state.vx = 0f
            tv.state.vy = 0f
            tv.state.vz = 0f
            tv.state.pitchDeg = (1f - sEased) * -10f
            tv.state.rollDeg = (1f - sEased) * 6f
            tv.state.yawDeg = tvTargetYawDeg + (1f - sEased) * 28f
            tv.state.userScale = (0.16f + 0.84f * sEased) * tvTargetScale
            tv.state.currentScale = tv.state.userScale
        }

        val count = poolItems.size.coerceAtLeast(1)
        poolItems.forEachIndexed { idx, item ->
            val delay = hwStart + (idx.toFloat() / count.toFloat()) * 0.42f
            val itemDur = (hwEnd - delay).coerceAtLeast(0.55f)
            val rawT = ((elapsedSec - delay) / itemDur).coerceIn(0f, 1f)
            if (elapsedSec < delay) {
                item.applyVisible(false)
                return@forEachIndexed
            }
            item.applyVisible(true)
            val norm = (idx.toFloat() / (count - 1).coerceAtLeast(1)) * 2f - 1f
            val sideCurve = Vec3(
                x = rightXZ.x * norm * 0.42f,
                y = 0f,
                z = rightXZ.z * norm * 0.42f,
            )
            val pos = SplashGateMath.sampleFlyoutArc(
                start = Vec3(
                    portalOrigin.x + rightXZ.x * (norm * 0.26f) + forwardXZ.x * 0.25f,
                    portalOrigin.y + ((idx % 3) - 1) * 0.14f,
                    portalOrigin.z + rightXZ.z * (norm * 0.26f) + forwardXZ.z * 0.25f,
                ),
                target = item.homePos,
                arcLiftY = 0.24f + (idx % 3) * 0.10f,
                arcSideOffset = sideCurve,
                progress01 = rawT,
            )
            val sEased = SplashGateMath.easeOutCubic(rawT)
            val s = item.state
            s.x = pos.x
            s.y = pos.y
            s.z = pos.z
            s.vx = 0f
            s.vy = 0f
            s.vz = 0f
            s.pitchDeg = (1f - sEased) * 18f
            s.rollDeg = (1f - sEased) * (if (idx % 2 == 0) 22f else -22f)
            s.yawDeg = item.homeYawDeg + (1f - sEased) * (if (idx % 2 == 0) 320f else -320f)
            s.currentScale = (0.14f + 0.86f * sEased) * s.baseScale
            item.syncPoolTransform()
        }

        // Also animate all 12 persistent 3D game toys flying out cleanly — and staying touchable afterwards!
        val toyCount = ambientToys.size.coerceAtLeast(1)
        ambientToys.forEachIndexed { idx, toy ->
            val delay = hwStart + 0.04f + (idx.toFloat() / toyCount.toFloat()) * 0.40f
            val itemDur = (hwEnd - delay).coerceAtLeast(0.55f)
            val rawT = ((elapsedSec - delay) / itemDur).coerceIn(0f, 1f)
            if (elapsedSec < delay) {
                toy.applyVisible(false)
                return@forEachIndexed
            }
            toy.applyVisible(true)
            val norm = (idx.toFloat() / (toyCount - 1).coerceAtLeast(1)) * 2f - 1f
            val tier = (idx % 3) - 1
            val sideCurve = Vec3(
                x = rightXZ.x * norm * 0.48f,
                y = 0f,
                z = rightXZ.z * norm * 0.48f,
            )
            val pos = SplashGateMath.sampleFlyoutArc(
                start = Vec3(
                    portalOrigin.x + rightXZ.x * (norm * 0.24f) + forwardXZ.x * 0.20f,
                    portalOrigin.y + tier * 0.14f,
                    portalOrigin.z + rightXZ.z * (norm * 0.24f) + forwardXZ.z * 0.20f,
                ),
                target = toy.homePos,
                arcLiftY = 0.28f + (idx % 3) * 0.12f,
                arcSideOffset = sideCurve,
                progress01 = rawT,
            )
            val sEased = SplashGateMath.easeOutCubic(rawT)
            val s = toy.state
            s.x = pos.x
            s.y = pos.y
            s.z = pos.z
            s.vx = 0f
            s.vy = 0f
            s.vz = 0f
            s.pitchDeg = (1f - sEased) * 20f
            s.rollDeg = (1f - sEased) * (if (idx % 2 == 0) 24f else -24f)
            s.yawDeg = toy.homeYawDeg + (1f - sEased) * (if (idx % 2 == 0) 360f else -360f)
            s.currentScale = (0.16f + 0.84f * sEased) * s.baseScale
            toy.syncPoolTransform()
        }
    }

    suspend fun spawnAmbientGameToys(stageAnchor: StageFloorAnchor = StageFloorAnchor()) {
        if (toysSpawned) return
        toysSpawned = true
        val specs = listOf(
            "prop_retro_coin.glb" to "🪙 像素金币",
            "prop_retro_mushroom_1up.glb" to "🍄 1UP 蘑菇",
            "prop_retro_star.glb" to "🌟 无敌星星",
            "prop_retro_ring.glb" to "💍 音速金环",
            "prop_retro_heart.glb" to "❤️ 像素红心",
            "prop_retro_capsule.glb" to "🔴 精灵球",
            "prop_tetris_t.glb" to "🟪 俄罗斯方块 T",
            "prop_tetris_l.glb" to "🟧 俄罗斯方块 L",
            "prop_tetris_i.glb" to "🟦 俄罗斯方块 I",
            "prop_tetris_z.glb" to "🟥 俄罗斯方块 Z",
            "prop_fig_piranha_pipe.glb" to "🌿 食人花水管",
            "prop_fig_fire_flower.glb" to "🔥 火焰花",
            "prop_fig_yoshi.glb" to "🦖 耀西",
            "prop_fig_kirby_star.glb" to "⭐ 卡比乘星",
            "prop_fig_mario_kart.glb" to "🏎️ 马里奥赛车",
            "prop_fig_pac_ghost.glb" to "👻 吃豆人幽灵",
            "prop_fig_sonic_shoes.glb" to "👟 索尼克跑鞋",
            "prop_fig_chocobo.glb" to "🐤 陆行鸟",
            "prop_fig_samus_helmet.glb" to "🪖 萨姆斯头盔",
            "prop_fig_minish_cap.glb" to "🧢 塞尔达缩小帽",
            "prop_fig_megaman_head.glb" to "🤖 洛克人头盔",
            "prop_fig_tiki_mask.glb" to "🎭 阿库阿库面具",
            "prop_fig_golden_djinn.glb" to "✨ 黄金太阳精灵",
            "prop_fig_chibi_tank.glb" to "🪖 高级战争坦克",
        )
        val loaded = withContext(Dispatchers.IO) {
            specs.mapIndexed { idx, (asset, label) ->
                val ent = runCatching { Entity.load("asset://models/$asset") }.getOrNull()
                Triple(idx, label, ent)
            }
        }
        loaded.forEach { (idx, label, entOpt) ->
            val prop = entOpt ?: return@forEach
            val (pos, yawDeg) = computeToySlotPose(idx, specs.size, stageAnchor)
            val isKart = specs[idx].first == "prop_fig_mario_kart.glb"
            val toyScale = if (isKart) 1.28f * 3.0f else 1.28f
            val wrapper = Entity().apply {
                setName("space1up_ambient_toy_$idx")
                components.set(
                    TransformComponent(
                        Vector3(pos.x, pos.y, pos.z),
                        EulerAngles(4f, yawDeg, 0f),
                        Vector3(toyScale, toyScale, toyScale),
                    ),
                )
            }
            wrapper.addChild(prop)
            val mat = PhysicsMaterialResource(0.25f, 0.25f, 0.72f)
            val shape = ShapeResource.createBox(Vector3(0.18f, 0.18f, 0.18f))
            ambientPhysicsMats.add(mat)
            ambientShapes.add(shape)
            wrapper.components.set(CollisionComponent(listOf(shape), mat))
            wrapper.components.set(InteractableComponent())
            rootEntity.addChild(wrapper)

            val state = KotodamaZeroGBodyState(
                id = "ambient_toy_$idx",
                isTv = false,
                mass = 0.75f,
                halfW = 0.072f,
                halfH = 0.072f,
                halfD = 0.072f,
                x = pos.x,
                y = pos.y,
                z = pos.z,
                vx = ((idx % 3) - 1) * 0.022f,
                vy = ((idx % 2) * 2 - 1) * 0.018f,
                vz = -0.015f,
                pitchDeg = ((idx % 3) - 1) * 4f,
                yawDeg = yawDeg,
                rollDeg = ((idx % 5) - 2) * 4f,
                angVelPitch = ((idx % 3) - 1) * 7.5f,
                angVelYaw = ((idx % 2) * 2 - 1) * 14.0f,
                angVelRoll = ((idx % 5) - 2) * 5.0f,
                baseScale = toyScale,
                userScale = 1f,
                currentScale = toyScale,
                bobPhase = idx * 0.55f,
            )
            val item = ManagedZeroGItem(
                label = label,
                payload = PoolItemPayload.AmbientToyItem(label),
                entity = wrapper,
                state = state,
                homePos = pos,
                homeYawDeg = yawDeg,
            )
            item.applyVisible(true)
            ambientToys.add(item)
            registerEntityHierarchy(wrapper, item)
        }
    }

    suspend fun preloadSharedAssets() {
        withContext(Dispatchers.IO) {
            PlatformType.chronologicalBays.forEach { platform ->
                runCatching { Entity.load("asset://models/${platform.name.lowercase()}.glb") }
                    .onSuccess { consoleEnt ->
                        if (platform == PlatformType.PS1) {
                            val lidEnt = runCatching { Entity.load("asset://models/ps1_lid_opaque.glb") }.getOrNull()
                            if (lidEnt != null) {
                                withContext(Dispatchers.Main) {
                                    lidEnt.components.set(
                                        TransformComponent(
                                            Vector3(-0.0001f, 0.0266f, -0.0503f),
                                            EulerAngles(0f, 0f, 0f),
                                            Vector3(1f, 1f, 1f),
                                        ),
                                    )
                                    consoleEnt.addChild(lidEnt)
                                }
                            }
                        }
                        loadedConsoles[platform] = consoleEnt
                    }
            }
        }
    }

    suspend fun rebuildPoolForStage(
        stage: ImmersiveStage,
        dockedConsole: PlatformType?,
        payloads: List<PoolItemPayload>,
        batchIndex: Int,
        batchLimit: Int,
        dockAnchor: Vec3,
        stageAnchor: StageFloorAnchor = StageFloorAnchor(),
    ) {
        activeTakeover = null
        val myGen = poolRebuildGeneration.incrementAndGet()
        if (draggedItem != tvItem && draggedItem != dockItem) {
            draggedItem = null
        }

        // Preserve outgoing stage pool in RAM (hidden via enabled=false) when moving to a DIFFERENT stage
        // so ejecting a cartridge / Amiibo / console restores the previous stage in 0ms!
        val prevStage = currentPoolStage
        val prevSig = currentPoolSignature
        if (prevStage != null && prevSig != null && prevStage != ImmersiveStage.PLAYING && prevStage != stage && poolItems.isNotEmpty()) {
            stagePoolCache.remove(prevStage)?.let { stale -> destroyPoolItemList(stale.items) }
            val saved = ArrayList<ManagedZeroGItem>(poolItems.size)
            poolItems.forEach { item ->
                item.applyVisible(false)
                unregisterEntityHierarchy(item.entity)
                saved.add(item)
            }
            stagePoolCache[prevStage] = CachedStagePool(prevSig, activeTotalBatches, saved)
            poolItems.clear()
            entityIdToItem.clear()
            tvItem?.let { entityIdToItem[it.entity.id] = it }
            dockItem?.let { entityIdToItem[it.entity.id] = it }
            ambientToys.forEach { toy -> registerEntityHierarchy(toy.entity, toy) }
        } else {
            // Same-stage page turn or empty: destroy previous page entities to keep memory lean
            destroyPoolItemList(poolItems)
            poolItems.clear()
            entityIdToItem.clear()
            tvItem?.let { entityIdToItem[it.entity.id] = it }
            dockItem?.let { entityIdToItem[it.entity.id] = it }
            ambientToys.forEach { toy -> registerEntityHierarchy(toy.entity, toy) }
        }

        if (stage == ImmersiveStage.PLAYING) {
            currentPoolStage = stage
            currentPoolSignature = "PLAYING"
            activeTotalBatches = 1
            magneticPreviewActive = false
            magneticPreviewGameTitle = null
            return
        }

        val effectiveMaxLimit = if (stage == ImmersiveStage.CARTRIDGE_GALAXY) {
            RedesignConstants.GALLERY_UNIVERSE_BATCH_LIMIT
        } else {
            RedesignConstants.MAX_ZERO_G_BATCH_LIMIT
        }
        val effectiveBatchLimit = if (stage == ImmersiveStage.CARTRIDGE_GALAXY) {
            RedesignConstants.GALLERY_UNIVERSE_BATCH_LIMIT
        } else {
            batchLimit
        }
        // Treat the dedicated 🌌 全景卡带宇宙 Amiibo as an EXTRA pinned item on SELECT_CONSOLE and SELECT_AMIIBO Page 1
        // so it NEVER consumes or shifts the normal per-page Amiibo / Console display limit!
        val pinnedGalaxyExtra = if (stage == ImmersiveStage.SELECT_CONSOLE || stage == ImmersiveStage.SELECT_AMIIBO) {
            payloads.firstOrNull { it is PoolItemPayload.AmiiboItem && it.selection.id == "galaxy_universe" }
        } else {
            null
        }
        val basePayloads = if (pinnedGalaxyExtra != null) {
            payloads.filterNot { it === pinnedGalaxyExtra }
        } else {
            payloads
        }
        val (baseSliced, totalBatches) = ZeroGBatchHelper.sliceBatch(basePayloads, batchIndex, effectiveBatchLimit, effectiveMaxLimit)
        val sliced = if (pinnedGalaxyExtra != null && batchIndex == 0) {
            baseSliced + pinnedGalaxyExtra
        } else {
            baseSliced
        }
        activeTotalBatches = totalBatches
        val sig = "$stage|${dockedConsole?.name}|$batchIndex|$effectiveBatchLimit|" +
            sliced.joinToString(",") { payloadStableKey(it) }
        currentPoolStage = stage
        currentPoolSignature = sig

        // Fast-path: restore cached stage pool INSTANTLY (0ms!), only loading the 1 ejected item if it was consumed!
        val cached = stagePoolCache[stage]
        if (cached != null && cached.signature == sig) {
            stagePoolCache.remove(stage)
            val cachedByKey = HashMap<String, ManagedZeroGItem>(cached.items.size)
            cached.items.forEach { item ->
                val p = item.payload ?: return@forEach
                cachedByKey[payloadStableKey(p)] = item
            }

            // Identify any missing item (typically just the 1 item that was inserted & ejected back)
            val missingEntries = mutableListOf<Pair<Int, PoolItemPayload>>()
            sliced.forEachIndexed { idx, payload ->
                val key = payloadStableKey(payload)
                val existing = cachedByKey.remove(key)
                if (existing != null) {
                    existing.state.alive = true
                    if (payload is PoolItemPayload.MediaItem) {
                        val ejPos = pendingEjectPosByGameId.remove(payload.game.id)
                        val ejAng = pendingEjectAngleByGameId.remove(payload.game.id)
                        if (ejPos != null) {
                            existing.state.x = ejPos.x
                            existing.state.y = ejPos.y
                            existing.state.z = ejPos.z
                            existing.state.vx = 0f; existing.state.vy = 0f; existing.state.vz = 0f
                            existing.state.angVelPitch = 0f; existing.state.angVelYaw = 0f; existing.state.angVelRoll = 0f
                            if (ejAng != null) {
                                val pitchComp = if (payload.game.platform in RETAIL_BOX_PLATFORMS) 0f else 6f
                                existing.state.yawDeg = ejAng.first
                                existing.state.pitchDeg = ejAng.second + pitchComp
                                existing.state.rollDeg = 0f
                            }
                            existing.state.currentScale = existing.state.baseScale
                            existing.boxSubEntity?.enabled = true
                        }
                    }
                    existing.applyVisible(true)
                    existing.syncPoolTransform()
                    poolItems.add(existing)
                    registerEntityHierarchy(existing.entity, existing)
                } else {
                    missingEntries.add(idx to payload)
                }
            }
            if (cachedByKey.isNotEmpty()) {
                destroyPoolItemList(cachedByKey.values.toList())
            }
            if (missingEntries.isEmpty()) {
                return
            }

            // Load ONLY the 1 missing ejected item (takes ~20ms instead of reloading all 12!)
            val (missMedia, missAmiibo) = withContext(Dispatchers.IO) {
                val mediaMap = HashMap<Int, Entity>()
                val amiiboMap = HashMap<Int, Entity>()
                missingEntries.forEach { (idx, payload) ->
                    when (payload) {
                        is PoolItemPayload.MediaItem -> {
                            val spec = mediaMountSpecFor(payload.game.platform, isPortraitFcLabel(payload.game))
                            runCatching { Entity.load("asset://models/${spec.assetFile}") }
                                .onSuccess { mediaMap[idx] = it }
                        }
                        is PoolItemPayload.AmiiboItem -> {
                            val theme = payload.selection.dioramaTheme
                            if (theme != null) {
                                runCatching { Entity.load("asset://models/${BundledGlbCatalog.dioramaGlbName(theme)}") }
                                    .onSuccess { amiiboMap[idx] = it }
                            }
                        }
                        else -> Unit
                    }
                }
                mediaMap to amiiboMap
            }
            missingEntries.forEach { (idx, payload) ->
                mountSinglePoolPayload(
                    idx = idx,
                    payload = payload,
                    dockAnchor = dockAnchor,
                    stageAnchor = stageAnchor,
                    preloadedMediaShell = missMedia[idx],
                    preloadedAmiibo = missAmiibo[idx],
                )
            }
            return
        } else if (cached != null) {
            // Different console/Amiibo/page for this stage -> discard stale cache to keep RAM lean
            stagePoolCache.remove(stage)?.let { stale -> destroyPoolItemList(stale.items) }
        }

        // Fast concurrent chunked streaming: decode GLBs + WebP bitmaps in parallel on Dispatchers.IO
        // In 50-item Galaxy Mode, stream 6 items per wave so the first wave appears in ~0.3s with ZERO freeze!
        val isGalaxyStream = stage == ImmersiveStage.CARTRIDGE_GALAXY
        val chunkSize = if (isGalaxyStream) 6 else sliced.size.coerceAtLeast(1)
        val sampleSize = if (isGalaxyStream) 2 else 1
        val indexedAll = sliced.mapIndexed { idx, payload -> idx to payload }

        for (chunk in indexedAll.chunked(chunkSize)) {
            if (poolRebuildGeneration.get() != myGen) return
            val loadedChunk = withContext(Dispatchers.IO) {
                coroutineScope {
                    chunk.map { (idx, payload) ->
                        async {
                            when (payload) {
                                is PoolItemPayload.MediaItem -> {
                                    val g = payload.game
                                    val spec = mediaMountSpecFor(g.platform, isPortraitFcLabel(g))
                                    val shell = runCatching { Entity.load("asset://models/${spec.assetFile}") }.getOrNull()
                                    val ps1Case = if (g.platform == PlatformType.PS1) {
                                        runCatching { Entity.load("asset://models/case_ps1_jewel.glb") }.getOrNull()
                                    } else {
                                        null
                                    }
                                    val front = loadCoverBitmap(g, "_front", sampleSize)
                                    val back = if (g.platform == PlatformType.PS1 || g.platform in RETAIL_BOX_PLATFORMS) {
                                        loadCoverBitmap(g, "_back", sampleSize.coerceAtLeast(2))
                                    } else {
                                        null
                                    }
                                    val spine = if (g.platform == PlatformType.PS1 || g.platform in RETAIL_BOX_PLATFORMS) {
                                        loadCoverBitmap(g, "_spine", sampleSize.coerceAtLeast(2))
                                    } else {
                                        null
                                    }
                                    val label = loadCoverBitmap(g, "_label", sampleSize)
                                    val heart = runCatching { Entity.load("asset://models/fav_heart_3d.glb") }.getOrNull()
                                    Triple(idx, payload, PreloadedMediaBundle(shell, ps1Case, front, back, spine, label, heart) to (null as Entity?))
                                }
                                is PoolItemPayload.AmiiboItem -> {
                                    val theme = payload.selection.dioramaTheme
                                    val amiibo = if (theme != null) {
                                        runCatching { Entity.load("asset://models/${BundledGlbCatalog.dioramaGlbName(theme)}") }.getOrNull()
                                    } else {
                                        null
                                    }
                                    Triple(idx, payload, (null as PreloadedMediaBundle?) to amiibo)
                                }
                                else -> Triple(idx, payload, (null as PreloadedMediaBundle?) to (null as Entity?))
                            }
                        }
                    }.awaitAll()
                }
            }
            if (poolRebuildGeneration.get() != myGen) {
                loadedChunk.forEach { (_, _, pair) ->
                    runCatching { pair.first?.shell?.destroy(true) }
                    runCatching { pair.first?.ps1Case?.destroy(true) }
                    runCatching { pair.first?.favHeart?.destroy(true) }
                    runCatching { pair.second?.destroy(true) }
                }
                return
            }
            for ((idx, payload, pair) in loadedChunk) {
                mountSinglePoolPayload(
                    idx = idx,
                    payload = payload,
                    dockAnchor = dockAnchor,
                    stageAnchor = stageAnchor,
                    preloadedMediaShell = pair.first?.shell,
                    preloadedAmiibo = pair.second,
                    preloadedMediaBundle = pair.first,
                )
            }
            if (isGalaxyStream) {
                yield()
            }
        }
    }

    private fun mountSinglePoolPayload(
        idx: Int,
        payload: PoolItemPayload,
        dockAnchor: Vec3,
        stageAnchor: StageFloorAnchor,
        preloadedMediaShell: Entity?,
        preloadedAmiibo: Entity?,
        preloadedMediaBundle: PreloadedMediaBundle? = null,
    ) {
            val (slotPos, yawDeg) = computePoolSlotPose(idx, dockAnchor, stageAnchor)
            val px = slotPos.x
            val py = slotPos.y
            val pz = slotPos.z

            val visual = buildVisualForPayload(
                payload = payload,
                idx = idx,
                preloadedMediaShell = preloadedMediaShell,
                preloadedAmiibo = preloadedAmiibo,
                preloadedMediaBundle = preloadedMediaBundle,
            )
            val wrapper = Entity().apply {
                setName("space1up_pool_${visual.id}_$idx")
            }
            wrapper.addChild(visual.entity)

            val ejectPos = when (payload) {
                is PoolItemPayload.MediaItem -> pendingEjectPosByGameId.remove(payload.game.id)
                is PoolItemPayload.ConsoleItem -> pendingEjectPosByConsole.remove(payload.platform)
                is PoolItemPayload.AmiiboItem -> pendingEjectPosByAmiiboId.remove(payload.selection.id)
                else -> null
            }
            val ejectAngle = if (payload is PoolItemPayload.MediaItem) {
                pendingEjectAngleByGameId.remove(payload.game.id)
            } else {
                null
            }
            val isSeamlessMediaHandoff = ejectPos != null && payload is PoolItemPayload.MediaItem && payload.game.platform != PlatformType.PS1
            val pitchComp = if (isSeamlessMediaHandoff && payload is PoolItemPayload.MediaItem && payload.game.platform !in RETAIL_BOX_PLATFORMS) 6f else 0f
            val initYawDeg = if (isSeamlessMediaHandoff && ejectAngle != null) ejectAngle.first else yawDeg
            val initPitchDeg = if (isSeamlessMediaHandoff && ejectAngle != null) ejectAngle.second + pitchComp else ((idx % 3) - 1) * 3f
            val initRollDeg = if (isSeamlessMediaHandoff) 0f else ((idx % 5) - 2) * 3f
            val spawnX = ejectPos?.x ?: px
            val spawnY = ejectPos?.y ?: py
            val spawnZ = ejectPos?.z ?: pz
            val startScale = if (isSeamlessMediaHandoff) visual.scale else if (ejectPos != null) visual.scale else visual.scale * 0.06f
            val tc = TransformComponent(
                Vector3(spawnX, spawnY, spawnZ),
                EulerAngles(initPitchDeg, initYawDeg, initRollDeg),
                Vector3(startScale, startScale, startScale),
            )
            wrapper.components.set(tc)

            val mat = PhysicsMaterialResource(0.2f, 0.2f, 0.65f)
            managedPhysicsMats.add(mat)
            val shape = ShapeResource.createBox(
                Vector3(
                    max(visual.halfW * 2.5f, 0.18f),
                    max(visual.halfH * 2.5f, 0.16f),
                    max(visual.halfD * 2.6f, 0.16f),
                ),
            )
            managedShapes.add(shape)
            wrapper.components.set(CollisionComponent(listOf(shape), mat))
            wrapper.components.set(InteractableComponent())
            rootEntity.addChild(wrapper)

            val effectiveScale = if (payload is PoolItemPayload.AmiiboItem) visual.scale * 1.5f else visual.scale
            val state = KotodamaZeroGBodyState(
                id = visual.id,
                isTv = false,
                mass = 1.0f,
                halfW = visual.halfW,
                halfH = visual.halfH,
                halfD = visual.halfD,
                x = spawnX,
                y = spawnY,
                z = spawnZ,
                vx = if (ejectPos != null) 0f else ((idx % 3) - 1) * 0.025f,
                vy = if (isSeamlessMediaHandoff) 0f else if (ejectPos != null) 0.03f else ((idx % 2) * 2 - 1) * 0.020f,
                vz = if (ejectPos != null) 0f else -0.02f,
                pitchDeg = initPitchDeg,
                yawDeg = initYawDeg,
                rollDeg = initRollDeg,
                angVelPitch = if (isSeamlessMediaHandoff) 0f else ((idx % 3) - 1) * 4.5f,
                angVelYaw = if (isSeamlessMediaHandoff) 0f else ((idx % 2) * 2 - 1) * 6.0f,
                angVelRoll = if (isSeamlessMediaHandoff) 0f else ((idx % 5) - 2) * 3.5f,
                baseScale = effectiveScale,
                userScale = 1f,
                currentScale = if (isSeamlessMediaHandoff) effectiveScale else if (ejectPos != null) effectiveScale * (if (payload is PoolItemPayload.AmiiboItem) 0.48f else 0.72f) else effectiveScale * 0.06f,
                bobPhase = idx * 0.65f,
            )

            val item = ManagedZeroGItem(
                label = visual.label,
                payload = payload,
                entity = wrapper,
                state = state,
                homePos = Vec3(px, py, pz),
                homeYawDeg = yawDeg,
                boxSubEntity = visual.boxSubEntity,
                cartSubEntity = visual.cartSubEntity,
            ).apply {
                if (payload is PoolItemPayload.MediaItem) {
                    isFavorited = payload.game.isFavorite
                    val heartEnt = createFavoriteHeartBadgeEntity(visual.halfH + 0.026f, preloadedMediaBundle?.favHeart)
                    heartEnt.enabled = isFavorited
                    wrapper.addChild(heartEnt)
                    favoriteStarEntity = heartEnt
                }
                if (ejectPos == null) {
                    spawnElapsedSec = 0f
                    spawnDelaySec = if (currentPoolStage == ImmersiveStage.CARTRIDGE_GALAXY) (idx % 6) * 0.028f else idx * 0.032f
                } else if (isSeamlessMediaHandoff || payload is PoolItemPayload.ConsoleItem) {
                    // Exact 1:1 handoff from dockMediaEntity / dockConsoleEntity's final +20cm world pose & scale (zero blink, zero double-rise!)
                    state.x = ejectPos.x
                    state.y = ejectPos.y
                    state.z = ejectPos.z
                    state.vy = 0f
                    state.currentScale = effectiveScale
                } else {
                    // Smooth 1.05s upward 20cm eject rise + scale-up from docked size to full floating air size!
                    val startY = ejectPos.y - 0.14f
                    val startS = if (payload is PoolItemPayload.MediaItem) effectiveScale * 0.24f else state.currentScale
                    state.y = startY
                    state.vy = 0f
                    state.currentScale = startS
                    activeEjectRises.add(
                        ActiveEjectRise(
                            item = this,
                            startPos = Vec3(ejectPos.x, startY, ejectPos.z),
                            targetPos = Vec3(ejectPos.x, startY + 0.20f, ejectPos.z),
                            startScale = startS,
                            targetScale = effectiveScale,
                            durationSec = 1.05f,
                        ),
                    )
                }
                spawnBurstEmitted = false
            }
            item.applyVisible(true)
            item.syncPoolTransform()
            poolItems.add(item)
            registerEntityHierarchy(wrapper, item)
    }

    fun stepFrame(
        dtRaw: Float,
        stage: ImmersiveStage,
        dockPos: Vec3,
        dockedConsole: PlatformType?,
        userHeadPos: Vec3,
        userHeadForward: Vec3,
        handData: HandTrackingData?,
        controllerData: ControllerTrackingData?,
        localRoomPlanes: List<RoomPlaneBound>,
        floorY: Float = 0f,
        handSupportState: String = "",
        ctrlSupportState: String = "",
        showcaseConsolePosLookup: (PlatformType) -> Vec3? = { null },
    ) {
        val dt = dtRaw.coerceIn(0.002f, 0.050f)
        simTimeSec += dt
        val nowMs = SystemClock.uptimeMillis()
        val isPlayingTv = stage == ImmersiveStage.PLAYING

        // 1. Update all 12 Kotodama swatters (10 hand joints + 2 controllers) in root-local space
        updateAllSwatters(handData, controllerData, dt)

        // 2. Build strict floor-only room bounds (wall/table/ceiling plane collisions disabled)
        val bounds = KotodamaRoomBounds(
            minY = floorY + 0.02f,
            maxY = floorY + 3.80f,
            halfSpanXZ = 6.0f,
        )

        // 3. Collect all active Kotodama bodies (Consoles, Cartridges, Amiibos, Persistent 3D Toys + 3D TV)
        val activeItems = ArrayList<ManagedZeroGItem>(poolItems.size + ambientToys.size + 1)
        for (item in poolItems) {
            if (item.visible && item.state.alive) activeItems.add(item)
        }
        for (toy in ambientToys) {
            if (toy.visible && toy.state.alive) activeItems.add(toy)
        }
        tvItem?.let { tv ->
            if (tv.state.alive && tv.entity.enabled) activeItems.add(tv)
        }
        dockItem?.let { dk ->
            if (dk.state.alive && dk.entity.enabled) activeItems.add(dk)
        }

        // Step holdover visual entity (eliminates disappear-then-reappear flicker during async dock GLB mount!)
        if (handoffHoldEntity != null) {
            handoffHoldRemainSec -= dt
            if (handoffHoldRemainSec <= 0f) {
                finishHandoffHold()
            }
        }

        // Step smooth 1.05s 20cm upward eject rise + scale-up animations for undocked consoles / 主题手办 / cartridges
        if (activeEjectRises.isNotEmpty()) {
            val ejIt = activeEjectRises.iterator()
            while (ejIt.hasNext()) {
                val ej = ejIt.next()
                ej.elapsedSec += dt
                val u = (ej.elapsedSec / ej.durationSec).coerceIn(0f, 1f)
                val eased = 1f - (1f - u) * (1f - u) * (1f - u)
                val s = ej.item.state
                s.x = ej.startPos.x + (ej.targetPos.x - ej.startPos.x) * eased
                s.y = ej.startPos.y + (ej.targetPos.y - ej.startPos.y) * eased
                s.z = ej.startPos.z + (ej.targetPos.z - ej.startPos.z) * eased
                s.vx = 0f; s.vy = 0f; s.vz = 0f
                s.currentScale = ej.startScale + (ej.targetScale - ej.startScale) * eased
                ej.item.syncPoolTransform()
                if (u >= 1f) {
                    s.currentScale = ej.targetScale
                    ejIt.remove()
                }
            }
        }

        // 4. Direct bare-hand / controller swatter collisions + 6-DOF weightless integration + Spawn pop-in & Takeover glide
        val takeover = activeTakeover
        if (takeover != null) {
            takeover.elapsedSec += dt
            val rawT = (takeover.elapsedSec / takeover.durationSec).coerceIn(0f, 1f)
            val ease = 1f - (1f - rawT) * (1f - rawT) * (1f - rawT)
            val liftArc = sin(rawT * PI.toFloat()) * 0.045f
            val s = takeover.item.state
            s.x = takeover.startPos.x + (takeover.targetPos.x - takeover.startPos.x) * ease
            s.y = takeover.startPos.y + (takeover.targetPos.y - takeover.startPos.y) * ease + liftArc
            s.z = takeover.startPos.z + (takeover.targetPos.z - takeover.startPos.z) * ease
            s.pitchDeg = takeover.startPitch * (1f - ease)
            s.rollDeg = takeover.startRoll * (1f - ease)
            s.yawDeg = takeover.startYaw + KotodamaZeroGSolver.normalizeDegrees(takeover.targetYaw - takeover.startYaw) * ease
            s.currentScale = takeover.startScale + (takeover.targetScale - takeover.startScale) * ease
            s.vx = 0f; s.vy = 0f; s.vz = 0f
            takeover.item.syncPoolTransform()
            if (rawT >= 1f) {
                // Keep the taken-over visual entity seated in the slot until docked GLB mounts -> ZERO blink!
                runCatching { handoffHoldEntity?.removeFromParent() }
                runCatching { handoffHoldEntity?.destroy(true) }
                poolItems.remove(takeover.item)
                handoffHoldEntity = takeover.item.entity
                handoffHoldRemainSec = 1.80f
                activeTakeover = null
                spawnShockwaveRing(takeover.targetPos, intensity = 1.0f, accentCyan = true)
                takeover.onComplete()
            }
        }

        for (item in activeItems) {
            if (item === activeTakeover?.item) continue
            val s = item.state
            if (!s.isTv && item.spawnElapsedSec < 0.36f) {
                if (item.spawnDelaySec > 0f) {
                    item.spawnDelaySec = (item.spawnDelaySec - dt).coerceAtLeast(0f)
                    s.currentScale = s.baseScale * 0.05f
                    item.syncPoolTransform()
                    continue
                }
                if (!item.spawnBurstEmitted) {
                    item.spawnBurstEmitted = true
                    spawnShockwaveRing(s.pos, intensity = 0.85f, accentCyan = item.payload !is PoolItemPayload.AmiiboItem)
                }
                item.spawnElapsedSec = (item.spawnElapsedSec + dt).coerceAtMost(0.36f)
                val p = (item.spawnElapsedSec / 0.36f).coerceIn(0f, 1f)
                // Elastic easeOutBack overshoot so newly spawned Consoles/Amiibos/Cartridges pop out vividly
                val c1 = 1.70158f
                val c3 = c1 + 1f
                val back = 1f + c3 * (p - 1f) * (p - 1f) * (p - 1f) + c1 * (p - 1f) * (p - 1f)
                s.currentScale = (s.baseScale * back).coerceAtLeast(0.05f)
                s.yawDeg = item.homeYawDeg + (1f - p) * 240f
                item.syncPoolTransform()
                continue
            }
            KotodamaZeroGSolver.applySwatterCollisions(s, swatters, nowMs)?.let { evt ->
                emitImpactFeedback(evt)
            }
            val isGazed = !s.isTv && s.id == gazedBodyId
            KotodamaZeroGSolver.stepBody(
                body = s,
                dt = dt,
                elapsedSec = simTimeSec,
                headPos = userHeadPos,
                bounds = bounds,
                roomPlanes = emptyList(),
                isPlayingTv = isPlayingTv,
                isGazed = isGazed,
                nowMs = nowMs,
            )?.let { evt ->
                emitImpactFeedback(evt)
            }
            // Keep floating 主题手办 (brand logos & character dioramas) gently facing the player!
            // If swatted or shot (|angVelYaw| >= 28 deg/s), let them spin freely then smoothly return front-facing.
            if (item.payload is PoolItemPayload.AmiiboItem && !s.isDragged && abs(s.angVelYaw) < 28f) {
                val yawToHead = Math.toDegrees(
                    atan2((userHeadPos.x - s.x).toDouble(), (userHeadPos.z - s.z).toDouble()),
                ).toFloat()
                val targetYaw = yawToHead + sin(simTimeSec * 1.15f + s.bobPhase) * 14f
                val blend = (dt * 3.8f).coerceIn(0f, 1f)
                s.yawDeg += KotodamaZeroGSolver.normalizeDegrees(targetYaw - s.yawDeg) * blend
                s.pitchDeg *= (1f - blend)
                s.rollDeg *= (1f - blend)
                s.angVelYaw *= (1f - (dt * 3.0f).coerceIn(0f, 1f))
                s.angVelPitch *= (1f - (dt * 3.0f).coerceIn(0f, 1f))
                s.angVelRoll *= (1f - (dt * 3.0f).coerceIn(0f, 1f))
            }
        }

        // 4a. Delayed smooth TV-follow for ALL floating Consoles, Amiibos, Cartridges & Ambient Toys
        val remSq = pendingTvFollowShift.x * pendingTvFollowShift.x +
            pendingTvFollowShift.y * pendingTvFollowShift.y +
            pendingTvFollowShift.z * pendingTvFollowShift.z
        if (remSq > 4e-6f) {
            val alpha = (dt * 3.2f).coerceIn(0f, 1f)
            val stepX = pendingTvFollowShift.x * alpha
            val stepY = pendingTvFollowShift.y * alpha
            val stepZ = pendingTvFollowShift.z * alpha
            pendingTvFollowShift = Vec3(
                pendingTvFollowShift.x - stepX,
                pendingTvFollowShift.y - stepY,
                pendingTvFollowShift.z - stepZ,
            )
            for (item in poolItems) {
                if (item.state.isDragged || item === activeTakeover?.item) continue
                item.state.x += stepX
                item.state.y = (item.state.y + stepY).coerceAtLeast(floorY + 0.18f)
                item.state.z += stepZ
                item.homePos = Vec3(item.homePos.x + stepX, item.homePos.y + stepY, item.homePos.z + stepZ)
            }
            for (toy in ambientToys) {
                if (toy.state.isDragged) continue
                toy.state.x += stepX
                toy.state.y = (toy.state.y + stepY).coerceAtLeast(floorY + 0.18f)
                toy.state.z += stepZ
                toy.homePos = Vec3(toy.homePos.x + stepX, toy.homePos.y + stepY, toy.homePos.z + stepZ)
            }
        } else {
            pendingTvFollowShift = Vec3()
        }

        // 4b. Independent Left/Right Hand Finger-Gun Retro Easter Egg + Patrolling 3D Pixel Enemy Mini-Game
        val rightSampleForFrame = if (!isPlayingTv && draggedItem == null && activeTakeover == null) {
            extractHandFingerSample(handData?.right)
        } else {
            null
        }
        if (!isPlayingTv && stage != ImmersiveStage.CARTRIDGE_GALAXY && draggedItem == null && activeTakeover == null) {
            val leftSample = extractHandFingerSample(handData?.left)
            val floatingTargets = buildList<KotodamaZeroGBodyState>(poolItems.size + ambientToys.size) {
                for (it in poolItems) if (it.visible && it.state.alive) add(it.state)
                for (it in ambientToys) if (it.visible && it.state.alive) add(it.state)
            }
            fingerGunSystem.step(
                dt = dt,
                nowMs = nowMs,
                leftSample = leftSample,
                rightSample = rightSampleForFrame,
                floatingTargets = floatingTargets,
                tvTarget = tvItem?.state,
                headPos = userHeadPos,
                headFwd = userHeadForward,
            )
        }

        // 5. Pairwise 3D OBB collisions across Consoles, Cartridges, Dioramas, and heavy 3D TV
        val activeStates = activeItems.map { it.state }
        KotodamaZeroGSolver.resolvePairwiseCollisions(activeStates, nowMs).forEach { evt ->
            emitImpactFeedback(evt)
        }

        // 6. Magnetic dock preview + Gaze highlight for pool items & floating 3D toys
        for (toy in ambientToys) {
            toy.syncPoolTransform()
        }
        if (stage == ImmersiveStage.PLAYING || (poolItems.isEmpty() && ambientToys.isEmpty())) {
            gazedItemLabel = null
            gazedBodyId = null
            focusedTagInfo = null
            magneticPreviewActive = false
            magneticPreviewGameTitle = null
        } else if (activeTakeover != null) {
            // Immediately hide floating text label the instant an insert takeover begins!
            magneticPreviewActive = false
            magneticPreviewGameTitle = null
            gazedBodyId = null
            gazedItemLabel = null
            focusedTagInfo = null
        } else {
            updateMagneticPreview(draggedItem, dockPos, dockedConsole, showcaseConsolePosLookup)
            val held = draggedItem?.takeIf { !it.state.isTv }
            val nowMs = SystemClock.uptimeMillis()
            val sysHover = if (systemHoveredBodyId != null && nowMs - systemHoverTimestampMs <= 420L) {
                poolItems.firstOrNull { it.visible && it.state.id == systemHoveredBodyId }
            } else {
                systemHoveredBodyId = null
                null
            }
            val gazeHover = findBestGazedPoolItem(userHeadPos, userHeadForward)
            val focused = held ?: sysHover ?: gazeHover
            gazedBodyId = focused?.state?.id
            gazedItemLabel = focused?.label
            stepRightHandFistFavorite(dt, focused, rightSampleForFrame)
            focusedTagInfo = focused?.let { buildFocusedTagInfo(it) }
            val starSpinYaw = (simTimeSec * 95f) % 360f
            for (item in poolItems) {
                val isFocused = item.state.id == gazedBodyId || item.state.isDragged
                item.stepShowcaseFocus(dt, isFocused)
                item.favoriteStarEntity?.let { star ->
                    if (star.enabled && star.valid) {
                        star.components.get<TransformComponent>()?.setEulerAngles(EulerAngles(0f, starSpinYaw, 0f))
                    }
                }
                item.syncPoolTransform()
            }
        }

        // 7. Animate shockwave rings & favorite burst particles
        stepShockwaveRings(dt)
        stepFavoriteParticles(dt)

        // 8. Periodic diagnostic telemetry
        if (simTimeSec - lastDiagLogSec >= 5.0f) {
            lastDiagLogSec = simTimeSec
            val lPalm = swatters[0].lastPos
            val rPalm = swatters[5].lastPos
            val lCtrl = swatters[10].lastPos
            val rCtrl = swatters[11].lastPos
            val tvPos = tvItem?.state?.pos
            val firstPool = poolItems.firstOrNull { it.visible }?.state?.pos
            Log.i(
                "Space1UPKotodama",
                "hand=$handSupportState ctrl=$ctrlSupportState floorY=${String.format("%.2f", floorY)} " +
                    "head=(${fmt(userHeadPos)}) dock=${fmt(dockPos)} tv=${tvPos?.let(::fmt)} " +
                    "lPalm=${lPalm?.let(::fmt)} rPalm=${rPalm?.let(::fmt)} " +
                    "lCtrl=${lCtrl?.let(::fmt)} rCtrl=${rCtrl?.let(::fmt)} firstPool=${firstPool?.let(::fmt)}",
            )
        }
    }

    fun handleEntityTap(
        entity: Entity?,
        onTapConsole: ((PlatformType) -> Unit)? = null,
        onTapAmiibo: ((DockedAmiiboSelection) -> Unit)? = null,
        onTapGame: ((RetroGame) -> Unit)? = null,
    ): Boolean {
        val item = resolveItem(entity) ?: return false
        if (item.state.isTv) {
            return false
        }
        // Tapping/swatting floating consoles, 主题手办, cartridges, or toys ONLY bats them physically (never auto-docks!)
        KotodamaZeroGSolver.applyTap(item.state)
        triggerBounceChime(0.80f, item.state.pos)
        return true
    }

    fun isSwatterNear(target: Vec3, radius: Float): Boolean {
        val r2 = radius * radius
        for (sw in swatters) {
            val p = sw.lastPos ?: continue
            val dx = p.x - target.x
            val dy = p.y - target.y
            val dz = p.z - target.z
            if (dx * dx + dy * dy + dz * dz <= r2) return true
        }
        return false
    }

    fun handleTvDragStart(): Boolean {
        val tv = tvItem ?: return false
        draggedItem = tv
        KotodamaZeroGSolver.beginDrag(tv.state, dragTracker, SystemClock.uptimeMillis())
        return true
    }

    fun handleDockDragStart(): Boolean {
        val dk = dockItem ?: return false
        draggedItem = dk
        KotodamaZeroGSolver.beginDrag(dk.state, dragTracker, SystemClock.uptimeMillis())
        return true
    }

    fun handleBodyDragStart(
        entity: Entity?,
        onGrabCrossPlatformGame: (RetroGame) -> Unit,
    ): Boolean {
        val item = resolveItem(entity) ?: return false
        draggedItem = item
        KotodamaZeroGSolver.beginDrag(item.state, dragTracker, SystemClock.uptimeMillis())
        if (item.payload is PoolItemPayload.MediaItem) {
            onGrabCrossPlatformGame(item.payload.game)
        }
        return true
    }

    fun handleBodyDrag(
        entity: Entity?,
        dx: Float,
        dy: Float,
        dz: Float,
        headPos: Vec3,
        dockPos: Vec3,
        dockYawDeg: Float = 0f,
        dockedConsole: PlatformType?,
        onGrabCrossPlatformGame: (RetroGame) -> Unit,
        showcaseConsolePosLookup: (PlatformType) -> Vec3? = { null },
        dockConsoleSlotWorld: Vec3? = null,
        dockAmiiboSlotWorld: Vec3? = null,
        floorY: Float = 0f,
        onAutoDockConsole: (PlatformType) -> Unit = {},
        onAutoDockAmiibo: (DockedAmiiboSelection) -> Unit = {},
        onAutoInsertGame: (RetroGame) -> Unit = {},
    ): Boolean {
        if (activeTakeover != null) return true
        val item = draggedItem ?: resolveItem(entity) ?: return false
        draggedItem = item
        KotodamaZeroGSolver.applyDrag(
            body = item.state,
            tracker = dragTracker,
            dx = dx,
            dy = dy,
            dz = dz,
            headPos = headPos,
            nowMs = SystemClock.uptimeMillis(),
            floorY = floorY,
        )
        if (!item.state.isTv) {
            item.syncPoolTransform()
            val payload = item.payload
            when (payload) {
                is PoolItemPayload.ConsoleItem -> {
                    val slotPos = dockConsoleSlotWorld ?: mainConsoleSlotWorld(dockPos)
                    // Trigger insert at 10cm (while eject rises to 20cm) so freshly ejected consoles never re-snap!
                    if (item.state.pos.distanceTo(slotPos) <= 0.10f) {
                        beginTakeoverIntoSlot(item, slotPos, dockYawDeg, targetScale = item.state.baseScale * 0.72f, durationSec = 1.05f) {
                            onAutoDockConsole(payload.platform)
                        }
                        return true
                    }
                }
                is PoolItemPayload.AmiiboItem -> {
                    val slotPos = dockAmiiboSlotWorld ?: Vec3(dockPos.x + 0.105f, dockPos.y + 0.08f, dockPos.z)
                    if (item.state.pos.distanceTo(slotPos) <= 0.10f) {
                        beginTakeoverIntoSlot(item, slotPos, dockYawDeg, targetScale = item.state.baseScale * 0.48f, durationSec = 1.05f) {
                            onAutoDockAmiibo(payload.selection)
                        }
                        return true
                    }
                }
                is PoolItemPayload.MediaItem -> {
                    if (currentPoolStage == ImmersiveStage.CARTRIDGE_GALAXY) {
                        // In Cartridge Galaxy viewing mode, dock is hidden and cartridges must NEVER trigger game launch!
                        magneticPreviewActive = false
                        magneticPreviewGameTitle = null
                        return true
                    }
                    onGrabCrossPlatformGame(payload.game)
                    // System auto-takeover when cartridge comes within 10cm of the docked console's real slot (eject rises to 20cm -> 10cm hysteresis!)
                    val consolePos = showcaseConsolePosLookup(payload.game.platform)
                    if (consolePos != null && item.state.pos.distanceTo(consolePos) <= 0.10f) {
                        // Hand off directly to ImmersiveDockAndTvBuilder's exact slot-axis insert animation
                        // (reverse of eject, constant scale, zero shrinking for ALL cartridge & PS1 platforms!)
                        draggedItem = null
                        item.state.isDragged = false
                        item.applyVisible(false)
                        magneticPreviewActive = false
                        magneticPreviewGameTitle = null
                        spawnShockwaveRing(consolePos, intensity = 0.85f, accentCyan = true)
                        onAutoInsertGame(payload.game)
                        return true
                    }
                }
                else -> Unit
            }
            updateMagneticPreview(item, dockPos, dockedConsole, showcaseConsolePosLookup)
        }
        return true
    }

    private fun beginTakeoverIntoSlot(
        item: ManagedZeroGItem,
        targetPos: Vec3,
        targetYaw: Float,
        targetScale: Float,
        durationSec: Float,
        onComplete: () -> Unit,
    ) {
        draggedItem = null
        item.state.isDragged = false
        item.state.vx = 0f
        item.state.vy = 0f
        item.state.vz = 0f
        item.state.angVelPitch = 0f
        item.state.angVelYaw = 0f
        item.state.angVelRoll = 0f
        magneticPreviewActive = false
        magneticPreviewGameTitle = null
        // For GBA cartridges (which float alongside their retail box), immediately hide the outer box
        // and center the naked cartridge before gliding ONLY the cartridge into the GBA console!
        if (item.payload is PoolItemPayload.MediaItem && item.boxSubEntity != null) {
            item.boxSubEntity.enabled = false
            item.cartSubEntity?.components?.get<TransformComponent>()?.apply {
                setPosition(Vector3(0f, 0f, 0f))
                setEulerAngles(EulerAngles(0f, 0f, 0f))
                setScaleVector(Vector3(1f, 1f, 1f))
            }
            spawnShockwaveRing(item.state.pos, intensity = 0.80f, accentCyan = true)
        }
        activeTakeover = ActiveTakeoverAnim(
            item = item,
            startPos = item.state.pos,
            targetPos = targetPos,
            startPitch = item.state.pitchDeg,
            startYaw = item.state.yawDeg,
            startRoll = item.state.rollDeg,
            targetYaw = targetYaw,
            startScale = item.state.currentScale,
            targetScale = targetScale,
            durationSec = durationSec,
            onComplete = onComplete,
        )
    }

    private fun findBestGazedPoolItem(headPos: Vec3, headFwd: Vec3): ManagedZeroGItem? {
        val fLen = sqrt(headFwd.x * headFwd.x + headFwd.y * headFwd.y + headFwd.z * headFwd.z)
        if (fLen < 1e-4f) return null
        val fx = headFwd.x / fLen
        val fy = headFwd.y / fLen
        val fz = headFwd.z / fLen
        var best: ManagedZeroGItem? = null
        var bestDot = 0.976f // ~12.5 degree gaze cone
        for (item in poolItems) {
            if (!item.visible || !item.state.alive) continue
            val p = item.payload ?: continue
            if (p !is PoolItemPayload.MediaItem && p !is PoolItemPayload.AmiiboItem && p !is PoolItemPayload.ConsoleItem) continue
            val dx = item.state.x - headPos.x
            val dy = item.state.y - headPos.y
            val dz = item.state.z - headPos.z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 0.22f || d > 2.90f) continue
            val dot = (dx * fx + dy * fy + dz * fz) / d
            if (dot > bestDot) {
                bestDot = dot
                best = item
            }
        }
        return best
    }

    private fun extractHandFingerSample(pose: com.pico.spatial.tracking.hand.HandPose?): HandFingerSample? {
        if (pose == null) return null
        fun jt(idx: HandJoint.Index): Vec3? = runCatching {
            pose.joint(idx)?.position?.takeIf { isValidTrackingPos(it) }?.let {
                val local = worldToRootLocal(it)
                Vec3(local.x, local.y, local.z)
            }
        }.getOrNull()
        val palm = jt(HandJoint.Index.PALM) ?: return null
        return HandFingerSample(
            palm = palm,
            indexProximal = jt(HandJoint.Index.INDEX_PROXIMAL),
            indexTip = jt(HandJoint.Index.INDEX_TIP),
            middleTip = jt(HandJoint.Index.MIDDLE_TIP),
            ringTip = jt(HandJoint.Index.RING_TIP),
            littleTip = jt(HandJoint.Index.LITTLE_TIP),
            indexIntermediate = jt(HandJoint.Index.INDEX_INTERMEDIATE),
            indexDistal = jt(HandJoint.Index.INDEX_DISTAL),
        )
    }

    /** Called the exact frame a docked Console / 主题手办 / Cartridge GLB finishes mounting -> zero-blink handoff! */
    fun finishHandoffHold() {
        handoffHoldEntity?.let { ent ->
            // Detach any reusable cached console GLB before destroying the holdover wrapper
            loadedConsoles.values.forEach { glb ->
                runCatching { if (glb.getParent() === ent) ent.removeChild(glb) }
            }
            runCatching { ent.removeFromParent() }
            runCatching { ent.destroy(true) }
        }
        handoffHoldEntity = null
        handoffHoldRemainSec = 0f
    }

    /** Places an ejected console right above the left dock slot so it floats freely & can be re-grabbed. */
    fun repositionConsoleAboveDock(platform: PlatformType, slotWorldPos: Vec3) {
        pendingEjectPosByConsole[platform] = Vec3(slotWorldPos.x, slotWorldPos.y + 0.14f, slotWorldPos.z + 0.02f)
    }

    /** Places an ejected Amiibo right above the right dock ring so it floats freely & can be re-grabbed. */
    fun repositionAmiiboAboveDock(amiiboId: String, slotWorldPos: Vec3) {
        pendingEjectPosByAmiiboId[amiiboId] = Vec3(slotWorldPos.x, slotWorldPos.y + 0.14f, slotWorldPos.z + 0.02f)
    }

    /** Records the OS-reported spatial hover target from detectSpatialPointerEvent (no raw eye-tracking). */
    fun onSystemHoverEntity(entity: Entity?, nowMs: Long = SystemClock.uptimeMillis()) {
        val item = if (entity != null) resolveItem(entity) else null
        if (item != null && !item.state.isTv && item.visible &&
            (item.payload is PoolItemPayload.AmiiboItem || item.payload is PoolItemPayload.MediaItem || item.payload is PoolItemPayload.ConsoleItem)
        ) {
            systemHoveredBodyId = item.state.id
            systemHoverTimestampMs = nowMs
        } else if (entity == null) {
            systemHoveredBodyId = null
        }
    }

    /** Places an ejected cartridge right at the exact +20cm eject-end world pose & orientation (zero blink, zero angle jump!). */
    fun repositionMediaAboveConsole(
        gameId: String,
        exactWorldPos: Vec3,
        exactYawDeg: Float? = null,
        exactPitchDeg: Float? = null,
    ) {
        val existing = poolItems.firstOrNull { (it.payload as? PoolItemPayload.MediaItem)?.game?.id == gameId }
        if (existing != null) {
            val plat = (existing.payload as? PoolItemPayload.MediaItem)?.game?.platform
            existing.state.x = exactWorldPos.x
            existing.state.y = exactWorldPos.y
            existing.state.z = exactWorldPos.z
            existing.state.vx = 0f
            existing.state.vy = 0f
            existing.state.vz = 0f
            existing.state.angVelPitch = 0f
            existing.state.angVelYaw = 0f
            existing.state.angVelRoll = 0f
            if (exactYawDeg != null && exactPitchDeg != null) {
                val pitchComp = if (plat in RETAIL_BOX_PLATFORMS || plat == PlatformType.PS1) 0f else 6f
                existing.state.yawDeg = exactYawDeg
                existing.state.pitchDeg = exactPitchDeg + pitchComp
                existing.state.rollDeg = 0f
            }
            existing.state.isDragged = false
            existing.applyVisible(true)
            existing.syncPoolTransform()
        } else {
            pendingEjectPosByGameId[gameId] = exactWorldPos
            if (exactYawDeg != null && exactPitchDeg != null) {
                pendingEjectAngleByGameId[gameId] = exactYawDeg to exactPitchDeg
            }
        }
    }

    fun loadGameFrontCoverBitmap(game: RetroGame): Bitmap? =
        loadCoverBitmap(game, "_label") ?: loadCoverBitmap(game, "_front")

    private fun buildFocusedTagInfo(item: ManagedZeroGItem): FocusedPoolTagInfo? {
        val s = item.state
        val tagPos = Vec3(s.x, s.y - s.halfH * s.currentScale - 0.068f, s.z + 0.03f)
        return when (val p = item.payload) {
            is PoolItemPayload.AmiiboItem -> {
                val meaning = when (p.selection.kind) {
                    com.yuha.picoretromuseum.model.AmiiboCategoryKind.SERIES -> "经典游戏系列"
                    com.yuha.picoretromuseum.model.AmiiboCategoryKind.PUBLISHER -> "经典游戏厂商"
                    com.yuha.picoretromuseum.model.AmiiboCategoryKind.GENRE -> "游戏类型分类"
                    com.yuha.picoretromuseum.model.AmiiboCategoryKind.FAVORITES -> "我的收藏夹"
                    com.yuha.picoretromuseum.model.AmiiboCategoryKind.RECENT -> "最近游玩记录"
                    com.yuha.picoretromuseum.model.AmiiboCategoryKind.ALL_GAMES_RESERVED -> "全平台游戏库"
                }
                FocusedPoolTagInfo(
                    title = p.selection.label,
                    subtitle = "$meaning · ${p.gameCount} 款游戏",
                    worldPos = tagPos,
                    isAmiibo = true,
                )
            }
            is PoolItemPayload.MediaItem -> {
                val g = p.game
                val yearPart = if (g.releaseYear > 1970) " · ${g.releaseYear}" else ""
                val snippet = g.description.replace('\n', ' ').trim().take(24)
                val sub = if (snippet.isNotEmpty()) "${g.platform.shortCode}$yearPart · $snippet" else "${g.platform.shortCode}$yearPart"
                FocusedPoolTagInfo(
                    title = g.title,
                    subtitle = sub,
                    worldPos = tagPos,
                    isAmiibo = false,
                    isMedia = true,
                    isFavorited = item.isFavorited,
                    gameId = g.id,
                )
            }
            is PoolItemPayload.ConsoleItem -> {
                val countPart = if (p.gameCount > 0) "共 ${p.gameCount} 款游戏" else "经典主机"
                FocusedPoolTagInfo(
                    title = p.platform.displayName,
                    subtitle = "${p.platform.shortCode} · $countPart · 放入基座左侧",
                    worldPos = tagPos,
                    isAmiibo = false,
                )
            }
            else -> null
        }
    }

    fun handleBodyDragEnd(
        canceled: Boolean,
        dockPos: Vec3,
        dockedConsole: PlatformType?,
        onDockConsole: (PlatformType) -> Unit,
        onDockAmiibo: (DockedAmiiboSelection) -> Unit,
        onInsertGame: (RetroGame) -> Unit,
        showcaseConsolePosLookup: (PlatformType) -> Vec3? = { null },
    ) {
        val item = draggedItem ?: return
        draggedItem = null
        magneticPreviewActive = false
        magneticPreviewGameTitle = null

        val payload = item.payload
        if (!canceled && currentPoolStage != ImmersiveStage.CARTRIDGE_GALAXY && payload != null &&
            isNearDockSlot(payload, item.state.pos, dockPos, dockedConsole, showcaseConsolePosLookup)
        ) {
            item.state.isDragged = false
            item.state.vx = 0f
            item.state.vy = 0f
            item.state.vz = 0f
            when (payload) {
                is PoolItemPayload.ConsoleItem -> onDockConsole(payload.platform)
                is PoolItemPayload.AmiiboItem -> onDockAmiibo(payload.selection)
                is PoolItemPayload.MediaItem -> onInsertGame(payload.game)
                is PoolItemPayload.AmbientToyItem -> Unit
            }
            return
        }

        val evt = KotodamaZeroGSolver.endDrag(item.state, dragTracker, canceled, nowMs = SystemClock.uptimeMillis())
        if (evt != null) {
            emitImpactFeedback(evt)
        }
    }

    private fun updateAllSwatters(
        handData: HandTrackingData?,
        controllerData: ControllerTrackingData?,
        dt: Float,
    ) {
        fun handJoint(pose: com.pico.spatial.tracking.hand.HandPose?, idx: HandJoint.Index): Vec3? =
            runCatching {
                pose?.joint(idx)?.position?.takeIf { isValidTrackingPos(it) }?.let {
                    val local = worldToRootLocal(it)
                    Vec3(local.x, local.y, local.z)
                }
            }.getOrNull()

        val lHand = handData?.left
        val rHand = handData?.right
        KotodamaZeroGSolver.updateSwatterPose(swatters[0], handJoint(lHand, HandJoint.Index.PALM), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[1], handJoint(lHand, HandJoint.Index.THUMB_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[2], handJoint(lHand, HandJoint.Index.INDEX_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[3], handJoint(lHand, HandJoint.Index.MIDDLE_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[4], handJoint(lHand, HandJoint.Index.RING_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[5], handJoint(rHand, HandJoint.Index.PALM), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[6], handJoint(rHand, HandJoint.Index.THUMB_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[7], handJoint(rHand, HandJoint.Index.INDEX_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[8], handJoint(rHand, HandJoint.Index.MIDDLE_TIP), dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[9], handJoint(rHand, HandJoint.Index.RING_TIP), dt)

        val lCtrlPos = runCatching {
            controllerData?.left?.position?.takeIf { isValidTrackingPos(it) }?.let {
                val local = worldToRootLocal(it)
                Vec3(local.x, local.y, local.z)
            }
        }.getOrNull()
        val rCtrlPos = runCatching {
            controllerData?.right?.position?.takeIf { isValidTrackingPos(it) }?.let {
                val local = worldToRootLocal(it)
                Vec3(local.x, local.y, local.z)
            }
        }.getOrNull()
        KotodamaZeroGSolver.updateSwatterPose(swatters[10], lCtrlPos, dt)
        KotodamaZeroGSolver.updateSwatterPose(swatters[11], rCtrlPos, dt)
    }

    private fun emitImpactFeedback(evt: KotodamaImpactEvent) {
        spawnShockwaveRing(
            position = Vector3(evt.position.x, evt.position.y, evt.position.z),
            normal = Vector3(evt.normal.x, evt.normal.y, evt.normal.z),
            accentCyan = evt.accentCyan,
            scaleMult = (0.55f + evt.intensity * 0.55f).coerceIn(0.55f, 1.4f),
        )
        triggerBounceChime(evt.intensity, evt.position)
    }

    private fun triggerBounceChime(intensity: Float, pos: Vec3) {
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastGlobalChimeMs >= GLOBAL_CHIME_COOLDOWN_MS) {
            lastGlobalChimeMs = nowMs
            onZeroGBounceChime?.invoke(intensity, pos)
        }
    }

    private fun isRightHandFist(sample: HandFingerSample?): Boolean {
        if (sample == null) return false
        val idx = sample.indexTip ?: return false
        val mid = sample.middleTip ?: return false
        val rng = sample.ringTip ?: return false
        val lit = sample.littleTip ?: return false
        val dIdx = sample.palm.distanceTo(idx)
        val dMid = sample.palm.distanceTo(mid)
        val dRng = sample.palm.distanceTo(rng)
        val dLit = sample.palm.distanceTo(lit)
        // All 4 fingertips curled snugly into the palm (< 6.4 cm), and definitely not pointing finger-gun
        return dIdx < 0.064f && dMid < 0.064f && dRng < 0.064f && dLit < 0.066f &&
            FingerGunGestureDetector.detect(sample, isRightHand = true) == null
    }

    private fun stepRightHandFistFavorite(
        dt: Float,
        focused: ManagedZeroGItem?,
        rightSample: HandFingerSample?,
    ) {
        val isFist = isRightHandFist(rightSample)
        if (!isFist) {
            fistLockedUntilOpen = false
            fistHoldSec = 0f
            fistTargetGameId = null
            fistFavoriteUiState = null
            return
        }
        if (fistLockedUntilOpen) {
            fistFavoriteUiState = null
            return
        }
        val media = focused?.payload as? PoolItemPayload.MediaItem
        if (media == null || focused.state.isDragged) {
            fistHoldSec = 0f
            fistTargetGameId = null
            fistFavoriteUiState = null
            return
        }
        val game = media.game
        if (fistTargetGameId != game.id) {
            fistTargetGameId = game.id
            fistHoldSec = dt
        } else {
            fistHoldSec += dt
        }
        val holdTargetSec = 2.0f
        val progress = (fistHoldSec / holdTargetSec).coerceIn(0f, 1f)
        if (fistHoldSec >= 0.12f) {
            fistFavoriteUiState = FistFavoriteUiState(
                gameId = game.id,
                gameTitle = game.title,
                currentlyFavorited = focused.isFavorited,
                progress = progress,
            )
        }
        if (fistHoldSec >= holdTargetSec) {
            fistLockedUntilOpen = true
            fistHoldSec = 0f
            fistTargetGameId = null
            fistFavoriteUiState = null
            val newFav = onToggleFavoriteByFist?.invoke(game) ?: !focused.isFavorited
            focused.isFavorited = newFav
            focused.favoriteStarEntity?.enabled = newFav
            spawnFavoriteBurstVfx(focused.state.pos, added = newFav)
        }
    }

    private fun createFavoriteHeartBadgeEntity(localY: Float, preloadedHeart: Entity? = null): Entity {
        val heartGlb = preloadedHeart ?: runCatching { Entity.load("asset://models/fav_heart_3d.glb") }.getOrNull()
        if (heartGlb != null) {
            heartGlb.setName("fav_heart_badge_${System.nanoTime()}")
            heartGlb.components.set(
                TransformComponent(
                    Vector3(0f, localY, 0.018f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1.15f, 1.15f, 1.15f),
                ),
            )
            return heartGlb
        }
        val mesh = sharedFavoriteStarMesh ?: MeshResource.createSphere(0.013f).apply {
            toGlobal()
            sharedFavoriteStarMesh = this
        }
        val mat = UnlitMaterial.create().apply {
            setBaseColor(Color4(0.95f, 0.10f, 0.24f, 1.0f))
            setApplyToneMapping(false)
        }
        return ModelEntity(mesh, mat).apply {
            setName("fav_heart_badge_fb_${System.nanoTime()}")
            components.set(
                TransformComponent(
                    Vector3(0f, localY, 0.018f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1.0f, 1.0f, 0.6f),
                ),
            )
        }
    }

    private fun spawnFavoriteBurstVfx(pos: Vec3, added: Boolean) {
        if (!rootEntity.valid) return
        // 1. Expanding rose-red (or silver-cyan) shockwave ring
        spawnShockwaveRing(pos, intensity = 1.25f, accentCyan = !added)
        // 2. Burst of 8 flying 3D red hearts (on favorite) or fading silver particles (on unfavorite)
        val count = 8
        for (i in 0 until count) {
            val ang = (2.0 * Math.PI * i / count).toFloat()
            val spd = if (added) 0.34f else 0.22f
            val vx = kotlin.math.cos(ang) * spd
            val vz = kotlin.math.sin(ang) * spd
            val vy = if (added) 0.26f + (i % 3) * 0.06f else -0.10f
            val heartGlb = if (added) runCatching { Entity.load("asset://models/fav_heart_3d.glb") }.getOrNull() else null
            val (ent, mat) = if (heartGlb != null) {
                heartGlb.setName("fav_heart_burst_${System.nanoTime()}_$i")
                heartGlb.components.set(
                    TransformComponent(
                        Vector3(pos.x, pos.y, pos.z),
                        EulerAngles(0f, i * 45f, 0f),
                        Vector3(0.75f, 0.75f, 0.75f),
                    ),
                )
                heartGlb to null
            } else {
                val mesh = sharedFavoriteStarMesh ?: MeshResource.createSphere(0.012f).apply {
                    toGlobal()
                    sharedFavoriteStarMesh = this
                }
                val col = if (added) Color4(0.96f, 0.14f, 0.30f, 1f) else Color4(0.68f, 0.76f, 0.86f, 1f)
                val m = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(col)
                    setOpacity(0.95f)
                    setDepthWrite(false)
                    setApplyToneMapping(false)
                }
                val e = ModelEntity(mesh, m).apply {
                    setName("fav_burst_${System.nanoTime()}_$i")
                    components.set(
                        TransformComponent(
                            Vector3(pos.x, pos.y, pos.z),
                            EulerAngles(0f, 0f, 0f),
                            Vector3(0.75f, 0.75f, 0.75f),
                        ),
                    )
                }
                e to m
            }
            rootEntity.addChild(ent)
            activeFavoriteParticles.add(
                FavoriteBurstParticle(
                    entity = ent,
                    material = mat,
                    x = pos.x,
                    y = pos.y,
                    z = pos.z,
                    vx = vx,
                    vy = vy,
                    vz = vz,
                ),
            )
        }
    }

    private fun stepFavoriteParticles(dt: Float) {
        val it = activeFavoriteParticles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.elapsedSec += dt
            val t = (p.elapsedSec / p.durationSec).coerceIn(0f, 1f)
            if (t >= 1f || !p.entity.valid) {
                runCatching { p.entity.destroy(true) }
                it.remove()
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
            val scale = (1f - t) * 0.88f
            p.material?.setOpacity((1f - t) * 0.95f)
            p.entity.components.get<TransformComponent>()?.apply {
                setPosition(Vector3(p.x, p.y, p.z))
                setEulerAngles(EulerAngles(0f, t * 260f, 0f))
                setScaleVector(Vector3(scale, scale, scale))
            }
        }
    }

    private fun spawnShockwaveRing(pos: Vec3, intensity: Float, accentCyan: Boolean) {
        spawnShockwaveRing(
            position = Vector3(pos.x, pos.y, pos.z),
            normal = Vector3(0f, 0f, 1f),
            accentCyan = accentCyan,
            scaleMult = (0.65f + intensity * 0.55f).coerceIn(0.6f, 1.4f),
        )
    }

    private fun spawnShockwaveRing(
        position: Vector3,
        normal: Vector3,
        accentCyan: Boolean,
        scaleMult: Float,
    ) {
        if (!rootEntity.valid || activeRipples.size >= MAX_ACTIVE_RIPPLES) return
        val mesh = sharedRippleMesh ?: MeshResource.createTorus(0.105f, 0.090f).apply {
            toGlobal()
            sharedRippleMesh = this
        }
        val color = if (accentCyan) {
            Color4(0.34f, 0.88f, 1.0f, 1f)
        } else {
            Color4(0.98f, 0.80f, 0.34f, 1f)
        }
        val mat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(color)
            setOpacity(0.88f)
            setDepthWrite(false)
            setApplyToneMapping(false)
        }
        val orientation = when {
            abs(normal.x) > 0.55f -> EulerAngles(0f, 0f, 90f)
            abs(normal.z) > 0.55f -> EulerAngles(90f, 0f, 0f)
            else -> EulerAngles(0f, 0f, 0f)
        }
        val rippleEnt = ModelEntity(mesh, mat).apply {
            setName("space1up_shockwave_${System.nanoTime()}")
            components.get<TransformComponent>()?.apply {
                setPosition(position)
                setEulerAngles(orientation)
                val initS = 0.35f * scaleMult
                setScaleVector(Vector3(initS, initS, initS))
            }
        }
        rootEntity.addChild(rippleEnt)
        activeRipples.add(
            ShockwaveRing(
                entity = rippleEnt,
                material = mat,
                durationSec = SHOCKWAVE_DURATION_SEC,
            ),
        )
    }

    private fun stepShockwaveRings(dt: Float) {
        if (activeRipples.isEmpty()) return
        val iter = activeRipples.iterator()
        while (iter.hasNext()) {
            val ring = iter.next()
            ring.elapsedSec += dt
            val t = (ring.elapsedSec / ring.durationSec).coerceIn(0f, 1f)
            if (t >= 1f || !ring.entity.valid) {
                runCatching {
                    if (ring.entity.valid) {
                        ring.entity.removeFromParent()
                        ring.entity.destroy(true)
                    }
                }
                runCatching { if (ring.material.valid) ring.material.close() }
                iter.remove()
            } else {
                val s = 0.38f + 2.10f * t
                val opacity = (1f - t) * (1f - t) * 0.88f
                runCatching {
                    if (ring.material.valid) ring.material.setOpacity(opacity)
                    ring.entity.components.get<TransformComponent>()?.setScaleVector(Vector3(s, s, s))
                }
            }
        }
    }

    private fun mainConsoleSlotWorld(dockPos: Vec3): Vec3 =
        Vec3(dockPos.x - 0.10f, dockPos.y + 0.06f, dockPos.z)

    private fun mediaSlotWorld(dockPos: Vec3, console: PlatformType?): Vec3 =
        if (console != null) {
            val profile = ConsoleDockProfile.forPlatform(console)
            Vec3(
                dockPos.x - 0.10f + profile.mediaSlotAnchor.x,
                dockPos.y + profile.mediaSlotAnchor.y,
                dockPos.z + profile.mediaSlotAnchor.z,
            )
        } else {
            mainConsoleSlotWorld(dockPos)
        }

    private fun isNearDockSlot(
        payload: PoolItemPayload,
        pos: Vec3,
        dockPos: Vec3,
        dockedConsole: PlatformType?,
        showcaseConsolePosLookup: (PlatformType) -> Vec3? = { null },
    ): Boolean = when (payload) {
        is PoolItemPayload.ConsoleItem -> pos.distanceTo(Vec3(dockPos.x, dockPos.y + 0.05f, dockPos.z)) <= 0.28f
        is PoolItemPayload.AmiiboItem -> pos.distanceTo(Vec3(dockPos.x, dockPos.y + 0.05f, dockPos.z)) <= 0.28f
        is PoolItemPayload.MediaItem -> {
            // Cartridges may ONLY insert into their matching console or the TV (never the Amiibo dock!)
            val consolePos = showcaseConsolePosLookup(payload.game.platform)
            val tvPos = tvItem?.state?.pos
            (consolePos != null && pos.distanceTo(consolePos) <= 0.30f) ||
                (tvPos != null && pos.distanceTo(tvPos) <= 0.48f)
        }
        is PoolItemPayload.AmbientToyItem -> false
    }

    private fun updateMagneticPreview(
        held: ManagedZeroGItem?,
        dockPos: Vec3,
        dockedConsole: PlatformType?,
        showcaseConsolePosLookup: (PlatformType) -> Vec3? = { null },
    ) {
        if (currentPoolStage == ImmersiveStage.CARTRIDGE_GALAXY) {
            magneticPreviewActive = false
            magneticPreviewGameTitle = null
            return
        }
        val p = held?.payload
        if (held != null && p != null && isNearDockSlot(p, held.state.pos, dockPos, dockedConsole, showcaseConsolePosLookup)) {
            magneticPreviewActive = true
            magneticPreviewGameTitle = when (p) {
                is PoolItemPayload.ConsoleItem -> p.platform.displayName
                is PoolItemPayload.AmiiboItem -> "${p.selection.label} · ${p.gameCount} 款游戏"
                is PoolItemPayload.MediaItem -> p.game.title
                is PoolItemPayload.AmbientToyItem -> p.toyTitle
            }
        } else {
            magneticPreviewActive = false
            magneticPreviewGameTitle = null
        }
    }

    private fun findGazedItem(headPos: Vec3, headForward: Vec3): ManagedZeroGItem? {
        var best: ManagedZeroGItem? = null
        var bestT = 3.2f
        val allInteractables = poolItems + ambientToys
        for (item in allInteractables) {
            if (!item.visible) continue
            val s = item.state
            val ox = s.x - headPos.x
            val oy = s.y - headPos.y
            val oz = s.z - headPos.z
            val t = ox * headForward.x + oy * headForward.y + oz * headForward.z
            if (t < 0.20f || t > bestT) continue
            val px = ox - headForward.x * t
            val py = oy - headForward.y * t
            val pz = oz - headForward.z * t
            val r = max(s.halfW, max(s.halfH, s.halfD)) * s.currentScale
            val hitR = r * 1.6f + 0.06f
            if (px * px + py * py + pz * pz <= hitR * hitR) {
                bestT = t
                best = item
            }
        }
        return best
    }

    private fun registerEntityHierarchy(entity: Entity, item: ManagedZeroGItem) {
        entityIdToItem[entity.id] = item
        runCatching {
            if (entity.valid) {
                for (child in entity.getChildren()) {
                    registerEntityHierarchy(child, item)
                }
            }
        }
    }

    private fun unregisterEntityHierarchy(entity: Entity) {
        entityIdToItem.remove(entity.id)
        runCatching {
            if (entity.valid) {
                for (child in entity.getChildren()) {
                    unregisterEntityHierarchy(child)
                }
            }
        }
    }

    private fun resolveItem(entity: Entity?): ManagedZeroGItem? {
        var cur = entity
        var guard = 0
        while (cur != null && guard < 12) {
            if (ignoredTvUiSubtree != null && cur == ignoredTvUiSubtree) {
                return null
            }
            entityIdToItem[cur.id]?.let { return it }
            cur = runCatching {
                if (cur!!.valid) cur!!.getParent() else null
            }.getOrNull()
            guard++
        }
        return null
    }

    private data class MediaMountSpec(
        val assetFile: String,
        val labelW: Float,
        val labelH: Float,
        val labelY: Float,
        val labelZ: Float,
        val radius: Float,
        val labelX: Float = 0f,
        val labelCurveDrop: Float = 0f,
    )

    fun isPortraitFcLabel(game: RetroGame): Boolean =
        game.platform == PlatformType.FC &&
            PlanarGameMediaSpec.isPortraitFcLabelAsset(appContext?.assets, game.id)

    private fun mediaMountSpecFor(platform: PlatformType, useUsNesCart: Boolean = false): MediaMountSpec = when {
        platform == PlatformType.FC && useUsNesCart -> MediaMountSpec("cart_nes.glb", 0.0405f, 0.0635f, 0.0160f, 0.0076f, 0.085f, labelX = 0.0145f)
        platform == PlatformType.FC -> MediaMountSpec("cart_fc.glb", 0.0870f, 0.0430f, -0.0025f, 0.0087f, 0.085f)
        platform == PlatformType.SFC -> MediaMountSpec("cart_sfc.glb", 0.0960f, 0.0300f, 0.0161f, 0.00985f, 0.095f, labelCurveDrop = 0.00195f)
        platform == PlatformType.GBC || platform == PlatformType.GB -> MediaMountSpec("cart_gbc.glb", 0.0438f, 0.0378f, -0.0071f, 0.0035f, 0.070f)
        platform == PlatformType.GBA -> MediaMountSpec("cart_gba.glb", 0.0438f, 0.0222f, -0.0020f, 0.0029f, 0.068f)
        platform == PlatformType.MD -> MediaMountSpec("cart_md.glb", 0.0820f, 0.0470f, 0.0060f, 0.0085f, 0.088f)
        platform == PlatformType.PS1 -> MediaMountSpec("media_ps1.glb", 0.066f, 0.066f, 0.000f, 0.0032f, 0.085f)
        platform == PlatformType.ARCADE -> MediaMountSpec("cart_arcade.glb", 0.064f, 0.044f, 0.006f, 0.0102f, 0.098f)
        else -> MediaMountSpec("cart_sfc.glb", 0.0820f, 0.0420f, 0.0170f, 0.0096f, 0.095f)
    }

    private data class VisualSpec(
        val id: String,
        val label: String,
        val scale: Float,
        val halfW: Float,
        val halfH: Float,
        val halfD: Float,
        val entity: Entity,
        val boxSubEntity: Entity? = null,
        val cartSubEntity: Entity? = null,
    )

    private fun buildVisualForPayload(
        payload: PoolItemPayload,
        idx: Int,
        preloadedMediaShell: Entity? = null,
        preloadedAmiibo: Entity? = null,
        preloadedMediaBundle: PreloadedMediaBundle? = null,
    ): VisualSpec = when (payload) {
        is PoolItemPayload.ConsoleItem -> {
            val profile = ConsoleDockProfile.forPlatform(payload.platform)
            val physSpec = ConsolePhysicalScale.specForPlatform(payload.platform)
            val glb = loadedConsoles[payload.platform]?.let { cloneOrPlaceholder(payload.platform, it) }
            val ent = glb ?: ProceduralMeshFactory.boxEntity(
                name = "pool_console_${payload.platform.name}_$idx",
                width = profile.normalizedSpanMeters,
                height = if (payload.platform == PlatformType.ARCADE) 0.17f else 0.065f,
                depth = 0.14f,
                colorHex = payload.platform.primaryColorHex,
            ).let { (e, res) -> managedMeshes.add(res); e }
            VisualSpec(
                id = "console_${payload.platform.name}",
                label = payload.platform.displayName,
                scale = physSpec.visualScale,
                halfW = physSpec.rawHalfW,
                halfH = physSpec.rawHalfH,
                halfD = physSpec.rawHalfD,
                entity = ent,
            )
        }
        is PoolItemPayload.AmiiboItem -> {
            val amiiboLabel = if (payload.gameCount > 0) {
                "${payload.selection.label} · ${payload.gameCount} 款游戏"
            } else {
                payload.selection.label
            }
            if (preloadedAmiibo != null) {
                val tc = preloadedAmiibo.components[TransformComponent::class.java] ?: TransformComponent()
                tc.setPosition(Vector3(0f, -0.065f, 0f))
                tc.setScaleVector(Vector3(0.92f, 0.92f, 0.92f))
                preloadedAmiibo.components.set(tc)
                startLoopingGlbAnimation(preloadedAmiibo)?.let { managedAnimControllers.add(it) }
                val root = Entity().apply { addChild(preloadedAmiibo) }
                VisualSpec("amiibo_${payload.selection.id}", amiiboLabel, 1.0f, 0.085f, 0.095f, 0.085f, root)
            } else {
                val pedestal = ProceduralMeshFactory.boxEntity(
                    name = "amiibo_base_${payload.selection.id}_$idx",
                    width = 0.11f,
                    height = 0.024f,
                    depth = 0.11f,
                    colorHex = 0xFF1E293B,
                ).let { (e, res) -> managedMeshes.add(res); e }
                val figure = ProceduralMeshFactory.boxEntity(
                    name = "amiibo_fig_${payload.selection.id}_$idx",
                    width = 0.075f,
                    height = 0.10f,
                    depth = 0.075f,
                    colorHex = payload.colorHex,
                ).let { (e, res) -> managedMeshes.add(res); e }.apply {
                    components.set(TransformComponent(Vector3(0f, 0.062f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
                }
                val root = Entity().apply { addChild(pedestal); addChild(figure) }
                VisualSpec("amiibo_${payload.selection.id}", amiiboLabel, 1.0f, 0.080f, 0.090f, 0.080f, root)
            }
        }
        is PoolItemPayload.MediaItem -> {
            val game = payload.game
            val spec = mediaMountSpecFor(game.platform, isPortraitFcLabel(game))
            val frontBmp = preloadedMediaBundle?.front ?: loadCoverBitmap(game, "_front")

            // PS1 displays authentic 3D CD Jewel Case + Separate Full-Bleed Circular PS1 CD Disc side by side!
            // On insert, boxSubEntity (Jewel Case) hides and ONLY the independent PS1 CD Disc slides into the PS1 drive!
            if (game.platform == PlatformType.PS1) {
                val spineBmp = preloadedMediaBundle?.spine ?: loadCoverBitmap(game, "_spine", sampleSize = 2)
                val backBmp = preloadedMediaBundle?.back ?: loadCoverBitmap(game, "_back", sampleSize = 2)
                val discBmp = preloadedMediaBundle?.label ?: loadCoverBitmap(game, "_label") ?: frontBmp
                val bw = 0.126f
                val bh = 0.116f
                val bd = 0.0124f
                val caseGroup = Entity().apply {
                    setName("media_ps1_case_${game.id}_$idx")
                    components.set(TransformComponent(Vector3(-0.024f, 0.006f, -0.018f), EulerAngles(0f, 9f, 0f), Vector3(1f, 1f, 1f)))
                }
                val caseShell = preloadedMediaBundle?.ps1Case
                    ?: runCatching { Entity.load("asset://models/case_ps1_jewel.glb") }.getOrNull()
                    ?: ProceduralMeshFactory.boxEntity(
                        name = "media_ps1_case_body_${game.id}_$idx",
                        width = bw,
                        height = bh,
                        depth = bd,
                        colorHex = 0xFF141820,
                    ).let { (e, res) -> managedMeshes.add(res); e }
                caseGroup.addChild(caseShell)

                val frontTex = if (frontBmp != null) {
                    TextureResource.create(frontBmp).also { managedTextures.add(it) }
                } else {
                    createMediaBoxFrontTexture(game).also { managedTextures.add(it) }
                }
                // Exact clear-plastic window of case_ps1_jewel.glb (X in [-0.0558, +0.0616], Y in [-0.0568, +0.0568]):
                // fills 100% of the transparent plastic front with zero white border while leaving the left black hinge strip uncovered!
                val frontQuad = ProceduralMeshFactory.screenQuadEntity(
                    name = "media_ps1_case_front_${game.id}_$idx",
                    width = 0.1174f,
                    height = 0.1136f,
                    initialTexture = frontTex,
                ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                    components.set(TransformComponent(Vector3(0.0029f, 0f, bd * 0.5f + 0.0007f), EulerAngles(), Vector3(1f, 1f, 1f)))
                }
                caseGroup.addChild(frontQuad)

                val ps1BackTex = if (backBmp != null) {
                    TextureResource.create(backBmp).also { managedTextures.add(it) }
                } else {
                    frontTex
                }
                val backQuad = ProceduralMeshFactory.screenQuadEntity(
                    name = "media_ps1_case_back_${game.id}_$idx",
                    width = bw * 0.945f,
                    height = bh * 0.945f,
                    initialTexture = ps1BackTex,
                ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                    components.set(TransformComponent(Vector3(0f, 0f, -bd * 0.5f - 0.0007f), EulerAngles(0f, 180f, 0f), Vector3(1f, 1f, 1f)))
                }
                caseGroup.addChild(backQuad)

                if (spineBmp != null) {
                    val spineTex = TextureResource.create(spineBmp).also { managedTextures.add(it) }
                    val spineQuad = ProceduralMeshFactory.screenQuadEntity(
                        name = "media_ps1_case_spine_${game.id}_$idx",
                        width = bd * 0.94f,
                        height = bh * 0.96f,
                        initialTexture = spineTex,
                    ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                        components.set(TransformComponent(Vector3(-bw * 0.5f - 0.0007f, 0f, 0f), EulerAngles(0f, -90f, 0f), Vector3(1f, 1f, 1f)))
                    }
                    caseGroup.addChild(spineQuad)
                    val rightSpineQuad = ProceduralMeshFactory.screenQuadEntity(
                        name = "media_ps1_case_spine_r_${game.id}_$idx",
                        width = bd * 0.94f,
                        height = bh * 0.96f,
                        initialTexture = spineTex,
                    ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                        components.set(TransformComponent(Vector3(bw * 0.5f + 0.0007f, 0f, 0f), EulerAngles(0f, 90f, 0f), Vector3(1f, 1f, 1f)))
                    }
                    caseGroup.addChild(rightSpineQuad)
                }

                // Independent 120mm PS1 Optical CD Disc (glossy black underside + 100% full-bleed annular disc artwork!)
                val discGroup = Entity().apply {
                    setName("media_ps1_disc_${game.id}_$idx")
                    components.set(TransformComponent(Vector3(0.048f, -0.010f, 0.024f), EulerAngles(-12f, -8f, 0f), Vector3(1.02f, 1.02f, 1.02f)))
                }
                val discShell = preloadedMediaShell ?: runCatching { Entity.load("asset://models/media_ps1.glb") }.getOrNull()
                if (discShell != null) {
                    discGroup.addChild(discShell)
                }
                val discTex = if (discBmp != null) {
                    TextureResource.create(discBmp).also { managedTextures.add(it) }
                } else {
                    frontTex
                }
                val discArtRing = ProceduralMeshFactory.discRingQuadEntity(
                    name = "media_ps1_disc_art_${game.id}_$idx",
                    innerRadius = 0.0085f,
                    outerRadius = 0.0558f,
                    initialTexture = discTex,
                    segments = 64,
                ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                    components.set(TransformComponent(Vector3(0f, 0f, 0.00095f), EulerAngles(), Vector3(1f, 1f, 1f)))
                }
                discGroup.addChild(discArtRing)

                val root = Entity().apply {
                    addChild(caseGroup)
                    addChild(discGroup)
                }
                VisualSpec(
                    id = "media_${game.id}",
                    label = "${game.title} (PS1)",
                    scale = 1.46f,
                    halfW = max(bw * 0.65f, 0.085f),
                    halfH = max(bh * 0.60f, 0.072f),
                    halfD = 0.044f,
                    entity = root,
                    boxSubEntity = caseGroup,
                    cartSubEntity = discGroup,
                )
            } else {
            // GBA, GBC, GB, FC, SFC & MD all display Retail Game Box + Cartridge side by side (hiding box when inserting naked cart!)
            val showRetailBox = game.platform in RETAIL_BOX_PLATFORMS

            var boxGroup: Entity? = null
            var boxW = 0.092f
            var boxH = 0.092f
            if (showRetailBox) {
                val spineBmp = preloadedMediaBundle?.spine ?: loadCoverBitmap(game, "_spine")
                val backBmp = preloadedMediaBundle?.back ?: loadCoverBitmap(game, "_back")
                val frontAspect = if (frontBmp != null && frontBmp.height > 0) {
                    frontBmp.width.toFloat() / frontBmp.height.toFloat()
                } else {
                    1.48f
                }
                val (bw, bh, bd) = when {
                    frontAspect > 1.28f -> Triple(0.138f, (0.138f / frontAspect).coerceIn(0.082f, 0.112f), 0.024f)
                    frontAspect < 0.92f -> Triple((0.128f * frontAspect).coerceIn(0.088f, 0.118f), 0.128f, 0.024f)
                    else -> Triple(0.116f, (0.116f / frontAspect).coerceIn(0.104f, 0.122f), 0.024f)
                }
                boxW = bw
                boxH = bh
                val bg = Entity().apply {
                    setName("media_box_${game.id}_$idx")
                    components.set(TransformComponent(Vector3(-0.022f, 0.008f, -0.018f), EulerAngles(0f, 9f, 0f), Vector3(1f, 1f, 1f)))
                }
                val boxBody = ProceduralMeshFactory.boxEntity(
                    name = "media_box_body_${game.id}_$idx",
                    width = bw,
                    height = bh,
                    depth = bd,
                    colorHex = game.boxColorHex,
                ).let { (e, res) -> managedMeshes.add(res); e }
                bg.addChild(boxBody)

                val frontTex = if (frontBmp != null) {
                    TextureResource.create(frontBmp).also { managedTextures.add(it) }
                } else {
                    createMediaBoxFrontTexture(game).also { managedTextures.add(it) }
                }
                val frontQuad = ProceduralMeshFactory.screenQuadEntity(
                    name = "media_box_front_${game.id}_$idx",
                    width = bw * 0.992f,
                    height = bh * 0.992f,
                    initialTexture = frontTex,
                ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                    components.set(TransformComponent(Vector3(0f, 0f, bd * 0.5f + 0.0008f), EulerAngles(), Vector3(1f, 1f, 1f)))
                }
                bg.addChild(frontQuad)

                // Back face (-Z): authentic _back.webp when available, seamlessly falling back to frontTex
                val backTex = if (backBmp != null) {
                    TextureResource.create(backBmp).also { managedTextures.add(it) }
                } else {
                    frontTex
                }
                val backQuad = ProceduralMeshFactory.screenQuadEntity(
                    name = "media_box_back_${game.id}_$idx",
                    width = bw * 0.992f,
                    height = bh * 0.992f,
                    initialTexture = backTex,
                ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                    components.set(TransformComponent(Vector3(0f, 0f, -bd * 0.5f - 0.0008f), EulerAngles(0f, 180f, 0f), Vector3(1f, 1f, 1f)))
                }
                bg.addChild(backQuad)

                if (spineBmp != null) {
                    val spineTex = TextureResource.create(spineBmp).also { managedTextures.add(it) }
                    val spineQuad = ProceduralMeshFactory.screenQuadEntity(
                        name = "media_box_spine_${game.id}_$idx",
                        width = bd * 0.98f,
                        height = bh * 0.98f,
                        initialTexture = spineTex,
                    ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                        components.set(TransformComponent(Vector3(-bw * 0.5f - 0.0008f, 0f, 0f), EulerAngles(0f, -90f, 0f), Vector3(1f, 1f, 1f)))
                    }
                    bg.addChild(spineQuad)
                    val rightSpineQuad = ProceduralMeshFactory.screenQuadEntity(
                        name = "media_box_spine_r_${game.id}_$idx",
                        width = bd * 0.98f,
                        height = bh * 0.98f,
                        initialTexture = spineTex,
                    ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                        components.set(TransformComponent(Vector3(bw * 0.5f + 0.0008f, 0f, 0f), EulerAngles(0f, 90f, 0f), Vector3(1f, 1f, 1f)))
                    }
                    bg.addChild(rightSpineQuad)
                }
                boxGroup = bg
            }

            // Physical 3D Cartridge / Disc (centered for non-GBA, right-front alongside box for GBA)
            val cartGroup = Entity().apply {
                setName("media_cart_${game.id}_$idx")
                if (showRetailBox) {
                    components.set(TransformComponent(Vector3(0.046f, -0.014f, 0.026f), EulerAngles(-13f, -7f, 0f), Vector3(1.08f, 1.08f, 1.08f)))
                } else {
                    components.set(TransformComponent(Vector3(0f, 0f, 0f), EulerAngles(-6f, 0f, 0f), Vector3(1.18f, 1.18f, 1.18f)))
                }
            }
            val shell = preloadedMediaShell ?: ProceduralMeshFactory.boxEntity(
                name = "pool_media_${game.id}_$idx",
                width = spec.labelW + 0.020f,
                height = spec.labelH + 0.020f,
                depth = 0.012f,
                colorHex = game.cartColorHex,
            ).let { (e, res) -> managedMeshes.add(res); e }
            cartGroup.addChild(shell)

            val rawLabelBmp = preloadedMediaBundle?.label ?: loadCoverBitmap(game, "_label") ?: frontBmp
            val labelBmp = if (rawLabelBmp != null && game.platform !in setOf(PlatformType.PS1, PlatformType.GBA, PlatformType.GBC, PlatformType.GB, PlatformType.MD, PlatformType.FC)) {
                CartridgeLabelComposer.composeProportionalLabel(
                    src = rawLabelBmp,
                    targetAspect = spec.labelW / spec.labelH.coerceAtLeast(0.001f),
                    accentColorHex = game.accentColorHex,
                )
            } else {
                rawLabelBmp
            }
            val labelTex = if (labelBmp != null) {
                TextureResource.create(labelBmp).also { managedTextures.add(it) }
            } else {
                createMediaLabelTexture(game).also { managedTextures.add(it) }
            }
            val labelEnt = ProceduralMeshFactory.curvedLabelEntity(
                name = "pool_media_lbl_${game.id}_$idx",
                width = spec.labelW,
                height = spec.labelH,
                curveDropMeters = spec.labelCurveDrop,
                initialTexture = labelTex,
            ).let { (e, res, _) -> managedMeshes.add(res); e }.apply {
                components.set(TransformComponent(Vector3(spec.labelX, spec.labelY, spec.labelZ), EulerAngles(), Vector3(1f, 1f, 1f)))
            }
            cartGroup.addChild(labelEnt)

            val root = Entity().apply {
                boxGroup?.let { addChild(it) }
                addChild(cartGroup)
            }
            val hw = if (showRetailBox) max(boxW * 0.65f, 0.082f) else max(spec.labelW * 0.72f, 0.056f)
            val hh = if (showRetailBox) max(boxH * 0.60f, 0.068f) else max(spec.labelH * 0.72f, 0.056f)
            VisualSpec(
                id = "media_${game.id}",
                label = "${game.title} (${game.platform.shortCode})",
                scale = if (showRetailBox) 1.45f else 1.62f,
                halfW = hw,
                halfH = hh,
                halfD = if (showRetailBox) 0.048f else 0.028f,
                entity = root,
                boxSubEntity = boxGroup,
                cartSubEntity = cartGroup,
            )
            }
        }
        is PoolItemPayload.AmbientToyItem -> {
            val ent = ProceduralMeshFactory.boxEntity(
                name = "pool_toy_${idx}",
                width = 0.06f,
                height = 0.06f,
                depth = 0.06f,
                colorHex = 0xFFFACC15,
            ).let { (e, res) -> managedMeshes.add(res); e }
            VisualSpec("toy_$idx", payload.toyTitle, 1.0f, 0.03f, 0.03f, 0.03f, ent)
        }
    }

    private fun cloneOrPlaceholder(platform: PlatformType, glb: Entity): Entity? {
        runCatching { glb.getParent()?.removeChild(glb) }
        val comOffsetY = when (platform) {
            PlatformType.ARCADE -> -0.08f
            PlatformType.GBC -> -0.055f
            PlatformType.GBA -> -0.037f
            else -> -0.02f
        }
        val tc = glb.components[TransformComponent::class.java] ?: TransformComponent()
        tc.setPosition(Vector3(0f, comOffsetY, 0f))
        glb.components.set(tc)
        return glb
    }

    private fun loadCoverBitmap(game: RetroGame, suffix: String, sampleSize: Int = 1): Bitmap? {
        // 1. Hardware-ID-first local cover lookup (serial -> CRC32 -> canonical ID -> title -> filename)
        val localFile = RomResolver.findLocalCoverForGame(game, suffix)
        if (localFile != null) {
            runCatching {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    if (sampleSize > 1) inSampleSize = sampleSize
                }
                BitmapFactory.decodeFile(localFile.absolutePath, opts)
            }.getOrNull()?.let { return it }
        }
        // 2. Bundled high-res cover asset (also auto-linked for renamed Real Mode ROMs via hardware ID!)
        return loadBundledCoverBitmap("${game.id}$suffix.webp", sampleSize)
    }

    private fun loadBundledCoverBitmap(fileName: String, sampleSize: Int = 1): Bitmap? {
        val ctx = appContext ?: return null
        return runCatching {
            ctx.assets.open("game_covers/$fileName").use { stream ->
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    if (sampleSize > 1) inSampleSize = sampleSize
                }
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }

    private fun createMediaBoxFrontTexture(game: RetroGame): TextureResource {
        val (w, h) = when (game.platform) {
            PlatformType.GBA -> 320 to 216
            PlatformType.FC -> 300 to 228
            PlatformType.PS1 -> 256 to 256
            else -> 240 to 300
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.DEFAULT_BOLD
        }

        when (game.platform) {
            PlatformType.FC -> {
                // Famicom cream & crimson Japanese box
                c.drawColor(0xFFF4EDE0.toInt())
                p.color = 0xFF991B1B.toInt()
                c.drawRect(0f, 0f, w.toFloat(), 46f, p)
                p.color = 0xFFD97706.toInt()
                c.drawRect(0f, 46f, w.toFloat(), 54f, p)
                p.color = 0xFF7F1D1D.toInt()
                c.drawRoundRect(RectF(18f, 68f, w - 18f, h - 54f), 10f, 10f, p)
                p.color = 0x33FDE68A
                c.drawRect(18f, 92f, w - 18f, 104f, p)
                tp.color = 0xFFFEF3C7.toInt(); tp.textSize = 20f
                c.drawText("FAMICOM · 8-BIT", 16f, 30f, tp)
                tp.color = 0xFF7F1D1D.toInt(); tp.textSize = 22f
                c.drawText(game.title.take(12), 18f, h - 20f, tp)
            }
            PlatformType.SFC -> {
                // Super Famicom silver-grey with iconic 4-color dots
                c.drawColor(0xFFD6DAE2.toInt())
                p.color = 0xFF334155.toInt()
                c.drawRect(0f, 0f, w.toFloat(), 52f, p)
                val dots = intArrayOf(0xFFEF4444.toInt(), 0xFFFACC15.toInt(), 0xFF3B82F6.toInt(), 0xFF22C55E.toInt())
                dots.forEachIndexed { i, col ->
                    p.color = col
                    c.drawCircle(w - 84f + i * 20f, 26f, 7f, p)
                }
                p.color = 0xFF1E293B.toInt()
                c.drawRoundRect(RectF(16f, 68f, w - 16f, h - 64f), 12f, 12f, p)
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 18f
                c.drawText("SUPER FAMICOM", 14f, 32f, tp)
                tp.color = 0xFF0F172A.toInt(); tp.textSize = 21f
                c.drawText(game.title.take(10), 16f, h - 26f, tp)
            }
            PlatformType.MD -> {
                // Mega Drive black grid + crimson diagonal slash
                c.drawColor(0xFF0B0F19.toInt())
                p.color = 0xFF1E293B.toInt(); p.strokeWidth = 2f
                var gx = 0f
                while (gx < w) { c.drawLine(gx, 0f, gx, h.toFloat(), p); gx += 20f }
                var gy = 0f
                while (gy < h) { c.drawLine(0f, gy, w.toFloat(), gy, p); gy += 20f }
                p.color = 0xFFDC2626.toInt()
                c.drawRect(0f, 0f, w.toFloat(), 44f, p)
                p.color = 0xFF334155.toInt()
                c.drawRoundRect(RectF(16f, 60f, w - 16f, h - 62f), 8f, 8f, p)
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 19f
                c.drawText("MEGA DRIVE 16-BIT", 14f, 29f, tp)
                tp.color = 0xFFF8FAFC.toInt(); tp.textSize = 21f
                c.drawText(game.title.take(10), 16f, h - 24f, tp)
            }
            PlatformType.PS1 -> {
                // PlayStation square jewel case with black left spine & holo disc art
                c.drawColor(0xFF0F172A.toInt())
                p.color = 0xFF020617.toInt()
                c.drawRect(0f, 0f, 38f, h.toFloat(), p)
                p.shader = LinearGradient(40f, 0f, w.toFloat(), h.toFloat(), 0xFF1D4ED8.toInt(), 0xFF0EA5E9.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(RectF(48f, 16f, w - 14f, h - 62f), 10f, 10f, p)
                p.shader = null
                // Holographic CD emblem
                val cx = 48f + (w - 62f) * 0.5f
                val cy = 16f + (h - 78f) * 0.5f
                p.color = 0x44FFFFFF
                c.drawCircle(cx, cy, 52f, p)
                p.color = 0xFF0F172A.toInt()
                c.drawCircle(cx, cy, 14f, p)
                tp.color = 0xFFE2E8F0.toInt(); tp.textSize = 17f
                c.drawText("PlayStation · CD-ROM", 48f, h - 36f, tp)
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 20f
                c.drawText(game.title.take(10), 48f, h - 12f, tp)
            }
            PlatformType.GB -> {
                // Original DMG Game Boy warm grey + olive dot-matrix window
                c.drawColor(0xFFD6D3CD.toInt())
                p.color = 0xFF7E22CE.toInt()
                c.drawRect(0f, 0f, w.toFloat(), 40f, p)
                p.color = 0xFF52525B.toInt()
                c.drawRoundRect(RectF(16f, 54f, w - 16f, h - 68f), 12f, 12f, p)
                p.color = 0xFF8BAC0F.toInt()
                c.drawRoundRect(RectF(28f, 66f, w - 28f, h - 80f), 6f, 6f, p)
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 19f
                c.drawText("GAME BOY · DMG", 14f, 27f, tp)
                tp.color = 0xFF1E293B.toInt(); tp.textSize = 20f
                c.drawText(game.title.take(10), 16f, h - 28f, tp)
            }
            PlatformType.GBC -> {
                // Game Boy Color vibrant rainbow top header + atomic purple body
                c.drawColor(0xFF1E1B4B.toInt())
                p.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0xFFEF4444.toInt(), 0xFFF59E0B.toInt(), 0xFF10B981.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt()), null, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), 46f, p)
                p.shader = null
                p.color = 0xFF312E81.toInt()
                c.drawRoundRect(RectF(16f, 60f, w - 16f, h - 62f), 14f, 14f, p)
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 19f
                c.drawText("GAME BOY COLOR", 14f, 30f, tp)
                tp.color = 0xFFE0E7FF.toInt(); tp.textSize = 20f
                c.drawText(game.title.take(10), 16f, h - 24f, tp)
            }
            PlatformType.GBA -> {
                // Game Boy Advance landscape box with indigo left vertical bar
                c.drawColor(0xFF1E1B4B.toInt())
                p.color = 0xFF4338CA.toInt()
                c.drawRect(0f, 0f, 52f, h.toFloat(), p)
                p.shader = LinearGradient(52f, 0f, w.toFloat(), h.toFloat(), 0xFF0F172A.toInt(), 0xFF1D4ED8.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(RectF(62f, 16f, w - 14f, h - 52f), 12f, 12f, p)
                p.shader = null
                tp.color = 0xFF93C5FD.toInt(); tp.textSize = 18f
                c.drawText("GAME BOY ADVANCE", 66f, 44f, tp)
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 22f
                c.drawText(game.title.take(12), 62f, h - 18f, tp)
            }
            PlatformType.ARCADE -> {
                // Arcade neon marquee card
                c.drawColor(0xFF09090B.toInt())
                p.shader = LinearGradient(0f, 0f, w.toFloat(), 48f, 0xFFDB2777.toInt(), 0xFFF59E0B.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), 48f, p)
                p.shader = null
                p.color = 0xFF18181B.toInt()
                c.drawRoundRect(RectF(14f, 62f, w - 14f, h - 62f), 10f, 10f, p)
                p.color = 0xFFEC4899.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 3f
                c.drawRoundRect(RectF(14f, 62f, w - 14f, h - 62f), 10f, 10f, p)
                p.style = Paint.Style.FILL
                tp.color = 0xFFFFFFFF.toInt(); tp.textSize = 19f
                c.drawText("ARCADE · MVS/CPS", 14f, 31f, tp)
                tp.color = 0xFFFDE047.toInt(); tp.textSize = 20f
                c.drawText(game.title.take(10), 16f, h - 24f, tp)
            }
            else -> {
                c.drawColor((0xFF000000L or (game.boxColorHex and 0xFFFFFFL)).toInt())
                p.color = (0xFF000000L or (game.accentColorHex and 0xFFFFFFL)).toInt()
                c.drawRect(0f, 0f, w.toFloat(), 44f, p)
                tp.textSize = 20f
                c.drawText(game.platform.shortCode, 16f, 30f, tp)
                c.drawText(game.title.take(10), 16f, h - 24f, tp)
            }
        }
        return TextureResource.create(bmp)
    }

    private fun createMediaLabelTexture(game: RetroGame): TextureResource {
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.DEFAULT_BOLD
        }
        when (game.platform) {
            PlatformType.PS1 -> {
                // Circular holographic PS1 CD disc label
                c.drawColor(0xFF020617.toInt())
                p.shader = LinearGradient(0f, 0f, 160f, 160f, 0xFF38BDF8.toInt(), 0xFFA855F7.toInt(), Shader.TileMode.CLAMP)
                c.drawCircle(80f, 80f, 74f, p)
                p.shader = null
                p.color = 0xFF0F172A.toInt()
                c.drawCircle(80f, 80f, 20f, p)
                p.color = 0xFF94A3B8.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 3f
                c.drawCircle(80f, 80f, 22f, p)
                p.style = Paint.Style.FILL
                tp.textSize = 14f
                c.drawText("PS1 DISC", 44f, 44f, tp)
                c.drawText(game.title.take(8), 32f, 128f, tp)
            }
            PlatformType.FC -> {
                c.drawColor(0xFF991B1B.toInt())
                p.color = 0xFFF59E0B.toInt()
                c.drawRect(0f, 0f, 160f, 28f, p)
                tp.textSize = 15f
                c.drawText("FC CARTRIDGE", 12f, 20f, tp)
                tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 96f, tp)
            }
            PlatformType.SFC -> {
                c.drawColor(0xFF1E293B.toInt())
                p.color = 0xFF475569.toInt()
                c.drawRect(0f, 0f, 160f, 30f, p)
                tp.textSize = 15f
                c.drawText("SFC · 16-BIT", 12f, 21f, tp)
                tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
            PlatformType.MD -> {
                c.drawColor(0xFF09090B.toInt())
                p.color = 0xFFDC2626.toInt()
                c.drawRect(0f, 0f, 160f, 28f, p)
                tp.textSize = 15f
                c.drawText("MEGA DRIVE", 12f, 20f, tp)
                tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
            PlatformType.GB -> {
                c.drawColor(0xFF8BAC0F.toInt())
                p.color = 0xFF306230.toInt()
                c.drawRect(0f, 0f, 160f, 30f, p)
                tp.color = 0xFF9BBC0F.toInt(); tp.textSize = 15f
                c.drawText("GAME BOY", 12f, 21f, tp)
                tp.color = 0xFF0F380F.toInt(); tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
            PlatformType.GBC -> {
                c.drawColor(0xFF312E81.toInt())
                p.shader = LinearGradient(0f, 0f, 160f, 0f, 0xFFEC4899.toInt(), 0xFF06B6D4.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, 160f, 30f, p)
                p.shader = null
                tp.textSize = 15f
                c.drawText("GB COLOR", 12f, 21f, tp)
                tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
            PlatformType.GBA -> {
                c.drawColor(0xFF1E1B4B.toInt())
                p.color = 0xFF4F46E5.toInt()
                c.drawRect(0f, 0f, 160f, 30f, p)
                tp.textSize = 15f
                c.drawText("GBA · 32-BIT", 12f, 21f, tp)
                tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
            PlatformType.ARCADE -> {
                c.drawColor(0xFF18181B.toInt())
                p.color = 0xFFDB2777.toInt()
                c.drawRect(0f, 0f, 160f, 30f, p)
                tp.textSize = 15f
                c.drawText("ARCADE ROM", 12f, 21f, tp)
                tp.color = 0xFFFDE047.toInt(); tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
            else -> {
                c.drawColor(0xFF0F172A.toInt())
                p.color = (0xFF000000L or (game.accentColorHex and 0xFFFFFFL)).toInt()
                c.drawRect(0f, 0f, 160f, 30f, p)
                tp.textSize = 15f
                c.drawText(game.platform.shortCode, 12f, 21f, tp)
                tp.textSize = 16f
                c.drawText(game.title.take(9), 12f, 98f, tp)
            }
        }
        return TextureResource.create(bmp)
    }

    private fun destroyPoolItemList(items: List<ManagedZeroGItem>) {
        val holdEnt = handoffHoldEntity
        val entitySet = items.map { it.entity }.toHashSet()
        loadedConsoles.values.forEach { glb ->
            runCatching {
                val p = glb.getParent()
                if (p != null && p !== holdEnt && p in entitySet) {
                    p.removeChild(glb)
                }
            }
        }
        var despawnRings = 0
        items.forEach { item ->
            if (item.visible && despawnRings < 4) {
                spawnShockwaveRing(item.state.pos, intensity = 0.72f, accentCyan = false)
                despawnRings++
            }
            item.state.alive = false
            unregisterEntityHierarchy(item.entity)
            runCatching { item.entity.stopAllAnimations() }
            runCatching { item.entity.removeFromParent() }
            runCatching { item.entity.destroy(true) }
        }
    }

    private fun clearCurrentBodies() {
        activeTakeover = null
        val myGen = poolRebuildGeneration.incrementAndGet()
        if (draggedItem != tvItem && draggedItem != dockItem) {
            draggedItem = null
        }
        managedAnimControllers.forEach { ctrl ->
            runCatching { ctrl.stop() }
            runCatching { ctrl.close() }
        }
        managedAnimControllers.clear()
        stagePoolCache.values.forEach { cached -> destroyPoolItemList(cached.items) }
        stagePoolCache.clear()
        destroyPoolItemList(poolItems)
        poolItems.clear()
        currentPoolStage = null
        currentPoolSignature = null
        entityIdToItem.clear()
        tvItem?.let { entityIdToItem[it.entity.id] = it }
        dockItem?.let { entityIdToItem[it.entity.id] = it }
        ambientToys.forEach { toy -> registerEntityHierarchy(toy.entity, toy) }

        managedShapes.forEach { runCatching { it.close() } }
        managedShapes.clear()
        managedPhysicsMats.forEach { runCatching { it.close() } }
        managedPhysicsMats.clear()
        managedTextures.forEach { runCatching { it.close() } }
        managedTextures.clear()
    }

    private fun clearRipples() {
        for (ring in activeRipples) {
            runCatching {
                if (ring.entity.valid) {
                    ring.entity.removeFromParent()
                    ring.entity.destroy(true)
                }
            }
            runCatching { if (ring.material.valid) ring.material.close() }
        }
        activeRipples.clear()
    }

    fun release() {
        runCatching { propIoScope.cancel() }
        draggedItem = null
        fingerGunSystem.release()
        clearCurrentBodies()
        clearRipples()
        ambientToys.forEach { toy ->
            toy.state.alive = false
            runCatching { toy.entity.removeFromParent() }
            runCatching { toy.entity.destroy(true) }
        }
        ambientToys.clear()
        toysSpawned = false
        ambientShapes.forEach { runCatching { it.close() } }
        ambientShapes.clear()
        ambientPhysicsMats.forEach { runCatching { it.close() } }
        ambientPhysicsMats.clear()
        managedMeshes.forEach { runCatching { it.close() } }
        managedMeshes.clear()
        runCatching { sharedRippleMesh?.takeIf { it.valid }?.close() }
        sharedRippleMesh = null
        runCatching {
            if (rootEntity.valid) {
                rootEntity.removeFromParent()
                rootEntity.destroy(true)
            }
        }
        tvItem = null
        dockItem = null
        entityIdToItem.clear()
    }

    private fun isValidTrackingPos(v: Vector3): Boolean =
        v.x.isFinite() && v.y.isFinite() && v.z.isFinite() && (v.x * v.x + v.y * v.y + v.z * v.z > 1e-4f)

    private fun fmt(v: Vec3): String =
        String.format("(%.2f,%.2f,%.2f)", v.x, v.y, v.z)
}
