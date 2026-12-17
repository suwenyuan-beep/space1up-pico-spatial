package com.yuha.picoretromuseum.spatial3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Composes a distortion-free, zero-crop cartridge label texture:
 * - If the source artwork already matches the cartridge sticker's physical aspect ratio (within 8%),
 *   uses it directly at full resolution.
 * - Otherwise, fits the source artwork proportionally (CENTER_INSIDE) and fills the left/right
 *   (or top/bottom) margins with a matching blurred/tinted cartridge label skin derived from the
 *   artwork's own palette + subtle retro metallic trim, so it looks like a real printed sticker!
 */
object CartridgeLabelComposer {
    fun composeProportionalLabel(
        src: Bitmap,
        targetAspect: Float,
        accentColorHex: Long = 0xFF38BDF8L,
    ): Bitmap {
        if (src.width <= 0 || src.height <= 0 || targetAspect <= 0.1f) return src
        val srcAspect = src.width.toFloat() / src.height.toFloat()
        if (abs(srcAspect - targetAspect) / targetAspect <= 0.08f) {
            return src
        }

        val outW = 384
        val outH = (outW / targetAspect).roundToInt().coerceIn(144, 512)
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Softly blurred full-bleed artwork skin for the sidebands (downscale -> upscale with bilinear filter)
        val tinyW = 24
        val tinyH = (tinyW / targetAspect).roundToInt().coerceIn(12, 32)
        val blurredBg = Bitmap.createScaledBitmap(src, tinyW, tinyH, true)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(blurredBg, null, Rect(0, 0, outW, outH), bgPaint)
        blurredBg.recycle()

        // 2. Subtle dark retro cartridge skin overlay + diagonal sheen on sidebands
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, outW.toFloat(), outH.toFloat(),
                intArrayOf(0x880B1220.toInt(), 0x550F172A.toInt(), 0x880B1220.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), tintPaint)

        // Subtle decorative retro horizontal scanline accent on the side skin
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ((0x33L shl 24) or (accentColorHex and 0xFFFFFFL)).toInt()
            strokeWidth = 2f
        }
        canvas.drawLine(0f, outH * 0.14f, outW.toFloat(), outH * 0.14f, stripePaint)
        canvas.drawLine(0f, outH * 0.86f, outW.toFloat(), outH * 0.86f, stripePaint)

        // 3. Exact proportional CENTER_INSIDE fit of the intact cover artwork
        val pad = 4f
        val availW = outW - pad * 2f
        val availH = outH - pad * 2f
        val fitW: Float
        val fitH: Float
        if (srcAspect > availW / availH) {
            fitW = availW
            fitH = availW / srcAspect
        } else {
            fitH = availH
            fitW = availH * srcAspect
        }
        val left = (outW - fitW) * 0.5f
        val top = (outH - fitH) * 0.5f
        val dstRect = RectF(left, top, left + fitW, top + fitH)

        // Crisp subtle frame around the centered cover art
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA000000.toInt()
        }
        canvas.drawRect(left - 2f, top - 2f, left + fitW + 2f, top + fitH + 2f, shadowPaint)

        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, null, dstRect, artPaint)

        // Outer metallic sticker trim
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0x55FFFFFF
        }
        canvas.drawRect(1.5f, 1.5f, outW - 1.5f, outH - 1.5f, borderPaint)

        return out
    }
}
