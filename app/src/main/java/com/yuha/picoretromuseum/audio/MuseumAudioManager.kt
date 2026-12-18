package com.yuha.picoretromuseum.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Environment
import com.yuha.picoretromuseum.model.AudioRouteMode
import com.yuha.picoretromuseum.model.Vec3
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Handles:
 * 1. Opening ceremony chime & retro museum Lo-Fi Chiptune built-in theme
 * 2. Automatic shuffle playback of user BGM files in /sdcard/PicoRetroMuseum/bgm/
 *    with NO playlist/import UI
 * 3. Three-stage Audio Ducking (35% browse -> 0% preview video -> mute gameplay)
 * 4. Spatial SFX + Emulator audio routing (TV Spatial distance attenuation vs PICO Direct Stereo)
 */
class MuseumAudioManager(private val context: Context) : AutoCloseable {

    companion object {
        const val CUSTOM_BGM_RELATIVE_PATH = "Download/roms/bgm"
        private val EXTRA_BGM_DIRS = listOf("Download/roms/bgm", "Music", "Download/music", "PicoRetroMuseum/bgm")
        private val SUPPORTED_EXT = setOf("mp3", "ogg", "flac", "wav", "m4a")
        private const val BROWSE_VOLUME = 0.42f
        private const val SAMPLE_RATE = 22050
    }

    sealed class BgmTrack(val displayName: String) {
        data class BundledAssetTrack(val assetPath: String, val title: String) : BgmTrack(title)
        data class UserFileTrack(val file: File) : BgmTrack(file.nameWithoutExtension)
    }

    private val builtInChiptuneTracks: List<BgmTrack> = listOf(
        BgmTrack.BundledAssetTrack("bgm/bgm_01_action_stage1.ogg", "8-bit Action · Stage 1 (SubspaceAudio)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_02_action_stage2.ogg", "8-bit Action · Stage 2 (SubspaceAudio)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_03_action_stage3.ogg", "8-bit Action · Stage 3 (SubspaceAudio)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_04_action_title.ogg", "8-bit Action · Title Theme (SubspaceAudio)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_05_action_ending.ogg", "8-bit Action · Ending (SubspaceAudio)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_06_nes_mercury.ogg", "NES 2A03 · Mercury Stage (SketchyLogic)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_07_nes_venus.ogg", "NES 2A03 · Venus Stage (SketchyLogic)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_08_nes_mars.ogg", "NES 2A03 · Mars Stage (SketchyLogic)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_09_nes_boss.ogg", "NES 2A03 · Boss Battle (SketchyLogic)"),
        BgmTrack.BundledAssetTrack("bgm/bgm_10_nes_map.ogg", "NES 2A03 · World Map (SketchyLogic)"),
    )

    @Volatile
    var bgmEnabled: Boolean = true
        set(value) {
            field = value
            refreshActiveGain()
        }

    @Volatile
    var isPreviewVideoPlaying: Boolean = false
        set(value) {
            field = value
            refreshActiveGain()
        }

    @Volatile
    var isInGameplay: Boolean = false
        set(value) {
            field = value
            refreshActiveGain()
        }

    @Volatile
    var currentTrackLabel: String = builtInChiptuneTracks.first().displayName
        private set

    private var playlist: List<BgmTrack> = builtInChiptuneTracks
    private var playIndex = 0
    private var queueInitialized = false
    private var mediaPlayer: MediaPlayer? = null
    private var synthThread: Thread? = null
    @Volatile
    private var closed = false
    @Volatile
    private var synthTrackToken = 0

    fun customBgmFolder(): File {
        val sdRoot = Environment.getExternalStorageDirectory() ?: context.filesDir
        return File(sdRoot, CUSTOM_BGM_RELATIVE_PATH)
    }

    /** Scans built-in 20 FC 8-bit chiptunes + /sdcard/Music/, /sdcard/Download/music/, and /sdcard/PicoRetroMuseum/bgm/. */
    fun refreshShuffleQueue(): List<BgmTrack> {
        val sdRoot = Environment.getExternalStorageDirectory() ?: context.filesDir
        val seenPaths = HashSet<String>()
        val userTracks = mutableListOf<BgmTrack.UserFileTrack>()
        for (rel in EXTRA_BGM_DIRS) {
            val dir = File(sdRoot, rel)
            if (rel == CUSTOM_BGM_RELATIVE_PATH) {
                runCatching { if (!dir.exists()) dir.mkdirs() }
            }
            if (!dir.isDirectory) continue
            runCatching {
                dir.listFiles()
                    ?.filter { it.isFile && it.extension.lowercase() in SUPPORTED_EXT }
                    ?.forEach { f ->
                        val cp = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                        if (seenPaths.add(cp)) userTracks += BgmTrack.UserFileTrack(f)
                    }
            }
        }

        val rng = kotlin.random.Random(System.nanoTime() xor System.currentTimeMillis())
        val combined = if (userTracks.isNotEmpty()) {
            (userTracks + builtInChiptuneTracks).shuffled(rng)
        } else {
            builtInChiptuneTracks.shuffled(rng)
        }.toMutableList()
        // Guarantee the very first song on each app launch is freshly randomized and doesn't repeat the previous launch's opener
        val prefs = runCatching { context.getSharedPreferences("space1up_bgm_prefs", Context.MODE_PRIVATE) }.getOrNull()
        val lastOpener = prefs?.getString("last_opener_track", null)
        if (combined.size > 1 && lastOpener != null && combined.first().displayName == lastOpener) {
            val swapIdx = rng.nextInt(1, combined.size)
            val tmp = combined[0]
            combined[0] = combined[swapIdx]
            combined[swapIdx] = tmp
        }
        combined.firstOrNull()?.let { first ->
            prefs?.edit()?.putString("last_opener_track", first.displayName)?.apply()
        }
        playlist = combined.ifEmpty { builtInChiptuneTracks }
        playIndex = 0
        return playlist
    }

    fun startBgmLoop() {
        if (closed) return
        // Shuffle the playlist ONCE per session; afterwards always continue sequentially along the
        // locked playlist instead of re-shuffling whenever switching 2D/3D or exiting games.
        if (!queueInitialized) {
            refreshShuffleQueue()
            queueInitialized = true
        }
        if (mediaPlayer != null) {
            refreshActiveGain()
            return
        }
        startCurrentTrack()
    }

    fun skipToNextShuffleTrack() {
        if (closed || playlist.isEmpty()) return
        // Strictly walk sequentially along the pre-shuffled playlist (no mid-session re-randomization)
        playIndex = (playIndex + 1) % playlist.size
        startCurrentTrack()
    }

    private fun currentTargetGain(): Float = when {
        !bgmEnabled -> 0f
        isInGameplay -> 0f
        isPreviewVideoPlaying -> 0f
        else -> BROWSE_VOLUME
    }

    private fun refreshActiveGain() {
        val gain = currentTargetGain()
        runCatching { mediaPlayer?.setVolume(gain, gain) }
    }

    private fun startCurrentTrack() {
        stopTrackBackends()
        val track = playlist.getOrElse(playIndex) { builtInChiptuneTracks.first() }
        currentTrackLabel = track.displayName
        val player = MediaPlayer()
        val ok = runCatching {
            when (track) {
                is BgmTrack.UserFileTrack -> {
                    player.setDataSource(track.file.absolutePath)
                }
                is BgmTrack.BundledAssetTrack -> {
                    val afd = context.assets.openFd(track.assetPath)
                    player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                }
            }
            val g = currentTargetGain()
            player.setVolume(g, g)
            player.setOnCompletionListener { skipToNextShuffleTrack() }
            player.setOnErrorListener { _, _, _ ->
                skipToNextShuffleTrack()
                true
            }
            player.prepare()
            player.start()
            true
        }.getOrDefault(false)
        if (ok) {
            mediaPlayer = player
        } else {
            runCatching { player.release() }
        }
    }

    private fun stopTrackBackends() {
        synthTrackToken++
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    /** Computes left/right stereo gain according to AudioRouteMode & virtual TV spatial position. */
    fun computeGameplayGains(
        route: AudioRouteMode,
        tvPos: Vec3,
        listenerPos: Vec3 = Vec3(0f, 1.2f, 0f),
        listenerYawRad: Float = 0f,
    ): Pair<Float, Float> {
        if (route == AudioRouteMode.PICO_DIRECT) return 0.72f to 0.72f
        val rel = tvPos - listenerPos
        val dist = sqrt(rel.x * rel.x + rel.y * rel.y + rel.z * rel.z).coerceAtLeast(0.5f)
        // Smooth inverse distance attenuation suited for indoor living room
        val atten = (1.15f / (0.65f + dist * 0.65f)).coerceIn(0.18f, 0.92f)
        val azimuth = atan2(rel.x.toDouble(), (-rel.z).toDouble()).toFloat() - listenerYawRad
        val pan = sin(azimuth.toDouble()).toFloat().coerceIn(-0.85f, 0.85f)
        val left = (atten * (1f - pan * 0.45f)).coerceIn(0.05f, 1f)
        val right = (atten * (1f + pan * 0.45f)).coerceIn(0.05f, 1f)
        return left to right
    }

    /** Synthesizes crisp short spatial retro SFX without external wav assets. */
    fun playSfx(type: SfxKind, tvPos: Vec3 = Vec3(0f, 1.2f, -1.0f), route: AudioRouteMode = AudioRouteMode.TV_SPATIAL) {
        if (closed) return
        val (lGain, rGain) = computeGameplayGains(route, tvPos)
        val gain = ((lGain + rGain) * 0.5f).coerceIn(0.2f, 0.9f)
        thread(name = "RetroSfx_${type.name}", isDaemon = true) {
            val durMs = type.durationMs
            val count = (SAMPLE_RATE * durMs) / 1000
            val pcm = ShortArray(count)
            if (type == SfxKind.SPLASH_BOOT_CHIME) {
                // Cosmic retro boot chime: warm C3/G3 pad under rising 6-note 1UP bell arpeggio + shimmer tail
                val notesHz = doubleArrayOf(659.25, 783.99, 1318.51, 1046.50, 1174.66, 1567.98)
                var padPh1 = 0.0
                var padPh2 = 0.0
                var arpPh = 0.0
                var tailPh = 0.0
                for (i in 0 until count) {
                    val t = i.toFloat() / count
                    padPh1 += 2.0 * PI * 130.81 / SAMPLE_RATE
                    padPh2 += 2.0 * PI * 196.00 / SAMPLE_RATE
                    val padAttack = (t / 0.14f).coerceIn(0f, 1f)
                    val padRelease = ((1f - t) / 0.25f).coerceIn(0f, 1f)
                    val padSample = (sin(padPh1) * 0.55 + sin(padPh2) * 0.35) * padAttack * padRelease * 0.42

                    var leadSample = 0.0
                    val arpEnd = 0.62f
                    if (t in 0.08f..arpEnd) {
                        val arpPos = (t - 0.08f) / (arpEnd - 0.08f) * notesHz.size
                        val idx = arpPos.toInt().coerceIn(0, notesHz.size - 1)
                        val noteT = arpPos - idx
                        val hz = notesHz[idx]
                        arpPh += 2.0 * PI * hz / SAMPLE_RATE
                        val noteEnv = ((noteT / 0.08f).coerceIn(0f, 1f)) * (1f - noteT * 0.68f)
                        leadSample = (sin(arpPh) * 0.72 + sin(arpPh * 2.0) * 0.22 + sin(arpPh * 3.0) * 0.06) * noteEnv * 0.78
                    } else if (t > arpEnd) {
                        tailPh += 2.0 * PI * 1567.98 / SAMPLE_RATE
                        val tailT = ((t - arpEnd) / (1f - arpEnd)).coerceIn(0f, 1f)
                        val tailEnv = (1f - tailT) * (1f - tailT)
                        leadSample = (sin(tailPh) * 0.68 + sin(tailPh * 2.0) * 0.20) * tailEnv * 0.55
                    }
                    pcm[i] = ((padSample + leadSample) * gain * 9600.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            } else {
                var ph = 0.0
                for (i in 0 until count) {
                    val t = i.toFloat() / count
                    if (type == SfxKind.ZERO_G_BOUNCE_CHIME) {
                        val freq = if (t < 0.36f) 880.0 else 1318.51
                        ph += 2.0 * PI * freq / SAMPLE_RATE
                        val attack = (t / 0.08f).coerceIn(0f, 1f)
                        val decay = (1f - t) * (1f - t)
                        val raw = sin(ph) * 0.72 + sin(ph * 2.0) * 0.28
                        pcm[i] = (raw * attack * decay * gain * 8200.0).toInt().coerceIn(-32767, 32767).toShort()
                    } else {
                        val freq = when (type) {
                            SfxKind.OPENING_CHORD -> if (t < 0.35f) 523.25 else if (t < 0.7f) 659.25 else 783.99
                            SfxKind.SPLASH_BOOT_CHIME -> 1567.98
                            SfxKind.ZERO_G_BOUNCE_CHIME -> 1318.51
                            SfxKind.SPOTLIGHT_CLICK -> 880.0 + t * 220.0
                            SfxKind.BOX_OPEN -> 360.0 + t * 520.0
                            SfxKind.CART_INSERT -> if (t < 0.45f) 440.0 else 880.0
                            SfxKind.CART_EJECT -> 740.0 - t * 420.0
                            SfxKind.BOMB_TICK -> if (t < 0.4f) 1100.0 else 0.0
                            SfxKind.BOMB_BLAST -> 120.0 * (1f - t) + sin(i * 0.37) * 90.0
                            SfxKind.BLACKHOLE_BURST -> 220.0 + t * 760.0
                            SfxKind.EASTER_COIN -> if (t < 0.32f) 987.77 else 1318.51
                            SfxKind.GAME_JUMP -> 260.0 + t * 420.0
                            SfxKind.GUN_MEGAMAN -> 1320.0 - t * 880.0
                            SfxKind.GUN_LASER -> 1950.0 * (1f - t * 0.72f) + sin(t * 95.0) * 180.0
                            SfxKind.GUN_RING -> if (t < 0.30f) 1318.51 else if (t < 0.62f) 1567.98 else 2093.0
                            SfxKind.GUN_COIN -> if (t < 0.28f) 987.77 else 1318.51
                            SfxKind.GUN_TETRIS -> if (t < 0.5f) 659.25 else 523.25
                            SfxKind.GUN_FIREBALL -> 720.0 - t * 460.0 + sin(t * 70.0) * 90.0
                        }
                        ph += 2.0 * PI * freq / SAMPLE_RATE
                        val env = 1f - abs(t * 2f - 1f) * 0.6f
                        val raw = if (type == SfxKind.BOMB_BLAST) sin(ph) + sin(ph * 1.73) * 0.5 else sin(ph)
                        pcm[i] = (raw * env * gain * 9000.0).toInt().coerceIn(-32767, 32767).toShort()
                    }
                }
            }
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes((pcm.size * 2).coerceAtLeast(2048))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            }.getOrNull() ?: return@thread
            runCatching {
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(durMs.toLong() + 40L)
                track.stop()
                track.release()
            }
        }
    }

    override fun close() {
        closed = true
        stopTrackBackends()
    }
}

enum class SfxKind(val durationMs: Int) {
    OPENING_CHORD(420),
    SPLASH_BOOT_CHIME(1450),
    ZERO_G_BOUNCE_CHIME(140),
    SPOTLIGHT_CLICK(75),
    BOX_OPEN(160),
    CART_INSERT(180),
    CART_EJECT(150),
    BOMB_TICK(90),
    BOMB_BLAST(480),
    BLACKHOLE_BURST(380),
    EASTER_COIN(220),
    GAME_JUMP(120),
    GUN_MEGAMAN(140),
    GUN_LASER(170),
    GUN_RING(240),
    GUN_COIN(200),
    GUN_TETRIS(130),
    GUN_FIREBALL(160),
}
