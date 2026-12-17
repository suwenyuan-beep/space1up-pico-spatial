package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.spatial3d.FingerGunGestureDetector
import com.yuha.picoretromuseum.spatial3d.HandFingerSample
import com.yuha.picoretromuseum.spatial3d.IndependentHandGunState
import kotlin.math.atan2
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FingerGunGestureTest {

    private fun gunPoseForwardZ(): HandFingerSample = HandFingerSample(
        palm = Vec3(0f, 0f, 0f),
        indexProximal = Vec3(0f, 0f, -0.04f),
        indexTip = Vec3(0f, 0f, -0.11f),
        middleTip = Vec3(0f, -0.02f, -0.04f),
        ringTip = Vec3(0f, -0.03f, -0.03f),
        littleTip = Vec3(0f, -0.03f, -0.02f),
    )

    @Test
    fun detectsLeftAndRightFingerGunWithExact15DegYawCalibration() {
        val sample = gunPoseForwardZ()
        val leftAim = FingerGunGestureDetector.detect(sample, isRightHand = false)
        val rightAim = FingerGunGestureDetector.detect(sample, isRightHand = true)
        assertNotNull(leftAim)
        assertNotNull(rightAim)

        // Forward -Z rotated +15 deg (left) vs -15 deg (right)
        val leftAngleDeg = Math.toDegrees(atan2(leftAim!!.dir.x.toDouble(), (-leftAim.dir.z).toDouble()))
        val rightAngleDeg = Math.toDegrees(atan2(rightAim!!.dir.x.toDouble(), (-rightAim.dir.z).toDouble()))
        assertEquals(-15.0, leftAngleDeg, 0.5)
        assertEquals(15.0, rightAngleDeg, 0.5)
    }

    @Test
    fun firesOncePerSecondHoldingSameBulletAndSwitchesOnNextRaise() {
        val sample = gunPoseForwardZ()
        val aim = FingerGunGestureDetector.detect(sample, isRightHand = true)!!
        val state = IndependentHandGunState(Random(42))

        // Initial pose hold starts debounce (no accidental instant fire)
        assertNull(state.update(aim, 1000L))
        assertNull(state.update(aim, 1150L))

        // After 240ms hold debounce -> fires first shot
        val shot1 = state.update(aim, 1250L)
        assertNotNull(shot1)
        val firstKind = shot1!!.second

        // Too soon (500ms) -> no shot
        assertNull(state.update(aim, 1750L))

        // After 1000ms while still holding -> fires SAME bullet kind
        val shot2 = state.update(aim, 2250L)
        assertNotNull(shot2)
        assertEquals(firstKind, shot2!!.second)

        // Lower hand, then raise again & hold 240ms -> switches to a DIFFERENT bullet kind
        assertNull(state.update(null, 2400L))
        assertNull(state.update(aim, 2600L))
        val shot3 = state.update(aim, 2850L)
        assertNotNull(shot3)
        assertNotEquals(firstKind, shot3!!.second)
    }
}
