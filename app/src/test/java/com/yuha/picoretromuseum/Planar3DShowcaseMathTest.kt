package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.spatial3d.PlanarDioramaDisplaySpec
import com.yuha.picoretromuseum.spatial3d.PlanarGameMediaSpec
import com.yuha.picoretromuseum.spatial3d.PlanarGrid3DMath
import com.yuha.picoretromuseum.spatial3d.PlanarSlotRect
import com.yuha.picoretromuseum.spatial3d.computeHomeStagePlacement
import com.yuha.picoretromuseum.spatial3d.homeConsoleDisplaySpec
import com.yuha.picoretromuseum.spatial3d.homeStageAssetFile
import com.yuha.picoretromuseum.spatial3d.supportsHomeHd3D
import com.yuha.picoretromuseum.ui.planar.homePlatformThemeSpec
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Planar3DShowcaseMathTest {

    private fun resolveModelsDir(): File {
        val candidates = listOf(
            File("src/main/assets/models"),
            File("app/src/main/assets/models"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate assets/models directory from ${File("").absolutePath}")
    }

    @Test
    fun computeSlotPlacementMapsAll8CellsSymmetricallyAndHidesWhenRequested() {
        val gridW = 800f
        val gridH = 400f
        val halfW = 0.40f
        val halfH = 0.20f
        val backZ = -0.05f

        val topLeft = PlanarGrid3DMath.computeSlotPlacement(
            slot = PlanarSlotRect(0f, 0f, 200f, 200f),
            gridWidthPx = gridW,
            gridHeightPx = gridH,
            viewHalfWidthM = halfW,
            viewHalfHeightM = halfH,
            backZ = backZ,
            modelHalfExtentX = 0.095f,
            modelHalfExtentY = 0.095f,
            isEmphasized = false,
            isHidden = false,
        )
        val topRight = PlanarGrid3DMath.computeSlotPlacement(
            slot = PlanarSlotRect(600f, 0f, 200f, 200f),
            gridWidthPx = gridW,
            gridHeightPx = gridH,
            viewHalfWidthM = halfW,
            viewHalfHeightM = halfH,
            backZ = backZ,
            modelHalfExtentX = 0.095f,
            modelHalfExtentY = 0.095f,
            isEmphasized = false,
            isHidden = false,
        )
        val bottomLeft = PlanarGrid3DMath.computeSlotPlacement(
            slot = PlanarSlotRect(0f, 200f, 200f, 200f),
            gridWidthPx = gridW,
            gridHeightPx = gridH,
            viewHalfWidthM = halfW,
            viewHalfHeightM = halfH,
            backZ = backZ,
            modelHalfExtentX = 0.095f,
            modelHalfExtentY = 0.095f,
            isEmphasized = true,
            isHidden = false,
        )

        assertTrue(topLeft.visible)
        assertTrue(topLeft.x < 0f)
        assertTrue(topLeft.y > 0f)
        assertTrue(topLeft.z > backZ)

        // Left/right symmetry
        assertEquals(-topLeft.x, topRight.x, 0.0001f)
        assertEquals(topLeft.y, topRight.y, 0.0001f)
        assertEquals(topLeft.scale, topRight.scale, 0.0001f)

        // Bottom row has negative Y, emphasized card scales up 1.10x and steps forward in +Z
        assertTrue(bottomLeft.y < 0f)
        assertEquals(topLeft.scale * 1.10f, bottomLeft.scale, 0.0001f)
        assertTrue(bottomLeft.z > topLeft.z)

        // Hidden state zeroes scale and hides visibility
        val hidden = PlanarGrid3DMath.computeSlotPlacement(
            slot = PlanarSlotRect(0f, 0f, 200f, 200f),
            gridWidthPx = gridW,
            gridHeightPx = gridH,
            viewHalfWidthM = halfW,
            viewHalfHeightM = halfH,
            backZ = backZ,
            modelHalfExtentX = 0.095f,
            modelHalfExtentY = 0.095f,
            isEmphasized = true,
            isHidden = true,
        )
        assertFalse(hidden.visible)
        assertEquals(0f, hidden.scale, 0.0001f)
    }

    @Test
    fun computeDropAnimationInterpolatesFromCardToBottomSlot() {
        val start = PlanarGrid3DMath.computeSlotPlacement(
            slot = PlanarSlotRect(200f, 40f, 180f, 160f),
            gridWidthPx = 840f,
            gridHeightPx = 520f,
            viewHalfWidthM = 0.42f,
            viewHalfHeightM = 0.26f,
            backZ = -0.04f,
            modelHalfExtentX = 0.064f,
            modelHalfExtentY = 0.044f,
            isEmphasized = true,
            isHidden = false,
        )
        val targetX = 0f
        val targetY = -0.22f
        val targetZ = -0.024f

        val atZero = PlanarGrid3DMath.computeDropAnimation(start, targetX, targetY, targetZ, 0f)
        assertEquals(start.x, atZero.x, 0.0001f)
        assertEquals(start.y, atZero.y, 0.0001f)
        assertEquals(start.scale, atZero.scale, 0.0001f)

        val atMid = PlanarGrid3DMath.computeDropAnimation(start, targetX, targetY, targetZ, 0.35f)
        assertTrue(atMid.visible)
        assertTrue(atMid.z > start.z)
        assertTrue(atMid.scale > start.scale)

        val atEnd = PlanarGrid3DMath.computeDropAnimation(start, targetX, targetY, targetZ, 1f)
        assertTrue(atEnd.visible)
        assertEquals(targetX, atEnd.x, 0.0001f)
        assertEquals(targetY, atEnd.y, 0.0001f)
        assertEquals(targetZ, atEnd.z, 0.0001f)
        assertEquals(start.scale * 0.55f, atEnd.scale, 0.0001f)
    }

    @Test
    fun all80DioramaThemesHaveValidPlanarDisplaySpecs() {
        assertEquals(98, DioramaTheme.entries.size)
        DioramaTheme.entries.forEach { theme ->
            val spec = PlanarDioramaDisplaySpec.forTheme(theme)
            assertTrue("halfExtentX invalid for $theme", spec.halfExtentX > 0.05f)
            assertTrue("halfExtentY invalid for $theme", spec.halfExtentY > 0.05f)
            assertTrue("centerY invalid for $theme", spec.centerY > 0.04f)
        }
    }

    @Test
    fun allPlatformsHaveExistingGameMediaGlbAssets() {
        val modelsDir = resolveModelsDir()
        PlatformType.entries.forEach { platform ->
            val spec = PlanarGameMediaSpec.forPlatform(platform)
            val glbFile = File(modelsDir, spec.glbAsset)
            assertTrue("Missing game media GLB for $platform: ${glbFile.absolutePath}", glbFile.isFile)
            assertTrue(spec.halfExtentX > 0.01f && spec.halfExtentY > 0.01f)
            assertTrue(spec.labelW > 0.01f && spec.labelH > 0.01f)
        }
    }

    @Test
    fun allChronologicalHomeBaysSupport3DConsoleShowcase() {
        val modelsDir = resolveModelsDir()
        PlatformType.chronologicalBays.forEach { platform ->
            assertTrue("Home 3D showcase should support $platform", supportsHomeHd3D(platform))
            val consoleFile = File(modelsDir, "${platform.name.lowercase()}.glb")
            assertTrue("Missing home console GLB: ${consoleFile.absolutePath}", consoleFile.isFile)
            val stageFileName = homeStageAssetFile(platform)
            assertTrue("Missing home stage filename mapping for $platform", stageFileName != null)
            val stageFile = File(modelsDir, stageFileName!!)
            assertTrue(
                "Missing home 3D stage GLB (${stageFile.absolutePath}) or file too small",
                stageFile.isFile && stageFile.length() > 5_000L,
            )
        }
    }

    @Test
    fun hitTestSlotKeyResolvesAll8CellsAndRejectsOutOfBounds() {
        val rects = buildMap {
            for (row in 0..1) {
                for (col in 0..3) {
                    put(
                        "cell_${row}_$col",
                        PlanarSlotRect(
                            leftPx = col * 200f + 10f,
                            topPx = row * 200f + 10f,
                            widthPx = 180f,
                            heightPx = 180f,
                        ),
                    )
                }
            }
        }
        for (row in 0..1) {
            for (col in 0..3) {
                val centerX = col * 200f + 100f
                val centerY = row * 200f + 100f
                assertEquals("cell_${row}_$col", PlanarGrid3DMath.hitTestSlotKey(centerX, centerY, rects))
            }
        }
        // Gap between cells or outside grid returns null
        assertEquals(null, PlanarGrid3DMath.hitTestSlotKey(195f, 100f, rects))
        assertEquals(null, PlanarGrid3DMath.hitTestSlotKey(-5f, 100f, rects))
        assertEquals(null, PlanarGrid3DMath.hitTestSlotKey(100f, 450f, rects))
    }

    @Test
    fun homeStagePlacementClearsPanelPlaneForAllChronologicalBays() {
        val halfW = 0.36f
        val halfH = 0.20f
        val backZ = -0.05f
        PlatformType.chronologicalBays.forEach { platform ->
            val placement = computeHomeStagePlacement(
                platform = platform,
                halfW = halfW,
                halfH = halfH,
                backZ = backZ,
                hasStage = true,
            )
            assertTrue("Expected positive fitScale > 0.5 for $platform, got ${placement.fitScale}", placement.fitScale > 0.5f)
            assertTrue("Expected stage shifted forward of panel plane for $platform", placement.zMeters > backZ + 0.045f)
            assertTrue(
                "Expected rear clearance >= 1.9 cm in front of panel plane for $platform, got ${placement.rearClearanceMeters}",
                placement.rearClearanceMeters >= 0.019f,
            )
        }
    }

    @Test
    fun allChronologicalHomePlatformsHaveDistinctThemeAndHardwareSpecs() {
        PlatformType.chronologicalBays.forEach { platform ->
            val theme = homePlatformThemeSpec(platform)
            assertTrue("eraCode should not be blank for $platform", theme.eraCode.isNotBlank())
            assertTrue("eraTagline should not be blank for $platform", theme.eraTagline.isNotBlank())
            assertTrue("pillFillColors should have >=2 stops for $platform", theme.pillFillColors.size >= 2)
            assertTrue("pillBorderColors should have >=2 stops for $platform", theme.pillBorderColors.size >= 2)
            assertTrue("badgeDots should not be empty for $platform", theme.badgeDots.isNotEmpty())
            assertEquals("hardwareSpecs should have 4 rows for $platform", 4, theme.hardwareSpecs.size)
            theme.hardwareSpecs.forEach { row ->
                assertTrue("spec label blank for $platform", row.label.isNotBlank())
                assertTrue("spec value blank for $platform", row.value.isNotBlank())
            }
        }
    }

    @Test
    fun allChronologicalHomeConsolesMountVerticallyFlushAgainstWall() {
        val tabletopPlatforms = setOf(
            PlatformType.FC,
            PlatformType.MD,
            PlatformType.SFC,
            PlatformType.PS1,
        )
        val uprightPlatforms = setOf(
            PlatformType.ARCADE,
            PlatformType.GBC,
            PlatformType.GBA,
        )
        PlatformType.chronologicalBays.forEach { platform ->
            val spec = homeConsoleDisplaySpec(platform)
            assertEquals("Wall showcase basePitchDeg must be 0 for $platform", 0f, spec.basePitchDeg)
            assertEquals("Wall showcase baseYawDeg must be 0 for $platform", 0f, spec.baseYawDeg)
            when (platform) {
                in tabletopPlatforms -> {
                    assertEquals("Tabletop console $platform must pitch 90deg upright", 90f, spec.consoleMountPitchDeg)
                    assertEquals("Tabletop console $platform offsetZ must sit flush at 0", 0f, spec.consoleMountOffsetZ)
                }
                in uprightPlatforms -> {
                    assertEquals("Upright console $platform must stay at 0deg mount pitch", 0f, spec.consoleMountPitchDeg)
                    assertTrue("Upright console $platform must center vertically", spec.consoleMountOffsetY < 0f)
                    assertTrue("Upright console $platform back face must sit flush at Z=0", spec.consoleMountOffsetZ > 0f)
                }
                else -> error("Unexpected chronological bay platform: $platform")
            }
        }
    }
}
