package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.spatial3d.KotodamaDragTracker
import com.yuha.picoretromuseum.spatial3d.KotodamaRoomBounds
import com.yuha.picoretromuseum.spatial3d.KotodamaSwatterState
import com.yuha.picoretromuseum.spatial3d.KotodamaZeroGBodyState
import com.yuha.picoretromuseum.spatial3d.KotodamaZeroGSolver
import com.yuha.picoretromuseum.spatial3d.RoomPlaneBound
import com.yuha.picoretromuseum.spatial3d.StageFloorLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KotodamaZeroGPhysicsTest {

    @Test
    fun twoRegimeAirDragAndSoftViewerFacingRightingMatchKotodamaRules() {
        val headPos = Vec3(0f, 1.50f, 0f)
        val body = KotodamaZeroGBodyState(
            id = "console_FC",
            halfW = 0.11f,
            halfH = 0.05f,
            halfD = 0.075f,
            x = 0.50f,
            y = 1.40f,
            z = -1.00f,
            vx = 1.40f,
            vy = 0.30f,
            vz = 0f,
            yawDeg = 90f,
            pitchDeg = 20f,
            angVelYaw = 60f,
            angVelPitch = 25f,
            angVelRoll = 20f,
        )

        val dt = 1f / 60f
        // Fast spin (> 45 deg/s) tumbles freely first without snapping toward viewer yaw
        val initialYaw = body.yawDeg
        KotodamaZeroGSolver.stepBody(body, dt, 0.016f, headPos)
        assertTrue("High angular velocity must tumble forward", abs(body.yawDeg - initialYaw) > 0.5f)

        // Simulate 3s in zero-G: fast air drag slows linear velocity toward cruise speed, spin slows < 45 deg/s and gently faces viewer
        var t = 0.016f
        repeat(180) {
            t += dt
            KotodamaZeroGSolver.stepBody(
                body = body,
                dt = dt,
                elapsedSec = t,
                headPos = headPos,
                bounds = KotodamaRoomBounds(minY = 0.50f, maxY = 2.45f, halfSpanXZ = 3.20f),
            )
        }
        val postSpeed = body.pos.let { kotlin.math.sqrt(body.vx * body.vx + body.vy * body.vy + body.vz * body.vz) }
        assertTrue("Fast drag should calm high launch speed (got $postSpeed)", postSpeed < 0.65f)
        // Soft viewer yaw from (x=1+, z=-1) toward head (0, -0) points near ~-140 deg vs +90 start
        val spinLeft = abs(body.angVelPitch) + abs(body.angVelRoll) + abs(body.angVelYaw)
        assertTrue("Low angular velocity triggers gentle self-righting toward viewer", spinLeft < 45f)
    }

    @Test
    fun dragAndFlickReleasesWithEmaVelocityAndThreeAxisSpinWhileCancelDropsVelocity() {
        val headPos = Vec3(0f, 1.50f, 0f)
        val tracker = KotodamaDragTracker()
        val body = KotodamaZeroGBodyState(
            id = "cart_zelda",
            halfW = 0.06f,
            halfH = 0.05f,
            halfD = 0.035f,
            x = 0.2f,
            y = 1.35f,
            z = -0.75f,
        )

        KotodamaZeroGSolver.beginDrag(body, tracker, 1000L)
        assertTrue(body.isDragged)
        assertTrue(body.tapPulseSec > 0.1f)

        // 3 rapid drag steps toward +X, +Y, -Z (~1.8 m/s swipe)
        KotodamaZeroGSolver.applyDrag(body, tracker, 0.03f, 0.02f, -0.025f, headPos, 1016L)
        KotodamaZeroGSolver.applyDrag(body, tracker, 0.03f, 0.02f, -0.025f, headPos, 1032L)
        KotodamaZeroGSolver.applyDrag(body, tracker, 0.03f, 0.02f, -0.025f, headPos, 1048L)

        val event = KotodamaZeroGSolver.endDrag(body, tracker, canceled = false)
        assertNotNull("Fast flick release should emit KotodamaImpactEvent", event)
        assertTrue("Released body keeps +X flick velocity", body.vx > 0.6f)
        assertTrue("Released body keeps -Z flick velocity", body.vz < -0.5f)
        assertTrue("Released body acquires 3-axis tumble", abs(body.angVelYaw) > 10f && abs(body.angVelRoll) > 10f)

        // Canceled drag must not emit flick impact
        KotodamaZeroGSolver.beginDrag(body, tracker, 2000L)
        KotodamaZeroGSolver.applyDrag(body, tracker, 0.04f, 0f, 0f, headPos, 2016L)
        val canceledEvent = KotodamaZeroGSolver.endDrag(body, tracker, canceled = true, nowMs = 2032L)
        assertNull(canceledEvent)
    }

    @Test
    fun gentleReleaseHoversInPlaceAndIgnoresHandSwatterDuringGracePeriod() {
        val headPos = Vec3(0f, 1.50f, 0f)
        val tracker = KotodamaDragTracker()
        val body = KotodamaZeroGBodyState(
            id = "console_FC",
            halfW = 0.11f,
            halfH = 0.05f,
            halfD = 0.075f,
            x = 0.10f,
            y = 1.30f,
            z = -0.60f,
        )

        KotodamaZeroGSolver.beginDrag(body, tracker, 3000L)
        // Slight hand jitter (~0.18 m/s) during release must NOT fling the object away
        KotodamaZeroGSolver.applyDrag(body, tracker, 0.003f, 0.001f, -0.001f, headPos, 3016L)
        val releaseEvent = KotodamaZeroGSolver.endDrag(body, tracker, canceled = false, nowMs = 3032L)
        assertNull("Gentle release below flick threshold must not emit flick impact", releaseEvent)
        assertEquals(0f, body.vx, 1e-4f)
        assertEquals(0f, body.vy, 1e-4f)
        assertEquals(0f, body.vz, 1e-4f)

        // Fingers still overlapping the object 50ms after release must NOT slap or push it away
        val finger = KotodamaSwatterState("right_index", 0.055f)
        KotodamaZeroGSolver.updateSwatterPose(finger, Vec3(body.x, body.y, body.z + 0.02f), 1f / 60f)
        KotodamaZeroGSolver.updateSwatterPose(finger, Vec3(body.x + 0.02f, body.y, body.z - 0.02f), 1f / 60f)
        val graceHit = KotodamaZeroGSolver.applySwatterCollisions(body, listOf(finger), 3082L)
        assertNull("Swatter must be ignored during 400ms post-release grace period", graceHit)
        assertEquals(0f, body.vx, 1e-4f)
        assertEquals(0f, body.vz, 1e-4f)

        // After 400ms grace period expires, direct hand swatting resumes normally
        val postGraceHit = KotodamaZeroGSolver.applySwatterCollisions(body, listOf(finger), 3500L)
        assertNotNull("Swatter resumes after post-release grace period expires", postGraceHit)
    }

    @Test
    fun swatterFastSlapAndGentlePushAffectBothPoolModelsAndTv() {
        val console = KotodamaZeroGBodyState(
            id = "console_SFC",
            halfW = 0.11f,
            halfH = 0.05f,
            halfD = 0.075f,
            x = 0.10f,
            y = 1.30f,
            z = -0.60f,
        )
        val tv = KotodamaZeroGBodyState(
            id = "tv_root",
            isTv = true,
            mass = 4.5f,
            halfW = 0.36f,
            halfH = 0.24f,
            halfD = 0.16f,
            x = 0.0f,
            y = 1.35f,
            z = -1.25f,
        )

        val palm = KotodamaSwatterState("right_palm", 0.095f)
        // Stationary first frame then rapid -Z/+X swipe
        KotodamaZeroGSolver.updateSwatterPose(palm, Vec3(0.14f, 1.31f, -0.45f), 1f / 60f)
        KotodamaZeroGSolver.updateSwatterPose(palm, Vec3(0.16f, 1.32f, -0.52f), 1f / 60f)

        val consoleSwat = KotodamaZeroGSolver.applySwatterCollisions(console, listOf(palm), 5000L)
        assertNotNull("Fast palm swat should hit console and return impact event", consoleSwat)
        assertTrue("Console flies forward (-Z) on swat", console.vz < -1.0f)
        val consoleSpin = abs(console.angVelPitch) + abs(console.angVelYaw) + abs(console.angVelRoll)
        assertTrue("Off-center swat induces strong Kotodama 3-axis spin, got $consoleSpin", consoleSpin > 10f)

        // Cooldown gate suppresses second burst within 135ms, falling back to gentle push blend
        val consoleGentle = KotodamaZeroGSolver.applySwatterCollisions(console, listOf(palm), 5050L)
        assertNull(consoleGentle)

        // Move hand near TV front and swat TV smoothly
        val tvPalm = KotodamaSwatterState("left_palm", 0.095f)
        KotodamaZeroGSolver.updateSwatterPose(tvPalm, Vec3(0.15f, 1.36f, -1.02f), 1f / 60f)
        KotodamaZeroGSolver.updateSwatterPose(tvPalm, Vec3(0.16f, 1.37f, -1.08f), 1f / 60f)
        val tvSwat = KotodamaZeroGSolver.applySwatterCollisions(tv, listOf(tvPalm), 6000L)
        assertNotNull("Direct hand swat can push the floating 3D TV too", tvSwat)
        assertTrue("TV moves along swat -Z with heavy-mass damping", tv.vz < -0.5f && tv.vz > -KotodamaZeroGSolver.TV_MAX_SPEED_MPS - 0.01f)
    }

    @Test
    fun headAndTorsoSafeZonesRepelModelsMovingIntoUser() {
        val headPos = Vec3(0f, 1.60f, 0f)
        val intoHead = KotodamaZeroGBodyState(
            id = "amiibo_mario",
            halfW = 0.08f,
            halfH = 0.09f,
            halfD = 0.08f,
            x = 0.05f,
            y = 1.58f,
            z = -0.25f,
            vz = 1.2f,
        )
        KotodamaZeroGSolver.enforceHeadAndTorsoSafeZone(intoHead, headPos)
        val headDist = kotlin.math.sqrt(
            (intoHead.x - headPos.x) * (intoHead.x - headPos.x) +
                (intoHead.y - headPos.y) * (intoHead.y - headPos.y) +
                (intoHead.z - headPos.z) * (intoHead.z - headPos.z),
        )
        assertTrue("Model must be pushed outside 0.46m head safe bubble (dist=$headDist)", headDist >= 0.45f)
        assertTrue("Inward velocity toward head must reflect away (-Z)", intoHead.vz < 0f)

        val intoTorso = KotodamaZeroGBodyState(
            id = "cart_dk",
            halfW = 0.06f,
            halfH = 0.05f,
            halfD = 0.035f,
            x = 0.04f,
            y = 1.15f,
            z = -0.15f,
            vz = 0.8f,
        )
        KotodamaZeroGSolver.enforceHeadAndTorsoSafeZone(intoTorso, headPos)
        assertTrue("Model entering chest cylinder must reflect back out (-Z)", intoTorso.vz < 0f && intoTorso.z < -0.20f)
    }

    @Test
    fun pairwiseCollisionBouncesLightweightConsoleCleanlyOffHeavyTv() {
        val tv = KotodamaZeroGBodyState(
            id = "tv_root",
            isTv = true,
            mass = 4.5f,
            halfW = 0.36f,
            halfH = 0.24f,
            halfD = 0.16f,
            x = 0.0f,
            y = 1.35f,
            z = -1.25f,
        )
        val console = KotodamaZeroGBodyState(
            id = "console_PS1",
            mass = 1.0f,
            halfW = 0.11f,
            halfH = 0.05f,
            halfD = 0.075f,
            x = 0.05f,
            y = 1.35f,
            z = -1.03f, // penetrating front face of TV (1.25 - 0.16 - 0.075 - 0.04 > -1.03)
            vx = 0.20f,
            vz = -1.50f,
        )

        val events = KotodamaZeroGSolver.resolvePairwiseCollisions(listOf(console, tv), nowMs = 8000L)
        assertTrue("Impact above 0.34 m/s emits bounce event", events.isNotEmpty())
        assertTrue("Lightweight console rebounds forward (+Z) out of TV", console.vz > 0.5f && console.z > -1.03f)
        assertEquals("Immovable TV stays steady without drifting from lightweight bumps", 0f, tv.vz, 1e-4f)
        assertEquals("Immovable TV stays anchored at placed Z", -1.25f, tv.z, 1e-4f)
    }

    @Test
    fun tapPulseTriggersVisualScaleBoostAndYawSpin() {
        val cart = KotodamaZeroGBodyState(
            id = "cart_sonic",
            halfW = 0.06f,
            halfH = 0.05f,
            halfD = 0.035f,
            x = 0f,
            y = 1.3f,
            z = -0.7f,
        )
        val tv = KotodamaZeroGBodyState(
            id = "tv_root",
            isTv = true,
            halfW = 0.36f,
            halfH = 0.24f,
            halfD = 0.16f,
            x = 0f,
            y = 1.35f,
            z = -1.25f,
        )
        KotodamaZeroGSolver.applyTap(cart)
        KotodamaZeroGSolver.applyTap(tv)
        assertEquals(0.28f, cart.tapPulseSec, 1e-4f)
        assertEquals(26f, cart.angVelYaw, 1e-4f)
        assertEquals(12f, tv.angVelYaw, 1e-4f)
    }

    @Test
    fun stageFloorLayoutPlacesDockTvAndMarioBlockAboveRealFloorInFrontOfUser() {
        // Case A: OpenXR floor-at-0 (standing user head at y=1.55m looking toward -Z)
        val openXrAnchor = StageFloorLayout.resolveAnchor(
            headPos = Vec3(0.10f, 1.55f, 0.20f),
            headForward = Vec3(0f, -0.15f, -1f),
            localPlanes = emptyList(),
        )
        assertEquals(0.0f, openXrAnchor.floorY, 1e-4f)
        assertEquals(0f, openXrAnchor.yawFacingUserDeg, 1e-3f)

        val (dockPos, dockYaw) = StageFloorLayout.computeDockPose(openXrAnchor)
        assertEquals(0.0f, dockYaw, 1e-3f)
        assertEquals(0.10f, dockPos.x, 1e-3f)
        assertEquals(-0.36f, dockPos.z, 1e-3f)
        assertTrue("Dock must sit at Scheme B desktop height above floor (got ${dockPos.y})", dockPos.y in 0.62f..1.05f)

        val (tvPos, _) = StageFloorLayout.computeTvPose(openXrAnchor, TvSkinStyle.CRT_29_CLASSIC)
        assertEquals(0.20f - TvSkinStyle.CRT_29_CLASSIC.defaultDistanceMeters, tvPos.z, 1e-3f)
        assertTrue("Standard CRT sits near eye/chest height above floor (got ${tvPos.y})", tvPos.y > 1.0f)

        val (arcadePos, _) = StageFloorLayout.computeTvPose(openXrAnchor, TvSkinStyle.TABLETOP_ARCADE)
        assertTrue(
            "Tabletop arcade sits at comfortable tabletop height above floor (got ${arcadePos.y})",
            arcadePos.y >= openXrAnchor.floorY + TvSkinStyle.TABLETOP_ARCADE.heightMeters * 0.5f + 0.60f,
        )

        val marioPos = StageFloorLayout.computeMarioBlockPos(openXrAnchor)
        assertTrue("Mario ? block hovers comfortably above head height", marioPos.y > openXrAnchor.headPos.y + 0.25f)

        // Case B: Detected room floor plane at y=-0.25m, user facing +X
        val floorPlane = RoomPlaneBound(
            center = Vec3(0f, -0.25f, 0f),
            normal = Vec3(0f, 1f, 0f),
            uAxis = Vec3(1f, 0f, 0f),
            vAxis = Vec3(0f, 0f, 1f),
            halfExtentU = 2.5f,
            halfExtentV = 2.5f,
        )
        val roomAnchor = StageFloorLayout.resolveAnchor(
            headPos = Vec3(0f, 1.30f, 0f),
            headForward = Vec3(1f, 0f, 0f),
            localPlanes = listOf(floorPlane),
        )
        assertTrue(roomAnchor.hasDetectedFloorPlane)
        assertEquals(-0.25f, roomAnchor.floorY, 1e-4f)
        assertEquals(-90f, roomAnchor.yawFacingUserDeg, 1e-3f)

        val (roomDockPos, roomDockYaw) = StageFloorLayout.computeDockPose(roomAnchor)
        assertEquals(-90f, roomDockYaw, 1e-3f)
        assertEquals(0.56f, roomDockPos.x, 1e-3f)
        assertTrue(roomDockPos.y > roomAnchor.floorY + 0.60f)

        val (roomTvPos, _) = StageFloorLayout.computeTvPose(roomAnchor, TvSkinStyle.CRT_29_CLASSIC)
        assertEquals(TvSkinStyle.CRT_29_CLASSIC.defaultDistanceMeters, roomTvPos.x, 1e-3f)
        assertTrue(roomTvPos.y > roomAnchor.floorY + 0.85f)
    }
}
