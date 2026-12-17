package com.yuha.picoretromuseum.spatial3d

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Result of computing an incremental single-hand 6DoF wrist/controller rotation step.
 */
data class SingleHandRotationStep(
    val deltaQuat: Quat?,
    val nextAnchorQuat: Quat,
)

/**
 * Pure-Kotlin quaternion math helpers shared across the Immersive MR 3D spatial engine.
 */
object SpatialQuatMath {
    val IDENTITY = Quat(0f, 0f, 0f, 1f)

    fun isValidUnitish(q: Quat): Boolean {
        if (!q.x.isFinite() || !q.y.isFinite() || !q.z.isFinite() || !q.w.isFinite()) return false
        val lenSq = q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w
        return lenSq > 1e-6f
    }

    fun normalize(q: Quat): Quat {
        if (!q.x.isFinite() || !q.y.isFinite() || !q.z.isFinite() || !q.w.isFinite()) return IDENTITY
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

    fun angularDistanceRad(a: Quat, b: Quat): Float {
        val na = normalize(a)
        val nb = normalize(b)
        val dot = abs(na.x * nb.x + na.y * nb.y + na.z * nb.z + na.w * nb.w).coerceIn(0f, 1f)
        return 2f * acos(dot)
    }

    fun extractYawDeg(q: Quat): Float {
        val nq = normalize(q)
        val sinyCosp = 2f * (nq.w * nq.y + nq.x * nq.z)
        val cosyCosp = 1f - 2f * (nq.y * nq.y + nq.z * nq.z)
        return Math.toDegrees(atan2(sinyCosp.toDouble(), cosyCosp.toDouble())).toFloat()
    }

    fun solveSingleHandRotationStep(
        prevQuat: Quat?,
        currentRawQuat: Quat,
        deadzoneRad: Float = 0.002f,
        maxFrameJumpRad: Float = 0.75f,
    ): SingleHandRotationStep {
        if (!isValidUnitish(currentRawQuat)) {
            val fallbackAnchor = if (prevQuat != null && isValidUnitish(prevQuat)) normalize(prevQuat) else IDENTITY
            return SingleHandRotationStep(deltaQuat = null, nextAnchorQuat = fallbackAnchor)
        }
        var cur = normalize(currentRawQuat)
        if (prevQuat == null || !isValidUnitish(prevQuat)) {
            return SingleHandRotationStep(deltaQuat = null, nextAnchorQuat = cur)
        }
        val prev = normalize(prevQuat)
        val dot = prev.x * cur.x + prev.y * cur.y + prev.z * cur.z + prev.w * cur.w
        if (dot < 0f) {
            cur = Quat(-cur.x, -cur.y, -cur.z, -cur.w)
        }
        val delta = normalize(mul(cur, conjugate(prev)))
        val angleRad = 2f * acos(delta.w.coerceIn(-1f, 1f))
        if (angleRad < deadzoneRad) {
            return SingleHandRotationStep(deltaQuat = null, nextAnchorQuat = prev)
        }
        if (angleRad > maxFrameJumpRad) {
            return SingleHandRotationStep(deltaQuat = null, nextAnchorQuat = cur)
        }
        return SingleHandRotationStep(deltaQuat = delta, nextAnchorQuat = cur)
    }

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

/**
 * Calibrated room plane bound (walls, floor, ceiling, or tables) extracted from PICO Room Tracking.
 */
data class RoomPlaneBound(
    val center: Vec3,
    val normal: Vec3,
    val uAxis: Vec3,
    val vAxis: Vec3,
    val halfExtentU: Float,
    val halfExtentV: Float,
    val isSemanticFloor: Boolean = false,
    val isHorizontalUpward: Boolean = false,
)

/**
 * Pure-Kotlin boundary solver:
 * 1. Rebounds off any calibrated room-scale wall/floor/ceiling/table planes first.
 * 2. Everywhere unmapped (or beyond 2.0m), rebounds cleanly inside a 2.0m fallback sphere.
 */
object RoomBoundarySolver {

    private const val PLANE_RESTITUTION = 0.62f
    private const val SPHERE_RESTITUTION = 0.58f

    fun solveBounce(
        pos: Vec3,
        vel: Vec3,
        radius: Float,
        anchorOrigin: Vec3,
        roomPlanes: List<RoomPlaneBound>,
        fallbackRadiusM: Float = RedesignConstants.ZERO_G_FALLBACK_RADIUS_M,
    ): Pair<Vec3, Vec3> {
        var curPos = pos
        var curVel = vel

        // 1. Check calibrated room planes (walls, floor, ceiling, tables)
        for (plane in roomPlanes) {
            val rel = curPos - plane.center
            val uProj = dot(rel, plane.uAxis)
            val vProj = dot(rel, plane.vAxis)
            if (abs(uProj) <= plane.halfExtentU + radius && abs(vProj) <= plane.halfExtentV + radius) {
                val signedDist = dot(rel, plane.normal)
                if (signedDist < radius && signedDist > -0.45f) {
                    val pushOut = radius - signedDist
                    curPos = Vec3(
                        curPos.x + plane.normal.x * pushOut,
                        curPos.y + plane.normal.y * pushOut,
                        curPos.z + plane.normal.z * pushOut,
                    )
                    val vn = dot(curVel, plane.normal)
                    if (vn < 0f) {
                        val factor = (1f + PLANE_RESTITUTION) * vn
                        curVel = Vec3(
                            curVel.x - plane.normal.x * factor,
                            curVel.y - plane.normal.y * factor,
                            curVel.z - plane.normal.z * factor,
                        )
                    }
                }
            }
        }

        // 2. 2.0m spherical fallback tether around anchorOrigin for unmapped directions / virtual rooms
        val dx = curPos.x - anchorOrigin.x
        val dy = curPos.y - anchorOrigin.y
        val dz = curPos.z - anchorOrigin.z
        val maxDist = (fallbackRadiusM - radius).coerceAtLeast(0.4f)
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq > maxDist * maxDist && distSq > 1e-6f) {
            val dist = sqrt(distSq)
            val nx = dx / dist
            val ny = dy / dist
            val nz = dz / dist
            curPos = Vec3(
                anchorOrigin.x + nx * maxDist,
                anchorOrigin.y + ny * maxDist,
                anchorOrigin.z + nz * maxDist,
            )
            val vDotN = curVel.x * nx + curVel.y * ny + curVel.z * nz
            if (vDotN > 0f) {
                val factor = (1f + SPHERE_RESTITUTION) * vDotN
                curVel = Vec3(
                    curVel.x - nx * factor,
                    curVel.y - ny * factor,
                    curVel.z - nz * factor,
                )
            }
        }

        // Keep comfortably above floor if no floor plane calibrated
        if (curPos.y < 0.25f) {
            curPos = curPos.copy(y = 0.25f)
            if (curVel.y < 0f) curVel = curVel.copy(y = -curVel.y * PLANE_RESTITUTION)
        }

        return curPos to curVel
    }

    private fun dot(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z
}

/**
 * Safe PICO SDK 6.2.8 PlaneTrackingManager wrapper that maps room walls/floors/ceilings
 * into RoomPlaneBound snapshots for Zero-G boundary rebound.
 */
class PicoRoomPlaneBridge {
    @Volatile
    var planes: List<RoomPlaneBound> = emptyList()
        private set

    private var started = false

    fun start() {
        if (!SpatialBuild.isSpatialPlatform() || started) return
        started = true
        runCatching { PlaneTrackingManager.start() }
    }

    suspend fun refreshAnchors() {
        if (!SpatialBuild.isSpatialPlatform()) return
        runCatching {
            val anchors = PlaneTrackingManager.loadAllAnchors()
            val mapped = anchors.mapNotNull { anchor -> toPlaneBound(anchor) }
            planes = mapped
        }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { PlaneTrackingManager.stop() }
        planes = emptyList()
    }

    private fun toPlaneBound(anchor: PlaneAnchor): RoomPlaneBound? {
        val label = anchor.semantics
        val isUpward = anchor.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD
        val relevant = label == SemanticLabelType.FLOOR ||
            label == SemanticLabelType.CEILING ||
            label == SemanticLabelType.WALL ||
            label == SemanticLabelType.VIRTUAL_WALL ||
            label == SemanticLabelType.TABLE ||
            isUpward
        if (!relevant) return null

        val pos = anchor.transform.position
        val q = anchor.transform.quaternion
        val size = anchor.boundingBoxSize

        // Infer local plane orientation cleanly from vertices if available, else PlaneOrientation
        val verts = anchor.vertices
        val usesXyLocal = verts.size >= 3 && verts.all { abs(it.z) < 0.02f }
        val localNormal = when {
            anchor.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD -> Vector3(0f, 1f, 0f)
            anchor.planeOrientation == PlaneOrientation.HORIZONTAL_DOWNWARD -> Vector3(0f, -1f, 0f)
            usesXyLocal -> Vector3(0f, 0f, 1f)
            else -> Vector3(0f, 1f, 0f)
        }
        val localU = Vector3(1f, 0f, 0f)
        val localV = if (usesXyLocal) Vector3(0f, 1f, 0f) else Vector3(0f, 0f, 1f)

        val worldN = normalizeVec3(SpatialQuatMath.rotateVector(q, localNormal))
        val worldU = normalizeVec3(SpatialQuatMath.rotateVector(q, localU))
        val worldV = normalizeVec3(SpatialQuatMath.rotateVector(q, localV))

        return RoomPlaneBound(
            center = Vec3(pos.x, pos.y, pos.z),
            normal = worldN,
            uAxis = worldU,
            vAxis = worldV,
            halfExtentU = (size.x * 0.5f).coerceAtLeast(0.25f),
            halfExtentV = (size.y * 0.5f).coerceAtLeast(0.25f),
            isSemanticFloor = label == SemanticLabelType.FLOOR,
            isHorizontalUpward = isUpward,
        )
    }

    private fun normalizeVec3(v: Vector3): Vec3 {
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-5f)
        return Vec3(v.x / len, v.y / len, v.z / len)
    }
}
