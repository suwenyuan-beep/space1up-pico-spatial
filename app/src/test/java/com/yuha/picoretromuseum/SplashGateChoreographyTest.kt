package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.spatial3d.ConsolePhysicalScale
import com.yuha.picoretromuseum.spatial3d.RoomPlaneBound
import com.yuha.picoretromuseum.spatial3d.SplashGateMath
import com.yuha.picoretromuseum.spatial3d.StageFloorAnchor
import com.yuha.picoretromuseum.spatial3d.StageFloorLayout
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashGateChoreographyTest {

    private fun resolveModelsDir(): File {
        val candidates = listOf(
            File("src/main/assets/models"),
            File("app/src/main/assets/models"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate models dir from ${File("").absolutePath}")
    }

    @Test
    fun allNineSplashGateAndPropGlbAssetsExistAndHaveValidGlTFHeaders() {
        val modelsDir = resolveModelsDir()
        val required = listOf(
            "splash_gate_frame.glb",
            "splash_gate_door_left.glb",
            "splash_gate_door_right.glb",
            "prop_retro_coin.glb",
            "prop_retro_ring.glb",
            "prop_retro_star.glb",
            "prop_retro_mushroom_1up.glb",
            "prop_retro_heart.glb",
            "prop_retro_capsule.glb",
            "guide_arrow_gold.glb",
        )
        required.forEach { name ->
            val f = File(modelsDir, name)
            assertTrue("Missing asset GLB: ${f.path}", f.isFile)
            assertTrue("Empty or too small asset GLB: $name (${f.length()})", f.length() > 8_000L)
            val bytes = f.readBytes()
            val header = ByteBuffer.wrap(bytes, 0, 20).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Invalid glTF magic in $name", "glTF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals("Invalid glTF version in $name", 2, header.getInt(4))
            assertEquals("Invalid JSON chunk in $name", "JSON", String(bytes, 16, 4, Charsets.US_ASCII))
            val jsonLen = header.getInt(12)
            val jsonText = String(bytes, 20, jsonLen, Charsets.UTF_8)
            assertFalse(
                "Invalid negative texCoord in $name (PICO glTF parser requires uint)",
                Regex("\"texCoord\"\\s*:\\s*-").containsMatchIn(jsonText),
            )
        }
    }

    @Test
    fun doorHingeAnglesSwingSymmetricallyInwardFromClosedTo84Deg() {
        val (l0, r0) = SplashGateMath.computeDoorAnglesDeg(0f)
        assertEquals(0f, l0, 1e-4f)
        assertEquals(0f, r0, 1e-4f)

        val (lMid, rMid) = SplashGateMath.computeDoorAnglesDeg(0.40f)
        assertTrue("Expected left door opening positive (+Y yaw inward): $lMid", lMid > 45f)
        assertEquals(-lMid, rMid, 1e-4f)

        val (lEnd, rEnd) = SplashGateMath.computeDoorAnglesDeg(SplashGateMath.DOOR_SWING_DURATION_SEC)
        assertEquals(84f, lEnd, 1e-3f)
        assertEquals(-84f, rEnd, 1e-3f)
    }

    @Test
    fun entranceSequenceOpensGroundRiftRisesGateAndPowerFlickersNeon() {
        val t0 = SplashGateMath.computeEntranceTransform(0.05f)
        assertFalse(t0.visible)
        assertFalse(t0.done)
        assertTrue(t0.groundRiftAlpha > 0f)

        val tRise = SplashGateMath.computeEntranceTransform(0.42f)
        assertTrue(tRise.visible)
        assertTrue(tRise.scaleY in 0.25f..1.25f)

        val tEnd = SplashGateMath.computeEntranceTransform(SplashGateMath.ENTRANCE_DURATION_SEC)
        assertTrue(tEnd.done)
        assertEquals(0f, tEnd.offsetY, 1e-4f)
        assertEquals(1f, tEnd.scaleY, 1e-3f)
    }

    @Test
    fun idleEffectAlternatesMarqueeBulbsAndPulsesDoorSeamAndBladeHalo() {
        val idleA = SplashGateMath.computeIdleEffect(0.15f)
        val idleB = SplashGateMath.computeIdleEffect(0.55f)
        assertTrue("Even and odd marquee bulbs should alternate cleanly", idleA.evenBulbAlpha != idleA.oddBulbAlpha)
        assertTrue("Alternating phase flips over half-period", idleA.evenBulbAlpha != idleB.evenBulbAlpha)
        assertTrue(idleA.seamGlowAlpha in 0.20f..0.60f)
        assertTrue(idleA.bladeHaloAlpha in 0.30f..0.75f)
    }

    @Test
    fun crtCollapseAnd2DDirectoryExitEnvelopesCompleteCleanly() {
        assertEquals(0f, SplashGateMath.computePortalGlowIntensity(0f), 1e-4f)
        assertEquals(1f, SplashGateMath.computePortalGlowIntensity(0.9f), 1e-4f)
        assertEquals(0f, SplashGateMath.computePortalGlowIntensity(2.40f), 1e-4f)

        val preCrt = SplashGateMath.computeCrtExitTransform(1.20f)
        assertTrue(preCrt.gateVisible)
        assertFalse(preCrt.beamVisible)
        assertEquals(1f, preCrt.scaleX, 1e-4f)

        val pinchCrt = SplashGateMath.computeCrtExitTransform(2.12f)
        assertTrue(pinchCrt.gateVisible)
        assertTrue(pinchCrt.beamVisible)
        assertTrue("Horizontal scale pinches toward center beam", pinchCrt.scaleX < 0.40f)
        assertTrue("Gate retreats slightly during CRT pinch", pinchCrt.retreatDistM > 0.20f)

        val starPhase = SplashGateMath.computeCrtExitTransform(2.42f)
        assertFalse(starPhase.gateVisible)
        assertTrue(starPhase.starVisible)
        assertTrue(starPhase.starScale > 0.2f)

        val crtDone = SplashGateMath.computeCrtExitTransform(SplashGateMath.FLYOUT_TOTAL_DURATION_SEC)
        assertTrue(crtDone.done)
        assertFalse(crtDone.gateVisible)

        val exit2dMid = SplashGateMath.computeExitTo2DTransform(0.21f)
        assertFalse(exit2dMid.done)
        assertTrue(exit2dMid.offsetRightM > 0.2f)
        assertTrue(exit2dMid.scale in 0.1f..0.9f)

        val exit2dDone = SplashGateMath.computeExitTo2DTransform(SplashGateMath.EXIT_TO_2D_DURATION_SEC)
        assertTrue(exit2dDone.done)
    }

    @Test
    fun bezierFlyoutArcStartsAtPortalAndLandsAtExactTarget() {
        val start = Vec3(0f, 0.9f, -2.15f)
        val target = Vec3(0.45f, 1.15f, -0.85f)
        val p0 = SplashGateMath.sampleFlyoutArc(start, target, arcLiftY = 0.25f, arcSideOffset = Vec3(0.2f, 0f, 0f), progress01 = 0f)
        val pMid = SplashGateMath.sampleFlyoutArc(start, target, arcLiftY = 0.25f, arcSideOffset = Vec3(0.2f, 0f, 0f), progress01 = 0.5f)
        val p1 = SplashGateMath.sampleFlyoutArc(start, target, arcLiftY = 0.25f, arcSideOffset = Vec3(0.2f, 0f, 0f), progress01 = 1f)

        assertEquals(start.x, p0.x, 1e-4f)
        assertEquals(start.y, p0.y, 1e-4f)
        assertEquals(start.z, p0.z, 1e-4f)
        assertTrue("Mid-arc should lift above linear midpoint", pMid.y > target.y)
        assertEquals(target.x, p1.x, 1e-4f)
        assertEquals(target.y, p1.y, 1e-4f)
        assertEquals(target.z, p1.z, 1e-4f)
    }

    @Test
    fun flyoutGamePropsBurstStaggeredOutwardAndFadeBeforeGateEnd() {
        val anchor = StageFloorAnchor()
        val (gatePos, yaw) = SplashGateMath.computeGatePose(anchor)
        assertEquals(0f, gatePos.y, 1e-4f)
        assertEquals(-SplashGateMath.GATE_DISTANCE_METERS, gatePos.z, 1e-4f)
        assertEquals(0f, yaw, 1e-4f)

        val portalOrigin = Vec3(gatePos.x, gatePos.y + 0.92f, gatePos.z)
        val early = SplashGateMath.computePropFlyoutPose(13, 14, 0.10f, portalOrigin, anchor.forwardXZ, anchor.rightXZ)
        assertFalse(early.visible)

        val mid = SplashGateMath.computePropFlyoutPose(4, 14, 1.20f, portalOrigin, anchor.forwardXZ, anchor.rightXZ)
        assertTrue(mid.visible)
        assertTrue("Props must move outward toward user (+Z from -2.15)", mid.pos.z > portalOrigin.z + 0.35f)
        assertTrue(mid.scale > 0.4f)

        val finished = SplashGateMath.computePropFlyoutPose(4, 14, 2.45f, portalOrigin, anchor.forwardXZ, anchor.rightXZ)
        assertFalse(finished.visible)
    }

    @Test
    fun consolePhysicalScaleEnforcesRealSizeHomeConsolesAndEnlargedHandhelds() {
        assertTrue(ConsolePhysicalScale.forPlatform(PlatformType.FC) >= 1.50f)
        assertTrue(ConsolePhysicalScale.forPlatform(PlatformType.SFC) >= 1.50f)
        assertTrue(ConsolePhysicalScale.forPlatform(PlatformType.MD) >= 1.70f)
        assertTrue(ConsolePhysicalScale.forPlatform(PlatformType.PS1) >= 1.65f)
        assertTrue(ConsolePhysicalScale.forPlatform(PlatformType.ARCADE) >= 1.40f)
        assertTrue("GBC should be enlarged to match home consoles", ConsolePhysicalScale.forPlatform(PlatformType.GBC) >= 1.65f)
        assertTrue("GBA should be enlarged to match home consoles", ConsolePhysicalScale.forPlatform(PlatformType.GBA) >= 1.90f)

        val mdSpec = ConsolePhysicalScale.specForPlatform(PlatformType.MD)
        val gbaSpec = ConsolePhysicalScale.specForPlatform(PlatformType.GBA)
        assertEquals(ConsolePhysicalScale.forPlatform(PlatformType.MD), mdSpec.visualScale, 1e-4f)
        assertTrue("Scaled GBA width should be comparable to home consoles (>= 0.24m)", gbaSpec.rawHalfW * 2f * gbaSpec.visualScale >= 0.24f)
    }

    @Test
    fun stageFloorAndEnvironmentAnchorToUserPositionAndRealFloorInsteadOfOrigin() {
        val tablePlane = RoomPlaneBound(
            center = Vec3(1.6f, 0.78f, -0.9f),
            normal = Vec3(0f, 1f, 0f),
            uAxis = Vec3(1f, 0f, 0f),
            vAxis = Vec3(0f, 0f, 1f),
            halfExtentU = 0.8f,
            halfExtentV = 0.5f,
        )
        val anchorWithTableOnly = StageFloorLayout.resolveAnchor(
            headPos = Vec3(1.6f, 1.65f, -0.9f),
            headForward = Vec3(1f, 0f, 0f),
            localPlanes = listOf(tablePlane),
        )
        assertFalse("High desk/table plane at y=0.78 must NOT be mistaken for floor", anchorWithTableOnly.hasDetectedFloorPlane)
        assertEquals("Calibrated physical floor defaults to y=0.0", 0f, anchorWithTableOnly.floorY, 1e-4f)
        assertEquals(-90f, anchorWithTableOnly.yawFacingUserDeg, 1e-3f)

        val realFloorPlane = tablePlane.copy(center = Vec3(1.6f, -0.04f, -0.9f))
        val anchorWithFloor = StageFloorLayout.resolveAnchor(
            headPos = Vec3(1.6f, 1.65f, -0.9f),
            headForward = Vec3(1f, 0f, 0f),
            localPlanes = listOf(tablePlane, realFloorPlane),
        )
        assertTrue(anchorWithFloor.hasDetectedFloorPlane)
        assertEquals(-0.04f, anchorWithFloor.floorY, 1e-4f)

        val (gatePos, gateYaw) = SplashGateMath.computeGatePose(anchorWithFloor)
        assertEquals(1.6f + SplashGateMath.GATE_DISTANCE_METERS, gatePos.x, 1e-4f)
        assertEquals(-0.04f, gatePos.y, 1e-4f)
        assertEquals(-0.9f, gatePos.z, 1e-4f)
        assertEquals(-90f, gateYaw, 1e-3f)

        // Guard against unpopulated (0, 0, 0) headPos ever plunging floorY or TV below the real floor
        val zeroHeadAnchor = StageFloorLayout.resolveAnchor(
            headPos = Vec3(0f, 0f, 0f),
            headForward = Vec3(0f, 0f, -1f),
            localPlanes = emptyList(),
        )
        assertEquals("Floor must stay at calibrated 0.0 even when headPos is (0,0,0)", 0f, zeroHeadAnchor.floorY, 1e-4f)
        com.yuha.picoretromuseum.model.TvSkinStyle.entries
            .filter { it != com.yuha.picoretromuseum.model.TvSkinStyle.BORDERLESS_2D }
            .forEach { skin ->
                val (tvPos, _) = StageFloorLayout.computeTvPose(zeroHeadAnchor, skin)
                val tvBottom = tvPos.y - skin.heightMeters * 0.5f
                assertTrue("TV ${skin.name} bottom ($tvBottom) must stay cleanly above floorY=0", tvBottom >= 0.40f)
            }
        val (dockPos, _) = StageFloorLayout.computeDockPose(zeroHeadAnchor)
        assertTrue("Dock must stay comfortably above floor", dockPos.y >= 0.70f)
    }

    @Test
    fun newTvAndConsoleDockGlbsExistAndHandheldScreensAndVolumetricScalingAreCalibrated() {
        val modelsDir = resolveModelsDir()
        val newGlbs = listOf(
            "tv_crt_29.glb",
            "tv_switch_43.glb",
            "dock_fc.glb",
            "dock_sfc.glb",
            "dock_gbc.glb",
            "dock_ps2.glb",
        )
        newGlbs.forEach { name ->
            val f = File(modelsDir, name)
            assertTrue("Missing GLB: ${f.path}", f.isFile)
            assertTrue("GLB too small: $name", f.length() > 16_000L)
            val bytes = f.readBytes()
            val header = ByteBuffer.wrap(bytes, 0, 20).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("glTF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals(2, header.getInt(4))
            val jsonLen = header.getInt(12)
            val jsonText = String(bytes, 20, jsonLen, Charsets.UTF_8)
            assertFalse("Negative texCoord in $name", Regex("\"texCoord\"\\s*:\\s*-").containsMatchIn(jsonText))
        }

        // GBC screen must be 100% centered (offsetX == 0f) and GBA flush in front of lens
        val gbc = com.yuha.picoretromuseum.model.TvSkinStyle.GBC_GIANT_CONSOLE.screenSpec
        assertEquals("GBC screen must be horizontally centered", 0f, gbc.offsetX, 1e-4f)
        assertTrue("GBC screen must sit in front of black lens bezel (0.0474)", gbc.baseZ > 0.0474f)
        val gba = com.yuha.picoretromuseum.model.TvSkinStyle.GBA_GIANT_CONSOLE.screenSpec
        assertEquals(0f, gba.offsetX, 1e-4f)
        assertTrue("GBA screen must sit flush in front of lens bezel (0.0505)", gba.baseZ > 0.0505f)

        // Imported Neon Switch TV screen must match real handheld widescreen aspect (~16:10..16:9)
        val sw = com.yuha.picoretromuseum.model.TvSkinStyle.SWITCH_4_3.screenSpec
        assertTrue(
            "Switch screen aspect ratio out of widescreen range: ${sw.widthMeters / sw.heightMeters}",
            (sw.widthMeters / sw.heightMeters) in 1.55f..1.85f,
        )

        // Volumetric container fit must scale proportionally (等比放大) across all 3D display types
        listOf(
            com.yuha.picoretromuseum.model.TvSkinStyle.CRT_29_CLASSIC,
            com.yuha.picoretromuseum.model.TvSkinStyle.SWITCH_4_3,
            com.yuha.picoretromuseum.model.TvSkinStyle.GBC_GIANT_CONSOLE,
            com.yuha.picoretromuseum.model.TvSkinStyle.GBA_GIANT_CONSOLE,
            com.yuha.picoretromuseum.model.TvSkinStyle.TABLETOP_ARCADE,
        ).forEach { skin ->
            val (w1, h1, d1) = skin.volumetricContainerSizeMeters(1.0f)
            val (w2, h2, d2) = skin.volumetricContainerSizeMeters(1.5f)
            val s1 = com.yuha.picoretromuseum.spatial3d.VolumetricTvFitMath.computeUniformFitScale(skin, w1, h1, d1)
            val s2 = com.yuha.picoretromuseum.spatial3d.VolumetricTvFitMath.computeUniformFitScale(skin, w2, h2, d2)
            assertEquals("Volumetric fit must scale proportionally for ${skin.name}", s1 * 1.5f, s2, 1e-2f)
        }
    }
}
