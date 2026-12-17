package com.yuha.picoretromuseum.spatial3d

import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class ColliderKind {
    HAND_PALM,
    HAND_FINGER,
    ARM,
    HEAD,
    TORSO,
}

/**
 * Pure-Kotlin 3D capsule collider (when start == end, acts as a sphere).
 */
data class KinematicCapsule(
    val id: String,
    val start: Vec3,
    val end: Vec3,
    val radius: Float,
    val kind: ColliderKind,
) {
    val midpoint: Vec3
        get() = Vec3(
            (start.x + end.x) * 0.5f,
            (start.y + end.y) * 0.5f,
            (start.z + end.z) * 0.5f,
        )
}

data class DragStepResult(
    val vel: Vec3,
    val angVelX: Float,
    val angVelY: Float,
    val angVelZ: Float,
)

data class PushImpulseResult(
    val hit: Boolean,
    val newPos: Vec3,
    val newVel: Vec3,
    val newAngVelX: Float,
    val newAngVelY: Float,
    val newAngVelZ: Float,
)

/**
 * Yaw-oriented static 3D bounding box (used for 3D TV chassis collision rebound).
 */
data class StaticObstacleBox(
    val center: Vec3,
    val halfExtents: Vec3,
    val yawDeg: Float = 0f,
)

/**
 * Pure-Kotlin ISS microgravity drag + 3D rotational torque impulse solver.
 */
object ZeroGDragPhysics {
    // ISS cabin air resistance: noticeable smooth glide/tumble without abrupt braking
    const val LINEAR_DRAG_RATE = 0.65f
    const val ANGULAR_DRAG_RATE = 0.55f

    private const val MIN_LINEAR_SPEED = 0.004f
    private const val MIN_ANGULAR_SPEED = 0.004f

    fun applyDrag(
        vel: Vec3,
        angVelX: Float,
        angVelY: Float,
        angVelZ: Float,
        ambientSpinY: Float,
        dt: Float,
    ): DragStepResult {
        val safeDt = dt.coerceIn(0f, 0.1f)
        val linFactor = exp(-LINEAR_DRAG_RATE * safeDt)
        val angFactor = exp(-ANGULAR_DRAG_RATE * safeDt)

        val nextVelRaw = Vec3(vel.x * linFactor, vel.y * linFactor, vel.z * linFactor)
        val nextVel = if (nextVelRaw.lengthSq() < MIN_LINEAR_SPEED * MIN_LINEAR_SPEED) {
            Vec3()
        } else {
            nextVelRaw
        }

        val rawAx = angVelX * angFactor
        val rawAy = ambientSpinY + (angVelY - ambientSpinY) * angFactor
        val rawAz = angVelZ * angFactor

        return DragStepResult(
            vel = nextVel,
            angVelX = if (abs(rawAx) < MIN_ANGULAR_SPEED) 0f else rawAx,
            angVelY = rawAy,
            angVelZ = if (abs(rawAz) < MIN_ANGULAR_SPEED) 0f else rawAz,
        )
    }

    fun closestPointOnSegment(a: Vec3, b: Vec3, p: Vec3): Vec3 {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val abz = b.z - a.z
        val abLenSq = abx * abx + aby * aby + abz * abz
        if (abLenSq < 1e-8f) return a
        val apx = p.x - a.x
        val apy = p.y - a.y
        val apz = p.z - a.z
        val t = ((apx * abx + apy * aby + apz * abz) / abLenSq).coerceIn(0f, 1f)
        return Vec3(a.x + abx * t, a.y + aby * t, a.z + abz * t)
    }

    fun solveCapsuleToSpherePush(
        bodyPos: Vec3,
        bodyVel: Vec3,
        bodyRadius: Float,
        bodyAngVelX: Float,
        bodyAngVelY: Float,
        bodyAngVelZ: Float,
        capsule: KinematicCapsule,
        colliderVel: Vec3,
        maxLinearSpeed: Float = 2.0f,
        maxAngularSpeed: Float = 7.5f,
    ): PushImpulseResult {
        val closest = closestPointOnSegment(capsule.start, capsule.end, bodyPos)
        val dx = bodyPos.x - closest.x
        val dy = bodyPos.y - closest.y
        val dz = bodyPos.z - closest.z
        val minDist = capsule.radius + bodyRadius
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq >= minDist * minDist) {
            return PushImpulseResult(
                hit = false,
                newPos = bodyPos,
                newVel = bodyVel,
                newAngVelX = bodyAngVelX,
                newAngVelY = bodyAngVelY,
                newAngVelZ = bodyAngVelZ,
            )
        }

        val dist = sqrt(distSq)
        val n = if (dist > 1e-5f) {
            Vec3(dx / dist, dy / dist, dz / dist)
        } else {
            Vec3(0f, 1f, 0f)
        }
        val pen = minDist - dist

        // Separate body out of collider cleanly so limbs/head/torso don't clip through models
        val sepScale = pen * 0.90f
        val newPos = Vec3(
            bodyPos.x + n.x * sepScale,
            bodyPos.y + n.y * sepScale,
            bodyPos.z + n.z * sepScale,
        )

        // Clamp incoming collider velocity to avoid tracking spikes
        val rawSpeedSq = colliderVel.lengthSq()
        val safeColliderVel = if (rawSpeedSq > 4.5f * 4.5f) {
            val inv = 4.5f / sqrt(rawSpeedSq)
            Vec3(colliderVel.x * inv, colliderVel.y * inv, colliderVel.z * inv)
        } else {
            colliderVel
        }

        val relVel = safeColliderVel - bodyVel
        val vn = relVel.x * n.x + relVel.y * n.y + relVel.z * n.z
        val vTan = Vec3(
            relVel.x - n.x * vn,
            relVel.y - n.y * vn,
            relVel.z - n.z * vn,
        )

        // Momentum-preserving push when moving into body; gentle push-out on static touch
        val bodySpeedAlongN = bodyVel.x * n.x + bodyVel.y * n.y + bodyVel.z * n.z
        val newVel = if (vn > 0.02f) {
            val normalImpulse = vn * 1.15f + (pen / 0.04f).coerceIn(0.08f, 0.30f)
            clampVecSpeed(
                Vec3(
                    bodyVel.x + n.x * normalImpulse + vTan.x * 0.45f,
                    bodyVel.y + n.y * normalImpulse + vTan.y * 0.45f,
                    bodyVel.z + n.z * normalImpulse + vTan.z * 0.45f,
                ),
                maxLinearSpeed,
            )
        } else if (bodySpeedAlongN < 0.15f) {
            clampVecSpeed(
                Vec3(
                    bodyVel.x + n.x * 0.18f,
                    bodyVel.y + n.y * 0.18f,
                    bodyVel.z + n.z * 0.18f,
                ),
                maxLinearSpeed,
            )
        } else {
            bodyVel
        }

        // Rigid-body rotational torque: tangential swipe + small natural off-center eccentricity on moving impacts
        val effectiveR = max(bodyRadius, 0.06f)
        val torqueCoeff = 0.95f / effectiveR
        var dWx = (-(n.y * vTan.z - n.z * vTan.y)) * torqueCoeff
        var dWy = (-(n.z * vTan.x - n.x * vTan.z)) * torqueCoeff
        var dWz = (-(n.x * vTan.y - n.y * vTan.x)) * torqueCoeff
        if (vn > 0.15f) {
            val eccScale = vn / effectiveR
            dWx += (n.y * 0.09f - n.z * 0.12f) * eccScale
            dWy += (n.z * 0.18f - n.x * 0.09f) * eccScale
            dWz += (n.x * 0.12f - n.y * 0.18f) * eccScale
        }

        return PushImpulseResult(
            hit = true,
            newPos = newPos,
            newVel = newVel,
            newAngVelX = (bodyAngVelX + dWx).coerceIn(-maxAngularSpeed, maxAngularSpeed),
            newAngVelY = (bodyAngVelY + dWy).coerceIn(-maxAngularSpeed, maxAngularSpeed),
            newAngVelZ = (bodyAngVelZ + dWz).coerceIn(-maxAngularSpeed, maxAngularSpeed),
        )
    }

    fun solveSphereVsOrientedBoxBounce(
        bodyPos: Vec3,
        bodyVel: Vec3,
        bodyRadius: Float,
        bodyAngVelX: Float,
        bodyAngVelY: Float,
        bodyAngVelZ: Float,
        box: StaticObstacleBox,
        restitution: Float = 0.65f,
        maxAngularSpeed: Float = 7.5f,
    ): PushImpulseResult {
        val rad = Math.toRadians(box.yawDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()

        // World rel -> Box local space (rotate by -yawDeg around Y)
        val rx = bodyPos.x - box.center.x
        val ry = bodyPos.y - box.center.y
        val rz = bodyPos.z - box.center.z
        val lx = rx * c - rz * s
        val ly = ry
        val lz = rx * s + rz * c

        val hx = max(box.halfExtents.x, 0.02f)
        val hy = max(box.halfExtents.y, 0.02f)
        val hz = max(box.halfExtents.z, 0.02f)

        val cx = lx.coerceIn(-hx, hx)
        val cy = ly.coerceIn(-hy, hy)
        val cz = lz.coerceIn(-hz, hz)

        val dx = lx - cx
        val dy = ly - cy
        val dz = lz - cz
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq >= bodyRadius * bodyRadius) {
            return PushImpulseResult(false, bodyPos, bodyVel, bodyAngVelX, bodyAngVelY, bodyAngVelZ)
        }

        val nLocal: Vec3
        val outLocal: Vec3
        if (distSq > 1e-8f) {
            val dist = sqrt(distSq)
            val nlx = dx / dist
            val nly = dy / dist
            val nlz = dz / dist
            nLocal = Vec3(nlx, nly, nlz)
            outLocal = Vec3(cx + nlx * bodyRadius, cy + nly * bodyRadius, cz + nlz * bodyRadius)
        } else {
            val px = hx - abs(lx)
            val py = hy - abs(ly)
            val pz = hz - abs(lz)
            when {
                pz <= px && pz <= py -> {
                    val sign = if (lz >= 0f) 1f else -1f
                    nLocal = Vec3(0f, 0f, sign)
                    outLocal = Vec3(lx, ly, sign * (hz + bodyRadius))
                }
                px <= py -> {
                    val sign = if (lx >= 0f) 1f else -1f
                    nLocal = Vec3(sign, 0f, 0f)
                    outLocal = Vec3(sign * (hx + bodyRadius), ly, lz)
                }
                else -> {
                    val sign = if (ly >= 0f) 1f else -1f
                    nLocal = Vec3(0f, sign, 0f)
                    outLocal = Vec3(lx, sign * (hy + bodyRadius), lz)
                }
            }
        }

        // Local -> World space (rotate by +yawDeg around Y)
        val newPos = Vec3(
            box.center.x + outLocal.x * c + outLocal.z * s,
            box.center.y + outLocal.y,
            box.center.z - outLocal.x * s + outLocal.z * c,
        )
        val nWorld = Vec3(
            nLocal.x * c + nLocal.z * s,
            nLocal.y,
            -nLocal.x * s + nLocal.z * c,
        )

        val vn = bodyVel.x * nWorld.x + bodyVel.y * nWorld.y + bodyVel.z * nWorld.z
        var newVel = bodyVel
        var nextAx = bodyAngVelX
        var nextAy = bodyAngVelY
        var nextAz = bodyAngVelZ
        if (vn < 0f) {
            val imp = -(1f + restitution) * vn
            newVel = Vec3(
                bodyVel.x + nWorld.x * imp,
                bodyVel.y + nWorld.y * imp,
                bodyVel.z + nWorld.z * imp,
            )
            val vTan = Vec3(
                bodyVel.x - nWorld.x * vn,
                bodyVel.y - nWorld.y * vn,
                bodyVel.z - nWorld.z * vn,
            )
            val effR = max(bodyRadius, 0.06f)
            val spinScale = 0.45f / effR
            nextAx = (bodyAngVelX - (nWorld.y * vTan.z - nWorld.z * vTan.y) * spinScale).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            nextAy = (bodyAngVelY - (nWorld.z * vTan.x - nWorld.x * vTan.z) * spinScale).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            nextAz = (bodyAngVelZ - (nWorld.x * vTan.y - nWorld.y * vTan.x) * spinScale).coerceIn(-maxAngularSpeed, maxAngularSpeed)
        }

        return PushImpulseResult(
            hit = true,
            newPos = newPos,
            newVel = newVel,
            newAngVelX = nextAx,
            newAngVelY = nextAy,
            newAngVelZ = nextAz,
        )
    }

    private fun clampVecSpeed(v: Vec3, maxSpeed: Float): Vec3 {
        val sq = v.lengthSq()
        if (sq <= maxSpeed * maxSpeed) return v
        val inv = maxSpeed / sqrt(sq)
        return Vec3(v.x * inv, v.y * inv, v.z * inv)
    }
}

/**
 * Pure-Kotlin builder producing Head, Torso, and Left/Right Arm collision capsules.
 * Uses tracked BodyTracking joints when provided, with HMD + Hand Wrist kinematic fallback per limb.
 */
object UserBodyColliderBuilder {

    fun buildFallbackHeadTorsoArmColliders(
        headPos: Vec3,
        headForward: Vec3,
        leftWrist: Vec3?,
        rightWrist: Vec3?,
    ): List<KinematicCapsule> {
        val result = ArrayList<KinematicCapsule>(6)
        result.add(
            KinematicCapsule(
                id = "user_head",
                start = headPos,
                end = headPos,
                radius = 0.135f,
                kind = ColliderKind.HEAD,
            ),
        )
        result.add(
            KinematicCapsule(
                id = "user_torso",
                start = Vec3(headPos.x, headPos.y - 0.20f, headPos.z),
                end = Vec3(headPos.x, headPos.y - 0.68f, headPos.z),
                radius = 0.20f,
                kind = ColliderKind.TORSO,
            ),
        )

        val (headFwdXZ, headRight) = horizontalAxes(headForward)
        if (leftWrist != null) {
            val leftShoulder = Vec3(
                headPos.x - headRight.x * 0.19f,
                headPos.y - 0.22f,
                headPos.z - headRight.z * 0.19f,
            )
            val leftElbow = Vec3(
                (leftShoulder.x + leftWrist.x) * 0.5f - headRight.x * 0.05f - headFwdXZ.x * 0.04f,
                (leftShoulder.y + leftWrist.y) * 0.5f - 0.10f,
                (leftShoulder.z + leftWrist.z) * 0.5f - headRight.z * 0.05f - headFwdXZ.z * 0.04f,
            )
            result.add(KinematicCapsule("user_left_upper_arm", leftShoulder, leftElbow, 0.055f, ColliderKind.ARM))
            result.add(KinematicCapsule("user_left_forearm", leftElbow, leftWrist, 0.046f, ColliderKind.ARM))
        }
        if (rightWrist != null) {
            val rightShoulder = Vec3(
                headPos.x + headRight.x * 0.19f,
                headPos.y - 0.22f,
                headPos.z + headRight.z * 0.19f,
            )
            val rightElbow = Vec3(
                (rightShoulder.x + rightWrist.x) * 0.5f + headRight.x * 0.05f - headFwdXZ.x * 0.04f,
                (rightShoulder.y + rightWrist.y) * 0.5f - 0.10f,
                (rightShoulder.z + rightWrist.z) * 0.5f + headRight.z * 0.05f - headFwdXZ.z * 0.04f,
            )
            result.add(KinematicCapsule("user_right_upper_arm", rightShoulder, rightElbow, 0.055f, ColliderKind.ARM))
            result.add(KinematicCapsule("user_right_forearm", rightElbow, rightWrist, 0.046f, ColliderKind.ARM))
        }
        return result
    }

    fun buildTrackedBodyColliders(
        joints: Map<String, Vec3>,
        fallbackHeadPos: Vec3 = Vec3(0f, 1.35f, 0f),
        fallbackHeadForward: Vec3 = Vec3(0f, 0f, -1f),
        fallbackLeftWrist: Vec3? = null,
        fallbackRightWrist: Vec3? = null,
    ): List<KinematicCapsule> {
        val fallback = buildFallbackHeadTorsoArmColliders(
            headPos = fallbackHeadPos,
            headForward = fallbackHeadForward,
            leftWrist = fallbackLeftWrist,
            rightWrist = fallbackRightWrist,
        )
        val bodyHead = joints["HEAD"]
        val bodyPelvis = joints["PELVIS"]
        if (bodyHead == null || bodyPelvis == null || bodyHead.distanceTo(bodyPelvis) <= 0.30f) {
            return fallback
        }

        // Align BodyTracking local/tracking coordinates directly into HMD world frame
        val alignOffset = fallbackHeadPos - bodyHead
        fun aligned(key: String): Vec3? = joints[key]?.let { it + alignOffset }

        val result = ArrayList<KinematicCapsule>(8)

        // Head (aligned to HMD)
        result.add(KinematicCapsule("user_head", fallbackHeadPos, fallbackHeadPos, 0.135f, ColliderKind.HEAD))

        // Torso
        val torsoTop = aligned("SPINE3") ?: aligned("NECK")
        val pelvis = bodyPelvis + alignOffset
        if (torsoTop != null) {
            result.add(KinematicCapsule("user_torso", torsoTop, pelvis, 0.20f, ColliderKind.TORSO))
        } else {
            fallback.firstOrNull { it.id == "user_torso" }?.let(result::add)
        }

        // Left arm + fallback hand palm from body tracking when HandTracking is absent
        val lShoulder = aligned("LEFT_SHOULDER")
        val lElbow = aligned("LEFT_ELBOW")
        val lWrist = fallbackLeftWrist ?: aligned("LEFT_WRIST")
        if (lShoulder != null && lElbow != null && lWrist != null) {
            result.add(KinematicCapsule("user_left_upper_arm", lShoulder, lElbow, 0.055f, ColliderKind.ARM))
            result.add(KinematicCapsule("user_left_forearm", lElbow, lWrist, 0.046f, ColliderKind.ARM))
        } else {
            fallback.filter { it.id.startsWith("user_left_") }.forEach(result::add)
        }
        if (fallbackLeftWrist == null) {
            aligned("LEFT_HAND")?.let { lHand ->
                result.add(KinematicCapsule("user_left_hand_body", lHand, lHand, 0.055f, ColliderKind.HAND_PALM))
            }
        }

        // Right arm + fallback hand palm from body tracking when HandTracking is absent
        val rShoulder = aligned("RIGHT_SHOULDER")
        val rElbow = aligned("RIGHT_ELBOW")
        val rWrist = fallbackRightWrist ?: aligned("RIGHT_WRIST")
        if (rShoulder != null && rElbow != null && rWrist != null) {
            result.add(KinematicCapsule("user_right_upper_arm", rShoulder, rElbow, 0.055f, ColliderKind.ARM))
            result.add(KinematicCapsule("user_right_forearm", rElbow, rWrist, 0.046f, ColliderKind.ARM))
        } else {
            fallback.filter { it.id.startsWith("user_right_") }.forEach(result::add)
        }
        if (fallbackRightWrist == null) {
            aligned("RIGHT_HAND")?.let { rHand ->
                result.add(KinematicCapsule("user_right_hand_body", rHand, rHand, 0.055f, ColliderKind.HAND_PALM))
            }
        }

        return result
    }

    private fun horizontalAxes(headForward: Vec3): Pair<Vec3, Vec3> {
        val len = sqrt(headForward.x * headForward.x + headForward.z * headForward.z)
        val fwd = if (len > 1e-4f) {
            Vec3(headForward.x / len, 0f, headForward.z / len)
        } else {
            Vec3(0f, 0f, -1f)
        }
        // forward x up(0,1,0) = (-fwd.z, 0, fwd.x)
        val right = Vec3(-fwd.z, 0f, fwd.x)
        return fwd to right
    }
}
