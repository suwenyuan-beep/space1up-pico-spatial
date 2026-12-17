package com.yuha.picoretromuseum.spatial3d

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.yuha.picoretromuseum.emulator.RomResolver
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.AnchorEntity
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.anchor.AnchorTarget
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.controller.ControllerActionData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTransformGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.closeStage
import com.yuha.picoretromuseum.audio.SfxKind
import com.yuha.picoretromuseum.model.AmiiboCategoryKind
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.DockedAmiiboSelection
import com.yuha.picoretromuseum.model.ImmersiveStage
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.SpaceDisplayMode
import com.yuha.picoretromuseum.model.SpatialPhysicsRules
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.platform.LaunchActivity
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import com.yuha.picoretromuseum.state.DOCK_CONTROL_WINDOW_ID
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_MAIN_WINDOW_ID
import com.yuha.picoretromuseum.ui.ingame.InGameLeftControlWing
import com.yuha.picoretromuseum.ui.ingame.InGameRightUtilityWing
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import com.yuha.picoretromuseum.ui.planar.PlanarPillButton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DockSubDrawer {
    NONE,
    APPEARANCE,
    SETTINGS,
}

/**
 * Redesigned Space 1UP Full MR Immersive Stage (StageStyle.Mixed):
 * - Default MR Passthrough with customizable 4-skin open-deck Console Dock & 3 front physical buttons.
 * - Strictly ordered 4-stage LIFO dock (Console -> Amiibo -> Cartridge/Disc -> Playing) + lock-shake.
 * - Cross-platform Favorites/History pool with dynamic console spawning upon cartridge grab.
 * - Zero-G exhibit pool strictly capped at <= 25 models per batch + Room Plane & 2.0m fallback rebound.
 * - Overhead Mario ? Question Block (finger tap, gaze pinch, HMD headbutt with 800ms cooldown).
 * - PICO Spatial Audio anchored to the floating 3D TV Entity.
 */
@Composable
fun FullStageView(controller: MuseumController) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val lengthConverter = LocalPhysicalLengthConverter.current

    val hmd = remember { HMDTrackingProvider() }
    val handTracking = remember { HandTrackingProvider() }
    val controllerTracking = remember { ControllerTrackingProvider() }
    val roomPlaneBridge = remember { PicoRoomPlaneBridge() }
    val previewVideoPlayer = remember { TvPreviewVideoPlayer(context.applicationContext) }
    val gateRightPlayers = remember { List(3) { TvPreviewVideoPlayer(context.applicationContext) } }

    var dockPos by remember { mutableStateOf(Vec3(0f, 0.90f, -0.62f)) }
    var dockYawDeg by remember { mutableFloatStateOf(0f) }
    var tvScale by remember { mutableFloatStateOf(1.0f) }
    var marioBlockPos by remember { mutableStateOf(Vec3(0f, 1.75f, -0.65f)) }
    var marioBlockScale by remember { mutableFloatStateOf(1.0f) }
    var marioBlockUserPlaced by remember { mutableStateOf(false) }
    var dockDrawer by remember { mutableStateOf(DockSubDrawer.NONE) }
    var tvCapsuleExpanded by remember { mutableStateOf(false) }

    var gazeLabelText by remember { mutableStateOf<String?>(null) }
    var magneticLabelText by remember { mutableStateOf<String?>(null) }
    var focusedTagTitle by remember { mutableStateOf("") }
    var focusedTagSubtitle by remember { mutableStateOf("") }
    var focusedTagIsAmiibo by remember { mutableStateOf(false) }
    var focusedTagIsMedia by remember { mutableStateOf(false) }
    var focusedTagIsFavorited by remember { mutableStateOf(false) }
    var fistFavProgress by remember { mutableFloatStateOf(0f) }
    var fistFavCurrentlyFav by remember { mutableStateOf(false) }
    var activeTotalBatches by remember { mutableIntStateOf(1) }
    var sceneRigState by remember { mutableStateOf<ImmersiveSceneRig?>(null) }
    var splashGateRigState by remember { mutableStateOf<SplashGateRig?>(null) }

    val animState = remember {
        object {
            var isDisposed = false
            var lastFrameNs = 0L
            var elapsedSec = 0f
            var lastHeadbuttMs = 0L
            var marioBounceSec = 0f
            var marioCoinProgress = 0f
            var lastCoinTick = 0
            var shakeTimerSec = 0f
            var lastShakeTick = 0
            var lastLocalHeadPos = Vec3(0f, 1.35f, 0f)
            var currentStageAnchor = StageFloorAnchor()
            var hasAnchoredToHmd = false
            var hasAnchoredToFloorPlane = false
            var userMovedDockOrTv = false
            var dockManuallyMoved = false
            var committedTvForDockPos: Vec3? = null
            var committedTvForDockYaw = 0f
            var committedTvForDockScale = 1f
            var lastTvInteractingForDock = false
            var isScalingTv = false
            var lastHoveredEntity: Entity? = null
            var stageOriginEntity: Entity? = null
            var headAnchorEntity: Entity? = null
            var hmdReadAttempts = 0
            val screenTexQueue = ArrayDeque<TextureResource>()
            var lastBitmapRef: Bitmap? = null
            var currentLiveScreenTex: TextureResource? = null
            var showingNoSignal = true
            var lastBuiltTvSkinRef: TvSkinStyle? = null
            var rig: ImmersiveSceneRig? = null
            var pool: ImmersiveZeroGPoolEngine? = null
            var splashGateRig: SplashGateRig? = null
            var splashEntranceSec = 0f
            var splashFlyoutSec = 0f
            var splashExit2DSec = 0f
            var lastSplashGatePhase: SplashGatePhase? = null
            var gateAnchoredPose: Pair<Vec3, Float>? = null
            var gateStageAnchor: StageFloorAnchor? = null
            var gatePromptEntity: Entity? = null
            var gateRememberEntity: Entity? = null
            var gateBladeEntity: Entity? = null
            var tvLeftWingEntity: Entity? = null
            var tvRightWingEntity: Entity? = null
            var dockFrontEntity: Entity? = null
            var statusHintEntity: Entity? = null
            var marioPageBadgeEntity: Entity? = null
            var focusedItemTagEntity: Entity? = null
            var gatePvmGame: com.yuha.picoretromuseum.model.RetroGame? = null
            var gatePvmLastCompletedTick: Int = 0
            var gatePvmClipElapsedSec: Float = 0f
            var gatePvmLastBmpRef: Bitmap? = null
            val gateExtraGames = arrayOfNulls<com.yuha.picoretromuseum.model.RetroGame>(3)
            val gateExtraCompletedTicks = IntArray(3)
            val gateExtraElapsedSec = FloatArray(3)
            val gateExtraLastBmpRefs = arrayOfNulls<Bitmap>(3)
            var handPermissionFlowResolved: Boolean = LaunchActivity.isHandTrackingGranted(context)
            var handPermissionDialogObservedPause: Boolean = false
            var handPermissionRequestedOnce: Boolean = false
            var lastKnownHandGranted: Boolean = LaunchActivity.isHandTrackingGranted(context)
            var frameCallback: Choreographer.FrameCallback? = null
        }
    }

    val toggleDockControlPlanarWindow: () -> Unit = {
        scope.launch {
            if (controller.dockControlWindowOpen) {
                runCatching { navigator.closeWindowContainer(DOCK_CONTROL_WINDOW_ID, null) }
                controller.dockControlWindowOpen = false
            } else {
                // Mutual exclusion: close TV dual wings when opening Dock Control Planar window
                controller.tvWingsVisible = false
                controller.inGameMenuOpen = false
                controller.dockControlWindowOpen = true
                runCatching { navigator.openWindowContainer(DOCK_CONTROL_WINDOW_ID, null, null) }
            }
        }
    }

    val restore2DWindowContainer: () -> Unit = {
        val restored = runCatching {
            navigator.restoreWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null)
        }.getOrDefault(false)
        if (!restored) {
            runCatching {
                navigator.openWindowContainer(RETRO_MUSEUM_MAIN_WINDOW_ID, null, null)
            }
        }
    }

    val openConsoleShowcase2D: (PlatformType) -> Unit = { platform ->
        controller.selectPlatform(platform)
        controller.windowNavLevel = com.yuha.picoretromuseum.model.WindowNavLevel.HOME_TIMELINE
        controller.isConsoleShowcaseOpen = true
        restore2DWindowContainer()
    }

    val closeImmersiveTo2D: () -> Unit = {
        controller.tvWingsVisible = false
        controller.inGameMenuOpen = false
        controller.isImmersiveStageOpen = false
        controller.syncImmersiveTo2DState()
        val seamlessPlayingTo2D = controller.windowNavLevel == com.yuha.picoretromuseum.model.WindowNavLevel.PLAYING_2D &&
            controller.emulator.activeGame != null
        scope.launch {
            if (controller.dockControlWindowOpen) {
                runCatching { navigator.closeWindowContainer(DOCK_CONTROL_WINDOW_ID, null) }
                controller.dockControlWindowOpen = false
            }
            if (seamlessPlayingTo2D) {
                // Seamless 3D Playing -> 2D Volumetric TV directly (ZERO 2D Hall flash, uninterrupted frame & audio!)
                runCatching { navigator.openWindowContainer(volumetricTvWindowId(controller.tvSkin), null, null) }
            } else {
                restore2DWindowContainer()
            }
            runCatching { navigator.closeStage() }
        }
    }

    // Build payload list for the active stage whenever dock state or filters change
    // Restored 4-stage Dual-Slot Dock flow: SELECT_CONSOLE -> SELECT_AMIIBO -> SELECT_MEDIA -> PLAYING.
    fun buildCurrentPayloads(): List<PoolItemPayload> = when (controller.immersiveDockState.stage) {
        ImmersiveStage.SELECT_CONSOLE -> buildList<PoolItemPayload> {
            PlatformType.chronologicalBays.forEach { plat ->
                add(
                    PoolItemPayload.ConsoleItem(
                        platform = plat,
                        gameCount = controller.games.count { it.platform == plat },
                    ),
                )
            }
            // Dedicated Cartridge Galaxy Universe Amiibo: dock directly without a console to browse ALL platforms in 360°!
            add(
                PoolItemPayload.AmiiboItem(
                    selection = DockedAmiiboSelection(
                        kind = AmiiboCategoryKind.ALL_GAMES_RESERVED,
                        id = "galaxy_universe",
                        label = "🌌 全景卡带宇宙",
                        dioramaTheme = com.yuha.picoretromuseum.model.DioramaTheme.GALAXY_UNIVERSE,
                    ),
                    colorHex = 0xFF8B5CF6,
                    gameCount = controller.games.size,
                ),
            )
        }
        ImmersiveStage.SELECT_AMIIBO -> run {
            val activePlatform = controller.immersiveDockState.dockedConsole ?: PlatformType.ALL
            val favForPlatform = controller.favoriteGamesCapped().filter { activePlatform == PlatformType.ALL || it.platform == activePlatform }
            val recentForPlatform = controller.recentGamesCapped().filter { activePlatform == PlatformType.ALL || it.platform == activePlatform }
            // Curated bespoke-modeled Amiibos filtered for the docked console platform.
            val favItem = PoolItemPayload.AmiiboItem(
                selection = DockedAmiiboSelection(
                    AmiiboCategoryKind.FAVORITES,
                    "fav",
                    "⭐ 我的收藏",
                    com.yuha.picoretromuseum.model.DioramaTheme.FAVORITES,
                ),
                colorHex = 0xFFF59E0B,
                gameCount = favForPlatform.size,
            )
            val recentItem = PoolItemPayload.AmiiboItem(
                selection = DockedAmiiboSelection(
                    AmiiboCategoryKind.RECENT,
                    "recent",
                    "🕒 最近游玩",
                    com.yuha.picoretromuseum.model.DioramaTheme.RECENT,
                ),
                colorHex = 0xFF38BDF8,
                gameCount = recentForPlatform.size,
            )

            val seriesByTheme = LinkedHashMap<com.yuha.picoretromuseum.model.DioramaTheme, PoolItemPayload.AmiiboItem>()
            MuseumCatalogRepository.filterSeries(controller.games, activePlatform).forEach { (s, count) ->
                if (count > 0 && s.hasBespokeModel && !seriesByTheme.containsKey(s.dioramaTheme)) {
                    seriesByTheme[s.dioramaTheme] = PoolItemPayload.AmiiboItem(
                        DockedAmiiboSelection(AmiiboCategoryKind.SERIES, s.id, s.name, s.dioramaTheme),
                        s.accentColorHex,
                        count,
                    )
                }
            }
            val pubByTheme = LinkedHashMap<com.yuha.picoretromuseum.model.DioramaTheme, PoolItemPayload.AmiiboItem>()
            MuseumCatalogRepository.filterPublishers(controller.games, activePlatform).forEach { (p, count) ->
                if (count > 0 && p.hasBespokeModel && !pubByTheme.containsKey(p.dioramaTheme)) {
                    pubByTheme[p.dioramaTheme] = PoolItemPayload.AmiiboItem(
                        DockedAmiiboSelection(AmiiboCategoryKind.PUBLISHER, p.id, p.name, p.dioramaTheme),
                        p.accentColorHex,
                        count,
                    )
                }
            }
            val genreByTheme = LinkedHashMap<com.yuha.picoretromuseum.model.DioramaTheme, PoolItemPayload.AmiiboItem>()
            MuseumCatalogRepository.filterGenres(controller.games, activePlatform).forEach { (g, count) ->
                if (count > 0 && !genreByTheme.containsKey(g.dioramaTheme)) {
                    genreByTheme[g.dioramaTheme] = PoolItemPayload.AmiiboItem(
                        DockedAmiiboSelection(AmiiboCategoryKind.GENRE, g.id, g.name, g.dioramaTheme),
                        g.accentColorHex,
                        count,
                    )
                }
            }

            // Tie-breaker order when two items in the same bucket share the exact same gameCount
            val curatedOrder = listOf(
                // Page 1 (10): Flagship Classic Series
                com.yuha.picoretromuseum.model.DioramaTheme.MARIO_PIPE_BLOCK,
                com.yuha.picoretromuseum.model.DioramaTheme.POKEMON_STADIUM,
                com.yuha.picoretromuseum.model.DioramaTheme.ZELDA_PEDESTAL,
                com.yuha.picoretromuseum.model.DioramaTheme.KIRBY_VORTEX,
                com.yuha.picoretromuseum.model.DioramaTheme.METROID,
                com.yuha.picoretromuseum.model.DioramaTheme.FIRE_EMBLEM_KEEP,
                com.yuha.picoretromuseum.model.DioramaTheme.MEGAMAN_LAB,
                com.yuha.picoretromuseum.model.DioramaTheme.MEGAMAN_ZERO,
                com.yuha.picoretromuseum.model.DioramaTheme.CASTLEVANIA_GOTHIC,
                com.yuha.picoretromuseum.model.DioramaTheme.FF_CRYSTAL_SHRINE,
                // Page 2 (Favorites + Recent inserted at index 10..11, followed by 8 Popular Series)
                com.yuha.picoretromuseum.model.DioramaTheme.SONIC,
                com.yuha.picoretromuseum.model.DioramaTheme.SRW,
                com.yuha.picoretromuseum.model.DioramaTheme.DRAGON_QUEST,
                com.yuha.picoretromuseum.model.DioramaTheme.BOMBERMAN,
                com.yuha.picoretromuseum.model.DioramaTheme.YUGIOH,
                com.yuha.picoretromuseum.model.DioramaTheme.PACMAN,
                com.yuha.picoretromuseum.model.DioramaTheme.DONKEY_KONG,
                com.yuha.picoretromuseum.model.DioramaTheme.ADVANCE_WARS,
                // Page 3 (10): Classic Series Part 2
                com.yuha.picoretromuseum.model.DioramaTheme.FZERO,
                com.yuha.picoretromuseum.model.DioramaTheme.GOLDEN_SUN,
                com.yuha.picoretromuseum.model.DioramaTheme.HARVEST_MOON,
                com.yuha.picoretromuseum.model.DioramaTheme.ONE_PIECE,
                com.yuha.picoretromuseum.model.DioramaTheme.SPIDERMAN,
                com.yuha.picoretromuseum.model.DioramaTheme.RAYMAN,
                com.yuha.picoretromuseum.model.DioramaTheme.CRASH,
                com.yuha.picoretromuseum.model.DioramaTheme.WARIO,
                com.yuha.picoretromuseum.model.DioramaTheme.ACE_ATTORNEY,
                com.yuha.picoretromuseum.model.DioramaTheme.TALES_OF,
                // Page 4 (10): Retro Series Finale
                com.yuha.picoretromuseum.model.DioramaTheme.DRAGON_BALL,
                com.yuha.picoretromuseum.model.DioramaTheme.STREET_FIGHTER,
                com.yuha.picoretromuseum.model.DioramaTheme.KOF,
                com.yuha.picoretromuseum.model.DioramaTheme.TMNT,
                com.yuha.picoretromuseum.model.DioramaTheme.CONTRA,
                com.yuha.picoretromuseum.model.DioramaTheme.RESIDENT_EVIL,
                com.yuha.picoretromuseum.model.DioramaTheme.METAL_SLUG,
                com.yuha.picoretromuseum.model.DioramaTheme.KUNIO,
                com.yuha.picoretromuseum.model.DioramaTheme.DOUBLE_DRAGON,
                com.yuha.picoretromuseum.model.DioramaTheme.RHYTHM_HEAVEN,
                // Cross-Platform Legendary Series & 4 New Publishers
                com.yuha.picoretromuseum.model.DioramaTheme.MORTAL_KOMBAT,
                com.yuha.picoretromuseum.model.DioramaTheme.FATAL_FURY,
                com.yuha.picoretromuseum.model.DioramaTheme.BUBBLE_BOBBLE,
                com.yuha.picoretromuseum.model.DioramaTheme.PHANTASY_STAR,
                com.yuha.picoretromuseum.model.DioramaTheme.TOMB_RAIDER,
                com.yuha.picoretromuseum.model.DioramaTheme.SAMURAI_SHODOWN,
                com.yuha.picoretromuseum.model.DioramaTheme.PERSONA_SMT,
                com.yuha.picoretromuseum.model.DioramaTheme.GRADIUS,
                com.yuha.picoretromuseum.model.DioramaTheme.R_TYPE,
                com.yuha.picoretromuseum.model.DioramaTheme.SANGOKUSHI,
                com.yuha.picoretromuseum.model.DioramaTheme.CAPCOM_BEATEMUP,
                com.yuha.picoretromuseum.model.DioramaTheme.SHINOBI,
                com.yuha.picoretromuseum.model.DioramaTheme.ADVENTURE_ISLAND,
                com.yuha.picoretromuseum.model.DioramaTheme.NINJA_GAIDEN,
                com.yuha.picoretromuseum.model.DioramaTheme.GOLDEN_AXE,
                com.yuha.picoretromuseum.model.DioramaTheme.TEKKEN,
                com.yuha.picoretromuseum.model.DioramaTheme.MEGAMAN_X,
                com.yuha.picoretromuseum.model.DioramaTheme.METAL_GEAR,
                com.yuha.picoretromuseum.model.DioramaTheme.STREETS_OF_RAGE,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_SCE,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_BANDAI,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_IGS,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_TECHNOS,
                // Page 5 (10): Tetris + 9 Legendary Japanese Publishers
                com.yuha.picoretromuseum.model.DioramaTheme.TETRIS,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_NINTENDO,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_KONAMI,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_CAPCOM,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_SEGA,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_NAMCO,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_SQUARE_ENIX,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_HUDSON,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_ATLUS,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_KOEI,
                // Page 6 (10): 10 International & Arcade Publishers
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_ACTIVISION,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_UBISOFT,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_THQ,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_ATARI,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_EA,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_BANPRESTO,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_MARVELOUS,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_TAITO,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_SNK,
                com.yuha.picoretromuseum.model.DioramaTheme.PUB_TREASURE,
                // Page 7 (10): Top 10 Game Genres
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_BEATEMUP,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_RPG,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_SPORTS,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_ACTION,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_PUZZLE,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_RACING,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_SHOOTING,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_STRATEGY,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_SIMULATION,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_ADVENTURE,
                // Page 8 (5): Remaining 5 Game Genres (including newly sculpted Casual, Board, Tactics)
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_CASUAL,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_BOARD,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_FIGHTING,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_TACTICS,
                com.yuha.picoretromuseum.model.DioramaTheme.GENRE_RHYTHM,
            )

            buildList {
                // In Real Mode, prepend "All Local Games" for the docked console platform
                if (!controller.demoModeEnabled && controller.games.isNotEmpty()) {
                    val platGames = controller.games.filter { activePlatform == PlatformType.ALL || it.platform == activePlatform }
                    if (platGames.isNotEmpty()) {
                        val platTheme = when (activePlatform) {
                            PlatformType.FC -> com.yuha.picoretromuseum.model.DioramaTheme.MARIO_PIPE_BLOCK
                            PlatformType.SFC -> com.yuha.picoretromuseum.model.DioramaTheme.ZELDA_PEDESTAL
                            PlatformType.MD -> com.yuha.picoretromuseum.model.DioramaTheme.SONIC
                            PlatformType.GB -> com.yuha.picoretromuseum.model.DioramaTheme.TETRIS
                            PlatformType.GBC -> com.yuha.picoretromuseum.model.DioramaTheme.KIRBY_VORTEX
                            PlatformType.GBA -> com.yuha.picoretromuseum.model.DioramaTheme.POKEMON_STADIUM
                            PlatformType.PS1 -> com.yuha.picoretromuseum.model.DioramaTheme.FF_CRYSTAL_SHRINE
                            PlatformType.ARCADE -> com.yuha.picoretromuseum.model.DioramaTheme.STREET_FIGHTER
                            else -> com.yuha.picoretromuseum.model.DioramaTheme.PUB_NINTENDO
                        }
                        add(
                            PoolItemPayload.AmiiboItem(
                                selection = DockedAmiiboSelection(
                                    AmiiboCategoryKind.ALL_GAMES_RESERVED,
                                    if (activePlatform != PlatformType.ALL) "plat_${activePlatform.name}" else "all_local",
                                    if (activePlatform != PlatformType.ALL) "🎮 全部 ${activePlatform.shortCode} 游戏" else "🎮 全部本地游戏",
                                    platTheme,
                                ),
                                colorHex = activePlatform.primaryColorHex,
                                gameCount = platGames.size,
                            ),
                        )
                    }
                }
                val curatedRank = curatedOrder.withIndex().associate { (i, t) -> t to i }
                val bucketOrder = compareByDescending<PoolItemPayload.AmiiboItem> { it.gameCount }
                    .thenBy { curatedRank[it.selection.dioramaTheme] ?: Int.MAX_VALUE }

                val seriesQ = ArrayDeque(seriesByTheme.values.sortedWith(bucketOrder))
                val pubQ = ArrayDeque(pubByTheme.values.sortedWith(bucketOrder))
                val genreQ = ArrayDeque(genreByTheme.values.sortedWith(bucketOrder))

                // Page size (default 12): each page interleaves 4 Series + 4 Publishers + 4 Genres
                // sorted descending by game count; if a bucket empties, backfill from the remaining highest-count items.
                val pageSize = controller.zeroGBatchLimit.coerceAtLeast(3)
                var favRecentEmitted = false
                var pageIdx = 0

                // Page 1 always starts with the dedicated 🌌 全景卡带宇宙 Amiibo for this console!
                val galaxyCount = controller.games.count { activePlatform == PlatformType.ALL || it.platform == activePlatform }
                add(
                    PoolItemPayload.AmiiboItem(
                        selection = DockedAmiiboSelection(
                            kind = AmiiboCategoryKind.ALL_GAMES_RESERVED,
                            id = "galaxy_universe",
                            label = "🌌 全景卡带宇宙",
                            dioramaTheme = com.yuha.picoretromuseum.model.DioramaTheme.GALAXY_UNIVERSE,
                        ),
                        colorHex = 0xFF8B5CF6,
                        gameCount = galaxyCount,
                    ),
                )
                while (seriesQ.isNotEmpty() || pubQ.isNotEmpty() || genreQ.isNotEmpty()) {
                    val pageStartSize = if (pageIdx == 0) 0 else size
                    // Page 2 starts cleanly with ⭐ 我的收藏 & 🕒 最近游玩 (inserted exactly once!)
                    if (pageIdx == 1 && !favRecentEmitted) {
                        add(favItem)
                        add(recentItem)
                        favRecentEmitted = true
                    }
                    val remainingInPage = (pageSize - (size - pageStartSize)).coerceAtLeast(0)
                    val sQuota = remainingInPage / 3 + if (remainingInPage % 3 >= 1) 1 else 0
                    val pQuota = remainingInPage / 3 + if (remainingInPage % 3 >= 2) 1 else 0
                    val gQuota = remainingInPage / 3

                    repeat(sQuota) { seriesQ.removeFirstOrNull()?.let { add(it) } }
                    repeat(pQuota) { pubQ.removeFirstOrNull()?.let { add(it) } }
                    repeat(gQuota) { genreQ.removeFirstOrNull()?.let { add(it) } }

                    // Backfill any unused slots on this page with the highest game-count remaining items
                    while ((size - pageStartSize) < pageSize) {
                        val bestQ = listOf(seriesQ, pubQ, genreQ)
                            .filter { it.isNotEmpty() }
                            .maxByOrNull { it.first().gameCount } ?: break
                        add(bestQ.removeFirst())
                    }
                    pageIdx++
                }
                if (!favRecentEmitted) {
                    add(favItem)
                    add(recentItem)
                }
            }
        }
        ImmersiveStage.SELECT_MEDIA -> {
            val activePlatform = controller.immersiveDockState.dockedConsole ?: PlatformType.ALL
            val amiibo = controller.immersiveDockState.dockedAmiibo
            val games = when (amiibo?.kind) {
                AmiiboCategoryKind.FAVORITES -> controller.favoriteGamesCapped().filter { activePlatform == PlatformType.ALL || it.platform == activePlatform }
                AmiiboCategoryKind.RECENT -> controller.recentGamesCapped().filter { activePlatform == PlatformType.ALL || it.platform == activePlatform }
                AmiiboCategoryKind.SERIES -> MuseumCatalogRepository.filterGames(controller.games, activePlatform, seriesId = amiibo.id)
                AmiiboCategoryKind.GENRE -> MuseumCatalogRepository.filterGames(controller.games, activePlatform, genreId = amiibo.id)
                AmiiboCategoryKind.PUBLISHER -> MuseumCatalogRepository.filterGames(controller.games, activePlatform, publisherId = amiibo.id)
                AmiiboCategoryKind.ALL_GAMES_RESERVED -> {
                    if (amiibo.id.startsWith("plat_")) {
                        val platName = amiibo.id.removePrefix("plat_")
                        controller.games.filter { it.platform.name == platName }
                    } else {
                        MuseumCatalogRepository.filterGames(controller.games, activePlatform)
                    }
                }
                else -> MuseumCatalogRepository.filterGames(controller.games, activePlatform)
            }
            games.map { PoolItemPayload.MediaItem(it) }
        }
        ImmersiveStage.CROSS_PLATFORM_POOL -> {
            val games = if (controller.immersiveDockState.crossPlatformKind == AmiiboCategoryKind.RECENT) {
                controller.recentGamesCapped()
            } else {
                controller.favoriteGamesCapped()
            }
            games.map { PoolItemPayload.MediaItem(it) }
        }
        ImmersiveStage.CARTRIDGE_GALAXY -> {
            val activePlatform = controller.immersiveDockState.dockedConsole
            val source = if (activePlatform == null || activePlatform == PlatformType.ALL) {
                controller.games
            } else {
                controller.games.filter { it.platform == activePlatform }
            }
            val shuffled = source.toMutableList()
            java.util.Collections.shuffle(shuffled, java.util.Random(controller.immersiveDockState.galaxyShuffleSeed))
            shuffled.map { PoolItemPayload.MediaItem(it) }
        }
        ImmersiveStage.PLAYING -> emptyList()
    }

    // Re-slice zero-G pool cleanly whenever stage / batch / limit / demoMode changes
    LaunchedEffect(
        controller.immersiveDockState.stage,
        controller.immersiveDockState.dockedConsole,
        controller.immersiveDockState.dockedAmiibo,
        controller.immersiveDockState.currentBatchIndex,
        controller.immersiveDockState.galaxyShuffleSeed,
        controller.zeroGBatchLimit,
        controller.demoModeEnabled,
        controller.games.size,
    ) {
        val pool = animState.pool ?: return@LaunchedEffect
        val dock = controller.immersiveDockState
        pool.rebuildPoolForStage(
            stage = dock.stage,
            dockedConsole = dock.dockedConsole,
            payloads = buildCurrentPayloads(),
            batchIndex = dock.currentBatchIndex,
            batchLimit = controller.zeroGBatchLimit,
            dockAnchor = dockPos,
            stageAnchor = animState.currentStageAnchor,
        )
        // Wait 2 render frames after pool items mount before clearing dock eject holdovers -> zero 1-frame blink!
        kotlinx.coroutines.delay(32L)
        animState.rig?.clearDockedMediaEjectHold()
        animState.rig?.clearDockedConsoleEjectHold()
        activeTotalBatches = pool.activeTotalBatches
    }

    // Async load 3D Museum Entrance Gate & 14 fly-out retro game-element prop GLBs off MainThread
    LaunchedEffect(splashGateRigState) {
        val gateRig = splashGateRigState ?: animState.splashGateRig ?: return@LaunchedEffect
        gateRig.loadAssetsAsync()
    }

    // Async load docked classic console .glb onto left slot of the Dual-Slot Dock
    LaunchedEffect(controller.immersiveDockState.dockedConsole, sceneRigState) {
        val rig = sceneRigState ?: animState.rig ?: return@LaunchedEffect
        val platform = controller.immersiveDockState.dockedConsole ?: return@LaunchedEffect
        val glbName = "${platform.name.lowercase()}.glb"
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/$glbName") }.onFailure { err ->
                Log.e("Space1UPDock", "Failed loading docked console $glbName", err)
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (animState.isDisposed || controller.immersiveDockState.dockedConsole != platform) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyDockedConsoleGlb(platform, loaded)
        kotlinx.coroutines.delay(32L)
        animState.pool?.finishHandoffHold()
    }

    // Load animated 3D Amiibo .glb onto Console Dock off MainThread whenever docked Amiibo changes
    LaunchedEffect(controller.immersiveDockState.dockedAmiibo, sceneRigState) {
        val rig = sceneRigState ?: animState.rig ?: return@LaunchedEffect
        val docked = controller.immersiveDockState.dockedAmiibo ?: return@LaunchedEffect
        val theme = docked.dioramaTheme ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/${BundledGlbCatalog.dioramaGlbName(theme)}") }.onFailure { err ->
                Log.e("Space1UPDock", "Failed loading docked Amiibo ${theme.name}", err)
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (animState.isDisposed || controller.immersiveDockState.dockedAmiibo?.id != docked.id) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyDockedAmiiboGlb(docked.id, loaded)
        kotlinx.coroutines.delay(32L)
        animState.pool?.finishHandoffHold()
    }

    // Load real 3D Cartridge .glb onto docked console slot whenever inserted game changes
    LaunchedEffect(controller.immersiveDockState.insertedGameId, controller.immersiveDockState.dockedConsole, sceneRigState) {
        val rig = sceneRigState ?: animState.rig ?: return@LaunchedEffect
        val gameId = controller.immersiveDockState.insertedGameId ?: return@LaunchedEffect
        val platform = controller.immersiveDockState.dockedConsole ?: return@LaunchedEffect
        val gameObj = controller.emulator.activeGame?.takeIf { it.id == gameId }
        val useUsNesCart = platform == PlatformType.FC && (gameObj?.let { animState.pool?.isPortraitFcLabel(it) } == true)
        val mediaGlb = when {
            platform == PlatformType.PS1 -> "media_ps1.glb"
            platform == PlatformType.FC && useUsNesCart -> "cart_nes.glb"
            platform == PlatformType.FC -> "cart_fc.glb"
            platform == PlatformType.SFC -> "cart_sfc.glb"
            platform == PlatformType.MD -> "cart_md.glb"
            platform == PlatformType.GBC || platform == PlatformType.GB -> "cart_gbc.glb"
            platform == PlatformType.GBA -> "cart_gba.glb"
            platform == PlatformType.ARCADE -> "cart_arcade.glb"
            else -> "cart_fc.glb"
        }
        val (loaded, coverBmp) = withContext(Dispatchers.IO) {
            val ent = runCatching { Entity.load("asset://models/$mediaGlb") }.onFailure { err ->
                Log.e("Space1UPDock", "Failed loading docked media $mediaGlb", err)
            }.getOrNull()
            val bmp = gameObj?.let { animState.pool?.loadGameFrontCoverBitmap(it) }
            ent to bmp
        }
        if (loaded == null) return@LaunchedEffect
        if (animState.isDisposed || controller.immersiveDockState.insertedGameId != gameId) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyDockedMediaGlb(gameId, platform, loaded, coverBmp, useUsNesCart = useUsNesCart)
        kotlinx.coroutines.delay(32L)
        animState.pool?.finishHandoffHold()
    }

    // Async load detailed 3D TV cabinet .glb onto tvFrame without blocking curved gameplay screen
    LaunchedEffect(controller.tvSkin, sceneRigState) {
        val rig = sceneRigState ?: animState.rig ?: return@LaunchedEffect
        val skin = controller.tvSkin
        val glbName = skin.glbAssetName ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/$glbName") }.onFailure { err ->
                Log.e("Space1UPTV", "Failed loading TV cabinet $glbName", err)
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (animState.isDisposed || controller.tvSkin != skin) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyTvChassisGlb(skin, loaded)
    }

    // Async load detailed 3D Console + Amiibo Dock pedestal .glb (FC / SFC / GBC / PS2)
    LaunchedEffect(controller.dockSkin, sceneRigState) {
        val rig = sceneRigState ?: animState.rig ?: return@LaunchedEffect
        val skin = controller.dockSkin
        val glbName = skin.glbAssetName
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/$glbName") }.onFailure { err ->
                Log.e("Space1UPDock", "Failed loading Dock pedestal $glbName", err)
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (animState.isDisposed || controller.dockSkin != skin) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyDockGlb(skin, loaded)
    }

    // Async load high-quality 3D golden downward guide arrow .glb for dock & cartridge slot hints
    LaunchedEffect(sceneRigState) {
        val rig = sceneRigState ?: animState.rig ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/guide_arrow_gold.glb") }.onFailure { err ->
                Log.e("Space1UPDock", "Failed loading guide_arrow_gold.glb", err)
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (animState.isDisposed) {
            runCatching { loaded.destroy(true) }
            return@LaunchedEffect
        }
        rig.applyGuideArrowGlb(loaded)

        // Also mount real 3D golden coin onto Mario ? Block
        val coinLoaded = withContext(Dispatchers.IO) {
            runCatching { Entity.load("asset://models/prop_retro_coin.glb") }.getOrNull()
        }
        if (coinLoaded != null) {
            if (animState.isDisposed) {
                runCatching { coinLoaded.destroy(true) }
            } else {
                rig.applyMarioCoinGlb(coinLoaded)
            }
        }
    }

    // Bind PICO Spatial Audio directly to TV Root Entity
    LaunchedEffect(sceneRigState, controller.audioRoute, controller.immersiveDockState.stage) {
        val tvEnt = (sceneRigState ?: animState.rig)?.tvRoot ?: return@LaunchedEffect
        controller.emulator.attachSpatialEntity(
            entity = tvEnt,
            enabled = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val requestHandPermissionOnStage: (Boolean) -> Unit = { allowSettingsFallback ->
        val missing = LaunchActivity.missingTrackingPermissions(context)
        if (missing.isEmpty()) {
            animState.handPermissionFlowResolved = true
            if (!animState.lastKnownHandGranted) {
                animState.lastKnownHandGranted = true
                runCatching {
                    handTracking.stop()
                    handTracking.start()
                    Log.i("Space1UPKotodama", "HandTrackingProvider restarted (already granted)")
                }
            }
        } else {
            val act = LaunchActivity.findActivity(context)
            val canShowDialog = act != null && !act.isFinishing && !act.isDestroyed && (
                !animState.handPermissionRequestedOnce ||
                    missing.any { act.shouldShowRequestPermissionRationale(it) }
                )
            if (canShowDialog && act != null) {
                animState.handPermissionRequestedOnce = true
                animState.handPermissionDialogObservedPause = false
                val ok = runCatching {
                    act.requestPermissions(missing, LaunchActivity.REQ_PICO_TRACKING_PERMISSIONS)
                    true
                }.getOrDefault(false)
                if (!ok) {
                    animState.handPermissionFlowResolved = true
                    if (allowSettingsFallback) LaunchActivity.openAppPermissionSettings(context)
                }
            } else if (allowSettingsFallback) {
                LaunchActivity.openAppPermissionSettings(context)
            } else {
                animState.handPermissionFlowResolved = true
            }
        }
    }

    // Observe SpatialStubActivity lifecycle so we know exactly when the OS permission dialog appears & dismisses
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (!animState.handPermissionFlowResolved) {
                        animState.handPermissionDialogObservedPause = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!animState.handPermissionFlowResolved) {
                        animState.handPermissionFlowResolved = true
                    }
                    val grantedNow = LaunchActivity.isHandTrackingGranted(context)
                    if (grantedNow && !animState.lastKnownHandGranted) {
                        animState.lastKnownHandGranted = true
                        runCatching {
                            handTracking.stop()
                            handTracking.start()
                            Log.i("Space1UPKotodama", "HandTrackingProvider restarted after ON_RESUME grant")
                        }
                    } else if (!grantedNow) {
                        animState.lastKnownHandGranted = false
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Ported 1:1 from EchoLociStage.SpatialPermissionsEffect:
    // 1. Wait 900ms so PICO OS 6's ~800ms Stage transition completes & SpatialStubActivity is RESUMED.
    // 2. Request SPATIAL_DATA + HAND_TRACKING via ActivityCompat.requestPermissions.
    // 3. Keep re-prompting for HAND_TRACKING whenever foregrounded (RESUMED) until granted, then restart HandTrackingProvider live.
    LaunchedEffect(context, lifecycleOwner) {
        val activity = LaunchActivity.findActivity(context) ?: return@LaunchedEffect
        animState.handPermissionFlowResolved = true
        delay(900L)
        val needed = LaunchActivity.missingTrackingPermissions(context)
        if (needed.isNotEmpty()) {
            runCatching {
                ActivityCompat.requestPermissions(activity, needed, LaunchActivity.REQ_PICO_TRACKING_PERMISSIONS)
            }
        }
        while (ContextCompat.checkSelfPermission(context, "com.picovr.permission.HAND_TRACKING") !=
            PackageManager.PERMISSION_GRANTED
        ) {
            delay(2200L)
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                continue
            }
            if (ContextCompat.checkSelfPermission(context, "com.picovr.permission.HAND_TRACKING") !=
                PackageManager.PERMISSION_GRANTED
            ) {
                runCatching {
                    ActivityCompat.requestPermissions(
                        activity,
                        arrayOf("com.picovr.permission.HAND_TRACKING"),
                        1003,
                    )
                }
            }
        }
        if (!animState.lastKnownHandGranted) {
            animState.lastKnownHandGranted = true
            runCatching {
                handTracking.stop()
                handTracking.start()
                Log.i("Space1UPKotodama", "HandTrackingProvider started immediately after HAND_TRACKING grant")
            }
        }
    }

    // Refresh Room Plane anchors periodically when running in MR Passthrough
    LaunchedEffect(Unit) {
        roomPlaneBridge.start()
        while (isActive) {
            roomPlaneBridge.refreshAnchors()
            delay(3000L)
        }
    }

    DisposableEffect(Unit) {
        controller.isImmersiveStageOpen = true
        runCatching { hmd.start() }
        val handStartResult = runCatching {
            val state = handTracking.supportState
            val res = handTracking.start()
            Log.i("Space1UPKotodama", "HandTrackingProvider.supportState=$state start=$res")
        }
        if (handStartResult.isFailure) {
            Log.w("Space1UPKotodama", "HandTrackingProvider.start failed: ${handStartResult.exceptionOrNull()}")
        }
        val ctrlStarted = runCatching {
            val state = controllerTracking.supportState
            val started = if (state == DataProvider.SupportState.SUPPORTED) {
                controllerTracking.start()
                true
            } else {
                false
            }
            Log.i("Space1UPKotodama", "ControllerTrackingProvider.supportState=$state started=$started")
            started
        }.getOrDefault(false)
        val picoActionListener = ControllerTrackingProvider.ControllerActionListener { actionData: ControllerActionData ->
            val emu = controller.emulator
            if (emu.isRunningRealCore && !emu.isPaused && !controller.inGameMenuOpen) {
                emu.inputMapper.onPicoControllerAction(actionData)
            }
        }
        runCatching { controllerTracking.addControllerActionListener(picoActionListener) }
        onDispose {
            runCatching { controllerTracking.removeControllerActionListener(picoActionListener) }
            runCatching { previewVideoPlayer.release() }
            gateRightPlayers.forEach { runCatching { it.release() } }
            if (controller.isImmersiveStageOpen) {
                controller.isImmersiveStageOpen = false
                controller.syncImmersiveTo2DState()
                restore2DWindowContainer()
            }
            animState.isDisposed = true
            animState.frameCallback?.let { cb ->
                runCatching { Choreographer.getInstance().removeFrameCallback(cb) }
            }
            controller.emulator.attachSpatialEntity(null, false)
            animState.splashGateRig?.release()
            animState.pool?.release()
            animState.rig?.release()
            runCatching { animState.headAnchorEntity?.destroy(true) }
            runCatching { animState.stageOriginEntity?.destroy(true) }
            animState.headAnchorEntity = null
            animState.stageOriginEntity = null
            animState.screenTexQueue.forEach { tex -> runCatching { tex.close() } }
            animState.screenTexQueue.clear()
            animState.currentLiveScreenTex = null
            roomPlaneBridge.stop()
            runCatching { hmd.stop() }
            runCatching { handTracking.stop() }
            if (ctrlStarted) {
                runCatching { controllerTracking.stop() }
            }
        }
    }

    val triggerAnimatedConsoleEject: () -> Unit = {
        val dockSt = controller.immersiveDockState
        // Guard LIFO order BEFORE playing any console eject animation:
        // if a cartridge/disc is still inserted, trigger locked shake & keep the console firmly seated!
        if (dockSt.insertedGameId != null) {
            controller.tryRemoveConsoleInImmersive()
        } else {
            val rig = animState.rig
            val oldPlat = dockSt.dockedConsole
            val curDkPos = animState.pool?.currentDockBodyState()?.pos ?: dockPos
            val curDkYaw = animState.pool?.currentDockBodyState()?.yawDeg ?: dockYawDeg
            val slotPos = rig?.dockConsoleWorldPos(curDkPos, curDkYaw)
            controller.audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
            if (rig != null && oldPlat != null) {
                rig.beginEjectConsoleAnimation {
                    if (slotPos != null) {
                        animState.pool?.repositionConsoleAboveDock(
                            oldPlat,
                            Vec3(slotPos.x, slotPos.y + 0.06f, slotPos.z),
                        )
                    }
                    controller.tryRemoveConsoleInImmersive()
                }
            } else {
                controller.tryRemoveConsoleInImmersive()
            }
        }
    }

    val triggerAnimatedCartridgeEject: () -> Unit = {
        val rig = animState.rig
        val ejectedGameId = controller.immersiveDockState.insertedGameId
        val isPs1 = controller.immersiveDockState.dockedConsole == PlatformType.PS1
        controller.audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        if (rig != null) {
            rig.beginEjectMediaAnimation {
                val curDkPos = animState.pool?.currentDockBodyState()?.pos ?: dockPos
                val curDkYaw = animState.pool?.currentDockBodyState()?.yawDeg ?: dockYawDeg
                val (endPos, endYaw, endPitch) = if (isPs1) {
                    val cPos = rig.dockConsoleWorldPos(curDkPos, curDkYaw)
                    Triple(Vec3(cPos.x, cPos.y + 0.14f, cPos.z + 0.02f), curDkYaw, 0f)
                } else {
                    rig.dockMediaEjectEndWorldPose(curDkPos, curDkYaw)
                }
                controller.tryRemoveMediaInImmersive()
                if (ejectedGameId != null) {
                    animState.pool?.repositionMediaAboveConsole(ejectedGameId, endPos, endYaw, endPitch)
                }
            }
        } else {
            controller.tryRemoveMediaInImmersive()
        }
    }

    // Sync total batch count & command ticks from the freely draggable DockControlPlanarWindow
    LaunchedEffect(activeTotalBatches) {
        controller.dockControlTotalBatches = activeTotalBatches
    }
    LaunchedEffect(controller.dockScaleDownTick) {
        if (controller.dockScaleDownTick > 0) {
            controller.dockScaleDownTick = 0
            tvScale = (tvScale - 0.15f).coerceIn(0.55f, 2.20f)
            animState.dockManuallyMoved = false
        }
    }
    LaunchedEffect(controller.dockScaleUpTick) {
        if (controller.dockScaleUpTick > 0) {
            controller.dockScaleUpTick = 0
            tvScale = (tvScale + 0.15f).coerceIn(0.55f, 2.20f)
            animState.dockManuallyMoved = false
        }
    }
    LaunchedEffect(controller.dockRecenterTvTick) {
        if (controller.dockRecenterTvTick > 0) {
            controller.dockRecenterTvTick = 0
            controller.recenterTvToEraDefault()
            tvScale = 1.0f
            animState.dockManuallyMoved = false
            val anchor = animState.currentStageAnchor
            val (recenterTvPos, _) = StageFloorLayout.computeTvPose(anchor, controller.tvSkin)
            animState.pool?.resetTvPose(
                pos = recenterTvPos,
                headPos = animState.lastLocalHeadPos,
            )
        }
    }
    LaunchedEffect(controller.dockEjectCartTick) {
        if (controller.dockEjectCartTick > 0) {
            controller.dockEjectCartTick = 0
            triggerAnimatedCartridgeEject()
        }
    }
    LaunchedEffect(controller.dockNextBatchTick) {
        if (controller.dockNextBatchTick > 0) {
            controller.dockNextBatchTick = 0
            controller.triggerMarioBlockNextBatch(activeTotalBatches)
        }
    }
    LaunchedEffect(controller.dockRequestHandPermTick) {
        if (controller.dockRequestHandPermTick > 0) {
            controller.dockRequestHandPermTick = 0
            requestHandPermissionOnStage(true)
        }
    }
    LaunchedEffect(controller.dockSwitchTo2DTick) {
        if (controller.dockSwitchTo2DTick > 0) {
            controller.dockSwitchTo2DTick = 0
            closeImmersiveTo2D()
        }
    }

    // Attachment 1A: Unified Left Angled Wing (+20°) beside 3D TV (toggled by tapping the TV — zero bottom bar!)
    val tvLeftWingPanel = attachmentPanelComponent(size = panelSize(348.dp, 486.dp)) {
        val showWings = controller.splashGatePhase == SplashGatePhase.COMPLETED &&
            controller.immersiveDockState.stage != ImmersiveStage.CARTRIDGE_GALAXY &&
            (controller.tvWingsVisible || controller.inGameMenuOpen)
        if (showWings) {
            PicoTheme {
                InGameLeftControlWing(
                    controller = controller,
                    is3DMode = true,
                    onEjectOrExit = {
                        controller.tvWingsVisible = false
                        controller.inGameMenuOpen = false
                        triggerAnimatedCartridgeEject()
                    },
                    onSwitchMode = closeImmersiveTo2D,
                    onScaleDownTv = {
                        tvScale = (tvScale - 0.15f).coerceIn(0.55f, 2.20f)
                        animState.dockManuallyMoved = false
                    },
                    onScaleUpTv = {
                        tvScale = (tvScale + 0.15f).coerceIn(0.55f, 2.20f)
                        animState.dockManuallyMoved = false
                    },
                    onRecenterTv = {
                        controller.recenterTvToEraDefault()
                        tvScale = 1.0f
                        animState.dockManuallyMoved = false
                        val anchor = animState.currentStageAnchor
                        val (recenterTvPos, _) = StageFloorLayout.computeTvPose(anchor, controller.tvSkin)
                        animState.pool?.resetTvPose(
                            pos = recenterTvPos,
                            headPos = animState.lastLocalHeadPos,
                        )
                    },
                )
            }
        }
    }

    // Attachment 1B: Unified Right Angled Wing (-20°) beside 3D TV (Saves / Cheats / Visual TV Picker)
    val tvRightWingPanel = attachmentPanelComponent(size = panelSize(404.dp, 486.dp)) {
        val showWings = controller.splashGatePhase == SplashGatePhase.COMPLETED &&
            controller.immersiveDockState.stage != ImmersiveStage.CARTRIDGE_GALAXY &&
            (controller.tvWingsVisible || controller.inGameMenuOpen)
        if (showWings) {
            PicoTheme {
                InGameRightUtilityWing(controller = controller)
            }
        }
    }

    // Attachment 2: Unused empty slot (Demo Mode notice is now a pure ray-transparent 3D quad under dockRoot -> zero Sys2996 ray blocking!)
    val dockFrontBevelPanel = attachmentPanelComponent(size = panelSize(1.dp, 1.dp)) {
    }

    // Attachment 4: Legacy status hint panel (kept empty so Sys2996 never leaks)
    val statusHintPanel = attachmentPanelComponent(size = panelSize(1.dp, 1.dp)) {
    }

    // Gate Splash Attachments (Diegetic Art Deco Brass & Neon plaques visible ONLY in CLOSED_IDLE)
    val gatePromptPanel = attachmentPanelComponent(size = panelSize(360.dp, 62.dp)) {
        PicoTheme {
            if (controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xE6080E1C), Color(0xF0121D33), Color(0xE6080E1C)),
                            ),
                        )
                        .border(1.5.dp, Color(0xFFD9A84E), RoundedCornerShape(10.dp))
                        .clickable { controller.triggerPushOpenMuseumDoor() }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(7.dp))
                            .border(0.75.dp, Color(0x66FDE68A), RoundedCornerShape(7.dp))
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "PUSH TO ENTER",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE5BA66),
                            )
                            Text(
                                "点击推门 · 步入 3D 沉浸展厅",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFF8E1),
                            )
                        }
                    }
                }
            }
        }
    }

    val gateRememberPanel = attachmentPanelComponent(size = panelSize(268.dp, 38.dp)) {
        PicoTheme {
            if (controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.verticalGradient(listOf(Color(0x70969EA9), Color(0x62747C88))))
                        .border(
                            1.dp,
                            if (controller.rememberLaunchMode) Color(0xF0FFFFFF) else Color(0x6EFFFFFF),
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { controller.toggleRememberLaunchMode() }
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (controller.rememberLaunchMode) "● 已记住 · 下次直接进入" else "○ 下次直接进入上次模式",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (controller.rememberLaunchMode) Color(0xFFFDE68A) else Color(0xFFCBD5E1),
                    )
                }
            }
        }
    }

    val gateBladePanel = attachmentPanelComponent(size = panelSize(204.dp, 186.dp)) {
        PicoTheme {
            if (controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x70969EA9), Color(0x62747C88)),
                            ),
                        )
                        .border(1.2.dp, Color(0x6EFFFFFF), RoundedCornerShape(14.dp))
                        .clickable {
                            controller.choose2DDirectoryFromGate()
                        }
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text("2D DIRECTORY", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF7DD3FC))
                        Text("2D 桌面目录", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("轻便多窗 · 快速浏览", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFFBAE6FD))
                    }
                }
            }
        }
    }

    // Attachment 5: Crisp floating page indicator right under the Mario ? Block (strictly gated so Sys2996 never leaks!)
    val marioPageBadgePanel = attachmentPanelComponent(size = panelSize(136.dp, 38.dp)) {
        val showBadge = controller.splashGatePhase == SplashGatePhase.COMPLETED &&
            controller.immersiveDockState.isMarioBlockVisible(activeTotalBatches)
        if (showBadge) {
            PicoTheme {
                val pageNow = (controller.immersiveDockState.currentBatchIndex + 1).coerceAtMost(activeTotalBatches.coerceAtLeast(1))
                val pageMax = activeTotalBatches.coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.verticalGradient(listOf(Color(0x70969EA9), Color(0x62747C88))))
                        .border(1.dp, Color(0x6EFFFFFF), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "🧱 $pageNow / $pageMax 页",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFEF08A),
                    )
                }
            }
        }
    }

    // Attachment 7: System-hover floating tag beneath hovered Amiibo or Game Cartridge (with live 2s fist-favorite progress!)
    val focusedItemTagPanel = attachmentPanelComponent(size = panelSize(296.dp, 98.dp)) {
        if (controller.splashGatePhase != SplashGatePhase.COMPLETED || focusedTagTitle.isNullOrBlank()) return@attachmentPanelComponent
        PicoTheme {
            val isHoldingFist = fistFavProgress > 0.001f && focusedTagIsMedia
            val borderCol = when {
                isHoldingFist && !fistFavCurrentlyFav -> Color(0xFFFDE68A)
                isHoldingFist && fistFavCurrentlyFav -> Color(0xFFF472B6)
                focusedTagIsFavorited && focusedTagIsMedia -> Color(0xFFFB7185)
                focusedTagIsAmiibo -> Color(0xF0FFFFFF)
                else -> Color(0x6EFFFFFF)
            }
            val subCol = Color(0xE6FFFFFF)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.verticalGradient(listOf(Color(0x70969EA9), Color(0x62747C88))))
                    .border(if (isHoldingFist) 2.2.dp else 1.2.dp, borderCol, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val displayTitle = if (focusedTagIsMedia && focusedTagIsFavorited) "❤️ $focusedTagTitle" else focusedTagTitle
                    Text(
                        text = displayTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF8FAFC),
                        maxLines = 1,
                    )
                    Text(
                        text = focusedTagSubtitle,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = subCol,
                        maxLines = 1,
                    )
                    if (isHoldingFist) {
                        val secText = String.format("%.1f", fistFavProgress * 2.0f)
                        val barColor = if (fistFavCurrentlyFav) Color(0xFFF472B6) else Color(0xFFFACC15)
                        val actionLabel = if (fistFavCurrentlyFav) "✊ 握拳取消收藏中… ${secText}s / 2.0s" else "✊ 握拳加入收藏中… ${secText}s / 2.0s"
                        Text(
                            text = actionLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = barColor,
                            maxLines = 1,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0x44FFFFFF)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fistFavProgress.coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(barColor),
                            )
                        }
                    } else if (focusedTagIsMedia) {
                        Text(
                            text = if (focusedTagIsFavorited) "❤️ 已收藏 · 右手握拳 2 秒取消收藏" else "✊ 右手握拳 2 秒加入收藏",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (focusedTagIsFavorited) Color(0xFFFB7185) else Color(0xFF94A3B8),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    if (SpatialBuild.isSpatialPlatform()) {
        val isDockedChild: (Entity?, ImmersiveSceneRig?) -> Boolean = { t, rig ->
            t != null && rig != null && (
                rig.isDescendantOf(t, rig.currentDockedConsoleEntity()) ||
                    rig.isDescendantOf(t, rig.currentDockedAmiiboEntity()) ||
                    rig.isDescendantOf(t, rig.currentDockedMediaEntity())
                )
        }
        val isAttachmentUi: (Entity?, ImmersiveSceneRig?) -> Boolean = { t, rig ->
            t != null && (
                (rig != null && (
                    rig.isDescendantOf(t, animState.tvLeftWingEntity) ||
                        rig.isDescendantOf(t, animState.tvRightWingEntity) ||
                        rig.isDescendantOf(t, animState.dockFrontEntity) ||
                        rig.isDescendantOf(t, animState.statusHintEntity) ||
                        rig.isDescendantOf(t, animState.marioPageBadgeEntity) ||
                        rig.isDescendantOf(t, animState.focusedItemTagEntity)
                    )) ||
                    (animState.splashGateRig?.let { gr ->
                        (rig?.isDescendantOf(t, animState.gatePromptEntity) == true) ||
                            (rig?.isDescendantOf(t, animState.gateRememberEntity) == true) ||
                            (rig?.isDescendantOf(t, animState.gateBladeEntity) == true) ||
                            t == animState.gatePromptEntity ||
                            t == animState.gateRememberEntity ||
                            t == animState.gateBladeEntity ||
                            gr.gateRoot == t
                    } == true)
                )
        }
        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { composeKeyEvent ->
                    val nativeEvt = composeKeyEvent.nativeKeyEvent
                    val emu = controller.emulator
                    if (emu.activeGame != null && emu.inputMapper.isQuickPanelToggleEvent(nativeEvt)) {
                        val next = !(controller.tvWingsVisible || controller.inGameMenuOpen)
                        controller.tvWingsVisible = next
                        controller.inGameMenuOpen = next
                        return@onPreviewKeyEvent true
                    }
                    if (emu.isRunningRealCore && (!emu.isPaused || nativeEvt.action == android.view.KeyEvent.ACTION_UP)) {
                        return@onPreviewKeyEvent emu.inputMapper.onKeyEvent(nativeEvt)
                    }
                    false
                }
                .pointerInput(Unit) {
                    detectSpatialPointerEvent(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                    ) { infos ->
                        val hoveredEntity = infos.firstOrNull { it.targetedEntity != null }?.targetedEntity
                        animState.lastHoveredEntity = hoveredEntity
                        animState.pool?.onSystemHoverEntity(hoveredEntity)
                        false
                    }
                }
                .pointerInput(density, lengthConverter) {
                    var activeDragMode = 0 // 0=none, 1=dock, 2=mario, 3=pool_or_tv, 4=pull_media, 5=pull_amiibo, 6=pull_console
                    var pullAccumX = 0f
                    var pullAccumY = 0f
                    var pullAccumZ = 0f
                    var pullTriggered = false
                    var gestureTarget: Entity? = null
                    var totalMovedMeters = 0f
                    var didScale = false
                    val dockedConsolePosLookup: (PlatformType) -> Vec3? = { p ->
                        if (p == controller.immersiveDockState.dockedConsole) {
                            val liveDk = animState.pool?.currentDockBodyState()
                            val dPos = liveDk?.pos ?: dockPos
                            val dYaw = liveDk?.yawDeg ?: dockYawDeg
                            animState.rig?.dockMediaSlotWorldPos(dPos, dYaw, p)
                        } else {
                            null
                        }
                    }
                    val handleSpatialTap: (Entity) -> Unit = { t ->
                        val gateRig = animState.splashGateRig
                        if (controller.splashGatePhase != SplashGatePhase.COMPLETED) {
                            if (controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE && gateRig != null &&
                                gateRig.isGateOrDoorEntity(t)
                            ) {
                                controller.triggerPushOpenMuseumDoor()
                            }
                        } else {
                            val rig = animState.rig
                            val physBtn = rig?.resolveDockPhysicalButton(t)
                            if (physBtn != null) {
                                rig.triggerDockButtonPress(physBtn)
                                controller.audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
                                when (physBtn) {
                                    DockPhysicalButton.APPEARANCE -> {
                                        controller.dockControlActiveTab = 0
                                        toggleDockControlPlanarWindow()
                                    }
                                    DockPhysicalButton.SETTINGS -> {
                                        controller.dockControlActiveTab = 3
                                        toggleDockControlPlanarWindow()
                                    }
                                }
                            } else if (!isAttachmentUi(t, rig)) {
                                when {
                                    rig?.isDescendantOf(t, rig.galaxyExitBeaconRoot) == true -> {
                                        controller.exitCartridgeGalaxyInImmersive()
                                    }
                                    rig?.isDescendantOf(t, rig.marioBlockRoot) == true -> {
                                        controller.triggerMarioBlockNextBatch(activeTotalBatches)
                                    }
                                    rig?.isDescendantOf(t, rig.currentDockedMediaEntity()) == true -> {
                                        triggerAnimatedCartridgeEject()
                                    }
                                    rig?.isDescendantOf(t, rig.currentDockedAmiiboEntity()) == true -> {
                                        val oldId = controller.immersiveDockState.dockedAmiibo?.id
                                        val slotPos = rig.dockAmiiboWorldPos(dockPos, dockYawDeg)
                                        if (oldId != null) animState.pool?.repositionAmiiboAboveDock(oldId, slotPos)
                                        controller.tryRemoveAmiiboInImmersive()
                                    }
                                    rig?.isDescendantOf(t, rig.currentDockedConsoleEntity()) == true -> {
                                        triggerAnimatedConsoleEject()
                                    }
                                    rig?.isDescendantOf(t, rig.dockRoot) == true -> {
                                        dockDrawer = DockSubDrawer.NONE
                                        toggleDockControlPlanarWindow()
                                        controller.audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
                                    }
                                    rig?.isDescendantOf(t, rig.tvRoot) == true -> {
                                        val next = !(controller.tvWingsVisible || controller.inGameMenuOpen)
                                        controller.tvWingsVisible = next
                                        controller.inGameMenuOpen = next
                                        if (next && controller.dockControlWindowOpen) {
                                            controller.dockControlWindowOpen = false
                                            scope.launch { runCatching { navigator.closeWindowContainer(DOCK_CONTROL_WINDOW_ID, null) } }
                                        }
                                        controller.audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
                                    }
                                    else -> {
                                        animState.pool?.handleEntityTap(
                                            entity = t,
                                            onTapConsole = { controller.dockConsoleInImmersive(it) },
                                            onTapAmiibo = { controller.dockAmiiboInImmersive(it) },
                                            onTapGame = { controller.insertMediaInImmersive(it) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val endPoolDrag: (Boolean) -> Unit = { canceled ->
                        val wasTap = !canceled && !didScale && totalMovedMeters < 0.028f && !pullTriggered
                        val tapEnt = gestureTarget
                        animState.isScalingTv = false
                        if (activeDragMode == 3) {
                            animState.pool?.handleBodyDragEnd(
                                canceled = canceled || wasTap,
                                dockPos = dockPos,
                                dockedConsole = controller.immersiveDockState.dockedConsole,
                                onDockConsole = { controller.dockConsoleInImmersive(it) },
                                onDockAmiibo = { controller.dockAmiiboInImmersive(it) },
                                onInsertGame = { controller.insertMediaInImmersive(it) },
                                showcaseConsolePosLookup = dockedConsolePosLookup,
                            )
                        }
                        if (wasTap && tapEnt != null) {
                            handleSpatialTap(tapEnt)
                        }
                        activeDragMode = 0
                        pullAccumX = 0f
                        pullAccumY = 0f
                        pullAccumZ = 0f
                        pullTriggered = false
                        gestureTarget = null
                        totalMovedMeters = 0f
                        didScale = false
                    }
                    // Unified single-channel `pico spatial ml` transform gesture (handles tap + continuous 3D drag + two-hand TV scale with zero gesture competition!)
                    detectSpatialTransformGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        constraintsRotationAxis = null,
                        onTransformBegin = {
                            pullAccumX = 0f; pullAccumY = 0f; pullAccumZ = 0f; pullTriggered = false
                            activeDragMode = 0
                            gestureTarget = animState.lastHoveredEntity
                            totalMovedMeters = 0f
                            didScale = false
                        },
                        onTransformEnd = { endPoolDrag(false) },
                        onTransformCancel = { endPoolDrag(true) },
                        onTransform = { transformValue ->
                            val target = transformValue.targetEntity ?: gestureTarget
                            if (target != null) gestureTarget = target
                            if (controller.splashGatePhase != SplashGatePhase.COMPLETED) {
                                if (controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE &&
                                    animState.splashGateRig?.isGateOrDoorEntity(target) == true
                                ) {
                                    controller.triggerPushOpenMuseumDoor()
                                }
                                return@detectSpatialTransformGesture
                            }
                            val rig = animState.rig
                            val pool = animState.pool
                            val d = transformValue.dragAmount
                            val factor = transformValue.scaleValue
                            val hasScaleChange = factor.isFinite() && factor != 1.0f && factor in 0.5f..2.0f &&
                                abs(factor - 1.0f) > 0.004f

                            if (activeDragMode == 0 && target != null && !isAttachmentUi(target, rig)) {
                                activeDragMode = when {
                                    rig?.isDescendantOf(target, rig.galaxyExitBeaconRoot) == true -> 7
                                    rig?.isDescendantOf(target, rig.currentDockedMediaEntity()) == true -> 4
                                    rig?.isDescendantOf(target, rig.currentDockedAmiiboEntity()) == true -> 5
                                    rig?.isDescendantOf(target, rig.currentDockedConsoleEntity()) == true -> 6
                                    rig?.isDescendantOf(target, rig.dockRoot) == true && !isDockedChild(target, rig) && pool?.handleDockDragStart() == true -> 3
                                    rig?.isDescendantOf(target, rig.marioBlockRoot) == true -> 2
                                    rig?.isDescendantOf(target, rig.tvRoot) == true && pool?.handleTvDragStart() == true -> 3
                                    pool?.handleBodyDragStart(target) {
                                        controller.grabCrossPlatformCartInImmersive(it)
                                    } == true -> 3
                                    else -> 0
                                }
                            }

                            // Two-hand pinch-scale on the 3D TV or any floating 3D ambient toy!
                            if (hasScaleChange && activeDragMode == 3 && pool?.isDraggingTv() == true) {
                                didScale = true
                                animState.isScalingTv = true
                                animState.userMovedDockOrTv = true
                                animState.dockManuallyMoved = false
                                tvScale = (tvScale * factor).coerceIn(0.55f, 2.20f)
                                return@detectSpatialTransformGesture
                            }
                            if (hasScaleChange && activeDragMode == 3 && pool?.isDraggingAmbientToy() == true) {
                                didScale = true
                                pool.scaleDraggedAmbientToy(factor)
                                return@detectSpatialTransformGesture
                            }

                            if (!d.x.isFinite() || !d.y.isFinite() || !d.z.isFinite()) return@detectSpatialTransformGesture
                            if (d.x == 0f && d.y == 0f && d.z == 0f) return@detectSpatialTransformGesture

                            val dx = with(density) {
                                lengthConverter.dpToLength(d.x.toDp(), LengthUnit.Meters)
                            }.coerceIn(-0.4f, 0.4f)
                            val dy = -with(density) {
                                lengthConverter.dpToLength(d.y.toDp(), LengthUnit.Meters)
                            }.coerceIn(-0.4f, 0.4f)
                            val dz = with(density) {
                                lengthConverter.dpToLength(d.z.toDp(), LengthUnit.Meters)
                            }.coerceIn(-0.4f, 0.4f)
                            totalMovedMeters += sqrt(dx * dx + dy * dy + dz * dz)

                            when (activeDragMode) {
                                4 -> {
                                    if (!pullTriggered) {
                                        pullAccumX += dx; pullAccumY += dy; pullAccumZ += dz
                                        val dist = sqrt(pullAccumX * pullAccumX + pullAccumY * pullAccumY + pullAccumZ * pullAccumZ)
                                        if (dist >= 0.03f) {
                                            pullTriggered = true
                                            triggerAnimatedCartridgeEject()
                                        }
                                    }
                                }
                                5 -> {
                                    if (!pullTriggered) {
                                        pullAccumX += dx; pullAccumY += dy; pullAccumZ += dz
                                        val dist = sqrt(pullAccumX * pullAccumX + pullAccumY * pullAccumY + pullAccumZ * pullAccumZ)
                                        if (dist >= 0.08f) {
                                            pullTriggered = true
                                            val oldId = controller.immersiveDockState.dockedAmiibo?.id
                                            val slotPos = rig?.dockAmiiboWorldPos(dockPos, dockYawDeg)
                                            if (oldId != null && slotPos != null) pool?.repositionAmiiboAboveDock(oldId, slotPos)
                                            controller.tryRemoveAmiiboInImmersive()
                                        }
                                    }
                                }
                                6 -> {
                                    if (!pullTriggered) {
                                        pullAccumX += dx; pullAccumY += dy; pullAccumZ += dz
                                        val dist = sqrt(pullAccumX * pullAccumX + pullAccumY * pullAccumY + pullAccumZ * pullAccumZ)
                                        // For PS1 (disc sits beneath closed lid), pulling up on the PS1 shell ejects the disc cleanly!
                                        val isPs1WithDisc = controller.immersiveDockState.dockedConsole == PlatformType.PS1 &&
                                            controller.immersiveDockState.insertedGameId != null
                                        if (isPs1WithDisc && dist >= 0.035f) {
                                            pullTriggered = true
                                            triggerAnimatedCartridgeEject()
                                        } else if (dist >= 0.08f) {
                                            pullTriggered = true
                                            triggerAnimatedConsoleEject()
                                        }
                                    }
                                }
                                7 -> {
                                    if (!pullTriggered) {
                                        pullAccumX += dx; pullAccumY += dy; pullAccumZ += dz
                                        val dist = sqrt(pullAccumX * pullAccumX + pullAccumY * pullAccumY + pullAccumZ * pullAccumZ)
                                        if (dist >= 0.04f) {
                                            pullTriggered = true
                                            controller.exitCartridgeGalaxyInImmersive()
                                        }
                                    }
                                }
                                2 -> {
                                    // Smooth gesture drag on Mario ? Block (>2.5cm moves it freely; crisp tap still flips page!)
                                    if (!pullTriggered) {
                                        pullAccumX += dx; pullAccumY += dy; pullAccumZ += dz
                                        val dist = sqrt(pullAccumX * pullAccumX + pullAccumY * pullAccumY + pullAccumZ * pullAccumZ)
                                        if (dist >= 0.025f) {
                                            pullTriggered = true
                                        }
                                    }
                                    if (pullTriggered) {
                                        marioBlockUserPlaced = true
                                        val a = animState.currentStageAnchor
                                        marioBlockPos = Vec3(
                                            (marioBlockPos.x + dx).coerceIn(a.headPos.x - 6.0f, a.headPos.x + 6.0f),
                                            (marioBlockPos.y + dy).coerceIn(a.floorY + 0.15f, a.floorY + 3.80f),
                                            (marioBlockPos.z + dz).coerceIn(a.headPos.z - 6.0f, a.headPos.z + 6.0f),
                                        )
                                    }
                                }
                                3 -> {
                                    if (pool?.isDraggingTv() == true) {
                                        animState.userMovedDockOrTv = true
                                        animState.dockManuallyMoved = false
                                    } else if (pool?.isDraggingDock() == true) {
                                        animState.userMovedDockOrTv = true
                                        animState.dockManuallyMoved = true
                                    }
                                    val liveDkPos = pool?.currentDockBodyState()?.pos ?: dockPos
                                    val liveDkYaw = pool?.currentDockBodyState()?.yawDeg ?: dockYawDeg
                                    pool?.handleBodyDrag(
                                        entity = target,
                                        dx = dx,
                                        dy = dy,
                                        dz = dz,
                                        headPos = animState.lastLocalHeadPos,
                                        dockPos = liveDkPos,
                                        dockYawDeg = liveDkYaw,
                                        dockedConsole = controller.immersiveDockState.dockedConsole,
                                        onGrabCrossPlatformGame = { controller.grabCrossPlatformCartInImmersive(it) },
                                        showcaseConsolePosLookup = dockedConsolePosLookup,
                                        dockConsoleSlotWorld = rig?.dockConsoleWorldPos(liveDkPos, liveDkYaw),
                                        dockAmiiboSlotWorld = rig?.dockAmiiboWorldPos(liveDkPos, liveDkYaw),
                                        floorY = animState.currentStageAnchor.floorY,
                                        onAutoDockConsole = { plat ->
                                            activeDragMode = 0
                                            controller.dockConsoleInImmersive(plat)
                                        },
                                        onAutoDockAmiibo = { sel ->
                                            activeDragMode = 0
                                            controller.dockAmiiboInImmersive(sel)
                                        },
                                        onAutoInsertGame = { game ->
                                            activeDragMode = 0
                                            controller.insertMediaInImmersive(game)
                                        },
                                    )
                                }
                            }
                        },
                    )
                },
            initial = { content, _ ->
                // Stage world-origin reference (Y = 0f is PICO's calibrated real physical floor)
                // and live camera AnchorEntity (same pattern as pico music player's ImmersiveMusicStageWindow).
                val stageOrigin = Entity().apply {
                    setName("space1up_stage_origin")
                    components.set(TransformComponent())
                }.also(content::addEntity)
                animState.stageOriginEntity = stageOrigin

                val camAnchor = runCatching {
                    AnchorEntity(AnchorTarget.createCameraTarget()).also {
                        content.addEntity(it)
                    }
                }.getOrNull()
                animState.headAnchorEntity = camAnchor

                // Cinema 3-Point Studio Lighting (Warm Key + Cool Rim + Soft Uplight Fill)
                // Balanced 360-degree 4-point museum studio lighting so models stay bright & dimensional from any facing direction
                Entity().apply {
                    setName("stage_key_light_front_right")
                    components.set(TransformComponent())
                    components.set(DirectionalLightComponent(Color4(1.0f, 0.97f, 0.92f, 1f), 2.55f, false))
                    components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-36f, 35f, 0f))
                }.also(content::addEntity)
                Entity().apply {
                    setName("stage_fill_light_front_left")
                    components.set(TransformComponent())
                    components.set(DirectionalLightComponent(Color4(0.94f, 0.96f, 1.0f, 1f), 1.75f, false))
                    components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-32f, -45f, 0f))
                }.also(content::addEntity)
                Entity().apply {
                    setName("stage_rim_light_back_left")
                    components.set(TransformComponent())
                    components.set(DirectionalLightComponent(Color4(0.86f, 0.93f, 1.0f, 1f), 1.55f, false))
                    components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-30f, -140f, 0f))
                }.also(content::addEntity)
                Entity().apply {
                    setName("stage_rim_light_back_right")
                    components.set(TransformComponent())
                    components.set(DirectionalLightComponent(Color4(1.0f, 0.95f, 0.88f, 1f), 1.55f, false))
                    components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-28f, 140f, 0f))
                }.also(content::addEntity)

                // 3D Museum Entrance Gate Rig (Closed Double Doors + Protruding 2D Directory Blade + Fly-Out Props)
                val gateRig = SplashGateRig { ent -> content.addEntity(ent) }
                animState.splashGateRig = gateRig
                splashGateRigState = gateRig

                // Doorway prompt, 2D blade & remember checkbox removed for a clean 3D museum entrance gate
                animState.gatePromptEntity = null
                animState.gateRememberEntity = null
                animState.gateBladeEntity = null

                val gateVisibleOnStart = controller.splashGatePhase != SplashGatePhase.COMPLETED
                gateRig.setGateVisible(showGate = gateVisibleOnStart && animState.handPermissionFlowResolved)

                // Scene Rig (TV + 4-Skin Dock + Mario ? Block)
                val rig = ImmersiveSceneRig(assetManager = context.assets) { ent -> content.addEntity(ent) }
                rig.buildBaseRig(controller.tvSkin, controller.dockSkin)
                animState.rig = rig
                sceneRigState = rig
                if (gateVisibleOnStart) {
                    rig.tvRoot.enabled = false
                    rig.dockRoot.enabled = false
                    rig.marioBlockRoot.enabled = false
                }

                // Unified Left (+20°) & Right (-20°) angled wing panels beside the 3D TV (toggled by tapping TV)
                animState.tvLeftWingEntity = Entity().apply {
                    enabled = false
                    components.set(TransformComponent(Vector3(-0.7f, 1.15f, -1.2f), EulerAngles(), Vector3(0f, 0f, 0f)))
                    components.set(tvLeftWingPanel)
                }.also { content.addEntity(it) }

                animState.tvRightWingEntity = Entity().apply {
                    enabled = false
                    components.set(TransformComponent(Vector3(0.7f, 1.15f, -1.2f), EulerAngles(), Vector3(0f, 0f, 0f)))
                    components.set(tvRightWingPanel)
                }.also { content.addEntity(it) }

                // Permanently parked off-stage empty entity (Demo Mode text is a pure 3D quad under dockRoot!)
                animState.dockFrontEntity = Entity().apply {
                    enabled = false
                    components.set(TransformComponent(Vector3(0f, -10f, 0f), EulerAngles(), Vector3(0f, 0f, 0f)))
                    components.set(dockFrontBevelPanel)
                }.also { content.addEntity(it) }

                // Removed floating "🧱 ? 砖块 1/1" status bar above dock per user request
                animState.statusHintEntity = Entity().apply {
                    enabled = false
                    components.set(TransformComponent(Vector3(0f, 0.14f, 0.12f), EulerAngles(), Vector3(0f, 0f, 0f)))
                    components.set(statusHintPanel)
                }.also { rig.dockRoot.addChild(it) }

                // Detached from rotating marioBlockRoot so the page badge billboards cleanly toward user
                animState.marioPageBadgeEntity = Entity().apply {
                    enabled = false
                    components.set(TransformComponent(Vector3(0f, 1.55f, -0.65f), EulerAngles(), Vector3(0f, 0f, 0f)))
                    components.set(marioPageBadgePanel)
                }.also { content.addEntity(it) }

                animState.focusedItemTagEntity = Entity().apply {
                    enabled = false
                    components.set(TransformComponent(Vector3(0f, 1.0f, -1.0f), EulerAngles(), Vector3(0f, 0f, 0f)))
                    components.set(focusedItemTagPanel)
                }.also { content.addEntity(it) }

                // Kotodama-ported Zero-G Engine (Consoles, Cartridges, Dioramas + 3D TV)
                val pool = ImmersiveZeroGPoolEngine(appContext = context) { ent -> content.addEntity(ent) }
                pool.onToggleFavoriteByFist = { game ->
                    controller.toggleFavorite(game.id)
                    val nowFav = controller.games.firstOrNull { it.id == game.id }?.isFavorite == true
                    controller.audio.playSfx(if (nowFav) SfxKind.EASTER_COIN else SfxKind.CART_EJECT)
                    controller.statusToast = if (nowFav) "❤️ 已加入收藏：《${game.title}》" else "已取消收藏：《${game.title}》"
                    nowFav
                }
                pool.setPoolVisible(!gateVisibleOnStart)
                pool.preloadSharedAssets()
                pool.onZeroGBounceChime = { _, pos ->
                    controller.audio.playSfx(SfxKind.ZERO_G_BOUNCE_CHIME, pos, controller.audioRoute)
                }
                pool.onPlayGunSfx = { sfx, pos ->
                    controller.audio.playSfx(sfx, pos, controller.audioRoute)
                }
                val (initDockPos, initDockYaw) = StageFloorLayout.computeDockPose(animState.currentStageAnchor)
                val (initTvPos, _) = StageFloorLayout.computeTvPose(animState.currentStageAnchor, controller.tvSkin)
                dockPos = initDockPos
                dockYawDeg = initDockYaw
                marioBlockPos = StageFloorLayout.computeMarioBlockPos(animState.currentStageAnchor)
                pool.bindTvEntity(
                    tvRoot = rig.tvRoot,
                    initialPos = initTvPos,
                    skin = controller.tvSkin,
                    scale = tvScale,
                    headPos = animState.lastLocalHeadPos,
                    ignoredUiSubtree = null,
                )
                pool.bindDockEntity(
                    dockRoot = rig.dockRoot,
                    initialPos = dockPos,
                    initialYawDeg = dockYawDeg,
                )
                animState.pool = pool

                val dock = controller.immersiveDockState
                pool.rebuildPoolForStage(
                    stage = dock.stage,
                    dockedConsole = dock.dockedConsole,
                    payloads = buildCurrentPayloads(),
                    batchIndex = dock.currentBatchIndex,
                    batchLimit = controller.zeroGBatchLimit,
                    dockAnchor = dockPos,
                    stageAnchor = animState.currentStageAnchor,
                )
                pool.spawnAmbientGameToys(animState.currentStageAnchor)
                pool.setPoolVisible(!gateVisibleOnStart)
                activeTotalBatches = pool.activeTotalBatches

                // Attach PICO Spatial Audio to TV Root
                controller.emulator.attachSpatialEntity(rig.tvRoot, controller.audioRoute == AudioRouteMode.TV_SPATIAL)

                // Start 90Hz VSync loop
                val cb = object : Choreographer.FrameCallback {
                    override fun doFrame(frameTimeNanos: Long) {
                        if (animState.isDisposed) return
                        Choreographer.getInstance().postFrameCallback(this)
                        val dt = if (animState.lastFrameNs == 0L) 1f / 90f else ((frameTimeNanos - animState.lastFrameNs) / 1e9f).coerceIn(0.002f, 0.06f)
                        animState.lastFrameNs = frameTimeNanos
                        animState.elapsedSec += dt

                        // Step gameplay when in PLAYING stage
                        val isPlayingNow = controller.immersiveDockState.stage == ImmersiveStage.PLAYING
                        if (isPlayingNow) {
                            controller.stepGameplayFrame()
                        }

                        // Resolve user's live head position & forward gaze in Stage world-origin space
                        // (Y = 0f is PICO's calibrated real physical floor), matching pico music player.
                        animState.hmdReadAttempts++
                        val camAnchor = animState.headAnchorEntity
                        val stageOrigin = animState.stageOriginEntity
                        val camAnchorPose: Pair<Vec3, Vec3>? = if (camAnchor != null && stageOrigin != null) {
                            runCatching {
                                val p = camAnchor.convertPositionTo(Vector3(0f, 0f, 0f), stageOrigin)
                                val r = camAnchor.convertRotationTo(Quat.identity(), stageOrigin).normalize()
                                val validFinite = p.x.isFinite() && p.y.isFinite() && p.z.isFinite() &&
                                    r.x.isFinite() && r.y.isFinite() && r.z.isFinite() && r.w.isFinite()
                                // Only trust CameraAnchor when it reports a real standing/seated eye height above
                                // PICO's physical floor (0.45m..2.35m); never let an unpopulated (0, 0, 0) override HMDProvider!
                                val hasValidEyeHeight = p.y in 0.45f..2.35f
                                if (animState.hmdReadAttempts == 1 || animState.hmdReadAttempts == 30) {
                                    Log.i("Space1UPGate", "CameraAnchor raw pos=(${p.x}, ${p.y}, ${p.z}) validEye=$hasValidEyeHeight")
                                }
                                if (validFinite && hasValidEyeHeight) {
                                    val f = r.rotateVector(Vector3(0f, 0f, -1f))
                                    Vec3(p.x, p.y, p.z) to Vec3(f.x, f.y, f.z)
                                } else {
                                    null
                                }
                            }.getOrNull()
                        } else {
                            null
                        }

                        val hmdPose = if (camAnchorPose == null) {
                            runCatching { hmd.latestData?.hmdPose }.getOrNull()
                        } else {
                            null
                        }
                        val hasValidFallbackHmd = hmdPose != null &&
                            hmdPose.position.x.isFinite() &&
                            hmdPose.position.y.isFinite() &&
                            hmdPose.position.z.isFinite() &&
                            (
                                hmdPose.position.x * hmdPose.position.x +
                                    hmdPose.position.y * hmdPose.position.y +
                                    hmdPose.position.z * hmdPose.position.z > 1e-4f
                                )
                        val hasValidHmd = camAnchorPose != null || hasValidFallbackHmd
                        val headPos: Vec3
                        val headFwd: Vec3
                        if (camAnchorPose != null) {
                            headPos = camAnchorPose.first
                            headFwd = camAnchorPose.second
                        } else if (hasValidFallbackHmd) {
                            val rawHeadPos = hmdPose!!.position.let { Vec3(it.x, it.y, it.z) }
                            val rawHeadFwd = SpatialQuatMath.rotateVector(hmdPose.rotation, Vector3(0f, 0f, -1f)).let {
                                Vec3(it.x, it.y, it.z)
                            }
                            headPos = pool.worldToRootLocalVec3(rawHeadPos)
                            headFwd = pool.worldDirectionToRootLocal(rawHeadPos, rawHeadFwd)
                        } else {
                            headPos = Vec3(0f, 1.35f, 0f)
                            headFwd = Vec3(0f, 0f, -1f)
                        }
                        animState.lastLocalHeadPos = headPos

                        val localPlanes = pool.convertPlanesToRootLocal(roomPlaneBridge.planes)
                        val liveAnchor = StageFloorLayout.resolveAnchor(headPos, headFwd, localPlanes)
                        animState.currentStageAnchor = liveAnchor

                        val shouldAnchorOnFirstHmd = hasValidHmd && !animState.hasAnchoredToHmd
                        val shouldAnchorOnFloor = liveAnchor.hasDetectedFloorPlane &&
                            !animState.hasAnchoredToFloorPlane &&
                            !animState.userMovedDockOrTv
                        if (shouldAnchorOnFirstHmd || shouldAnchorOnFloor) {
                            if (hasValidHmd) animState.hasAnchoredToHmd = true
                            if (liveAnchor.hasDetectedFloorPlane) animState.hasAnchoredToFloorPlane = true
                            val (nextDockPos, nextDockYaw) = StageFloorLayout.computeDockPose(liveAnchor)
                            val (nextTvPos, _) = StageFloorLayout.computeTvPose(liveAnchor, controller.tvSkin)
                            dockPos = nextDockPos
                            dockYawDeg = nextDockYaw
                            marioBlockPos = StageFloorLayout.computeMarioBlockPos(liveAnchor)
                            pool.resetTvPose(nextTvPos, headPos)
                            pool.reanchorPoolItems(nextDockPos, liveAnchor)
                            if (controller.splashGatePhase == SplashGatePhase.ENTERING || controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE) {
                                animState.gateAnchoredPose = SplashGateMath.computeGatePose(liveAnchor)
                                animState.gateStageAnchor = liveAnchor
                            }
                            Log.i(
                                "Space1UPStage",
                                "Anchored stage: src=${if (camAnchorPose != null) "CameraAnchor" else "HMDProvider"} " +
                                    "head=(${String.format("%.2f", liveAnchor.headPos.x)}, ${String.format("%.2f", liveAnchor.headPos.y)}, ${String.format("%.2f", liveAnchor.headPos.z)}) " +
                                    "floorY=${String.format("%.2f", liveAnchor.floorY)} yaw=${String.format("%.1f", liveAnchor.yawFacingUserDeg)} " +
                                    "detectedFloor=${liveAnchor.hasDetectedFloorPlane}",
                            )
                        }
                        // Continuous live floor re-snap during Splash Gate (matching Kotodama Duel's 1.5cm live floor convergence!)
                        if (liveAnchor.hasDetectedFloorPlane &&
                            (controller.splashGatePhase == SplashGatePhase.ENTERING || controller.splashGatePhase == SplashGatePhase.CLOSED_IDLE)
                        ) {
                            val curPose = animState.gateAnchoredPose
                            if (curPose != null && kotlin.math.abs(liveAnchor.floorY - curPose.first.y) > 0.015f) {
                                animState.gateAnchoredPose = Vec3(curPose.first.x, liveAnchor.floorY, curPose.first.z) to curPose.second
                                animState.gateStageAnchor = animState.gateStageAnchor?.copy(
                                    floorY = liveAnchor.floorY,
                                    hasDetectedFloorPlane = true,
                                ) ?: liveAnchor
                                Log.i("Space1UPStage", "Live-snapped gate floorY -> ${String.format("%.3f", liveAnchor.floorY)}")
                            }
                        }
                        // Adjust gate prompt & remember panels to the user's live eye height above real floor
                        val eyeAboveFloor = (liveAnchor.headPos.y - liveAnchor.floorY).coerceIn(0.85f, 1.95f)
                        val promptY = (eyeAboveFloor - 0.38f).coerceIn(0.54f, 1.18f)
                        val rememberY = (promptY - 0.36f).coerceAtLeast(0.14f)
                        animState.gatePromptEntity?.components?.get(TransformComponent::class.java)
                            ?.setPosition(Vector3(0f, promptY, 0.16f))
                        animState.gateRememberEntity?.components?.get(TransformComponent::class.java)
                            ?.setPosition(Vector3(0f, rememberY, 0.18f))

                        // Step 4-Act 3D Museum Gate choreography or normal 6-DOF Hall Physics
                        val tvSkin = controller.tvSkin
                        val dockState = controller.immersiveDockState
                        val gateRig = animState.splashGateRig
                        val gatePhase = controller.splashGatePhase
                        if (gatePhase != animState.lastSplashGatePhase) {
                            when (gatePhase) {
                                SplashGatePhase.ENTERING -> {
                                    animState.splashEntranceSec = 0f
                                    animState.splashFlyoutSec = 0f
                                    animState.splashExit2DSec = 0f
                                    animState.gateAnchoredPose = SplashGateMath.computeGatePose(liveAnchor)
                                    animState.gateStageAnchor = liveAnchor
                                    controller.playGateEntranceChime()
                                }
                                SplashGatePhase.OPENING_FLYOUT -> {
                                    animState.splashFlyoutSec = 0f
                                    // Refresh live head height + real floor height right when the user opens the gate,
                                    // preserving horizontal doorway orientation while adapting every flyout height dynamically!
                                    val baseAnchor = animState.gateStageAnchor ?: liveAnchor
                                    val refreshedFlyAnchor = baseAnchor.copy(
                                        headPos = Vec3(baseAnchor.headPos.x, liveAnchor.headPos.y, baseAnchor.headPos.z),
                                        floorY = liveAnchor.floorY,
                                        hasDetectedFloorPlane = baseAnchor.hasDetectedFloorPlane || liveAnchor.hasDetectedFloorPlane,
                                    )
                                    animState.gateStageAnchor = refreshedFlyAnchor
                                    val (freshTvPos, freshTvYaw) = StageFloorLayout.computeTvPose(refreshedFlyAnchor, tvSkin)
                                    val freshTvYawRad = Math.toRadians(freshTvYaw.toDouble())
                                    val freshDockFwdDist = 0.66f + 0.12f * (tvScale - 1f).coerceAtLeast(0f)
                                    val freshEyeY = refreshedFlyAnchor.headPos.y
                                        .coerceIn(refreshedFlyAnchor.floorY + 0.65f, refreshedFlyAnchor.floorY + 2.10f)
                                    val freshDockY = (freshTvPos.y - tvSkin.heightMeters * 0.5f * tvScale - 0.18f)
                                        .coerceIn(refreshedFlyAnchor.floorY + 0.30f, freshEyeY - 0.26f)
                                    val freshDockPos = Vec3(
                                        freshTvPos.x + sin(freshTvYawRad).toFloat() * freshDockFwdDist,
                                        freshDockY,
                                        freshTvPos.z + kotlin.math.cos(freshTvYawRad).toFloat() * freshDockFwdDist,
                                    )
                                    pool.resetTvPose(freshTvPos, refreshedFlyAnchor.headPos)
                                    pool.reanchorPoolItems(freshDockPos, refreshedFlyAnchor)
                                    Log.i(
                                        "Space1UPStage",
                                        "OPENING_FLYOUT live height refresh: headY=${String.format("%.2f", refreshedFlyAnchor.headPos.y)} " +
                                            "floorY=${String.format("%.2f", refreshedFlyAnchor.floorY)} tvY=${String.format("%.2f", freshTvPos.y)} " +
                                            "dockY=${String.format("%.2f", freshDockY)}",
                                    )
                                }
                                SplashGatePhase.EXITING_TO_2D -> animState.splashExit2DSec = 0f
                                else -> Unit
                            }
                            animState.lastSplashGatePhase = gatePhase
                        }

                        var flyDockScale = 1f
                        if (gatePhase != SplashGatePhase.COMPLETED && gateRig != null) {
                            val (gatePos, gateYawDeg) = animState.gateAnchoredPose ?: SplashGateMath.computeGatePose(liveAnchor).also {
                                animState.gateAnchoredPose = it
                            }
                            when (gatePhase) {
                                SplashGatePhase.ENTERING -> {
                                    rig.tvRoot.enabled = false
                                    rig.dockRoot.enabled = false
                                    rig.marioBlockRoot.enabled = false
                                    pool.setPoolVisible(false)
                                    animState.gatePromptEntity?.enabled = false
                                    animState.gateRememberEntity?.enabled = false
                                    animState.gateBladeEntity?.enabled = false
                                    if (!animState.handPermissionFlowResolved || !gateRig.isGateGlbReady) {
                                        // Hold entrance animation at t=0 until both permission dialog AND gate GLBs are ready!
                                        animState.splashEntranceSec = 0f
                                        gateRig.setGateVisible(false)
                                    } else {
                                        gateRig.setGateVisible(true)
                                        animState.splashEntranceSec += dt
                                        val done = gateRig.stepEntering(animState.splashEntranceSec, gatePos, gateYawDeg)
                                        if (done) {
                                            controller.completeGateEntrance()
                                        }
                                    }
                                }
                                SplashGatePhase.CLOSED_IDLE -> {
                                    rig.tvRoot.enabled = false
                                    rig.dockRoot.enabled = false
                                    rig.marioBlockRoot.enabled = false
                                    pool.setPoolVisible(false)
                                    if (!animState.handPermissionFlowResolved) {
                                        gateRig.setGateVisible(false)
                                        animState.gatePromptEntity?.enabled = false
                                        animState.gateRememberEntity?.enabled = false
                                        animState.gateBladeEntity?.enabled = false
                                    } else {
                                        gateRig.setGateVisible(true)
                                        animState.gatePromptEntity?.enabled = true
                                        animState.gateRememberEntity?.enabled = true
                                        animState.gateBladeEntity?.enabled = true
                                        gateRig.syncClosedIdle(gatePos, gateYawDeg, animState.elapsedSec)
                                    }
                                }
                                SplashGatePhase.OPENING_FLYOUT -> {
                                    animState.gatePromptEntity?.enabled = false
                                    animState.gateRememberEntity?.enabled = false
                                    animState.gateBladeEntity?.enabled = false
                                    animState.splashFlyoutSec += dt
                                    val tSec = animState.splashFlyoutSec
                                    val flyAnchor = animState.gateStageAnchor ?: liveAnchor
                                    val done = gateRig.stepOpeningFlyout(
                                        elapsedSec = tSec,
                                        gatePos = gatePos,
                                        gateYawDeg = gateYawDeg,
                                        forwardXZ = flyAnchor.forwardXZ,
                                        rightXZ = flyAnchor.rightXZ,
                                    )
                                    val showHardware = tSec >= SplashGateMath.HARDWARE_FLYOUT_START_SEC
                                    rig.tvRoot.enabled = showHardware
                                    rig.dockRoot.enabled = showHardware
                                    rig.marioBlockRoot.enabled = showHardware && dockState.isMarioBlockVisible(activeTotalBatches)
                                    pool.setPoolVisible(showHardware)

                                    if (showHardware) {
                                        val portalOrigin = Vec3(gatePos.x, gatePos.y + 0.92f, gatePos.z)
                                        val (tvTargetPos, tvTargetYaw) = StageFloorLayout.computeTvPose(flyAnchor, tvSkin)
                                        // Fly the Dock DIRECTLY to its final front-of-TV resting spot (zero secondary slide after opening!)
                                        val tvYawRadFly = Math.toRadians(tvTargetYaw.toDouble())
                                        val tvFwdXFly = sin(tvYawRadFly).toFloat()
                                        val tvFwdZFly = kotlin.math.cos(tvYawRadFly).toFloat()
                                        val dockFwdDistFly = 0.66f + 0.12f * (tvScale - 1f).coerceAtLeast(0f)
                                        val flyEyeY = flyAnchor.headPos.y
                                            .coerceIn(flyAnchor.floorY + 0.65f, flyAnchor.floorY + 2.10f)
                                        val dockTargetYFly = (tvTargetPos.y - tvSkin.heightMeters * 0.5f * tvScale - 0.18f)
                                            .coerceIn(flyAnchor.floorY + 0.30f, flyEyeY - 0.26f)
                                        val dockTargetPos = Vec3(
                                            tvTargetPos.x + tvFwdXFly * dockFwdDistFly,
                                            dockTargetYFly,
                                            tvTargetPos.z + tvFwdZFly * dockFwdDistFly,
                                        )
                                        val dockTargetYaw = tvTargetYaw
                                        val tvTopYFly = tvTargetPos.y + tvSkin.heightMeters * 0.5f * tvScale
                                        val marioTargetPos = Vec3(
                                            x = dockTargetPos.x + tvFwdXFly * 0.10f,
                                            y = kotlin.math.max(dockTargetPos.y + 0.68f, tvTopYFly + 0.14f),
                                            z = dockTargetPos.z + tvFwdZFly * 0.10f,
                                        )
                                        if (tSec < SplashGateMath.HARDWARE_FLYOUT_END_SEC) {
                                            val hwProgress = ((tSec - SplashGateMath.HARDWARE_FLYOUT_START_SEC) /
                                                (SplashGateMath.HARDWARE_FLYOUT_END_SEC - SplashGateMath.HARDWARE_FLYOUT_START_SEC)).coerceIn(0f, 1f)
                                            val sEased = SplashGateMath.easeOutCubic(hwProgress)
                                            flyDockScale = 0.22f + 0.78f * sEased
                                            val flyDockPos = SplashGateMath.sampleFlyoutArc(
                                                start = Vec3(portalOrigin.x, portalOrigin.y - 0.14f, portalOrigin.z),
                                                target = dockTargetPos,
                                                arcLiftY = 0.14f,
                                                arcSideOffset = Vec3(),
                                                progress01 = hwProgress,
                                            )
                                            val flyDockYaw = dockTargetYaw + (1f - sEased) * 18f
                                            pool.syncDockPoseFromExternal(flyDockPos, flyDockYaw)
                                            dockPos = flyDockPos
                                            dockYawDeg = flyDockYaw
                                            marioBlockPos = SplashGateMath.sampleFlyoutArc(
                                                start = Vec3(portalOrigin.x, portalOrigin.y + 0.24f, portalOrigin.z),
                                                target = marioTargetPos,
                                                arcLiftY = 0.28f,
                                                arcSideOffset = Vec3(),
                                                progress01 = hwProgress,
                                            )
                                            marioBlockScale = 0.25f + 0.75f * sEased
                                            pool.updateTvDimensions(tvSkin, tvScale)
                                            pool.applySplashFlyoutLerp(
                                                elapsedSec = tSec,
                                                portalOrigin = portalOrigin,
                                                forwardXZ = flyAnchor.forwardXZ,
                                                rightXZ = flyAnchor.rightXZ,
                                                tvTargetPos = tvTargetPos,
                                                tvTargetYawDeg = tvTargetYaw,
                                                tvTargetScale = tvScale,
                                            )
                                        } else {
                                            pool.syncDockPoseFromExternal(dockTargetPos, dockTargetYaw)
                                            dockPos = dockTargetPos
                                            dockYawDeg = dockTargetYaw
                                            animState.committedTvForDockPos = tvTargetPos
                                            animState.committedTvForDockYaw = tvTargetYaw
                                            animState.committedTvForDockScale = tvScale
                                            marioBlockPos = marioTargetPos
                                            marioBlockScale = 1f
                                            flyDockScale = 1f
                                            pool.updateTvDimensions(tvSkin, tvScale)
                                            pool.stepFrame(
                                                dtRaw = dt,
                                                stage = dockState.stage,
                                                dockPos = dockTargetPos,
                                                dockedConsole = dockState.dockedConsole,
                                                userHeadPos = headPos,
                                                userHeadForward = headFwd,
                                                handData = runCatching { handTracking.latestData }.getOrNull(),
                                                controllerData = runCatching { controllerTracking.latestData }.getOrNull(),
                                                localRoomPlanes = localPlanes,
                                                floorY = liveAnchor.floorY,
                                                handSupportState = runCatching { handTracking.supportState.name }.getOrDefault("ERR"),
                                                ctrlSupportState = runCatching { controllerTracking.supportState.name }.getOrDefault("ERR"),
                                            )
                                        }
                                    }
                                    if (done) {
                                        rig.dockRoot.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, 1f, 1f))
                                        marioBlockScale = 1f
                                        controller.completeMuseumDoorFlyout()
                                    }
                                }
                                SplashGatePhase.EXITING_TO_2D -> {
                                    rig.tvRoot.enabled = false
                                    rig.dockRoot.enabled = false
                                    rig.marioBlockRoot.enabled = false
                                    pool.setPoolVisible(false)
                                    animState.gatePromptEntity?.enabled = false
                                    animState.gateRememberEntity?.enabled = false
                                    animState.gateBladeEntity?.enabled = false
                                    animState.splashExit2DSec += dt
                                    val done = gateRig.stepExitingTo2D(animState.splashExit2DSec, gatePos, gateYawDeg)
                                    if (done) {
                                        controller.completeExitTo2D()
                                        closeImmersiveTo2D()
                                    }
                                }
                                SplashGatePhase.COMPLETED -> Unit
                            }
                        } else {
                            animState.gatePromptEntity?.enabled = false
                            animState.gateRememberEntity?.enabled = false
                            animState.gateBladeEntity?.enabled = false
                            gateRig?.setGateVisible(showGate = false)
                            val isGalaxyMode = dockState.stage == ImmersiveStage.CARTRIDGE_GALAXY
                            rig.tvRoot.enabled = !isGalaxyMode
                            rig.dockRoot.enabled = !isGalaxyMode
                            pool.setAmbientToysVisible(!isGalaxyMode)
                            rig.updateGalaxyExitBeacon(isGalaxyMode, dockPos, SystemClock.uptimeMillis() / 1000f)
                            pool.setPoolVisible(true)
                            pool.updateTvDimensions(tvSkin, tvScale)
                            pool.stepFrame(
                                dtRaw = dt,
                                stage = dockState.stage,
                                dockPos = dockPos,
                                dockedConsole = dockState.dockedConsole,
                                userHeadPos = headPos,
                                userHeadForward = headFwd,
                                handData = runCatching { handTracking.latestData }.getOrNull(),
                                controllerData = runCatching { controllerTracking.latestData }.getOrNull(),
                                localRoomPlanes = localPlanes,
                                floorY = liveAnchor.floorY,
                                handSupportState = runCatching { handTracking.supportState.name }.getOrDefault("ERR"),
                                ctrlSupportState = runCatching { controllerTracking.supportState.name }.getOrDefault("ERR"),
                                showcaseConsolePosLookup = { p ->
                                    if (p == dockState.dockedConsole) rig.dockConsoleWorldPos(dockPos, dockYawDeg) else null
                                },
                            )
                        }

                        // Sync TV transform from live Kotodama body state, skin, and Aspect Ratio
                        if (animState.lastBuiltTvSkinRef != tvSkin) {
                            animState.lastBuiltTvSkinRef = tvSkin
                            animState.lastBitmapRef = null
                            animState.showingNoSignal = true
                        }
                        val heldMediaGame = (pool.activeDraggedPayload() as? PoolItemPayload.MediaItem)?.game
                        val gateShowingPvm = gatePhase == SplashGatePhase.CLOSED_IDLE || gatePhase == SplashGatePhase.ENTERING
                        if (gateShowingPvm) {
                            val videoPool = controller.games.filter { it.hasPreviewVideo }.ifEmpty {
                                controller.games.filter { it.platform == PlatformType.GBA }.ifEmpty { controller.games }
                            }
                            animState.gatePvmClipElapsedSec += dt
                            val finished = previewVideoPlayer.completedTick != animState.gatePvmLastCompletedTick
                            if (animState.gatePvmGame == null || finished || animState.gatePvmClipElapsedSec >= 14f) {
                                animState.gatePvmLastCompletedTick = previewVideoPlayer.completedTick
                                animState.gatePvmClipElapsedSec = 0f
                                if (videoPool.isNotEmpty()) {
                                    val prevId = animState.gatePvmGame?.id
                                    val choices = if (videoPool.size > 1 && prevId != null) {
                                        videoPool.filterNot { it.id == prevId }
                                    } else {
                                        videoPool
                                    }
                                    animState.gatePvmGame = choices.random()
                                }
                            }
                            animState.gatePvmGame?.let { g ->
                                previewVideoPlayer.playGame(g, muted = true, loop = false)
                            }
                            val gateBmp = previewVideoPlayer.latestFrameBitmap
                            if (gateBmp != null && gateBmp !== animState.gatePvmLastBmpRef) {
                                animState.gatePvmLastBmpRef = gateBmp
                                runCatching {
                                    val nextTex = TextureResource.create(gateBmp)
                                    animState.splashGateRig?.updateGatePvmVideoTexture(nextTex)
                                    animState.screenTexQueue.addLast(nextTex)
                                    while (animState.screenTexQueue.size > 12) {
                                        runCatching { animState.screenTexQueue.removeFirst().close() }
                                    }
                                }
                            }

                            // Independently play random local preview videos on Right-Shelf GBC (0), Arcade (1), GBA (2)
                            for (slotIdx in 0 until 3) {
                                val player = gateRightPlayers[slotIdx]
                                animState.gateExtraElapsedSec[slotIdx] += dt
                                val slotDone = player.completedTick != animState.gateExtraCompletedTicks[slotIdx]
                                val maxClipSec = 11f + slotIdx * 2.5f
                                if (animState.gateExtraGames[slotIdx] == null || slotDone || animState.gateExtraElapsedSec[slotIdx] >= maxClipSec) {
                                    animState.gateExtraCompletedTicks[slotIdx] = player.completedTick
                                    animState.gateExtraElapsedSec[slotIdx] = 0f
                                    if (videoPool.isNotEmpty()) {
                                        val usedIds = buildSet {
                                            animState.gatePvmGame?.id?.let { add(it) }
                                            animState.gateExtraGames.forEach { it?.id?.let { id -> add(id) } }
                                        }
                                        // Match right-shelf hardware: slot 0 = GBC (prefer GB/GBC), slot 2 = GBA (prefer GBA), slot 1 = Arcade (all)
                                        val preferredPool = when (slotIdx) {
                                            0 -> videoPool.filter { it.platform == PlatformType.GBC || it.platform == PlatformType.GB }
                                            2 -> videoPool.filter { it.platform == PlatformType.GBA }
                                            else -> videoPool
                                        }.ifEmpty { videoPool }
                                        val choices = preferredPool.filterNot { it.id in usedIds }.ifEmpty { preferredPool }
                                        animState.gateExtraGames[slotIdx] = choices.random()
                                    }
                                }
                                animState.gateExtraGames[slotIdx]?.let { g ->
                                    player.playGame(g, muted = true, loop = false)
                                }
                                val slotBmp = player.latestFrameBitmap
                                if (slotBmp != null && slotBmp !== animState.gateExtraLastBmpRefs[slotIdx]) {
                                    animState.gateExtraLastBmpRefs[slotIdx] = slotBmp
                                    runCatching {
                                        val nextTex = TextureResource.create(slotBmp)
                                        animState.splashGateRig?.updateGateExtraScreenTexture(slotIdx, nextTex)
                                        animState.screenTexQueue.addLast(nextTex)
                                        while (animState.screenTexQueue.size > 12) {
                                            runCatching { animState.screenTexQueue.removeFirst().close() }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (animState.gatePvmGame != null) {
                                animState.gatePvmGame = null
                                animState.gatePvmLastBmpRef = null
                                animState.splashGateRig?.updateGatePvmVideoTexture(null)
                                previewVideoPlayer.stop()
                            }
                            for (slotIdx in 0 until 3) {
                                if (animState.gateExtraGames[slotIdx] != null) {
                                    animState.gateExtraGames[slotIdx] = null
                                    animState.gateExtraLastBmpRefs[slotIdx] = null
                                    animState.splashGateRig?.updateGateExtraScreenTexture(slotIdx, null)
                                    gateRightPlayers[slotIdx].stop()
                                }
                            }
                            if (!isPlayingNow && heldMediaGame != null) {
                                previewVideoPlayer.playGame(heldMediaGame, muted = false, loop = true)
                            } else {
                                previewVideoPlayer.stop()
                            }
                        }
                        controller.audio.isPreviewVideoPlaying = previewVideoPlayer.isPlayingAudibleVideo
                        val bmp = when {
                            gateShowingPvm -> null
                            isPlayingNow -> controller.liveFrameBitmap
                            else -> previewVideoPlayer.latestFrameBitmap
                        }
                        val frameAspect = bmp?.let { it.width.toFloat() / it.height.coerceAtLeast(1).toFloat() } ?: (4f / 3f)
                        val tvBody = pool.currentTvBodyState()
                        val tvPos = tvBody?.pos ?: controller.tvPlacements.positionFor(tvSkin)
                        val tvEuler = tvBody?.let { EulerAngles(it.pitchDeg, it.yawDeg, it.rollDeg) }
                        val liveTvScale = tvBody?.currentScale ?: tvScale
                        val tvYaw = tvBody?.yawDeg ?: controller.tvPlacements.yawFacingUserDeg(tvSkin)
                        rig.syncTvAppearance(
                            skin = tvSkin,
                            pos = tvPos,
                            yawDeg = tvYaw,
                            scale = liveTvScale,
                            aspectMode = controller.aspectMode,
                            frameAspect = frameAspect,
                            isPlayingVideo = bmp != null,
                            rotQuat = null,
                            eulerAngles = tvEuler,
                            activePlatform = controller.emulator.activeGame?.platform
                                ?: controller.immersiveDockState.dockedConsole
                                ?: controller.selectedPlatform,
                        )
                        // Legacy 8-console TV-front exhibition lineup disabled: Dual-Slot Dock now holds
                        // the chosen console on the left slot and follows the TV with delayed smooth glide.
                        rig.syncTvConsoleLineup(
                            tvPos = tvPos,
                            tvYawDeg = tvYaw,
                            tvSkin = tvSkin,
                            tvScale = liveTvScale,
                            floorY = liveAnchor.floorY,
                            highlightedPlatform = null,
                            activePlayingPlatform = null,
                            isTvInteracting = false,
                            visible = false,
                            dt = dt,
                            elapsedSec = animState.elapsedSec,
                        )

                        // Delayed TV-Follow Dock: after the user finishes moving/scaling the TV, smoothly
                        // glide the Dual-Slot Dock to a comfortable front-below position relative to the TV.
                        val tvInteractingNow = pool.isDraggingTv() || animState.isScalingTv
                        if (gatePhase == SplashGatePhase.COMPLETED) {
                            if (tvInteractingNow) {
                                animState.dockManuallyMoved = false
                            } else {
                                if (animState.committedTvForDockPos == null || animState.lastTvInteractingForDock ||
                                    animState.committedTvForDockPos!!.distanceTo(tvPos) > 0.015f ||
                                    abs(animState.committedTvForDockYaw - tvYaw) > 1.5f ||
                                    abs(animState.committedTvForDockScale - liveTvScale) > 0.02f
                                ) {
                                    animState.committedTvForDockPos?.let { prevTvPos ->
                                        val tvDelta = Vec3(tvPos.x - prevTvPos.x, tvPos.y - prevTvPos.y, tvPos.z - prevTvPos.z)
                                        if (tvDelta.x * tvDelta.x + tvDelta.y * tvDelta.y + tvDelta.z * tvDelta.z > 0.0004f) {
                                            pool.queueDelayedTvFollowShift(tvDelta)
                                        }
                                    }
                                    animState.committedTvForDockPos = tvPos
                                    animState.committedTvForDockYaw = tvYaw
                                    animState.committedTvForDockScale = liveTvScale
                                }
                                if (!animState.dockManuallyMoved && !pool.isDraggingDock()) {
                                    val cPos = animState.committedTvForDockPos!!
                                    val cYaw = animState.committedTvForDockYaw
                                    val cScale = animState.committedTvForDockScale
                                    val yawRad = Math.toRadians(cYaw.toDouble())
                                    val tvFwdX = sin(yawRad).toFloat()
                                    val tvFwdZ = kotlin.math.cos(yawRad).toFloat()
                                    val forwardDist = 0.66f + 0.12f * (cScale - 1f).coerceAtLeast(0f)
                                    val targetDockY = (cPos.y - tvSkin.heightMeters * 0.5f * cScale - 0.20f)
                                        .coerceIn(liveAnchor.floorY + 0.30f, headPos.y - 0.22f)
                                    val targetDock = Vec3(
                                        cPos.x + tvFwdX * forwardDist,
                                        targetDockY,
                                        cPos.z + tvFwdZ * forwardDist,
                                    )
                                    val curDkPos = pool.currentDockBodyState()?.pos ?: dockPos
                                    val curDkYaw = pool.currentDockBodyState()?.yawDeg ?: dockYawDeg
                                    val dDist = curDkPos.distanceTo(targetDock)
                                    var yawDiff = cYaw - curDkYaw
                                    while (yawDiff > 180f) yawDiff -= 360f
                                    while (yawDiff < -180f) yawDiff += 360f
                                    if (dDist > 0.003f || abs(yawDiff) > 0.25f) {
                                        val alpha = (dt * 4.2f).coerceIn(0f, 1f)
                                        val nextDkPos = Vec3(
                                            curDkPos.x + (targetDock.x - curDkPos.x) * alpha,
                                            curDkPos.y + (targetDock.y - curDkPos.y) * alpha,
                                            curDkPos.z + (targetDock.z - curDkPos.z) * alpha,
                                        )
                                        val nextDkYaw = curDkYaw + yawDiff * alpha
                                        pool.syncDockPoseFromExternal(nextDkPos, nextDkYaw)
                                    }
                                }
                            }
                        }
                        animState.lastTvInteractingForDock = tvInteractingNow
                        rig.stepMediaSlotAnimations(dt)

                        // Sync live framebuffer texture or retro NO SIGNAL screen onto TV quad
                        if (bmp != null) {
                            if (bmp !== animState.lastBitmapRef) {
                                animState.lastBitmapRef = bmp
                                animState.showingNoSignal = false
                                runCatching {
                                    val nextTex = TextureResource.create(bmp)
                                    rig.tvScreenMat.setBaseColorTexture(nextTex)
                                    animState.currentLiveScreenTex = nextTex
                                    animState.screenTexQueue.addLast(nextTex)
                                    while (animState.screenTexQueue.size > 4) {
                                        runCatching { animState.screenTexQueue.removeFirst().close() }
                                    }
                                }
                            }
                        } else {
                            animState.lastBitmapRef = null
                            animState.currentLiveScreenTex = null
                            if (!animState.showingNoSignal) {
                                animState.showingNoSignal = true
                                runCatching { rig.showNoSignalScreen(dockState.stage) }
                            } else {
                                runCatching { rig.syncTvIdleStagePrompt(dockState.stage, showingNoSignal = true) }
                            }
                        }
                        rig.syncConsoleMiniScreen(
                            activePlayingPlatform = if (isPlayingNow) dockState.dockedConsole else null,
                            liveTexture = if (isPlayingNow) animState.currentLiveScreenTex else null,
                        )

                        // Lock-shake & Mario coin VFX triggers
                        if (controller.dockLockShakeTick != animState.lastShakeTick) {
                            animState.lastShakeTick = controller.dockLockShakeTick
                            animState.shakeTimerSec = 0.36f
                        }
                        if (animState.shakeTimerSec > 0f) animState.shakeTimerSec = (animState.shakeTimerSec - dt).coerceAtLeast(0f)
                        val shakeX = if (animState.shakeTimerSec > 0f) sin(animState.shakeTimerSec * 55f) * 0.018f else 0f

                        if (controller.marioBlockCoinTick != animState.lastCoinTick) {
                            animState.lastCoinTick = controller.marioBlockCoinTick
                            animState.marioBounceSec = 0.36f
                            animState.marioCoinProgress = 0.02f
                        }
                        if (animState.marioBounceSec > 0f) animState.marioBounceSec = (animState.marioBounceSec - dt).coerceAtLeast(0f)
                        if (animState.marioCoinProgress > 0f) {
                            animState.marioCoinProgress = (animState.marioCoinProgress + dt * 1.45f).let { if (it >= 1f) 0f else it }
                        }
                        val bounceProgress = if (animState.marioBounceSec > 0f) (1f - animState.marioBounceSec / 0.36f).coerceIn(0f, 1f) else 0f
                        val bounceY = if (bounceProgress > 0f && bounceProgress < 0.72f) {
                            sin((bounceProgress / 0.72f) * PI.toFloat()) * 0.10f
                        } else {
                            0f
                        }

                        // Mario ? Block headbutt & bare-hand/controller punch trigger (800ms cooldown)
                        if (dockState.isMarioBlockVisible(activeTotalBatches)) {
                            val nowMs = SystemClock.uptimeMillis()
                            val dx = headPos.x - marioBlockPos.x
                            val dy = headPos.y - marioBlockPos.y
                            val dz = headPos.z - marioBlockPos.z
                            val headToBlockDist = sqrt(dx * dx + dy * dy + dz * dz)
                            val handOrCtrlHit = pool.isSwatterNear(marioBlockPos, 0.145f)
                            if ((headToBlockDist < 0.16f || handOrCtrlHit) &&
                                (nowMs - animState.lastHeadbuttMs) >= RedesignConstants.MARIO_BLOCK_HEADBUTT_COOLDOWN_MS
                            ) {
                                animState.lastHeadbuttMs = nowMs
                                controller.triggerMarioBlockNextBatch(activeTotalBatches)
                            }
                        }

                        // Sync Dock, Mario Block, Golden Slot Guide Arrow, and Environment Entities
                        val guideArrowTarget = when (pool.activeDraggedPayload()) {
                            is PoolItemPayload.ConsoleItem -> DockGuideArrowTarget.CONSOLE_SLOT
                            is PoolItemPayload.AmiiboItem -> DockGuideArrowTarget.AMIIBO_SLOT
                            is PoolItemPayload.MediaItem -> DockGuideArrowTarget.CARTRIDGE_SLOT
                            else -> DockGuideArrowTarget.NONE
                        }
                        val liveDk = pool.currentDockBodyState()
                        val renderDockPos = liveDk?.pos ?: dockPos
                        val renderDockYaw = liveDk?.yawDeg ?: dockYawDeg
                        rig.syncDockState(
                            skin = controller.dockSkin,
                            dockPos = renderDockPos,
                            dockYawDeg = renderDockYaw,
                            shakeOffsetX = shakeX,
                            dockedConsole = dockState.dockedConsole,
                            dockedAmiibo = dockState.dockedAmiibo,
                            insertedGameId = dockState.insertedGameId,
                            magneticPreviewActive = pool.magneticPreviewActive,
                            guideArrowTarget = guideArrowTarget,
                            elapsedSec = animState.elapsedSec,
                        )
                        if (gatePhase == SplashGatePhase.OPENING_FLYOUT && rig.dockRoot.enabled) {
                            rig.dockRoot.components[TransformComponent::class.java]?.setScaleVector(
                                Vector3(flyDockScale, flyDockScale, flyDockScale),
                            )
                        } else if (gatePhase == SplashGatePhase.COMPLETED) {
                            rig.dockRoot.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, 1f, 1f))
                        }
                        // Follow Dock automatically until the user manually drags the Mario ? Block to a custom spot!
                        if (gatePhase == SplashGatePhase.COMPLETED && !marioBlockUserPlaced) {
                            val dkYawRadM = Math.toRadians(renderDockYaw.toDouble())
                            val dkFwdXM = sin(dkYawRadM).toFloat()
                            val dkFwdZM = cos(dkYawRadM).toFloat()
                            val tvTopY = tvPos.y + tvSkin.heightMeters * 0.5f * liveTvScale
                            marioBlockPos = Vec3(
                                x = renderDockPos.x + dkFwdXM * 0.10f,
                                y = kotlin.math.max(renderDockPos.y + 0.68f, tvTopY + 0.14f),
                                z = renderDockPos.z + dkFwdZM * 0.10f,
                            )
                        }
                        val marioBlockVisible = (gatePhase == SplashGatePhase.COMPLETED ||
                            (gatePhase == SplashGatePhase.OPENING_FLYOUT && animState.splashFlyoutSec >= SplashGateMath.HARDWARE_FLYOUT_START_SEC)) &&
                            dockState.isMarioBlockVisible(activeTotalBatches)
                        rig.syncMarioBlock(
                            visible = marioBlockVisible,
                            isEmptyBrown = false,
                            pos = marioBlockPos,
                            scale = marioBlockScale,
                            bounceOffsetY = bounceY,
                            coinProgress = animState.marioCoinProgress,
                            elapsedSec = animState.elapsedSec,
                            bounceProgress = bounceProgress,
                        )
                        // Billboard Mario ? Block page badge toward user without spinning with the block
                        animState.marioPageBadgeEntity?.let { badgeEnt ->
                            if (marioBlockVisible) {
                                val badgePos = Vector3(
                                    marioBlockPos.x,
                                    marioBlockPos.y - 0.145f * marioBlockScale + bounceY,
                                    marioBlockPos.z,
                                )
                                val badgeYaw = Math.toDegrees(
                                    kotlin.math.atan2(
                                        (headPos.x - badgePos.x).toDouble(),
                                        (headPos.z - badgePos.z).toDouble(),
                                    ),
                                ).toFloat()
                                badgeEnt.components[TransformComponent::class.java]?.apply {
                                    setPosition(badgePos)
                                    setEulerAngles(EulerAngles(0f, badgeYaw, 0f))
                                    setScaleVector(Vector3(marioBlockScale, marioBlockScale, marioBlockScale))
                                }
                                if (!badgeEnt.enabled) badgeEnt.enabled = true
                            } else {
                                if (badgeEnt.enabled) badgeEnt.enabled = false
                                badgeEnt.components[TransformComponent::class.java]?.apply {
                                    setPosition(Vector3(0f, -10f, 0f))
                                    setScaleVector(Vector3(0f, 0f, 0f))
                                }
                            }
                        }
                        rig.stepDockButtonAnimations(dt)

                        // Pure 3D ray-transparent Demo Mode text quad under dockRoot (NEVER blocks TV/Dock rays!)
                        val showDockDemoNotice = gatePhase == SplashGatePhase.COMPLETED &&
                            controller.demoModeEnabled &&
                            dockState.stage != ImmersiveStage.CARTRIDGE_GALAXY
                        rig.setDockDemoNoticeVisible(showDockDemoNotice)
                        animState.dockFrontEntity?.let { btnEnt ->
                            btnEnt.enabled = false
                            btnEnt.components[TransformComponent::class.java]?.apply {
                                setPosition(Vector3(0f, -10f, 0f))
                                setScaleVector(Vector3(0f, 0f, 0f))
                            }
                        }

                        val showTvWings = gatePhase == SplashGatePhase.COMPLETED &&
                            dockState.stage != ImmersiveStage.CARTRIDGE_GALAXY &&
                            (controller.tvWingsVisible || controller.inGameMenuOpen)
                        val yawRad = Math.toRadians(tvYaw.toDouble())
                        val tvRightX = cos(yawRad).toFloat()
                        val tvRightZ = -sin(yawRad).toFloat()
                        val tvFwdX = sin(yawRad).toFloat()
                        val tvFwdZ = cos(yawRad).toFloat()
                        val halfTvW = tvSkin.widthMeters * 0.5f * liveTvScale
                        // Anchor wing inner edges strictly in front of the TV's front-most face (+8cm) with pronounced 35-deg inward wrap!
                        val tvFrontDist = tvSkin.depthMeters * 0.5f * liveTvScale + 0.08f
                        val wingTiltDeg = 35f
                        val cosTilt = 0.8192f
                        val sinTilt = 0.5736f
                        val leftHalfW = 0.174f
                        val rightHalfW = 0.202f
                        val sideGap = 0.055f
                        val leftWingSide = halfTvW + sideGap + leftHalfW * cosTilt
                        val leftWingFwd = tvFrontDist + leftHalfW * sinTilt
                        val rightWingSide = halfTvW + sideGap + rightHalfW * cosTilt
                        val rightWingFwd = tvFrontDist + rightHalfW * sinTilt

                        animState.tvLeftWingEntity?.let { leftEnt ->
                            leftEnt.enabled = showTvWings
                            leftEnt.components[TransformComponent::class.java]?.apply {
                                setScaleVector(if (showTvWings) Vector3(1f, 1f, 1f) else Vector3(0f, 0f, 0f))
                                if (showTvWings) {
                                    setPosition(
                                        Vector3(
                                            tvPos.x - tvRightX * leftWingSide + tvFwdX * leftWingFwd,
                                            tvPos.y,
                                            tvPos.z - tvRightZ * leftWingSide + tvFwdZ * leftWingFwd,
                                        ),
                                    )
                                    setEulerAngles(EulerAngles(0f, tvYaw + wingTiltDeg, 0f))
                                } else {
                                    setPosition(Vector3(0f, -10f, 0f))
                                }
                            }
                        }
                        animState.tvRightWingEntity?.let { rightEnt ->
                            rightEnt.enabled = showTvWings
                            rightEnt.components[TransformComponent::class.java]?.apply {
                                setScaleVector(if (showTvWings) Vector3(1f, 1f, 1f) else Vector3(0f, 0f, 0f))
                                if (showTvWings) {
                                    setPosition(
                                        Vector3(
                                            tvPos.x + tvRightX * rightWingSide + tvFwdX * rightWingFwd,
                                            tvPos.y,
                                            tvPos.z + tvRightZ * rightWingSide + tvFwdZ * rightWingFwd,
                                        ),
                                    )
                                    setEulerAngles(EulerAngles(0f, tvYaw - wingTiltDeg, 0f))
                                } else {
                                    setPosition(Vector3(0f, -10f, 0f))
                                }
                            }
                        }
                        gazeLabelText = pool.gazedItemLabel
                        magneticLabelText = pool.magneticPreviewGameTitle
                        val tagInfo = if (gatePhase == SplashGatePhase.COMPLETED && !isPlayingNow) pool.focusedTagInfo else null
                        val fistUi = if (gatePhase == SplashGatePhase.COMPLETED && !isPlayingNow) pool.fistFavoriteUiState else null
                        val nextProgress = if (fistUi != null && tagInfo?.gameId == fistUi.gameId) fistUi.progress else 0f
                        if (kotlin.math.abs(fistFavProgress - nextProgress) > 0.015f || (nextProgress == 0f && fistFavProgress != 0f)) {
                            fistFavProgress = nextProgress
                        }
                        if (fistUi != null && fistFavCurrentlyFav != fistUi.currentlyFavorited) {
                            fistFavCurrentlyFav = fistUi.currentlyFavorited
                        }
                        animState.focusedItemTagEntity?.let { tagEnt ->
                            if (tagInfo != null) {
                                if (focusedTagTitle != tagInfo.title) focusedTagTitle = tagInfo.title
                                if (focusedTagSubtitle != tagInfo.subtitle) focusedTagSubtitle = tagInfo.subtitle
                                if (focusedTagIsAmiibo != tagInfo.isAmiibo) focusedTagIsAmiibo = tagInfo.isAmiibo
                                if (focusedTagIsMedia != tagInfo.isMedia) focusedTagIsMedia = tagInfo.isMedia
                                if (focusedTagIsFavorited != tagInfo.isFavorited) focusedTagIsFavorited = tagInfo.isFavorited
                                val yawToHead = Math.toDegrees(
                                    kotlin.math.atan2(
                                        (headPos.x - tagInfo.worldPos.x).toDouble(),
                                        (headPos.z - tagInfo.worldPos.z).toDouble(),
                                    ),
                                ).toFloat()
                                tagEnt.components[TransformComponent::class.java]?.apply {
                                    setPosition(Vector3(tagInfo.worldPos.x, tagInfo.worldPos.y, tagInfo.worldPos.z))
                                    setEulerAngles(EulerAngles(0f, yawToHead, 0f))
                                    setScaleVector(Vector3(1f, 1f, 1f))
                                }
                                if (!tagEnt.enabled) tagEnt.enabled = true
                            } else {
                                if (tagEnt.enabled) tagEnt.enabled = false
                                tagEnt.components[TransformComponent::class.java]?.apply {
                                    setPosition(Vector3(0f, -10f, 0f))
                                    setScaleVector(Vector3(0f, 0f, 0f))
                                }
                            }
                        }
                    }
                }
                animState.frameCallback = cb
                Choreographer.getInstance().postFrameCallback(cb)
            },
        )
    } else {
        // Non-spatial preview fallback for desktop unit/emulator debugging
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF090D16))
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Space 1UP · MR 沉浸模式（需 PICO 真机空间视图）", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("MR 真实透视 · 基座：${controller.dockSkin.displayName}", fontSize = 13.sp, color = Color(0xFF94A3B8))
                SmallHudPill("🪟 返回 2D Planar 窗口", Color(0xFF0284C7), onClick = closeImmersiveTo2D)
            }
        }
    }
}

@Composable
private fun TvBottomCapsuleContent(
    controller: MuseumController,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onScaleDown: () -> Unit,
    onScaleUp: () -> Unit,
    onRecenterTv: () -> Unit,
    onSwitchTo2D: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0x70969EA9), Color(0x62747C88))))
            .border(1.dp, Color(0x6EFFFFFF), RoundedCornerShape(22.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallHudPill("📺 ${controller.tvSkin.displayName}", Color(0x28FFFFFF), onClick = onToggleExpand)
            SmallHudPill("−", Color(0x28FFFFFF), onClick = onScaleDown)
            SmallHudPill("+", Color(0x28FFFFFF), onClick = onScaleUp)
            SmallHudPill("↺ 复位", Color(0x2838BDF8), onClick = onRecenterTv)
            SmallHudPill("🪟 2D", Color(0x440284C7), onClick = onSwitchTo2D)
            if (controller.demoModeEnabled) {
                SmallHudPill("🎭 演示模式", Color(0xCC059669), onClick = {})
            }
            val playingGame = controller.emulator.activeGame
            if (playingGame != null) {
                val isFav = controller.games.firstOrNull { it.id == playingGame.id }?.isFavorite == true
                SmallHudPill(
                    label = if (isFav) "⭐ 已收藏" else "☆ 收藏",
                    bgColor = if (isFav) Color(0x55F59E0B) else Color(0x28FFFFFF),
                    onClick = { controller.toggleFavorite(playingGame.id) },
                )
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                TvSkinStyle.entries.filter { it != TvSkinStyle.BORDERLESS_2D }.chunked(4).forEach { rowSkins ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowSkins.forEach { style ->
                            SmallHudPill(
                                label = style.displayName,
                                bgColor = if (controller.tvSkin == style) Color(0xFF0284C7) else Color(0x1EFFFFFF),
                            ) { controller.selectTvSkin(style) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockFrontSingleButtonBar(
    controller: MuseumController,
    isMenuOpen: Boolean,
    onClickMenu: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(if (isMenuOpen) Color(0xE8FFFFFF) else Color(0x70969EA9))
                .border(1.2.dp, if (isMenuOpen) Color(0xFFFFFFFF) else Color(0x6EFFFFFF), RoundedCornerShape(99.dp))
                .clickable(onClick = onClickMenu)
                .padding(horizontal = 24.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "🎛 控制菜单",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
        if (controller.demoModeEnabled) {
            Text(
                text = "演示模式，仅为体验，可在设置中切换为普通模式",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFFDE68A),
            )
        }
    }
}

@Composable
private fun DockSubDrawerContent(
    controller: MuseumController,
    drawer: DockSubDrawer,
    totalBatches: Int,
    onScaleDownTv: () -> Unit,
    onScaleUpTv: () -> Unit,
    onRecenterTv: () -> Unit,
    onCloseDrawer: () -> Unit,
    onRequestHandPermission: () -> Unit,
    onReturnTo2D: () -> Unit,
) {
    if (drawer == DockSubDrawer.NONE) return
    val ctx = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) }
    var hasStoragePerm by remember { mutableStateOf(RomResolver.hasAllFilesPermission()) }
    var hasHandPerm by remember { mutableStateOf(LaunchActivity.isHandTrackingGranted(ctx)) }
    LaunchedEffect(drawer) {
        while (isActive) {
            hasStoragePerm = RomResolver.hasAllFilesPermission()
            hasHandPerm = LaunchActivity.isHandTrackingGranted(ctx)
            delay(700L)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(PlanarColors.GlassTop, PlanarColors.GlassBottom)))
            .border(1.dp, PlanarColors.Border, RoundedCornerShape(26.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("展厅控制中心", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PlanarColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PlanarPillButton(
                    label = "🪟 切换 2D 模式",
                    selected = true,
                    onClick = {
                        onCloseDrawer()
                        onReturnTo2D()
                    },
                )
                PlanarPillButton(label = "✕", onClick = onCloseDrawer)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PlanarColors.SurfaceSoft)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("📺 电视外观", "🎛 基座与空间", "⚙ 模式与系统").forEachIndexed { idx, title ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) PlanarColors.PillActive else Color.Transparent)
                        .clickable { selectedTab = idx }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = Color.White,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            when (selectedTab) {
                0 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("电视外观（3D 硬件）", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                        TvSkinStyle.entries
                            .filter { it != TvSkinStyle.BORDERLESS_2D }
                            .chunked(3)
                            .forEach { rowSkins ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowSkins.forEach { style ->
                                        PlanarPillButton(
                                            label = style.displayName,
                                            selected = controller.tvSkin == style,
                                        ) { controller.selectTvSkin(style) }
                                    }
                                }
                            }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("尺寸与比例", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                        PlanarPillButton("➖ 缩小", onClick = onScaleDownTv)
                        PlanarPillButton("➕ 放大", onClick = onScaleUpTv)
                        PlanarPillButton("🎯 居中复位", onClick = onRecenterTv)
                        PlanarPillButton("📐 ${controller.aspectMode.label}", selected = true) {
                            controller.cycleAspectRatio()
                        }
                    }
                }
                1 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("基座外观", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DockSkinStyle.entries.forEach { skin ->
                                PlanarPillButton(
                                    label = skin.displayName,
                                    selected = controller.dockSkin == skin,
                                ) { controller.selectDockSkin(skin) }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("快捷操作", fontSize = 11.5.sp, color = PlanarColors.TextMuted)
                        PlanarPillButton(
                            label = "🧱 换页 (${controller.immersiveDockState.currentBatchIndex + 1}/$totalBatches)",
                            selected = true,
                        ) {
                            controller.triggerMarioBlockNextBatch(totalBatches)
                        }
                        PlanarPillButton("⏏ 拔出手办") { controller.tryRemoveAmiiboInImmersive() }
                        PlanarPillButton("⏏ 拔出主机") {
                            onCloseDrawer()
                            controller.tryRemoveConsoleInImmersive()
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlanarPillButton(
                            label = if (controller.demoModeEnabled) "🎭 演示模式（点击切普通）" else "📂 普通模式（Download/roms）",
                            selected = true,
                        ) {
                            hasStoragePerm = RomResolver.hasAllFilesPermission()
                            controller.toggleDemoMode()
                        }
                        PlanarPillButton(
                            label = if (hasStoragePerm) "✅ 存储已授权 · 重扫" else "🔓 授权 Download/roms",
                            selected = !hasStoragePerm,
                            accentColor = if (hasStoragePerm) PlanarColors.PillActive else PlanarColors.Danger,
                        ) {
                            hasStoragePerm = RomResolver.hasAllFilesPermission()
                            if (hasStoragePerm) {
                                controller.reloadCatalogForCurrentMode()
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                runCatching {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${ctx.packageName}"),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    ctx.startActivity(intent)
                                }.onFailure {
                                    runCatching {
                                        val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        ctx.startActivity(fallback)
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlanarPillButton(
                            label = if (hasHandPerm) "🖐 手势追踪已开启" else "🖐 开启手势权限",
                            selected = !hasHandPerm,
                        ) {
                            onRequestHandPermission()
                            hasHandPerm = LaunchActivity.isHandTrackingGranted(ctx)
                        }
                        PlanarPillButton(
                            label = if (controller.ambientBgmEnabled) "🎵 环境音乐 开" else "🔇 环境音乐 关",
                            selected = controller.ambientBgmEnabled,
                        ) { controller.toggleAmbientBgm() }
                        PlanarPillButton(
                            label = if (controller.audioRoute == AudioRouteMode.TV_SPATIAL) "🔊 空间音频 开" else "🎧 音频直出",
                            selected = controller.audioRoute == AudioRouteMode.TV_SPATIAL,
                        ) { controller.toggleAudioRoute() }
                    }
                }
            }
        }
    }
}

@Composable
fun SmallHudPill(
    label: String,
    bgColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(bgColor)
            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(99.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}
