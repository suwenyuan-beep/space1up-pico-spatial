package com.yuha.picoretromuseum.emulator

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.pico.spatial.audio.SpatialAudioTrackExtension
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.platform.SpatialBuild
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Low-latency stereo 16-bit PCM AudioTrack output dedicated to active libretro core playback,
 * with optional PICO Spatial Audio binding to the 3D TV Entity.
 */
class EmulatorAudioOutput(
    sampleRateHz: Double,
    initialSpatialEnabled: Boolean = true,
) : AutoCloseable {
    companion object {
        private const val TAG = "EmulatorAudioOutput"
    }

    private val track: AudioTrack?
    private val spatialExt: SpatialAudioTrackExtension? =
        if (SpatialBuild.isSpatialPlatform()) SpatialAudioTrackExtension() else null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var paused = false
    @Volatile
    private var released = false

    init {
        val rate = sampleRateHz.roundToInt().coerceIn(8000, 96000)
        val minBufBytes = AudioTrack.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        // Keep ~65ms ring capacity for jitter resilience without audible lag.
        val targetBytes = max(minBufBytes, (rate * 2 * 2) / 15)

        track = runCatching {
            val builder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setSampleRate(rate)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(targetBytes)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)

            spatialExt?.let { ext ->
                runCatching {
                    ext.spatialAudioTrackExtensionConfig(
                        SpatialAudioTrackExtension.SpatialAudioMode.OBJECT,
                        initialSpatialEnabled,
                        builder,
                    )
                }
            }

            builder.build().apply { play() }
        }.onFailure { err ->
            Log.e(TAG, "Failed to initialize AudioTrack at ${rate}Hz", err)
        }.getOrNull()
    }

    /**
     * Attaches or detaches PICO Spatial Audio to the floating 3D TV Entity on the MainThread.
     */
    fun attachSpatialEntity(entity: Entity?, enabled: Boolean) {
        if (released || !SpatialBuild.isSpatialPlatform()) return
        val audioTrack = track ?: return
        val ext = spatialExt ?: return
        val applyTask = Runnable {
            if (released) return@Runnable
            runCatching {
                if (enabled && entity != null) {
                    ext.attachToEntityWithAudioTrack(entity, audioTrack)
                    ext.enableSpatialAudio(true, audioTrack)
                } else {
                    ext.enableSpatialAudio(false, audioTrack)
                    ext.release()
                }
            }.onFailure { err ->
                Log.w(TAG, "SpatialAudioTrackExtension attach/enable skipped: ${err.message}")
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyTask.run()
        } else {
            mainHandler.post(applyTask)
        }
    }

    fun write(samples: ShortArray, sampleCount: Int) {
        if (released || paused || sampleCount <= 0) return
        val audioTrack = track ?: return
        runCatching {
            audioTrack.write(samples, 0, sampleCount, AudioTrack.WRITE_NON_BLOCKING)
        }
    }

    fun setPaused(isPaused: Boolean) {
        if (released || paused == isPaused) return
        paused = isPaused
        val audioTrack = track ?: return
        runCatching {
            if (isPaused) {
                audioTrack.pause()
                audioTrack.flush()
            } else {
                audioTrack.play()
            }
        }
    }

    fun setVolumeGain(gain: Float) {
        if (released) return
        runCatching {
            track?.setVolume(gain.coerceIn(0f, 1f))
        }
    }

    override fun close() {
        if (released) return
        released = true
        val ext = spatialExt
        if (ext != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                runCatching { ext.release() }
            } else {
                mainHandler.post { runCatching { ext.release() } }
            }
        }
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
    }
}
