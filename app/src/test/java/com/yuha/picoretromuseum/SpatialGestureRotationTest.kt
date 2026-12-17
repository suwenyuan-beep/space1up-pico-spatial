package com.yuha.picoretromuseum

import com.pico.spatial.core.math.Quat
import com.yuha.picoretromuseum.spatial3d.SpatialQuatMath
import kotlin.math.PI
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialGestureRotationTest {

    @Test
    fun firstSampleAnchorsWithoutJump() {
        val pose = SpatialQuatMath.fromEulerDeg(15f, -35f, 10f)
        val step = SpatialQuatMath.solveSingleHandRotationStep(prevQuat = null, currentRawQuat = pose)
        assertNull(step.deltaQuat)
        assertTrue(SpatialQuatMath.angularDistanceRad(pose, step.nextAnchorQuat) < 1e-4f)
    }

    @Test
    fun wristYawDeltaReproducesExact30DegreeRotation() {
        val q0 = SpatialQuatMath.fromEulerDeg(5f, 10f, 0f)
        val q1 = SpatialQuatMath.fromEulerDeg(5f, 40f, 0f)
        val step = SpatialQuatMath.solveSingleHandRotationStep(prevQuat = q0, currentRawQuat = q1)
        assertNotNull(step.deltaQuat)

        val deltaRad = SpatialQuatMath.angularDistanceRad(SpatialQuatMath.IDENTITY, step.deltaQuat!!)
        val deltaDeg = Math.toDegrees(deltaRad.toDouble()).toFloat()
        assertEquals(30f, deltaDeg, 0.25f)

        val composed = SpatialQuatMath.normalize(SpatialQuatMath.mul(step.deltaQuat!!, q0))
        assertTrue(SpatialQuatMath.angularDistanceRad(composed, q1) < 1e-3f)
    }

    @Test
    fun antipodalQuaternionDoubleCoverTakesShortestArc() {
        val q0 = SpatialQuatMath.fromEulerDeg(0f, 20f, 0f)
        val q1 = SpatialQuatMath.fromEulerDeg(0f, 32f, 0f)
        val flippedQ1 = Quat(-q1.x, -q1.y, -q1.z, -q1.w)

        val step = SpatialQuatMath.solveSingleHandRotationStep(prevQuat = q0, currentRawQuat = flippedQ1)
        assertNotNull(step.deltaQuat)
        val deltaDeg = Math.toDegrees(
            SpatialQuatMath.angularDistanceRad(SpatialQuatMath.IDENTITY, step.deltaQuat!!).toDouble(),
        ).toFloat()
        assertEquals(12f, deltaDeg, 0.25f)
    }

    @Test
    fun subDeadzoneJitterHoldsAnchorUntilThresholdExceeded() {
        val q0 = SpatialQuatMath.fromEulerDeg(0f, 0f, 0f)
        val tinyNoise = SpatialQuatMath.fromEulerDeg(0f, 0.05f, 0f)
        val stepNoise = SpatialQuatMath.solveSingleHandRotationStep(prevQuat = q0, currentRawQuat = tinyNoise)
        assertNull(stepNoise.deltaQuat)
        assertEquals(q0, stepNoise.nextAnchorQuat)

        // Slow continuous movement accumulates against held anchor q0 and emits clean delta once > deadzone
        val slowMove = SpatialQuatMath.fromEulerDeg(0f, 0.30f, 0f)
        val stepMove = SpatialQuatMath.solveSingleHandRotationStep(prevQuat = stepNoise.nextAnchorQuat, currentRawQuat = slowMove)
        assertNotNull(stepMove.deltaQuat)
    }

    @Test
    fun hugeTrackingSpikeIsRejectedAndReanchored() {
        val q0 = SpatialQuatMath.fromEulerDeg(0f, 0f, 0f)
        val spike = SpatialQuatMath.fromEulerDeg(0f, 110f, 0f)
        val step = SpatialQuatMath.solveSingleHandRotationStep(prevQuat = q0, currentRawQuat = spike)
        assertNull(step.deltaQuat)
        assertTrue(SpatialQuatMath.angularDistanceRad(spike, step.nextAnchorQuat) < 1e-4f)
    }

    @Test
    fun extractYawDegMatchesYAxisRotation() {
        val q = SpatialQuatMath.fromEulerDeg(0f, 45f, 0f)
        assertEquals(45f, SpatialQuatMath.extractYawDeg(q), 0.1f)

        val qNeg = SpatialQuatMath.fromEulerDeg(0f, -60f, 0f)
        assertEquals(-60f, SpatialQuatMath.extractYawDeg(qNeg), 0.1f)
        assertTrue(abs(PI.toFloat() - 3.14159f) < 1e-4f)
    }
}
