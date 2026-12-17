package com.yuha.picoretromuseum.emulator

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.yuha.picoretromuseum.model.AspectRatioMode
import com.yuha.picoretromuseum.model.FilterMode
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.SaveSlotInfo
import kotlin.math.cos
import kotlin.math.sin

enum class PadInput {
    LEFT, RIGHT, UP, DOWN, BTN_A, BTN_B, NONE
}

/**
 * Persistent playable retro emulator engine supporting real libretro cores (`fceumm` for NES,
 * `mgba` for GBA) with seamless fallback to the built-in 60fps demo framebuffer when no ROM
 * or native library is present.
 *
 * Decoupled from container transitions so switching Full <-> Shared or swapping among
 * the 5 era 3D TVs never drops emulator memory, audio, or frame progression.
 */
class RetroEmulatorEngine(private val appContext: Context? = null) {
    companion object {
        private const val TAG = "RetroEmulator"
        const val FB_WIDTH = 320
        const val FB_HEIGHT = 240
        private const val AUDIO_SCRATCH_SHORTS = 8192
    }

    private val saveStore: SaveStateStore? = appContext?.let { SaveStateStore(it) }
    private val coreLock = Any()

    val inputMapper = GamepadInputMapper()

    @Volatile
    var romSearchRoot: String? = null
    @Volatile
    var demoModeEnabled: Boolean = true

    @Volatile
    var activeGame: RetroGame? = null
        private set

    @Volatile
    var isRunningRealCore: Boolean = false
        private set

    @Volatile
    var loadedRomName: String? = null
        private set

    @Volatile
    var isPaused: Boolean = false
        set(value) {
            field = value
            audioOutput?.setPaused(value)
        }

    @Volatile
    var speedMultiplier: Float = 1.0f
        set(value) {
            field = value
            audioOutput?.setPaused(isPaused || value > 1.5f)
        }

    var activeFilter: FilterMode = FilterMode.CRT_SCANLINES
    var activeAspect: AspectRatioMode = AspectRatioMode.ORIGINAL
    var currentDisc: Int = 1
        private set

    @Volatile
    var frameTick: Int = 0
        private set

    var score: Int = 0
        private set

    // Placeholder demo state (used when no ROM or native core is loaded)
    private var heroX = 76f
    private var heroY = 174f
    private var heroVy = 0f
    private var attackFlash = 0
    private val saveSlots = arrayOfNulls<SaveSlotInfo>(6)

    // Real libretro session state
    @Volatile
    private var threadRunning = false
    private var emulatorThread: Thread? = null
    private var audioOutput: EmulatorAudioOutput? = null
    @Volatile
    private var spatialAudioTargetEntity: Entity? = null
    @Volatile
    private var spatialAudioEnabled: Boolean = true
    private val audioScratch = ShortArray(AUDIO_SCRATCH_SHORTS)
    private var coreFps = 60.0
    private var activeCoreDefaultWidth = FB_WIDTH
    private var activeCoreDefaultHeight = FB_HEIGHT
    private var audioGain = 1.0f

    fun loadCartridge(game: RetroGame) {
        stopRealSession()
        inputMapper.clearAll()

        activeGame = game
        isPaused = false
        speedMultiplier = 1.0f
        currentDisc = 1
        frameTick = 0
        score = 1200
        heroX = 76f
        heroY = 174f
        heroVy = 0f
        attackFlash = 0
        saveSlots.fill(null)

        if (!tryStartRealSession(game)) {
            Log.i(TAG, "Running placeholder simulation for ${game.id} (${game.platform.shortCode})")
        }
    }

    fun resetConsole() {
        if (isRunningRealCore) {
            synchronized(coreLock) {
                LibretroNativeBridge.nativeReset()
            }
            frameTick = 0
            isPaused = false
            return
        }
        frameTick = 0
        score = 0
        heroX = 76f
        heroY = 174f
        heroVy = 0f
        isPaused = false
    }

    fun unloadCartridge() {
        stopRealSession()
        inputMapper.clearAll()
        activeGame = null
        isPaused = false
    }

    fun release() {
        unloadCartridge()
    }

    fun setAudioGain(gain: Float) {
        audioGain = gain.coerceIn(0f, 1f)
        audioOutput?.setVolumeGain(audioGain)
    }

    fun swapDisc(discIndex: Int) {
        val game = activeGame ?: return
        if (!game.isMultiDisc) return
        currentDisc = discIndex.coerceIn(1, game.totalDiscs)
    }

    fun applyCheats(enabledCodes: List<Pair<Int, String>>) {
        if (!isRunningRealCore || !LibretroNativeBridge.isNativeAvailable) return
        runCatching {
            LibretroNativeBridge.nativeCheatReset()
            enabledCodes.forEach { (index, code) ->
                if (code.isNotBlank()) {
                    LibretroNativeBridge.nativeCheatSet(index, true, code)
                }
            }
            Log.i(TAG, "Applied ${enabledCodes.size} native libretro cheats")
        }.onFailure { err ->
            Log.w(TAG, "applyCheats failed: ${err.message}")
        }
    }

    fun applyInput(input: PadInput) {
        if (activeGame == null || isPaused) return
        if (isRunningRealCore) {
            inputMapper.pulseVirtualInput(input)
            return
        }
        when (input) {
            PadInput.LEFT -> heroX = (heroX - 10f).coerceIn(24f, 260f)
            PadInput.RIGHT -> heroX = (heroX + 10f).coerceIn(24f, 260f)
            PadInput.UP, PadInput.BTN_A -> {
                if (heroY >= 172f) {
                    heroVy = -11.5f
                    score += 50
                }
            }
            PadInput.DOWN -> heroY = (heroY + 4f).coerceAtMost(176f)
            PadInput.BTN_B -> {
                attackFlash = 10
                score += 100
            }
            PadInput.NONE -> Unit
        }
    }

    fun stepSimulation() {
        if (activeGame == null || isPaused) return
        // Real cores are stepped by the dedicated EmulatorThread at exact core FPS.
        if (isRunningRealCore) return

        val steps = when {
            speedMultiplier >= 3.5f -> 4
            speedMultiplier >= 1.8f -> 2
            else -> 1
        }
        repeat(steps) {
            frameTick++
            heroY += heroVy
            if (heroY < 174f) {
                heroVy += 1.15f
            } else {
                heroY = 174f
                heroVy = 0f
            }
            if (attackFlash > 0) attackFlash--
            if (frameTick % 90 == 0) score += 10
        }
    }

    fun saveState(slotIndex: Int, timestampLabel: String, thumbnailBitmap: Bitmap? = null): SaveSlotInfo? {
        val game = activeGame ?: return null
        val idx = slotIndex.coerceIn(0, 5)
        val thumbPath = saveStore?.saveThumbnail(game, idx, thumbnailBitmap)

        if (isRunningRealCore) {
            val store = saveStore ?: return null
            val bytes = synchronized(coreLock) {
                LibretroNativeBridge.nativeSaveState()
            } ?: return null

            val romLabel = loadedRomName?.substringBeforeLast('.')?.take(14) ?: "LIVE"
            val info = SaveSlotInfo(
                slotIndex = idx,
                savedAtLabel = timestampLabel,
                frameSummary = "${game.platform.shortCode} · $romLabel",
                paletteSeed = game.boxColorHex,
                tickSnapshot = frameTick,
                playerScoreSnapshot = score,
                thumbnailPath = thumbPath,
            )
            if (!store.saveSlot(game, idx, info, bytes)) return null
            saveSlots[idx] = info
            return info
        }

        val info = SaveSlotInfo(
            slotIndex = idx,
            savedAtLabel = timestampLabel,
            frameSummary = "${game.platform.shortCode} · SCORE $score",
            paletteSeed = game.boxColorHex,
            tickSnapshot = frameTick,
            playerScoreSnapshot = score,
            thumbnailPath = thumbPath,
        )
        saveSlots[idx] = info
        return info
    }

    fun loadState(slotIndex: Int): Boolean {
        val idx = slotIndex.coerceIn(0, 5)

        if (isRunningRealCore) {
            val game = activeGame ?: return false
            val store = saveStore ?: return false
            val bytes = store.loadSlotBytes(game, idx) ?: return false
            val ok = synchronized(coreLock) {
                LibretroNativeBridge.nativeLoadState(bytes)
            }
            if (ok) {
                saveSlots[idx]?.let { frameTick = it.tickSnapshot }
                isPaused = false
            }
            return ok
        }

        val info = saveSlots.getOrNull(idx) ?: return false
        frameTick = info.tickSnapshot
        score = info.playerScoreSnapshot
        isPaused = false
        return true
    }

    fun allSaveSlots(): List<SaveSlotInfo?> = saveSlots.toList()

    /** Draws either the real libretro core framebuffer or the fallback retro pixel framebuffer. */
    fun renderFrameBitmap(reuseBitmap: Bitmap? = null): Bitmap {
        if (isRunningRealCore) {
            return renderRealCoreBitmap(reuseBitmap)
        }
        return renderPlaceholderBitmap(reuseBitmap)
    }

    private fun tryStartRealSession(game: RetroGame): Boolean {
        val context = appContext ?: return false
        val store = saveStore ?: return false
        if (!LibretroNativeBridge.isNativeAvailable) {
            Log.w(TAG, "Native libretro bridge unavailable; staying in demo mode")
            return false
        }

        val (spec, romFile) = if (demoModeEnabled) {
            // Pure Demo Mode: strictly uses bundled free open-source demo ROMs (never reads device storage)
            val demoResolved = RomResolver.resolveForDemoMode(context, game) ?: return false
            val demoSpec = CoreRegistry.specFor(demoResolved.platform) ?: return false
            demoSpec to demoResolved.file
        } else {
            val realSpec = CoreRegistry.specFor(game.platform) ?: return false
            val realRom = RomResolver.resolve(
                context = context,
                game = game,
                spec = realSpec,
                configuredRomDir = romSearchRoot,
                includeBundledAssets = false,
            ) ?: return false
            realSpec to realRom
        }
        val corePath = CoreRegistry.resolveCorePath(context, spec)

        val loaded = synchronized(coreLock) {
            val coreOk = LibretroNativeBridge.nativeLoadCore(
                corePath = corePath,
                systemDir = store.systemDirectory().absolutePath,
                saveDir = store.saveDirectory().absolutePath,
            )
            if (!coreOk) return@synchronized false

            val romOk = LibretroNativeBridge.nativeLoadRom(romFile.absolutePath)
            if (!romOk) {
                LibretroNativeBridge.nativeUnload()
                return@synchronized false
            }

            store.loadSram(game)?.let { sram ->
                LibretroNativeBridge.nativeSetSram(sram)
            }
            true
        }

        if (!loaded) {
            Log.e(TAG, "Failed loading core=$corePath or ROM=${romFile.absolutePath}")
            return false
        }

        val restoredSlots = store.loadAllSlotMetadata(game)
        for (i in saveSlots.indices) {
            saveSlots[i] = restoredSlots[i]
        }

        coreFps = LibretroNativeBridge.nativeGetFps().takeIf { it in 15.0..120.0 } ?: 60.0
        val sampleRate = LibretroNativeBridge.nativeGetSampleRate().takeIf { it in 8000.0..96000.0 } ?: 48000.0
        activeCoreDefaultWidth = spec.defaultWidth
        activeCoreDefaultHeight = spec.defaultHeight
        loadedRomName = romFile.name

        audioOutput = EmulatorAudioOutput(sampleRate, initialSpatialEnabled = spatialAudioEnabled).apply {
            setVolumeGain(audioGain)
            setPaused(isPaused)
            attachSpatialEntity(spatialAudioTargetEntity, spatialAudioEnabled)
        }
        isRunningRealCore = true
        startEmulatorThread()

        Log.i(
            TAG,
            "Started real libretro core ${spec.libraryName} | ROM=${romFile.name} | fps=$coreFps | audio=${sampleRate}Hz",
        )
        return true
    }

    /** Binds or updates PICO Spatial Audio emission directly on the 3D TV Entity. */
    fun attachSpatialEntity(entity: Entity?, enabled: Boolean) {
        spatialAudioTargetEntity = entity
        spatialAudioEnabled = enabled
        audioOutput?.attachSpatialEntity(entity, enabled)
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        spatialAudioEnabled = enabled
        audioOutput?.attachSpatialEntity(spatialAudioTargetEntity, enabled)
    }

    private fun startEmulatorThread() {
        threadRunning = true
        emulatorThread = Thread(
            {
                var nextFrameDeadlineNs = System.nanoTime()
                var wasPaused = isPaused

                while (threadRunning) {
                    val pausedNow = isPaused
                    if (pausedNow) {
                        wasPaused = true
                        try {
                            Thread.sleep(16L)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }

                    if (wasPaused) {
                        wasPaused = false
                        nextFrameDeadlineNs = System.nanoTime()
                    }

                    val speed = speedMultiplier.coerceIn(0.25f, 4.0f)
                    val frameIntervalNs = (1_000_000_000.0 / (coreFps * speed)).toLong().coerceAtLeast(1_000_000L)

                    val inputMask = inputMapper.pollAndTickFrame()
                    LibretroNativeBridge.nativeSetInputMask(0, inputMask)

                    var audioSamples = 0
                    synchronized(coreLock) {
                        if (!threadRunning) return@synchronized
                        LibretroNativeBridge.nativeRunFrame()
                        frameTick++
                        audioSamples = LibretroNativeBridge.nativeDrainAudio(audioScratch)
                    }

                    if (audioSamples > 0 && speed <= 1.5f && !isPaused) {
                        audioOutput?.write(audioScratch, audioSamples)
                    }

                    nextFrameDeadlineNs += frameIntervalNs
                    val nowNs = System.nanoTime()
                    val sleepNs = nextFrameDeadlineNs - nowNs
                    if (sleepNs > 0L) {
                        val ms = sleepNs / 1_000_000L
                        val ns = (sleepNs % 1_000_000L).toInt()
                        try {
                            Thread.sleep(ms, ns)
                        } catch (_: InterruptedException) {
                            break
                        }
                    } else if (sleepNs < -frameIntervalNs * 4L) {
                        // Clamp runaway catch-up after GC or window switch.
                        nextFrameDeadlineNs = nowNs
                    }
                }
            },
            "LibretroEmuThread",
        ).apply {
            priority = (Thread.NORM_PRIORITY + 2).coerceAtMost(Thread.MAX_PRIORITY)
            start()
        }
    }

    private fun stopRealSession() {
        if (!isRunningRealCore && emulatorThread == null) return

        threadRunning = false
        val worker = emulatorThread
        emulatorThread = null
        if (worker != null && worker !== Thread.currentThread()) {
            worker.interrupt()
            runCatching { worker.join(500) }
        }

        val currentGame = activeGame
        synchronized(coreLock) {
            if (isRunningRealCore && currentGame != null && saveStore != null) {
                LibretroNativeBridge.nativeGetSram()?.let { sram ->
                    saveStore.saveSram(currentGame, sram)
                }
            }
            if (LibretroNativeBridge.isNativeAvailable) {
                LibretroNativeBridge.nativeUnload()
            }
        }

        audioOutput?.close()
        audioOutput = null
        isRunningRealCore = false
        loadedRomName = null
    }

    private var rawCoreBitmap: Bitmap? = null
    private var cachedOverlayBitmap: Bitmap? = null
    private var cachedOverlayFilter: FilterMode? = null
    private var cachedOverlayW: Int = 0
    private var cachedOverlayH: Int = 0
    private val nearestBlitPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }

    private fun renderRealCoreBitmap(reuseBitmap: Bitmap?): Bitmap {
        val coreW = LibretroNativeBridge.nativeGetFrameWidth()
        val coreH = LibretroNativeBridge.nativeGetFrameHeight()
        val w = if (coreW > 0) coreW else activeCoreDefaultWidth
        val h = if (coreH > 0) coreH else activeCoreDefaultHeight

        val raw = rawCoreBitmap?.takeIf { !it.isRecycled && it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                rawCoreBitmap?.let { old -> if (!old.isRecycled) old.recycle() }
                rawCoreBitmap = it
            }

        val copied = if (coreW > 0 && coreH > 0) {
            LibretroNativeBridge.nativeCopyFrameToBitmap(raw)
        } else {
            false
        }
        if (!copied) {
            raw.eraseColor(Color.BLACK)
        }

        // 2x nearest-neighbor upscale for <= 480x360 retro cores so CRISP_PIXELS, CRT scanlines,
        // RGB phosphor triads, and LCD dot-matrix grids stay razor-sharp even under GPU bilinear filtering!
        val scale = if (w <= 480 && h <= 360) 2 else 1
        val outW = w * scale
        val outH = h * scale

        val bmp = if (
            reuseBitmap != null &&
            reuseBitmap.isMutable &&
            reuseBitmap.config == Bitmap.Config.ARGB_8888 &&
            reuseBitmap.width == outW &&
            reuseBitmap.height == outH
        ) {
            reuseBitmap
        } else {
            Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        }

        val canvas = Canvas(bmp)
        canvas.drawBitmap(raw, Rect(0, 0, w, h), Rect(0, 0, outW, outH), nearestBlitPaint)

        if (activeFilter != FilterMode.CRISP_PIXELS || isPaused) {
            drawFilterAndPauseOverlay(canvas, outW.toFloat(), outH.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG))
        }
        return bmp
    }

    private fun renderPlaceholderBitmap(reuseBitmap: Bitmap?): Bitmap {
        val bmp = if (
            reuseBitmap != null &&
            reuseBitmap.isMutable &&
            reuseBitmap.config == Bitmap.Config.ARGB_8888 &&
            reuseBitmap.width == FB_WIDTH &&
            reuseBitmap.height == FB_HEIGHT
        ) {
            reuseBitmap
        } else {
            Bitmap.createBitmap(FB_WIDTH, FB_HEIGHT, Bitmap.Config.ARGB_8888)
        }
        val game = activeGame ?: return bmp
        val canvas = Canvas(bmp)
        val baseColor = game.boxColorHex.toInt()
        val accentColor = game.accentColorHex.toInt()

        // Sky gradient backdrop
        canvas.drawColor(
            Color.rgb(
                (Color.red(baseColor) * 0.45f).toInt().coerceIn(8, 80),
                (Color.green(baseColor) * 0.45f).toInt().coerceIn(12, 90),
                (Color.blue(baseColor) * 0.65f).toInt().coerceIn(24, 130),
            ),
        )

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Parallax retro stars / castle towers
        p.color = Color.argb(120, 255, 255, 255)
        for (i in 0..14) {
            val sx = ((i * 53 - frameTick / (1 + i % 2)) % FB_WIDTH + FB_WIDTH) % FB_WIDTH
            val sy = 26f + (i * 29 % 92)
            canvas.drawRect(sx.toFloat(), sy, sx + 2f, sy + 2f, p)
        }

        // Moon / Arena Emblem
        p.color = accentColor
        p.alpha = 185
        canvas.drawCircle(252f, 52f, 22f, p)

        // Checkered retro floor tiles scrolling smoothly
        p.color = Color.rgb(22, 42, 34)
        canvas.drawRect(0f, 196f, FB_WIDTH.toFloat(), FB_HEIGHT.toFloat(), p)
        p.color = accentColor
        p.alpha = 210
        canvas.drawRect(0f, 196f, FB_WIDTH.toFloat(), 202f, p)

        // Animated Enemy Boss / Floating Question Target
        val enemyX = 218f + cos(frameTick * 0.05).toFloat() * 34f
        val enemyY = 128f + sin(frameTick * 0.09).toFloat() * 20f
        p.color = Color.rgb(239, 68, 68)
        canvas.drawRoundRect(RectF(enemyX - 16f, enemyY - 16f, enemyX + 16f, enemyY + 16f), 6f, 6f, p)
        p.color = Color.YELLOW
        canvas.drawCircle(enemyX - 5f, enemyY - 3f, 3f, p)
        canvas.drawCircle(enemyX + 5f, enemyY - 3f, 3f, p)

        // Hero Sprite
        p.color = Color.WHITE
        canvas.drawRoundRect(RectF(heroX - 13f, heroY - 26f, heroX + 13f, heroY + 22f), 5f, 5f, p)
        p.color = accentColor
        canvas.drawRoundRect(RectF(heroX - 10f, heroY - 22f, heroX + 10f, heroY - 6f), 4f, 4f, p)
        if (attackFlash > 0) {
            p.color = Color.YELLOW
            canvas.drawRoundRect(RectF(heroX + 14f, heroY - 10f, heroX + 76f, heroY - 2f), 3f, 3f, p)
        }

        // Retro HUD header strip
        p.color = Color.argb(195, 10, 14, 24)
        canvas.drawRect(0f, 0f, FB_WIDTH.toFloat(), 24f, p)
        p.color = Color.WHITE
        p.textSize = 11f
        p.isFakeBoldText = true
        canvas.drawText(game.title.take(12), 8f, 16f, p)
        p.color = Color.rgb(250, 204, 21)
        val discText = if (game.isMultiDisc) "D$currentDisc/${game.totalDiscs} " else ""
        canvas.drawText("${discText}${speedMultiplier}x  SCORE $score", 168f, 16f, p)

        drawFilterAndPauseOverlay(canvas, FB_WIDTH.toFloat(), FB_HEIGHT.toFloat(), p)
        return bmp
    }

    private fun getOrBuildFilterOverlay(mode: FilterMode, w: Int, h: Int): Bitmap? {
        if (mode == FilterMode.CRISP_PIXELS || w <= 0 || h <= 0) return null
        val existing = cachedOverlayBitmap
        if (existing != null && !existing.isRecycled &&
            cachedOverlayFilter == mode && cachedOverlayW == w && cachedOverlayH == h
        ) {
            return existing
        }
        existing?.let { if (!it.isRecycled) it.recycle() }
        val ov = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(ov)
        val p = Paint().apply { isAntiAlias = false; strokeWidth = 1f }
        val wf = w.toFloat()
        val hf = h.toFloat()

        when (mode) {
            FilterMode.CRT_SCANLINES -> {
                // Crisp 1-on/1-off CRT scanlines + subtle warm CRT glass radial vignette
                p.color = Color.argb(148, 0, 0, 0)
                var y = 1f
                while (y < hf) {
                    c.drawLine(0f, y, wf, y, p)
                    y += 2f
                }
                val vig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.5f, hf * 0.5f, maxOf(wf, hf) * 0.68f,
                        intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(18, 0, 0, 0), Color.argb(135, 0, 0, 0)),
                        floatArrayOf(0f, 0.62f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                c.drawRect(0f, 0f, wf, hf, vig)
            }
            FilterMode.PHOSPHOR_GLOW -> {
                // Classic arcade RGB aperture-grille phosphor triads + gentle horizontal scanlines + warm phosphor bloom + CRT vignette
                val rCol = Color.argb(46, 255, 65, 65)
                val gCol = Color.argb(46, 70, 255, 110)
                val bCol = Color.argb(46, 70, 140, 255)
                var x = 0f
                var colIdx = 0
                while (x < wf) {
                    p.color = when (colIdx % 3) {
                        0 -> rCol
                        1 -> gCol
                        else -> bCol
                    }
                    c.drawLine(x, 0f, x, hf, p)
                    x += 1f
                    colIdx++
                }
                p.color = Color.argb(82, 0, 12, 6)
                var y = 1f
                while (y < hf) {
                    c.drawLine(0f, y, wf, y, p)
                    y += 2f
                }
                val bloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.5f, hf * 0.5f, maxOf(wf, hf) * 0.66f,
                        intArrayOf(Color.argb(26, 130, 255, 195), Color.argb(12, 60, 220, 160), Color.argb(125, 0, 10, 8)),
                        floatArrayOf(0f, 0.58f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                c.drawRect(0f, 0f, wf, hf, bloom)
            }
            FilterMode.LCD_DOT_MATRIX -> {
                // High-contrast handheld LCD pixel matrix grid (1 cell per original pixel) + warm retro sage-green LCD tint
                c.drawColor(Color.argb(30, 155, 188, 70))
                val pitch = if (w >= 480) 2f else 3f
                p.color = Color.argb(118, 18, 30, 16)
                var y = pitch - 1f
                while (y < hf) {
                    c.drawLine(0f, y, wf, y, p)
                    y += pitch
                }
                var x = pitch - 1f
                while (x < wf) {
                    c.drawLine(x, 0f, x, hf, p)
                    x += pitch
                }
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.5f, hf * 0.5f, maxOf(wf, hf) * 0.72f,
                        intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(72, 12, 22, 10)),
                        floatArrayOf(0.68f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                c.drawRect(0f, 0f, wf, hf, edge)
            }
            FilterMode.CRISP_PIXELS -> Unit
        }
        cachedOverlayBitmap = ov
        cachedOverlayFilter = mode
        cachedOverlayW = w
        cachedOverlayH = h
        return ov
    }

    private fun drawFilterAndPauseOverlay(canvas: Canvas, width: Float, height: Float, p: Paint) {
        val overlay = getOrBuildFilterOverlay(activeFilter, width.toInt(), height.toInt())
        if (overlay != null) {
            canvas.drawBitmap(overlay, 0f, 0f, null)
        }

        if (isPaused) {
            p.color = Color.argb(145, 0, 0, 0)
            canvas.drawRect(0f, 0f, width, height, p)
            p.color = Color.WHITE
            p.textSize = (height * 0.08f).coerceAtLeast(14f)
            p.isFakeBoldText = true
            canvas.drawText("PAUSED", width * 0.36f, height * 0.52f, p)
        }
    }
}
