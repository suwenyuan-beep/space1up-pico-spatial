package com.yuha.picoretromuseum.state

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yuha.picoretromuseum.audio.MuseumAudioManager
import com.yuha.picoretromuseum.audio.SfxKind
import com.yuha.picoretromuseum.emulator.BluetoothPadPreset
import com.yuha.picoretromuseum.emulator.GamepadInputMapper
import com.yuha.picoretromuseum.emulator.PadInput
import com.yuha.picoretromuseum.emulator.PicoControlPreset
import com.yuha.picoretromuseum.emulator.PicoPhysicalInput
import com.yuha.picoretromuseum.emulator.QuickPanelPadAction
import com.yuha.picoretromuseum.emulator.RetroActionButton
import com.yuha.picoretromuseum.emulator.RetroEmulatorEngine
import com.yuha.picoretromuseum.model.AmiiboCategoryKind
import com.yuha.picoretromuseum.model.AspectRatioMode
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.DockedAmiiboSelection
import com.yuha.picoretromuseum.model.EasterEggType
import com.yuha.picoretromuseum.model.EjectState
import com.yuha.picoretromuseum.model.FilterMode
import com.yuha.picoretromuseum.model.HomeTopFilter
import com.yuha.picoretromuseum.model.ImmersiveDockState
import com.yuha.picoretromuseum.model.ImmersiveStage
import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignCatalogRules
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.RemovalResult
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.SaveSlotInfo
import com.yuha.picoretromuseum.model.SettingsSection
import com.yuha.picoretromuseum.model.SpaceDisplayMode
import com.yuha.picoretromuseum.model.SpatialPhysicsRules
import com.yuha.picoretromuseum.model.TvPlacementManager
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.model.Vec3
import com.yuha.picoretromuseum.model.Window2DLeftTab
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import com.yuha.picoretromuseum.repository.PagedResult
import com.yuha.picoretromuseum.spatial3d.SplashGatePhase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val RETRO_MUSEUM_STAGE_ID = "RetroMuseumFullStage"
const val RETRO_MUSEUM_MAIN_WINDOW_ID = "RetroMuseumSharedWindow"
const val DOCK_CONTROL_WINDOW_ID = "Space1UPDockControl"
const val TV_LEFT_WING_WINDOW_ID = "Space1UPTvLeftWing"
const val TV_RIGHT_WING_WINDOW_ID = "Space1UPTvRightWing"

/**
 * Single source of truth shared between Shared WindowContainer and Full MR Stage.
 * Preserves live emulator memory, saves, custom TV placement, and audio continuity across Full <-> Shared switches.
 */
class MuseumController(appContext: Context) {

    companion object {
        const val DEFAULT_ROM_DIR = "/sdcard/PicoRetroMuseum/roms/"
        const val DEFAULT_MEDIA_DIR = "/sdcard/PicoRetroMuseum/media/"
        private const val PREFS_NAME = "pico_retro_museum_prefs"
        private const val KEY_ROM_DIR = "rom_directory_path"
        private const val KEY_MEDIA_DIR = "media_directory_path"
        private const val KEY_REMEMBER_LAUNCH_MODE = "remember_launch_mode"
        private const val KEY_LAST_LAUNCH_IS_3D = "last_launch_mode_is_3d"
        private const val KEY_DEMO_MODE = "demo_mode_enabled"
        private const val KEY_AMBIENT_BGM = "ambient_bgm_enabled"
        private const val KEY_TV_SKIN = "selected_tv_skin"
        private const val KEY_DOCK_SKIN = "selected_dock_skin"
        private const val KEY_FILTER_MODE = "selected_filter_mode"
        private const val KEY_ASPECT_MODE = "selected_aspect_mode"
        private const val KEY_AUDIO_ROUTE = "selected_audio_route"
        private const val KEY_PICO_PRESET = "pico_control_preset"
        private const val KEY_BT_PRESET = "bluetooth_pad_preset"
        private const val KEY_PICO_BINDINGS = "pico_custom_bindings"
        private const val KEY_BT_BINDINGS = "bt_custom_bindings"
        private val ROM_EXTENSIONS = setOf(
            "nes", "sfc", "smc", "gb", "gbc", "gba", "md", "gen",
            "bin", "cue", "iso", "chd", "pce", "zip", "7z"
        )
    }

    private val context = appContext.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun loadSavedTvSkin(): TvSkinStyle {
        val raw = prefs.getString(KEY_TV_SKIN, null) ?: return TvSkinStyle.CRT_PVM_1341
        val parsed = runCatching { TvSkinStyle.valueOf(raw) }.getOrNull() ?: TvSkinStyle.CRT_PVM_1341
        return if (parsed == TvSkinStyle.BORDERLESS_2D) TvSkinStyle.CRT_PVM_1341 else parsed
    }

    private fun loadSavedDockSkin(): DockSkinStyle {
        val raw = prefs.getString(KEY_DOCK_SKIN, null) ?: return DockSkinStyle.CRYSTAL_PCB_GLASS
        return runCatching { DockSkinStyle.valueOf(raw) }.getOrNull() ?: DockSkinStyle.CRYSTAL_PCB_GLASS
    }

    private fun loadSavedFilterMode(): FilterMode {
        val raw = prefs.getString(KEY_FILTER_MODE, null) ?: return FilterMode.CRT_SCANLINES
        return runCatching { FilterMode.valueOf(raw) }.getOrNull() ?: FilterMode.CRT_SCANLINES
    }

    private fun loadSavedAspectMode(): AspectRatioMode {
        val raw = prefs.getString(KEY_ASPECT_MODE, null) ?: return AspectRatioMode.ORIGINAL
        return runCatching { AspectRatioMode.valueOf(raw) }.getOrNull() ?: AspectRatioMode.ORIGINAL
    }

    private fun loadSavedAudioRoute(): AudioRouteMode {
        val raw = prefs.getString(KEY_AUDIO_ROUTE, null) ?: return AudioRouteMode.TV_SPATIAL
        return runCatching { AudioRouteMode.valueOf(raw) }.getOrNull() ?: AudioRouteMode.TV_SPATIAL
    }

    val audio = MuseumAudioManager(appContext)
    val emulator = RetroEmulatorEngine(appContext)

    // Settings states
    var activeSettingsSection by mutableStateOf(SettingsSection.ROM_DIR)
    var romDirectoryPath by mutableStateOf(prefs.getString(KEY_ROM_DIR, DEFAULT_ROM_DIR) ?: DEFAULT_ROM_DIR)
    var mediaPackDirectoryPath by mutableStateOf(prefs.getString(KEY_MEDIA_DIR, DEFAULT_MEDIA_DIR) ?: DEFAULT_MEDIA_DIR)
    var romScanSummary by mutableStateOf("尚未扫描 · 点击下方按钮检查目录")
    var mediaScanSummary by mutableStateOf("尚未扫描 · 点击下方按钮检查目录")

    // Space & Ceremony states
    var displayMode by mutableStateOf(SpaceDisplayMode.HOME_WALL_SHARED)
    var openingPhaseSeconds by mutableStateOf(0f) // 0.0 -> 2.5f
    var openingCompleted by mutableStateOf(false)

    // Browsing Navigation states
    var homeTopFilter by mutableStateOf(HomeTopFilter.ALL_CONSOLES)
    var activeTab by mutableStateOf(LeftNavTab.ALL_GAMES)
    var selectedPlatform by mutableStateOf(PlatformType.ALL)
    var scopedSeriesId by mutableStateOf<String?>(null)
    var scopedGenreId by mutableStateOf<String?>(null)
    var scopedPublisherId by mutableStateOf<String?>(null)
    var azBuffer by mutableStateOf("")
    var keywordQuery by mutableStateOf("")
    var currentPage by mutableIntStateOf(0)

    // Catalog data (only favorites & lastPlayed timestamps are user-mutable)
    var games by mutableStateOf(MuseumCatalogRepository.initialGames)
    var selectedGameId by mutableStateOf(MuseumCatalogRepository.initialGames.first().id)
    var selectedSeriesId by mutableStateOf(MuseumCatalogRepository.seriesList.first().id)
    var selectedGenreId by mutableStateOf(MuseumCatalogRepository.genreList.first().id)
    var selectedPublisherId by mutableStateOf(MuseumCatalogRepository.publisherList.first().id)

    // Detail Preview Video + Auto-Play
    var autoPlayVideoEnabled by mutableStateOf(true)
    var previewVideoActive by mutableStateOf(false)
    var previewTick by mutableIntStateOf(0)

    // Audio / BGM
    var bgmEnabled by mutableStateOf(true)
    var currentBgmName by mutableStateOf(audio.currentTrackLabel)

    // Spatial Easter Eggs (works in BOTH Shared volumetric container and Full MR room)
    var easterEggsEnabled by mutableStateOf(true)
    var activeEasterEgg by mutableStateOf<EasterEggType?>(null)
    var easterEggProgress by mutableStateOf(0f) // 0f .. 1f over 3.5s

    // Gameplay, TV Era Distance, Force-Move TV & Dual Eject (Persisted across sessions!)
    var tvSkin by mutableStateOf(loadSavedTvSkin())
    var tvPlacements by mutableStateOf(TvPlacementManager())
    var tvTopDrawerExpanded by mutableStateOf(false)
    var tvTopDrawerAutoHideTick by mutableIntStateOf(0)
    var audioRoute by mutableStateOf(loadSavedAudioRoute())
    var inGameMenuOpen by mutableStateOf(false)
    var filterMode by mutableStateOf(loadSavedFilterMode())
    var aspectMode by mutableStateOf(loadSavedAspectMode())
    var speedMultiplier by mutableStateOf(1.0f)
    var saveSlots by mutableStateOf<List<SaveSlotInfo?>>(emulator.allSaveSlots())
    var liveFrameBitmap by mutableStateOf<Bitmap?>(null)
    var activeDiscIndex by mutableIntStateOf(1)
    var gameScore by mutableIntStateOf(0)
    var isGamePaused by mutableStateOf(false)
    var giantControllerEnabled by mutableStateOf(true)
    var lastPressedPadInput by mutableStateOf(PadInput.NONE)
    var padPressAnimTick by mutableIntStateOf(0)

    // Physical Cart / Console Interaction states
    var ejectState by mutableStateOf(EjectState.LOCKED_IN_SLOT)
    var isHoldingConsole by mutableStateOf(false)
    var handToConsoleDistM by mutableStateOf(0.80f)
    var pullUpOffsetM by mutableStateOf(0f)
    var waitingCartPos by mutableStateOf(SpatialPhysicsRules.DEFAULT_WAIT_CART_POS)
    var fullConsolePos by mutableStateOf(SpatialPhysicsRules.DEFAULT_FULL_CONSOLE_POS)
    var showSchemeADockBanner by mutableStateOf(false)

    // Redesign Space 1UP States (Dual-Mode Planar + 4-Stage LIFO MR Dock + 3D Splash Gate)
    var hasShownSplash by mutableStateOf(false)
    var isImmersiveStageOpen by mutableStateOf(false)
    var isConsoleShowcaseOpen by mutableStateOf(false)
    var splashGatePhase by mutableStateOf(SplashGatePhase.ENTERING)
    var rememberLaunchMode by mutableStateOf(prefs.getBoolean(KEY_REMEMBER_LAUNCH_MODE, false))
    var lastLaunchModeIs3D by mutableStateOf(prefs.getBoolean(KEY_LAST_LAUNCH_IS_3D, true))
    var demoModeEnabled by mutableStateOf(prefs.getBoolean(KEY_DEMO_MODE, true))
    var ambientBgmEnabled by mutableStateOf(prefs.getBoolean(KEY_AMBIENT_BGM, true))
        private set
    var dockSkin by mutableStateOf(loadSavedDockSkin())
    var settings2DTab by mutableStateOf(0) // 0=本地 ROM, 1=手柄按键, 2=空间参数
    @Volatile
    var activeVolumetricTvWindowId: String? = null
    @Volatile
    var isMain2DWindowMounted: Boolean = false
    @Volatile
    var isMain2DWindowMinimized: Boolean = false
    var picoControlPreset by mutableStateOf(loadSavedPicoPreset())
    var bluetoothPadPreset by mutableStateOf(loadSavedBluetoothPreset())
    var picoBindings by mutableStateOf(loadSavedPicoBindings())
    var bluetoothBindings by mutableStateOf(loadSavedBluetoothBindings())
    var capturingBluetoothAction by mutableStateOf<RetroActionButton?>(null)

    private fun loadSavedPicoPreset(): PicoControlPreset {
        val raw = prefs.getString(KEY_PICO_PRESET, null) ?: return PicoControlPreset.STANDARD
        return runCatching { PicoControlPreset.valueOf(raw) }.getOrDefault(PicoControlPreset.STANDARD)
    }

    private fun loadSavedBluetoothPreset(): BluetoothPadPreset {
        val raw = prefs.getString(KEY_BT_PRESET, null) ?: return BluetoothPadPreset.NINTENDO
        return runCatching { BluetoothPadPreset.valueOf(raw) }.getOrDefault(BluetoothPadPreset.NINTENDO)
    }

    private fun loadSavedPicoBindings(): Map<PicoPhysicalInput, RetroActionButton> {
        val base = GamepadInputMapper.defaultPicoBindings(loadSavedPicoPreset()).toMutableMap()
        val raw = prefs.getString(KEY_PICO_BINDINGS, null).orEmpty()
        raw.split(';').forEach { pair ->
            val parts = pair.split('=')
            if (parts.size == 2) {
                val input = runCatching { PicoPhysicalInput.valueOf(parts[0]) }.getOrNull()
                val action = runCatching { RetroActionButton.valueOf(parts[1]) }.getOrNull()
                if (input != null && action != null) base[input] = action
            }
        }
        return base
    }

    private fun loadSavedBluetoothBindings(): Map<RetroActionButton, Int> {
        val base = GamepadInputMapper.defaultBluetoothBindings(loadSavedBluetoothPreset()).toMutableMap()
        val raw = prefs.getString(KEY_BT_BINDINGS, null).orEmpty()
        raw.split(';').forEach { pair ->
            val parts = pair.split('=')
            if (parts.size == 2) {
                val action = runCatching { RetroActionButton.valueOf(parts[0]) }.getOrNull()
                val code = parts[1].toIntOrNull()
                if (action != null && code != null) base[action] = code
            }
        }
        return base
    }

    private fun syncBindingsToMapper() {
        emulator.inputMapper.picoBindings = picoBindings
        emulator.inputMapper.bluetoothBindings = bluetoothBindings
        emulator.inputMapper.onBluetoothKeyCaptured = { action, keyCode ->
            controllerScope.launch {
                updateBluetoothBinding(action, keyCode)
                capturingBluetoothAction = null
                statusToast = "🎮 已绑定 ${action.label} → ${GamepadInputMapper.keyCodeDisplayName(keyCode)}"
            }
        }
    }

    fun selectPicoControlPreset(preset: PicoControlPreset) {
        picoControlPreset = preset
        picoBindings = GamepadInputMapper.defaultPicoBindings(preset)
        prefs.edit()
            .putString(KEY_PICO_PRESET, preset.name)
            .remove(KEY_PICO_BINDINGS)
            .apply()
        syncBindingsToMapper()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun cyclePicoPhysicalBinding(input: PicoPhysicalInput) {
        val all = RetroActionButton.entries
        val cur = picoBindings[input] ?: RetroActionButton.A
        val next = all[(cur.ordinal + 1) % all.size]
        val updated = picoBindings.toMutableMap()
        updated[input] = next
        picoBindings = updated
        val serialized = updated.entries.joinToString(";") { "${it.key.name}=${it.value.name}" }
        prefs.edit().putString(KEY_PICO_BINDINGS, serialized).apply()
        syncBindingsToMapper()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun selectBluetoothPadPreset(preset: BluetoothPadPreset) {
        bluetoothPadPreset = preset
        bluetoothBindings = GamepadInputMapper.defaultBluetoothBindings(preset)
        capturingBluetoothAction = null
        emulator.inputMapper.pendingBluetoothCapture = null
        prefs.edit()
            .putString(KEY_BT_PRESET, preset.name)
            .remove(KEY_BT_BINDINGS)
            .apply()
        syncBindingsToMapper()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun beginCaptureBluetoothButton(action: RetroActionButton) {
        syncBindingsToMapper()
        if (capturingBluetoothAction == action) {
            capturingBluetoothAction = null
            emulator.inputMapper.pendingBluetoothCapture = null
        } else {
            capturingBluetoothAction = action
            emulator.inputMapper.pendingBluetoothCapture = action
        }
    }

    fun updateBluetoothBinding(action: RetroActionButton, keyCode: Int) {
        val updated = bluetoothBindings.toMutableMap()
        updated[action] = keyCode
        bluetoothBindings = updated
        val serialized = updated.entries.joinToString(";") { "${it.key.name}=${it.value}" }
        prefs.edit().putString(KEY_BT_BINDINGS, serialized).apply()
        syncBindingsToMapper()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun resetAllGamepadBindings() {
        selectPicoControlPreset(PicoControlPreset.STANDARD)
        selectBluetoothPadPreset(BluetoothPadPreset.NINTENDO)
        statusToast = "🎮 已恢复 PICO 与蓝牙手柄默认按键映射"
    }
    var isScanningRoms by mutableStateOf(false)
    var romScanProgress by mutableStateOf(0f)
    var romScanPhaseText by mutableStateOf("")
    var romScanResultSummary by mutableStateOf("点击「刷新本地 roms 文件夹」即可扫描 Download/roms/ 并导入资源")
    var immersiveDockState by mutableStateOf(ImmersiveDockState())
    var windowNavLevel by mutableStateOf(WindowNavLevel.HOME_TIMELINE)
    var windowLeftTab by mutableStateOf(Window2DLeftTab.PLATFORMS)
    var zeroGBatchLimit by mutableIntStateOf(12)
    var rewindEnabled by mutableStateOf(false)
    var dockLockShakeTick by mutableIntStateOf(0)
    var marioBlockCoinTick by mutableIntStateOf(0)
    var quickPanelTabIndex by mutableIntStateOf(0)
    var quickPanelFocusIndex by mutableIntStateOf(0)
    var tvWingsVisible by mutableStateOf(false)
    var tvRightWingTab by mutableIntStateOf(0) // 0=Saves, 1=Cheats, 2=TV Picker
    var dockControlWindowOpen by mutableStateOf(false)
    var dockControlActiveTab by mutableIntStateOf(0) // 0=TV, 1=Dock, 2=Eject, 3=System
    var dockControlTotalBatches by mutableIntStateOf(1)
    var dockScaleDownTick by mutableIntStateOf(0)
    var dockScaleUpTick by mutableIntStateOf(0)
    var dockRecenterTvTick by mutableIntStateOf(0)
    var dockEjectCartTick by mutableIntStateOf(0)
    var dockNextBatchTick by mutableIntStateOf(0)
    var dockRequestHandPermTick by mutableIntStateOf(0)
    var dockSwitchTo2DTick by mutableIntStateOf(0)
    var previousNavLevelBeforeSettings by mutableStateOf(WindowNavLevel.HOME_TIMELINE)
    @Volatile
    var isProgrammatic2DClose: Boolean = false

    // Star Ring <-> 3s Retro Bomb -> Zero-G <-> Hand-Rubbing Black Hole
    var returnModeBeforePlay by mutableStateOf<SpaceDisplayMode?>(null)
    var bombCountdownSec by mutableStateOf<Float?>(null) // null = idle; 3.0 -> 0.0
    var zeroGCartCountCollected by mutableIntStateOf(0)
    var blackHoleActive by mutableStateOf(false)
    var statusToast by mutableStateOf("欢迎来到 PICO 复古游戏博物馆")

    private var framePingPong = arrayOfNulls<Bitmap>(2)
    private var framePingPongIdx = 0

    init {
        emulator.romSearchRoot = romDirectoryPath
        emulator.demoModeEnabled = demoModeEnabled
        audio.bgmEnabled = ambientBgmEnabled
        runCatching { MuseumCatalogRepository.loadFullCatalogFromAssets(appContext) }
        reloadCatalogForCurrentMode()
        audio.refreshShuffleQueue()
        currentBgmName = audio.currentTrackLabel
        syncBindingsToMapper()
    }

    fun toggleAmbientBgm() {
        updateAmbientBgmEnabled(!ambientBgmEnabled)
    }

    fun updateAmbientBgmEnabled(enabled: Boolean) {
        ambientBgmEnabled = enabled
        audio.bgmEnabled = enabled
        prefs.edit().putBoolean(KEY_AMBIENT_BGM, enabled).apply()
        statusToast = if (enabled) "🎵 环境背景音乐已开启（随机播放）" else "🔇 环境背景音乐已关闭"
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun toggleDemoMode() {
        setDemoMode(!demoModeEnabled)
    }

    fun setDemoMode(enabled: Boolean) {
        demoModeEnabled = enabled
        emulator.demoModeEnabled = enabled
        prefs.edit().putBoolean(KEY_DEMO_MODE, enabled).apply()
        reloadCatalogForCurrentMode()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    private fun loadAll8DemoCatalog(): List<RetroGame> {
        return runCatching {
            val raw = context.assets.open("demo_catalog_all8.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = org.json.JSONObject(raw)
            val keptGbaIds = HashSet<String>()
            root.optJSONArray("keptGbaIds")?.let { arr ->
                for (i in 0 until arr.length()) keptGbaIds.add(arr.getString(i))
            }
            val keptVideoIds = HashSet<String>()
            root.optJSONArray("keptGbaVideoIds")?.let { arr ->
                for (i in 0 until arr.length()) keptVideoIds.add(arr.getString(i))
            }
            val result = ArrayList<RetroGame>(1100)
            // 1. Curated Chinese GBA masterpieces (keeping full Chinese titles, descriptions, taxonomy)
            MuseumCatalogRepository.initialGames
                .filter { it.platform == PlatformType.GBA && (keptGbaIds.isEmpty() || it.id in keptGbaIds) }
                .forEach { g ->
                    result.add(g.copy(hasPreviewVideo = g.id in keptVideoIds))
                }
            // 2. Curated famous classics across FC, SFC, MD, GB, GBC, PS1, ARCADE
            root.optJSONArray("crossPlatformGames")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val plat = runCatching { PlatformType.valueOf(o.getString("platform")) }.getOrNull() ?: continue
                    val title = o.optString("title").trim()
                    if (title.isEmpty()) continue
                    val enTitle = o.optString("englishTitle").ifBlank { title }
                    result.add(
                        RetroGame(
                            id = o.getString("id"),
                            title = title,
                            englishTitle = enTitle,
                            pinyinInitials = title.take(1).uppercase(),
                            isPureEnglish = title.all { it.code < 128 },
                            platform = plat,
                            seriesId = MuseumCatalogRepository.canonicalSeriesId(
                                o.optString("seriesId", "").ifBlank {
                                    com.yuha.picoretromuseum.emulator.RomCatalogMatcher.mapSeriesToCatalogId("$title $enTitle").orEmpty()
                                },
                            ),
                            genreId = o.optString("genreId", "genre_1").ifBlank { "genre_1" },
                            publisherId = MuseumCatalogRepository.canonicalPublisherId(o.optString("publisherId", "")),
                            releaseYear = o.optInt("releaseYear", 1995),
                            description = o.optString("description", "${plat.displayName} 经典名作"),
                            boxColorHex = plat.primaryColorHex,
                            accentColorHex = 0xFF38BDF8,
                            cartColorHex = 0xFF334155,
                            hasPreviewVideo = o.optBoolean("hasPreviewVideo", false),
                        ),
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    fun reloadCatalogForCurrentMode() {
        if (demoModeEnabled) {
            val all8 = loadAll8DemoCatalog()
            games = if (all8.isNotEmpty()) all8 else MuseumCatalogRepository.initialGames
            statusToast = "演示模式已开启（全 8 平台精选 ${games.size} 款经典名作）：插卡即玩"
        } else {
            val realGames = com.yuha.picoretromuseum.emulator.RomResolver.scanRealDownloadRoms(context, romDirectoryPath)
            games = realGames
            statusToast = if (realGames.isEmpty()) {
                "真实模式：未在 Download/roms/ 发现游戏文件，请放入 ROM 或检查存储权限"
            } else {
                "真实模式：已从 Download/roms/ 加载 ${realGames.size} 款本地游戏"
            }
        }
        selectedGameId = games.firstOrNull()?.id ?: selectedGameId
        selectedSeriesId = MuseumCatalogRepository.seriesList.firstOrNull()?.id ?: selectedSeriesId
        selectedGenreId = MuseumCatalogRepository.genreList.firstOrNull()?.id ?: selectedGenreId
        selectedPublisherId = MuseumCatalogRepository.publisherList.firstOrNull()?.id ?: selectedPublisherId
    }

    fun startAudioOnLaunch() {
        audio.startBgmLoop()
        currentBgmName = audio.currentTrackLabel
        audio.playSfx(SfxKind.OPENING_CHORD)
    }

    fun playSplashBootChime() {
        audio.playSfx(SfxKind.SPLASH_BOOT_CHIME, route = AudioRouteMode.PICO_DIRECT)
    }

    fun startBgmAfterSplash() {
        audio.startBgmLoop()
        currentBgmName = audio.currentTrackLabel
    }

    fun shouldAutoSkipTo2DOnLaunch(): Boolean = rememberLaunchMode && !lastLaunchModeIs3D

    fun shouldSkipGateTo3DHallOnLaunch(): Boolean = rememberLaunchMode && lastLaunchModeIs3D

    fun toggleRememberLaunchMode() {
        val next = !rememberLaunchMode
        rememberLaunchMode = next
        prefs.edit().putBoolean(KEY_REMEMBER_LAUNCH_MODE, next).apply()
    }

    fun playGateEntranceChime() {
        audio.playSfx(SfxKind.OPENING_CHORD, route = AudioRouteMode.PICO_DIRECT)
    }

    fun completeGateEntrance() {
        if (splashGatePhase == SplashGatePhase.ENTERING) {
            splashGatePhase = SplashGatePhase.CLOSED_IDLE
        }
    }

    fun triggerPushOpenMuseumDoor() {
        if (splashGatePhase != SplashGatePhase.CLOSED_IDLE) return
        splashGatePhase = SplashGatePhase.OPENING_FLYOUT
        hasShownSplash = true
        lastLaunchModeIs3D = true
        prefs.edit().putBoolean(KEY_LAST_LAUNCH_IS_3D, true).apply()
        audio.playSfx(SfxKind.SPLASH_BOOT_CHIME, route = AudioRouteMode.PICO_DIRECT)
        startBgmAfterSplash()
        statusToast = "欢迎光临 Space 1UP 复古游戏店 · 3D 馆藏正在开启！"
    }

    fun completeMuseumDoorFlyout() {
        if (splashGatePhase == SplashGatePhase.OPENING_FLYOUT) {
            splashGatePhase = SplashGatePhase.COMPLETED
            statusToast = "欢迎推门进入 Space 1UP 3D 沉浸展厅！"
        }
    }

    fun choose2DDirectoryFromGate() {
        if (splashGatePhase != SplashGatePhase.CLOSED_IDLE) return
        hasShownSplash = true
        splashGatePhase = SplashGatePhase.EXITING_TO_2D
        lastLaunchModeIs3D = false
        prefs.edit().putBoolean(KEY_LAST_LAUNCH_IS_3D, false).apply()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        startBgmAfterSplash()
        statusToast = "正在切换至 2D 桌面目录 · 轻便多窗"
    }

    fun completeExitTo2D() {
        if (splashGatePhase == SplashGatePhase.EXITING_TO_2D) {
            splashGatePhase = SplashGatePhase.COMPLETED
        }
    }

    fun reopenMuseumSplashGate() {
        splashGatePhase = SplashGatePhase.ENTERING
        statusToast = "已回到复古游戏店大门 · 推门即可再度开启 3D 展厅"
    }

    fun skipOpeningCeremony() {
        openingCompleted = true
        openingPhaseSeconds = 2.5f
    }

    fun toggleBgm() {
        bgmEnabled = !bgmEnabled
        audio.bgmEnabled = bgmEnabled
        statusToast = if (bgmEnabled) "BGM 乱序播放已开启：$currentBgmName" else "BGM 已静音"
    }

    fun enterLibraryFromHome(tab: LeftNavTab, platform: PlatformType) {
        activeTab = tab
        selectedPlatform = platform
        scopedSeriesId = null
        scopedGenreId = null
        scopedPublisherId = null
        azBuffer = ""
        keywordQuery = ""
        currentPage = 0
        displayMode = SpaceDisplayMode.LIBRARY_SHARED
        syncSelectionToCurrentFilter()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun switchLeftTab(tab: LeftNavTab) {
        if (tab == LeftNavTab.BACK) {
            previewVideoActive = false
            audio.isPreviewVideoPlaying = false
            displayMode = SpaceDisplayMode.HOME_WALL_SHARED
            audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
            return
        }
        activeTab = tab
        if (tab != LeftNavTab.ALL_GAMES) {
            scopedSeriesId = null
            scopedGenreId = null
            scopedPublisherId = null
        }
        currentPage = 0
        previewVideoActive = false
        audio.isPreviewVideoPlaying = false
        syncSelectionToCurrentFilter()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun selectPlatform(platform: PlatformType) {
        selectedPlatform = platform
        currentPage = 0
        syncSelectionToCurrentFilter()
    }

    var lastCategoryAmiiboTab: LeftNavTab = LeftNavTab.SERIES
    var lastCategoryAmiiboPage: Int = 0

    fun expandCategoryToAllGames(seriesId: String? = null, genreId: String? = null, publisherId: String? = null) {
        lastCategoryAmiiboTab = when {
            publisherId != null -> LeftNavTab.PUBLISHER
            genreId != null -> LeftNavTab.GENRE
            seriesId != null -> LeftNavTab.SERIES
            activeTab in setOf(LeftNavTab.SERIES, LeftNavTab.GENRE, LeftNavTab.PUBLISHER) -> activeTab
            else -> lastCategoryAmiiboTab
        }
        lastCategoryAmiiboPage = currentPage
        scopedSeriesId = seriesId
        scopedGenreId = genreId
        scopedPublisherId = publisherId
        activeTab = LeftNavTab.ALL_GAMES
        currentPage = 0
        syncSelectionToCurrentFilter()
        audio.playSfx(SfxKind.BOX_OPEN)
    }

    fun returnFromGameDetailToCategory() {
        clearAllFilters()
        activeTab = lastCategoryAmiiboTab
        currentPage = lastCategoryAmiiboPage
        windowNavLevel = WindowNavLevel.CATEGORY_AMIIBO
    }

    fun openSettings2D() {
        if (windowNavLevel != WindowNavLevel.SETTINGS) {
            previousNavLevelBeforeSettings = windowNavLevel
        }
        windowNavLevel = WindowNavLevel.SETTINGS
    }

    fun returnFromSettings2D() {
        val target = previousNavLevelBeforeSettings
        windowNavLevel = if (target == WindowNavLevel.SETTINGS || target == WindowNavLevel.PLAYING_2D) {
            WindowNavLevel.HOME_TIMELINE
        } else {
            target
        }
    }

    fun clearSearchOnly() {
        azBuffer = ""
        keywordQuery = ""
        currentPage = 0
        syncSelectionToCurrentFilter()
    }

    fun resetActiveGame() {
        if (emulator.activeGame == null) return
        emulator.resetConsole()
        emulator.isPaused = false
        isGamePaused = false
        refreshFramebuffer()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK, route = audioRoute)
        statusToast = "🔄 已重置当前游戏"
    }

    fun appendAzLetter(letter: String) {
        if (letter == "全部") {
            azBuffer = ""
        } else {
            azBuffer += letter.uppercase()
        }
        currentPage = 0
        syncSelectionToCurrentFilter()
    }

    fun backspaceSearch() {
        when {
            azBuffer.isNotEmpty() -> azBuffer = azBuffer.dropLast(1)
            keywordQuery.isNotEmpty() -> keywordQuery = keywordQuery.dropLast(1)
        }
        currentPage = 0
        syncSelectionToCurrentFilter()
    }

    fun updateKeywordQuery(query: String) {
        keywordQuery = query
        currentPage = 0
        syncSelectionToCurrentFilter()
    }

    fun clearAllFilters() {
        azBuffer = ""
        keywordQuery = ""
        scopedSeriesId = null
        scopedGenreId = null
        scopedPublisherId = null
        currentPage = 0
        syncSelectionToCurrentFilter()
    }

    fun selectGame(gameId: String) {
        selectedGameId = gameId
        previewVideoActive = false
        audio.isPreviewVideoPlaying = false
        audio.playSfx(SfxKind.BOX_OPEN)
    }

    fun toggleFavorite(gameId: String) {
        val target = games.firstOrNull { it.id == gameId } ?: return
        if (!target.isFavorite && !RedesignCatalogRules.canAddFavorite(games)) {
            statusToast = "收藏夹已满（上限 ${RedesignConstants.MAX_FAVORITES} 款），请先取消部分收藏"
            return
        }
        games = games.map { g ->
            if (g.id == gameId) g.copy(isFavorite = !g.isFavorite) else g
        }
        if (activeTab == LeftNavTab.FAVORITES) {
            syncSelectionToCurrentFilter()
        }
    }

    fun favoriteGamesCapped(): List<RetroGame> = RedesignCatalogRules.capFavorites(games)

    fun recentGamesCapped(): List<RetroGame> = RedesignCatalogRules.capHistory(games)

    fun filteredGames(): List<RetroGame> {
        val base = MuseumCatalogRepository.filterGames(
            allGames = games,
            platform = selectedPlatform,
            seriesId = scopedSeriesId,
            genreId = scopedGenreId,
            publisherId = scopedPublisherId,
            onlyFavorites = activeTab == LeftNavTab.FAVORITES,
            onlyRecent = activeTab == LeftNavTab.RECENT,
            azBuffer = azBuffer,
            keywordQuery = keywordQuery,
        )
        return when (activeTab) {
            LeftNavTab.FAVORITES -> base.take(RedesignConstants.MAX_FAVORITES)
            LeftNavTab.RECENT -> base.take(RedesignConstants.MAX_HISTORY)
            else -> base
        }
    }

    fun pagedGames(): PagedResult<RetroGame> {
        return MuseumCatalogRepository.paginate(filteredGames(), currentPage)
    }

    fun currentSelectedGame(): RetroGame? {
        val filtered = MuseumCatalogRepository.filterGames(
            allGames = games,
            platform = selectedPlatform,
            seriesId = scopedSeriesId,
            genreId = scopedGenreId,
            publisherId = scopedPublisherId,
            onlyFavorites = activeTab == LeftNavTab.FAVORITES,
            onlyRecent = activeTab == LeftNavTab.RECENT,
            azBuffer = azBuffer,
            keywordQuery = keywordQuery,
        )
        return filtered.firstOrNull { it.id == selectedGameId } ?: filtered.firstOrNull()
    }

    private fun syncSelectionToCurrentFilter() {
        val firstGame = pagedGames().items.firstOrNull()
        if (firstGame != null) selectedGameId = firstGame.id
        MuseumCatalogRepository.filterSeries(games, selectedPlatform, azBuffer, keywordQuery)
            .firstOrNull()?.first?.let { selectedSeriesId = it.id }
        MuseumCatalogRepository.filterGenres(games, selectedPlatform, azBuffer, keywordQuery)
            .firstOrNull()?.first?.let { selectedGenreId = it.id }
        MuseumCatalogRepository.filterPublishers(games, selectedPlatform, azBuffer, keywordQuery)
            .firstOrNull()?.first?.let { selectedPublisherId = it.id }
    }

    fun triggerPreviewVideoIfEligible() {
        val g = currentSelectedGame() ?: return
        if (activeTab in listOf(LeftNavTab.ALL_GAMES, LeftNavTab.FAVORITES, LeftNavTab.RECENT) &&
            autoPlayVideoEnabled &&
            g.hasPreviewVideo
        ) {
            previewVideoActive = true
            audio.isPreviewVideoPlaying = true
        } else {
            previewVideoActive = false
            audio.isPreviewVideoPlaying = false
        }
    }

    fun triggerRandomEasterEgg() {
        if (!easterEggsEnabled) return
        val eggs = EasterEggType.entries
        activeEasterEgg = eggs.random()
        easterEggProgress = 0f
        if (activeEasterEgg == EasterEggType.MARIO_QUESTION_COIN) {
            audio.playSfx(SfxKind.EASTER_COIN)
        }
    }

    // Dual Launch Paths (both enter MR Full Mode; Quick Start auto-inserts, Living Room lets user drag <=10cm)
    fun launchQuickStart(game: RetroGame, onNeedStage: () -> Unit) {
        returnModeBeforePlay = null
        beginEmulatorSession(game)
        displayMode = SpaceDisplayMode.PLAYING_FULL
        ejectState = EjectState.LOCKED_IN_SLOT
        audio.playSfx(SfxKind.CART_INSERT, tvPlacements.positionFor(tvSkin), audioRoute)
        statusToast = "已自动插卡并点亮 ${tvSkin.displayName}（视距 ${tvPlacements.distanceMetersFor(tvSkin).formatDist()}）"
        onNeedStage()
    }

    fun launchLivingRoomWaitInsert(game: RetroGame, onNeedStage: () -> Unit) {
        returnModeBeforePlay = null
        selectedGameId = game.id
        emulator.loadCartridge(game)
        emulator.isPaused = true
        previewVideoActive = false
        audio.isPreviewVideoPlaying = false
        audio.isInGameplay = false
        applyEraTvSuggestion(game.platform)
        fullConsolePos = SpatialPhysicsRules.DEFAULT_FULL_CONSOLE_POS
        waitingCartPos = SpatialPhysicsRules.DEFAULT_WAIT_CART_POS
        ejectState = EjectState.LOCKED_IN_SLOT
        displayMode = SpaceDisplayMode.WAIT_INSERT_FULL
        statusToast = "请手抓或原力拖拽悬浮卡带至下方主机槽 ≤10cm 磁吸圈"
        onNeedStage()
    }

    /** Launches gameplay inside the 2D Planar Window Mode after the cartridge drop-into-slot animation. */
    fun launch2DWindowGameplay(game: RetroGame) {
        beginEmulatorSession(game)
        windowNavLevel = WindowNavLevel.PLAYING_2D
        displayMode = SpaceDisplayMode.PLAYING_SHARED_DOCKED
        ejectState = EjectState.LOCKED_IN_SLOT
        audio.playSfx(SfxKind.CART_INSERT, tvPlacements.positionFor(tvSkin), audioRoute)
        statusToast = "已插卡启动《${game.title}》（${tvSkin.displayName}）"
    }

    /** Exits 2D Window gameplay back to the browsing level where the user came from. */
    fun exit2DWindowGameplay() {
        audio.playSfx(SfxKind.CART_EJECT)
        emulator.unloadCartridge()
        liveFrameBitmap = null
        audio.isInGameplay = false
        inGameMenuOpen = false
        isGamePaused = false
        windowNavLevel = when (windowLeftTab) {
            Window2DLeftTab.FAVORITES -> WindowNavLevel.FAVORITES_LIST
            Window2DLeftTab.HISTORY -> WindowNavLevel.HISTORY_LIST
            Window2DLeftTab.PLATFORMS -> WindowNavLevel.GAME_DETAIL
        }
        statusToast = "已退卡返回浏览界面"
    }

    fun completeMagneticInsert(game: RetroGame) {
        beginEmulatorSession(game)
        displayMode = SpaceDisplayMode.PLAYING_FULL
        ejectState = EjectState.LOCKED_IN_SLOT
        audio.playSfx(SfxKind.CART_INSERT, tvPlacements.positionFor(tvSkin), audioRoute)
        statusToast = "≤10cm 磁吸插卡完成！当前处于客厅透视 Full 模式"
    }

    private fun beginEmulatorSession(game: RetroGame) {
        recordPlayedGame(game.id)
        selectedGameId = game.id
        previewVideoActive = false
        audio.isPreviewVideoPlaying = false
        audio.isInGameplay = true
        applyEraTvSuggestion(game.platform)
        emulator.loadCartridge(game)
        emulator.activeFilter = filterMode
        emulator.activeAspect = aspectMode
        emulator.speedMultiplier = speedMultiplier
        saveSlots = emulator.allSaveSlots()
        activeDiscIndex = 1
        inGameMenuOpen = false
        isGamePaused = false
        fullConsolePos = SpatialPhysicsRules.DEFAULT_FULL_CONSOLE_POS
        refreshFramebuffer()
    }

    /** Records a game play event while strictly capping history entries to [RedesignConstants.MAX_HISTORY] (50). */
    fun recordPlayedGame(gameId: String, nowMs: Long = System.currentTimeMillis()) {
        games = RedesignCatalogRules.recordPlayedAndTrimHistory(games, gameId, nowMs)
    }

    @Suppress("UNUSED_PARAMETER")
    private fun applyEraTvSuggestion(platform: PlatformType) {
        // TV model is strictly manual and decoupled from the selected console platform.
    }

    fun refreshLocalRomsWithProgress() {
        if (isScanningRoms) return
        if (!com.yuha.picoretromuseum.emulator.RomResolver.hasAllFilesPermission()) {
            romScanResultSummary = "⚠ 尚未获取存储权限，请先点击「授权存储权限」后再刷新本地 roms 文件夹"
            statusToast = romScanResultSummary
            return
        }
        isScanningRoms = true
        romScanProgress = 0.04f
        romScanPhaseText = "正在检查 Download/roms/ 目录..."
        controllerScope.launch {
            val scanned = withContext(Dispatchers.IO) {
                com.yuha.picoretromuseum.emulator.RomResolver.scanRealDownloadRoms(
                    context = context,
                    configuredRomDir = romDirectoryPath,
                ) { done, total, folder, found ->
                    val frac = (done.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 0.96f)
                    controllerScope.launch {
                        romScanProgress = frac
                        romScanPhaseText = "正在扫描 $folder/ ($done/$total) · 已识别 $found 款..."
                    }
                }
            }
            val (coverMatches, videoMatches, breakdown) = withContext(Dispatchers.IO) {
                var covers = 0
                var videos = 0
                val counts = linkedMapOf<PlatformType, Int>()
                for (g in scanned) {
                    counts[g.platform] = (counts[g.platform] ?: 0) + 1
                    val hasLocalCover = com.yuha.picoretromuseum.emulator.RomResolver.findLocalCoverForGame(g, "", romDirectoryPath) != null
                    if (hasLocalCover || g.id.isNotBlank()) covers++
                    if (g.hasPreviewVideo || com.yuha.picoretromuseum.emulator.RomResolver.findLocalVideoForGame(g, romDirectoryPath) != null) videos++
                }
                val breakdownText = counts.entries.joinToString(" · ") { "${it.key.shortCode} ${it.value}" }
                Triple(covers, videos, breakdownText)
            }

            if (!demoModeEnabled) {
                games = scanned
                selectedGameId = games.firstOrNull()?.id ?: selectedGameId
            }
            romScanProgress = 1f
            romScanPhaseText = "扫描导入完成"
            romScanResultSummary = if (scanned.isEmpty()) {
                "⚠ 未在 Download/roms/ 发现可识别 ROM（请按 fc/、sfc/、gba/、gbc/、md/、ps1/ 子目录放置）"
            } else {
                val modeHint = if (demoModeEnabled) "（当前为演示模式，关闭演示模式即可游玩本地库）" else "（已同步至当前游戏库）"
                "✅ 共导入 ${scanned.size} 款本地游戏 [$breakdown] · 封面 $coverMatches / 视频 $videoMatches $modeHint"
            }
            romScanSummary = romScanResultSummary
            statusToast = romScanResultSummary
            isScanningRoms = false
            audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        }
    }

    fun selectTvSkin(style: TvSkinStyle) {
        val safeStyle = if (style == TvSkinStyle.BORDERLESS_2D) TvSkinStyle.CRT_PVM_1341 else style
        tvSkin = safeStyle
        prefs.edit().putString(KEY_TV_SKIN, safeStyle.name).apply()
        tvTopDrawerAutoHideTick = 0
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        val dist = tvPlacements.distanceMetersFor(safeStyle).formatDist()
        statusToast = "已切换「${safeStyle.displayName}」（自适应视距 $dist · 已记住选择）"
    }

    fun forceMoveTv(delta: Vec3) {
        tvPlacements = tvPlacements.applyForceDrag(tvSkin, delta)
        val dist = tvPlacements.distanceMetersFor(tvSkin).formatDist()
        statusToast = "原力移动电视位置：当前视距 $dist（范围 0.65m ~ 3.50m）"
    }

    fun recenterTvToEraDefault() {
        tvPlacements = tvPlacements.recenterToEraDefault(tvSkin)
        statusToast = "电视已居中复位至「${tvSkin.displayName}」推荐视距 ${tvSkin.defaultDistanceMeters}m"
    }

    // Dual Eject Exit Paths & Console Hold Protection
    fun setConsoleHeldState(held: Boolean) {
        isHoldingConsole = held
        if (held) {
            handToConsoleDistM = 0.25f
            if (ejectState == EjectState.LOCKED_IN_SLOT) {
                ejectState = EjectState.CLOSE_RANGE_HOTSPOT_READY
            }
            statusToast = "正在端起整台 3D 主机把玩（1m 电视持续运行不退出）"
        } else {
            handToConsoleDistM = 0.80f
            if (ejectState == EjectState.CLOSE_RANGE_HOTSPOT_READY) {
                ejectState = EjectState.LOCKED_IN_SLOT
                pullUpOffsetM = 0f
            }
        }
    }

    fun updateCloseRangePullUp(pullMeters: Float): Boolean {
        pullUpOffsetM = pullMeters.coerceAtLeast(0f)
        if (SpatialPhysicsRules.resolvePullOutRelease(pullUpOffsetM)) {
            ejectAndExitGameplay()
            return true
        }
        return false
    }

    fun releaseIncompletePull() {
        pullUpOffsetM = 0f
        statusToast = "未达到 >6cm 拔出阈值，卡带已弹性滑回主机继续游玩"
    }

    fun triggerCouchRemoteEject() {
        if (ejectState == EjectState.SUSPENDED_15CM_PAUSED) return
        ejectState = EjectState.SUSPENDED_15CM_PAUSED
        emulator.isPaused = true
        isGamePaused = true
        audio.playSfx(SfxKind.CART_EJECT)
        statusToast = "卡带已向上弹出 +15cm 悬停暂停：原力拉走退游，推回 ≤10cm 续玩"
    }

    fun pushSuspendedCartBackIn() {
        if (ejectState != EjectState.SUSPENDED_15CM_PAUSED) return
        ejectState = EjectState.LOCKED_IN_SLOT
        emulator.isPaused = false
        isGamePaused = false
        audio.playSfx(SfxKind.CART_INSERT)
        statusToast = "悬停卡带已推回 10cm 磁吸圈，继续游玩！"
    }

    fun ejectAndExitGameplay(onCloseStageIfNeeded: (() -> Unit)? = null) {
        audio.playSfx(SfxKind.CART_EJECT)
        emulator.unloadCartridge()
        liveFrameBitmap = null
        audio.isInGameplay = false
        audio.isPreviewVideoPlaying = false
        inGameMenuOpen = false
        isGamePaused = false
        isHoldingConsole = false
        pullUpOffsetM = 0f
        ejectState = EjectState.LOCKED_IN_SLOT
        displayMode = returnModeBeforePlay ?: SpaceDisplayMode.LIBRARY_SHARED
        statusToast = "已拔卡退出，恢复博物馆乱序 BGM"
        if (displayMode == SpaceDisplayMode.LIBRARY_SHARED || displayMode == SpaceDisplayMode.HOME_WALL_SHARED) {
            onCloseStageIfNeeded?.invoke()
        }
    }

    // Scheme A Full <-> Share Seamless Mode Switching
    fun switchFullToSharedDocked(onCloseStage: () -> Unit) {
        displayMode = SpaceDisplayMode.PLAYING_SHARED_DOCKED
        showSchemeADockBanner = true
        statusToast = "方案 A：3D 主机已飞上电视正下方合体！支持并排浏览攻略"
        onCloseStage()
    }

    fun switchSharedDockedToFull(onOpenStage: () -> Unit) {
        displayMode = SpaceDisplayMode.PLAYING_FULL
        showSchemeADockBanner = false
        statusToast = "已切回 Full 客厅模式：3D 主机已按记忆飞回身前 0.5m 原位"
        onOpenStage()
    }

    // Star Ring / 3s Bomb -> Zero-G / Black Hole Actions
    fun enterStarRingMode(onOpenStage: () -> Unit) {
        returnModeBeforePlay = SpaceDisplayMode.STAR_RING_FULL
        displayMode = SpaceDisplayMode.STAR_RING_FULL
        bombCountdownSec = null
        blackHoleActive = false
        zeroGCartCountCollected = 0
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        statusToast = "已进入 360° 五层立体星环（以您为绝对圆心）"
        onOpenStage()
    }

    fun triggerBombCountdown() {
        if (displayMode != SpaceDisplayMode.STAR_RING_FULL || bombCountdownSec != null) return
        bombCountdownSec = 3.0f
        audio.playSfx(SfxKind.BOMB_TICK)
        statusToast = "3D 复古炸弹引信点燃！3 秒后炸散星环进入无重力模式"
    }

    fun cancelBombCountdown() {
        bombCountdownSec = null
        statusToast = "炸弹已放回地面圆盘安全熄灭"
    }

    fun detonateBombToZeroG() {
        bombCountdownSec = null
        displayMode = SpaceDisplayMode.ZERO_G_FULL
        returnModeBeforePlay = SpaceDisplayMode.ZERO_G_FULL
        audio.playSfx(SfxKind.BOMB_BLAST)
        statusToast = "已炸散为无重力漫游！受真实房扫描+3.5m 虚拟围栏反弹防穿墙"
    }

    fun summonBlackHoleBackToRing() {
        if (displayMode != SpaceDisplayMode.ZERO_G_FULL) return
        blackHoleActive = true
        zeroGCartCountCollected = games.size
        audio.playSfx(SfxKind.BLACKHOLE_BURST)
        displayMode = SpaceDisplayMode.STAR_RING_FULL
        returnModeBeforePlay = SpaceDisplayMode.STAR_RING_FULL
        blackHoleActive = false
        statusToast = "奇点黑洞已吸入全库 ${games.size} 枚卡带并爆发重聚星环！"
    }

    fun toggleGiantController() {
        giantControllerEnabled = !giantControllerEnabled
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        statusToast = if (giantControllerEnabled) "客厅巨型手柄操作台已展开" else "客厅巨型手柄操作台已隐藏"
    }

    fun stepGameplayFrame(input: PadInput = PadInput.NONE) {
        if (input != PadInput.NONE) {
            lastPressedPadInput = input
            padPressAnimTick = 12
            emulator.applyInput(input)
            if (!emulator.isRunningRealCore && (input == PadInput.BTN_A || input == PadInput.UP)) {
                audio.playSfx(SfxKind.GAME_JUMP, tvPlacements.positionFor(tvSkin), audioRoute)
            }
        } else if (padPressAnimTick > 0) {
            padPressAnimTick--
            if (padPressAnimTick == 0) {
                lastPressedPadInput = PadInput.NONE
            }
        }
        emulator.stepSimulation()
        gameScore = emulator.score
        isGamePaused = emulator.isPaused
        refreshFramebuffer()
    }

    fun refreshFramebuffer() {
        val target = framePingPong[framePingPongIdx]
        val rendered = emulator.renderFrameBitmap(target)
        framePingPong[framePingPongIdx] = rendered
        framePingPongIdx = 1 - framePingPongIdx
        liveFrameBitmap = rendered
    }

    fun saveToSlot(slotIdx: Int) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        emulator.saveState(slotIdx, stamp, thumbnailBitmap = liveFrameBitmap)
        saveSlots = emulator.allSaveSlots()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        statusToast = "已保存至即时存档槽位 ${slotIdx + 1} ($stamp)"
    }

    fun loadFromSlot(slotIdx: Int) {
        if (emulator.loadState(slotIdx)) {
            refreshFramebuffer()
            gameScore = emulator.score
            audio.playSfx(SfxKind.BOX_OPEN)
            statusToast = "已读取存档槽位 ${slotIdx + 1}"
        }
    }

    fun cycleSpeedMultiplier() {
        speedMultiplier = when (speedMultiplier) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            2.0f -> 4.0f
            else -> 1.0f
        }
        emulator.speedMultiplier = speedMultiplier
    }

    fun cycleFilterMode() {
        val all = FilterMode.entries
        filterMode = all[(filterMode.ordinal + 1) % all.size]
        emulator.activeFilter = filterMode
        refreshFramebuffer()
    }

    fun selectFilterMode(mode: FilterMode) {
        filterMode = mode
        prefs.edit().putString(KEY_FILTER_MODE, mode.name).apply()
        emulator.activeFilter = mode
        refreshFramebuffer()
    }

    fun cycleAspectRatio() {
        val all = AspectRatioMode.entries
        aspectMode = all[(aspectMode.ordinal + 1) % all.size]
        prefs.edit().putString(KEY_ASPECT_MODE, aspectMode.name).apply()
        emulator.activeAspect = aspectMode
    }

    fun swapNextDisc() {
        val g = emulator.activeGame ?: return
        if (!g.isMultiDisc) return
        val next = if (activeDiscIndex >= g.totalDiscs) 1 else activeDiscIndex + 1
        activeDiscIndex = next
        emulator.swapDisc(next)
        audio.playSfx(SfxKind.BOX_OPEN)
        statusToast = "已换盘至 Disc $next / ${g.totalDiscs}"
    }

    fun toggleAudioRoute() {
        audioRoute = if (audioRoute == AudioRouteMode.TV_SPATIAL) {
            AudioRouteMode.PICO_DIRECT
        } else {
            AudioRouteMode.TV_SPATIAL
        }
        prefs.edit().putString(KEY_AUDIO_ROUTE, audioRoute.name).apply()
        emulator.setSpatialAudioEnabled(audioRoute == AudioRouteMode.TV_SPATIAL)
        statusToast = "音频输出已切换：${audioRoute.label}"
    }

    fun toggleInGameQuickPanel() {
        val nextOpen = !inGameMenuOpen
        inGameMenuOpen = nextOpen
        emulator.inputMapper.clearAll()
        emulator.isPaused = nextOpen
        isGamePaused = nextOpen
        if (nextOpen) {
            quickPanelFocusIndex = 0
            statusToast = "已唤起快捷面板并接管蓝牙手柄输入"
        } else {
            statusToast = "已关闭快捷面板，蓝牙手柄控制交还游戏"
        }
    }

    fun dispatchQuickPanelPadAction(action: QuickPanelPadAction) {
        if (action == QuickPanelPadAction.TOGGLE_PANEL) {
            toggleInGameQuickPanel()
            return
        }
        if (!inGameMenuOpen) return
        when (action) {
            QuickPanelPadAction.UP -> quickPanelTabIndex = (quickPanelTabIndex + 3) % 4
            QuickPanelPadAction.DOWN -> quickPanelTabIndex = (quickPanelTabIndex + 1) % 4
            QuickPanelPadAction.LEFT -> quickPanelFocusIndex = (quickPanelFocusIndex + 5) % 6
            QuickPanelPadAction.RIGHT -> quickPanelFocusIndex = (quickPanelFocusIndex + 1) % 6
            QuickPanelPadAction.BACK -> toggleInGameQuickPanel()
            QuickPanelPadAction.CONFIRM -> when (quickPanelTabIndex) {
                0 -> {
                    val slot = quickPanelFocusIndex.coerceIn(0, 5)
                    if (saveSlots.getOrNull(slot) != null) loadFromSlot(slot) else saveToSlot(slot)
                }
                1 -> {
                    val modes = FilterMode.entries
                    val mode = modes[quickPanelFocusIndex % modes.size]
                    filterMode = mode
                    emulator.activeFilter = mode
                    refreshFramebuffer()
                }
                2 -> {
                    rewindEnabled = !rewindEnabled
                    statusToast = if (rewindEnabled) "已开启复古倒带" else "已关闭复古倒带"
                }
                else -> recenterTvToEraDefault()
            }
            QuickPanelPadAction.TOGGLE_PANEL -> Unit
        }
    }

    /**
     * Synchronizes Immersive state back to 2D Planar Window Mode seamlessly without dropping active games.
     */
    fun syncImmersiveTo2DState() {
        inGameMenuOpen = false
        val activeGame = emulator.activeGame
        if (immersiveDockState.stage == ImmersiveStage.PLAYING && activeGame != null) {
            emulator.isPaused = false
            isGamePaused = false
            // Preserve exact 3D entry hierarchy so exiting 2D gameplay returns to the matching 2D page!
            if (immersiveDockState.enteredViaCrossPlatformPool) {
                windowLeftTab = if (immersiveDockState.crossPlatformKind == AmiiboCategoryKind.RECENT) {
                    Window2DLeftTab.HISTORY
                } else {
                    Window2DLeftTab.FAVORITES
                }
                selectedPlatform = PlatformType.ALL
                scopedSeriesId = null
                scopedGenreId = null
                scopedPublisherId = null
                activeTab = if (windowLeftTab == Window2DLeftTab.HISTORY) LeftNavTab.RECENT else LeftNavTab.FAVORITES
            } else {
                windowLeftTab = Window2DLeftTab.PLATFORMS
                selectedPlatform = immersiveDockState.dockedConsole ?: activeGame.platform
                val amiibo = immersiveDockState.dockedAmiibo
                scopedSeriesId = amiibo?.id?.takeIf { amiibo.kind == AmiiboCategoryKind.SERIES }
                scopedGenreId = amiibo?.id?.takeIf { amiibo.kind == AmiiboCategoryKind.GENRE }
                scopedPublisherId = amiibo?.id?.takeIf { amiibo.kind == AmiiboCategoryKind.PUBLISHER }
                lastCategoryAmiiboTab = when (amiibo?.kind) {
                    AmiiboCategoryKind.PUBLISHER -> LeftNavTab.PUBLISHER
                    AmiiboCategoryKind.GENRE -> LeftNavTab.GENRE
                    else -> LeftNavTab.SERIES
                }
                activeTab = LeftNavTab.ALL_GAMES
            }
            selectedGameId = activeGame.id
            windowNavLevel = WindowNavLevel.PLAYING_2D
            displayMode = SpaceDisplayMode.PLAYING_SHARED_DOCKED
            return
        }

        if (immersiveDockState.stage == ImmersiveStage.CROSS_PLATFORM_POOL) {
            windowLeftTab = if (immersiveDockState.crossPlatformKind == AmiiboCategoryKind.RECENT) {
                Window2DLeftTab.HISTORY
            } else {
                Window2DLeftTab.FAVORITES
            }
            activeTab = if (windowLeftTab == Window2DLeftTab.HISTORY) LeftNavTab.RECENT else LeftNavTab.FAVORITES
            windowNavLevel = if (windowLeftTab == Window2DLeftTab.HISTORY) {
                WindowNavLevel.HISTORY_LIST
            } else {
                WindowNavLevel.FAVORITES_LIST
            }
            return
        }

        windowLeftTab = Window2DLeftTab.PLATFORMS
        val dockedPlatform = immersiveDockState.dockedConsole
        val dockedAmiibo = immersiveDockState.dockedAmiibo
        if (dockedPlatform != null) {
            selectedPlatform = dockedPlatform
            if (dockedAmiibo != null) {
                expandCategoryToAllGames(
                    seriesId = dockedAmiibo.id.takeIf { dockedAmiibo.kind == AmiiboCategoryKind.SERIES },
                    genreId = dockedAmiibo.id.takeIf { dockedAmiibo.kind == AmiiboCategoryKind.GENRE },
                    publisherId = dockedAmiibo.id.takeIf { dockedAmiibo.kind == AmiiboCategoryKind.PUBLISHER },
                )
                windowNavLevel = WindowNavLevel.GAME_DETAIL
            } else {
                switchLeftTab(LeftNavTab.SERIES)
                windowNavLevel = WindowNavLevel.CATEGORY_AMIIBO
            }
        } else {
            windowNavLevel = WindowNavLevel.HOME_TIMELINE
        }
    }

    fun selectSettingsSection(section: SettingsSection) {
        activeSettingsSection = section
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun updateRomDirectory(path: String) {
        val normalized = path.trim().ifEmpty { DEFAULT_ROM_DIR }
        romDirectoryPath = normalized
        emulator.romSearchRoot = normalized
        prefs.edit().putString(KEY_ROM_DIR, normalized).apply()
        statusToast = "已保存 ROM 目录：$normalized"
    }

    fun resetRomDirectory() {
        updateRomDirectory(DEFAULT_ROM_DIR)
        romScanSummary = "已恢复默认 ROM 目录"
    }

    fun scanRomDirectory() {
        val target = romDirectoryPath.trim().ifEmpty { DEFAULT_ROM_DIR }
        updateRomDirectory(target)
        val dir = File(target)
        romScanSummary = try {
            if (!dir.exists()) {
                val created = dir.mkdirs()
                if (created) {
                    "目录不存在，已自动创建：$target（当前 0 个 ROM）"
                } else {
                    "目录不可访问或尚未授予存储权限：$target"
                }
            } else if (!dir.isDirectory) {
                "路径不是有效文件夹：$target"
            } else {
                val romFiles = dir.walkTopDown()
                    .maxDepth(3)
                    .filter { it.isFile && it.extension.lowercase(Locale.US) in ROM_EXTENSIONS }
                    .count()
                "扫描完成：共发现 $romFiles 个受支持 ROM 文件"
            }
        } catch (e: SecurityException) {
            "需要存储访问权限才能读取：$target"
        } catch (e: Exception) {
            "扫描异常：${e.message ?: "未知错误"}"
        }
        statusToast = romScanSummary
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    fun updateMediaPackDirectory(path: String) {
        val normalized = path.trim().ifEmpty { DEFAULT_MEDIA_DIR }
        mediaPackDirectoryPath = normalized
        prefs.edit().putString(KEY_MEDIA_DIR, normalized).apply()
        statusToast = "已保存媒体包目录：$normalized"
    }

    fun resetMediaPackDirectory() {
        updateMediaPackDirectory(DEFAULT_MEDIA_DIR)
        mediaScanSummary = "已恢复默认媒体包目录"
    }

    fun scanMediaPackDirectory() {
        val target = mediaPackDirectoryPath.trim().ifEmpty { DEFAULT_MEDIA_DIR }
        updateMediaPackDirectory(target)
        val dir = File(target)
        mediaScanSummary = try {
            if (!dir.exists()) {
                val created = dir.mkdirs()
                if (created) {
                    listOf("covers", "boxes", "videos", "logos").forEach { File(dir, it).mkdirs() }
                    "目录不存在，已自动创建标准媒体包结构（covers/boxes/videos/logos）"
                } else {
                    "目录不可访问或尚未授予存储权限：$target"
                }
            } else if (!dir.isDirectory) {
                "路径不是有效文件夹：$target"
            } else {
                val covers = File(dir, "covers").listFiles()?.count { it.isFile } ?: 0
                val boxes = File(dir, "boxes").listFiles()?.count { it.isFile } ?: 0
                val videos = File(dir, "videos").listFiles()?.count { it.isFile } ?: 0
                val logos = File(dir, "logos").listFiles()?.count { it.isFile } ?: 0
                "扫描完成：封面 $covers · 包装盒 $boxes · 视频 $videos · 徽标 $logos"
            }
        } catch (e: SecurityException) {
            "需要存储访问权限才能读取：$target"
        } catch (e: Exception) {
            "扫描异常：${e.message ?: "未知错误"}"
        }
        statusToast = mediaScanSummary
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
    }

    // -------------------------------------------------------------------------
    // Space 1UP Redesign Actions (Customizable Dock, 4-Stage LIFO, Mario ? Block & Sync)
    // -------------------------------------------------------------------------

    fun selectDockSkin(skin: DockSkinStyle) {
        dockSkin = skin
        prefs.edit().putString(KEY_DOCK_SKIN, skin.name).apply()
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        statusToast = "基座外观已切换：${skin.displayName}（已记住选择）"
    }

    data class CheatToggleItem(
        val id: String,
        val label: String,
        val code: String,
        val enabled: Boolean = false,
    )

    var activeCheats by mutableStateOf(
        listOf(
            CheatToggleItem("inf_lives", "无限生命", "0000:99", false),
            CheatToggleItem("max_items", "全道具 / 满能量", "0001:FF", false),
            CheatToggleItem("invincible", "无敌护盾（锁血）", "0002:01", false),
        ),
    )
        private set

    fun toggleCheat(id: String) {
        activeCheats = activeCheats.map { item ->
            if (item.id == id) item.copy(enabled = !item.enabled) else item
        }
        val enabledCodes = activeCheats.mapIndexedNotNull { idx, item ->
            if (item.enabled) idx to item.code else null
        }
        emulator.applyCheats(enabledCodes)
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        val toggled = activeCheats.firstOrNull { it.id == id }
        if (toggled != null) {
            statusToast = "${toggled.label}：${if (toggled.enabled) "已注入核心" else "已关闭"}"
        }
    }

    fun updateZeroGBatchLimit(limit: Int) {
        zeroGBatchLimit = limit.coerceIn(4, RedesignConstants.MAX_ZERO_G_BATCH_LIMIT)
        statusToast = "沉浸模式单批 3D 模型上限已设为 $zeroGBatchLimit 个"
    }

    fun dockConsoleInImmersive(platform: PlatformType) {
        immersiveDockState = immersiveDockState.dockConsole(platform)
        selectedPlatform = platform
        scopedSeriesId = null
        scopedGenreId = null
        scopedPublisherId = null
        audio.playSfx(SfxKind.BOX_OPEN)
        statusToast = "已将「${platform.displayName}」放入基座，请选择 Amiibo 小剧场"
    }

    fun exitCartridgeGalaxyInImmersive() {
        if (immersiveDockState.stage != ImmersiveStage.CARTRIDGE_GALAXY) return
        val prevPlat = immersiveDockState.dockedConsole
        immersiveDockState = immersiveDockState.exitCartridgeGalaxy()
        audio.playSfx(SfxKind.CART_EJECT)
        statusToast = if (prevPlat != null) {
            "🌌 已退出 ${prevPlat.shortCode} 全景卡带宇宙，恢复基座与电视"
        } else {
            "🌌 已退出全平台全景卡带宇宙，恢复基座与电视"
        }
    }

    fun dockAmiiboInImmersive(amiibo: DockedAmiiboSelection) {
        immersiveDockState = immersiveDockState.dockAmiibo(amiibo)
        if (immersiveDockState.stage == ImmersiveStage.CARTRIDGE_GALAXY) {
            audio.playSfx(SfxKind.CART_INSERT)
            val platLabel = immersiveDockState.dockedConsole?.shortCode ?: "全平台"
            statusToast = "🌌 已进入 $platLabel 全景卡带宇宙（360° 随机 50 套）"
            return
        }
        when (amiibo.kind) {
            AmiiboCategoryKind.SERIES -> {
                scopedSeriesId = amiibo.id
                scopedGenreId = null
                scopedPublisherId = null
                selectedSeriesId = amiibo.id
            }
            AmiiboCategoryKind.GENRE -> {
                scopedSeriesId = null
                scopedGenreId = amiibo.id
                scopedPublisherId = null
                selectedGenreId = amiibo.id
            }
            AmiiboCategoryKind.PUBLISHER -> {
                scopedSeriesId = null
                scopedGenreId = null
                scopedPublisherId = amiibo.id
                selectedPublisherId = amiibo.id
            }
            AmiiboCategoryKind.FAVORITES -> activeTab = LeftNavTab.FAVORITES
            AmiiboCategoryKind.RECENT -> activeTab = LeftNavTab.RECENT
            AmiiboCategoryKind.ALL_GAMES_RESERVED -> Unit
        }
        audio.playSfx(SfxKind.SPOTLIGHT_CLICK)
        statusToast = "已放上「${amiibo.label}」小剧场，请拾取卡带/光盘插向电视前主机或点击启动"
    }

    fun grabCrossPlatformCartInImmersive(game: RetroGame) {
        immersiveDockState = immersiveDockState.grabCrossPlatformMedia(game)
        selectedPlatform = game.platform
        statusToast = "电视前「${game.platform.displayName}」已高亮，靠近主机/电视松手即可开机"
    }

    fun insertMediaInImmersive(game: RetroGame) {
        immersiveDockState = immersiveDockState.insertMedia(game)
        selectedPlatform = game.platform
        beginEmulatorSession(game)
        displayMode = SpaceDisplayMode.PLAYING_FULL
        ejectState = EjectState.LOCKED_IN_SLOT
        audio.playSfx(SfxKind.CART_INSERT, tvPlacements.positionFor(tvSkin), audioRoute)
        statusToast = "已自动接管插卡并启动《${game.title}》"
    }

    fun tryRemoveMediaInImmersive(): RemovalResult {
        val (nextState, result) = immersiveDockState.tryRemoveMedia()
        immersiveDockState = nextState
        if (result == RemovalResult.REMOVED) {
            audio.playSfx(SfxKind.CART_EJECT)
            emulator.unloadCartridge()
            liveFrameBitmap = null
            audio.isInGameplay = false
            inGameMenuOpen = false
            isGamePaused = false
            statusToast = if (nextState.stage == ImmersiveStage.CROSS_PLATFORM_POOL) {
                "已拔出介质，可继续从收藏/历史池选取下一款游戏"
            } else {
                "已拔出卡带/光盘，已恢复当前分类游戏池"
            }
        }
        return result
    }

    fun tryRemoveAmiiboInImmersive(): RemovalResult {
        val wasPlaying = immersiveDockState.insertedGameId != null || emulator.activeGame != null
        val (nextState, result) = immersiveDockState.tryRemoveAmiibo()
        immersiveDockState = nextState
        if (result == RemovalResult.REMOVED) {
            if (wasPlaying) {
                emulator.unloadCartridge()
                liveFrameBitmap = null
                audio.isInGameplay = false
                inGameMenuOpen = false
                isGamePaused = false
            }
            scopedSeriesId = null
            scopedGenreId = null
            scopedPublisherId = null
            audio.playSfx(SfxKind.CART_EJECT)
            statusToast = "已拿起 Amiibo 小剧场，已切回 Amiibo 选择场景"
        }
        return result
    }

    fun tryRemoveConsoleInImmersive(): RemovalResult {
        val (nextState, result) = immersiveDockState.tryRemoveConsole()
        immersiveDockState = nextState
        when (result) {
            RemovalResult.REMOVED -> {
                selectedPlatform = PlatformType.ALL
                scopedSeriesId = null
                scopedGenreId = null
                scopedPublisherId = null
                audio.playSfx(SfxKind.CART_EJECT)
                statusToast = "已拔出主机，已恢复全部主机零重力展池"
            }
            RemovalResult.LOCKED_SHAKE_MEDIA_STILL_INSERTED -> {
                dockLockShakeTick++
                statusToast = "顺序锁定：请先拔出卡带/光盘，再拔 Amiibo 与主机"
            }
            RemovalResult.LOCKED_SHAKE_AMIIBO_STILL_INSERTED -> {
                dockLockShakeTick++
                statusToast = "顺序锁定：请先拔出右侧 Amiibo 小剧场，再拔出主机"
            }
            else -> Unit
        }
        return result
    }

    fun triggerMarioBlockNextBatch(totalBatches: Int) {
        if (immersiveDockState.stage == ImmersiveStage.PLAYING) return
        marioBlockCoinTick++
        audio.playSfx(SfxKind.EASTER_COIN)
        if (totalBatches <= 1) {
            statusToast = "🪙 顶出金币！（当前共 1 页）"
            return
        }
        immersiveDockState = immersiveDockState.advanceMarioBlockBatch(totalBatches)
        statusToast = "已顶击问号砖块切换至第 ${immersiveDockState.currentBatchIndex + 1}/$totalBatches 页"
    }

    /**
     * Option A state synchronization when transitioning from 2D Window Mode into Immersive Mode:
     * - If playing, stays in PLAYING stage uninterrupted.
     * - If browsing Favorites or History, enters CROSS_PLATFORM_POOL with Amiibo slot empty.
     * - Otherwise synchronizes selected platform & scoped category onto the dock.
     */
    fun sync2DToImmersiveState() {
        val activeGame = emulator.activeGame
        if (windowNavLevel == WindowNavLevel.PLAYING_2D && activeGame != null) {
            val isCrossPool = windowLeftTab != Window2DLeftTab.PLATFORMS
            val restoredAmiibo: DockedAmiiboSelection? = if (!isCrossPool) {
                when {
                    scopedSeriesId != null -> MuseumCatalogRepository.seriesList
                        .firstOrNull { it.id == scopedSeriesId }
                        ?.let { DockedAmiiboSelection(AmiiboCategoryKind.SERIES, it.id, it.name, it.dioramaTheme) }
                    scopedGenreId != null -> MuseumCatalogRepository.genreList
                        .firstOrNull { it.id == scopedGenreId }
                        ?.let { DockedAmiiboSelection(AmiiboCategoryKind.GENRE, it.id, it.name, it.dioramaTheme) }
                    scopedPublisherId != null -> MuseumCatalogRepository.publisherList
                        .firstOrNull { it.id == scopedPublisherId }
                        ?.let { DockedAmiiboSelection(AmiiboCategoryKind.PUBLISHER, it.id, it.name, it.dioramaTheme) }
                    else -> null
                }
            } else {
                null
            }
            immersiveDockState = ImmersiveDockState(
                stage = ImmersiveStage.PLAYING,
                dockedConsole = activeGame.platform,
                dockedAmiibo = restoredAmiibo,
                insertedGameId = activeGame.id,
                enteredViaCrossPlatformPool = isCrossPool,
                crossPlatformKind = when (windowLeftTab) {
                    Window2DLeftTab.FAVORITES -> AmiiboCategoryKind.FAVORITES
                    Window2DLeftTab.HISTORY -> AmiiboCategoryKind.RECENT
                    Window2DLeftTab.PLATFORMS -> null
                },
            )
            displayMode = SpaceDisplayMode.PLAYING_FULL
            return
        }

        if (windowLeftTab == Window2DLeftTab.FAVORITES || activeTab == LeftNavTab.FAVORITES) {
            immersiveDockState = immersiveDockState.enterCrossPlatformPool(AmiiboCategoryKind.FAVORITES)
            return
        }
        if (windowLeftTab == Window2DLeftTab.HISTORY || activeTab == LeftNavTab.RECENT) {
            immersiveDockState = immersiveDockState.enterCrossPlatformPool(AmiiboCategoryKind.RECENT)
            return
        }

        val activePlat = selectedPlatform.takeIf { it != PlatformType.ALL }
        var next = if (activePlat != null) {
            ImmersiveDockState(stage = ImmersiveStage.SELECT_AMIIBO, dockedConsole = activePlat)
        } else {
            ImmersiveDockState(stage = ImmersiveStage.SELECT_CONSOLE)
        }
        val scopedAmiibo = if (activePlat != null) when {
            scopedSeriesId != null -> DockedAmiiboSelection(
                AmiiboCategoryKind.SERIES,
                scopedSeriesId!!,
                MuseumCatalogRepository.seriesNameById(scopedSeriesId!!),
                MuseumCatalogRepository.seriesList.firstOrNull { it.id == scopedSeriesId }?.dioramaTheme,
            )
            scopedGenreId != null -> DockedAmiiboSelection(
                AmiiboCategoryKind.GENRE,
                scopedGenreId!!,
                MuseumCatalogRepository.genreNameById(scopedGenreId!!),
                MuseumCatalogRepository.genreList.firstOrNull { it.id == scopedGenreId }?.dioramaTheme,
            )
            scopedPublisherId != null -> DockedAmiiboSelection(
                AmiiboCategoryKind.PUBLISHER,
                scopedPublisherId!!,
                MuseumCatalogRepository.publisherNameById(scopedPublisherId!!),
                MuseumCatalogRepository.publisherList.firstOrNull { it.id == scopedPublisherId }?.dioramaTheme,
            )
            else -> null
        } else null
        if (scopedAmiibo != null) {
            next = next.dockAmiibo(scopedAmiibo)
        }
        immersiveDockState = next
    }

    private fun Float.formatDist(): String = String.format(Locale.US, "%.2fm", this)
}
