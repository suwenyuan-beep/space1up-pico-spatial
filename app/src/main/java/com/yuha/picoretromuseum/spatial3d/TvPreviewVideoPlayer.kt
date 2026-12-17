package com.yuha.picoretromuseum.spatial3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.MediaPlayer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.yuha.picoretromuseum.emulator.RomResolver
import com.yuha.picoretromuseum.model.RetroGame
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hardware-decoded preview video player for `assets/game_videos/<gameId>.mp4` and local real-mode videos.
 * Uses Android-standard EGL14 + [SurfaceTexture] (GL_TEXTURE_EXTERNAL_OES) -> offscreen 320x240 Pbuffer
 * -> `glReadPixels(GL_RGBA)` into a ping-pong [Bitmap] so hardware YUV video frames work reliably on
 * PICO Space Pro (and all Snapdragon XR devices), with full synchronized audio playback.
 */
class TvPreviewVideoPlayer(private val appContext: Context) {

    companion object {
        private const val TAG = "Space1UPPreviewVid"
        private const val SURFACE_W = 320
        private const val SURFACE_H = 240

        private const val VERT_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aTex;
            uniform mat4 uTexMatrix;
            varying vec2 vTex;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vTex = (uTexMatrix * vec4(aTex, 0.0, 1.0)).xy;
            }
        """

        private const val FRAG_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTex;
            varying vec2 vTex;
            void main() {
                gl_FragColor = texture2D(uTex, vTex);
            }
        """
    }

    @Volatile
    var latestFrameBitmap: Bitmap? = null
        private set

    @Volatile
    var activeGameId: String? = null
        private set

    @Volatile
    var completedTick: Int = 0
        private set

    @Volatile
    var isPlayingAudibleVideo: Boolean = false
        private set

    private val lock = Any()
    private val workerThread = HandlerThread("Space1UPPreviewVideo").apply { start() }
    private val workerHandler = Handler(workerThread.looper)

    private var mediaPlayer: MediaPlayer? = null
    private val pingPong = arrayOfNulls<Bitmap>(2)
    private var pingIdx = 0
    private var disposed = false

    // Offscreen EGL14 + SurfaceTexture OES pipeline (created & accessed strictly on workerThread)
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var oesTexId: Int = 0
    private var glProgram: Int = 0
    private var aPosLoc: Int = -1
    private var aTexLoc: Int = -1
    private var uTexMatrixLoc: Int = -1
    private var uTexLoc: Int = -1
    private var quadBuf: FloatBuffer? = null
    private var pixelBuf: ByteBuffer? = null
    private val texMatrix = FloatArray(16)
    private var surfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var glReady = false

    fun playGame(game: RetroGame, muted: Boolean = false, loop: Boolean = true) {
        if (disposed || activeGameId == game.id) return
        activeGameId = game.id
        workerHandler.post { startInternal(game, muted = muted, loop = loop) }
    }

    fun stop() {
        isPlayingAudibleVideo = false
        if (activeGameId == null && latestFrameBitmap == null) return
        activeGameId = null
        latestFrameBitmap = null
        workerHandler.post { stopInternal() }
    }

    fun release() {
        disposed = true
        isPlayingAudibleVideo = false
        activeGameId = null
        latestFrameBitmap = null
        workerHandler.post {
            stopInternal()
            releaseEglPipeline()
            workerThread.quitSafely()
        }
    }

    private fun ensureEglPipeline(): Surface? {
        if (glReady && videoSurface != null) return videoSurface
        return runCatching {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "eglGetDisplay failed" }
            val vers = IntArray(2)
            check(EGL14.eglInitialize(eglDisplay, vers, 0, vers, 1)) { "eglInitialize failed" }

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            check(EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0) {
                "eglChooseConfig failed"
            }
            val cfg = configs[0]!!

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }

            val pbufAttribs = intArrayOf(
                EGL14.EGL_WIDTH, SURFACE_W,
                EGL14.EGL_HEIGHT, SURFACE_H,
                EGL14.EGL_NONE,
            )
            eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, cfg, pbufAttribs, 0)
            check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed" }
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }

            // Compile OES textured quad shader
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERT_SHADER)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAG_SHADER)
            glProgram = GLES20.glCreateProgram()
            GLES20.glAttachShader(glProgram, vs)
            GLES20.glAttachShader(glProgram, fs)
            GLES20.glLinkProgram(glProgram)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)

            aPosLoc = GLES20.glGetAttribLocation(glProgram, "aPos")
            aTexLoc = GLES20.glGetAttribLocation(glProgram, "aTex")
            uTexMatrixLoc = GLES20.glGetUniformLocation(glProgram, "uTexMatrix")
            uTexLoc = GLES20.glGetUniformLocation(glProgram, "uTex")

            // Fullscreen quad with V flipped so glReadPixels (bottom-up) produces top-down Bitmap rows directly
            val verts = floatArrayOf(
                -1f, -1f, 0f, 1f,
                 1f, -1f, 1f, 1f,
                -1f,  1f, 0f, 0f,
                 1f,  1f, 1f, 0f,
            )
            quadBuf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(verts)
                position(0)
            }
            pixelBuf = ByteBuffer.allocateDirect(SURFACE_W * SURFACE_H * 4).order(ByteOrder.nativeOrder())

            val texIds = IntArray(1)
            GLES20.glGenTextures(1, texIds, 0)
            oesTexId = texIds[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            surfaceTexture = SurfaceTexture(oesTexId).apply {
                setDefaultBufferSize(SURFACE_W, SURFACE_H)
                setOnFrameAvailableListener({ st ->
                    onVideoFrameAvailable(st)
                }, workerHandler)
            }
            videoSurface = Surface(surfaceTexture)
            glReady = true
            Log.i(TAG, "EGL14 SurfaceTexture OES video pipeline initialized (${SURFACE_W}x${SURFACE_H})")
            videoSurface
        }.onFailure { err ->
            Log.e(TAG, "Failed initializing EGL14 video pipeline", err)
            releaseEglPipeline()
        }.getOrNull()
    }

    private fun onVideoFrameAvailable(st: SurfaceTexture) {
        if (disposed || activeGameId == null || !glReady) {
            runCatching { st.updateTexImage() }
            return
        }
        runCatching {
            if (EGL14.eglGetCurrentContext() != eglContext) {
                EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            }
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)

            GLES20.glViewport(0, 0, SURFACE_W, SURFACE_H)
            GLES20.glUseProgram(glProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
            GLES20.glUniform1i(uTexLoc, 0)
            GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)

            val qb = quadBuf ?: return
            qb.position(0)
            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 16, qb)
            qb.position(2)
            GLES20.glEnableVertexAttribArray(aTexLoc)
            GLES20.glVertexAttribPointer(aTexLoc, 2, GLES20.GL_FLOAT, false, 16, qb)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            val pb = pixelBuf ?: return
            pb.rewind()
            GLES20.glReadPixels(0, 0, SURFACE_W, SURFACE_H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pb)
            pb.rewind()

            val idx = pingIdx and 1
            pingIdx++
            var bmp = pingPong[idx]
            if (bmp == null || bmp.width != SURFACE_W || bmp.height != SURFACE_H) {
                bmp = Bitmap.createBitmap(SURFACE_W, SURFACE_H, Bitmap.Config.ARGB_8888)
                pingPong[idx] = bmp
            }
            bmp.copyPixelsFromBuffer(pb)
            if (!disposed && activeGameId != null) {
                latestFrameBitmap = bmp
            }
        }.onFailure { err ->
            Log.w(TAG, "OES frame readback skipped: ${err.message}")
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, src)
        GLES20.glCompileShader(id)
        return id
    }

    private fun releaseEglPipeline() {
        glReady = false
        runCatching { videoSurface?.release() }
        videoSurface = null
        runCatching { surfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { surfaceTexture?.release() }
        surfaceTexture = null
        if (oesTexId != 0) {
            runCatching { GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0) }
            oesTexId = 0
        }
        if (glProgram != 0) {
            runCatching { GLES20.glDeleteProgram(glProgram) }
            glProgram = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            runCatching {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            runCatching { EGL14.eglTerminate(eglDisplay) }
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    private fun startInternal(game: RetroGame, muted: Boolean = false, loop: Boolean = true) {
        val gameId = game.id
        synchronized(lock) {
            stopInternalLocked()
            if (disposed || activeGameId != gameId) return

            val assetPath = "game_videos/$gameId.mp4"
            val surface = ensureEglPipeline()
            if (surface == null) {
                latestFrameBitmap = buildNoVideoInfoCard(game)
                return
            }

            val player = MediaPlayer()
            val localVideo = RomResolver.findLocalVideoForGame(game)

            val preparedSource = if (localVideo != null) {
                runCatching {
                    player.setDataSource(localVideo.absolutePath)
                    true
                }.getOrDefault(false)
            } else {
                runCatching {
                    val afd = appContext.assets.openFd(assetPath)
                    afd.use {
                        player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                    }
                    true
                }.getOrElse {
                    // Fallback when APK compresses .mp4 assets: extract cleanly to cache file
                    runCatching {
                        val tmpFile = File(appContext.cacheDir, "preview_video_$gameId.mp4")
                        if (!tmpFile.isFile || tmpFile.length() == 0L) {
                            appContext.assets.open(assetPath).use { input ->
                                tmpFile.outputStream().use { output -> input.copyTo(output) }
                            }
                        }
                        player.setDataSource(tmpFile.absolutePath)
                        true
                    }.getOrDefault(false)
                }
            }

            if (!preparedSource) {
                runCatching { player.release() }
                if (!disposed && activeGameId == gameId) {
                    latestFrameBitmap = buildNoVideoInfoCard(game)
                }
                return
            }

            runCatching {
                player.setSurface(surface)
                player.isLooping = loop
                val vol = if (muted) 0f else 0.75f
                player.setVolume(vol, vol)
                if (!loop) {
                    player.setOnCompletionListener {
                        if (!disposed && activeGameId == gameId) {
                            completedTick++
                        }
                    }
                }
                player.setOnPreparedListener { mp ->
                    if (!disposed && activeGameId == gameId) {
                        Log.i(TAG, "Starting preview video playback for $gameId")
                        isPlayingAudibleVideo = !muted
                        runCatching { mp.start() }
                    } else {
                        runCatching { mp.release() }
                    }
                }
                player.setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "MediaPlayer error for $gameId: what=$what extra=$extra")
                    isPlayingAudibleVideo = false
                    stopInternal()
                    if (!disposed && activeGameId == gameId) {
                        latestFrameBitmap = buildNoVideoInfoCard(game)
                    }
                    true
                }
                mediaPlayer = player
                player.prepareAsync()
            }.onFailure { err ->
                Log.w(TAG, "Failed starting preview video $gameId: ${err.message}")
                runCatching { player.release() }
                mediaPlayer = null
                if (!disposed && activeGameId == gameId) {
                    latestFrameBitmap = buildNoVideoInfoCard(game)
                }
            }
        }
    }

    private fun buildNoVideoInfoCard(game: RetroGame): Bitmap {
        val w = 512
        val h = 384
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val accentColor = (0xFF000000L or (game.platform.primaryColorHex and 0xFFFFFFL)).toInt()

        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF070B14.toInt(), 0xFF15223B.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // Top platform header bar
        p.color = accentColor
        c.drawRect(0f, 0f, w.toFloat(), 50f, p)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.DEFAULT_BOLD
            textSize = 23f
        }
        c.drawText("${game.platform.shortCode} · ${game.platform.displayName}", 20f, 34f, tp)

        // Left: Crisp high-res Box Art Cover (hardware serial/CRC32 first, then bundled cover)
        val thumbRect = RectF(20f, 68f, 204f, 308f)
        val localCover = RomResolver.findLocalCoverForGame(game, "_front")
        val coverBmp = localCover?.let { f ->
            runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
        } ?: runCatching {
            appContext.assets.open("game_covers/${game.id}_front.webp").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        if (coverBmp != null) {
            // FitCenter proportional scaling so landscape/square/portrait box art NEVER stretches!
            val bw = coverBmp.width.coerceAtLeast(1).toFloat()
            val bh = coverBmp.height.coerceAtLeast(1).toFloat()
            val scale = kotlin.math.min(thumbRect.width() / bw, thumbRect.height() / bh)
            val dw = bw * scale
            val dh = bh * scale
            val left = thumbRect.left + (thumbRect.width() - dw) * 0.5f
            val top = thumbRect.top + (thumbRect.height() - dh) * 0.5f
            val fitRect = RectF(left, top, left + dw, top + dh)
            p.color = 0xFF0B1220.toInt()
            c.drawRoundRect(thumbRect, 12f, 12f, p)
            c.drawBitmap(coverBmp, Rect(0, 0, coverBmp.width, coverBmp.height), fitRect, p)
            coverBmp.recycle()
        } else {
            p.color = 0xFF1E293B.toInt()
            c.drawRoundRect(thumbRect, 14f, 14f, p)
            p.color = accentColor
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.5f
            c.drawRoundRect(thumbRect, 14f, 14f, p)
            p.style = Paint.Style.FILL
            tp.textSize = 34f
            c.drawText(game.platform.shortCode, 68f, 198f, tp)
        }

        // Right: Game Title + Year + Wrapped Chinese Game Introduction (museum plaque style)
        val textX = 224f
        tp.color = 0xFFF8FAFC.toInt()
        tp.textSize = 25f
        val titleLines = wrapTextByMaxWidth(game.title, tp, w - textX - 18f, maxLines = 2)
        var curY = 98f
        for (ln in titleLines) {
            c.drawText(ln, textX, curY, tp)
            curY += 32f
        }

        tp.color = 0xFF7DD3FC.toInt()
        tp.textSize = 17f
        tp.typeface = Typeface.DEFAULT_BOLD
        c.drawText("发行年份：${game.releaseYear}  ·  ${game.platform.shortCode}", textX, curY + 4f, tp)
        curY += 34f

        // Crisp Chinese introduction (up to 5 wrapped lines!)
        tp.color = 0xFFE2E8F0.toInt()
        tp.textSize = 16.5f
        tp.typeface = Typeface.DEFAULT
        val intro = game.description.ifBlank { "${game.platform.displayName} 经典复古名作《${game.title}》。" }
        val descLines = wrapTextByMaxWidth(intro, tp, w - textX - 18f, maxLines = 5)
        for (ln in descLines) {
            c.drawText(ln, textX, curY, tp)
            curY += 25f
        }

        // Bottom call-to-action pill
        p.color = 0xD80F172A.toInt()
        c.drawRoundRect(RectF(20f, 324f, w - 20f, 368f), 12f, 12f, p)
        tp.color = 0xFF38BDF8.toInt()
        tp.textSize = 19f
        tp.typeface = Typeface.DEFAULT_BOLD
        c.drawText("▶ 移至基座主机附近 10cm 自动插入 · 即刻游玩", 46f, 353f, tp)

        p.color = 0x16000000
        var y = 0f
        while (y < h) {
            c.drawLine(0f, y, w.toFloat(), y, p)
            y += 6f
        }
        return bmp
    }

    private fun wrapTextByMaxWidth(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val clean = text.replace('\n', ' ').trim()
        if (clean.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var start = 0
        while (start < clean.length && lines.size < maxLines) {
            val count = paint.breakText(clean, start, clean.length, true, maxWidth, null)
            if (count <= 0) break
            var end = start + count
            if (lines.size == maxLines - 1 && end < clean.length) {
                lines.add(clean.substring(start, (end - 1).coerceAtLeast(start)) + "…")
                break
            }
            lines.add(clean.substring(start, end))
            start = end
        }
        return lines
    }

    private fun stopInternal() {
        synchronized(lock) {
            stopInternalLocked()
        }
    }

    private fun stopInternalLocked() {
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.setSurface(null) }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }
}
