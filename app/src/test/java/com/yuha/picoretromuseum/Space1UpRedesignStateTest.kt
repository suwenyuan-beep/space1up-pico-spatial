package com.yuha.picoretromuseum

import android.view.KeyEvent
import com.yuha.picoretromuseum.emulator.GamepadInputMapper
import com.yuha.picoretromuseum.emulator.QuickPanelPadAction
import com.yuha.picoretromuseum.model.AmiiboCategoryKind
import com.yuha.picoretromuseum.model.ConsoleDockProfile
import com.yuha.picoretromuseum.model.DockPoseStyle
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.DockedAmiiboSelection
import com.yuha.picoretromuseum.model.ImmersiveDockState
import com.yuha.picoretromuseum.model.ImmersiveStage
import com.yuha.picoretromuseum.model.MediaKind
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignCatalogRules
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.RemovalResult
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.spatial3d.RoomBoundarySolver
import com.yuha.picoretromuseum.spatial3d.RoomPlaneBound
import com.yuha.picoretromuseum.spatial3d.ZeroGBatchHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Space1UpRedesignStateTest {

    private fun sampleGame(
        id: String,
        platform: PlatformType = PlatformType.SFC,
        isFavorite: Boolean = false,
        lastPlayedEpochMs: Long = 0L,
    ): RetroGame = RetroGame(
        id = id,
        title = "Title $id",
        englishTitle = "Title $id",
        pinyinInitials = "T",
        isPureEnglish = true,
        platform = platform,
        seriesId = "mario",
        genreId = "act",
        publisherId = "nintendo",
        releaseYear = 1990,
        description = "Sample game",
        boxColorHex = 0xFF334155,
        accentColorHex = 0xFF38BDF8,
        cartColorHex = 0xFF64748B,
        isFavorite = isFavorite,
        lastPlayedEpochMs = lastPlayedEpochMs,
    )

    @Test
    fun strictLifoRemovalOrderLocksOutOfOrderRemovals() {
        val sfcGame = sampleGame("sfc_smw", PlatformType.SFC)
        val amiibo = DockedAmiiboSelection(AmiiboCategoryKind.SERIES, "mario", "超级马力欧系列")

        var state = ImmersiveDockState()
        assertEquals(ImmersiveStage.SELECT_CONSOLE, state.stage)

        // Stage 1: Dock Console onto the left slot of the Dual-Slot Dock
        state = state.dockConsole(PlatformType.SFC)
        assertEquals(ImmersiveStage.SELECT_AMIIBO, state.stage)
        assertEquals(PlatformType.SFC, state.dockedConsole)

        // Stage 2: Dock Amiibo onto the right slot
        state = state.dockAmiibo(amiibo)
        assertEquals(ImmersiveStage.SELECT_MEDIA, state.stage)
        assertEquals(amiibo, state.dockedAmiibo)

        // Stage 3: Insert media -> plays on the docked console
        state = state.insertMedia(sfcGame)
        assertEquals(ImmersiveStage.PLAYING, state.stage)
        assertEquals(PlatformType.SFC, state.dockedConsole)
        assertEquals("sfc_smw", state.insertedGameId)

        // Out-of-order console removal while media is still inserted locks with shake
        val (_, resLockedMedia) = state.tryRemoveConsole()
        assertEquals(RemovalResult.LOCKED_SHAKE_MEDIA_STILL_INSERTED, resLockedMedia)

        // Direct Amiibo pick-up while playing immediately stops game & returns to SELECT_AMIIBO (preserving docked console)
        val (sAfterDirectAmiibo, resDirectAmiibo) = state.tryRemoveAmiibo()
        assertEquals(RemovalResult.REMOVED, resDirectAmiibo)
        assertEquals(ImmersiveStage.SELECT_AMIIBO, sAfterDirectAmiibo.stage)
        assertNull(sAfterDirectAmiibo.insertedGameId)
        assertNull(sAfterDirectAmiibo.dockedAmiibo)
        assertEquals(PlatformType.SFC, sAfterDirectAmiibo.dockedConsole)

        // Pulling out media from console returns to SELECT_MEDIA while keeping Console & Amiibo docked
        val (afterMedia, resMedia) = state.tryRemoveMedia()
        assertEquals(RemovalResult.REMOVED, resMedia)
        assertEquals(ImmersiveStage.SELECT_MEDIA, afterMedia.stage)
        assertNull(afterMedia.insertedGameId)
        assertEquals(PlatformType.SFC, afterMedia.dockedConsole)

        // Direct console removal after media is ejected immediately returns to SELECT_CONSOLE (auto-undocking Amiibo)
        val (afterDirectConsole, resDirectConsole) = afterMedia.tryRemoveConsole()
        assertEquals(RemovalResult.REMOVED, resDirectConsole)
        assertEquals(ImmersiveStage.SELECT_CONSOLE, afterDirectConsole.stage)
        assertNull(afterDirectConsole.dockedConsole)
        assertNull(afterDirectConsole.dockedAmiibo)

        // Valid step 2: Remove Amiibo -> returns to SELECT_AMIIBO (keeping Console docked)
        val (afterAmiibo, resAmiibo) = afterMedia.tryRemoveAmiibo()
        assertEquals(RemovalResult.REMOVED, resAmiibo)
        assertEquals(ImmersiveStage.SELECT_AMIIBO, afterAmiibo.stage)
        assertNull(afterAmiibo.dockedAmiibo)
        assertEquals(PlatformType.SFC, afterAmiibo.dockedConsole)

        // Valid step 3: Remove Console -> returns to SELECT_CONSOLE
        val (afterConsole, resConsole) = afterAmiibo.tryRemoveConsole()
        assertEquals(RemovalResult.REMOVED, resConsole)
        assertEquals(ImmersiveStage.SELECT_CONSOLE, afterConsole.stage)
        assertNull(afterConsole.dockedConsole)
    }

    @Test
    fun crossPlatformPoolDynamicallySpawnsConsoleAndSkipsAmiibo() {
        val gbaGame = sampleGame("gba_minish", PlatformType.GBA)
        val ps1Game = sampleGame("ps1_sotn", PlatformType.PS1)

        var state = ImmersiveDockState().enterCrossPlatformPool(AmiiboCategoryKind.FAVORITES)
        assertEquals(ImmersiveStage.CROSS_PLATFORM_POOL, state.stage)
        assertNull(state.dockedConsole)
        assertNull(state.dockedAmiibo)
        assertTrue(state.enteredViaCrossPlatformPool)

        // Grabbing GBA cart spawns GBA onto the dock while keeping Amiibo empty
        state = state.grabCrossPlatformMedia(gbaGame)
        assertEquals(PlatformType.GBA, state.dockedConsole)
        assertNull(state.dockedAmiibo)

        // Switching grip to PS1 disc swaps console dynamically to PS1
        state = state.grabCrossPlatformMedia(ps1Game)
        assertEquals(PlatformType.PS1, state.dockedConsole)
        assertNull(state.dockedAmiibo)

        // Inserting PS1 disc enters PLAYING
        state = state.insertMedia(ps1Game)
        assertEquals(ImmersiveStage.PLAYING, state.stage)
        assertEquals(PlatformType.PS1, state.dockedConsole)
        assertEquals("ps1_sotn", state.insertedGameId)
        assertNull(state.dockedAmiibo)

        // Removing media returns directly to CROSS_PLATFORM_POOL without requiring Amiibo removal
        val (afterRemoveMedia, mediaRes) = state.tryRemoveMedia()
        assertEquals(RemovalResult.REMOVED, mediaRes)
        assertEquals(ImmersiveStage.CROSS_PLATFORM_POOL, afterRemoveMedia.stage)
        assertNull(afterRemoveMedia.insertedGameId)

        // Removing console from CROSS_PLATFORM_POOL cleanly exits back to SELECT_CONSOLE
        val (afterRemoveConsole, consoleRes) = afterRemoveMedia.tryRemoveConsole()
        assertEquals(RemovalResult.REMOVED, consoleRes)
        assertEquals(ImmersiveStage.SELECT_CONSOLE, afterRemoveConsole.stage)
        assertFalse(afterRemoveConsole.enteredViaCrossPlatformPool)
        assertNull(afterRemoveConsole.dockedConsole)
    }

    @Test
    fun marioQuestionBlockBatchingVisibilityAndEmptyState() {
        var state = ImmersiveDockState(stage = ImmersiveStage.SELECT_CONSOLE, currentBatchIndex = 0)
        assertTrue(state.isMarioBlockVisible(totalBatches = 3))
        assertFalse(state.isMarioBlockEmptyBrown(totalBatches = 3))

        state = state.advanceMarioBlockBatch(totalBatches = 3)
        assertEquals(1, state.currentBatchIndex)
        state = state.advanceMarioBlockBatch(totalBatches = 3)
        assertEquals(2, state.currentBatchIndex)
        state = state.advanceMarioBlockBatch(totalBatches = 3)
        assertEquals(0, state.currentBatchIndex)

        // Single batch -> dark empty brown brick and batch index stays 0
        assertTrue(state.isMarioBlockEmptyBrown(totalBatches = 1))
        assertEquals(0, state.advanceMarioBlockBatch(totalBatches = 1).currentBatchIndex)

        // During gameplay -> Question Block hidden and does not advance
        val playingState = state.copy(stage = ImmersiveStage.PLAYING)
        assertFalse(playingState.isMarioBlockVisible(totalBatches = 3))
        assertEquals(0, playingState.advanceMarioBlockBatch(totalBatches = 3).currentBatchIndex)
    }

    @Test
    fun consoleDockProfileNormalizationCoversHomeHandheldAndMiniArcade() {
        val ps1Profile = ConsoleDockProfile.forPlatform(PlatformType.PS1)
        assertEquals(DockPoseStyle.HORIZONTAL_FLAT, ps1Profile.poseStyle)
        assertEquals(MediaKind.OPTICAL_DISC, ps1Profile.mediaKind)
        assertEquals(0f, ps1Profile.tiltPitchDeg, 0.001f)

        val gbaProfile = ConsoleDockProfile.forPlatform(PlatformType.GBA)
        assertEquals(DockPoseStyle.HANDHELD_TILTED, gbaProfile.poseStyle)
        assertEquals(MediaKind.CARTRIDGE, gbaProfile.mediaKind)
        assertEquals(68f, gbaProfile.tiltPitchDeg, 0.001f)
        assertTrue(gbaProfile.normalizedSpanMeters in 0.14f..0.17f)

        val arcadeProfile = ConsoleDockProfile.forPlatform(PlatformType.ARCADE)
        assertEquals(DockPoseStyle.MINI_ARCADE_UPRIGHT, arcadeProfile.poseStyle)
        assertEquals(MediaKind.CARTRIDGE, arcadeProfile.mediaKind)
        assertTrue(arcadeProfile.normalizedSpanMeters in 0.16f..0.18f)
    }

    @Test
    fun fiftyItemCapAndRedesignEnumsMatchLockedSpec() {
        assertEquals(50, RedesignConstants.MAX_FAVORITES)
        assertEquals(50, RedesignConstants.MAX_HISTORY)
        assertEquals(25, RedesignConstants.MAX_ZERO_G_BATCH_LIMIT)
        assertEquals(4, DockSkinStyle.entries.size)

        // New TV skins present without altering existing era defaults
        assertTrue(TvSkinStyle.entries.contains(TvSkinStyle.TABLETOP_ARCADE))
        assertTrue(TvSkinStyle.entries.contains(TvSkinStyle.BORDERLESS_2D))
        assertEquals(PlatformType.hardwareBays.size, PlatformType.chronologicalBays.size)

        // Verify 50-item favorites cap
        val fiftyFavs = (1..50).map { sampleGame("fav_$it", isFavorite = true) }
        assertFalse(RedesignCatalogRules.canAddFavorite(fiftyFavs))
        assertEquals(50, RedesignCatalogRules.capFavorites(fiftyFavs + sampleGame("fav_51", isFavorite = true)).size)

        // Verify 50-item history cap trims oldest entry when 51st game is played
        var catalog = (1..51).map { sampleGame("g_$it") }
        for (i in 1..51) {
            catalog = RedesignCatalogRules.recordPlayedAndTrimHistory(catalog, "g_$i", nowMs = i.toLong())
        }
        val cappedHistory = RedesignCatalogRules.capHistory(catalog)
        assertEquals(50, cappedHistory.size)
        assertEquals("g_51", cappedHistory.first().id)
        assertEquals("g_2", cappedHistory.last().id)
        assertEquals(0L, catalog.first { it.id == "g_1" }.lastPlayedEpochMs)
    }

    @Test
    fun roomBoundarySolverReboundsOffCalibratedWallsAndFallbackSphere() {
        val anchor = Vec3(0f, 1.0f, 0f)
        val backWall = RoomPlaneBound(
            center = Vec3(0f, 1.2f, -1.2f),
            normal = Vec3(0f, 0f, 1f),
            uAxis = Vec3(1f, 0f, 0f),
            vAxis = Vec3(0f, 1f, 0f),
            halfExtentU = 2.0f,
            halfExtentV = 1.5f,
        )
        val floor = RoomPlaneBound(
            center = Vec3(0f, 0f, 0f),
            normal = Vec3(0f, 1f, 0f),
            uAxis = Vec3(1f, 0f, 0f),
            vAxis = Vec3(0f, 0f, 1f),
            halfExtentU = 3.0f,
            halfExtentV = 3.0f,
        )

        // Impact against calibrated back wall should reflect Z velocity forward
        val (wallPos, wallVel) = RoomBoundarySolver.solveBounce(
            pos = Vec3(0.2f, 1.2f, -1.16f),
            vel = Vec3(0f, 0f, -1.0f),
            radius = 0.10f,
            anchorOrigin = anchor,
            roomPlanes = listOf(backWall, floor),
        )
        assertTrue(wallPos.z >= -1.10f - 1e-3f)
        assertTrue(wallVel.z > 0.5f)

        // Impact against floor should reflect Y velocity upward
        val (floorPos, floorVel) = RoomBoundarySolver.solveBounce(
            pos = Vec3(0f, 0.04f, -0.3f),
            vel = Vec3(0f, -0.8f, 0f),
            radius = 0.10f,
            anchorOrigin = anchor,
            roomPlanes = listOf(backWall, floor),
        )
        assertTrue(floorPos.y >= 0.10f - 1e-3f)
        assertTrue(floorVel.y > 0.4f)

        // Without room planes, 2.0m fallback sphere tethers and reflects inward
        val (spherePos, sphereVel) = RoomBoundarySolver.solveBounce(
            pos = Vec3(2.4f, 1.0f, 0f),
            vel = Vec3(1.2f, 0f, 0f),
            radius = 0.10f,
            anchorOrigin = anchor,
            roomPlanes = emptyList(),
            fallbackRadiusM = RedesignConstants.ZERO_G_FALLBACK_RADIUS_M,
        )
        assertTrue(spherePos.x <= 1.901f)
        assertTrue(sphereVel.x < -0.5f)
    }

    @Test
    fun zeroGBatchHelperStrictlyCapsAt25ModelsPerBatch() {
        val items = (1..60).map { "item_$it" }

        // Even if caller requests 100 models, hard cap clamps strictly to 25 per batch
        val (batch0, totalBatches0) = ZeroGBatchHelper.sliceBatch(items, batchIndex = 0, batchLimit = 100)
        assertEquals(25, batch0.size)
        assertEquals("item_1", batch0.first())
        assertEquals("item_25", batch0.last())
        assertEquals(3, totalBatches0)

        // Last batch holds remaining 10 models
        val (batch2, _) = ZeroGBatchHelper.sliceBatch(items, batchIndex = 2, batchLimit = 25)
        assertEquals(10, batch2.size)
        assertEquals("item_51", batch2.first())
        assertEquals("item_60", batch2.last())

        // Out-of-range batchIndex safely clamps
        val (clampedBatch, _) = ZeroGBatchHelper.sliceBatch(items, batchIndex = 99, batchLimit = 25)
        assertEquals(10, clampedBatch.size)
        assertEquals("item_51", clampedBatch.first())
    }

    @Test
    fun gamepadQuickPanelMapperRoutesNavigationAndToggleKeys() {
        val mapper = GamepadInputMapper()
        assertEquals(QuickPanelPadAction.UP, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(QuickPanelPadAction.DOWN, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(QuickPanelPadAction.LEFT, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(QuickPanelPadAction.RIGHT, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(QuickPanelPadAction.CONFIRM, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_BUTTON_A))
        assertEquals(QuickPanelPadAction.BACK, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(QuickPanelPadAction.TOGGLE_PANEL, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_BUTTON_MODE))
        assertEquals(QuickPanelPadAction.TOGGLE_PANEL, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_MENU))
        assertEquals(QuickPanelPadAction.TOGGLE_PANEL, mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_F1))
        assertNull(mapper.mapKeyCodeToQuickPanelAction(KeyEvent.KEYCODE_BUTTON_X))
    }
}
