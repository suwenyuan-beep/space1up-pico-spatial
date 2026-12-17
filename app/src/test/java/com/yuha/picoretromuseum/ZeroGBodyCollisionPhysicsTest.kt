package com.yuha.picoretromuseum

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.spatial3d.ColliderKind
import com.yuha.picoretromuseum.spatial3d.KinematicCapsule
import com.yuha.picoretromuseum.spatial3d.StaticObstacleBox
import com.yuha.picoretromuseum.spatial3d.UserBodyColliderBuilder
import com.yuha.picoretromuseum.spatial3d.ZeroGDragPhysics
import com.yuha.picoretromuseum.state.MuseumController
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ZeroGBodyCollisionPhysicsTest {

    private fun fakeContext(): Context {
        val tempRoot = File(System.getProperty("java.io.tmpdir") ?: ".", "space1up_unit_test").apply { mkdirs() }
        val prefsStub = object : SharedPreferences {
            private val data = HashMap<String, Any?>()
            override fun getAll(): MutableMap<String, *> = data
            override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = data.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                override fun putString(key: String?, value: String?) = apply { if (key != null) data[key] = value }
                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) data[key] = values }
                override fun putInt(key: String?, value: Int) = apply { if (key != null) data[key] = value }
                override fun putLong(key: String?, value: Long) = apply { if (key != null) data[key] = value }
                override fun putFloat(key: String?, value: Float) = apply { if (key != null) data[key] = value }
                override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) data[key] = value }
                override fun remove(key: String?) = apply { data.remove(key) }
                override fun clear() = apply { data.clear() }
                override fun commit(): Boolean = true
                override fun apply() = Unit
            }
            override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
            override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        }
        return object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefsStub
            override fun getFilesDir(): File = tempRoot
        }
    }

    @Test
    fun issZeroGDragDecaysLinearAndAngularVelocitySmoothlyAndStopsAtThreshold() {
        var vel = Vec3(0.8f, 0.2f, -0.5f)
        var wx = 3.0f
        var wy = 2.0f
        var wz = -2.5f
        val ambientSpinY = 0.10f
        val dt = 1f / 90f

        // After 1 second of 90Hz ISS cabin air drag (~exp(-0.65) ≈ 0.52 linear, ~exp(-0.55) ≈ 0.577 angular)
        repeat(90) {
            val step = ZeroGDragPhysics.applyDrag(vel, wx, wy, wz, ambientSpinY, dt)
            vel = step.vel
            wx = step.angVelX
            wy = step.angVelY
            wz = step.angVelZ
        }

        assertTrue("Expected smooth ISS glide after 1s, vel.x=${vel.x}", vel.x in 0.38f..0.46f)
        assertTrue("Expected smooth angular decay after 1s, wx=$wx", wx in 1.55f..1.85f)
        assertTrue("Expected wy to trend toward ambientSpinY, wy=$wy", wy in 1.05f..1.35f)

        // After 12 more seconds, linear velocity and X/Z spin should settle completely to zero
        repeat(90 * 12) {
            val step = ZeroGDragPhysics.applyDrag(vel, wx, wy, wz, ambientSpinY, dt)
            vel = step.vel
            wx = step.angVelX
            wy = step.angVelY
            wz = step.angVelZ
        }

        assertEquals(0f, vel.x, 1e-4f)
        assertEquals(0f, vel.y, 1e-4f)
        assertEquals(0f, vel.z, 1e-4f)
        assertEquals(0f, wx, 1e-4f)
        assertEquals(ambientSpinY, wy, 1e-2f)
        assertEquals(0f, wz, 1e-4f)
    }

    @Test
    fun offCenterCapsulePushImpartsBothLinearVelocityAndThreeAxisRotation() {
        val bodyPos = Vec3(0.08f, 1.25f, -0.50f)
        val bodyRadius = 0.11f
        // Hand finger/palm moving forward (-Z) while grazing left side (-X, -Y) of the model
        val capsule = KinematicCapsule(
            id = "hand_L_index_2",
            start = Vec3(0.01f, 1.19f, -0.45f),
            end = Vec3(0.01f, 1.22f, -0.49f),
            radius = 0.025f,
            kind = ColliderKind.HAND_FINGER,
        )
        val handVel = Vec3(0.15f, 0.25f, -1.2f)

        val res = ZeroGDragPhysics.solveCapsuleToSpherePush(
            bodyPos = bodyPos,
            bodyVel = Vec3(),
            bodyRadius = bodyRadius,
            bodyAngVelX = 0f,
            bodyAngVelY = 0f,
            bodyAngVelZ = 0f,
            capsule = capsule,
            colliderVel = handVel,
        )

        assertTrue(res.hit)
        assertTrue("Body must be pushed out of penetration along +X", res.newPos.x > bodyPos.x)
        assertTrue("Body must acquire negative Z impulse from hand push", res.newVel.z < -0.1f)
        val totalSpin = abs(res.newAngVelX) + abs(res.newAngVelY) + abs(res.newAngVelZ)
        assertTrue("Glancing push should induce 3D rotation spin, got $totalSpin", totalSpin > 0.3f)

        // Head-on moving push along -Z should still transfer crisp velocity + eccentricity tumble
        val headOnCapsule = KinematicCapsule(
            id = "hand_R_palm",
            start = Vec3(0.08f, 1.25f, -0.39f),
            end = Vec3(0.08f, 1.25f, -0.39f),
            radius = 0.045f,
            kind = ColliderKind.HAND_PALM,
        )
        val headOnRes = ZeroGDragPhysics.solveCapsuleToSpherePush(
            bodyPos = bodyPos,
            bodyVel = Vec3(),
            bodyRadius = bodyRadius,
            bodyAngVelX = 0f,
            bodyAngVelY = 0f,
            bodyAngVelZ = 0f,
            capsule = headOnCapsule,
            colliderVel = Vec3(0f, 0f, -0.8f),
        )
        assertTrue(headOnRes.hit)
        assertTrue("Head-on moving push must glide along -Z", headOnRes.newVel.z < -0.5f)
        val headOnSpin = abs(headOnRes.newAngVelX) + abs(headOnRes.newAngVelY) + abs(headOnRes.newAngVelZ)
        assertTrue("Head-on moving push should also impart gentle ISS tumble, got $headOnSpin", headOnSpin > 0.2f)
    }

    @Test
    fun userBodyColliderBuilderBuildsFallbackHeadTorsoArmsAndPrefersTrackedJoints() {
        val headPos = Vec3(0f, 1.65f, 0f)
        val headFwd = Vec3(0f, 0f, -1f)
        val leftWrist = Vec3(-0.28f, 1.15f, -0.35f)
        val rightWrist = Vec3(0.30f, 1.18f, -0.32f)

        val fallback = UserBodyColliderBuilder.buildFallbackHeadTorsoArmColliders(
            headPos = headPos,
            headForward = headFwd,
            leftWrist = leftWrist,
            rightWrist = rightWrist,
        )
        assertEquals(6, fallback.size)
        assertTrue(fallback.any { it.kind == ColliderKind.HEAD && it.id == "user_head" })
        assertTrue(fallback.any { it.kind == ColliderKind.TORSO && it.id == "user_torso" })
        assertEquals(4, fallback.count { it.kind == ColliderKind.ARM })

        // Uncalibrated all-zero pose must safely fall back to HMD world headPos
        val zeroJoints = mapOf("HEAD" to Vec3(0f, 0f, 0f), "PELVIS" to Vec3(0f, 0f, 0f))
        val fromZero = UserBodyColliderBuilder.buildTrackedBodyColliders(
            joints = zeroJoints,
            fallbackHeadPos = headPos,
            fallbackHeadForward = headFwd,
            fallbackLeftWrist = leftWrist,
            fallbackRightWrist = rightWrist,
        )
        assertEquals(headPos.y, fromZero.first { it.id == "user_head" }.start.y, 1e-4f)

        val trackedJoints = mapOf(
            "HEAD" to Vec3(0.1f, 1.70f, 0.05f),
            "SPINE3" to Vec3(0.1f, 1.48f, 0.05f),
            "PELVIS" to Vec3(0.1f, 0.96f, 0.05f),
            "LEFT_SHOULDER" to Vec3(-0.10f, 1.46f, 0.05f),
            "LEFT_ELBOW" to Vec3(-0.22f, 1.24f, -0.10f),
            "LEFT_WRIST" to Vec3(-0.26f, 1.15f, -0.30f),
        )
        val combined = UserBodyColliderBuilder.buildTrackedBodyColliders(
            joints = trackedJoints,
            fallbackHeadPos = headPos,
            fallbackHeadForward = headFwd,
            fallbackLeftWrist = leftWrist,
            fallbackRightWrist = rightWrist,
        )
        val trackedHead = combined.first { it.id == "user_head" }
        assertEquals(headPos.x, trackedHead.start.x, 1e-4f)
        assertEquals(headPos.y, trackedHead.start.y, 1e-4f)
        val trackedTorso = combined.first { it.id == "user_torso" }
        // Pelvis aligned by (fallbackHeadPos - bodyHead) = (-0.10, -0.05, -0.05) -> 0.96 - 0.05 = 0.91
        assertEquals(0.91f, trackedTorso.end.y, 1e-4f)
        // Right arm wasn't tracked in map, so fallback right arm capsules are still included
        assertEquals(2, combined.count { it.id.startsWith("user_right_") })
    }

    @Test
    fun tvOrientedBoxBouncePreventsPenetrationAndImpartsSpin() {
        // Yaw-rotated 3D TV centered at (0.4, 1.3, -1.2)
        val tvBox = StaticObstacleBox(
            center = Vec3(0.40f, 1.30f, -1.20f),
            halfExtents = Vec3(0.36f, 0.24f, 0.16f),
            yawDeg = 20f,
        )
        // Floating console moving diagonally toward the front of the TV
        val hitRes = ZeroGDragPhysics.solveSphereVsOrientedBoxBounce(
            bodyPos = Vec3(0.36f, 1.32f, -1.02f),
            bodyVel = Vec3(0.25f, 0.10f, -0.90f),
            bodyRadius = 0.12f,
            bodyAngVelX = 0f,
            bodyAngVelY = 0f,
            bodyAngVelZ = 0f,
            box = tvBox,
        )
        assertTrue(hitRes.hit)
        assertTrue("TV bounce must reflect Z velocity forward away from TV (was ${hitRes.newVel.z})", hitRes.newVel.z > 0.25f)
        assertTrue("20-deg yawed TV normal deflects velocity toward +X (was ${hitRes.newVel.x})", hitRes.newVel.x > 0.55f)
        assertTrue("TV bounce must separate position outside chassis", hitRes.newPos.z > -1.02f)
        val spin = abs(hitRes.newAngVelX) + abs(hitRes.newAngVelY) + abs(hitRes.newAngVelZ)
        assertTrue("Glancing impact on TV should induce spin, got $spin", spin > 0.2f)

        // Axis-aligned surface grazing overlap (not deep inside) must also bounce cleanly
        val frontHit = ZeroGDragPhysics.solveSphereVsOrientedBoxBounce(
            bodyPos = Vec3(0.40f, 1.30f, -0.96f),
            bodyVel = Vec3(0.35f, 0f, -0.80f),
            bodyRadius = 0.12f,
            bodyAngVelX = 0f,
            bodyAngVelY = 0f,
            bodyAngVelZ = 0f,
            box = StaticObstacleBox(Vec3(0.40f, 1.30f, -1.20f), Vec3(0.36f, 0.24f, 0.16f), yawDeg = 0f),
        )
        assertTrue(frontHit.hit)
        assertEquals(-0.92f, frontHit.newPos.z, 1e-4f)
        assertEquals(0.52f, frontHit.newVel.z, 1e-3f)
    }

    @Test
    fun controllerStartsWithSplashPending() {
        val controller = MuseumController(fakeContext())
        assertFalse(controller.hasShownSplash)
        controller.hasShownSplash = true
        assertTrue(controller.hasShownSplash)
    }
}
