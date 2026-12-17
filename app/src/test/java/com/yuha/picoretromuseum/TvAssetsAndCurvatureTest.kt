package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.AspectRatioMode
import com.yuha.picoretromuseum.model.ScreenCurvatureKind
import com.yuha.picoretromuseum.model.TvCurvedScreenMath
import com.yuha.picoretromuseum.model.TvSkinStyle
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAssetsAndCurvatureTest {

    private fun resolveModelsDir(): File {
        val candidates = listOf(
            File("src/main/assets/models"),
            File("app/src/main/assets/models"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate models dir from ${File("").absolutePath}")
    }

    @Test
    fun allNine3dTvSkinsHaveValidGlbAssetsAndDistinctSpecs() {
        val modelsDir = resolveModelsDir()
        val skins3d = TvSkinStyle.entries.filter { it != TvSkinStyle.BORDERLESS_2D }
        assertEquals(10, skins3d.size)

        skins3d.forEach { skin ->
            val glbName = skin.glbAssetName
            assertNotNull("Expected glbAssetName for $skin", glbName)
            val glbFile = File(modelsDir, glbName!!)
            assertTrue("Missing TV GLB: ${glbFile.path}", glbFile.isFile)
            assertTrue("TV GLB too small ($glbName): ${glbFile.length()}", glbFile.length() > 10_000L)

            val bytes = glbFile.readBytes()
            val header = ByteBuffer.wrap(bytes, 0, 20).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Invalid glTF magic in $glbName", "glTF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals("Invalid glTF version in $glbName", 2, header.getInt(4))
            assertEquals("Invalid JSON chunk in $glbName", "JSON", String(bytes, 12 + 4, 4, Charsets.US_ASCII))
        }
    }

    @Test
    fun curvedScreenEquationsMatchPhysicalCrtAndConcaveProfiles() {
        // Spherical CRT: center bulges forward (+bulge), corners drop to 0
        val crtCenter = TvCurvedScreenMath.surfaceZ(0f, 0f, ScreenCurvatureKind.SPHERICAL_CRT, 0.032f)
        val crtCorner = TvCurvedScreenMath.surfaceZ(1f, 1f, ScreenCurvatureKind.SPHERICAL_CRT, 0.032f)
        val crtEdge = TvCurvedScreenMath.surfaceZ(1f, 0f, ScreenCurvatureKind.SPHERICAL_CRT, 0.032f)
        assertEquals(0.032f, crtCenter, 1e-5f)
        assertEquals(0f, crtCorner, 1e-5f)
        assertTrue(crtEdge in 0.005f..0.025f)

        // Trinitron cylindrical: curved horizontally, flat vertically
        val triCenterTop = TvCurvedScreenMath.surfaceZ(0f, 1f, ScreenCurvatureKind.CYLINDRICAL_TRINITRON, 0.024f)
        val triCenterBot = TvCurvedScreenMath.surfaceZ(0f, -1f, ScreenCurvatureKind.CYLINDRICAL_TRINITRON, 0.024f)
        val triSide = TvCurvedScreenMath.surfaceZ(1f, 0f, ScreenCurvatureKind.CYLINDRICAL_TRINITRON, 0.024f)
        assertEquals(0.024f, triCenterTop, 1e-5f)
        assertEquals(0.024f, triCenterBot, 1e-5f)
        assertEquals(0f, triSide, 1e-5f)

        // Concave Cinema: center sits at 0, side wings curve forward (+bulge)
        val imaxCenter = TvCurvedScreenMath.surfaceZ(0f, 0f, ScreenCurvatureKind.CURVED_CONCAVE_IMAX, 0.145f)
        val imaxWing = TvCurvedScreenMath.surfaceZ(1f, 0.5f, ScreenCurvatureKind.CURVED_CONCAVE_IMAX, 0.145f)
        assertEquals(0f, imaxCenter, 1e-5f)
        assertEquals(0.145f, imaxWing, 1e-5f)

        // Flat screen always 0
        assertEquals(0f, TvCurvedScreenMath.surfaceZ(0.6f, -0.4f, ScreenCurvatureKind.FLAT, 0.05f), 1e-5f)
    }

    @Test
    fun aspectSubDomainPreservesLetterboxBoundsWithinCurvedAperture() {
        val (noSigX, noSigY) = TvCurvedScreenMath.computeActiveSubDomain(4f / 3f, 16f / 9f, AspectRatioMode.ORIGINAL, isPlayingVideo = false)
        assertEquals(1f, noSigX, 1e-5f)
        assertEquals(1f, noSigY, 1e-5f)

        // 4:3 console frame on wide 1.80x0.88 cinema display narrows X cleanly inside 0.42..1.0
        val (wideX, wideY) = TvCurvedScreenMath.computeActiveSubDomain(
            baseRatio = 1.80f / 0.88f,
            frameAspect = 4f / 3f,
            aspectMode = AspectRatioMode.RATIO_4_3,
            isPlayingVideo = true,
        )
        assertTrue(wideX in 0.55f..0.75f)
        assertEquals(1f, wideY, 1e-5f)

        // Integer scale applies uniform 0.84 factor
        val (intX, intY) = TvCurvedScreenMath.computeActiveSubDomain(4f / 3f, 4f / 3f, AspectRatioMode.INTEGER_SCALE, isPlayingVideo = true)
        assertEquals(0.84f, intX, 1e-4f)
        assertEquals(0.84f, intY, 1e-4f)
    }
}
