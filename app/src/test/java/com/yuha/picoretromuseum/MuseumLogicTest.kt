package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.SpatialPhysicsRules
import com.yuha.picoretromuseum.model.TvPlacementManager
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseumLogicTest {

    @Test
    fun sidebarNavigationOrdersMatchSpec() {
        assertEquals(
            listOf(
                LeftNavTab.SERIES,
                LeftNavTab.GENRE,
                LeftNavTab.PUBLISHER,
                LeftNavTab.ALL_GAMES,
                LeftNavTab.FAVORITES,
                LeftNavTab.RECENT,
                LeftNavTab.SETTINGS,
            ),
            LeftNavTab.homeOrder,
        )
        assertEquals(LeftNavTab.BACK, LeftNavTab.libraryOrder.first())
        assertEquals(8, LeftNavTab.libraryOrder.size)
    }

    @Test
    fun globalPlatformConstraintFiltersAllViewsIncludingSeriesGenrePublisher() {
        val gbaGames = MuseumCatalogRepository.filterGames(
            allGames = MuseumCatalogRepository.initialGames,
            platform = PlatformType.GBA,
        )
        assertTrue(gbaGames.isNotEmpty())
        assertTrue(gbaGames.all { it.platform == PlatformType.GBA })

        val ps1Series = MuseumCatalogRepository.filterSeries(
            allGames = MuseumCatalogRepository.initialGames,
            platform = PlatformType.PS1,
        )
        assertTrue(ps1Series.isNotEmpty())
        assertTrue(ps1Series.none { (series, _) -> series.id == "pokemon" })
    }

    @Test
    fun multiLetterAzAndStrictEnglishSearchRules() {
        // Chinese games match multi-letter pinyin initials (EMC -> 恶魔城：晓月圆舞曲 / 月下夜想曲)
        val emcMatches = MuseumCatalogRepository.filterGames(
            allGames = MuseumCatalogRepository.initialGames,
            platform = PlatformType.ALL,
            azBuffer = "EMC",
        )
        assertTrue(emcMatches.any { it.id == "gba_aria" })
        assertTrue(emcMatches.any { it.id == "ps1_sotn" })

        // Pure English games NEVER match multi-letter acronyms ("GS" must NOT match "Golden Sun"; "MF" must NOT match "Metroid Fusion")
        val gsMultiAz = MuseumCatalogRepository.filterGames(
            allGames = MuseumCatalogRepository.initialGames,
            platform = PlatformType.ALL,
            azBuffer = "GS",
        )
        assertFalse(gsMultiAz.any { it.id == "gba_golden_sun" })

        val mfKeyword = MuseumCatalogRepository.filterGames(
            allGames = MuseumCatalogRepository.initialGames,
            platform = PlatformType.ALL,
            keywordQuery = "MF",
        )
        assertFalse(mfKeyword.any { it.id == "gba_metroid_fusion" })

        // Pure English games match substring / full word
        val goldenMatch = MuseumCatalogRepository.filterGames(
            allGames = MuseumCatalogRepository.initialGames,
            platform = PlatformType.ALL,
            keywordQuery = "Golden",
        )
        assertTrue(goldenMatch.any { it.id == "gba_golden_sun" })
    }

    @Test
    fun paginationFixedAtEightItemsPerPage() {
        val page0 = MuseumCatalogRepository.paginate(MuseumCatalogRepository.initialGames, 0)
        assertEquals(8, page0.items.size)
        assertEquals(0, page0.currentPage)
        assertTrue(page0.totalPages >= 4)
    }

    @Test
    fun eraAdaptiveTvDistancesForceMoveClampingAndRecenter() {
        assertEquals(1.15f, TvSkinStyle.GBA_GIANT_CONSOLE.defaultDistanceMeters, 0.001f)
        assertEquals(1.15f, TvSkinStyle.TABLETOP_ARCADE.defaultDistanceMeters, 0.001f)
        assertEquals(1.35f, TvSkinStyle.CRT_29_CLASSIC.defaultDistanceMeters, 0.001f)
        assertEquals(2.10f, TvSkinStyle.MODERN_SLIM_4_3.defaultDistanceMeters, 0.001f)

        var manager = TvPlacementManager()
        manager = manager.applyForceDrag(TvSkinStyle.MODERN_SLIM_4_3, Vec3(0.4f, 0.1f, -3.0f))
        val clamped = manager.positionFor(TvSkinStyle.MODERN_SLIM_4_3)
        assertEquals(-TvPlacementManager.MAX_VIEW_DISTANCE_M, clamped.z, 0.001f)

        // Switching skins preserves Modern Slim's custom position while giving Tabletop Arcade its 1.15m default
        assertEquals(-1.15f, manager.positionFor(TvSkinStyle.TABLETOP_ARCADE).z, 0.001f)
        assertEquals(-TvPlacementManager.MAX_VIEW_DISTANCE_M, manager.positionFor(TvSkinStyle.MODERN_SLIM_4_3).z, 0.001f)

        // Recenter restores era-specific default viewing distance
        manager = manager.recenterToEraDefault(TvSkinStyle.MODERN_SLIM_4_3)
        assertEquals(-2.10f, manager.positionFor(TvSkinStyle.MODERN_SLIM_4_3).z, 0.001f)
    }

    @Test
    fun spatialCartridgePhysicsAndSchemeADockingBounds() {
        val slot = Vec3(0f, 0.86f, -0.50f)
        // <= 10cm triggers magnetic auto-insert
        assertTrue(SpatialPhysicsRules.shouldMagneticSnap(Vec3(0f, 0.94f, -0.50f), slot))
        assertFalse(SpatialPhysicsRules.shouldMagneticSnap(Vec3(0f, 1.04f, -0.50f), slot))

        // Close-range < 35cm activates 12cm grab hotspot; > 6cm upward ejects cleanly
        assertTrue(SpatialPhysicsRules.isCloseRangeHotspotActive(0.28f, isConsoleHeld = false))
        assertFalse(SpatialPhysicsRules.isCloseRangeHotspotActive(0.60f, isConsoleHeld = false))
        assertTrue(SpatialPhysicsRules.resolvePullOutRelease(0.07f))
        assertFalse(SpatialPhysicsRules.resolvePullOutRelease(0.05f))

        // Scheme A docked console coordinate sits right below TV lower bezel inside Shared volume
        val manager = TvPlacementManager()
        val tv = manager.positionFor(TvSkinStyle.CRT_29_CLASSIC)
        val docked = manager.dockedConsolePositionFor(TvSkinStyle.CRT_29_CLASSIC)
        assertTrue(docked.y < tv.y)
        assertEquals(tv.x, docked.x, 0.001f)
    }
}
