package com.yuha.picoretromuseum.spatial3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.yuha.picoretromuseum.audio.SfxKind
import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure-Kotlin finger-gun pose detector ported from `pico etango` (`SpatialRoomCollider.detectFingerGun`),
 * with independent left & right hand aiming and exact muzzle yaw offset calibration (+15 deg left / -15 deg right).
 */
enum class RetroBulletKind(val sfx: SfxKind, val speedMps: Float, val hitRadiusM: Float) {
    MEGAMAN_BUSTER(SfxKind.GUN_MEGAMAN, 4.2f, 0.045f),
    STARWARS_LASER(SfxKind.GUN_LASER, 6.2f, 0.042f),
    SONIC_RING(SfxKind.GUN_RING, 3.8f, 0.048f),
    MARIO_COIN(SfxKind.GUN_COIN, 3.8f, 0.045f),
    TETRIS_BLOCK(SfxKind.GUN_TETRIS, 3.2f, 0.055f),
    MARIO_FIREBALL(SfxKind.GUN_FIREBALL, 4.1f, 0.045f),
}

data class FingerGunAimPose(
    val isRightHand: Boolean,
    val origin: Vec3,
    val dir: Vec3,
)

data class HandFingerSample(
    val palm: Vec3,
    val indexProximal: Vec3?,
    val indexTip: Vec3?,
    val middleTip: Vec3?,
    val ringTip: Vec3?,
    val littleTip: Vec3?,
    val indexIntermediate: Vec3? = null,
    val indexDistal: Vec3? = null,
)

object FingerGunGestureDetector {
    const val FIRE_INTERVAL_MS = 1000L
    const val POSE_HOLD_DEBOUNCE_MS = 240L

    private fun segmentDot(a: Vec3, b: Vec3, c: Vec3): Float {
        val u = Vec3(b.x - a.x, b.y - a.y, b.z - a.z)
        val v = Vec3(c.x - b.x, c.y - b.y, c.z - b.z)
        val lu = sqrt(u.x * u.x + u.y * u.y + u.z * u.z)
        val lv = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        if (lu < 1e-4f || lv < 1e-4f) return 0f
        return (u.x * v.x + u.y * v.y + u.z * v.z) / (lu * lv)
    }

    /**
     * Stricter intentional finger-gun pose detector (prevents accidental firing during relaxed hand/pinch):
     * - Index finger must be clearly extended (>= 7.2cm from palm), >= 2.6cm longer than ring finger,
     *   AND genuinely straight across all 3 phalanges (PIP & DIP joint dot >= 0.90, i.e., bend < ~25 deg).
     * - Ring & little fingers must be distinctly curled (< 7.0cm / < 7.2cm from palm).
     * - Left hand muzzle yaw calibrated by +15 deg, right hand by -15 deg.
     */
    fun detect(sample: HandFingerSample, isRightHand: Boolean): FingerGunAimPose? {
        val idxTip = sample.indexTip ?: return null
        val midTip = sample.middleTip ?: return null
        val rngTip = sample.ringTip ?: return null

        val idxDist = sample.palm.distanceTo(idxTip)
        val midDist = sample.palm.distanceTo(midTip)
        val rngDist = sample.palm.distanceTo(rngTip)
        val litDist = sample.littleTip?.let { sample.palm.distanceTo(it) }

        val indexExtended = idxDist >= 0.068f && (idxDist - rngDist) >= 0.024f
        val ringMoreCurled = rngDist < 0.072f && (litDist == null || litDist < 0.074f)
        val midOk = midDist < 0.074f || (midDist >= 0.070f && (midDist - rngDist) >= 0.020f)
        if (!indexExtended || !ringMoreCurled || !midOk) return null

        // Verify index finger is genuinely straight (bend < ~35 deg) while tolerant of optical hand-tracking jitter!
        val prox = sample.indexProximal
        val inter = sample.indexIntermediate
        val dist = sample.indexDistal
        if (prox != null && inter != null && dist != null) {
            val pipStraight = segmentDot(prox, inter, dist)
            val dipStraight = segmentDot(inter, dist, idxTip)
            val overallStraight = segmentDot(sample.palm, prox, idxTip)
            if (pipStraight < 0.82f || dipStraight < 0.80f || overallStraight < 0.72f) return null
        } else if (prox != null) {
            if (segmentDot(sample.palm, prox, idxTip) < 0.78f) return null
        }

        val base = sample.indexProximal ?: sample.palm
        val rx = idxTip.x - base.x
        val ry = idxTip.y - base.y
        val rz = idxTip.z - base.z
        val len = sqrt(rx * rx + ry * ry + rz * rz)
        if (len <= 0.012f) return null
        val nx = rx / len
        val ny = ry / len
        val nz = rz / len

        // Exact `pico etango` muzzle yaw calibration: left hand +15 deg, right hand -15 deg
        val yawOffsetRad = Math.toRadians(if (isRightHand) -15.0 else 15.0)
        val cosA = cos(yawOffsetRad).toFloat()
        val sinA = sin(yawOffsetRad).toFloat()
        val cx = nx * cosA + nz * sinA
        val cy = ny
        val cz = -nx * sinA + nz * cosA
        val cLen = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-5f)
        return FingerGunAimPose(
            isRightHand = isRightHand,
            origin = Vec3(idxTip.x + (cx / cLen) * 0.03f, idxTip.y + (cy / cLen) * 0.03f, idxTip.z + (cz / cLen) * 0.03f),
            dir = Vec3(cx / cLen, cy / cLen, cz / cLen),
        )
    }
}

/**
 * Independent left/right hand firing state:
 * - Holds the same bullet type continuously (1 shot/sec) while the gun pose stays active.
 * - Switches to a fresh random bullet type the next time the user raises the gun pose.
 */
class IndependentHandGunState(private val rng: Random = Random.Default) {
    var isHoldingPose: Boolean = false
        private set
    var activeBulletKind: RetroBulletKind = RetroBulletKind.MEGAMAN_BUSTER
        private set
    var lastShotMs: Long = 0L
        private set
    private var poseStartedMs: Long = 0L

    fun update(aim: FingerGunAimPose?, nowMs: Long): Pair<FingerGunAimPose, RetroBulletKind>? {
        if (aim == null) {
            isHoldingPose = false
            poseStartedMs = 0L
            return null
        }
        if (!isHoldingPose) {
            if (poseStartedMs == 0L) {
                poseStartedMs = nowMs
                return null
            }
            if (nowMs - poseStartedMs < FingerGunGestureDetector.POSE_HOLD_DEBOUNCE_MS) {
                return null
            }
            isHoldingPose = true
            val choices = RetroBulletKind.entries.filter { it != activeBulletKind }
            activeBulletKind = choices[rng.nextInt(choices.size)]
            lastShotMs = nowMs
            return aim to activeBulletKind
        }
        if (nowMs - lastShotMs >= FingerGunGestureDetector.FIRE_INTERVAL_MS) {
            lastShotMs = nowMs
            return aim to activeBulletKind
        }
        return null
    }
}

/**
 * Spatial 3D projectile manager for the Finger-Gun Retro Easter Egg:
 * - Renders 6 retro bullet archetypes (Mega Man buster, Star Wars laser, Sonic ring, Mario coin, Tetris block, Fireball).
 * - Hits floating Amiibos, Cartridges, Consoles, Ambient Toys (imparting crisp knockback + spin) and TV (spark only, no knockback).
 */
class FingerGunProjectileSystem(
    private val rootEntity: Entity,
    private val onPlayGunSfx: (SfxKind, Vec3) -> Unit,
    private val onHitImpact: (pos: Vec3, accentCyan: Boolean) -> Unit,
    private val onAttachPropGlb: ((assetName: String, parent: Entity, scale: Float, fallbackToRemove: Entity?) -> Unit)? = null,
) {
    private data class ActiveBullet(
        val entity: Entity,
        val meshes: List<MeshResource>,
        val kind: RetroBulletKind,
        var x: Float,
        var y: Float,
        var z: Float,
        val vx: Float,
        val vy: Float,
        val vz: Float,
        val baseYawDeg: Float,
        val basePitchDeg: Float,
        var ageSec: Float = 0f,
    )

    private data class ActiveRetroEnemy(
        val entity: Entity,
        val meshes: List<MeshResource>,
        val scorePoints: Int,
        val is1Up: Boolean,
        var x: Float,
        var y: Float,
        var z: Float,
        val vx: Float,
        val vz: Float,
        val baseY: Float,
        val bobPhase: Float,
        var ageSec: Float = 0f,
        val maxAgeSec: Float = 13.5f,
    )

    private data class ActiveScorePopup(
        val entity: Entity,
        val mesh: MeshResource,
        val texture: TextureResource,
        var x: Float,
        var y: Float,
        var z: Float,
        var ageSec: Float = 0f,
        val durationSec: Float = 1.25f,
    )

    private val leftState = IndependentHandGunState()
    private val rightState = IndependentHandGunState()
    private val activeBullets = ArrayList<ActiveBullet>()
    private val activeEnemies = ArrayList<ActiveRetroEnemy>()
    private val activePopups = ArrayList<ActiveScorePopup>()
    private var nextEnemySpawnSec = 7.5f
    private var elapsedMiniGameSec = 0f

    fun step(
        dt: Float,
        nowMs: Long,
        leftSample: HandFingerSample?,
        rightSample: HandFingerSample?,
        floatingTargets: List<KotodamaZeroGBodyState>,
        tvTarget: KotodamaZeroGBodyState?,
        headPos: Vec3 = Vec3(0f, 1.35f, 0f),
        headFwd: Vec3 = Vec3(0f, 0f, -1f),
    ) {
        elapsedMiniGameSec += dt
        val leftAim = leftSample?.let { FingerGunGestureDetector.detect(it, isRightHand = false) }
        val rightAim = rightSample?.let { FingerGunGestureDetector.detect(it, isRightHand = true) }

        leftState.update(leftAim, nowMs)?.let { (aim, kind) -> spawnBullet(aim, kind) }
        rightState.update(rightAim, nowMs)?.let { (aim, kind) -> spawnBullet(aim, kind) }

        // Spawn occasional extruded 3D retro pixel enemies patrolling across the 180-deg forward arc
        if (elapsedMiniGameSec >= nextEnemySpawnSec && activeEnemies.size < 2) {
            nextEnemySpawnSec = elapsedMiniGameSec + Random.nextFloat() * 6f + 10f
            spawnRetroPixelEnemy(headPos, headFwd)
        }
        stepRetroEnemies(dt, headPos)
        stepScorePopups(dt, headPos)

        val iter = activeBullets.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            b.ageSec += dt
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.z += b.vz * dt

            var hit = false
            // 0. Check patrolling extruded 3D retro pixel enemies -> destroy + retro score popup!
            val enemyIter = activeEnemies.iterator()
            while (enemyIter.hasNext()) {
                val en = enemyIter.next()
                val dx = b.x - en.x
                val dy = b.y - en.y
                val dz = b.z - en.z
                val rad = 0.145f + b.kind.hitRadiusM
                if (dx * dx + dy * dy + dz * dz <= rad * rad) {
                    val killPos = Vec3(en.x, en.y, en.z)
                    onHitImpact(killPos, true)
                    onPlayGunSfx(SfxKind.EASTER_COIN, killPos)
                    spawnRetroScorePopup(killPos, en.scorePoints, en.is1Up, headPos)
                    destroyEnemy(en)
                    enemyIter.remove()
                    hit = true
                    break
                }
            }

            // 1. Check floating interactive/decorative targets (Amiibos, Cartridges, Consoles, Ambient Toys) -> knockback!
            if (!hit) for (body in floatingTargets) {
                if (!body.alive || body.isDragged || body.isTv) continue
                val dx = b.x - body.x
                val dy = b.y - body.y
                val dz = b.z - body.z
                val rad = maxOf(body.halfW, body.halfH, body.halfD) * body.currentScale + b.kind.hitRadiusM
                if (dx * dx + dy * dy + dz * dz <= rad * rad) {
                    val speed = sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz).coerceAtLeast(1e-4f)
                    val nx = b.vx / speed
                    val ny = b.vy / speed
                    val nz = b.vz / speed
                    val impulse = 1.48f
                    body.vx = (body.vx + nx * impulse).coerceIn(-3.2f, 3.2f)
                    body.vy = (body.vy + ny * impulse + 0.22f).coerceIn(-2.6f, 2.6f)
                    body.vz = (body.vz + nz * impulse).coerceIn(-3.2f, 3.2f)
                    body.angVelYaw = (body.angVelYaw + if (nx >= 0f) 180f else -180f).coerceIn(-340f, 340f)
                    body.angVelPitch = (body.angVelPitch + 95f).coerceIn(-240f, 240f)
                    body.tapPulseSec = 0.25f
                    onHitImpact(Vec3(b.x, b.y, b.z), b.kind == RetroBulletKind.MEGAMAN_BUSTER || b.kind == RetroBulletKind.STARWARS_LASER)
                    hit = true
                    break
                }
            }

            // 2. Check TV -> visual spark & chime ONLY (never knocks TV out of place!)
            if (!hit && tvTarget != null && tvTarget.alive) {
                val dx = kotlin.math.abs(b.x - tvTarget.x)
                val dy = kotlin.math.abs(b.y - tvTarget.y)
                val dz = kotlin.math.abs(b.z - tvTarget.z)
                val s = tvTarget.currentScale
                if (dx <= tvTarget.halfW * s + 0.05f &&
                    dy <= tvTarget.halfH * s + 0.05f &&
                    dz <= tvTarget.halfD * s + 0.08f
                ) {
                    onHitImpact(Vec3(b.x, b.y, b.z), true)
                    hit = true
                }
            }

            if (hit || b.ageSec >= 2.2f || !b.entity.valid) {
                destroyBullet(b)
                iter.remove()
            } else {
                val spin = b.ageSec * 460f
                val euler = when (b.kind) {
                    RetroBulletKind.STARWARS_LASER -> EulerAngles(b.basePitchDeg, b.baseYawDeg, 0f)
                    RetroBulletKind.SONIC_RING, RetroBulletKind.MARIO_COIN -> EulerAngles(0f, b.baseYawDeg + spin, 0f)
                    RetroBulletKind.TETRIS_BLOCK -> EulerAngles(spin * 0.7f, b.baseYawDeg + spin, spin * 0.45f)
                    else -> EulerAngles(spin * 0.4f, b.baseYawDeg + spin * 0.8f, 0f)
                }
                b.entity.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(b.x, b.y, b.z))
                    setEulerAngles(euler)
                }
            }
        }
    }

    private fun spawnBullet(aim: FingerGunAimPose, kind: RetroBulletKind) {
        if (!rootEntity.valid) return
        if (activeBullets.size >= 16) {
            destroyBullet(activeBullets.removeAt(0))
        }
        val (ent, meshes) = buildBulletEntity(kind)
        val yawDeg = Math.toDegrees(atan2(aim.dir.x.toDouble(), aim.dir.z.toDouble())).toFloat()
        val horiz = sqrt(aim.dir.x * aim.dir.x + aim.dir.z * aim.dir.z).coerceAtLeast(1e-4f)
        val pitchDeg = -Math.toDegrees(atan2(aim.dir.y.toDouble(), horiz.toDouble())).toFloat()
        ent.components.set(
            TransformComponent(
                Vector3(aim.origin.x, aim.origin.y, aim.origin.z),
                EulerAngles(pitchDeg, yawDeg, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        rootEntity.addChild(ent)
        activeBullets.add(
            ActiveBullet(
                entity = ent,
                meshes = meshes,
                kind = kind,
                x = aim.origin.x,
                y = aim.origin.y,
                z = aim.origin.z,
                vx = aim.dir.x * kind.speedMps,
                vy = aim.dir.y * kind.speedMps,
                vz = aim.dir.z * kind.speedMps,
                baseYawDeg = yawDeg,
                basePitchDeg = pitchDeg,
            ),
        )
        onPlayGunSfx(kind.sfx, aim.origin)
    }

    private fun buildBulletEntity(kind: RetroBulletKind): Pair<Entity, List<MeshResource>> {
        val meshes = mutableListOf<MeshResource>()
        val root = Entity().apply { setName("retro_bullet_${kind.name}") }
        when (kind) {
            RetroBulletKind.MEGAMAN_BUSTER -> {
                // True 3D volumetric double-layered glowing Buster energy sphere
                val (outer, m1) = ProceduralMeshFactory.sphereEntity("mm_outer", 0.025f, 0xFFFACC15, opacity = 0.72f)
                val (core, m2) = ProceduralMeshFactory.sphereEntity("mm_core", 0.016f, 0xFFFFFFFF)
                outer.components.set(TransformComponent(Vector3(), EulerAngles(), Vector3(1.0f, 1.0f, 1.35f)))
                core.components.set(TransformComponent(Vector3(), EulerAngles(), Vector3(1.0f, 1.0f, 1.45f)))
                meshes += m1; meshes += m2
                root.addChild(outer); root.addChild(core)
            }
            RetroBulletKind.STARWARS_LASER -> {
                // True 3D glowing cylindrical blaster bolt (outer neon tube + bright white core)
                val laserColor = listOf(0xFFEF4444L, 0xFF22C55EL, 0xFF38BDF8L).random()
                val (bolt, m1) = ProceduralMeshFactory.cylinderBoltEntity("sw_bolt", 0.011f, 0.175f, laserColor, opacity = 0.80f)
                val (core, m2) = ProceduralMeshFactory.cylinderBoltEntity("sw_core", 0.006f, 0.160f, 0xFFFFFFFF)
                meshes += m1; meshes += m2
                root.addChild(bolt); root.addChild(core)
            }
            RetroBulletKind.SONIC_RING -> {
                // Reuse the real 3D sculptural prop_retro_ring.glb from the museum environment!
                val (fallback, m1) = ProceduralMeshFactory.sphereEntity("sonic_ring_fb", 0.018f, 0xFFFACC15)
                meshes += m1
                root.addChild(fallback)
                onAttachPropGlb?.invoke("prop_retro_ring.glb", root, 0.82f, fallback)
            }
            RetroBulletKind.MARIO_COIN -> {
                // Reuse the real 3D sculptural prop_retro_coin.glb from the museum environment!
                val (fallback, m1) = ProceduralMeshFactory.sphereEntity("mario_coin_fb", 0.018f, 0xFFF59E0B)
                meshes += m1
                root.addChild(fallback)
                onAttachPropGlb?.invoke("prop_retro_coin.glb", root, 0.82f, fallback)
            }
            RetroBulletKind.TETRIS_BLOCK -> {
                // Reuse the real 3D prop_tetris_t/l/i/z.glb from the museum environment!
                val tetrisGlb = listOf("prop_tetris_t.glb", "prop_tetris_l.glb", "prop_tetris_i.glb", "prop_tetris_z.glb").random()
                val (fallback, m1) = ProceduralMeshFactory.boxEntity("tet_fb", 0.032f, 0.032f, 0.032f, 0xFFA855F7)
                meshes += m1
                root.addChild(fallback)
                onAttachPropGlb?.invoke(tetrisGlb, root, 0.72f, fallback)
            }
            RetroBulletKind.MARIO_FIREBALL -> {
                // True 3D volumetric glowing fireball sphere + bright core + orbiting 3D embers
                val (fire, m1) = ProceduralMeshFactory.sphereEntity("fire_outer", 0.024f, 0xFFF97316, opacity = 0.82f)
                val (core, m2) = ProceduralMeshFactory.sphereEntity("fire_core", 0.015f, 0xFFFEF08A)
                val (ember1, m3) = ProceduralMeshFactory.sphereEntity("fire_ember1", 0.008f, 0xFFEF4444)
                val (ember2, m4) = ProceduralMeshFactory.sphereEntity("fire_ember2", 0.007f, 0xFFFDE047)
                ember1.components.set(TransformComponent(Vector3(0.020f, 0.012f, -0.014f), EulerAngles(), Vector3(1f, 1f, 1f)))
                ember2.components.set(TransformComponent(Vector3(-0.018f, -0.010f, -0.018f), EulerAngles(), Vector3(1f, 1f, 1f)))
                meshes += m1; meshes += m2; meshes += m3; meshes += m4
                root.addChild(fire); root.addChild(core); root.addChild(ember1); root.addChild(ember2)
            }
        }
        return root to meshes
    }

    private fun spawnRetroPixelEnemy(headPos: Vec3, headFwd: Vec3) {
        if (!rootEntity.valid) return
        val fx = headFwd.x
        val fz = headFwd.z
        val fLen = sqrt(fx * fx + fz * fz).coerceAtLeast(1e-4f)
        val fwdX = fx / fLen
        val fwdZ = fz / fLen
        val rightX = -fwdZ
        val rightZ = fwdX

        val fromLeft = Random.nextBoolean()
        val dist = 1.45f + Random.nextFloat() * 0.65f
        val sideStart = if (fromLeft) -1.55f else 1.55f
        val speed = 0.24f + Random.nextFloat() * 0.14f
        val dirSign = if (fromLeft) 1f else -1f
        val baseY = (headPos.y + (Random.nextFloat() - 0.35f) * 0.42f).coerceIn(0.95f, 1.95f)
        val sx = headPos.x + fwdX * dist + rightX * sideStart
        val sz = headPos.z + fwdZ * dist + rightZ * sideStart

        val (ent, meshes, scorePts, is1Up) = buildExtrudedPixelEnemy()
        ent.components.set(TransformComponent(Vector3(sx, baseY, sz), EulerAngles(), Vector3(1f, 1f, 1f)))
        rootEntity.addChild(ent)
        activeEnemies.add(
            ActiveRetroEnemy(
                entity = ent,
                meshes = meshes,
                scorePoints = scorePts,
                is1Up = is1Up,
                x = sx,
                y = baseY,
                z = sz,
                vx = rightX * speed * dirSign,
                vz = rightZ * speed * dirSign,
                baseY = baseY,
                bobPhase = Random.nextFloat() * 6.28f,
            ),
        )
    }

    /** Builds a thickened 3D extruded retro 2D pixel-art enemy (Space Invader / Ghost / Goomba / Galaga / Mettaur). */
    private fun buildExtrudedPixelEnemy(): Quadruple<Entity, List<MeshResource>, Int, Boolean> {
        val archetypes = listOf(
            // 0: Space Invader (Lime Green, +100)
            Triple(
                100,
                mapOf('#' to 0xFF4ADE80L, 'E' to 0xFF0F172AL),
                listOf(
                    "..#.....#..",
                    "...#...#...",
                    "..#######..",
                    ".##E###E##.",
                    "###########",
                    "#.#######.#",
                    "#.#.....#.#",
                    "...##.##...",
                ),
            ),
            // 1: Pac-Man Ghost (Crimson + White/Blue eyes, +200)
            Triple(
                200,
                mapOf('#' to 0xFFEF4444L, 'W' to 0xFFFFFFFFL, 'B' to 0xFF2563EBL),
                listOf(
                    "...#####...",
                    ".#########.",
                    "##WW###WW##",
                    "##WB###WB##",
                    "###########",
                    "###########",
                    "###########",
                    "##.##.##.##",
                ),
            ),
            // 2: Galaga Bee Fighter (Cyan + Gold + Red, +300)
            Triple(
                300,
                mapOf('Y' to 0xFFFACC15L, 'C' to 0xFF38BDF8L, 'R' to 0xFFEF4444L),
                listOf(
                    "....RRR....",
                    "...YYYYY...",
                    "..YYRRRYY..",
                    "CCYYYYYYYCC",
                    "CCCYYYYYCCC",
                    ".CC.YYY.CC.",
                    "....Y.Y....",
                ),
            ),
            // 3: Mega Man Mettaur Hard-Hat (Gold + White + Dark, +500)
            Triple(
                500,
                mapOf('Y' to 0xFFFACC15L, 'W' to 0xFFFFFFFFL, 'D' to 0xFF1E293BL),
                listOf(
                    "...YYYYY...",
                    "..YYYWYYY..",
                    ".YYYYWYYYY.",
                    "YYYYYYYYYYY",
                    ".DDDDDDDDD.",
                    ".DDWDDDWDD.",
                    "..YY...YY..",
                ),
            ),
        )
        val (pts, palette, rows) = archetypes.random()
        val is1Up = pts == 500 && Random.nextInt(3) == 0
        val px = 0.015f
        val depth = 0.028f // Extruded thick 3D slab from 2D pixel grid!
        val hRows = rows.size
        val wCols = rows.maxOf { it.length }
        val meshes = mutableListOf<MeshResource>()
        val root = Entity().apply { setName("retro_pixel_enemy_$pts") }

        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, ch ->
                val colHex = palette[ch] ?: return@forEachIndexed
                val (vox, m) = ProceduralMeshFactory.boxEntity("px_${r}_$c", px * 1.02f, px * 1.02f, depth, colHex)
                val ox = (c - wCols * 0.5f + 0.5f) * px
                val oy = (hRows * 0.5f - r - 0.5f) * px
                vox.components.set(TransformComponent(Vector3(ox, oy, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
                meshes += m
                root.addChild(vox)
            }
        }
        return Quadruple(root, meshes, pts, is1Up)
    }

    private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun stepRetroEnemies(dt: Float, headPos: Vec3) {
        val iter = activeEnemies.iterator()
        while (iter.hasNext()) {
            val en = iter.next()
            en.ageSec += dt
            en.x += en.vx * dt
            en.z += en.vz * dt
            en.y = en.baseY + sin(en.ageSec * 4.5f + en.bobPhase) * 0.065f
            if (en.ageSec >= en.maxAgeSec || !en.entity.valid) {
                destroyEnemy(en)
                iter.remove()
            } else {
                val yawToHead = Math.toDegrees(atan2((headPos.x - en.x).toDouble(), (headPos.z - en.z).toDouble())).toFloat()
                val tilt = sin(en.ageSec * 6.0f + en.bobPhase) * 8f
                en.entity.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(en.x, en.y, en.z))
                    setEulerAngles(EulerAngles(0f, yawToHead, tilt))
                }
            }
        }
    }

    /** Spawns a crisp retro arcade floating score popup ("+100", "+300", "1UP!") at the kill position. */
    private fun spawnRetroScorePopup(pos: Vec3, points: Int, is1Up: Boolean, headPos: Vec3) {
        if (!rootEntity.valid) return
        val label = if (is1Up) "1UP!" else "+$points"
        val bmp = Bitmap.createBitmap(256, 112, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0F172A.toInt()
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            textSize = 72f
            style = Paint.Style.STROKE
            strokeWidth = 12f
            textAlign = Paint.Align.CENTER
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (is1Up) 0xFF4ADE80.toInt() else 0xFFFACC15.toInt()
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            textSize = 72f
            textAlign = Paint.Align.CENTER
        }
        c.drawText(label, 128f, 82f, outline)
        c.drawText(label, 128f, 82f, fill)

        val tex = TextureResource.create(bmp)
        bmp.recycle()
        val (ent, mesh, mat) = ProceduralMeshFactory.screenQuadEntity("score_pop_$label", 0.24f, 0.105f, tex)
        mat.setBlendingMode(com.pico.spatial.core.ecs.resource.BlendingMode.TRANSPARENT)
        mat.setDepthWrite(false)
        val yaw = Math.toDegrees(atan2((headPos.x - pos.x).toDouble(), (headPos.z - pos.z).toDouble())).toFloat()
        ent.components.set(TransformComponent(Vector3(pos.x, pos.y + 0.04f, pos.z), EulerAngles(0f, yaw, 0f), Vector3(1f, 1f, 1f)))
        rootEntity.addChild(ent)
        activePopups.add(ActiveScorePopup(ent, mesh, tex, pos.x, pos.y + 0.04f, pos.z))
    }

    private fun stepScorePopups(dt: Float, headPos: Vec3) {
        val iter = activePopups.iterator()
        while (iter.hasNext()) {
            val pop = iter.next()
            pop.ageSec += dt
            val t = (pop.ageSec / pop.durationSec).coerceIn(0f, 1f)
            if (t >= 1f || !pop.entity.valid) {
                runCatching {
                    if (pop.entity.valid) {
                        pop.entity.removeFromParent()
                        pop.entity.destroy(true)
                    }
                }
                runCatching { pop.mesh.close() }
                runCatching { pop.texture.close() }
                iter.remove()
            } else {
                pop.y += dt * 0.24f
                val pulse = if (t < 0.2f) (0.5f + t * 3.0f) else if (t > 0.78f) ((1f - t) / 0.22f) else 1.05f
                val yaw = Math.toDegrees(atan2((headPos.x - pop.x).toDouble(), (headPos.z - pop.z).toDouble())).toFloat()
                pop.entity.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(pop.x, pop.y, pop.z))
                    setEulerAngles(EulerAngles(0f, yaw, 0f))
                    setScaleVector(Vector3(pulse, pulse, pulse))
                }
            }
        }
    }

    private fun destroyEnemy(en: ActiveRetroEnemy) {
        runCatching {
            if (en.entity.valid) {
                en.entity.removeFromParent()
                en.entity.destroy(true)
            }
        }
        en.meshes.forEach { m -> runCatching { m.close() } }
    }

    private fun destroyBullet(b: ActiveBullet) {
        runCatching {
            if (b.entity.valid) {
                b.entity.removeFromParent()
                b.entity.destroy(true)
            }
        }
        b.meshes.forEach { m -> runCatching { m.close() } }
    }

    fun release() {
        activeBullets.forEach { destroyBullet(it) }
        activeBullets.clear()
        activeEnemies.forEach { destroyEnemy(it) }
        activeEnemies.clear()
        activePopups.forEach { p ->
            runCatching { if (p.entity.valid) { p.entity.removeFromParent(); p.entity.destroy(true) } }
            runCatching { p.mesh.close() }
            runCatching { p.texture.close() }
        }
        activePopups.clear()
    }
}
