package com.yuha.picoretromuseum.spatial3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.yuha.picoretromuseum.model.AspectRatioMode
import com.yuha.picoretromuseum.model.ConsoleDockProfile
import com.yuha.picoretromuseum.model.DockPoseStyle
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.ImmersiveStage
import com.yuha.picoretromuseum.model.DockedAmiiboSelection
import com.yuha.picoretromuseum.model.MediaKind
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.ScreenCurvatureKind
import com.yuha.picoretromuseum.model.TvCurvedScreenMath
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Holds and updates ECS entities for the 4 customizable open-deck Console Dock skins,
 * normalized docked console/Amiibo/media, TV frame/screen, Mario ? Block, and scene backdrops.
 */
enum class DockPhysicalButton {
    APPEARANCE,
    SETTINGS,
}

enum class DockGuideArrowTarget {
    NONE,
    CONSOLE_SLOT,
    AMIIBO_SLOT,
    CARTRIDGE_SLOT,
}

class ImmersiveSceneRig(
    private val assetManager: android.content.res.AssetManager? = null,
    private val addEntity: (Entity) -> Unit,
) {
    private val managedMeshes = mutableListOf<MeshResource>()
    private val managedTextures = mutableListOf<TextureResource>()
    private val managedShapes = mutableListOf<ShapeResource>()
    private val managedPhysicsMats = mutableListOf<PhysicsMaterialResource>()

    lateinit var tvRoot: Entity
        private set
    lateinit var tvFrame: Entity
        private set
    lateinit var tvScreen: Entity
        private set
    lateinit var tvScreenMat: UnlitMaterial
        private set
    private var tvChassisGlbEntity: Entity? = null
    private var tvChassisFallback: Entity? = null
    private var tvScreenBackdrop: Entity? = null
    private var tvScreenMeshRes: MeshResource? = null
    private var tvBackdropMeshRes: MeshResource? = null
    private var tvAppliedGeometryKey: String? = null

    lateinit var dockRoot: Entity
        private set
    private var dockGlbEntity: Entity? = null
    private var dockDeckEntity: Entity? = null
    private var dockRingLeft: Entity? = null
    private var dockRingRight: Entity? = null
    private var dockConsoleEntity: Entity? = null
    private var dockConsoleGlbEntity: Entity? = null
    private var ps1LidEntity: Entity? = null
    private var ps1LidAngleDeg: Float = 0f
    private var ps1LidOpenHoldSec: Float = 0f
    private var ps1DiscSpinDeg: Float = 0f
    private var dockAmiiboEntity: Entity? = null
    private var dockAmiiboAnimController: AnimationPlaybackController? = null
    private var dockMediaEntity: Entity? = null
    private var dockMediaPlatform: PlatformType? = null
    private var dockMediaSlotBasePos: Vector3 = Vector3(0f, 0.072f, -0.010f)
    private var dockMediaSlotPitchDeg: Float = -10f
    private var dockMediaStickerMeshRes: MeshResource? = null
    private var dockMediaStickerTexRes: TextureResource? = null
    private var mediaInsertAnimSec: Float = 1f
    private var mediaEjecting: Boolean = false
    private var mediaEjectAnimSec: Float = 0f
    private var mediaEjectOnComplete: (() -> Unit)? = null
    private var consoleEjecting: Boolean = false
    private var consoleEjectAnimSec: Float = 0f
    private var consoleEjectOnComplete: (() -> Unit)? = null
    private var consoleEjectHoldRemainSec: Float = 0f
    private var consoleEjectBasePos: Vector3 = Vector3(-0.092f, 0.025f, -0.006f)
    private var consoleEjectBasePitch: Float = 0f
    private var magneticHaloEntity: Entity? = null
    private var dockDemoNoticeEntity: Entity? = null
    private var dockDemoNoticeMeshRes: MeshResource? = null
    private var dockDemoNoticeTexRes: TextureResource? = null
    private var guideArrowRoot: Entity? = null
    private var guideArrowGlbEntity: Entity? = null
    private val dockButtonEntities = mutableMapOf<DockPhysicalButton, Entity>()
    private val dockButtonPressSec = mutableMapOf<DockPhysicalButton, Float>()

    lateinit var marioBlockRoot: Entity
        private set
    lateinit var galaxyExitBeaconRoot: Entity
        private set
    private var galaxyExitBeaconModel: Entity? = null
    private var marioBlockCube: Entity? = null
    private var marioBlockMat: UnlitMaterial? = null
    private var marioBlockTopBotMat: UnlitMaterial? = null
    private var marioCoinEntity: Entity? = null
    private var currentMarioBlockEmpty: Boolean? = null
    private var currentTvIdleStage: ImmersiveStage? = null

    lateinit var tvShowcaseRoot: Entity
        private set
    private val showcaseSlotRoots = mutableMapOf<PlatformType, Entity>()
    private val showcaseSlotWorldPos = mutableMapOf<PlatformType, Vec3>()
    private val showcaseMotions = mutableMapOf<PlatformType, ShowcaseConsoleMotion>()
    private data class ConsoleMiniScreenRig(
        val entity: Entity,
        val material: UnlitMaterial,
        val meshRes: MeshResource,
        var lastAppliedTex: TextureResource? = null,
    )
    private val consoleMiniScreens = mutableMapOf<PlatformType, ConsoleMiniScreenRig>()
    private var showcaseHighlightRing: Entity? = null
    private var committedTvPos: Vec3? = null
    private var committedTvYawDeg: Float = 0f
    private var committedTvSkin: TvSkinStyle? = null
    private var committedTvScale: Float = 1f
    private var showcaseDragTracker = KotodamaDragTracker()

    private data class ShowcaseConsoleMotion(
        var x: Float = 0f,
        var y: Float = 0.8f,
        var z: Float = -1.2f,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var vz: Float = 0f,
        var pitchDeg: Float = 0f,
        var yawDeg: Float = 0f,
        var rollDeg: Float = 0f,
        var angVelPitch: Float = 0f,
        var angVelYaw: Float = 0f,
        var angVelRoll: Float = 0f,
        var scale: Float = 1f,
        var initialized: Boolean = false,
        var isDragged: Boolean = false,
        var freeFloatSec: Float = -1f, // >= 0 while floating freely after throw; auto-returns after 2.8s
    )

    private var currentBuiltDockSkin: DockSkinStyle? = null
    private var currentBuiltDockedConsole: PlatformType? = null
    private var currentBuiltDockedConsoleIsGlb = false
    private var currentBuiltAmiiboId: String? = null
    private var currentBuiltAmiiboIsGlb = false
    private var currentBuiltGameId: String? = null
    private var currentBuiltMediaIsGlb = false
    private var currentBuiltTvSkin: TvSkinStyle? = null

    fun currentDockedConsoleEntity(): Entity? = dockConsoleEntity
    fun currentDockedAmiiboEntity(): Entity? = dockAmiiboEntity
    fun currentDockedMediaEntity(): Entity? = dockMediaEntity

    fun isDescendantOf(entity: Entity?, ancestor: Entity?): Boolean {
        if (entity == null || ancestor == null) return false
        var cur: Entity? = entity
        var guard = 0
        while (cur != null && guard < 12) {
            if (cur == ancestor) return true
            cur = cur.getParent()
            guard++
        }
        return false
    }

    fun updateGalaxyExitBeacon(visible: Boolean, basePos: Vec3, timeSec: Float) {
        if (!::galaxyExitBeaconRoot.isInitialized) return
        if (galaxyExitBeaconRoot.enabled != visible) {
            galaxyExitBeaconRoot.enabled = visible
        }
        if (!visible) return
        val bobY = kotlin.math.sin(timeSec * 2.2f) * 0.008f
        val spinYaw = (timeSec * 38f) % 360f
        ensureTransform(galaxyExitBeaconRoot).apply {
            setPosition(Vector3(basePos.x, basePos.y + 0.06f + bobY, basePos.z))
            setEulerAngles(EulerAngles(0f, spinYaw, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
    }

    private data class DockSlotGeometry(
        val consoleX: Float,
        val consoleTopY: Float,
        val consoleZ: Float,
        val amiiboX: Float,
        val amiiboTopY: Float,
        val amiiboZ: Float,
    )

    private fun slotGeometryFor(skin: DockSkinStyle?): DockSlotGeometry = when (skin) {
        // Exact millimeter-measured console pad & Amiibo glowing ring centers from each dock_*.glb!
        // ORBITAL_RING = dock_fc.glb
        DockSkinStyle.ORBITAL_RING -> DockSlotGeometry(
            consoleX = -0.092f, consoleTopY = 0.024f, consoleZ = 0.010f,
            amiiboX = 0.132f, amiiboTopY = 0.041f, amiiboZ = 0.005f,
        )
        // RETRO_HIFI_WALNUT = dock_sfc.glb
        DockSkinStyle.RETRO_HIFI_WALNUT -> DockSlotGeometry(
            consoleX = -0.092f, consoleTopY = 0.025f, consoleZ = 0.002f,
            amiiboX = 0.132f, amiiboTopY = 0.035f, amiiboZ = -0.018f,
        )
        // FAMICOM_TECH = dock_gbc.glb
        DockSkinStyle.FAMICOM_TECH -> DockSlotGeometry(
            consoleX = -0.092f, consoleTopY = 0.026f, consoleZ = -0.006f,
            amiiboX = 0.134f, amiiboTopY = 0.035f, amiiboZ = -0.012f,
        )
        // CRYSTAL_PCB_GLASS = dock_ps2.glb
        DockSkinStyle.CRYSTAL_PCB_GLASS -> DockSlotGeometry(
            consoleX = -0.094f, consoleTopY = 0.0255f, consoleZ = -0.004f,
            amiiboX = 0.132f, amiiboTopY = 0.037f, amiiboZ = -0.012f,
        )
        null -> DockSlotGeometry(
            consoleX = -0.092f, consoleTopY = 0.025f, consoleZ = 0.000f,
            amiiboX = 0.132f, amiiboTopY = 0.036f, amiiboZ = -0.012f,
        )
    }

    /** Mounts the real 3D Console `.glb` flush and dead-center on the left console pad of [dockRoot]. */
    fun applyDockedConsoleGlb(platform: PlatformType, glbEntity: Entity) {
        currentBuiltDockedConsole = platform
        currentBuiltDockedConsoleIsGlb = true
        runCatching { dockConsoleEntity?.destroy(true) }
        dockConsoleEntity = null
        dockConsoleGlbEntity = null
        ps1LidEntity = null
        ps1LidAngleDeg = 0f
        ps1LidOpenHoldSec = 0f

        val slot = slotGeometryFor(currentBuiltDockSkin)
        val profile = ConsoleDockProfile.forPlatform(platform)
        val physSpec = ConsolePhysicalScale.specForPlatform(platform)
        val dockScale = physSpec.visualScale * 0.86f
        val pitch = when (profile.poseStyle) {
            DockPoseStyle.HANDHELD_TILTED -> -profile.tiltPitchDeg + 45f
            else -> 0f
        }
        val wrapper = Entity().apply {
            setName("docked_console_glb_${platform.name}")
        }
        // Auto-ground GLB bottom flush to Y=0 and horizontally center to (0,0) inside wrapper
        val bounds = runCatching { glbEntity.getVisualBounds(glbEntity, true, false) }.getOrNull()
        val offX = if (bounds != null && bounds.halfExtent.x > 1e-4f) -bounds.center.x * dockScale else 0f
        val offY = if (bounds != null && bounds.halfExtent.y > 1e-4f) -(bounds.center.y - bounds.halfExtent.y) * dockScale else 0f
        val offZ = if (bounds != null && bounds.halfExtent.z > 1e-4f) -bounds.center.z * dockScale else 0f
        ensureTransform(glbEntity).apply {
            setPosition(Vector3(offX, offY, offZ))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(dockScale, dockScale, dockScale))
        }
        wrapper.addChild(glbEntity)
        // Attach live mini-screen overlay onto docked GBA / GBC / ARCADE console on the Dock
        consoleMiniScreens.remove(platform)?.let { old ->
            runCatching { old.entity.destroy(true) }
            runCatching { old.meshRes.close() }
        }
        attachConsoleMiniScreenIfSupported(platform, glbEntity)
        if (platform == PlatformType.PS1) {
            runCatching { Entity.load("asset://models/ps1_lid.glb") }.getOrNull()?.let { lid ->
                lid.components.set(
                    TransformComponent(
                        Vector3(-0.0001f, 0.0266f, -0.0503f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    ),
                )
                glbEntity.addChild(lid)
                ps1LidEntity = lid
            }
        }
        dockConsoleGlbEntity = glbEntity
        wrapper.components.set(
            TransformComponent(
                Vector3(slot.consoleX, slot.consoleTopY, slot.consoleZ),
                EulerAngles(pitch, 0f, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        makeInteractableBox(
            entity = wrapper,
            width = (physSpec.rawHalfW * 2f * dockScale).coerceAtLeast(0.10f),
            height = (physSpec.rawHalfH * 2f * dockScale).coerceAtLeast(0.06f),
            depth = (physSpec.rawHalfD * 2f * dockScale).coerceAtLeast(0.08f),
        )
        dockRoot.addChild(wrapper)
        dockConsoleEntity = wrapper
    }

    /** Mounts the real 3D Amiibo Diorama `.glb` flush and dead-center on the right circular Amiibo ring of [dockRoot]. */
    fun applyDockedAmiiboGlb(amiiboKey: String, glbEntity: Entity) {
        currentBuiltAmiiboId = amiiboKey
        currentBuiltAmiiboIsGlb = true
        runCatching { dockAmiiboAnimController?.stop() }
        runCatching { dockAmiiboAnimController?.close() }
        dockAmiiboAnimController = null
        runCatching { dockMediaStickerMeshRes?.close() }
        dockMediaStickerMeshRes = null
        runCatching { dockMediaStickerTexRes?.close() }
        dockMediaStickerTexRes = null
        runCatching { dockAmiiboEntity?.stopAllAnimations() }
        runCatching { dockAmiiboEntity?.destroy(true) }
        dockAmiiboEntity = null

        val slot = slotGeometryFor(currentBuiltDockSkin)
        val wrapper = Entity().apply {
            setName("docked_amiibo_glb_$amiiboKey")
        }
        // Measure diorama bounds so any 2m-unit or 0.1m-unit GLB scales cleanly to fit the 10.6cm circular Amiibo ring
        // with its exact bottom sitting flush on top of the ring (Y = 0 in wrapper -> slot.amiiboTopY on dock).
        val bounds = runCatching { glbEntity.getVisualBounds(glbEntity, true, false) }.getOrNull()
        val rawSpanXZ = if (bounds != null) kotlin.math.max(bounds.halfExtent.x * 2f, bounds.halfExtent.z * 2f) else 0f
        val targetDiameter = 0.106f
        val fitScale = if (rawSpanXZ > 1e-3f) (targetDiameter / rawSpanXZ).coerceIn(0.02f, 1.25f) else 0.056f
        val offX = if (bounds != null && rawSpanXZ > 1e-3f) -bounds.center.x * fitScale else 0f
        val offY = if (bounds != null && bounds.halfExtent.y > 1e-4f) -(bounds.center.y - bounds.halfExtent.y) * fitScale else 0.056f
        val offZ = if (bounds != null && rawSpanXZ > 1e-3f) -bounds.center.z * fitScale else 0f

        val tc = glbEntity.components[TransformComponent::class.java] ?: TransformComponent()
        tc.setPosition(Vector3(offX, offY, offZ))
        tc.setScaleVector(Vector3(fitScale, fitScale, fitScale))
        glbEntity.components.set(tc)
        wrapper.addChild(glbEntity)
        wrapper.components.set(
            TransformComponent(
                Vector3(slot.amiiboX, slot.amiiboTopY, slot.amiiboZ),
                EulerAngles(),
                Vector3(1f, 1f, 1f),
            ),
        )
        makeInteractableBox(wrapper, 0.12f, 0.13f, 0.12f)
        dockRoot.addChild(wrapper)
        dockAmiiboAnimController = startLoopingGlbAnimation(glbEntity)
        dockAmiiboEntity = wrapper
    }

    /** Mounts the real 3D Cartridge / Optical Disc `.glb` directly into the active showcase console in front of the TV with a smooth slide-in animation. */
    fun applyDockedMediaGlb(
        gameId: String,
        platform: PlatformType,
        glbEntity: Entity,
        coverBitmap: Bitmap? = null,
        useUsNesCart: Boolean = false,
    ) {
        currentBuiltGameId = gameId
        currentBuiltMediaIsGlb = true
        mediaEjecting = false
        mediaEjectAnimSec = 0f
        mediaEjectOnComplete = null
        runCatching { dockMediaEntity?.destroy(true) }
        dockMediaEntity = null
        runCatching { dockMediaStickerMeshRes?.close() }
        dockMediaStickerMeshRes = null
        runCatching { dockMediaStickerTexRes?.close() }
        dockMediaStickerTexRes = null

        val wrapper = Entity().apply {
            setName("docked_media_glb_$gameId")
        }
        // Keep glbEntity's own internal node scale untouched; mount cleanly on wrapper
        wrapper.addChild(glbEntity)

        // Attach crisp game cover sticker onto the inserted cartridge (or full-bleed circular disc art onto PS1 CD!)
        if (coverBitmap != null) {
            runCatching {
                if (platform == PlatformType.PS1) {
                    val tex = TextureResource.create(coverBitmap)
                    val (discRingEnt, discMesh, _) = ProceduralMeshFactory.discRingQuadEntity(
                        name = "docked_ps1_disc_art_$gameId",
                        innerRadius = 0.0085f,
                        outerRadius = 0.0558f,
                        initialTexture = tex,
                        segments = 64,
                    )
                    discRingEnt.components.set(
                        TransformComponent(Vector3(0f, 0f, 0.00095f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f)),
                    )
                    wrapper.addChild(discRingEnt)
                    dockMediaStickerMeshRes = discMesh
                    dockMediaStickerTexRes = tex
                } else {
                val (sw, sh, sz, sy, sx) = when {
                    platform == PlatformType.GBA -> floatArrayOf(0.0438f, 0.0222f, 0.0029f, -0.0020f, 0f)
                    platform == PlatformType.GBC || platform == PlatformType.GB -> floatArrayOf(0.0438f, 0.0378f, 0.0035f, -0.0071f, 0f)
                    platform == PlatformType.FC && useUsNesCart -> floatArrayOf(0.0405f, 0.0635f, 0.0076f, 0.0160f, 0.0145f)
                    platform == PlatformType.FC -> floatArrayOf(0.0870f, 0.0430f, 0.0087f, -0.0025f, 0f)
                    platform == PlatformType.MD -> floatArrayOf(0.0820f, 0.0470f, 0.0085f, 0.0060f, 0f)
                    platform == PlatformType.SFC -> floatArrayOf(0.0960f, 0.0300f, 0.00985f, 0.0161f, 0f)
                    else -> floatArrayOf(0.064f, 0.044f, 0.0102f, 0.006f, 0f)
                }
                val curveDrop = if (platform == PlatformType.SFC) 0.00195f else 0f
                val finalStickerBmp = if (platform !in setOf(PlatformType.PS1, PlatformType.GBA, PlatformType.GBC, PlatformType.GB, PlatformType.MD, PlatformType.FC)) {
                    CartridgeLabelComposer.composeProportionalLabel(
                        src = coverBitmap,
                        targetAspect = sw / sh.coerceAtLeast(0.001f),
                    )
                } else {
                    coverBitmap
                }
                val tex = TextureResource.create(finalStickerBmp)
                val (stickerEnt, stickerMesh, stickerMat) = ProceduralMeshFactory.curvedLabelEntity(
                    name = "docked_media_sticker_$gameId",
                    width = sw,
                    height = sh,
                    curveDropMeters = curveDrop,
                    initialTexture = tex,
                )
                stickerEnt.components.set(
                    TransformComponent(Vector3(sx, sy, sz), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f)),
                )
                wrapper.addChild(stickerEnt)
                dockMediaStickerMeshRes = stickerMesh
                dockMediaStickerTexRes = tex
                }
            }
        }

        val targetParent = if (platform == PlatformType.PS1 && dockConsoleGlbEntity != null) {
            dockConsoleGlbEntity!!
        } else {
            dockConsoleEntity ?: showcaseSlotRoots[platform] ?: dockRoot
        }
        val (slotPos, slotPitch) = if (targetParent === dockRoot) {
            Vector3(-0.105f, 0.10f, 0f) to -10f
        } else {
            when (platform) {
                PlatformType.GBA -> Vector3(0f, 0.064f, -0.008f) to -10f
                PlatformType.GBC, PlatformType.GB -> Vector3(0f, 0.082f, -0.0135f) to 0f
                PlatformType.ARCADE -> Vector3(0f, 0.092f, -0.016f) to -15f
                PlatformType.PS1 -> Vector3(-0.0003f, 0.0265f, -0.0013f) to -90f
                else -> Vector3(0f, 0.058f, -0.005f) to -4f
            }
        }
        dockMediaPlatform = platform
        dockMediaSlotBasePos = slotPos
        dockMediaSlotPitchDeg = slotPitch
        val seatedScale = if (platform == PlatformType.PS1) 0.82f else 1.0f

        if (platform == PlatformType.PS1) {
            // Open translucent PS1 lid while disc drops smoothly onto spindle, then close lid and spin disc!
            ps1LidOpenHoldSec = 1.25f
            ps1DiscSpinDeg = 0f
            mediaInsertAnimSec = 0.35f
            wrapper.components.set(
                TransformComponent(
                    Vector3(slotPos.x, slotPos.y + 0.055f, slotPos.z),
                    EulerAngles(slotPitch, 0f, 0f),
                    Vector3(seatedScale, seatedScale, seatedScale),
                ),
            )
        } else {
            // Exact reverse of eject: start +20cm above the slot along the console's slot axis at constant scale (zero shrinking!)
            wrapper.components.set(
                TransformComponent(
                    Vector3(slotPos.x, slotPos.y + 0.20f, slotPos.z),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(seatedScale, seatedScale, seatedScale),
                ),
            )
            mediaInsertAnimSec = 0f
        }
        // Generous grab collider so pulling cartridges out of any console is effortless!
        makeInteractableBox(wrapper, 0.15f, 0.14f, 0.12f, withHover = false)
        targetParent.addChild(wrapper)
        dockMediaEntity = wrapper
    }

    /** Starts a smooth 1.05s 20cm upward lift + scale-up eject animation for the docked console (zero teleport!). */
    fun beginEjectConsoleAnimation(onComplete: () -> Unit): Boolean {
        if (consoleEjecting) return false
        val ent = dockConsoleEntity
        if (ent == null) {
            onComplete()
            return true
        }
        val slot = slotGeometryFor(currentBuiltDockSkin)
        val profile = currentBuiltDockedConsole?.let { ConsoleDockProfile.forPlatform(it) }
        consoleEjectBasePos = Vector3(slot.consoleX, slot.consoleTopY, slot.consoleZ)
        consoleEjectBasePitch = when (profile?.poseStyle) {
            DockPoseStyle.HANDHELD_TILTED -> -profile.tiltPitchDeg + 45f
            else -> 0f
        }
        consoleEjecting = true
        consoleEjectAnimSec = 0f
        consoleEjectOnComplete = onComplete
        return true
    }

    fun clearDockedConsoleEjectHold() {
        if (consoleEjectHoldRemainSec > 0f) {
            consoleEjectHoldRemainSec = 0f
            if (currentBuiltDockedConsole == null) {
                runCatching { dockConsoleEntity?.destroy(true) }
                dockConsoleEntity = null
            }
        }
    }

    /** Starts the 1.05s (3x slower) system-controlled 20cm upward eject animation, invoking [onComplete] when extracted. */
    fun beginEjectMediaAnimation(onComplete: () -> Unit): Boolean {
        if (mediaEjecting) return false
        if (dockMediaEntity == null) {
            onComplete()
            return true
        }
        mediaEjecting = true
        mediaEjectAnimSec = 0f
        mediaEjectOnComplete = onComplete
        return true
    }

    private var mediaEjectHoldRemainSec: Float = 0f

    fun isEjectingMedia(): Boolean = mediaEjecting

    /** Releases the post-eject holdover docked cartridge once the floating pool cartridge is mounted (zero blink!). */
    fun clearDockedMediaEjectHold() {
        if (mediaEjectHoldRemainSec > 0f) {
            mediaEjectHoldRemainSec = 0f
            if (currentBuiltGameId == null) {
                runCatching { dockMediaEntity?.destroy(true) }
                dockMediaEntity = null
            }
        }
    }

    /** Clears any docked media visual immediately (used for PS1 where the square game box inserts and vanishes). */
    fun clearDockedMediaImmediate(gameId: String?) {
        currentBuiltGameId = gameId
        currentBuiltMediaIsGlb = false
        mediaEjecting = false
        mediaEjectAnimSec = 0f
        mediaEjectOnComplete = null
        mediaEjectHoldRemainSec = 0f
        runCatching { dockMediaEntity?.destroy(true) }
        dockMediaEntity = null
        runCatching { dockMediaStickerMeshRes?.close() }
        dockMediaStickerMeshRes = null
        runCatching { dockMediaStickerTexRes?.close() }
        dockMediaStickerTexRes = null
    }

    /** Advances cartridge & console slide-in / slide-out animations every frame. */
    fun stepMediaSlotAnimations(dt: Float) {
        val safeDt = dt.coerceIn(0.001f, 0.050f)
        // Step docked console smooth 1.05s 20cm upward eject animation
        dockConsoleEntity?.let { cEnt ->
            if (consoleEjectHoldRemainSec > 0f) {
                consoleEjectHoldRemainSec = (consoleEjectHoldRemainSec - safeDt).coerceAtLeast(0f)
                if (consoleEjectHoldRemainSec <= 0f && currentBuiltDockedConsole == null) {
                    runCatching { dockConsoleEntity?.destroy(true) }
                    dockConsoleEntity = null
                }
            } else if (consoleEjecting) {
                val dur = 1.05f
                consoleEjectAnimSec += safeDt
                val t = (consoleEjectAnimSec / dur).coerceIn(0f, 1f)
                val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                val liftY = eased * 0.20f
                val growScale = 1.0f + eased * (1.16f - 1.0f) // 0.86x docked -> ~1.0x floating console
                ensureTransform(cEnt).apply {
                    setPosition(Vector3(consoleEjectBasePos.x, consoleEjectBasePos.y + liftY, consoleEjectBasePos.z))
                    setEulerAngles(EulerAngles(consoleEjectBasePitch * (1f - eased), 0f, 0f))
                    setScaleVector(Vector3(growScale, growScale, growScale))
                }
                if (t >= 1f) {
                    val cb = consoleEjectOnComplete
                    consoleEjecting = false
                    consoleEjectAnimSec = 0f
                    consoleEjectOnComplete = null
                    consoleEjectHoldRemainSec = 1.5f
                    cb?.invoke()
                }
            }
        }

        // Always animate PS1 translucent CD lid (opens on insert/eject, closes smoothly to 0 deg during gameplay & idle!)
        ps1LidEntity?.let { lid ->
            if (ps1LidOpenHoldSec > 0f) {
                ps1LidOpenHoldSec = (ps1LidOpenHoldSec - safeDt).coerceAtLeast(0f)
            }
            val lidShouldOpen = (dockMediaPlatform == PlatformType.PS1 && mediaEjecting) || ps1LidOpenHoldSec > 0f
            val targetLidDeg = if (lidShouldOpen) -62f else 0f
            val step = (safeDt * 7.5f).coerceIn(0f, 1f)
            ps1LidAngleDeg += (targetLidDeg - ps1LidAngleDeg) * step
            ensureTransform(lid).setEulerAngles(EulerAngles(ps1LidAngleDeg, 0f, 0f))
        }

        val ent = dockMediaEntity ?: return
        if (mediaEjectHoldRemainSec > 0f) {
            mediaEjectHoldRemainSec = (mediaEjectHoldRemainSec - safeDt).coerceAtLeast(0f)
            if (mediaEjectHoldRemainSec <= 0f && currentBuiltGameId == null) {
                runCatching { dockMediaEntity?.destroy(true) }
                dockMediaEntity = null
            }
            return
        }
        if (mediaEjecting) {
            val dur = 1.05f
            mediaEjectAnimSec += safeDt
            val t = (mediaEjectAnimSec / dur).coerceIn(0f, 1f)
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val liftY = eased * 0.20f
            // Smoothly scale up from docked 1.0x to exact floating pool cartridge size (symmetric reverse of insert -> zero flash/jump!)
            val targetFloatingScale = if (dockMediaPlatform in setOf(PlatformType.GBA, PlatformType.GBC, PlatformType.GB, PlatformType.FC, PlatformType.SFC, PlatformType.MD, PlatformType.PS1)) 1.566f else 1.9116f
            val startScale = if (dockMediaPlatform == PlatformType.PS1) 0.82f else 1.0f
            val growScale = startScale + eased * (targetFloatingScale - startScale)
            ensureTransform(ent).apply {
                setPosition(Vector3(dockMediaSlotBasePos.x, dockMediaSlotBasePos.y + liftY, dockMediaSlotBasePos.z))
                setEulerAngles(EulerAngles(dockMediaSlotPitchDeg * (1f - eased), 0f, 0f))
                setScaleVector(Vector3(growScale, growScale, growScale))
            }
            if (t >= 1f) {
                val cb = mediaEjectOnComplete
                mediaEjecting = false
                mediaEjectAnimSec = 0f
                mediaEjectOnComplete = null
                // Hold the ejected cartridge at its +20cm risen pose until the pool cartridge finishes mounting!
                mediaEjectHoldRemainSec = 1.5f
                cb?.invoke()
            }
        } else if (mediaInsertAnimSec < 1.05f) {
            val dur = 1.05f
            mediaInsertAnimSec = (mediaInsertAnimSec + safeDt).coerceAtMost(dur)
            val t = (mediaInsertAnimSec / dur).coerceIn(0f, 1f)
            val inv = 1f - t
            val eased = 1f - inv * inv * inv
            val dropScale = if (dockMediaPlatform == PlatformType.PS1) 0.08f else 0.20f
            val dropY = (1f - eased) * dropScale
            val clickBounce = if (t > 0.85f) kotlin.math.sin(((t - 0.85f) / 0.15f) * Math.PI.toFloat()) * 0.004f else 0f
            val seatedScale = if (dockMediaPlatform == PlatformType.PS1) 0.82f else 1.0f
            val curPitch = if (dockMediaPlatform == PlatformType.PS1) dockMediaSlotPitchDeg else dockMediaSlotPitchDeg * eased
            ensureTransform(ent).apply {
                setPosition(Vector3(dockMediaSlotBasePos.x, dockMediaSlotBasePos.y + dropY + clickBounce, dockMediaSlotBasePos.z))
                setEulerAngles(EulerAngles(curPitch, 0f, 0f))
                setScaleVector(Vector3(seatedScale, seatedScale, seatedScale))
            }
        } else if (dockMediaPlatform == PlatformType.PS1 && !mediaEjecting) {
            // Rapidly spin the real PS1 CD disc inside the optical drive beneath the translucent lid during gameplay!
            ps1DiscSpinDeg = (ps1DiscSpinDeg + safeDt * 540f) % 360f
            ensureTransform(ent).apply {
                setPosition(dockMediaSlotBasePos)
                setEulerAngles(EulerAngles(dockMediaSlotPitchDeg, ps1DiscSpinDeg, 0f))
                setScaleVector(Vector3(0.82f, 0.82f, 0.82f))
            }
        }
    }

    private fun ensureTransform(entity: Entity): TransformComponent =
        entity.components[TransformComponent::class.java] ?: TransformComponent().also {
            entity.components.set(it)
        }

    fun buildBaseRig(initialTvSkin: TvSkinStyle, initialDockSkin: DockSkinStyle) {
        // 1. 3D TV Rig
        tvRoot = Entity().apply {
            setName("space1up_tv_root")
            components.set(TransformComponent())
        }.also(addEntity)
        rebuildTvGeometry(initialTvSkin)

        // 2. Dual-Slot Console + Amiibo Dock Rig (0.42m x 0.24m, fixed scale 1.0, movable position)
        dockRoot = Entity().apply {
            setName("space1up_dock_root")
            components.set(TransformComponent())
        }.also(addEntity)
        makeInteractableBox(dockRoot, 0.42f, 0.08f, 0.26f, withHover = false)
        rebuildDockSkinGeometry(initialDockSkin)

        // Blue magnetic halo & legacy yellow/pink dock button cubes removed (replaced by single clean menu button below dock)
        magneticHaloEntity = null

        // Pure 3D ray-transparent Demo Mode text quad below Dock (ZERO Sys2996 VirtualDisplay, ZERO collider -> never intercepts TV/Dock rays!)
        buildDockDemoNoticeQuad()

        // Floating 3D Golden Downward Guide Arrow (shown above target slot when grabbing)
        val arrowRoot = Entity().apply {
            setName("dock_guide_arrow_root")
            components.set(TransformComponent(Vector3(0f, 0.22f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }
        dockRoot.addChild(arrowRoot)
        guideArrowRoot = arrowRoot

        // 3. Overhead Mario ? Block Rig (Super Mario Odyssey 3D PBR ? Block GLB, 126 KB, 512px textures)
        marioBlockRoot = Entity().apply {
            setName("space1up_mario_block_root")
            components.set(TransformComponent())
        }.also(addEntity)
        galaxyExitBeaconRoot = Entity().apply {
            setName("space1up_galaxy_exit_beacon")
            components.set(TransformComponent())
            enabled = false
        }.also(addEntity)
        val galaxyGlb = runCatching { Entity.load("asset://models/diorama_galaxy_universe.glb") }.getOrNull()
        val beaconVisual = if (galaxyGlb != null) {
            galaxyGlb.components.set(TransformComponent(Vector3.ZERO, EulerAngles(), Vector3(1.25f, 1.25f, 1.25f)))
            galaxyGlb
        } else {
            val (boxEnt, boxMesh) = ProceduralMeshFactory.boxEntity("galaxy_exit_fallback", 0.08f, 0.08f, 0.08f, 0xFF8B5CF6)
            managedMeshes.add(boxMesh)
            boxEnt
        }
        galaxyExitBeaconRoot.addChild(beaconVisual)
        galaxyExitBeaconModel = beaconVisual
        val (beaconRingEnt, beaconRingMesh) = ProceduralMeshFactory.ringEntity(
            name = "galaxy_exit_beacon_ring",
            innerR = 0.056f,
            outerR = 0.068f,
            colorHex = 0xFFFACC15,
        )
        managedMeshes.add(beaconRingMesh)
        beaconRingEnt.components.set(TransformComponent(Vector3(0f, -0.004f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
        galaxyExitBeaconRoot.addChild(beaconRingEnt)
        makeInteractableBox(galaxyExitBeaconRoot, 0.14f, 0.16f, 0.14f)
        currentMarioBlockEmpty = false
        val odysseyQGlb = runCatching { Entity.load("asset://models/mario_qblock_odyssey.glb") }.getOrNull()
        val qCube = if (odysseyQGlb != null) {
            odysseyQGlb.components.set(TransformComponent(Vector3.ZERO, EulerAngles(), Vector3(0.16f, 0.16f, 0.16f)))
            Entity().apply {
                setName("mario_q_block")
                components.set(TransformComponent())
                addChild(odysseyQGlb)
            }
        } else {
            val qTex = createQuestionBlockTexture(isEmpty = false, drawQuestionMark = true).also { managedTextures.add(it) }
            val qTopBotTex = createQuestionBlockTexture(isEmpty = false, drawQuestionMark = false).also { managedTextures.add(it) }
            val (fallbackCube, qMesh, qMat) = createQuestionBlockCube("mario_q_block", 0.16f, qTex, qTopBotTex)
            managedMeshes.add(qMesh)
            marioBlockMat = qMat
            fallbackCube
        }
        makeInteractableBox(qCube, 0.18f, 0.18f, 0.18f)
        marioBlockCube = qCube
        marioBlockRoot.addChild(qCube)

        val (coinEnt, coinRes) = ProceduralMeshFactory.boxEntity(
            name = "mario_coin_vfx",
            width = 0.07f,
            height = 0.09f,
            depth = 0.015f,
            colorHex = 0xFFFACC15,
        )
        managedMeshes.add(coinRes)
        coinEnt.enabled = false
        marioBlockRoot.addChild(coinEnt)
        marioCoinEntity = coinEnt

        // 4. Front-of-TV Retro Console Exhibition Lineup (all 8 classic consoles displayed cleanly in front of TV)
        tvShowcaseRoot = Entity().apply {
            setName("space1up_tv_console_lineup")
            components.set(TransformComponent())
        }.also(addEntity)
        val (shRing, shRes) = ProceduralMeshFactory.ringEntity(
            name = "tv_showcase_active_ring",
            innerR = 0.095f,
            outerR = 0.122f,
            colorHex = 0xFFFACC15,
            opacity = 0.92f,
        )
        managedMeshes.add(shRes)
        shRing.components.set(TransformComponent(Vector3(0f, 0.006f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
        shRing.enabled = false
        tvShowcaseRoot.addChild(shRing)
        showcaseHighlightRing = shRing
    }

    /** Mounts one of the 8 classic consoles into the front-of-TV exhibition lineup. */
    fun applyShowcaseConsoleGlb(platform: PlatformType, glbEntity: Entity) {
        if (!::tvShowcaseRoot.isInitialized) {
            runCatching { glbEntity.destroy(true) }
            return
        }
        runCatching { showcaseSlotRoots.remove(platform)?.destroy(true) }
        consoleMiniScreens.remove(platform)?.let { old ->
            runCatching { old.entity.destroy(true) }
            runCatching { old.meshRes.close() }
        }
        val physSpec = ConsolePhysicalScale.specForPlatform(platform)
        val lineupScale = physSpec.visualScale * 0.72f
        val profile = ConsoleDockProfile.forPlatform(platform)
        val pitch = when (profile.poseStyle) {
            DockPoseStyle.HANDHELD_TILTED -> -22f
            else -> 0f
        }
        val wrapper = Entity().apply {
            setName("showcase_console_${platform.name}")
            components.set(TransformComponent(Vector3.ZERO, EulerAngles(pitch, 0f, 0f), Vector3(1f, 1f, 1f)))
        }
        val bounds = runCatching { glbEntity.getVisualBounds(glbEntity, true, false) }.getOrNull()
        val offX = if (bounds != null && bounds.halfExtent.x > 1e-4f) -bounds.center.x * lineupScale else 0f
        val offY = if (bounds != null && bounds.halfExtent.y > 1e-4f) -(bounds.center.y - bounds.halfExtent.y) * lineupScale else 0f
        val offZ = if (bounds != null && bounds.halfExtent.z > 1e-4f) -bounds.center.z * lineupScale else 0f
        ensureTransform(glbEntity).apply {
            setPosition(Vector3(offX, offY, offZ))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(lineupScale, lineupScale, lineupScale))
        }
        wrapper.addChild(glbEntity)
        attachConsoleMiniScreenIfSupported(platform, glbEntity)
        if (platform == PlatformType.PS1) {
            runCatching { Entity.load("asset://models/ps1_lid_opaque.glb") }.getOrNull()?.let { lid ->
                lid.components.set(
                    TransformComponent(
                        Vector3(-0.0001f, 0.0266f, -0.0503f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    ),
                )
                glbEntity.addChild(lid)
            }
        }
        makeInteractableBox(
            entity = wrapper,
            width = (physSpec.rawHalfW * 2f * lineupScale).coerceAtLeast(0.10f),
            height = (physSpec.rawHalfH * 2f * lineupScale).coerceAtLeast(0.08f),
            depth = (physSpec.rawHalfD * 2f * lineupScale).coerceAtLeast(0.10f),
            withHover = true,
        )
        tvShowcaseRoot.addChild(wrapper)
        showcaseSlotRoots[platform] = wrapper
    }

    fun resolveShowcaseConsole(entity: Entity?): PlatformType? {
        if (entity == null) return null
        return showcaseSlotRoots.entries.firstOrNull { (_, slotEnt) -> isDescendantOf(entity, slotEnt) }?.key
    }

    /**
     * Attaches a precision-fitted unlit dynamic screen overlay onto GBA, GBC, and ARCADE showcase
     * consoles. Kept disabled while idle so the glossy powered-off dark screen in the GLB shows;
     * enabled and zero-copy synced with the live emulator framebuffer during active gameplay.
     */
    private fun attachConsoleMiniScreenIfSupported(platform: PlatformType, glbEntity: Entity) {
        val (w, h, curvature, bulge, pos, pitchDeg) = when (platform) {
            PlatformType.GBA -> MiniScreenMount(
                width = 0.0556f,
                height = 0.0378f,
                curvature = ScreenCurvatureKind.FLAT,
                bulge = 0f,
                pos = Vector3(0.0001f, 0.0205f, 0.0043f),
                pitchDeg = 0f,
            )
            PlatformType.GBC -> MiniScreenMount(
                width = 0.0632f,
                height = 0.0518f,
                curvature = ScreenCurvatureKind.FLAT,
                bulge = 0f,
                pos = Vector3(0.0005f, 0.0768f, 0.0156f),
                pitchDeg = 0f,
            )
            PlatformType.ARCADE -> MiniScreenMount(
                width = 0.0740f,
                height = 0.0565f,
                curvature = ScreenCurvatureKind.SPHERICAL_CRT,
                bulge = 0.003f,
                pos = Vector3(0f, 0.0841f, 0.0298f),
                pitchDeg = -20f,
            )
            else -> return
        }
        val (scrEnt, scrRes, scrMat) = ProceduralMeshFactory.curvedScreenEntity(
            name = "console_mini_screen_${platform.name}",
            fullWidth = w,
            fullHeight = h,
            curvature = curvature,
            bulgeMeters = bulge,
            activeScaleX = 1f,
            activeScaleY = 1f,
        )
        scrEnt.components.set(
            TransformComponent(pos, EulerAngles(pitchDeg, 0f, 0f), Vector3(1f, 1f, 1f)),
        )
        scrEnt.enabled = false
        glbEntity.addChild(scrEnt)
        consoleMiniScreens[platform] = ConsoleMiniScreenRig(scrEnt, scrMat, scrRes)
    }

    private data class MiniScreenMount(
        val width: Float,
        val height: Float,
        val curvature: ScreenCurvatureKind,
        val bulge: Float,
        val pos: Vector3,
        val pitchDeg: Float,
    )

    /** Syncs the live gameplay framebuffer onto the active GBA / GBC / ARCADE mini-screen. */
    fun syncConsoleMiniScreen(activePlayingPlatform: PlatformType?, liveTexture: TextureResource?) {
        consoleMiniScreens.forEach { (platform, rig) ->
            val shouldShow = platform == activePlayingPlatform && liveTexture != null
            if (shouldShow && liveTexture != null) {
                if (rig.lastAppliedTex !== liveTexture) {
                    runCatching { rig.material.setBaseColorTexture(liveTexture) }
                    rig.lastAppliedTex = liveTexture
                }
                if (!rig.entity.enabled) rig.entity.enabled = true
            } else {
                if (rig.entity.enabled) rig.entity.enabled = false
                rig.lastAppliedTex = null
            }
        }
    }

    fun showcaseConsoleWorldPos(platform: PlatformType?): Vec3? =
        if (platform != null) showcaseSlotWorldPos[platform] else null

    /** Returns the exact world (pos, yawDeg, pitchDeg) of [dockMediaEntity] at the end (t=1, +20cm) of its eject rise. */
    fun dockMediaEjectEndWorldPose(dockPos: Vec3, dockYawDeg: Float): Triple<Vec3, Float, Float> {
        val slot = slotGeometryFor(currentBuiltDockSkin)
        val platform = dockMediaPlatform ?: currentBuiltDockedConsole
        val profile = platform?.let { ConsoleDockProfile.forPlatform(it) }
        val consolePitchDeg = when (profile?.poseStyle) {
            DockPoseStyle.HANDHELD_TILTED -> -profile.tiltPitchDeg + 45f
            else -> 0f
        }
        val mx = dockMediaSlotBasePos.x
        val my = dockMediaSlotBasePos.y + 0.20f
        val mz = dockMediaSlotBasePos.z
        val radP = Math.toRadians(consolePitchDeg.toDouble())
        val cosP = kotlin.math.cos(radP).toFloat()
        val sinP = kotlin.math.sin(radP).toFloat()
        val rx = mx
        val ry = my * cosP - mz * sinP
        val rz = my * sinP + mz * cosP

        val lx = slot.consoleX + rx
        val ly = slot.consoleTopY + ry
        val lz = slot.consoleZ + rz
        val radY = Math.toRadians(dockYawDeg.toDouble())
        val cosY = kotlin.math.cos(radY).toFloat()
        val sinY = kotlin.math.sin(radY).toFloat()
        val wx = dockPos.x + lx * cosY + lz * sinY
        val wy = dockPos.y + ly
        val wz = dockPos.z - lx * sinY + lz * cosY
        return Triple(Vec3(wx, wy, wz), dockYawDeg, consolePitchDeg)
    }

    /** Returns the world position of the left console slot on the Dual-Slot Dock for 10cm auto-insert & eject float. */
    fun dockConsoleWorldPos(dockPos: Vec3, dockYawDeg: Float): Vec3 {
        val slot = slotGeometryFor(currentBuiltDockSkin)
        val rad = Math.toRadians(dockYawDeg.toDouble())
        val cosY = kotlin.math.cos(rad).toFloat()
        val sinY = kotlin.math.sin(rad).toFloat()
        val wx = dockPos.x + slot.consoleX * cosY + slot.consoleZ * sinY
        val wz = dockPos.z - slot.consoleX * sinY + slot.consoleZ * cosY
        return Vec3(wx, dockPos.y + slot.consoleTopY + 0.055f, wz)
    }

    /** Returns the world position of the active console's real cartridge/disc slot for exact 10cm auto-insert. */
    fun dockMediaSlotWorldPos(dockPos: Vec3, dockYawDeg: Float, platform: PlatformType): Vec3 {
        val slot = slotGeometryFor(currentBuiltDockSkin)
        val rad = Math.toRadians(dockYawDeg.toDouble())
        val cosY = kotlin.math.cos(rad).toFloat()
        val sinY = kotlin.math.sin(rad).toFloat()
        val localZ = slot.consoleZ + when (platform) {
            PlatformType.GBA -> -0.008f
            PlatformType.GBC, PlatformType.GB -> -0.012f
            PlatformType.ARCADE -> -0.016f
            else -> -0.005f
        }
        val slotHeightOffset = when (platform) {
            PlatformType.GBA -> 0.070f
            PlatformType.GBC, PlatformType.GB -> 0.095f
            PlatformType.ARCADE -> 0.092f
            PlatformType.PS1 -> 0.036f
            else -> 0.058f
        }
        val wx = dockPos.x + slot.consoleX * cosY + localZ * sinY
        val wz = dockPos.z - slot.consoleX * sinY + localZ * cosY
        return Vec3(wx, dockPos.y + slot.consoleTopY + slotHeightOffset, wz)
    }

    /** Returns the world position of the right Amiibo NFC ring on the Dual-Slot Dock for 10cm auto-insert & eject float. */
    fun dockAmiiboWorldPos(dockPos: Vec3, dockYawDeg: Float): Vec3 {
        val slot = slotGeometryFor(currentBuiltDockSkin)
        val rad = Math.toRadians(dockYawDeg.toDouble())
        val cosY = kotlin.math.cos(rad).toFloat()
        val sinY = kotlin.math.sin(rad).toFloat()
        val wx = dockPos.x + slot.amiiboX * cosY + slot.amiiboZ * sinY
        val wz = dockPos.z - slot.amiiboX * sinY + slot.amiiboZ * cosY
        return Vec3(wx, dockPos.y + slot.amiiboTopY + 0.055f, wz)
    }

    /**
     * Begins Force-grabbing one of the 8 showcase consoles for close-up inspection / throwing.
     * Locked (returns null) when [activePlayingPlatform] matches the console so pulling out
     * an inserted cartridge never accidentally flings the running console.
     */
    fun beginShowcaseConsoleDrag(entity: Entity?, activePlayingPlatform: PlatformType?): PlatformType? {
        val platform = resolveShowcaseConsole(entity) ?: return null
        if (platform == activePlayingPlatform) return null
        val m = showcaseMotions.getOrPut(platform) { ShowcaseConsoleMotion() }
        m.isDragged = true
        m.freeFloatSec = -1f
        m.vx = 0f; m.vy = 0f; m.vz = 0f
        m.angVelPitch = 0f; m.angVelYaw = 0f; m.angVelRoll = 0f
        showcaseDragTracker = KotodamaDragTracker(lastDragEventMs = android.os.SystemClock.uptimeMillis())
        return platform
    }

    fun applyShowcaseConsoleDrag(platform: PlatformType, dx: Float, dy: Float, dz: Float, floorY: Float) {
        val m = showcaseMotions[platform] ?: return
        val nowMs = android.os.SystemClock.uptimeMillis()
        val dtSec = ((nowMs - showcaseDragTracker.lastDragEventMs).coerceIn(8L, 80L)) / 1000f
        showcaseDragTracker.lastDragEventMs = nowMs
        val instVx = (dx / dtSec).coerceIn(-3.6f, 3.6f)
        val instVy = (dy / dtSec).coerceIn(-3.6f, 3.6f)
        val instVz = (dz / dtSec).coerceIn(-3.6f, 3.6f)
        showcaseDragTracker.emaVx = showcaseDragTracker.emaVx * 0.55f + instVx * 0.45f
        showcaseDragTracker.emaVy = showcaseDragTracker.emaVy * 0.55f + instVy * 0.45f
        showcaseDragTracker.emaVz = showcaseDragTracker.emaVz * 0.55f + instVz * 0.45f

        m.x += dx
        m.y = (m.y + dy).coerceAtLeast(floorY + 0.05f)
        m.z += dz
        m.angVelYaw += dx * 220f
        showcaseSlotRoots[platform]?.let { slotEnt ->
            ensureTransform(slotEnt).apply {
                setPosition(Vector3(m.x, m.y, m.z))
                setEulerAngles(EulerAngles(m.pitchDeg, m.yawDeg, m.rollDeg))
                setScaleVector(Vector3(m.scale, m.scale, m.scale))
            }
        }
        showcaseSlotWorldPos[platform] = Vec3(m.x, m.y + 0.06f, m.z)
    }

    fun endShowcaseConsoleDrag(platform: PlatformType, canceled: Boolean) {
        val m = showcaseMotions[platform] ?: return
        m.isDragged = false
        if (canceled) {
            m.vx = 0f; m.vy = 0f; m.vz = 0f
            m.freeFloatSec = 2.8f // glide straight back
            return
        }
        val speed = kotlin.math.sqrt(
            showcaseDragTracker.emaVx * showcaseDragTracker.emaVx +
                showcaseDragTracker.emaVy * showcaseDragTracker.emaVy +
                showcaseDragTracker.emaVz * showcaseDragTracker.emaVz,
        )
        if (speed > 0.25f) {
            m.vx = showcaseDragTracker.emaVx.coerceIn(-2.8f, 2.8f)
            m.vy = showcaseDragTracker.emaVy.coerceIn(-2.8f, 2.8f)
            m.vz = showcaseDragTracker.emaVz.coerceIn(-2.8f, 2.8f)
            m.angVelPitch = (-m.vy * 36f).coerceIn(-90f, 90f)
            m.angVelYaw = (m.vx * 54f).coerceIn(-140f, 140f)
            m.angVelRoll = (-m.vx * 36f).coerceIn(-90f, 90f)
        } else {
            m.vx = 0f; m.vy = 0f; m.vz = 0f
        }
        m.freeFloatSec = 0f
    }

    /**
     * Updates the 8 classic retro consoles in world-local space:
     * - Delayed TV follow: waits until [isTvInteracting] is false before committing new TV pose/scale,
     *   then consoles smoothly glide over to their new exhibition slots.
     * - Playing Center-Stage C-Slot: [activePlayingPlatform] scales up to 1.35x and glides forward-center
     *   into comfortable reach while the other 7 consoles gently step back.
     * - Independent Force-grab / throw: thrown consoles float & bounce cleanly off [floorY], then
     *   automatically glide back to their exhibition slot after 2.8s untouched.
     */
    fun syncTvConsoleLineup(
        tvPos: Vec3,
        tvYawDeg: Float,
        tvSkin: TvSkinStyle,
        tvScale: Float,
        floorY: Float,
        highlightedPlatform: PlatformType?,
        activePlayingPlatform: PlatformType?,
        isTvInteracting: Boolean,
        visible: Boolean,
        dt: Float,
        elapsedSec: Float,
    ) {
        if (!::tvShowcaseRoot.isInitialized) return
        tvShowcaseRoot.enabled = visible
        if (!visible) return

        // Keep tvShowcaseRoot at stage origin so each console animates smoothly in world-local space
        ensureTransform(tvShowcaseRoot).apply {
            setPosition(Vector3.ZERO)
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }

        // Delayed TV-follow: only commit new TV pose/scale once the user finishes dragging/scaling the TV
        if (committedTvPos == null || !isTvInteracting) {
            committedTvPos = tvPos
            committedTvYawDeg = tvYawDeg
            committedTvSkin = tvSkin
            committedTvScale = tvScale
        }
        val refPos = committedTvPos ?: tvPos
        val refYaw = committedTvYawDeg
        val refSkin = committedTvSkin ?: tvSkin
        val refScale = committedTvScale

        val yawRad = Math.toRadians(refYaw.toDouble())
        val forwardX = kotlin.math.sin(yawRad).toFloat()
        val forwardZ = kotlin.math.cos(yawRad).toFloat()
        val rightX = kotlin.math.cos(yawRad).toFloat()
        val rightZ = -kotlin.math.sin(yawRad).toFloat()

        val tvBottomY = refPos.y - refSkin.heightMeters * refScale * 0.5f
        val shelfY = (tvBottomY - 0.14f).coerceAtLeast(floorY + 0.08f)
        val frontDist = (refSkin.depthMeters * refScale * 0.5f + 0.34f).coerceIn(0.32f, 0.64f)
        val baseX = refPos.x + forwardX * frontDist
        val baseZ = refPos.z + forwardZ * frontDist

        // Default exhibition lineup with GBA placed dead-center (norm = 0.0) in front of the TV
        val baysWithNorm = listOf(
            PlatformType.FC to -1.00f,
            PlatformType.SFC to -0.68f,
            PlatformType.MD to -0.34f,
            PlatformType.GBA to 0.00f,
            PlatformType.GBC to 0.28f,
            PlatformType.GB to 0.54f,
            PlatformType.PS1 to 0.78f,
            PlatformType.ARCADE to 1.00f,
        )
        val totalSpan = 1.48f
        var ringX = 0f
        var ringY = shelfY
        var ringZ = 0f
        var hasHighlight = false
        val safeDt = dt.coerceIn(0.002f, 0.050f)

        baysWithNorm.forEachIndexed { idx, (platform, norm) ->
            val isPlayingThis = platform == activePlayingPlatform
            val isHighlighted = platform == highlightedPlatform || isPlayingThis

            val profile = ConsoleDockProfile.forPlatform(platform)
            val basePitch = when (profile.poseStyle) {
                DockPoseStyle.HANDHELD_TILTED -> -22f
                else -> 0f
            }

            // Target exhibition slot (C-slot forward-center, lifted above Scheme B low dock & 1.35x when focused/playing!)
            val localX: Float
            val localZ: Float
            val targetY: Float
            val targetYaw: Float
            val targetScale: Float
            if (isPlayingThis) {
                localX = 0f
                localZ = 0.22f
                targetY = (shelfY + 0.12f).coerceAtLeast(floorY + 0.20f)
                targetYaw = refYaw
                targetScale = 1.35f
            } else {
                val backShift = if (activePlayingPlatform != null) -0.10f else 0f
                localX = norm * (totalSpan * 0.5f)
                localZ = norm * norm * 0.14f + backShift
                val bobY = if (isHighlighted) 0.022f + kotlin.math.sin(elapsedSec * 4.5f) * 0.008f else 0f
                targetY = (shelfY + bobY).coerceAtLeast(floorY + 0.08f)
                targetYaw = refYaw - norm * 14f
                targetScale = if (isHighlighted) 1.12f else 1.0f
            }
            val targetX = baseX + rightX * localX + forwardX * localZ
            val targetZ = baseZ + rightZ * localX + forwardZ * localZ

            val m = showcaseMotions.getOrPut(platform) { ShowcaseConsoleMotion() }
            if (!m.initialized) {
                m.x = targetX; m.y = targetY; m.z = targetZ
                m.pitchDeg = basePitch; m.yawDeg = targetYaw; m.rollDeg = 0f
                m.scale = targetScale
                m.initialized = true
            } else if (!m.isDragged) {
                if (m.freeFloatSec >= 0f && m.freeFloatSec < 2.8f && !isPlayingThis) {
                    // Free zero-G float after being thrown by user (strict floor bounce only, zero wall collision)
                    m.freeFloatSec += safeDt
                    val linDrag = kotlin.math.exp((-0.65f * safeDt).toDouble()).toFloat()
                    val angDrag = kotlin.math.exp((-0.85f * safeDt).toDouble()).toFloat()
                    m.vx *= linDrag; m.vy *= linDrag; m.vz *= linDrag
                    m.angVelPitch *= angDrag; m.angVelYaw *= angDrag; m.angVelRoll *= angDrag
                    m.x += m.vx * safeDt
                    m.y += m.vy * safeDt
                    m.z += m.vz * safeDt
                    m.pitchDeg += m.angVelPitch * safeDt
                    m.yawDeg += m.angVelYaw * safeDt
                    m.rollDeg += m.angVelRoll * safeDt
                    // Strict floor rebound: never sink below physical floor
                    val minFloor = floorY + 0.05f
                    if (m.y < minFloor) {
                        m.y = minFloor
                        if (m.vy < 0f) m.vy = -m.vy * 0.55f
                    }
                } else {
                    // Smooth staggered spring-glide back to exhibition slot / C-slot / new TV position
                    m.freeFloatSec = -1f
                    val followSpeed = if (isPlayingThis) 6.5f else (4.2f + (idx % 3) * 0.55f)
                    val a = (safeDt * followSpeed).coerceIn(0f, 1f)
                    m.x += (targetX - m.x) * a
                    m.y = (m.y + (targetY - m.y) * a).coerceAtLeast(floorY + 0.05f)
                    m.z += (targetZ - m.z) * a
                    m.pitchDeg += (basePitch - m.pitchDeg) * a
                    m.yawDeg += shortestAngleDelta(m.yawDeg, targetYaw) * a
                    m.rollDeg += (0f - m.rollDeg) * a
                    m.scale += (targetScale - m.scale) * a
                    m.vx = 0f; m.vy = 0f; m.vz = 0f
                    m.angVelPitch = 0f; m.angVelYaw = 0f; m.angVelRoll = 0f
                }
            }

            showcaseSlotRoots[platform]?.let { slotEnt ->
                ensureTransform(slotEnt).apply {
                    setPosition(Vector3(m.x, m.y, m.z))
                    setEulerAngles(EulerAngles(m.pitchDeg, m.yawDeg, m.rollDeg))
                    setScaleVector(Vector3(m.scale, m.scale, m.scale))
                }
            }
            showcaseSlotWorldPos[platform] = Vec3(m.x, m.y + 0.06f, m.z)
            if (isHighlighted) {
                ringX = m.x
                ringY = (m.y - 0.008f).coerceAtLeast(floorY + 0.01f)
                ringZ = m.z
                hasHighlight = true
            }
        }

        showcaseHighlightRing?.let { ring ->
            ring.enabled = hasHighlight
            if (hasHighlight) {
                val baseRingScale = if (activePlayingPlatform != null) 1.32f else 1.0f
                val pulse = baseRingScale * (1.0f + kotlin.math.sin(elapsedSec * 5.0f) * 0.08f)
                ensureTransform(ring).apply {
                    setPosition(Vector3(ringX, ringY, ringZ))
                    setScaleVector(Vector3(pulse, 1f, pulse))
                }
            }
        }
    }

    private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        var diff = (toDeg - fromDeg) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return diff
    }

    fun syncTvAppearance(
        skin: TvSkinStyle,
        pos: Vec3,
        yawDeg: Float,
        scale: Float,
        aspectMode: AspectRatioMode = AspectRatioMode.ORIGINAL,
        frameAspect: Float = 4f / 3f,
        isPlayingVideo: Boolean = false,
        rotQuat: Quat? = null,
        eulerAngles: EulerAngles? = null,
        activePlatform: PlatformType? = null,
    ) {
        if (currentBuiltTvSkin != skin) {
            rebuildTvGeometry(skin)
        }
        applyTvScreenAspect(skin, aspectMode, frameAspect, isPlayingVideo, activePlatform)
        ensureTransform(tvRoot).apply {
            setPosition(Vector3(pos.x, pos.y, pos.z))
            when {
                rotQuat != null -> setQuaternion(rotQuat)
                eulerAngles != null -> setEulerAngles(eulerAngles)
                else -> setEulerAngles(EulerAngles(0f, yawDeg, 0f))
            }
            setScaleVector(Vector3(scale, scale, scale))
        }
    }

    /** Attaches an async-loaded 3D `.glb` TV cabinet chassis onto [tvFrame] and removes fallback proxy. */
    fun applyTvChassisGlb(skin: TvSkinStyle, glbEntity: Entity) {
        if (currentBuiltTvSkin != skin) {
            runCatching { glbEntity.destroy(true) }
            return
        }
        runCatching { tvChassisFallback?.destroy(true) }
        tvChassisFallback = null
        runCatching { tvChassisGlbEntity?.destroy(true) }
        glbEntity.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(0f, 0f, 0f))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
        tvFrame.addChild(glbEntity)
        tvChassisGlbEntity = glbEntity
    }

    fun showNoSignalScreen(stage: ImmersiveStage = currentTvIdleStage ?: ImmersiveStage.SELECT_CONSOLE) {
        val tex = createNoSignalTexture(stage).also { managedTextures.add(it) }
        currentTvIdleStage = stage
        tvScreenMat.setBaseColorTexture(tex)
        val skin = currentBuiltTvSkin ?: return
        applyTvScreenAspect(skin, AspectRatioMode.ORIGINAL, 4f / 3f, isPlayingVideo = false)
    }

    fun syncTvIdleStagePrompt(stage: ImmersiveStage, showingNoSignal: Boolean) {
        if (!showingNoSignal) return
        if (currentTvIdleStage == stage) return
        showNoSignalScreen(stage)
    }

    private fun applyTvScreenAspect(
        skin: TvSkinStyle,
        aspectMode: AspectRatioMode,
        frameAspect: Float,
        isPlayingVideo: Boolean,
        activePlatform: PlatformType? = null,
    ) {
        val spec = skin.screenSpec
        val (sx, sy) = TvCurvedScreenMath.computeActiveSubDomain(
            baseRatio = spec.widthMeters / spec.heightMeters.coerceAtLeast(0.05f),
            frameAspect = frameAspect,
            aspectMode = aspectMode,
            isPlayingVideo = isPlayingVideo,
            tvSkin = skin,
            activePlatform = activePlatform,
        )
        val key = "${skin.name}:${(sx * 200f).roundToInt()}:${(sy * 200f).roundToInt()}"
        if (key == tvAppliedGeometryKey) return
        tvAppliedGeometryKey = key

        val (nextEnt, nextRes, _) = ProceduralMeshFactory.curvedScreenEntity(
            name = "tv_screen_${skin.name}_$key",
            fullWidth = spec.widthMeters,
            fullHeight = spec.heightMeters,
            curvature = spec.curvature,
            bulgeMeters = spec.bulgeMeters,
            activeScaleX = sx,
            activeScaleY = sy,
            existingMaterial = tvScreenMat,
        )
        nextEnt.components.set(
            TransformComponent(
                Vector3(spec.offsetX, spec.offsetY, spec.baseZ),
                EulerAngles(spec.tiltPitchDeg, 0f, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        tvRoot.addChild(nextEnt)

        val prevEnt = tvScreen
        val prevRes = tvScreenMeshRes
        tvScreen = nextEnt
        tvScreenMeshRes = nextRes
        runCatching { prevEnt.destroy(true) }
        runCatching { prevRes?.close() }
    }

    fun applyGuideArrowGlb(glbEntity: Entity) {
        val root = guideArrowRoot ?: run {
            runCatching { glbEntity.destroy(true) }
            return
        }
        runCatching { guideArrowGlbEntity?.destroy(true) }
        guideArrowGlbEntity = null
        ensureTransform(glbEntity).apply {
            setPosition(Vector3(0f, 0f, 0f))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
        root.addChild(glbEntity)
        guideArrowGlbEntity = glbEntity
    }

    fun syncDockState(
        skin: DockSkinStyle,
        dockPos: Vec3,
        dockYawDeg: Float = 0f,
        shakeOffsetX: Float,
        dockedConsole: PlatformType?,
        dockedAmiibo: DockedAmiiboSelection?,
        insertedGameId: String?,
        magneticPreviewActive: Boolean,
        guideArrowTarget: DockGuideArrowTarget = DockGuideArrowTarget.NONE,
        elapsedSec: Float = 0f,
    ) {
        if (currentBuiltDockSkin != skin) {
            rebuildDockSkinGeometry(skin)
            // Re-align already docked Console / Amiibo / Media to the newly selected dock skin's exact ring coordinates
            val slot = slotGeometryFor(skin)
            dockConsoleEntity?.let { ent ->
                val tc = ensureTransform(ent)
                tc.setPosition(Vector3(slot.consoleX, slot.consoleTopY, slot.consoleZ))
            }
            dockAmiiboEntity?.let { ent ->
                val tc = ensureTransform(ent)
                tc.setPosition(Vector3(slot.amiiboX, slot.amiiboTopY, slot.amiiboZ))
            }
            // Note: inserted cartridge (dockMediaEntity) is mounted on showcaseSlotRoots[platform], NOT dockRoot.
        }
        // Dock is movable but NEVER scalable (scale stays locked at 1,1,1)
        ensureTransform(dockRoot).apply {
            setPosition(Vector3(dockPos.x + shakeOffsetX, dockPos.y, dockPos.z))
            setEulerAngles(EulerAngles(0f, dockYawDeg, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }

        if (currentBuiltDockedConsole != dockedConsole) {
            currentBuiltDockedConsole = dockedConsole
            currentBuiltDockedConsoleIsGlb = false
            runCatching { dockConsoleEntity?.destroy(true) }
            dockConsoleEntity = null
            // Real 3D console .glb is mounted asynchronously by applyDockedConsoleGlb (no ugly colored box!)
        }

        val amiiboKey = dockedAmiibo?.id
        if (currentBuiltAmiiboId != amiiboKey) {
            currentBuiltAmiiboId = amiiboKey
            currentBuiltAmiiboIsGlb = false
            runCatching { dockAmiiboAnimController?.stop() }
            runCatching { dockAmiiboAnimController?.close() }
            dockAmiiboAnimController = null
            runCatching { dockAmiiboEntity?.stopAllAnimations() }
            runCatching { dockAmiiboEntity?.destroy(true) }
            dockAmiiboEntity = null
            // Only show a simple fallback pedestal if this Amiibo has no 3D diorama GLB at all
            if (dockedAmiibo != null && dockedAmiibo.dioramaTheme == null) {
                val (ent, res) = ProceduralMeshFactory.boxEntity(
                    name = "docked_amiibo_$amiiboKey",
                    width = 0.068f,
                    height = 0.10f,
                    depth = 0.068f,
                    colorHex = 0xFFFACC15,
                )
                managedMeshes.add(res)
                ent.components.set(TransformComponent(Vector3(0f, 0.068f, -0.006f), EulerAngles(), Vector3(1f, 1f, 1f)))
                makeInteractableBox(ent, 0.08f, 0.11f, 0.08f)
                dockRoot.addChild(ent)
                dockAmiiboEntity = ent
            }
        }

        if (currentBuiltGameId != insertedGameId) {
            currentBuiltGameId = insertedGameId
            currentBuiltMediaIsGlb = false
            // Keep ejected cartridge visible at +20cm risen pose until pool cartridge finishes loading!
            if (insertedGameId != null || mediaEjectHoldRemainSec <= 0f) {
                mediaEjectHoldRemainSec = 0f
                runCatching { dockMediaEntity?.destroy(true) }
                dockMediaEntity = null
            }
            // Real 3D cartridge/disc .glb is mounted asynchronously by applyDockedMediaGlb
        }

        magneticHaloEntity?.enabled = false

        // Floating, bobbing & spinning 3D golden downward guide arrow over the active target slot
        val slot = slotGeometryFor(skin)
        guideArrowRoot?.let { arrow ->
            if (guideArrowTarget == DockGuideArrowTarget.NONE) {
                if (arrow.enabled) arrow.enabled = false
            } else {
                if (!arrow.enabled) arrow.enabled = true
                val bobY = kotlin.math.sin(elapsedSec * 4.2f) * 0.024f
                val spinYaw = (elapsedSec * 135f) % 360f
                val pulse = 1.0f + kotlin.math.sin(elapsedSec * 4.2f) * 0.045f
                val pos = when (guideArrowTarget) {
                    DockGuideArrowTarget.CONSOLE_SLOT -> Vector3(slot.consoleX, slot.consoleTopY + 0.195f + bobY, slot.consoleZ)
                    DockGuideArrowTarget.AMIIBO_SLOT -> Vector3(slot.amiiboX, slot.amiiboTopY + 0.185f + bobY, slot.amiiboZ)
                    DockGuideArrowTarget.CARTRIDGE_SLOT -> {
                        if (dockedConsole != null) {
                            val profile = ConsoleDockProfile.forPlatform(dockedConsole)
                            val slotX = slot.consoleX + profile.mediaSlotAnchor.x
                            val consoleTopY = kotlin.math.max(
                                profile.mediaSlotAnchor.y,
                                if (profile.poseStyle == DockPoseStyle.MINI_ARCADE_UPRIGHT) 0.19f else 0.10f,
                            )
                            Vector3(slotX, slot.consoleTopY + consoleTopY + 0.135f + bobY, slot.consoleZ + profile.mediaSlotAnchor.z)
                        } else {
                            Vector3(slot.consoleX, slot.consoleTopY + 0.195f + bobY, slot.consoleZ)
                        }
                    }
                    DockGuideArrowTarget.NONE -> Vector3(slot.consoleX, slot.consoleTopY + 0.195f, slot.consoleZ)
                }
                ensureTransform(arrow).apply {
                    setPosition(pos)
                    setEulerAngles(EulerAngles(0f, spinYaw, 0f))
                    setScaleVector(Vector3(pulse, pulse, pulse))
                }
            }
        }
    }

    /** Mounts the real 3D golden coin GLB (`prop_retro_coin.glb`) onto the Mario ? Block. */
    fun applyMarioCoinGlb(glbEntity: Entity) {
        if (!::marioBlockRoot.isInitialized) {
            runCatching { glbEntity.destroy(true) }
            return
        }
        runCatching { marioCoinEntity?.destroy(true) }
        val wrapper = Entity().apply {
            setName("mario_coin_glb_vfx")
            components.set(TransformComponent(Vector3(0f, 0.14f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }
        ensureTransform(glbEntity).apply {
            setPosition(Vector3(0f, 0f, 0f))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(1.15f, 1.15f, 1.15f))
        }
        wrapper.addChild(glbEntity)
        marioBlockRoot.addChild(wrapper)
        marioCoinEntity = wrapper
    }

    fun syncMarioBlock(
        visible: Boolean,
        isEmptyBrown: Boolean,
        pos: Vec3,
        scale: Float,
        bounceOffsetY: Float,
        coinProgress: Float,
        elapsedSec: Float,
        bounceProgress: Float = 0f,
    ) {
        marioBlockRoot.enabled = visible
        if (!visible) return

        // Mario ? Block ALWAYS stays iconic golden '?' (even when only 1 page exists, still bounces & pops coins!)
        if (currentMarioBlockEmpty != false) {
            currentMarioBlockEmpty = false
            val nextTex = createQuestionBlockTexture(isEmpty = false, drawQuestionMark = true)
            val nextTopBot = createQuestionBlockTexture(isEmpty = false, drawQuestionMark = false)
            managedTextures.add(nextTex)
            managedTextures.add(nextTopBot)
            marioBlockMat?.setBaseColorTexture(nextTex)
            marioBlockTopBotMat?.setBaseColorTexture(nextTopBot)
        }

        // Authentic Mario ? Block punch-up + squash-and-stretch scale bounce
        val (sx, sy, sz) = if (bounceProgress in 0.001f..0.999f) {
            when {
                bounceProgress < 0.35f -> {
                    val u = bounceProgress / 0.35f
                    val burst = sin(u * Math.PI).toFloat()
                    Triple(scale * (1f + 0.18f * burst), scale * (1f + 0.14f * burst), scale * (1f + 0.18f * burst))
                }
                bounceProgress < 0.72f -> {
                    val u = (bounceProgress - 0.35f) / 0.37f
                    val squash = sin(u * Math.PI).toFloat()
                    Triple(scale * (1f + 0.10f * squash), scale * (1f - 0.12f * squash), scale * (1f + 0.10f * squash))
                }
                else -> {
                    val u = (bounceProgress - 0.72f) / 0.28f
                    val settle = sin(u * Math.PI).toFloat() * 0.04f
                    Triple(scale * (1f + settle), scale * (1f + settle), scale * (1f + settle))
                }
            }
        } else {
            Triple(scale, scale, scale)
        }

        ensureTransform(marioBlockRoot).apply {
            setPosition(Vector3(pos.x, pos.y + bounceOffsetY, pos.z))
            setEulerAngles(EulerAngles(0f, elapsedSec * 18f, 0f))
            setScaleVector(Vector3(sx, sy, sz))
        }

        val showCoin = coinProgress in 0.01f..0.99f
        marioCoinEntity?.enabled = showCoin
        if (showCoin) {
            val arcY = 0.14f + sin(coinProgress * Math.PI).toFloat() * 0.26f
            val coinScale = if (coinProgress > 0.80f) (1f - (coinProgress - 0.80f) / 0.20f).coerceIn(0.1f, 1f) else 1f
            marioCoinEntity?.components?.get<TransformComponent>()?.apply {
                setPosition(Vector3(0f, arcY, 0f))
                setEulerAngles(EulerAngles(0f, coinProgress * 900f, 0f))
                setScaleVector(Vector3(coinScale, coinScale, coinScale))
            }
        }
    }

    fun resolveDockPhysicalButton(entity: Entity?): DockPhysicalButton? {
        if (entity == null) return null
        return dockButtonEntities.entries.firstOrNull { (_, btnEnt) -> isDescendantOf(entity, btnEnt) }?.key
    }

    fun triggerDockButtonPress(button: DockPhysicalButton) {
        dockButtonPressSec[button] = 0.20f
    }

    fun stepDockButtonAnimations(dt: Float) {
        val basePositions = mapOf(
            DockPhysicalButton.APPEARANCE to -0.042f,
            DockPhysicalButton.SETTINGS to 0.042f,
        )
        dockButtonEntities.forEach { (btn, ent) ->
            val rem = (dockButtonPressSec[btn] ?: 0f)
            val next = (rem - dt).coerceAtLeast(0f)
            dockButtonPressSec[btn] = next
            val phase = if (next > 0f) sin((next / 0.20f) * Math.PI).toFloat() else 0f
            val depress = phase * 0.008f
            val bx = basePositions[btn] ?: 0f
            ent.components[TransformComponent::class.java]?.setPosition(
                Vector3(bx, 0.024f - depress * 0.85f, 0.116f - depress * 0.45f),
            )
        }
    }

    private fun rebuildTvGeometry(skin: TvSkinStyle) {
        currentBuiltTvSkin = skin
        tvAppliedGeometryKey = null
        runCatching { tvChassisGlbEntity?.destroy(true) }
        runCatching { tvChassisFallback?.destroy(true) }
        runCatching { tvFrame.destroy(true) }
        runCatching { tvScreenBackdrop?.destroy(true) }
        runCatching { tvScreen.destroy(true) }
        runCatching { tvScreenMeshRes?.close() }
        runCatching { tvBackdropMeshRes?.close() }
        tvChassisGlbEntity = null
        tvChassisFallback = null
        tvScreenBackdrop = null
        tvScreenMeshRes = null
        tvBackdropMeshRes = null

        val frameRoot = Entity().apply {
            setName("tv_chassis_${skin.name}")
        }
        makeInteractableBox(frameRoot, skin.widthMeters, skin.heightMeters, skin.depthMeters)
        // Skip opaque colored placeholder box so translucent Giant GBA / Giant GBC & all TVs appear directly as real GLBs!
        tvChassisFallback = null
        tvFrame = frameRoot
        tvRoot.addChild(frameRoot)

        val spec = skin.screenSpec
        val (bgEnt, bgRes) = ProceduralMeshFactory.curvedBackdropEntity(
            name = "tv_backdrop_${skin.name}",
            fullWidth = spec.widthMeters,
            fullHeight = spec.heightMeters,
            curvature = spec.curvature,
            bulgeMeters = spec.bulgeMeters,
            colorHex = 0xFF060A12,
        )
        bgEnt.components.set(
            TransformComponent(
                Vector3(spec.offsetX, spec.offsetY, spec.baseZ),
                EulerAngles(spec.tiltPitchDeg, 0f, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        tvBackdropMeshRes = bgRes
        tvScreenBackdrop = bgEnt
        tvRoot.addChild(bgEnt)

        val noSigTex = createNoSignalTexture().also { managedTextures.add(it) }
        val (scrEnt, scrRes, scrMat) = ProceduralMeshFactory.curvedScreenEntity(
            name = "tv_screen_${skin.name}",
            fullWidth = spec.widthMeters,
            fullHeight = spec.heightMeters,
            curvature = spec.curvature,
            bulgeMeters = spec.bulgeMeters,
            activeScaleX = 1f,
            activeScaleY = 1f,
            initialTexture = noSigTex,
        )
        scrEnt.components.set(
            TransformComponent(
                Vector3(spec.offsetX, spec.offsetY, spec.baseZ),
                EulerAngles(spec.tiltPitchDeg, 0f, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        tvScreen = scrEnt
        tvScreenMeshRes = scrRes
        tvScreenMat = scrMat
        tvAppliedGeometryKey = "${skin.name}:200:200"
        tvRoot.addChild(scrEnt)
    }

    /** Attaches an async-loaded 3D `.glb` Console + Amiibo Dock pedestal onto [dockRoot] with zero-flicker hot-swap. */
    fun applyDockGlb(skin: DockSkinStyle, glbEntity: Entity) {
        currentBuiltDockSkin = skin
        runCatching { dockDeckEntity?.destroy(true) }
        runCatching { dockRingLeft?.destroy(true) }
        runCatching { dockRingRight?.destroy(true) }
        dockDeckEntity = null
        dockRingLeft = null
        dockRingRight = null
        runCatching { dockGlbEntity?.destroy(true) }
        glbEntity.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(0f, 0f, 0f))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
        dockRoot.addChild(glbEntity)
        dockGlbEntity = glbEntity

        // Immediately realign any currently docked Console & Amiibo to the new dock skin's exact pad & ring center!
        val slot = slotGeometryFor(skin)
        if (!consoleEjecting) {
            dockConsoleEntity?.let { ent ->
                ensureTransform(ent).setPosition(Vector3(slot.consoleX, slot.consoleTopY, slot.consoleZ))
            }
        }
        dockAmiiboEntity?.let { ent ->
            ensureTransform(ent).setPosition(Vector3(slot.amiiboX, slot.amiiboTopY, slot.amiiboZ))
        }
    }

    private fun rebuildDockSkinGeometry(skin: DockSkinStyle) {
        // Never spawn the legacy single-slot placeholder box; keep current GLB until applyDockGlb hot-swaps!
        currentBuiltDockSkin = skin
        runCatching { dockDeckEntity?.destroy(true) }
        runCatching { dockRingLeft?.destroy(true) }
        runCatching { dockRingRight?.destroy(true) }
        dockDeckEntity = null
        dockRingLeft = null
        dockRingRight = null
    }

    private fun createQuestionBlockCube(
        name: String,
        span: Float,
        sideTex: TextureResource,
        topBotTex: TextureResource,
    ): Triple<Entity, MeshResource, UnlitMaterial> {
        val sideMesh = ProceduralMeshFactory.MeshBuilder().apply { addBoxSidesOnly(span, span, span) }.buildResource("${name}_sides")
        val topBotMesh = ProceduralMeshFactory.MeshBuilder().apply { addBoxTopBottomOnly(span, span, span) }.buildResource("${name}_tb")
        managedMeshes.add(topBotMesh)
        val sideMat = UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setBaseColorTexture(sideTex)
        }
        val topBotMat = UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setBaseColorTexture(topBotTex)
        }
        marioBlockTopBotMat = topBotMat
        val root = Entity().apply {
            setName(name)
            components.set(TransformComponent())
        }
        root.addChild(ModelEntity(sideMesh, sideMat))
        root.addChild(ModelEntity(topBotMesh, topBotMat))
        return Triple(root, sideMesh, sideMat)
    }

    private fun createQuestionBlockTexture(isEmpty: Boolean, drawQuestionMark: Boolean = !isEmpty): TextureResource =
        Companion.createQuestionBlockTexture(isEmpty, drawQuestionMark)

    companion object {
        fun createQuestionBlockTexture(isEmpty: Boolean, drawQuestionMark: Boolean = !isEmpty): TextureResource {
            val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(if (isEmpty) 0xFF5C4033.toInt() else 0xFFF59E0B.toInt())
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isEmpty) 0xFF3E2723.toInt() else 0xFFB45309.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 10f
            }
            c.drawRect(5f, 5f, 123f, 123f, border)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = border.color }
            listOf(16f to 16f, 112f to 16f, 16f to 112f, 112f to 112f).forEach { (x, y) -> c.drawCircle(x, y, 5f, dot) }
            if (!isEmpty && drawQuestionMark) {
                val qPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFBEB.toInt()
                    textSize = 76f
                    typeface = Typeface.DEFAULT_BOLD
                    textAlign = Paint.Align.CENTER
                }
                c.drawText("?", 64f, 90f, qPaint)
            }
            return TextureResource.create(bmp)
        }
    }

    private fun createNoSignalTexture(stage: ImmersiveStage = ImmersiveStage.SELECT_CONSOLE): TextureResource {
        val w = 640
        val h = 480
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF090D16.toInt())

        // 1. Classic full-screen SMPTE color bars + CRT scanlines (preserves authentic NO SIGNAL state!)
        val bars = listOf(0xFFE2E8F0, 0xFFFACC15, 0xFF22D3EE, 0xFF4ADE80, 0xFFE879F9, 0xFFF87171, 0xFF38BDF8)
        val barW = w.toFloat() / bars.size
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        bars.forEachIndexed { idx, col ->
            paint.color = col.toInt()
            val left = idx * barW
            val right = if (idx == bars.lastIndex) w.toFloat() else (idx + 1) * barW
            c.drawRect(left, 0f, right, h.toFloat(), paint)
        }
        val scan = Paint().apply { color = 0x2A000000 }
        for (y in 0 until h step 6) {
            c.drawRect(0f, y.toFloat(), w.toFloat(), y + 2.5f, scan)
        }

        // 2. Top compact classic NO SIGNAL badge
        paint.color = 0xE60B1120.toInt()
        val topBadge = RectF(186f, 34f, w - 186f, 102f)
        c.drawRoundRect(topBadge, 18f, 18f, paint)
        val borderP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x8838BDF8.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        c.drawRoundRect(topBadge, 18f, 18f, borderP)
        val noSigP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF8FAFC.toInt()
            textSize = 36f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        c.drawText("NO SIGNAL", w / 2f, 80f, noSigP)

        // 3. Embedded 3D Tutorial Illustration Card (lower portion of the NO SIGNAL screen)
        val cardRect = RectF(40f, 148f, w - 40f, h - 42f)
        paint.color = 0xEE0B1324.toInt()
        c.drawRoundRect(cardRect, 26f, 26f, paint)
        val cfg = when (stage) {
            ImmersiveStage.SELECT_CONSOLE -> arrayOf(
                "tv_guides/guide_step_1.jpg",
                "STEP 1 / 3",
                "选择游戏主机",
                "捏合空中任意复古主机",
                "放入底座左侧插槽",
                "0xFF38BDF8",
            )
            ImmersiveStage.SELECT_AMIIBO -> arrayOf(
                "tv_guides/guide_step_2.jpg",
                "STEP 2 / 3",
                "选择主题手办",
                "捏合空中任意主题手办",
                "放入底座右侧插槽",
                "0xFFFACC15",
            )
            ImmersiveStage.SELECT_MEDIA, ImmersiveStage.PLAYING, ImmersiveStage.CROSS_PLATFORM_POOL, ImmersiveStage.CARTRIDGE_GALAXY -> arrayOf(
                "tv_guides/guide_step_3.jpg",
                "STEP 3 / 3",
                "插入游戏卡带",
                "捏合任意游戏卡带",
                "直接插入游戏机开玩",
                "0xFF4ADE80",
            )
        }
        val assetFile = cfg[0]
        val stepBadge = cfg[1]
        val stepTitle = cfg[2]
        val line1 = cfg[3]
        val line2 = cfg[4]
        val accentCol = cfg[5]
        val accentInt = java.lang.Long.decode(accentCol).toInt()
        borderP.color = accentInt
        borderP.strokeWidth = 3f
        c.drawRoundRect(cardRect, 26f, 26f, borderP)

        // Left side: 3D tutorial render inside rounded frame
        val imgRect = RectF(cardRect.left + 22f, cardRect.top + 38f, cardRect.left + 298f, cardRect.top + 245f)
        val guideBmp = runCatching {
            assetManager?.open(assetFile)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }.getOrNull()
        if (guideBmp != null) {
            c.save()
            val clipPath = android.graphics.Path().apply { addRoundRect(imgRect, 16f, 16f, android.graphics.Path.Direction.CW) }
            c.clipPath(clipPath)
            c.drawBitmap(guideBmp, null, imgRect, Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
            guideBmp.recycle()
            borderP.color = 0x66FFFFFF
            borderP.strokeWidth = 2f
            c.drawRoundRect(imgRect, 16f, 16f, borderP)
        }

        // Right side: Step pill + bold title + concise instructions
        val tx = imgRect.right + 26f
        val pillRect = RectF(tx, cardRect.top + 48f, tx + 136f, cardRect.top + 84f)
        paint.color = accentInt
        c.drawRoundRect(pillRect, 18f, 18f, paint)
        val pillTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF090D16.toInt()
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        c.drawText(stepBadge, pillRect.centerX(), pillRect.top + 26f, pillTxt)

        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF8FAFC.toInt()
            textSize = 32f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCBD5E1.toInt()
            textSize = 22f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.LEFT
        }
        c.drawText(stepTitle, tx, cardRect.top + 134f, titleP)
        c.drawText(line1, tx, cardRect.top + 178f, subP)
        c.drawText(line2, tx, cardRect.top + 212f, subP)
        return TextureResource.create(bmp)
    }

    private fun makeInteractableBox(
        entity: Entity,
        width: Float,
        height: Float,
        depth: Float,
        withHover: Boolean = true,
    ) {
        val shape = ShapeResource.createBox(
            Vector3(width.coerceAtLeast(0.04f), height.coerceAtLeast(0.04f), depth.coerceAtLeast(0.04f)),
        )
        val mat = PhysicsMaterialResource(0.2f, 0.2f, 0.65f)
        managedShapes.add(shape)
        managedPhysicsMats.add(mat)
        entity.components.set(CollisionComponent(listOf(shape), mat))
        entity.components.set(InteractableComponent())
    }

    fun setDockDemoNoticeVisible(visible: Boolean) {
        dockDemoNoticeEntity?.enabled = visible
    }

    private fun buildDockDemoNoticeQuad() {
        val bmp = Bitmap.createBitmap(640, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.TRANSPARENT)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFDE68A.toInt()
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(4f, 0f, 1.5f, 0xCC000000.toInt())
        }
        val fm = paint.fontMetrics
        val baseline = 36f - (fm.ascent + fm.descent) * 0.5f
        c.drawText("演示模式，仅为体验，可在设置中切换为普通模式", 320f, baseline, paint)
        val tex = TextureResource.create(bmp)
        runCatching { if (!bmp.isRecycled) bmp.recycle() }
        val (ent, meshRes, mat) = ProceduralMeshFactory.screenQuadEntity(
            name = "dock_demo_notice_3d",
            width = 0.34f,
            height = 0.038f,
            initialTexture = tex,
        )
        mat.setBlendingMode(com.pico.spatial.core.ecs.resource.BlendingMode.TRANSPARENT)
        ent.components.set(
            TransformComponent(
                Vector3(0f, -0.095f, 0.145f),
                EulerAngles(-18f, 0f, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        ent.enabled = false
        dockRoot.addChild(ent)
        dockDemoNoticeEntity = ent
        dockDemoNoticeMeshRes = meshRes
        dockDemoNoticeTexRes = tex
    }

    fun release() {
        consoleMiniScreens.values.forEach { rig ->
            runCatching { rig.entity.destroy(true) }
            runCatching { rig.meshRes.close() }
        }
        consoleMiniScreens.clear()
        showcaseSlotRoots.values.forEach { runCatching { it.destroy(true) } }
        showcaseSlotRoots.clear()
        showcaseSlotWorldPos.clear()
        runCatching { dockGlbEntity?.destroy(true) }
        dockGlbEntity = null
        runCatching { guideArrowGlbEntity?.destroy(true) }
        guideArrowGlbEntity = null
        runCatching { dockAmiiboAnimController?.stop() }
        runCatching { dockAmiiboAnimController?.close() }
        dockAmiiboAnimController = null
        runCatching { dockMediaStickerMeshRes?.close() }
        dockMediaStickerMeshRes = null
        runCatching { dockMediaStickerTexRes?.close() }
        dockMediaStickerTexRes = null
        managedMeshes.forEach { runCatching { it.close() } }
        managedMeshes.clear()
        runCatching { tvScreenMeshRes?.close() }
        runCatching { tvBackdropMeshRes?.close() }
        tvScreenMeshRes = null
        tvBackdropMeshRes = null
        managedShapes.forEach { runCatching { it.close() } }
        managedShapes.clear()
        managedPhysicsMats.forEach { runCatching { it.close() } }
        managedPhysicsMats.clear()
        managedTextures.forEach { runCatching { it.close() } }
        managedTextures.clear()
    }

    private data class DockSkinVisual(
        val deckHex: Long,
        val deckOpacity: Float,
        val leftRingHex: Long,
        val rightRingHex: Long,
    )
}
