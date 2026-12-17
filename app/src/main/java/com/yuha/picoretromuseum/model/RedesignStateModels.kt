package com.yuha.picoretromuseum.model

/** Customizable Console Dock industrial-design skins (real 3D console-themed GLB pedestals). */
enum class DockSkinStyle(
    val displayName: String,
    val glbAssetName: String,
) {
    ORBITAL_RING("FC 红白机基座", "dock_fc.glb"),
    RETRO_HIFI_WALNUT("SFC 超任基座", "dock_sfc.glb"),
    FAMICOM_TECH("GBC 原子紫基座", "dock_gbc.glb"),
    CRYSTAL_PCB_GLASS("PS2 经典黑基座", "dock_ps2.glb"),
}

enum class MediaKind {
    CARTRIDGE,
    OPTICAL_DISC,
}

enum class DockPoseStyle {
    HORIZONTAL_FLAT,
    HANDHELD_TILTED,
    MINI_ARCADE_UPRIGHT,
}

/**
 * Per-platform normalization rules ensuring any console, handheld, or desktop mini arcade
 * fits cleanly onto the open-deck Console Dock without clipping or excessive empty space.
 */
data class ConsoleDockProfile(
    val platform: PlatformType,
    val poseStyle: DockPoseStyle,
    val mediaKind: MediaKind,
    val normalizedSpanMeters: Float,
    val tiltPitchDeg: Float,
    val mediaSlotAnchor: Vec3,
    val mediaInsertAxis: Vec3,
) {
    companion object {
        fun forPlatform(platform: PlatformType): ConsoleDockProfile = when (platform) {
            PlatformType.PS1 -> ConsoleDockProfile(
                platform = platform,
                poseStyle = DockPoseStyle.HORIZONTAL_FLAT,
                mediaKind = MediaKind.OPTICAL_DISC,
                normalizedSpanMeters = 0.22f,
                tiltPitchDeg = 0f,
                mediaSlotAnchor = Vec3(0f, 0.045f, 0f),
                mediaInsertAxis = Vec3(0f, -1f, 0f),
            )
            PlatformType.GB, PlatformType.GBC, PlatformType.GBA -> ConsoleDockProfile(
                platform = platform,
                poseStyle = DockPoseStyle.HANDHELD_TILTED,
                mediaKind = MediaKind.CARTRIDGE,
                normalizedSpanMeters = 0.16f,
                tiltPitchDeg = 68f,
                mediaSlotAnchor = Vec3(0f, 0.065f, -0.025f),
                mediaInsertAxis = Vec3(0f, -0.92f, 0.39f),
            )
            PlatformType.ARCADE -> ConsoleDockProfile(
                platform = platform,
                poseStyle = DockPoseStyle.MINI_ARCADE_UPRIGHT,
                mediaKind = MediaKind.CARTRIDGE,
                normalizedSpanMeters = 0.17f,
                tiltPitchDeg = 0f,
                mediaSlotAnchor = Vec3(0f, 0.145f, -0.045f),
                mediaInsertAxis = Vec3(0f, -1f, 0f),
            )
            PlatformType.FC, PlatformType.SFC, PlatformType.MD, PlatformType.N64, PlatformType.ALL -> ConsoleDockProfile(
                platform = platform,
                poseStyle = DockPoseStyle.HORIZONTAL_FLAT,
                mediaKind = MediaKind.CARTRIDGE,
                normalizedSpanMeters = 0.22f,
                tiltPitchDeg = 0f,
                mediaSlotAnchor = Vec3(0f, 0.055f, -0.01f),
                mediaInsertAxis = Vec3(0f, -1f, 0f),
            )
        }
    }
}

enum class ImmersiveStage {
    SELECT_CONSOLE,
    SELECT_AMIIBO,
    SELECT_MEDIA,
    PLAYING,
    CROSS_PLATFORM_POOL,
    CARTRIDGE_GALAXY,
}

enum class AmiiboCategoryKind {
    SERIES,
    GENRE,
    PUBLISHER,
    FAVORITES,
    RECENT,
    ALL_GAMES_RESERVED,
}

data class DockedAmiiboSelection(
    val kind: AmiiboCategoryKind,
    val id: String,
    val label: String,
    val dioramaTheme: DioramaTheme? = null,
)

enum class RemovalResult {
    REMOVED,
    LOCKED_SHAKE_MEDIA_STILL_INSERTED,
    LOCKED_SHAKE_AMIIBO_STILL_INSERTED,
    NOTHING_TO_REMOVE,
}

enum class WindowNavLevel {
    HOME_TIMELINE,
    CATEGORY_AMIIBO,
    GAME_DETAIL,
    FAVORITES_LIST,
    HISTORY_LIST,
    PLAYING_2D,
    SETTINGS,
}

enum class Window2DLeftTab {
    PLATFORMS,
    FAVORITES,
    HISTORY,
}

object RedesignConstants {
    const val MAX_FAVORITES = 50
    const val MAX_HISTORY = 50
    const val MAX_ZERO_G_BATCH_LIMIT = 25
    const val GALLERY_UNIVERSE_BATCH_LIMIT = 50
    const val ZERO_G_FALLBACK_RADIUS_M = 6.0f
    const val MAGNETIC_PREVIEW_MIN_M = 0.15f
    const val MAGNETIC_PREVIEW_MAX_M = 0.20f
    const val MARIO_BLOCK_HEADBUTT_COOLDOWN_MS = 800L
}

/** Shared pure-Kotlin 50-item capping and recording rules for Favorites and Play History. */
object RedesignCatalogRules {
    fun canAddFavorite(games: List<RetroGame>): Boolean =
        games.count { it.isFavorite } < RedesignConstants.MAX_FAVORITES

    fun capFavorites(games: List<RetroGame>): List<RetroGame> =
        games.filter { it.isFavorite }.take(RedesignConstants.MAX_FAVORITES)

    fun capHistory(games: List<RetroGame>): List<RetroGame> =
        games.filter { it.lastPlayedEpochMs > 0L }
            .sortedByDescending { it.lastPlayedEpochMs }
            .take(RedesignConstants.MAX_HISTORY)

    fun recordPlayedAndTrimHistory(
        games: List<RetroGame>,
        gameId: String,
        nowMs: Long,
    ): List<RetroGame> {
        val maxPrev = games.maxOfOrNull { it.lastPlayedEpochMs } ?: 0L
        val stamp = maxOf(nowMs, maxPrev + 1L)
        val updated = games.map { if (it.id == gameId) it.copy(lastPlayedEpochMs = stamp) else it }
        val keptIds = capHistory(updated).map { it.id }.toHashSet()
        return updated.map { g ->
            if (g.lastPlayedEpochMs > 0L && g.id !in keptIds) g.copy(lastPlayedEpochMs = 0L) else g
        }
    }
}

/**
 * Pure immutable state machine governing the Space 1UP Immersive 4-stage LIFO dock,
 * Favorites/History cross-platform dynamic console spawning, and Mario ? Block batching.
 */
data class ImmersiveDockState(
    val stage: ImmersiveStage = ImmersiveStage.SELECT_CONSOLE,
    val dockedConsole: PlatformType? = null,
    val dockedAmiibo: DockedAmiiboSelection? = null,
    val insertedGameId: String? = null,
    val enteredViaCrossPlatformPool: Boolean = false,
    val crossPlatformKind: AmiiboCategoryKind? = null,
    val currentBatchIndex: Int = 0,
    val savedAmiiboBatchIndex: Int = 0,
    val savedMediaBatchIndex: Int = 0,
    val galaxyShuffleSeed: Long = 0L,
) {
    fun dockConsole(platform: PlatformType): ImmersiveDockState {
        if (platform == PlatformType.ALL) return this
        return copy(
            stage = ImmersiveStage.SELECT_AMIIBO,
            dockedConsole = platform,
            dockedAmiibo = null,
            insertedGameId = null,
            enteredViaCrossPlatformPool = false,
            crossPlatformKind = null,
            currentBatchIndex = 0,
            savedAmiiboBatchIndex = 0,
            savedMediaBatchIndex = 0,
        )
    }

    fun dockAmiibo(amiibo: DockedAmiiboSelection): ImmersiveDockState {
        val nextSavedAmiiboPage = if (stage == ImmersiveStage.SELECT_AMIIBO) currentBatchIndex else savedAmiiboBatchIndex
        if (amiibo.kind == AmiiboCategoryKind.ALL_GAMES_RESERVED && amiibo.id == "galaxy_universe") {
            return copy(
                stage = ImmersiveStage.CARTRIDGE_GALAXY,
                dockedAmiibo = amiibo,
                insertedGameId = null,
                enteredViaCrossPlatformPool = false,
                crossPlatformKind = null,
                currentBatchIndex = 0,
                savedAmiiboBatchIndex = nextSavedAmiiboPage,
                savedMediaBatchIndex = 0,
                galaxyShuffleSeed = System.currentTimeMillis(),
            )
        }
        return copy(
            stage = ImmersiveStage.SELECT_MEDIA,
            dockedAmiibo = amiibo,
            insertedGameId = null,
            enteredViaCrossPlatformPool = false,
            crossPlatformKind = null,
            currentBatchIndex = 0,
            savedAmiiboBatchIndex = nextSavedAmiiboPage,
            savedMediaBatchIndex = 0,
        )
    }

    fun exitCartridgeGalaxy(): ImmersiveDockState {
        if (stage != ImmersiveStage.CARTRIDGE_GALAXY) return this
        return if (dockedConsole != null) {
            copy(
                stage = ImmersiveStage.SELECT_AMIIBO,
                dockedAmiibo = null,
                insertedGameId = null,
                currentBatchIndex = savedAmiiboBatchIndex,
            )
        } else {
            copy(
                stage = ImmersiveStage.SELECT_CONSOLE,
                dockedAmiibo = null,
                insertedGameId = null,
                currentBatchIndex = 0,
            )
        }
    }

    fun insertMedia(game: RetroGame): ImmersiveDockState {
        val nextSavedMediaPage = if (stage == ImmersiveStage.SELECT_MEDIA || stage == ImmersiveStage.CROSS_PLATFORM_POOL) {
            currentBatchIndex
        } else {
            savedMediaBatchIndex
        }
        if (stage == ImmersiveStage.CROSS_PLATFORM_POOL || enteredViaCrossPlatformPool) {
            return copy(
                stage = ImmersiveStage.PLAYING,
                dockedConsole = game.platform,
                dockedAmiibo = null,
                insertedGameId = game.id,
                enteredViaCrossPlatformPool = true,
                savedMediaBatchIndex = nextSavedMediaPage,
            )
        }
        if (dockedAmiibo == null) return this
        return copy(
            stage = ImmersiveStage.PLAYING,
            dockedConsole = game.platform,
            insertedGameId = game.id,
            savedMediaBatchIndex = nextSavedMediaPage,
        )
    }

    fun grabCrossPlatformMedia(game: RetroGame): ImmersiveDockState {
        if (stage != ImmersiveStage.CROSS_PLATFORM_POOL && !enteredViaCrossPlatformPool && stage != ImmersiveStage.SELECT_MEDIA) {
            return this
        }
        return copy(
            dockedConsole = game.platform,
        )
    }

    fun tryRemoveMedia(): Pair<ImmersiveDockState, RemovalResult> {
        if (insertedGameId == null) return this to RemovalResult.NOTHING_TO_REMOVE
        return if (enteredViaCrossPlatformPool) {
            copy(
                stage = ImmersiveStage.CROSS_PLATFORM_POOL,
                dockedConsole = null,
                insertedGameId = null,
                dockedAmiibo = null,
                currentBatchIndex = savedMediaBatchIndex,
            ) to RemovalResult.REMOVED
        } else {
            copy(
                stage = ImmersiveStage.SELECT_MEDIA,
                insertedGameId = null,
                currentBatchIndex = savedMediaBatchIndex,
            ) to RemovalResult.REMOVED
        }
    }

    fun tryRemoveAmiibo(): Pair<ImmersiveDockState, RemovalResult> {
        if (dockedAmiibo == null && insertedGameId == null) return this to RemovalResult.NOTHING_TO_REMOVE
        return copy(
            stage = ImmersiveStage.SELECT_AMIIBO,
            dockedAmiibo = null,
            insertedGameId = null,
            enteredViaCrossPlatformPool = false,
            crossPlatformKind = null,
            currentBatchIndex = savedAmiiboBatchIndex,
            savedMediaBatchIndex = 0,
        ) to RemovalResult.REMOVED
    }

    fun tryRemoveConsole(): Pair<ImmersiveDockState, RemovalResult> {
        if (insertedGameId != null) return this to RemovalResult.LOCKED_SHAKE_MEDIA_STILL_INSERTED
        if (dockedConsole == null && stage != ImmersiveStage.CROSS_PLATFORM_POOL) {
            return this to RemovalResult.NOTHING_TO_REMOVE
        }
        return ImmersiveDockState(stage = ImmersiveStage.SELECT_CONSOLE) to RemovalResult.REMOVED
    }

    fun enterCrossPlatformPool(kind: AmiiboCategoryKind): ImmersiveDockState =
        ImmersiveDockState(
            stage = ImmersiveStage.CROSS_PLATFORM_POOL,
            dockedConsole = null,
            dockedAmiibo = null,
            insertedGameId = null,
            enteredViaCrossPlatformPool = true,
            crossPlatformKind = kind,
            currentBatchIndex = 0,
        )

    fun advanceMarioBlockBatch(totalBatches: Int): ImmersiveDockState {
        if (stage == ImmersiveStage.PLAYING || totalBatches <= 1) return this
        return copy(currentBatchIndex = (currentBatchIndex + 1) % totalBatches)
    }

    fun isMarioBlockVisible(totalBatches: Int): Boolean =
        stage != ImmersiveStage.PLAYING && totalBatches >= 0

    fun isMarioBlockEmptyBrown(totalBatches: Int): Boolean = totalBatches <= 1
}
