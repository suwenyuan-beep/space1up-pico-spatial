package com.yuha.picoretromuseum.lab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.simulation.CollisionResponseMode
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingData
import com.yuha.picoretromuseum.model.RetroGame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "ZeroGLabWorld"

/**
 * Pure float quaternion utilities matching PICO SDK Quat(x, y, z, w).
 */
internal object QuatMath {
    val IDENTITY = Quat(0f, 0f, 0f, 1f)

    fun normalize(q: Quat): Quat {
        val len = sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w)
        return if (len > 1e-6f) {
            val inv = 1f / len
            Quat(q.x * inv, q.y * inv, q.z * inv, q.w * inv)
        } else {
            IDENTITY
        }
    }

    fun mul(a: Quat, b: Quat): Quat = Quat(
        a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y,
        a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x,
        a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
        a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z,
    )

    fun conjugate(q: Quat): Quat = Quat(-q.x, -q.y, -q.z, q.w)

    fun fromAxisAngle(ax: Float, ay: Float, az: Float, angleRad: Float): Quat {
        val len = sqrt(ax * ax + ay * ay + az * az)
        if (len < 1e-6f || abs(angleRad) < 1e-6f) return IDENTITY
        val half = angleRad * 0.5f
        val s = sin(half) / len
        return Quat(ax * s, ay * s, az * s, cos(half))
    }

    fun integrateAngularVelocity(q: Quat, wx: Float, wy: Float, wz: Float, dt: Float): Quat {
        val speed = sqrt(wx * wx + wy * wy + wz * wz)
        if (speed < 1e-5f) return q
        val dq = fromAxisAngle(wx / speed, wy / speed, wz / speed, speed * dt)
        return normalize(mul(dq, q))
    }

    fun rotateVector(q: Quat, v: Vector3): Vector3 {
        val tx = 2f * (q.y * v.z - q.z * v.y)
        val ty = 2f * (q.z * v.x - q.x * v.z)
        val tz = 2f * (q.x * v.y - q.y * v.x)
        return Vector3(
            v.x + q.w * tx + (q.y * tz - q.z * ty),
            v.y + q.w * ty + (q.z * tx - q.x * tz),
            v.z + q.w * tz + (q.x * ty - q.y * tx),
        )
    }

    fun fromEulerDeg(pitchDeg: Float, yawDeg: Float, rollDeg: Float): Quat {
        val qy = fromAxisAngle(0f, 1f, 0f, Math.toRadians(yawDeg.toDouble()).toFloat())
        val qx = fromAxisAngle(1f, 0f, 0f, Math.toRadians(pitchDeg.toDouble()).toFloat())
        val qz = fromAxisAngle(0f, 0f, 1f, Math.toRadians(rollDeg.toDouble()).toFloat())
        return normalize(mul(mul(qy, qx), qz))
    }
}

enum class ExhibitDiveAction {
    ENTER_L2_CONSOLE,
    ENTER_L3_DIRECT,
    INSPECT_ONLY,
}

class ZeroGBody(
    val id: String,
    val label: String,
    val layer: LabLayer,
    val diveAction: ExhibitDiveAction,
    val entity: Entity,
    val homePos: Vector3,
    val baseScale: Float,
    val collisionRadius: Float,
    val ambientSpinY: Float,
    val bobPhase: Float,
    private val transformComp: TransformComponent? = null,
) {
    var posX: Float = homePos.x
    var posY: Float = homePos.y
    var posZ: Float = homePos.z

    var velX: Float = 0f
    var velY: Float = 0f
    var velZ: Float = 0f

    var rot: Quat = QuatMath.IDENTITY
    var angVelX: Float = 0f
    var angVelY: Float = ambientSpinY
    var angVelZ: Float = 0f

    var currentScale: Float = baseScale
    var activeInPool: Boolean = true
    var isGrabbed: Boolean = false
    var lastPushTimeSec: Float = -10f

    // Dirty-check caches to eliminate redundant native ECS bridge calls every frame
    private var lastAppliedPosX: Float = Float.NaN
    private var lastAppliedPosY: Float = Float.NaN
    private var lastAppliedPosZ: Float = Float.NaN
    private var lastAppliedScale: Float = -1f
    private var lastAppliedRot: Quat? = null
    private val cachedTransform: TransformComponent? = transformComp ?: entity.components.get<TransformComponent>()

    fun applyVisible(visible: Boolean) {
        if (entity.enabled != visible) {
            entity.enabled = visible
        }
    }

    fun resetToHome(yawOffsetDeg: Float = 0f) {
        posX = homePos.x
        posY = homePos.y
        posZ = homePos.z
        velX = 0f
        velY = 0f
        velZ = 0f
        rot = QuatMath.fromEulerDeg(8f, yawOffsetDeg, 0f)
        angVelX = 0f
        angVelY = ambientSpinY
        angVelZ = 0f
        currentScale = baseScale
        isGrabbed = false
        lastAppliedPosX = Float.NaN
    }

    fun positionVec(): Vector3 = Vector3(posX, posY, posZ)

    fun syncTransform(panOffset: Vector3, eyeOffset: Vector3, warpScaleMul: Float, elapsedSec: Float) {
        val bobY = if (!isGrabbed && warpScaleMul > 0.9f) {
            sin(elapsedSec * 1.35f + bobPhase) * 0.012f
        } else {
            0f
        }
        val tx = posX + panOffset.x + eyeOffset.x
        val ty = posY + panOffset.y + eyeOffset.y + bobY
        val tz = posZ + panOffset.z + eyeOffset.z
        val finalScale = (currentScale * warpScaleMul).coerceAtLeast(0.001f)
        val tc = cachedTransform ?: entity.components.get<TransformComponent>() ?: return

        if (abs(tx - lastAppliedPosX) > 0.00025f || abs(ty - lastAppliedPosY) > 0.00025f || abs(tz - lastAppliedPosZ) > 0.00025f) {
            lastAppliedPosX = tx
            lastAppliedPosY = ty
            lastAppliedPosZ = tz
            tc.setPosition(Vector3(tx, ty, tz))
        }
        val prevRot = lastAppliedRot
        if (prevRot == null || abs(prevRot.x * rot.x + prevRot.y * rot.y + prevRot.z * rot.z + prevRot.w * rot.w) < 0.99998f) {
            lastAppliedRot = rot
            tc.setEulerAngles(rot.toEulerAngles())
        }
        if (abs(finalScale - lastAppliedScale) > 0.0005f) {
            lastAppliedScale = finalScale
            tc.setScaleVector(Vector3(finalScale, finalScale, finalScale))
        }
    }
}

private data class LoadedGlbPack(
    val l1Models: Map<String, Entity>,
    val l2Models: Map<String, Entity>,
)

/**
 * Owns all pre-allocated 3D exhibits for L1 / L2 / L3 and runs 90Hz Zero-G physics + hand push/grab/scale.
 * All layers are pre-built once and reused across infinite warp cycles (zero runtime allocation / zero leak).
 */
class ZeroGLabWorld {

    companion object {
        const val MAX_L3_POOL = 64
        const val DIVE_SCALE_THRESHOLD = 2.2f
        const val PINCH_ENGAGE_THRESHOLD = 0.72f
        const val PINCH_RELEASE_THRESHOLD = 0.45f
    }

    val l1Bodies = mutableListOf<ZeroGBody>()
    val l2Bodies = mutableListOf<ZeroGBody>()
    val l3Bodies = mutableListOf<ZeroGBody>()

    private val entityToBody = HashMap<Entity, ZeroGBody>()
    private val managedMeshes = mutableListOf<MeshResource>()
    private val managedTextures = mutableListOf<TextureResource>()
    private val managedShapes = mutableListOf<ShapeResource>()
    private var sharedPhysicsMat: PhysicsMaterialResource? = null

    var zonePanOffset = Vector3(0f, 0f, 0f)
        private set
    var eyeOffset = Vector3(0f, 0f, 0f)
        private set
    private var activeLayerSnapshot: LabLayer = LabLayer.L1_CONSOLES

    fun setEyeOffset(offset: Vector3) {
        eyeOffset = offset
        bodiesForLayer(activeLayerSnapshot).forEach { b ->
            if (b.activeInPool) {
                b.syncTransform(zonePanOffset, eyeOffset, 1f, simTimeSec)
            }
        }
    }

    // Hand tracking interaction state
    private var prevLeftPalm: Vector3? = null
    private var prevRightPalm: Vector3? = null
    private var prevLeftIndex: Vector3? = null
    private var prevRightIndex: Vector3? = null

    private var leftPinching = false
    private var rightPinching = false
    private var grabbedBody: ZeroGBody? = null
    private var grabHandSide: Int = 0 // 1=left, 2=right, 3=both
    private var lastGrabPinchPos: Vector3? = null
    private var lastGrabPinchRot: Quat? = null
    private var grabReleaseVel = Vector3(0f, 0f, 0f)

    // Two-hand object scale state
    private var twoHandStartDist: Float = 0f
    private var twoHandStartScale: Float = 1f
    private var twoHandStartMid: Vector3? = null
    private var twoHandStartDir: Vector3? = null

    // Air-grab roam & two-hand inward return state
    private var airGrabActive = false
    private var airGrabLastPos: Vector3? = null
    private var twoHandAirStartDist: Float = 0f
    private var twoHandAirReturnArmed = false

    // Telemetry outputs
    var lastPhysicsCpuMs: Float = 0f
        private set
    var activeScaleReadout: String = ""
        private set
    var lastGestureHint: String = "轻推物体 / 单手抓转 / 双手拉大>2.2x穿入 / 空白处双手收拢返回"
        private set
    var currentZoneLabel: String = "展区 A-C"
        private set

    private var simTimeSec: Float = 0f

    /**
     * Loads bundled .glb assets off the MainThread, then constructs all L1/L2/L3 ECS hierarchies on MainThread.
     */
    suspend fun initialize(
        games: List<RetroGame>,
        addEntity: (Entity) -> Unit,
    ) {
        val loaded = withContext(Dispatchers.IO) {
            val l1Keys = listOf("fc", "gba", "sfc", "md", "gbc", "n64", "gb", "ps1", "all")
            val l2Keys = listOf(
                "diorama_mario_pipe_block",
                "diorama_castlevania_gothic",
                "diorama_megaman_lab",
                "diorama_kirby_vortex",
                "diorama_pokemon_stadium",
                "logo_nintendo",
                "logo_konami",
                "logo_capcom",
                "logo_fc",
                "logo_gba",
                "logo_ps1",
            )
            val l1Map = LinkedHashMap<String, Entity>()
            for (k in l1Keys) {
                runCatching { Entity.load("asset://models/$k.glb") }
                    .onSuccess { l1Map[k] = it }
                    .onFailure { Log.w(TAG, "Optional L1 glb missing: $k.glb", it) }
            }
            val l2Map = LinkedHashMap<String, Entity>()
            for (k in l2Keys) {
                runCatching { Entity.load("asset://models/$k.glb") }
                    .onSuccess { l2Map[k] = it }
                    .onFailure { Log.w(TAG, "Optional L2 glb missing: $k.glb", it) }
            }
            LoadedGlbPack(l1Map, l2Map)
        }

        // MainThread ECS assembly: mount every exhibit wrapper directly onto SpatialView scene
        sharedPhysicsMat = PhysicsMaterialResource(0.2f, 0.2f, 0.65f)

        buildL1HardwareGallery(addEntity, loaded.l1Models)
        buildL2PropsAndLogos(addEntity, loaded.l2Models)
        buildL3ZeroGCartridgePool(addEntity, games)

        setActiveLayerImmediate(LabLayer.L1_CONSOLES, stressCount = 36)

        Log.i(
            TAG,
            "[LAB_ASSETS] l1Glb=${loaded.l1Models.size}/9 l2Glb=${loaded.l2Models.size}/11 " +
                "l1Bodies=${l1Bodies.size} l2Bodies=${l2Bodies.size} l3Bodies=${l3Bodies.size}",
        )
        val posCheck = l1Bodies.take(3).joinToString(" | ") { b ->
            val p = b.entity.components.get<TransformComponent>()?.position
            "${b.id}=(${p?.x},${p?.y},${p?.z}) enabled=${b.entity.enabled}"
        }
        Log.i(TAG, "[LAB_POS_CHECK] $posCheck")
    }

    private fun registerInteractableBody(
        addEntity: (Entity) -> Unit,
        id: String,
        label: String,
        layer: LabLayer,
        diveAction: ExhibitDiveAction,
        visualChild: Entity,
        homePos: Vector3,
        baseScale: Float,
        collisionRadius: Float,
        ambientSpinY: Float,
        bobPhase: Float,
        initialYawDeg: Float = 0f,
    ): ZeroGBody {
        val wrapper = Entity()
        wrapper.addChild(visualChild)

        val tc = TransformComponent(
            Vector3(homePos.x + eyeOffset.x, homePos.y + eyeOffset.y, homePos.z + eyeOffset.z),
            EulerAngles(8f, initialYawDeg, 0f),
            Vector3(baseScale, baseScale, baseScale),
        )
        wrapper.components.set(tc)

        val physMat = sharedPhysicsMat!!
        val shape = ShapeResource.createSphere(collisionRadius)
        managedShapes.add(shape)
        wrapper.components.set(CollisionComponent(listOf(shape), physMat, CollisionResponseMode.TRIGGER_LITE))
        wrapper.components.set(InteractableComponent())

        addEntity(wrapper)

        val body = ZeroGBody(
            id = id,
            label = label,
            layer = layer,
            diveAction = diveAction,
            entity = wrapper,
            homePos = homePos,
            baseScale = baseScale,
            collisionRadius = collisionRadius,
            ambientSpinY = ambientSpinY,
            bobPhase = bobPhase,
            transformComp = tc,
        )
        body.resetToHome(initialYawDeg)
        body.syncTransform(Vector3(0f, 0f, 0f), eyeOffset, 1f, 0f)

        entityToBody[wrapper] = body
        entityToBody[visualChild] = body
        return body
    }

    /**
     * L1: 8 real 3D consoles + 3 global physical artifacts floating naturally at varied heights/depths.
     */
    private fun buildL1HardwareGallery(addEntity: (Entity) -> Unit, l1Models: Map<String, Entity>) {
        data class L1Spec(
            val key: String,
            val label: String,
            val pos: Vector3,
            val scale: Float,
            val radius: Float,
            val fallbackHex: Long,
            val dive: ExhibitDiveAction,
        )

        val specs = listOf(
            // Front-mid hero consoles (well-spaced mid-air gallery in front of user, never on floor)
            L1Spec("fc", "NES / Famicom", Vector3(-0.34f, 1.40f, -1.26f), 1.55f, 0.16f, 0xFFB91C1C, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("sfc", "Super Famicom", Vector3(0.34f, 1.46f, -1.32f), 1.55f, 0.16f, 0xFF64748B, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("gba", "Game Boy Advance", Vector3(-0.72f, 1.24f, -1.16f), 1.48f, 0.14f, 0xFF4F46E5, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("ps1", "PlayStation", Vector3(0.70f, 1.28f, -1.22f), 1.48f, 0.16f, 0xFF94A3B8, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("n64", "Nintendo 64", Vector3(-0.56f, 1.66f, -1.56f), 1.55f, 0.16f, 0xFF1E293B, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("md", "Mega Drive", Vector3(0.54f, 1.68f, -1.60f), 1.55f, 0.16f, 0xFF18181B, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("gbc", "Game Boy Color", Vector3(-0.95f, 1.50f, -1.42f), 1.45f, 0.13f, 0xFF7C3AED, ExhibitDiveAction.ENTER_L2_CONSOLE),
            L1Spec("gb", "Game Boy", Vector3(0.95f, 1.52f, -1.46f), 1.45f, 0.13f, 0xFFCBD5E1, ExhibitDiveAction.ENTER_L2_CONSOLE),
            // 3 Global Physical Artifacts
            L1Spec("artifact_cube", "透明亚克力卡带魔方 · 全部游戏", Vector3(0.0f, 1.18f, -1.12f), 1.05f, 0.14f, 0xFF38BDF8, ExhibitDiveAction.ENTER_L3_DIRECT),
            L1Spec("artifact_trophy", "红金陶瓷爱心奖杯 · 我的收藏", Vector3(-0.32f, 1.08f, -1.14f), 1.05f, 0.12f, 0xFFEF4444, ExhibitDiveAction.ENTER_L3_DIRECT),
            L1Spec("artifact_hourglass", "玻璃黄铜沙漏 · 历史记录", Vector3(0.32f, 1.08f, -1.14f), 1.05f, 0.12f, 0xFFF59E0B, ExhibitDiveAction.ENTER_L3_DIRECT),
        )

        specs.forEachIndexed { idx, s ->
            val visual = when (s.key) {
                "artifact_cube" -> createAcrylicCartridgeCubeEntity()
                "artifact_trophy" -> createCrimsonGoldHeartTrophyEntity()
                "artifact_hourglass" -> createGlassBrassHourglassEntity()
                else -> l1Models[s.key] ?: createPbrBoxEntity(
                    name = "l1_fallback_${s.key}",
                    w = 0.16f, h = 0.06f, d = 0.13f,
                    colorHex = s.fallbackHex, metallic = 0.25f, roughness = 0.35f,
                )
            }
            val body = registerInteractableBody(
                addEntity = addEntity,
                id = "l1_${s.key}",
                label = s.label,
                layer = LabLayer.L1_CONSOLES,
                diveAction = s.dive,
                visualChild = visual,
                homePos = s.pos,
                baseScale = s.scale,
                collisionRadius = s.radius,
                ambientSpinY = if (idx % 2 == 0) 0.26f else -0.22f,
                bobPhase = idx * 0.72f,
                initialYawDeg = (idx - 5) * 14f,
            )
            l1Bodies.add(body)
        }
    }

    /**
     * L2: 36 sculpted 3D props & metallic publisher logos in a 240-deg, 3-depth arc with L/M/S sizing.
     * Strictly NO miniature cartridges in L2.
     */
    private fun buildL2PropsAndLogos(addEntity: (Entity) -> Unit, l2Models: Map<String, Entity>) {
        // Shared procedural meshes for L2 museum props (keeps GPU memory lean!)
        val cubeMesh = buildSharedBoxMesh("l2_shared_cube", 0.13f, 0.13f, 0.13f)
        val plaqueMesh = buildSharedBoxMesh("l2_shared_plaque", 0.24f, 0.085f, 0.026f)
        val pillarMesh = buildSharedBoxMesh("l2_shared_gem", 0.09f, 0.15f, 0.09f)

        val l2Labels = listOf(
            "马力欧问号砖与水管", "恶魔城哥特徽章", "洛克人实验室", "星之卡比旋涡", "宝可梦竞技场",
            "Nintendo 立体标牌", "KONAMI 金属标牌", "CAPCOM 金属标牌", "FC 经典徽标", "GBA 经典徽标", "PS1 经典徽标",
            "塞尔达纯金三角", "NAMCO 金属标牌", "SQUARE 金属标牌", "TECHNOS 金属标牌", "HUDSON 金属标牌",
            "SEGA 金属标牌", "SNK 金属标牌", "ATLUS 金属标牌", "SUNSOFT 金属标牌",
            "动作 ACT 雕塑", "角色扮演 RPG 雕塑", "射击 STG 雕塑", "平台跳跃 PLT 雕塑",
            "格斗 FTG 雕塑", "竞速 RAC 雕塑", "益智 PUZ 雕塑", "冒险 AVG 雕塑",
            "体育 SPT 雕塑", "策略 SLG 雕塑", "音乐 MUS 雕塑", "街机 ARC 雕塑",
            "本机全部游戏魔方", "本机收藏金杯", "本机历史沙漏", "黄金典藏星徽",
        )

        val glbOrder = listOf(
            "diorama_mario_pipe_block", "diorama_castlevania_gothic", "diorama_megaman_lab",
            "diorama_kirby_vortex", "diorama_pokemon_stadium",
            "logo_nintendo", "logo_konami", "logo_capcom", "logo_fc", "logo_gba", "logo_ps1",
        )

        val paletteHex = longArrayOf(
            0xFFFACC15, 0xFFDC2626, 0xFF2563EB, 0xFFEC4899, 0xFF10B981,
            0xFFD97706, 0xFF94A3B8, 0xFF0EA5E9, 0xFF8B5CF6, 0xFFF97316,
            0xFFEAB308, 0xFF14B8A6,
        )

        val total = 36
        for (i in 0 until total) {
            // 3 depth rings (near 1.15m, mid 1.65m, far 2.25m) across a 240-deg arc (-120..+120 deg)
            val depthTier = i % 3
            val slotInTier = i / 3 // 0..11
            val arcFrac = (slotInTier + 0.5f) / 12f
            val angleDeg = -112f + arcFrac * 224f + (depthTier - 1) * 7f
            val angleRad = Math.toRadians(angleDeg.toDouble()).toFloat()
            val radiusM = when (depthTier) {
                0 -> 1.18f
                1 -> 1.68f
                else -> 2.24f
            }
            val heightM = when (depthTier) {
                0 -> 1.06f + (slotInTier % 3) * 0.22f
                1 -> 1.24f + ((slotInTier + 1) % 3) * 0.24f
                else -> 1.42f + ((slotInTier + 2) % 3) * 0.26f
            }
            val pos = Vector3(sin(angleRad) * radiusM, heightM, -cos(angleRad) * radiusM)

            // L / M / S sizing hierarchy
            val sizeTierScale = when {
                i < 5 -> 1.18f // Large hero dioramas
                i < 16 -> 0.96f // Medium metal publisher plaques & icons
                else -> 0.78f // Small sculpted genre collectibles
            }

            val visual: Entity = if (i < glbOrder.size && l2Models.containsKey(glbOrder[i])) {
                l2Models[glbOrder[i]]!!
            } else {
                val colorHex = paletteHex[i % paletteHex.size]
                val isPlaque = i in 12..19
                val mesh = when {
                    isPlaque -> plaqueMesh
                    i % 2 == 0 -> cubeMesh
                    else -> pillarMesh
                }
                val mat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(hexToColor4(colorHex))
                    setMetallic(if (isPlaque || i == 11) 0.82f else 0.35f)
                    setRoughness(if (isPlaque || i == 11) 0.22f else 0.32f)
                }
                if (isPlaque) {
                    val plaqueTex = createPlaqueTexture(l2Labels[i], colorHex)
                    managedTextures.add(plaqueTex)
                    mat.setBaseColorTexture(plaqueTex)
                }
                ModelEntity(mesh, mat)
            }

            val body = registerInteractableBody(
                addEntity = addEntity,
                id = "l2_prop_$i",
                label = l2Labels.getOrElse(i) { "L2 展品 #$i" },
                layer = LabLayer.L2_PROPS,
                diveAction = ExhibitDiveAction.ENTER_L3_DIRECT,
                visualChild = visual,
                homePos = pos,
                baseScale = sizeTierScale,
                collisionRadius = 0.13f * sizeTierScale,
                ambientSpinY = if (i % 2 == 0) 0.24f else -0.20f,
                bobPhase = i * 0.45f,
                initialYawDeg = -angleDeg * 0.65f,
            )
            l2Bodies.add(body)
        }
    }

    /**
     * L3: 64 pre-pooled Zero-G physical 3D Cartridges & Game Boxes driven by catalog.sqlite titles.
     * Uses shared geometry meshes so switching [24 / 36 / 48 / 64] has zero allocations.
     */
    private fun buildL3ZeroGCartridgePool(addEntity: (Entity) -> Unit, games: List<RetroGame>) {
        // Shared molded cartridge shell & game box meshes
        val cartShellMesh = buildCartridgeMesh("l3_shared_cart_shell")
        val boxShellMesh = buildSharedBoxMesh("l3_shared_game_box", 0.145f, 0.195f, 0.032f)
        val cartLabelMesh = buildSharedBoxMesh("l3_shared_cart_label", 0.098f, 0.105f, 0.004f)
        val boxLabelMesh = buildSharedBoxMesh("l3_shared_box_label", 0.136f, 0.184f, 0.004f)
        val goldEdgeMesh = buildSharedBoxMesh("l3_shared_gold_edge", 0.092f, 0.012f, 0.010f)

        val goldMat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.95f, 0.78f, 0.26f, 1f))
            setMetallic(0.92f)
            setRoughness(0.20f)
        }

        val goldenAngle = 2.3999632f // Organic Fibonacci 3D cloud scatter (never flat shelves)
        for (i in 0 until MAX_L3_POOL) {
            val game = if (games.isNotEmpty()) games[i % games.size] else null
            val title = game?.title ?: "Classic Retro #${i + 1}"
            val platformTag = game?.platform?.name ?: "FC"
            val year = game?.releaseYear ?: (1985 + (i % 15))
            val accentHex = game?.boxColorHex ?: defaultRetroPalette(i)
            val isBox = i % 3 == 0 // Mix of collector boxes and bare physical cartridges

            // Organic 3D living-room scatter floating around eye level (never piled near floor)
            val t = (i + 0.5f) / MAX_L3_POOL.toFloat()
            val theta = i * goldenAngle
            val dist = 0.92f + (i % 5) * 0.34f + t * 0.25f
            val arcAngle = ((theta % (2f * PI.toFloat())) - PI.toFloat()) * 0.72f
            val px = sin(arcAngle) * dist
            val pz = -cos(arcAngle) * dist + 0.12f
            val py = 0.95f + ((i * 7) % 11) / 10f * 1.00f

            val shellColorHex = when {
                isBox -> accentHex
                i % 9 == 0 -> 0xFFD4AF37 // Gold Zelda-style special cart!
                i % 5 == 0 -> 0xFFE2E8F0 // Classic NES matte grey
                else -> accentHex
            }
            val shellMat = PhysicallyBasedMaterial.create().apply {
                setBaseColor(hexToColor4(shellColorHex))
                setMetallic(if (shellColorHex == 0xFFD4AF37L) 0.85f else 0.08f)
                setRoughness(if (isBox) 0.58f else 0.38f)
            }

            val rootVisual = Entity()
            val shellEnt = ModelEntity(if (isBox) boxShellMesh else cartShellMesh, shellMat)
            rootVisual.addChild(shellEnt)

            // Crisp cover art label plate with real title from catalog.sqlite
            val labelTex = createGameCoverTexture(title, platformTag, year, accentHex, isBox)
            managedTextures.add(labelTex)
            val labelMat = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(1f, 1f, 1f, 1f))
                setBaseColorTexture(labelTex)
                setMetallic(0.05f)
                setRoughness(0.32f)
            }
            val labelEnt = ModelEntity(if (isBox) boxLabelMesh else cartLabelMesh, labelMat).apply {
                components.set(
                    TransformComponent(
                        Vector3(0f, if (isBox) 0f else 0.008f, if (isBox) 0.0165f else 0.0115f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }
            rootVisual.addChild(labelEnt)

            if (!isBox) {
                val pinEnt = ModelEntity(goldEdgeMesh, goldMat).apply {
                    components.set(
                        TransformComponent(
                            Vector3(0f, -0.072f, 0f),
                            EulerAngles(0f, 0f, 0f),
                            Vector3(1f, 1f, 1f),
                        )
                    )
                }
                rootVisual.addChild(pinEnt)
            }

            val body = registerInteractableBody(
                addEntity = addEntity,
                id = "l3_cart_$i",
                label = "$title ($platformTag)",
                layer = LabLayer.L3_CARTS,
                diveAction = ExhibitDiveAction.INSPECT_ONLY,
                visualChild = rootVisual,
                homePos = Vector3(px, py, pz),
                baseScale = if (isBox) 1.0f else 1.08f,
                collisionRadius = if (isBox) 0.115f else 0.095f,
                ambientSpinY = if (i % 2 == 0) 0.18f else -0.15f,
                bobPhase = i * 0.61f,
                initialYawDeg = (i * 37f) % 360f,
            )
            l3Bodies.add(body)
        }
    }

    private fun createAcrylicCartridgeCubeEntity(): Entity {
        val root = Entity()
        val outerMesh = buildSharedBoxMesh("l1_acrylic_outer", 0.17f, 0.17f, 0.17f)
        val outerMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.82f, 0.94f, 1.0f, 0.30f))
            setMetallic(0.10f)
            setRoughness(0.08f)
        }
        root.addChild(ModelEntity(outerMesh, outerMat))

        val innerMesh = buildSharedBoxMesh("l1_acrylic_core", 0.082f, 0.092f, 0.022f)
        val innerMat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.98f, 0.80f, 0.24f, 1f))
            setMetallic(0.86f)
            setRoughness(0.22f)
        }
        root.addChild(ModelEntity(innerMesh, innerMat))
        return root
    }

    private fun createCrimsonGoldHeartTrophyEntity(): Entity {
        val root = Entity()
        val baseMesh = buildSharedBoxMesh("l1_trophy_base", 0.10f, 0.036f, 0.10f)
        val goldMat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.96f, 0.78f, 0.28f, 1f))
            setMetallic(0.88f)
            setRoughness(0.20f)
        }
        val baseEnt = ModelEntity(baseMesh, goldMat).apply {
            components.set(TransformComponent(Vector3(0f, -0.055f, 0f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f)))
        }
        root.addChild(baseEnt)

        val gemMesh = buildSharedBoxMesh("l1_trophy_heart", 0.082f, 0.082f, 0.044f)
        val crimsonMat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.92f, 0.14f, 0.24f, 1f))
            setMetallic(0.25f)
            setRoughness(0.14f)
        }
        val gemEnt = ModelEntity(gemMesh, crimsonMat).apply {
            components.set(TransformComponent(Vector3(0f, 0.024f, 0f), EulerAngles(0f, 0f, 45f), Vector3(1f, 1f, 1f)))
        }
        root.addChild(gemEnt)
        return root
    }

    private fun createGlassBrassHourglassEntity(): Entity {
        val root = Entity()
        val capMesh = buildSharedBoxMesh("l1_hg_cap", 0.092f, 0.018f, 0.092f)
        val brassMat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.84f, 0.65f, 0.28f, 1f))
            setMetallic(0.90f)
            setRoughness(0.24f)
        }
        val topCap = ModelEntity(capMesh, brassMat).apply {
            components.set(TransformComponent(Vector3(0f, 0.068f, 0f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f)))
        }
        val botCap = ModelEntity(capMesh, brassMat).apply {
            components.set(TransformComponent(Vector3(0f, -0.068f, 0f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f)))
        }
        root.addChild(topCap)
        root.addChild(botCap)

        val glassMesh = buildSharedBoxMesh("l1_hg_glass", 0.064f, 0.118f, 0.064f)
        val glassMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.86f, 0.96f, 1.0f, 0.34f))
            setMetallic(0.05f)
            setRoughness(0.06f)
        }
        root.addChild(ModelEntity(glassMesh, glassMat))

        val sandMesh = buildSharedBoxMesh("l1_hg_sand", 0.040f, 0.052f, 0.040f)
        val sandMat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.98f, 0.85f, 0.48f, 1f))
            setMetallic(0.15f)
            setRoughness(0.55f)
        }
        val sandEnt = ModelEntity(sandMesh, sandMat).apply {
            components.set(TransformComponent(Vector3(0f, -0.025f, 0f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f)))
        }
        root.addChild(sandEnt)
        return root
    }

    private fun buildCartridgeMesh(name: String): MeshResource {
        val res = MeshResource.createBox(Vector3(0.118f, 0.145f, 0.022f), 0.004f)
        managedMeshes.add(res)
        return res
    }

    private fun buildSharedBoxMesh(name: String, w: Float, h: Float, d: Float): MeshResource {
        val res = MeshResource.createBox(Vector3(w, h, d), 0f)
        managedMeshes.add(res)
        return res
    }

    private fun createPbrBoxEntity(
        name: String,
        w: Float,
        h: Float,
        d: Float,
        colorHex: Long,
        metallic: Float,
        roughness: Float,
    ): Entity {
        val mesh = buildSharedBoxMesh(name, w, h, d)
        val mat = PhysicallyBasedMaterial.create().apply {
            setBaseColor(hexToColor4(colorHex))
            setMetallic(metallic)
            setRoughness(roughness)
        }
        return ModelEntity(mesh, mat)
    }

    private fun createPlaqueTexture(label: String, accentHex: Long): TextureResource {
        val bmp = Bitmap.createBitmap(256, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF1E293B.toInt())
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = (0xFF000000L or (accentHex and 0xFFFFFFL)).toInt()
        }
        c.drawRect(0f, 0f, 256f, 12f, barPaint)
        c.drawRect(0f, 84f, 256f, 96f, barPaint)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF8FAFC.toInt()
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val shortLabel = label.substringBefore(" ")
        c.drawText(shortLabel, 128f, 58f, textPaint)
        return TextureResource.create(bmp)
    }

    private fun createGameCoverTexture(
        title: String,
        platformTag: String,
        year: Int,
        accentHex: Long,
        isBox: Boolean,
    ): TextureResource {
        val w = 128
        val h = 160
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val baseColor = (0xFF000000L or (accentHex and 0xFFFFFFL)).toInt()
        c.drawColor(0xFF0F172A.toInt())

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor }
        c.drawRect(0f, 0f, w.toFloat(), 30f, headerPaint)
        c.drawRect(0f, h - 18f, w.toFloat(), h.toFloat(), headerPaint)

        // Geometric retro emblem stripe
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = baseColor
            alpha = 185
        }
        c.drawRoundRect(RectF(12f, 40f, w - 12f, 102f), 10f, 10f, artPaint)

        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            alpha = 210
        }
        c.drawRect(18f, 64f, w - 18f, 70f, stripePaint)
        c.drawRect(18f, 76f, w - 36f, 80f, stripePaint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText(if (isBox) "$platformTag BOX" else "$platformTag CART", 10f, 20f, badgePaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF8FAFC.toInt()
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
        }
        val cleanTitle = title.take(15)
        c.drawText(cleanTitle, 10f, 124f, titlePaint)

        val yearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCBD5E1.toInt()
            textSize = 11f
        }
        c.drawText("$year · SPACE 1UP", 10f, 139f, yearPaint)

        return TextureResource.create(bmp)
    }

    fun bodiesForLayer(layer: LabLayer): List<ZeroGBody> = when (layer) {
        LabLayer.L1_CONSOLES -> l1Bodies
        LabLayer.L2_PROPS -> l2Bodies
        LabLayer.L3_CARTS -> l3Bodies
    }

    fun findBodyByEntity(entity: Entity?): ZeroGBody? {
        var cur = entity
        var guard = 0
        while (cur != null && guard < 6) {
            entityToBody[cur]?.let { return it }
            cur = cur.getParent()
            guard++
        }
        return null
    }

    fun setStressCartCount(count: Int, activeLayer: LabLayer) {
        val clamped = count.coerceIn(1, MAX_L3_POOL)
        l3Bodies.forEachIndexed { idx, body ->
            val enabled = idx < clamped
            body.activeInPool = enabled
            body.applyVisible(enabled && activeLayer == LabLayer.L3_CARTS)
        }
    }

    fun activeLod0Count(layer: LabLayer, stressCount: Int): Int = when (layer) {
        LabLayer.L1_CONSOLES -> l1Bodies.size
        LabLayer.L2_PROPS -> l2Bodies.size
        LabLayer.L3_CARTS -> stressCount.coerceIn(1, l3Bodies.size)
    }

    fun setActiveLayerImmediate(layer: LabLayer, stressCount: Int) {
        activeLayerSnapshot = layer
        zonePanOffset = Vector3(0f, 0f, 0f)
        currentZoneLabel = "展区 A-C"

        l1Bodies.forEach { it.applyVisible(layer == LabLayer.L1_CONSOLES) }
        l2Bodies.forEach { it.applyVisible(layer == LabLayer.L2_PROPS) }
        setStressCartCount(stressCount, layer)
        bodiesForLayer(layer).forEach {
            if (it.activeInPool) {
                it.currentScale = it.baseScale
                it.syncTransform(zonePanOffset, eyeOffset, 1f, simTimeSec)
            }
        }
        releaseActiveGrab()
    }

    fun resetCurrentLayerPositions(layer: LabLayer) {
        zonePanOffset = Vector3(0f, 0f, 0f)
        currentZoneLabel = "展区 A-C"
        bodiesForLayer(layer).forEachIndexed { idx, body ->
            body.resetToHome((idx * 17f) % 360f)
            body.syncTransform(zonePanOffset, eyeOffset, 1f, simTimeSec)
        }
        lastGestureHint = "已重置 ${layer.titleZh} 空间分布"
    }

    /**
     * Imparts a playful zero-G push impulse across floating bodies to verify drift & soft collisions.
     */
    fun triggerDemoImpulse(layer: LabLayer) {
        val bodies = bodiesForLayer(layer)
        bodies.forEachIndexed { i, b ->
            if (!b.activeInPool) return@forEachIndexed
            val angle = i * 1.17f
            val pushSpeed = if (layer == LabLayer.L3_CARTS) 0.42f else 0.24f
            b.velX += cos(angle) * pushSpeed
            b.velY += sin(angle * 1.3f) * (pushSpeed * 0.45f)
            b.velZ += sin(angle) * pushSpeed * 0.55f
            b.angVelX += cos(angle) * 1.6f
            b.angVelY += sin(angle) * 2.1f
            b.angVelZ += cos(angle * 0.7f) * 1.2f
        }
        lastGestureHint = "已施加无重力轻推扰动 · 观察柔和弹性碰撞与阻尼漂移"
    }

    fun releaseActiveGrab() {
        grabbedBody?.let { b ->
            b.isGrabbed = false
            b.velX = grabReleaseVel.x.coerceIn(-1.8f, 1.8f)
            b.velY = grabReleaseVel.y.coerceIn(-1.8f, 1.8f)
            b.velZ = grabReleaseVel.z.coerceIn(-1.8f, 1.8f)
        }
        grabbedBody = null
        grabHandSide = 0
        lastGrabPinchPos = null
        lastGrabPinchRot = null
        twoHandStartDist = 0f
        twoHandStartMid = null
        twoHandStartDir = null
        activeScaleReadout = ""
    }

    /**
     * Handles pointer / controller / system SpatialTransformGesture fallback so controllers AND hands both work.
     */
    fun applyExternalTransformGesture(
        targetEntity: Entity?,
        dragMeters: Vector3,
        scaleFactor: Float,
        rotAxisX: Float,
        rotAxisY: Float,
        rotAxisZ: Float,
        rotDegree: Float,
        currentLayer: LabLayer,
        onDiveForward: (ZeroGBody) -> Unit,
        onReturnReverse: () -> Unit,
    ) {
        val body = findBodyByEntity(targetEntity)
        if (body != null && body.layer == currentLayer) {
            body.isGrabbed = true
            body.posX += dragMeters.x
            body.posY += dragMeters.y
            body.posZ += dragMeters.z
            body.velX = dragMeters.x * 18f
            body.velY = dragMeters.y * 18f
            body.velZ = dragMeters.z * 18f

            if (abs(rotDegree) > 0.01f) {
                val dq = QuatMath.fromAxisAngle(
                    rotAxisX,
                    rotAxisY,
                    rotAxisZ,
                    Math.toRadians(rotDegree.toDouble()).toFloat(),
                )
                body.rot = QuatMath.normalize(QuatMath.mul(dq, body.rot))
            }

            if (scaleFactor > 0.01f && abs(scaleFactor - 1f) > 0.002f) {
                body.currentScale = (body.currentScale * scaleFactor).coerceIn(
                    body.baseScale * 0.45f,
                    body.baseScale * 2.8f,
                )
                val ratio = body.currentScale / body.baseScale
                activeScaleReadout = "${body.label} · 缩放 ${"%.2f".format(ratio)}x"
                if (ratio >= DIVE_SCALE_THRESHOLD && body.diveAction != ExhibitDiveAction.INSPECT_ONLY) {
                    body.isGrabbed = false
                    activeScaleReadout = "穿入阈值达成 (${"%.2f".format(ratio)}x) · 启动超空间穿梭"
                    onDiveForward(body)
                }
            }
            lastGestureHint = "正在把玩：${body.label}"
        } else {
            // Empty-space transform gesture: pan room OR inward pinch to return!
            if (scaleFactor in 0.1f..0.72f && currentLayer != LabLayer.L1_CONSOLES) {
                lastGestureHint = "空白处双手收拢 · 逆向光粒穿梭返回上一层"
                onReturnReverse()
            } else {
                zonePanOffset = Vector3(
                    (zonePanOffset.x + dragMeters.x * 1.4f).coerceIn(-4.5f, 4.5f),
                    (zonePanOffset.y + dragMeters.y * 0.6f).coerceIn(-0.8f, 0.8f),
                    (zonePanOffset.z + dragMeters.z * 1.4f).coerceIn(-4.5f, 4.5f),
                )
                updateZoneLabel()
            }
        }
    }

    /**
     * Main 90Hz physics, hand-tracking push/grab/scale, soft sphere collisions, and warp transition envelope.
     */
    fun stepFrame(
        dtRaw: Float,
        currentLayer: LabLayer,
        stressCartCount: Int,
        handData: HandTrackingData?,
        isWarping: Boolean,
        warpDirection: WarpDirection,
        warpProgress: Float,
        warpingFocusBodyId: String?,
        onDiveForward: (ZeroGBody) -> Unit,
        onReturnReverse: () -> Unit,
    ) {
        val tStartNs = System.nanoTime()
        val dt = dtRaw.coerceIn(0.002f, 0.04f)
        simTimeSec += dt

        val bodies = bodiesForLayer(currentLayer)
        val activeCount = if (currentLayer == LabLayer.L3_CARTS) {
            stressCartCount.coerceIn(1, bodies.size)
        } else {
            bodies.size
        }

        // 1. Hand Tracking Bare-Hand Push + Pinch Grab/360° Rotate + Two-Hand Scale + Air-Roam
        if (!isWarping && handData != null) {
            processHandTracking(
                dt = dt,
                handData = handData,
                bodies = bodies,
                activeCount = activeCount,
                currentLayer = currentLayer,
                onDiveForward = onDiveForward,
                onReturnReverse = onReturnReverse,
            )
        }

        // 2. Zero-G Velocity Integration + Gentle Space Damping + Soft Living Room Boundary Tether
        val linDamp = (1f - 1.35f * dt).coerceIn(0.85f, 0.998f)
        val angDamp = (1f - 1.10f * dt).coerceIn(0.88f, 0.998f)
        for (i in 0 until activeCount) {
            val b = bodies[i]
            if (!b.activeInPool) continue
            if (!b.isGrabbed) {
                b.posX += b.velX * dt
                b.posY += b.velY * dt
                b.posZ += b.velZ * dt
                b.velX *= linDamp
                b.velY *= linDamp
                b.velZ *= linDamp

                // Soft elastic leash if pushed too far (> 1.45m from home) so objects stay reachable in living room
                val dxHome = b.homePos.x - b.posX
                val dyHome = b.homePos.y - b.posY
                val dzHome = b.homePos.z - b.posZ
                val distSqHome = dxHome * dxHome + dyHome * dyHome + dzHome * dzHome
                if (distSqHome > 1.45f * 1.45f) {
                    val pull = 0.75f * dt
                    b.velX += dxHome * pull
                    b.velY += dyHome * pull
                    b.velZ += dzHome * pull
                }
                // Keep comfortably above floor (0.35m) and below ceiling (2.45m)
                if (b.posY < 0.35f) {
                    b.posY = 0.35f
                    if (b.velY < 0f) b.velY = -b.velY * 0.45f
                } else if (b.posY > 2.45f) {
                    b.posY = 2.45f
                    if (b.velY > 0f) b.velY = -b.velY * 0.45f
                }

                // Integrate spin + gentle return toward serene ambient spin
                b.rot = QuatMath.integrateAngularVelocity(b.rot, b.angVelX, b.angVelY, b.angVelZ, dt)
                b.angVelX *= angDamp
                b.angVelY = b.ambientSpinY + (b.angVelY - b.ambientSpinY) * angDamp
                b.angVelZ *= angDamp
            }
        }

        // 3. Soft Zero-G Sphere-Sphere Collisions (O(N^2), <0.03ms for N=64)
        if (!isWarping) {
            for (i in 0 until activeCount) {
                val a = bodies[i]
                if (!a.activeInPool) continue
                for (j in i + 1 until activeCount) {
                    val b = bodies[j]
                    if (!b.activeInPool) continue
                    val dx = b.posX - a.posX
                    val dy = b.posY - a.posY
                    val dz = b.posZ - a.posZ
                    val minDist = (a.collisionRadius + b.collisionRadius) * 0.92f
                    val distSq = dx * dx + dy * dy + dz * dz
                    if (distSq < minDist * minDist && distSq > 1e-6f) {
                        val dist = sqrt(distSq)
                        val nx = dx / dist
                        val ny = dy / dist
                        val nz = dz / dist
                        val overlap = (minDist - dist) * 0.5f

                        // Soft positional separation
                        if (!a.isGrabbed) {
                            a.posX -= nx * overlap
                            a.posY -= ny * overlap
                            a.posZ -= nz * overlap
                        }
                        if (!b.isGrabbed) {
                            b.posX += nx * overlap
                            b.posY += ny * overlap
                            b.posZ += nz * overlap
                        }

                        // Soft elastic velocity exchange along contact normal
                        val rvx = b.velX - a.velX
                        val rvy = b.velY - a.velY
                        val rvz = b.velZ - a.velZ
                        val velAlongNormal = rvx * nx + rvy * ny + rvz * nz
                        if (velAlongNormal < 0f) {
                            val restitution = 0.68f
                            val impulse = -(1f + restitution) * velAlongNormal * 0.5f
                            if (!a.isGrabbed) {
                                a.velX -= nx * impulse
                                a.velY -= ny * impulse
                                a.velZ -= nz * impulse
                                a.angVelX += nz * impulse * 3.0f
                                a.angVelZ -= nx * impulse * 3.0f
                            }
                            if (!b.isGrabbed) {
                                b.velX += nx * impulse
                                b.velY += ny * impulse
                                b.velZ += nz * impulse
                                b.angVelX -= nz * impulse * 3.0f
                                b.angVelZ += nx * impulse * 3.0f
                            }
                        }
                    }
                }
            }
        }

        // 4. Sync ECS Transforms + Smooth Warp Transition Envelope (Scale zoom-out/hide & zoom-in emerge)
        for (i in 0 until activeCount) {
            val b = bodies[i]
            if (!b.activeInPool) continue
            var warpScaleMul = 1f
            var visible = true

            if (isWarping) {
                if (warpProgress < 0.611f) {
                    // Outgoing phase (0.0s .. 1.1s): target scales rapidly outward/inward then hides cleanly
                    val outT = (warpProgress / 0.34f).coerceIn(0f, 1f)
                    val isFocus = b.id == warpingFocusBodyId
                    if (warpDirection == WarpDirection.FORWARD) {
                        warpScaleMul = if (isFocus) 1f + outT * outT * 2.4f else 1f + outT * 0.45f
                    } else {
                        warpScaleMul = (1f - outT * 0.85f).coerceAtLeast(0.05f)
                    }
                    visible = outT < 0.92f
                } else {
                    // Incoming phase (1.1s .. 1.8s): next layer emerges gracefully via easeOutCubic scale
                    val inT = ((warpProgress - 0.611f) / 0.28f).coerceIn(0f, 1f)
                    val easeOut = 1f - (1f - inT) * (1f - inT) * (1f - inT)
                    warpScaleMul = if (warpDirection == WarpDirection.FORWARD) {
                        0.03f + 0.97f * easeOut
                    } else {
                        1.75f - 0.75f * easeOut
                    }
                    visible = true
                }
            }

            b.applyVisible(visible)
            if (visible) {
                b.syncTransform(zonePanOffset, eyeOffset, warpScaleMul, simTimeSec)
            }
        }

        lastPhysicsCpuMs = (System.nanoTime() - tStartNs) / 1_000_000f
    }

    private fun processHandTracking(
        dt: Float,
        handData: HandTrackingData,
        bodies: List<ZeroGBody>,
        activeCount: Int,
        currentLayer: LabLayer,
        onDiveForward: (ZeroGBody) -> Unit,
        onReturnReverse: () -> Unit,
    ) {
        val leftPalm = runCatching { handData.left?.joint(HandJoint.Index.PALM)?.position }.getOrNull()
        val rightPalm = runCatching { handData.right?.joint(HandJoint.Index.PALM)?.position }.getOrNull()
        val leftIndex = runCatching { handData.left?.joint(HandJoint.Index.INDEX_TIP)?.position }.getOrNull()
        val rightIndex = runCatching { handData.right?.joint(HandJoint.Index.INDEX_TIP)?.position }.getOrNull()

        val lPinch = handData.leftPinch
        val rPinch = handData.rightPinch
        val wasLeftPinch = leftPinching
        val wasRightPinch = rightPinching
        leftPinching = if (lPinch != null && lPinch.isReady) {
            if (wasLeftPinch) lPinch.pinchValue > PINCH_RELEASE_THRESHOLD else lPinch.pinchValue > PINCH_ENGAGE_THRESHOLD
        } else false
        rightPinching = if (rPinch != null && rPinch.isReady) {
            if (wasRightPinch) rPinch.pinchValue > PINCH_RELEASE_THRESHOLD else rPinch.pinchValue > PINCH_ENGAGE_THRESHOLD
        } else false

        // A. Direct Bare-Hand Push (when hand is open / not pinching)
        if (!leftPinching) {
            applyHandPush(leftPalm, prevLeftPalm, dt, bodies, activeCount, 0.075f)
            applyHandPush(leftIndex, prevLeftIndex, dt, bodies, activeCount, 0.045f)
        }
        if (!rightPinching) {
            applyHandPush(rightPalm, prevRightPalm, dt, bodies, activeCount, 0.075f)
            applyHandPush(rightIndex, prevRightIndex, dt, bodies, activeCount, 0.045f)
        }

        prevLeftPalm = leftPalm
        prevRightPalm = rightPalm
        prevLeftIndex = leftIndex
        prevRightIndex = rightIndex

        val lPos = lPinch?.pinchPose?.position
        val rPos = rPinch?.pinchPose?.position
        val lRot = lPinch?.pinchPose?.rotation
        val rRot = rPinch?.pinchPose?.rotation

        // B. Two-Hand Interactions (Object Scale/Rotate OR Empty-Air Inward Return!)
        if (leftPinching && rightPinching && lPos != null && rPos != null) {
            val dx = rPos.x - lPos.x
            val dy = rPos.y - lPos.y
            val dz = rPos.z - lPos.z
            val handDist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.03f)
            val mid = Vector3((lPos.x + rPos.x) * 0.5f, (lPos.y + rPos.y) * 0.5f, (lPos.z + rPos.z) * 0.5f)
            val dir = Vector3(dx / handDist, dy / handDist, dz / handDist)

            // If we weren't grabbing yet, check if either hand is near/aiming at a body
            if (grabbedBody == null && !twoHandAirReturnArmed) {
                val candidate = findNearestBody(mid, bodies, activeCount, maxDist = 0.52f)
                    ?: findNearestBody(lPos, bodies, activeCount, maxDist = 0.36f)
                    ?: findNearestBody(rPos, bodies, activeCount, maxDist = 0.36f)
                if (candidate != null) {
                    grabbedBody = candidate
                    candidate.isGrabbed = true
                    grabHandSide = 3
                    twoHandStartDist = handDist
                    twoHandStartScale = candidate.currentScale
                    twoHandStartMid = mid
                    twoHandStartDir = dir
                } else {
                    // Empty space two-hand inward pinch detector (Return to Previous Layer)
                    twoHandAirStartDist = handDist
                    twoHandAirReturnArmed = true
                    airGrabActive = false
                }
            }

            val body = grabbedBody
            if (body != null) {
                if (grabHandSide != 3 || twoHandStartDist <= 0.01f) {
                    grabHandSide = 3
                    twoHandStartDist = handDist
                    twoHandStartScale = body.currentScale
                    twoHandStartMid = mid
                    twoHandStartDir = dir
                } else {
                    val scaleRatio = (handDist / twoHandStartDist).coerceIn(0.35f, 3.2f)
                    body.currentScale = (twoHandStartScale * scaleRatio).coerceIn(
                        body.baseScale * 0.45f,
                        body.baseScale * 2.85f,
                    )
                    // Translate smoothly with hand midpoint
                    twoHandStartMid?.let { prevMid ->
                        body.posX += (mid.x - prevMid.x)
                        body.posY += (mid.y - prevMid.y)
                        body.posZ += (mid.z - prevMid.z)
                    }
                    twoHandStartMid = mid

                    // Rotate smoothly around axis perpendicular to hand-vector swing
                    twoHandStartDir?.let { prevDir ->
                        val cx = prevDir.y * dir.z - prevDir.z * dir.y
                        val cy = prevDir.z * dir.x - prevDir.x * dir.z
                        val cz = prevDir.x * dir.y - prevDir.y * dir.x
                        val dot = (prevDir.x * dir.x + prevDir.y * dir.y + prevDir.z * dir.z).coerceIn(-1f, 1f)
                        val angle = acos(dot)
                        if (angle > 0.002f) {
                            val dq = QuatMath.fromAxisAngle(cx, cy, cz, angle)
                            body.rot = QuatMath.normalize(QuatMath.mul(dq, body.rot))
                        }
                    }
                    twoHandStartDir = dir

                    val ratioToBase = body.currentScale / body.baseScale
                    activeScaleReadout = "${body.label} · 双手缩放 ${"%.2f".format(ratioToBase)}x"
                    lastGestureHint = if (body.diveAction != ExhibitDiveAction.INSPECT_ONLY) {
                        "继续双手拉大超过 2.20x 即可光粒穿梭穿入下一层 (${"%.2f".format(ratioToBase)}x)"
                    } else {
                        "双手自由缩放旋转欣赏细节 (${"%.2f".format(ratioToBase)}x)"
                    }

                    if (ratioToBase >= DIVE_SCALE_THRESHOLD && body.diveAction != ExhibitDiveAction.INSPECT_ONLY) {
                        releaseActiveGrab()
                        onDiveForward(body)
                    }
                }
            } else if (twoHandAirReturnArmed && currentLayer != LabLayer.L1_CONSOLES) {
                val shrinkMeters = twoHandAirStartDist - handDist
                if (shrinkMeters >= 0.16f || handDist / twoHandAirStartDist <= 0.62f) {
                    twoHandAirReturnArmed = false
                    lastGestureHint = "检测到空白处双手向内收拢 · 逆向光粒穿梭返回上一层"
                    onReturnReverse()
                }
            }
            return
        }

        // Reset two-hand air state if not both pinching
        twoHandAirReturnArmed = false

        // C. Single-Hand Pinch: Grab + 360° Free Rotate OR Air-Grab Room Panning
        val activePinchPos: Vector3?
        val activePinchRot: Quat?
        val activeSide: Int
        if (rightPinching && rPos != null) {
            activePinchPos = rPos
            activePinchRot = rRot
            activeSide = 2
        } else if (leftPinching && lPos != null) {
            activePinchPos = lPos
            activePinchRot = lRot
            activeSide = 1
        } else {
            // Neither hand pinching -> release grab or air-pan
            if (grabbedBody != null) releaseActiveGrab()
            airGrabActive = false
            airGrabLastPos = null
            return
        }

        if (grabbedBody == null && !airGrabActive) {
            // Attempt near-field grab first, then aim-ray grab
            val aim = if (activeSide == 2) handData.rightAim else handData.leftAim
            val hit = findNearestBody(activePinchPos, bodies, activeCount, maxDist = 0.28f)
                ?: aim?.takeIf { it.isReady }?.let {
                    findBodyAlongRay(it.aimPose.position, it.aimPose.rotation, bodies, activeCount)
                }

            if (hit != null) {
                grabbedBody = hit
                hit.isGrabbed = true
                grabHandSide = activeSide
                lastGrabPinchPos = activePinchPos
                lastGrabPinchRot = activePinchRot
                grabReleaseVel = Vector3(0f, 0f, 0f)
                lastGestureHint = "单手抓取：${hit.label}（可 360° 自由翻看与轻抛）"
            } else {
                // Empty space single-hand pinch -> air-grab panning across A-Z exhibition zones
                airGrabActive = true
                airGrabLastPos = activePinchPos
                lastGestureHint = "抓握空气平移漫游中（近景 <3.5m 真 3D / 远景星点）"
            }
        }

        val held = grabbedBody
        if (held != null) {
            if (grabHandSide != activeSide) {
                grabHandSide = activeSide
                lastGrabPinchPos = activePinchPos
                lastGrabPinchRot = activePinchRot
            } else {
                lastGrabPinchPos?.let { prev ->
                    val dx = activePinchPos.x - prev.x
                    val dy = activePinchPos.y - prev.y
                    val dz = activePinchPos.z - prev.z
                    held.posX += dx
                    held.posY += dy
                    held.posZ += dz
                    val vx = dx / dt
                    val vy = dy / dt
                    val vz = dz / dt
                    grabReleaseVel = Vector3(
                        grabReleaseVel.x * 0.65f + vx * 0.35f,
                        grabReleaseVel.y * 0.65f + vy * 0.35f,
                        grabReleaseVel.z * 0.65f + vz * 0.35f,
                    )
                }
                if (lastGrabPinchRot != null && activePinchRot != null) {
                    val deltaRot = QuatMath.mul(activePinchRot, QuatMath.conjugate(lastGrabPinchRot!!))
                    held.rot = QuatMath.normalize(QuatMath.mul(deltaRot, held.rot))
                }
                lastGrabPinchPos = activePinchPos
                lastGrabPinchRot = activePinchRot
            }
        } else if (airGrabActive) {
            airGrabLastPos?.let { prev ->
                val dx = (activePinchPos.x - prev.x) * 1.55f
                val dy = (activePinchPos.y - prev.y) * 0.65f
                val dz = (activePinchPos.z - prev.z) * 1.55f
                zonePanOffset = Vector3(
                    (zonePanOffset.x + dx).coerceIn(-4.5f, 4.5f),
                    (zonePanOffset.y + dy).coerceIn(-0.8f, 0.8f),
                    (zonePanOffset.z + dz).coerceIn(-4.5f, 4.5f),
                )
                updateZoneLabel()
            }
            airGrabLastPos = activePinchPos
        }
    }

    private fun applyHandPush(
        curPos: Vector3?,
        prevPos: Vector3?,
        dt: Float,
        bodies: List<ZeroGBody>,
        activeCount: Int,
        handRadius: Float,
    ) {
        if (curPos == null || prevPos == null) return
        val vx = (curPos.x - prevPos.x) / dt
        val vy = (curPos.y - prevPos.y) / dt
        val vz = (curPos.z - prevPos.z) / dt
        val speedSq = vx * vx + vy * vy + vz * vz
        if (speedSq < 0.04f * 0.04f) return

        for (i in 0 until activeCount) {
            val b = bodies[i]
            if (!b.activeInPool || b.isGrabbed) continue
            val wx = b.posX + zonePanOffset.x
            val wy = b.posY + zonePanOffset.y
            val wz = b.posZ + zonePanOffset.z
            val dx = wx - curPos.x
            val dy = wy - curPos.y
            val dz = wz - curPos.z
            val hitR = b.collisionRadius + handRadius
            val distSq = dx * dx + dy * dy + dz * dz
            if (distSq < hitR * hitR && (simTimeSec - b.lastPushTimeSec) > 0.06f) {
                b.lastPushTimeSec = simTimeSec
                val scalePush = 0.68f
                b.velX = (b.velX + vx * scalePush).coerceIn(-2.2f, 2.2f)
                b.velY = (b.velY + vy * scalePush).coerceIn(-1.8f, 1.8f)
                b.velZ = (b.velZ + vz * scalePush).coerceIn(-2.2f, 2.2f)
                // Spin torque proportional to cross(hitOffset, handVelocity)
                val tx = dy * vz - dz * vy
                val ty = dz * vx - dx * vz
                val tz = dx * vy - dy * vx
                b.angVelX = (b.angVelX + tx * 8.5f).coerceIn(-6f, 6f)
                b.angVelY = (b.angVelY + ty * 8.5f).coerceIn(-6f, 6f)
                b.angVelZ = (b.angVelZ + tz * 8.5f).coerceIn(-6f, 6f)
                lastGestureHint = "无重力轻推：${b.label}（速度 ${"%.2f".format(sqrt(speedSq))} m/s）"
            }
        }
    }

    private fun findNearestBody(
        worldPos: Vector3,
        bodies: List<ZeroGBody>,
        activeCount: Int,
        maxDist: Float,
    ): ZeroGBody? {
        var best: ZeroGBody? = null
        var bestDistSq = maxDist * maxDist
        for (i in 0 until activeCount) {
            val b = bodies[i]
            if (!b.activeInPool) continue
            val dx = (b.posX + zonePanOffset.x) - worldPos.x
            val dy = (b.posY + zonePanOffset.y) - worldPos.y
            val dz = (b.posZ + zonePanOffset.z) - worldPos.z
            val dSq = dx * dx + dy * dy + dz * dz
            val reach = max(maxDist, b.collisionRadius + 0.10f)
            if (dSq < bestDistSq && dSq < reach * reach) {
                bestDistSq = dSq
                best = b
            }
        }
        return best
    }

    private fun findBodyAlongRay(
        origin: Vector3,
        rot: Quat,
        bodies: List<ZeroGBody>,
        activeCount: Int,
    ): ZeroGBody? {
        val dir = QuatMath.rotateVector(rot, Vector3(0f, 0f, -1f))
        var best: ZeroGBody? = null
        var bestT = 4.2f
        for (i in 0 until activeCount) {
            val b = bodies[i]
            if (!b.activeInPool) continue
            val ox = (b.posX + zonePanOffset.x) - origin.x
            val oy = (b.posY + zonePanOffset.y) - origin.y
            val oz = (b.posZ + zonePanOffset.z) - origin.z
            val t = ox * dir.x + oy * dir.y + oz * dir.z
            if (t < 0.15f || t > bestT) continue
            val px = ox - dir.x * t
            val py = oy - dir.y * t
            val pz = oz - dir.z * t
            val perpSq = px * px + py * py + pz * pz
            val hitR = b.collisionRadius * 1.35f + 0.05f
            if (perpSq <= hitR * hitR) {
                bestT = t
                best = b
            }
        }
        return best
    }

    private fun updateZoneLabel() {
        val x = zonePanOffset.x
        currentZoneLabel = when {
            x < -2.4f -> "展区 S-Z"
            x < -0.8f -> "展区 M-R"
            x < 0.8f -> "展区 A-C"
            x < 2.4f -> "展区 D-G"
            else -> "展区 H-L"
        }
    }

    private fun hexToColor4(argb: Long): Color4 {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return Color4(r, g, b, 1f)
    }

    private fun defaultRetroPalette(idx: Int): Long {
        val colors = longArrayOf(
            0xFFDC2626, 0xFF2563EB, 0xFF16A34A, 0xFFD97706,
            0xFF7C3AED, 0xFF0891B2, 0xFFE11D48, 0xFF475569,
        )
        return colors[idx % colors.size]
    }

    fun release() {
        releaseActiveGrab()
        entityToBody.clear()
        l1Bodies.forEach { runCatching { it.entity.destroy(true) } }
        l2Bodies.forEach { runCatching { it.entity.destroy(true) } }
        l3Bodies.forEach { runCatching { it.entity.destroy(true) } }
        l1Bodies.clear()
        l2Bodies.clear()
        l3Bodies.clear()
        managedMeshes.forEach { runCatching { it.close() } }
        managedMeshes.clear()
        managedTextures.forEach { runCatching { it.close() } }
        managedTextures.clear()
        managedShapes.forEach { runCatching { it.close() } }
        managedShapes.clear()
        runCatching { sharedPhysicsMat?.close() }
        sharedPhysicsMat = null
    }
}
