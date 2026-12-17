package com.yuha.picoretromuseum.spatial3d

import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Room-space bounds for Kotodama-style zero-G floating physics.
 */
data class KotodamaRoomBounds(
    val minY: Float = 0.50f,
    val maxY: Float = 3.80f,
    val halfSpanXZ: Float = 6.0f,
)

/**
 * 6-DOF weightless zero-G rigid state ported from pico etango's Kotodama (Voice Cannon) controller.
 * Shared uniformly across floating consoles, cartridges/discs, diorama models, and the 3D TV.
 */
class KotodamaZeroGBodyState(
    val id: String,
    val isTv: Boolean = false,
    val mass: Float = if (isTv) 4.5f else 1.0f,
    var halfW: Float,
    var halfH: Float,
    var halfD: Float,
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var pitchDeg: Float = 0f,
    var yawDeg: Float = 0f,
    var rollDeg: Float = 0f,
    var angVelPitch: Float = 0f,
    var angVelYaw: Float = 0f,
    var angVelRoll: Float = 0f,
    val baseScale: Float = 1f,
    var userScale: Float = 1f,
    var currentScale: Float = baseScale,
    var bobPhase: Float = 0f,
    var tapPulseSec: Float = 0f,
    var gazeScaleFactor: Float = 1f,
    var lastBounceMs: Long = 0L,
    var lastSwatMs: Long = 0L,
    var swatterIgnoreUntilMs: Long = 0L,
    var isDragged: Boolean = false,
    var alive: Boolean = true,
) {
    val pos: Vec3
        get() = Vec3(x, y, z)
}

/**
 * Hand joint or controller endpoint tracked in root-local coordinates for direct zero-G swatting/pushing.
 */
data class KotodamaSwatterState(
    val id: String,
    val radiusM: Float,
    var lastPos: Vec3? = null,
    var smoothVel: Vec3 = Vec3(),
    var validFrames: Int = 0,
) {
    companion object {
        fun createDefaultSwatters(): List<KotodamaSwatterState> = listOf(
            KotodamaSwatterState("left_palm", 0.095f),
            KotodamaSwatterState("left_thumb", 0.055f),
            KotodamaSwatterState("left_index", 0.055f),
            KotodamaSwatterState("left_middle", 0.055f),
            KotodamaSwatterState("left_ring", 0.055f),
            KotodamaSwatterState("right_palm", 0.095f),
            KotodamaSwatterState("right_thumb", 0.055f),
            KotodamaSwatterState("right_index", 0.055f),
            KotodamaSwatterState("right_middle", 0.055f),
            KotodamaSwatterState("right_ring", 0.055f),
            KotodamaSwatterState("left_ctrl", 0.085f),
            KotodamaSwatterState("right_ctrl", 0.085f),
        )
    }
}

/**
 * EMA flick velocity estimator used during spatial drag gestures.
 */
data class KotodamaDragTracker(
    var emaVx: Float = 0f,
    var emaVy: Float = 0f,
    var emaVz: Float = 0f,
    var lastDragEventMs: Long = 0L,
)

/**
 * Visual shockwave ring + spatial bounce chime trigger returned from physics steps.
 */
data class KotodamaImpactEvent(
    val position: Vec3,
    val normal: Vec3,
    val intensity: Float,
    val accentCyan: Boolean,
)

/**
 * Pure-Kotlin 6-DOF zero-G physics and gesture solver ported directly from
 * `pico etango`'s `VoiceCannonController`, extended cleanly with mass-weighted TV collision
 * and optional torso protection.
 */
object KotodamaZeroGSolver {
    const val ZERO_G_CRUISE_SPEED_MPS = 0.22f
    const val MAX_SWAT_SPEED_MPS = 4.0f
    const val TV_MAX_SPEED_MPS = 2.2f
    const val SWATTER_COOLDOWN_MS = 135L
    const val RELEASE_SWATTER_GRACE_MS = 400L
    const val FLICK_SPEED_THRESHOLD_MPS = 0.38f
    const val BODY_BOUNCE_COOLDOWN_MS = 260L
    const val HEAD_SAFE_RADIUS_M = 0.46f

    private const val PLANE_RESTITUTION = 0.74f

    fun updateSwatterPose(
        swatter: KotodamaSwatterState,
        newPos: Vec3?,
        dt: Float,
    ) {
        if (newPos == null || !newPos.x.isFinite() || !newPos.y.isFinite() || !newPos.z.isFinite()) {
            swatter.lastPos = null
            swatter.smoothVel = Vec3()
            swatter.validFrames = 0
            return
        }
        val prev = swatter.lastPos
        if (prev == null) {
            swatter.lastPos = newPos
            swatter.smoothVel = Vec3()
            swatter.validFrames = 1
            return
        }
        val dx = newPos.x - prev.x
        val dy = newPos.y - prev.y
        val dz = newPos.z - prev.z
        val stepDistSq = dx * dx + dy * dy + dz * dz
        if (stepDistSq > 0.35f * 0.35f) {
            swatter.lastPos = newPos
            swatter.smoothVel = Vec3()
            swatter.validFrames = 1
            return
        }
        val safeDt = dt.coerceIn(0.002f, 0.08f)
        // Guard against duplicate 90Hz sensor frames returning the exact same tracking sample
        if (stepDistSq < 1e-8f) {
            val decay = exp(-12f * safeDt)
            swatter.smoothVel = Vec3(
                swatter.smoothVel.x * decay,
                swatter.smoothVel.y * decay,
                swatter.smoothVel.z * decay,
            )
            return
        }
        val instVx = dx / safeDt
        val instVy = dy / safeDt
        val instVz = dz / safeDt
        swatter.smoothVel = Vec3(
            x = swatter.smoothVel.x * 0.50f + instVx * 0.50f,
            y = swatter.smoothVel.y * 0.50f + instVy * 0.50f,
            z = swatter.smoothVel.z * 0.50f + instVz * 0.50f,
        )
        swatter.lastPos = newPos
        swatter.validFrames = (swatter.validFrames + 1).coerceAtMost(100)
    }

    fun applyTap(body: KotodamaZeroGBodyState) {
        body.tapPulseSec = 0.28f
        body.angVelYaw += if (body.isTv) 12f else 26f
    }

    fun beginDrag(
        body: KotodamaZeroGBodyState,
        tracker: KotodamaDragTracker,
        nowMs: Long,
    ) {
        body.isDragged = true
        tracker.emaVx = 0f
        tracker.emaVy = 0f
        tracker.emaVz = 0f
        tracker.lastDragEventMs = nowMs
        if (!body.isTv) {
            body.tapPulseSec = 0.22f
        }
    }

    fun applyDrag(
        body: KotodamaZeroGBodyState,
        tracker: KotodamaDragTracker,
        dx: Float,
        dy: Float,
        dz: Float,
        headPos: Vec3,
        nowMs: Long,
        floorY: Float = 0f,
    ) {
        val dtSec = ((nowMs - tracker.lastDragEventMs).coerceIn(8L, 80L)) / 1000f
        tracker.lastDragEventMs = nowMs

        val instVx = (dx / dtSec).coerceIn(-4.2f, 4.2f)
        val instVy = (dy / dtSec).coerceIn(-4.2f, 4.2f)
        val instVz = (dz / dtSec).coerceIn(-4.2f, 4.2f)
        tracker.emaVx = tracker.emaVx * 0.55f + instVx * 0.45f
        tracker.emaVy = tracker.emaVy * 0.55f + instVy * 0.45f
        tracker.emaVz = tracker.emaVz * 0.55f + instVz * 0.45f

        body.x += dx
        body.y += dy
        body.z += dz
        body.vx = tracker.emaVx * 0.4f
        body.vy = tracker.emaVy * 0.4f
        body.vz = tracker.emaVz * 0.4f

        // Smooth 1:1 follow without wild spinning or head-safe-zone fighting while pinched
        body.angVelPitch = 0f
        body.angVelYaw = 0f
        body.angVelRoll = 0f
        val viewerYaw = (atan2((headPos.x - body.x).toDouble(), (headPos.z - body.z).toDouble()) * 180.0 / PI).toFloat()
        body.pitchDeg = normalizeDegrees(body.pitchDeg + normalizeDegrees(0f - body.pitchDeg) * 0.28f)
        body.rollDeg = normalizeDegrees(body.rollDeg + normalizeDegrees(0f - body.rollDeg) * 0.28f)
        body.yawDeg = normalizeDegrees(body.yawDeg + normalizeDegrees(viewerYaw - body.yawDeg) * 0.22f)
        // Strict floor protection: no dragged object can ever go underground
        val minCenterY = floorY + body.halfH * body.currentScale + 0.02f
        if (body.y < minCenterY) {
            body.y = minCenterY
            if (body.vy < 0f) body.vy = 0f
        }
    }

    fun endDrag(
        body: KotodamaZeroGBodyState,
        tracker: KotodamaDragTracker,
        canceled: Boolean,
        nowMs: Long = 0L,
    ): KotodamaImpactEvent? {
        body.isDragged = false
        if (nowMs > 0L) {
            body.swatterIgnoreUntilMs = nowMs + RELEASE_SWATTER_GRACE_MS
        }
        if (canceled || !body.alive || body.isTv) {
            body.vx = 0f
            body.vy = 0f
            body.vz = 0f
            if (body.isTv) {
                body.angVelPitch = 0f
                body.angVelYaw = 0f
                body.angVelRoll = 0f
            }
            tracker.emaVx = 0f
            tracker.emaVy = 0f
            tracker.emaVz = 0f
            return null
        }

        val flickSpeed = sqrt(
            tracker.emaVx * tracker.emaVx +
                tracker.emaVy * tracker.emaVy +
                tracker.emaVz * tracker.emaVz,
        )
        var event: KotodamaImpactEvent? = null
        if (flickSpeed > FLICK_SPEED_THRESHOLD_MPS) {
            val maxV = if (body.isTv) TV_MAX_SPEED_MPS else 3.2f
            val velScale = if (body.isTv) 0.85f else 1.0f
            val spinScale = if (body.isTv) 0.40f else 0.85f

            body.vx = (tracker.emaVx * velScale).coerceIn(-maxV, maxV)
            body.vy = (tracker.emaVy * velScale).coerceIn(-maxV, maxV)
            body.vz = (tracker.emaVz * velScale).coerceIn(-maxV, maxV)
            body.angVelPitch += (-tracker.emaVy * 32f * spinScale).coerceIn(-90f, 90f)
            body.angVelYaw += (tracker.emaVx * 48f * spinScale).coerceIn(-140f, 140f)
            body.angVelRoll += (-tracker.emaVx * 34f * spinScale).coerceIn(-100f, 100f)
            body.tapPulseSec = 0.28f

            event = KotodamaImpactEvent(
                position = body.pos,
                normal = Vec3(0f, 0f, 1f),
                intensity = (flickSpeed / 2.2f).coerceIn(0.35f, 0.95f),
                accentCyan = !body.isTv,
            )
        } else {
            // Gentle release: stop residual drag drift so the object hovers calmly right where released
            body.vx = 0f
            body.vy = 0f
            body.vz = 0f
            body.angVelYaw *= 0.15f
            body.angVelPitch *= 0.15f
            body.angVelRoll *= 0.15f
        }
        tracker.emaVx = 0f
        tracker.emaVy = 0f
        tracker.emaVz = 0f
        return event
    }

    fun applySwatterCollisions(
        body: KotodamaZeroGBodyState,
        swatters: List<KotodamaSwatterState>,
        nowMs: Long,
    ): KotodamaImpactEvent? {
        if (!body.alive || body.isDragged || nowMs < body.swatterIgnoreUntilMs) return null
        val radYaw = body.yawDeg * (PI / 180.0).toFloat()
        val cY = cos(radYaw)
        val sY = sin(radYaw)
        val scaledHalfW = body.halfW * body.currentScale
        val scaledHalfH = body.halfH * body.currentScale
        val scaledHalfD = body.halfD * body.currentScale

        val linScale = if (body.isTv) 0.55f else 1.0f
        val rotScale = if (body.isTv) 0.40f else 1.0f
        val maxSpeed = if (body.isTv) TV_MAX_SPEED_MPS else MAX_SWAT_SPEED_MPS

        for (swatter in swatters) {
            val pos = swatter.lastPos ?: continue
            if (swatter.validFrames < 1) continue

            val extW = scaledHalfW + swatter.radiusM
            val extH = scaledHalfH + swatter.radiusM
            val extD = max(scaledHalfD + swatter.radiusM, 0.065f)

            val relX = pos.x - body.x
            val relY = pos.y - body.y
            val relZ = pos.z - body.z
            val localX = relX * cY - relZ * sY
            val localZ = relX * sY + relZ * cY

            val penX = extW - abs(localX)
            val penY = extH - abs(relY)
            val penZ = extD - abs(localZ)
            if (penX <= 0f || penY <= 0f || penZ <= 0f) continue

            val dx = body.x - pos.x
            val dy = body.y - pos.y
            val dz = body.z - pos.z
            val distSq = dx * dx + dy * dy + dz * dz
            val awayDir = if (distSq > 1e-6f) {
                normalizeVector(Vec3(dx, dy, dz))
            } else {
                Vec3(0f, 0f, -1f)
            }

            val sep = minOf(penX, penY, penZ).coerceIn(0.012f, 0.085f)
            body.x += awayDir.x * sep
            body.y += awayDir.y * sep
            body.z += awayDir.z * sep

            val sv = swatter.smoothVel
            val swatterSpeed = sqrt(sv.x * sv.x + sv.y * sv.y + sv.z * sv.z)

            if (swatterSpeed >= 0.18f && nowMs - body.lastSwatMs >= SWATTER_COOLDOWN_MS) {
                body.lastSwatMs = nowMs
                body.tapPulseSec = 0.24f

                val boost = (0.30f + swatterSpeed * 0.35f).coerceAtMost(1.1f)
                body.vx = ((sv.x * 1.40f + awayDir.x * boost) * linScale).coerceIn(-maxSpeed, maxSpeed)
                body.vy = ((sv.y * 1.40f + awayDir.y * boost) * linScale).coerceIn(-maxSpeed, maxSpeed)
                body.vz = ((sv.z * 1.40f + awayDir.z * boost) * linScale).coerceIn(-maxSpeed, maxSpeed)

                body.angVelYaw = (body.angVelYaw + (localX * sv.z - localZ * sv.x) * 420f * rotScale).coerceIn(-220f, 220f)
                body.angVelPitch = (body.angVelPitch + (relY * sv.z - localZ * sv.y) * 320f * rotScale).coerceIn(-180f, 180f)
                body.angVelRoll = (body.angVelRoll + (localX * sv.y - relY * sv.x) * 340f * rotScale).coerceIn(-180f, 180f)

                return KotodamaImpactEvent(
                    position = pos,
                    normal = awayDir,
                    intensity = (0.35f + swatterSpeed * 0.35f).coerceIn(0.35f, 1.0f),
                    accentCyan = !body.isTv,
                )
            } else {
                val pushVx = (sv.x * 1.15f + awayDir.x * 0.18f) * linScale
                val pushVy = (sv.y * 1.15f + awayDir.y * 0.18f) * linScale
                val pushVz = (sv.z * 1.15f + awayDir.z * 0.18f) * linScale
                body.vx = (body.vx * 0.45f + pushVx * 0.55f).coerceIn(-maxSpeed, maxSpeed)
                body.vy = (body.vy * 0.45f + pushVy * 0.55f).coerceIn(-maxSpeed, maxSpeed)
                body.vz = (body.vz * 0.45f + pushVz * 0.55f).coerceIn(-maxSpeed, maxSpeed)

                body.angVelYaw = (body.angVelYaw + (localX * sv.z - localZ * sv.x) * 90f * rotScale).coerceIn(-120f, 120f)
                body.angVelPitch = (body.angVelPitch + (relY * sv.z - localZ * sv.y) * 90f * rotScale).coerceIn(-120f, 120f)
                body.angVelRoll = (body.angVelRoll + (localX * sv.y - relY * sv.x) * 90f * rotScale).coerceIn(-120f, 120f)
                return null
            }
        }
        return null
    }

    fun enforceHeadAndTorsoSafeZone(
        body: KotodamaZeroGBodyState,
        headPos: Vec3,
    ) {
        // 1. Head sphere protection (Kotodama 0.46m safe bubble, expanded slightly for TV depth)
        val headSafeRadius = HEAD_SAFE_RADIUS_M + if (body.isTv) body.halfD * body.currentScale * 0.7f else 0f
        val dx = body.x - headPos.x
        val dy = body.y - headPos.y
        val dz = body.z - headPos.z
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq < headSafeRadius * headSafeRadius && distSq > 1e-6f) {
            val dist = sqrt(distSq)
            val nx = dx / dist
            val ny = dy / dist
            val nz = dz / dist
            body.x = headPos.x + nx * (headSafeRadius + 0.01f)
            body.y = headPos.y + ny * (headSafeRadius + 0.01f)
            body.z = headPos.z + nz * (headSafeRadius + 0.01f)
            val vn = body.vx * nx + body.vy * ny + body.vz * nz
            if (vn < 0f) {
                body.vx -= 1.55f * vn * nx
                body.vy -= 1.55f * vn * ny
                body.vz -= 1.55f * vn * nz
            }
        }

        // 2. Vertical torso cylinder protection directly below the HMD head
        val torsoMinY = headPos.y - 0.68f
        val torsoMaxY = headPos.y - 0.20f
        if (body.y in torsoMinY..torsoMaxY) {
            val tdx = body.x - headPos.x
            val tdz = body.z - headPos.z
            val torsoRadius = 0.24f + max(body.halfW, body.halfD) * body.currentScale * 0.55f
            val hSq = tdx * tdx + tdz * tdz
            if (hSq < torsoRadius * torsoRadius && hSq > 1e-6f) {
                val hDist = sqrt(hSq)
                val nx = tdx / hDist
                val nz = tdz / hDist
                body.x = headPos.x + nx * (torsoRadius + 0.01f)
                body.z = headPos.z + nz * (torsoRadius + 0.01f)
                val vn = body.vx * nx + body.vz * nz
                if (vn < 0f) {
                    body.vx -= 1.45f * vn * nx
                    body.vz -= 1.45f * vn * nz
                }
            }
        }
    }

    fun stepBody(
        body: KotodamaZeroGBodyState,
        dt: Float,
        elapsedSec: Float,
        headPos: Vec3,
        bounds: KotodamaRoomBounds = KotodamaRoomBounds(),
        roomPlanes: List<RoomPlaneBound> = emptyList(),
        isPlayingTv: Boolean = false,
        isGazed: Boolean = false,
        nowMs: Long = 0L,
    ): KotodamaImpactEvent? {
        if (!body.alive) return null

        body.bobPhase += dt * 1.1f
        if (body.tapPulseSec > 0f) {
            body.tapPulseSec = (body.tapPulseSec - dt).coerceAtLeast(0f)
        }

        val targetGaze = if (isGazed && !body.isTv && !body.isDragged) 1.12f else 1.0f
        body.gazeScaleFactor += (targetGaze - body.gazeScaleFactor) * 0.18f
        val tapBoost = if (body.tapPulseSec > 0f) {
            1f + 0.18f * sin(PI * (body.tapPulseSec / 0.28f)).toFloat()
        } else {
            1f
        }
        body.currentScale = (body.baseScale * body.userScale * body.gazeScaleFactor * tapBoost).coerceIn(0.25f, 3.2f)

        if (body.isDragged) return null

        val speed = sqrt(body.vx * body.vx + body.vy * body.vy + body.vz * body.vz)
        val fastAirDrag = exp(-1.55f * dt)
        val driftAirDrag = if (body.isTv && isPlayingTv) exp(-1.10f * dt) else exp(-0.22f * dt)
        val drag = if (speed > ZERO_G_CRUISE_SPEED_MPS) fastAirDrag else driftAirDrag
        body.vx *= drag
        body.vy *= drag
        body.vz *= drag

        val driftAmp = when {
            body.isTv && isPlayingTv -> 0f
            body.isTv -> 0.15f
            else -> 1.0f
        }
        if (driftAmp > 0f) {
            body.vx += 0.020f * driftAmp * cos(elapsedSec * 0.48f + body.bobPhase) * dt
            body.vy += 0.022f * driftAmp * sin(elapsedSec * 0.61f + body.bobPhase * 1.3f) * dt
            body.vz += 0.016f * driftAmp * sin(elapsedSec * 0.39f + body.bobPhase * 0.7f) * dt
        }

        body.x += body.vx * dt
        body.y += body.vy * dt
        body.z += body.vz * dt

        enforceHeadAndTorsoSafeZone(body, headPos)

        val padX = body.halfW * body.currentScale
        val padY = body.halfH * body.currentScale
        val padZ = body.halfD * body.currentScale

        var bounced = false
        var impactSpeed = 0f
        var bounceNormal = Vec3(0f, 0f, 1f)
        var contactPos = body.pos

        val planeRadius = max(padX, max(padY, padZ)).coerceIn(0.06f, 0.45f)
        for (plane in roomPlanes) {
            val rel = Vec3(body.x - plane.center.x, body.y - plane.center.y, body.z - plane.center.z)
            val uProj = dot(rel, plane.uAxis)
            val vProj = dot(rel, plane.vAxis)
            if (abs(uProj) <= plane.halfExtentU + planeRadius && abs(vProj) <= plane.halfExtentV + planeRadius) {
                val signedDist = dot(rel, plane.normal)
                if (signedDist < planeRadius && signedDist > -0.45f) {
                    val pushOut = planeRadius - signedDist
                    body.x += plane.normal.x * pushOut
                    body.y += plane.normal.y * pushOut
                    body.z += plane.normal.z * pushOut
                    val vn = body.vx * plane.normal.x + body.vy * plane.normal.y + body.vz * plane.normal.z
                    if (vn < 0f) {
                        impactSpeed = max(impactSpeed, abs(vn))
                        val factor = (1f + PLANE_RESTITUTION) * vn
                        body.vx -= plane.normal.x * factor
                        body.vy -= plane.normal.y * factor
                        body.vz -= plane.normal.z * factor
                        body.angVelYaw += body.vz * 14f
                        bounced = true
                        bounceNormal = plane.normal
                        contactPos = Vec3(
                            body.x - plane.normal.x * planeRadius,
                            body.y - plane.normal.y * planeRadius,
                            body.z - plane.normal.z * planeRadius,
                        )
                    }
                }
            }
        }

        val minX = headPos.x - bounds.halfSpanXZ
        val maxX = headPos.x + bounds.halfSpanXZ
        val minY = bounds.minY
        val maxY = bounds.maxY
        val minZ = headPos.z - bounds.halfSpanXZ
        val maxZ = headPos.z + bounds.halfSpanXZ
        val bounceRestitutionX = 0.76f
        val bounceRestitutionYZ = 0.74f

        if (body.x - padX < minX) {
            body.x = minX + padX
            impactSpeed = max(impactSpeed, abs(body.vx))
            body.vx = abs(body.vx) * bounceRestitutionX
            body.angVelYaw += body.vz * 18f
            bounced = true
            bounceNormal = Vec3(1f, 0f, 0f)
            contactPos = Vec3(minX, body.y, body.z)
        } else if (body.x + padX > maxX) {
            body.x = maxX - padX
            impactSpeed = max(impactSpeed, abs(body.vx))
            body.vx = -abs(body.vx) * bounceRestitutionX
            body.angVelYaw -= body.vz * 18f
            bounced = true
            bounceNormal = Vec3(-1f, 0f, 0f)
            contactPos = Vec3(maxX, body.y, body.z)
        }

        if (body.y - padY < minY) {
            body.y = minY + padY
            impactSpeed = max(impactSpeed, abs(body.vy))
            body.vy = abs(body.vy) * bounceRestitutionYZ
            body.angVelPitch += body.vz * 15f
            bounced = true
            bounceNormal = Vec3(0f, 1f, 0f)
            contactPos = Vec3(body.x, minY, body.z)
        } else if (body.y + padY > maxY) {
            body.y = maxY - padY
            impactSpeed = max(impactSpeed, abs(body.vy))
            body.vy = -abs(body.vy) * bounceRestitutionYZ
            body.angVelPitch -= body.vz * 15f
            bounced = true
            bounceNormal = Vec3(0f, -1f, 0f)
            contactPos = Vec3(body.x, maxY, body.z)
        }

        if (body.z - padZ < minZ) {
            body.z = minZ + padZ
            impactSpeed = max(impactSpeed, abs(body.vz))
            body.vz = abs(body.vz) * bounceRestitutionYZ
            body.angVelRoll += body.vx * 16f
            bounced = true
            bounceNormal = Vec3(0f, 0f, 1f)
            contactPos = Vec3(body.x, body.y, minZ)
        } else if (body.z + padZ > maxZ) {
            body.z = maxZ - padZ
            impactSpeed = max(impactSpeed, abs(body.vz))
            body.vz = -abs(body.vz) * bounceRestitutionYZ
            body.angVelRoll -= body.vx * 16f
            bounced = true
            bounceNormal = Vec3(0f, 0f, -1f)
            contactPos = Vec3(body.x, body.y, maxZ)
        }

        val angDragPitchRoll = exp(-0.92f * dt)
        val angDragYaw = exp(-1.12f * dt)
        body.angVelPitch *= angDragPitchRoll
        body.angVelRoll *= angDragPitchRoll
        body.angVelYaw *= angDragYaw

        body.pitchDeg = normalizeDegrees(body.pitchDeg + body.angVelPitch * dt)
        body.yawDeg = normalizeDegrees(body.yawDeg + body.angVelYaw * dt)
        body.rollDeg = normalizeDegrees(body.rollDeg + body.angVelRoll * dt)

        val spinSpeed = abs(body.angVelPitch) + abs(body.angVelRoll) + abs(body.angVelYaw)
        if (spinSpeed < 45f) {
            val viewerYaw = (atan2((headPos.x - body.x).toDouble(), (headPos.z - body.z).toDouble()) * 180.0 / PI).toFloat()
            val (targetPitch, targetRoll, settleRate) = when {
                body.isTv && isPlayingTv -> Triple(0f, 0f, 1.45f * dt)
                body.isTv -> Triple(
                    0.8f * sin(elapsedSec * 0.7f + body.bobPhase),
                    0.9f * cos(elapsedSec * 0.55f + body.bobPhase * 0.8f),
                    0.65f * dt,
                )
                else -> Triple(
                    2.2f * sin(elapsedSec * 0.7f + body.bobPhase),
                    2.6f * cos(elapsedSec * 0.55f + body.bobPhase * 0.8f),
                    0.65f * dt,
                )
            }
            body.pitchDeg = normalizeDegrees(body.pitchDeg + normalizeDegrees(targetPitch - body.pitchDeg) * settleRate)
            body.rollDeg = normalizeDegrees(body.rollDeg + normalizeDegrees(targetRoll - body.rollDeg) * settleRate)
            body.yawDeg = normalizeDegrees(body.yawDeg + normalizeDegrees(viewerYaw - body.yawDeg) * settleRate)
        }

        return if (bounced && impactSpeed > 0.24f && nowMs - body.lastBounceMs >= BODY_BOUNCE_COOLDOWN_MS) {
            body.lastBounceMs = nowMs
            KotodamaImpactEvent(
                position = contactPos,
                normal = bounceNormal,
                intensity = (0.65f + 0.35f * (impactSpeed / 2.0f).coerceIn(0f, 1f)),
                accentCyan = !body.isTv,
            )
        } else {
            null
        }
    }

    fun resolvePairwiseCollisions(
        bodies: List<KotodamaZeroGBodyState>,
        nowMs: Long,
    ): List<KotodamaImpactEvent> {
        val count = bodies.size
        if (count < 2) return emptyList()
        val events = ArrayList<KotodamaImpactEvent>()
        for (i in 0 until count - 1) {
            val a = bodies[i]
            if (!a.alive) continue
            val ax = a.halfW * a.currentScale
            val ay = a.halfH * a.currentScale
            val az = max(a.halfD * a.currentScale, 0.05f)
            for (j in i + 1 until count) {
                val b = bodies[j]
                if (!b.alive) continue
                // Skip only if BOTH are immovable (both dragged or both immovable anchors)
                val immovableA = a.isDragged || a.isTv
                val immovableB = b.isDragged || b.isTv
                if (immovableA && immovableB) continue
                val bx = b.halfW * b.currentScale
                val by = b.halfH * b.currentScale
                val bz = max(b.halfD * b.currentScale, 0.05f)

                val involvesTv = a.isTv || b.isTv
                val factorX = if (involvesTv) 1.0f else 0.94f
                val factorY = if (involvesTv) 1.0f else 0.94f

                val dx = b.x - a.x
                val minDx = (ax + bx) * factorX
                val ox = minDx - abs(dx)
                if (ox <= 0f) continue

                val dy = b.y - a.y
                val minDy = (ay + by) * factorY
                val oy = minDy - abs(dy)
                if (oy <= 0f) continue

                val dz = b.z - a.z
                val minDz = az + bz + 0.04f
                val oz = minDz - abs(dz)
                if (oz <= 0f) continue

                var nx = 0f
                var ny = 0f
                var nz = 0f
                val pen: Float
                if (ox <= oy && ox <= oz) {
                    nx = if (dx >= 0f) 1f else -1f
                    pen = ox
                } else if (oy <= ox && oy <= oz) {
                    ny = if (dy >= 0f) 1f else -1f
                    pen = oy
                } else {
                    nz = if (dz >= 0f) 1f else -1f
                    pen = oz
                }

                val invA = if (immovableA) 0f else 1f / max(a.mass, 0.1f)
                val invB = if (immovableB) 0f else 1f / max(b.mass, 0.1f)
                val invSum = invA + invB
                if (invSum <= 0f) continue
                val wA = invA / invSum
                val wB = invB / invSum

                a.x -= nx * pen * wA
                a.y -= ny * pen * wA
                a.z -= nz * pen * wA
                b.x += nx * pen * wB
                b.y += ny * pen * wB
                b.z += nz * pen * wB

                val rvx = b.vx - a.vx
                val rvy = b.vy - a.vy
                val rvz = b.vz - a.vz
                val velAlongNormal = rvx * nx + rvy * ny + rvz * nz
                val bulldozePush = a.isDragged || b.isDragged
                val effectiveVel = if (bulldozePush) minOf(velAlongNormal, -0.58f) else velAlongNormal
                if (effectiveVel < 0f) {
                    val restitution = if (bulldozePush) 0.92f else 0.82f
                    val impulseScalar = -(1f + restitution) * effectiveVel / invSum
                    a.vx -= impulseScalar * invA * nx
                    a.vy -= impulseScalar * invA * ny
                    a.vz -= impulseScalar * invA * nz
                    b.vx += impulseScalar * invB * nx
                    b.vy += impulseScalar * invB * ny
                    b.vz += impulseScalar * invB * nz

                    val spinModA = if (immovableA) 0f else 1.0f
                    val spinModB = if (immovableB) 0f else 1.0f
                    a.angVelYaw = (a.angVelYaw - rvx * 22f * spinModA).coerceIn(-150f, 150f)
                    a.angVelPitch = (a.angVelPitch - rvy * 16f * spinModA).coerceIn(-120f, 120f)
                    a.angVelRoll = (a.angVelRoll + rvz * 14f * spinModA).coerceIn(-120f, 120f)
                    b.angVelYaw = (b.angVelYaw + rvx * 22f * spinModB).coerceIn(-150f, 150f)
                    b.angVelPitch = (b.angVelPitch + rvy * 16f * spinModB).coerceIn(-120f, 120f)
                    b.angVelRoll = (b.angVelRoll - rvz * 14f * spinModB).coerceIn(-120f, 120f)

                    val impact = -effectiveVel
                    if (impact > 0.34f &&
                        nowMs - a.lastBounceMs >= BODY_BOUNCE_COOLDOWN_MS &&
                        nowMs - b.lastBounceMs >= BODY_BOUNCE_COOLDOWN_MS
                    ) {
                        a.lastBounceMs = nowMs
                        b.lastBounceMs = nowMs
                        events.add(
                            KotodamaImpactEvent(
                                position = Vec3(
                                    (a.x + b.x) * 0.5f,
                                    (a.y + b.y) * 0.5f,
                                    (a.z + b.z) * 0.5f,
                                ),
                                normal = Vec3(nx, ny, nz),
                                intensity = (impact / 2.2f).coerceIn(0.28f, 0.88f),
                                accentCyan = !involvesTv,
                            ),
                        )
                    }
                }
            }
        }
        return events
    }

    fun normalizeDegrees(deg: Float): Float {
        var result = deg % 360f
        if (result > 180f) result -= 360f
        if (result < -180f) result += 360f
        return result
    }

    private fun dot(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z

    private fun normalizeVector(v: Vec3): Vec3 {
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-5f)
        return Vec3(v.x / len, v.y / len, v.z / len)
    }
}

/**
 * Resolved user-facing horizontal basis & ground floor Y anchor inside stage-local space.
 */
data class StageFloorAnchor(
    val headPos: Vec3 = Vec3(0f, 1.35f, 0f),
    val forwardXZ: Vec3 = Vec3(0f, 0f, -1f),
    val rightXZ: Vec3 = Vec3(1f, 0f, 0f),
    val yawFacingUserDeg: Float = 0f,
    val floorY: Float = 0f,
    val hasDetectedFloorPlane: Boolean = false,
)

/**
 * Pure-Kotlin placement helper anchoring the 3D TV, Console Dock, Mario ? Block, and
 * Zero-G pool above the real room floor directly in front of the user.
 */
object StageFloorLayout {
    fun resolveAnchor(
        headPos: Vec3,
        headForward: Vec3,
        localPlanes: List<RoomPlaneBound>,
    ): StageFloorAnchor {
        val flatLen = sqrt(headForward.x * headForward.x + headForward.z * headForward.z)
        val fwd = if (flatLen > 1e-3f) {
            Vec3(headForward.x / flatLen, 0f, headForward.z / flatLen)
        } else {
            Vec3(0f, 0f, -1f)
        }
        val right = Vec3(-fwd.z, 0f, fwd.x)
        val rawYaw = Math.toDegrees(atan2((-fwd.x).toDouble(), (-fwd.z).toDouble())).toFloat()
        val yawRad = Math.toRadians(rawYaw.toDouble())
        // Right-handed Y-up rotation of local -Z (0, 0, -1): x' = -sin(yaw), z' = -cos(yaw)
        val testFwdX = -kotlin.math.sin(yawRad).toFloat()
        val testFwdZ = -kotlin.math.cos(yawRad).toFloat()
        val yawDeg = if (testFwdX * fwd.x + testFwdZ * fwd.z >= 0f) rawYaw else -rawYaw

        // Mirror pico etango Kotodama Duel's verified real-floor detection (purely relative to headPos.y,
        // never discarding real floors outside -0.35..0.35m when Stage origin != physical floor!):
        // Priority 1: SemanticLabelType.FLOOR within [headY - 2.35m, headY - 0.45m]
        // Priority 2: HORIZONTAL_UPWARD plane within [headY - 2.20m, headY - 0.70m] (lowest avoids desktops)
        val headY = headPos.y
        var semanticFloor: Float? = null
        var upwardFloor: Float? = null
        for (p in localPlanes) {
            val py = p.center.y
            if (!py.isFinite()) continue
            if (p.isSemanticFloor) {
                if (py in (headY - 2.35f)..(headY - 0.45f)) {
                    semanticFloor = if (semanticFloor == null) py else minOf(semanticFloor, py)
                }
            } else if (p.isHorizontalUpward || p.normal.y > 0.7f) {
                if (py in (headY - 2.20f)..(headY - 0.70f)) {
                    upwardFloor = if (upwardFloor == null) py else minOf(upwardFloor, py)
                }
            }
        }
        val detectedFloor = semanticFloor ?: upwardFloor

        val floorY = detectedFloor ?: 0.0f
        val safeHeadPos = if (headPos.y in (floorY + 0.55f)..(floorY + 2.35f)) {
            headPos
        } else {
            Vec3(headPos.x, floorY + 1.38f, headPos.z)
        }
        return StageFloorAnchor(
            headPos = safeHeadPos,
            forwardXZ = fwd,
            rightXZ = right,
            yawFacingUserDeg = yawDeg,
            floorY = floorY,
            hasDetectedFloorPlane = detectedFloor != null,
        )
    }

    private fun safeEyeY(anchor: StageFloorAnchor): Float =
        anchor.headPos.y.coerceIn(anchor.floorY + 0.65f, anchor.floorY + 2.10f)

    fun computeDockPose(anchor: StageFloorAnchor): Pair<Vec3, Float> {
        // Comfortable close desktop reach well clear of CRT & Giant GBC/GBA TVs, adapting to seated or standing eye height
        val dist = 0.37f
        val eyeY = safeEyeY(anchor)
        val maxDockY = (eyeY - 0.26f).coerceAtLeast(anchor.floorY + 0.32f)
        val y = (eyeY - 0.48f).coerceIn(anchor.floorY + 0.30f, maxDockY)
        val pos = Vec3(
            x = anchor.headPos.x + anchor.forwardXZ.x * dist,
            y = y,
            z = anchor.headPos.z + anchor.forwardXZ.z * dist,
        )
        return pos to anchor.yawFacingUserDeg
    }

    fun computeTvPose(anchor: StageFloorAnchor, skin: TvSkinStyle): Pair<Vec3, Float> {
        // Push all TVs +15cm further back so the Dock always has generous clearance in front of every TV!
        val dist = skin.defaultDistanceMeters + 0.15f
        val eyeY = safeEyeY(anchor)
        val minCenterY = anchor.floorY + skin.heightMeters * 0.5f + 0.18f
        val maxCenterY = (anchor.floorY + 1.95f).coerceAtLeast(minCenterY + 0.15f)
        val y = if (skin == TvSkinStyle.TABLETOP_ARCADE) {
            val arcadeMinY = anchor.floorY + skin.heightMeters * 0.5f + 0.25f
            (eyeY - 0.14f).coerceIn(arcadeMinY, maxCenterY.coerceAtLeast(arcadeMinY + 0.10f))
        } else {
            (eyeY - 0.05f).coerceIn(minCenterY, maxCenterY)
        }
        val pos = Vec3(
            x = anchor.headPos.x + anchor.forwardXZ.x * dist,
            y = y,
            z = anchor.headPos.z + anchor.forwardXZ.z * dist,
        )
        return pos to anchor.yawFacingUserDeg
    }

    fun computeMarioBlockPos(anchor: StageFloorAnchor): Vec3 {
        val (dockPos, _) = computeDockPose(anchor)
        return Vec3(
            x = dockPos.x - anchor.forwardXZ.x * 0.10f,
            y = dockPos.y + 0.68f,
            z = dockPos.z - anchor.forwardXZ.z * 0.10f,
        )
    }
}
