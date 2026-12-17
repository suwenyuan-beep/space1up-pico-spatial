package com.yuha.picoretromuseum.spatial3d

import com.yuha.picoretromuseum.model.DioramaTheme
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import com.yuha.picoretromuseum.model.PlatformType
import kotlin.math.min

/**
 * Pure-Kotlin 2D viewport slot bounds relative to a parent SpatialView container (in pixels).
 */
data class PlanarSlotRect(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
)

/**
 * Computed 3D local transform inside a Form.Planar SpatialView coordinate space (meters).
 */
data class PlanarSlotTransform3D(
    val x: Float,
    val y: Float,
    val z: Float,
    val scale: Float,
    val visible: Boolean,
)

/**
 * Verified world-space bounding extents & presentation angles for 58 bundled Amiibo / Publisher .glb assets.
 */
data class PlanarDioramaDisplaySpec(
    val halfExtentX: Float,
    val halfExtentY: Float,
    val centerY: Float,
    val basePitchDeg: Float,
    val baseYawDeg: Float,
) {
    companion object {
        fun forTheme(theme: DioramaTheme): PlanarDioramaDisplaySpec =
            if (theme.name.startsWith("PUB_")) {
                PlanarDioramaDisplaySpec(
                    halfExtentX = 0.095f,
                    halfExtentY = 0.068f,
                    centerY = 0.064f,
                    basePitchDeg = 8f,
                    baseYawDeg = 0f,
                )
            } else {
                PlanarDioramaDisplaySpec(
                    halfExtentX = 0.095f,
                    halfExtentY = 0.095f,
                    centerY = 0.090f,
                    basePitchDeg = 10f,
                    baseYawDeg = 0f,
                )
            }
    }
}

/**
 * Verified world-space dimensions & label mount coordinates for platform-accurate 3D cartridges,
 * optical discs, and arcade JAMMA PCBs.
 */
data class PlanarGameMediaSpec(
    val glbAsset: String,
    val halfExtentX: Float,
    val halfExtentY: Float,
    val labelW: Float,
    val labelH: Float,
    val labelY: Float,
    val labelZ: Float,
    val isCircularDisc: Boolean,
    val labelX: Float = 0f,
    val labelCurveDrop: Float = 0f,
) {
    companion object {
        /** Fast header-only check: returns true if an FC game's _label.webp is portrait (US NES cart). */
        fun isPortraitFcLabelAsset(assets: AssetManager?, gameId: String): Boolean {
            if (assets == null) return false
            return runCatching {
                assets.open("game_covers/${gameId}_label.webp").use { stream ->
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(stream, null, opts)
                    opts.outWidth > 0 && opts.outHeight > 0 && opts.outWidth < opts.outHeight
                }
            }.getOrDefault(false)
        }

        fun forPlatform(platform: PlatformType, useUsNesCart: Boolean = false): PlanarGameMediaSpec = when {
            platform == PlatformType.FC && useUsNesCart -> PlanarGameMediaSpec(
                glbAsset = "cart_nes.glb",
                halfExtentX = 0.045f,
                halfExtentY = 0.050f,
                labelW = 0.0405f,
                labelH = 0.0635f,
                labelY = 0.0160f,
                labelZ = 0.0076f,
                isCircularDisc = false,
                labelX = 0.0145f,
            )
            platform == PlatformType.FC -> PlanarGameMediaSpec(
                glbAsset = "cart_fc.glb",
                halfExtentX = 0.056f,
                halfExtentY = 0.038f,
                labelW = 0.0870f,
                labelH = 0.0430f,
                labelY = -0.0025f,
                labelZ = 0.0087f,
                isCircularDisc = false,
            )
            platform == PlatformType.SFC || platform == PlatformType.N64 || platform == PlatformType.ALL -> PlanarGameMediaSpec(
                glbAsset = "cart_sfc.glb",
                halfExtentX = 0.065f,
                halfExtentY = 0.040f,
                labelW = 0.0960f,
                labelH = 0.0300f,
                labelY = 0.0161f,
                labelZ = 0.00985f,
                isCircularDisc = false,
                labelCurveDrop = 0.00195f,
            )
            platform == PlatformType.GBC || platform == PlatformType.GB -> PlanarGameMediaSpec(
                glbAsset = "cart_gbc.glb",
                halfExtentX = 0.035f,
                halfExtentY = 0.046f,
                labelW = 0.0438f,
                labelH = 0.0378f,
                labelY = -0.0071f,
                labelZ = 0.0035f,
                isCircularDisc = false,
            )
            platform == PlatformType.GBA -> PlanarGameMediaSpec(
                glbAsset = "cart_gba.glb",
                halfExtentX = 0.038f,
                halfExtentY = 0.023f,
                labelW = 0.0438f,
                labelH = 0.0222f,
                labelY = -0.0020f,
                labelZ = 0.0029f,
                isCircularDisc = false,
            )
            platform == PlatformType.MD -> PlanarGameMediaSpec(
                glbAsset = "cart_md.glb",
                halfExtentX = 0.056f,
                halfExtentY = 0.037f,
                labelW = 0.0820f,
                labelH = 0.0470f,
                labelY = 0.0060f,
                labelZ = 0.0085f,
                isCircularDisc = false,
            )
            platform == PlatformType.PS1 -> PlanarGameMediaSpec(
                glbAsset = "media_ps1.glb",
                halfExtentX = 0.058f,
                halfExtentY = 0.058f,
                labelW = 0.1116f,
                labelH = 0.1116f,
                labelY = 0.000f,
                labelZ = 0.0010f,
                isCircularDisc = true,
            )
            else -> PlanarGameMediaSpec(
                glbAsset = "cart_arcade.glb",
                halfExtentX = 0.063f,
                halfExtentY = 0.053f,
                labelW = 0.064f,
                labelH = 0.044f,
                labelY = 0.006f,
                labelZ = 0.0102f,
                isCircularDisc = false,
            )
        }
    }
}

/**
 * Pure-Kotlin 2D-to-3D slot projection and cartridge drop animation math for Form.Planar SpatialViews.
 */
object PlanarGrid3DMath {

    fun computeSlotPlacement(
        slot: PlanarSlotRect,
        gridWidthPx: Float,
        gridHeightPx: Float,
        viewHalfWidthM: Float,
        viewHalfHeightM: Float,
        backZ: Float,
        modelHalfExtentX: Float,
        modelHalfExtentY: Float,
        isEmphasized: Boolean,
        isHidden: Boolean,
        fillRatio: Float = 0.80f,
    ): PlanarSlotTransform3D {
        if (isHidden ||
            gridWidthPx <= 0.001f ||
            gridHeightPx <= 0.001f ||
            viewHalfWidthM <= 0.001f ||
            viewHalfHeightM <= 0.001f ||
            slot.widthPx <= 0.001f ||
            slot.heightPx <= 0.001f ||
            modelHalfExtentX <= 0.0001f ||
            modelHalfExtentY <= 0.0001f
        ) {
            return PlanarSlotTransform3D(0f, 0f, backZ, 0f, visible = false)
        }

        val uNorm = (slot.leftPx + slot.widthPx * 0.5f) / gridWidthPx
        val vNorm = (slot.topPx + slot.heightPx * 0.5f) / gridHeightPx
        val x = (uNorm * 2f - 1f) * viewHalfWidthM
        val y = (1f - vNorm * 2f) * viewHalfHeightM

        val slotHalfW = (slot.widthPx / gridWidthPx) * viewHalfWidthM
        val slotHalfH = (slot.heightPx / gridHeightPx) * viewHalfHeightM

        val baseScale = min(
            (slotHalfW * fillRatio) / modelHalfExtentX,
            (slotHalfH * fillRatio) / modelHalfExtentY,
        )
        val scale = if (isEmphasized) baseScale * 1.10f else baseScale
        val baseForwardZ = (min(slotHalfW, slotHalfH) * 0.36f).coerceIn(0.012f, 0.032f)
        val z = backZ + baseForwardZ + (if (isEmphasized) 0.012f else 0f)

        return PlanarSlotTransform3D(
            x = x,
            y = y,
            z = z,
            scale = scale,
            visible = true,
        )
    }

    fun computeDropAnimation(
        start: PlanarSlotTransform3D,
        targetX: Float,
        targetY: Float,
        targetZ: Float,
        progress: Float,
    ): PlanarSlotTransform3D {
        if (!start.visible || start.scale <= 0f) {
            return PlanarSlotTransform3D(targetX, targetY, targetZ, 0f, visible = false)
        }
        val p = progress.coerceIn(0f, 1f)
        val smooth = p * p * (3f - 2f * p)
        return if (p <= 0.35f) {
            val phase1 = p / 0.35f
            val t1 = phase1 * phase1 * (3f - 2f * phase1)
            val liftZ = kotlin.math.sin(phase1 * kotlin.math.PI.toFloat() * 0.5f) * 0.022f
            PlanarSlotTransform3D(
                x = start.x + (targetX - start.x) * (t1 * 0.45f),
                y = start.y + 0.012f * phase1,
                z = start.z + liftZ,
                scale = start.scale,
                visible = true,
            )
        } else {
            val phase2 = (p - 0.35f) / 0.65f
            val t2 = phase2 * phase2 * (3f - 2f * phase2)
            val midX = start.x + (targetX - start.x) * 0.45f
            val midY = start.y + 0.012f
            val midZ = start.z + 0.022f
            PlanarSlotTransform3D(
                x = midX + (targetX - midX) * t2,
                y = midY + (targetY - midY) * t2,
                z = midZ + (targetZ - midZ) * smooth,
                scale = start.scale,
                visible = true,
            )
        }
    }

    fun hitTestSlotKey(
        xPx: Float,
        yPx: Float,
        rects: Map<String, PlanarSlotRect>,
    ): String? {
        for ((key, rect) in rects) {
            if (rect.widthPx <= 0f || rect.heightPx <= 0f) continue
            if (xPx in rect.leftPx..(rect.leftPx + rect.widthPx) &&
                yPx in rect.topPx..(rect.topPx + rect.heightPx)
            ) {
                return key
            }
        }
        return null
    }
}
