package com.yuha.picoretromuseum.spatial3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.GroundShadowComponent
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.yuha.picoretromuseum.model.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class SplashGatePhase {
    ENTERING,
    CLOSED_IDLE,
    OPENING_FLYOUT,
    EXITING_TO_2D,
    COMPLETED,
}

data class GateEntranceTransform(
    val offsetY: Float,
    val scaleX: Float,
    val scaleY: Float,
    val scaleZ: Float,
    val groundRiftScaleX: Float,
    val groundRiftAlpha: Float,
    val marqueePowerAlpha: Float,
    val visible: Boolean,
    val done: Boolean,
)

data class GateIdleEffect(
    val breathOffsetY: Float,
    val evenBulbAlpha: Float,
    val oddBulbAlpha: Float,
    val seamGlowAlpha: Float,
    val doorTeaseAngleDeg: Float,
    val bladeHaloAlpha: Float,
)

data class GateCrtExitTransform(
    val retreatDistM: Float,
    val scaleX: Float,
    val scaleY: Float,
    val scaleZ: Float,
    val gateVisible: Boolean,
    val beamVisible: Boolean,
    val beamScaleX: Float,
    val beamScaleY: Float,
    val beamAlpha: Float,
    val starVisible: Boolean,
    val starScale: Float,
    val starAlpha: Float,
    val done: Boolean,
)

data class GateExitTo2DTransform(
    val offsetRightM: Float,
    val offsetUpM: Float,
    val scale: Float,
    val bladePulseScale: Float,
    val bladePulseAlpha: Float,
    val done: Boolean,
)

data class PropFlyoutPose(
    val pos: Vec3,
    val pitchDeg: Float,
    val yawDeg: Float,
    val rollDeg: Float,
    val scale: Float,
    val visible: Boolean,
)

/**
 * Pure-Kotlin 4-act choreography math for the 3D Museum Entrance Gate Splash:
 * 1. ENTERING       — ground seam slit opens, gate pops smoothly up, neon double-flickers on (0.00..0.92s)
 * 2. CLOSED_IDLE    — alternating chasing marquee bulbs, door-seam light pulse, periodic tease tremor, blade halo, motes
 * 3. OPENING_FLYOUT — inward doors (+-84 deg), hardware + 14 retro props fly out (0.20..1.85s),
 *                     then Scheme A CRT classic vertical light-beam collapse -> star spark (1.85..2.65s)
 * 4. EXITING_TO_2D  — cyan blade pulse + gate glides & shrinks into the 2D Directory blade sign (0.00..0.42s)
 */
object SplashGateMath {
    const val GATE_DISTANCE_METERS = 2.15f
    const val DOOR_HINGE_HALF_WIDTH_M = 0.72f
    const val ENTRANCE_DURATION_SEC = 0.92f
    const val EXIT_TO_2D_DURATION_SEC = 0.42f
    const val DOOR_SWING_DURATION_SEC = 0.78f
    const val HARDWARE_FLYOUT_START_SEC = 0.20f
    const val HARDWARE_FLYOUT_END_SEC = 1.85f
    const val CRT_COLLAPSE_START_SEC = 1.85f
    const val CRT_STAR_PHASE_SEC = 2.28f
    const val FLYOUT_TOTAL_DURATION_SEC = 2.65f
    const val FLYOUT_PROP_COUNT = 24
    const val IDLE_MOTE_COUNT = 6

    val PROP_GLB_ASSETS = listOf(
        "prop_retro_coin.glb",
        "prop_retro_mushroom_1up.glb",
        "prop_retro_star.glb",
        "prop_retro_ring.glb",
        "prop_retro_heart.glb",
        "prop_retro_capsule.glb",
        "prop_tetris_t.glb",
        "prop_tetris_l.glb",
        "prop_tetris_i.glb",
        "prop_tetris_z.glb",
        "prop_fig_piranha_pipe.glb",
        "prop_fig_fire_flower.glb",
        "prop_fig_megaman_head.glb",
        "prop_fig_pac_ghost.glb",
        "prop_fig_arcade_frog.glb",
        "prop_fig_sonic_shoes.glb",
        "prop_fig_yoshi.glb",
        "prop_fig_kirby_star.glb",
        "prop_fig_mario_kart.glb",
        "prop_fig_chocobo.glb",
        "prop_fig_tiki_mask.glb",
        "prop_fig_samus_helmet.glb",
        "prop_fig_golden_djinn.glb",
        "prop_fig_minish_cap.glb",
    )

    fun computeGatePose(anchor: StageFloorAnchor): Pair<Vec3, Float> {
        val pos = Vec3(
            x = anchor.headPos.x + anchor.forwardXZ.x * GATE_DISTANCE_METERS,
            y = anchor.floorY,
            z = anchor.headPos.z + anchor.forwardXZ.z * GATE_DISTANCE_METERS,
        )
        return pos to anchor.yawFacingUserDeg
    }

    fun easeOutCubic(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val inv = 1f - c
        return 1f - inv * inv * inv
    }

    fun easeOutBack(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val c1 = 1.45f
        val c3 = c1 + 1f
        val x = c - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }

    fun easeInOutQuad(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return if (c < 0.5f) 2f * c * c else 1f - ((-2f * c + 2f).pow(2) / 2f)
    }

    fun computeEntranceTransform(elapsedSec: Float): GateEntranceTransform {
        val t = elapsedSec.coerceAtLeast(0f)
        val riftGrow = easeOutCubic(t / 0.28f)
        val riftFade = if (t > 0.62f) 1f - easeInOutQuad((t - 0.62f) / (ENTRANCE_DURATION_SEC - 0.62f)) else 1f
        val riseRaw = ((t - 0.14f) / 0.58f).coerceIn(0f, 1f)
        val riseBack = easeOutBack(riseRaw)
        val riseCubic = easeOutCubic(riseRaw)
        val visible = t >= 0.12f

        val powerAlpha = when {
            t < 0.58f -> 0.18f
            t < 0.65f -> 0.92f
            t < 0.71f -> 0.24f
            t < 0.79f -> 0.98f
            t < 0.85f -> 0.45f
            else -> 0.88f
        }

        return GateEntranceTransform(
            offsetY = if (!visible) -0.26f else (-0.26f * (1f - riseCubic)),
            scaleX = if (!visible) 0.15f else (0.74f + 0.26f * riseCubic),
            scaleY = if (!visible) 0.04f else max(0.05f, riseBack),
            scaleZ = if (!visible) 0.40f else (0.74f + 0.26f * riseCubic),
            groundRiftScaleX = (0.08f + 0.96f * riftGrow).coerceIn(0.05f, 1.05f),
            groundRiftAlpha = (riftGrow * riftFade * 0.92f).coerceIn(0f, 0.95f),
            marqueePowerAlpha = powerAlpha,
            visible = visible,
            done = t >= ENTRANCE_DURATION_SEC,
        )
    }

    fun computeIdleEffect(elapsedSec: Float): GateIdleEffect {
        val t = elapsedSec.coerceAtLeast(0f)
        val breathY = sin(t * 1.15f) * 0.004f
        // Smooth warm incandescent chasing wave instead of harsh binary blinking
        val chaseWave = sin(t * (2f * PI.toFloat() * 1.15f))
        val evenAlpha = 0.52f + 0.38f * chaseWave
        val oddAlpha = 0.52f - 0.38f * chaseWave

        val seamBreath = 0.24f + 0.32f * (0.5f + 0.5f * sin(t * 1.85f))
        val bladePulse = 0.38f + 0.32f * (0.5f + 0.5f * sin(t * 2.4f + 0.8f))

        // Every ~4.8s the doors do a subtle inviting double-pulse tremor (+-1.0 deg)
        val cycle = t % 4.8f
        val teaseAngle = if (cycle in 4.10f..4.48f) {
            val sub = (cycle - 4.10f) / 0.38f
            sin(sub * 2f * PI.toFloat() * 2f) * (1f - sub) * 1.05f
        } else {
            0f
        }

        return GateIdleEffect(
            breathOffsetY = breathY,
            evenBulbAlpha = evenAlpha.coerceIn(0.14f, 0.92f),
            oddBulbAlpha = oddAlpha.coerceIn(0.14f, 0.92f),
            seamGlowAlpha = seamBreath,
            doorTeaseAngleDeg = teaseAngle,
            bladeHaloAlpha = bladePulse,
        )
    }

    /**
     * Left door leaf extends +X from hinge at x=-0.72 -> +Y yaw swings inward (-Z world).
     * Right door leaf extends -X from hinge at x=+0.72 -> -Y yaw swings inward (-Z world).
     */
    fun computeDoorAnglesDeg(elapsedSec: Float): Pair<Float, Float> {
        if (elapsedSec <= 0f) return 0f to 0f
        val p = easeOutCubic(elapsedSec / DOOR_SWING_DURATION_SEC)
        val settle = sin((elapsedSec / DOOR_SWING_DURATION_SEC).coerceIn(0f, 1f) * PI.toFloat()) * 2.5f
        val angle = (84f * p + settle).coerceIn(0f, 86.5f)
        return angle to -angle
    }

    fun computePortalGlowIntensity(elapsedSec: Float): Float = when {
        elapsedSec <= 0.05f -> 0f
        elapsedSec < 0.45f -> easeOutCubic((elapsedSec - 0.05f) / 0.40f)
        elapsedSec < 1.85f -> 1.0f
        elapsedSec < 2.28f -> (1f - easeInOutQuad((elapsedSec - 1.85f) / 0.43f)).coerceIn(0f, 1f)
        else -> 0f
    }

    /**
     * Scheme A: Classic CRT Light-Beam Collapse.
     * - 0.00..1.85s: Full gate scale (1,1,1) while hardware & 14 game props burst out.
     * - 1.85..2.28s: Gate retreats 0.55m and pinches horizontally into a bright golden-cyan light line.
     * - 2.28..2.65s: Gate vanishes; vertical beam snaps to a glowing center pixel star and pops out cleanly.
     */
    fun computeCrtExitTransform(elapsedSec: Float): GateCrtExitTransform {
        val t = elapsedSec.coerceAtLeast(0f)
        if (t < CRT_COLLAPSE_START_SEC) {
            return GateCrtExitTransform(
                retreatDistM = 0f,
                scaleX = 1f,
                scaleY = 1f,
                scaleZ = 1f,
                gateVisible = true,
                beamVisible = false,
                beamScaleX = 0f,
                beamScaleY = 1f,
                beamAlpha = 0f,
                starVisible = false,
                starScale = 0f,
                starAlpha = 0f,
                done = false,
            )
        }
        if (t < CRT_STAR_PHASE_SEC) {
            val u = ((t - CRT_COLLAPSE_START_SEC) / (CRT_STAR_PHASE_SEC - CRT_COLLAPSE_START_SEC)).coerceIn(0f, 1f)
            val eu = easeInOutQuad(u)
            val sx = (1f - 0.982f * eu).coerceIn(0.018f, 1f)
            val sy = 1f + 0.12f * sin(u * PI.toFloat() * 0.5f)
            val sz = (1f - 0.85f * eu).coerceIn(0.15f, 1f)
            return GateCrtExitTransform(
                retreatDistM = 0.55f * eu,
                scaleX = sx,
                scaleY = sy,
                scaleZ = sz,
                gateVisible = true,
                beamVisible = true,
                beamScaleX = (0.45f + 1.15f * eu),
                beamScaleY = 0.85f + 0.25f * eu,
                beamAlpha = (0.25f + 0.72f * eu).coerceIn(0f, 0.97f),
                starVisible = false,
                starScale = 0f,
                starAlpha = 0f,
                done = false,
            )
        }
        val starDur = (FLYOUT_TOTAL_DURATION_SEC - CRT_STAR_PHASE_SEC).coerceAtLeast(0.1f)
        val v = ((t - CRT_STAR_PHASE_SEC) / starDur).coerceIn(0f, 1f)
        val beamShrink = easeOutCubic((v / 0.55f).coerceIn(0f, 1f))
        val beamAlpha = (1f - (v / 0.65f).coerceIn(0f, 1f)) * 0.95f
        val starBell = sin(v * PI.toFloat())
        val starScale = (0.25f + 1.15f * starBell).coerceAtLeast(0.01f)
        val starAlpha = (1f - easeInOutQuad(v)).coerceIn(0f, 1f)
        val done = t >= FLYOUT_TOTAL_DURATION_SEC
        return GateCrtExitTransform(
            retreatDistM = 0.55f,
            scaleX = 0.018f,
            scaleY = 1.12f,
            scaleZ = 0.15f,
            gateVisible = false,
            beamVisible = !done && beamAlpha > 0.02f,
            beamScaleX = (1.6f * (1f - 0.6f * beamShrink)).coerceAtLeast(0.2f),
            beamScaleY = (1.10f * (1f - beamShrink)).coerceAtLeast(0.03f),
            beamAlpha = beamAlpha,
            starVisible = !done && starAlpha > 0.02f,
            starScale = starScale,
            starAlpha = starAlpha,
            done = done,
        )
    }

    fun computeExitTo2DTransform(elapsedSec: Float): GateExitTo2DTransform {
        val t = elapsedSec.coerceAtLeast(0f)
        val u = (t / EXIT_TO_2D_DURATION_SEC).coerceIn(0f, 1f)
        val eu = easeInOutQuad(u)
        return GateExitTo2DTransform(
            offsetRightM = 0.88f * eu,
            offsetUpM = 0.52f * eu,
            scale = (1f - 0.96f * eu).coerceIn(0.04f, 1f),
            bladePulseScale = 1f + 0.52f * easeOutCubic(u),
            bladePulseAlpha = (0.95f * (1f - eu)).coerceIn(0f, 0.95f),
            done = t >= EXIT_TO_2D_DURATION_SEC,
        )
    }

    fun sampleFlyoutArc(
        start: Vec3,
        target: Vec3,
        arcLiftY: Float,
        arcSideOffset: Vec3,
        progress01: Float,
    ): Vec3 {
        val u = easeOutCubic(progress01)
        val oneMinus = 1f - u
        val mid = Vec3(
            x = (start.x + target.x) * 0.5f + arcSideOffset.x,
            y = max(start.y, target.y) + arcLiftY + arcSideOffset.y,
            z = (start.z + target.z) * 0.5f + arcSideOffset.z,
        )
        return Vec3(
            x = oneMinus * oneMinus * start.x + 2f * oneMinus * u * mid.x + u * u * target.x,
            y = oneMinus * oneMinus * start.y + 2f * oneMinus * u * mid.y + u * u * target.y,
            z = oneMinus * oneMinus * start.z + 2f * oneMinus * u * mid.z + u * u * target.z,
        )
    }

    fun computePropFlyoutPose(
        index: Int,
        total: Int,
        elapsedSec: Float,
        portalOrigin: Vec3,
        forwardXZ: Vec3,
        rightXZ: Vec3,
    ): PropFlyoutPose {
        val safeTotal = max(total, 1)
        val launchDelay = 0.22f + (index.toFloat() / safeTotal.toFloat()) * 0.44f
        val flightDur = 1.28f
        val endSec = 2.40f
        if (elapsedSec < launchDelay || elapsedSec >= endSec) {
            return PropFlyoutPose(portalOrigin, 0f, 0f, 0f, 0f, visible = false)
        }

        val u = ((elapsedSec - launchDelay) / flightDur).coerceIn(0f, 1f)
        val norm = (index.toFloat() / (safeTotal - 1).coerceAtLeast(1)) * 2f - 1f
        val tier = (index % 3) - 1
        val outTowardUser = 1.05f + (index % 4) * 0.19f
        val sideSpread = norm * 1.15f + (if (index % 2 == 0) 0.14f else -0.14f)
        val targetY = (portalOrigin.y + 0.12f + tier * 0.28f + (index % 2) * 0.12f)

        val toUser = Vec3(-forwardXZ.x, 0f, -forwardXZ.z)
        val start = Vec3(
            x = portalOrigin.x + rightXZ.x * (norm * 0.24f) + forwardXZ.x * 0.16f,
            y = portalOrigin.y + (tier * 0.12f),
            z = portalOrigin.z + rightXZ.z * (norm * 0.24f) + forwardXZ.z * 0.16f,
        )
        val target = Vec3(
            x = portalOrigin.x + toUser.x * outTowardUser + rightXZ.x * sideSpread,
            y = targetY,
            z = portalOrigin.z + toUser.z * outTowardUser + rightXZ.z * sideSpread,
        )
        val arcSide = Vec3(rightXZ.x * norm * 0.26f, 0f, rightXZ.z * norm * 0.26f)
        val basePos = sampleFlyoutArc(start, target, arcLiftY = 0.28f + (index % 3) * 0.12f, arcSideOffset = arcSide, progress01 = u)

        val hoverDrift = max(0f, elapsedSec - (launchDelay + flightDur))
        val pos = Vec3(
            x = basePos.x + toUser.x * hoverDrift * 0.18f,
            y = basePos.y + sin((elapsedSec * 4.5f + index * 0.7f).toDouble()).toFloat() * 0.025f,
            z = basePos.z + toUser.z * hoverDrift * 0.18f,
        )

        val scaleIn = easeOutCubic((u / 0.25f).coerceIn(0f, 1f))
        val fadeOut = if (elapsedSec > 1.95f) 1f - easeInOutQuad((elapsedSec - 1.95f) / (endSec - 1.95f)) else 1f
        val scale = (min(scaleIn, fadeOut) * (1.05f + (index % 3) * 0.12f)).coerceIn(0f, 1.35f)

        val spin = elapsedSec - launchDelay
        val yawDeg = spin * (190f + (index % 4) * 55f) * (if (index % 2 == 0) 1f else -1f)
        val pitchDeg = sin(spin * 5f + index) * 22f
        val rollDeg = cos(spin * 4.2f + index) * 18f

        return PropFlyoutPose(
            pos = pos,
            pitchDeg = pitchDeg,
            yawDeg = yawDeg,
            rollDeg = rollDeg,
            scale = scale,
            visible = scale > 0.01f,
        )
    }

    fun computeIdleMoteLocalOffset(index: Int, total: Int, elapsedSec: Float): Pair<Vec3, Float> {
        val norm = (index.toFloat() / max(total - 1, 1)) * 2f - 1f
        val cycle = ((elapsedSec * 0.22f + index * 0.19f) % 1f)
        val y = 0.22f + cycle * 1.48f
        val x = norm * 0.62f + sin(elapsedSec * 1.5f + index * 1.4f) * 0.08f
        val z = 0.12f + cos(elapsedSec * 1.1f + index) * 0.04f
        val alphaFade = sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
        return Vec3(x, y, z) to alphaFade
    }
}

/**
 * Generates high-resolution feathered optical textures (radial bokeh bloom, cosmic Art Deco portal
 * vortex, Tyndall volumetric god-ray shafts, anamorphic lens flare, and feathered floor/seam halos)
 * so every VFX layer uses true optical falloff with [BlendingMode.ADD] instead of hard-edged boxes.
 */
private object SplashGateOpticalTextures {

    /**
     * Produces clean non-premultiplied ARGB pixels with smooth alpha=0 feathered edges so
     * PICO Spatial SDK's [BlendingMode.TRANSPARENT] renders bright, vivid optical glows with
     * zero rectangular borders.
     */
    private fun featheredArgb(alpha01: Float, r: Int, g: Int, b: Int): Int {
        val ai = (alpha01.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        return Color.argb(ai, r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    private fun buildBitmap(w: Int, h: Int, draw: (Canvas, Int, Int) -> Unit): TextureResource {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        draw(canvas, w, h)
        return TextureResource.create(bmp)
    }

    /** Soft Gaussian radial light bloom disc (alpha=0 at edges) for marquee bulbs & bokeh motes. */
    fun createSoftGlowDisc(): TextureResource = buildBitmap(128, 128) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = (y.toFloat() / (h - 1)) * 2f - 1f
            for (x in 0 until w) {
                val nx = (x.toFloat() / (w - 1)) * 2f - 1f
                val r = sqrt(nx * nx + ny * ny)
                val falloff = (1f - r).coerceIn(0f, 1f)
                val core = falloff.pow(2.8f)
                val halo = falloff.pow(1.6f) * 0.85f
                val intensity = (core + halo).coerceIn(0f, 1f)
                val g = (224 + 31 * core).toInt().coerceIn(0, 255)
                val b = (138 + 117 * core).toInt().coerceIn(0, 255)
                pixels[y * w + x] = featheredArgb(intensity, 255, g, b)
            }
        }
        val tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tmp.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(tmp, 0f, 0f, null)
        tmp.recycle()
    }

    /** Deep Art Deco museum portal vortex with golden radiant core, subtle concentric rings & feathered edges. */
    fun createPortalVortex(): TextureResource = buildBitmap(256, 256) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = (y.toFloat() / (h - 1)) * 2f - 1f
            for (x in 0 until w) {
                val nx = (x.toFloat() / (w - 1)) * 2f - 1f
                val r = sqrt(nx * nx + ny * ny)
                val edgeFade = (1f - r).coerceIn(0f, 1f).pow(1.7f)
                val core = (1f - r * 1.35f).coerceIn(0f, 1f).pow(2.2f)
                val ang = kotlin.math.atan2(ny.toDouble(), nx.toDouble()).toFloat()
                val rays = (0.5f + 0.5f * cos(ang * 24f)).pow(3.0f) * 0.25f * edgeFade * (1f - core)
                val ring1 = (1f - abs(r - 0.36f) * 26f).coerceIn(0f, 1f) * 0.22f
                val ring2 = (1f - abs(r - 0.58f) * 24f).coerceIn(0f, 1f) * 0.14f
                val intensity = (edgeFade * 0.70f + core * 0.80f + rays + ring1 + ring2).coerceIn(0f, 1f) * (1f - (r - 0.85f).coerceAtLeast(0f) / 0.15f).coerceIn(0f, 1f)
                val red = (225 + 30 * core).toInt().coerceIn(0, 255)
                val grn = (178 + 77 * core).toInt().coerceIn(0, 255)
                val blu = (92 + 150 * core).toInt().coerceIn(0, 255)
                pixels[y * w + x] = featheredArgb(intensity, red, grn, blu)
            }
        }
        val tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tmp.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(tmp, 0f, 0f, null)
        tmp.recycle()
    }

    /** Feathered Tyndall volumetric god-ray light shaft. */
    fun createVolumetricRay(): TextureResource = buildBitmap(128, 256) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val v = y.toFloat() / (h - 1)
            val vFade = sin(v.coerceIn(0f, 1f) * PI.toFloat()).pow(0.85f) * (0.18f + 0.82f * v)
            val halfWidth = 0.22f + 0.26f * (1f - v)
            for (x in 0 until w) {
                val u = (x.toFloat() / (w - 1)) - 0.5f
                val dist = (abs(u) / halfWidth).coerceIn(0f, 1f)
                val hFade = (1f - dist * dist).pow(2.2f)
                pixels[y * w + x] = featheredArgb(vFade * hFade * 0.92f, 255, 238, 182)
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(out, 0f, 0f, null)
        out.recycle()
    }

    /** Soft elongated horizontal floor rift & warm golden welcome light spill. */
    fun createGroundRiftHalo(): TextureResource = buildBitmap(256, 128) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = (y.toFloat() / (h - 1)) * 2f - 1f
            for (x in 0 until w) {
                val nx = (x.toFloat() / (w - 1)) * 2f - 1f
                val d = sqrt(nx * nx + ny * ny)
                val outer = (1f - d).coerceIn(0f, 1f).pow(2.4f)
                val coreLine = (1f - abs(ny) * 3.8f).coerceIn(0f, 1f).pow(2.0f) * (1f - nx * nx).coerceIn(0f, 1f)
                val intensity = (outer * 0.65f + coreLine * 0.95f).coerceIn(0f, 1f)
                val g = (210 + 45 * coreLine).toInt().coerceIn(0, 255)
                val b = (118 + 130 * coreLine).toInt().coerceIn(0, 255)
                pixels[y * w + x] = featheredArgb(intensity, 255, g, b)
            }
        }
        val tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tmp.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(tmp, 0f, 0f, null)
        tmp.recycle()
    }

    /** Soft feathered vertical light sliver for the double-door meeting seam & vertical collapse beam. */
    fun createFeatheredVerticalBeam(): TextureResource = buildBitmap(64, 256) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = (y.toFloat() / (h - 1)) * 2f - 1f
            val vFade = (1f - abs(ny).pow(3.2f)).coerceIn(0f, 1f)
            for (x in 0 until w) {
                val nx = (x.toFloat() / (w - 1)) * 2f - 1f
                val hHalo = (1f - abs(nx)).coerceIn(0f, 1f).pow(2.6f)
                val hCore = (1f - abs(nx) * 4.2f).coerceIn(0f, 1f).pow(1.6f)
                val intensity = (hHalo * 0.70f + hCore * 0.94f).coerceIn(0f, 1f) * vFade
                val g = (222 + 33 * hCore).toInt().coerceIn(0, 255)
                val b = (140 + 115 * hCore).toInt().coerceIn(0, 255)
                pixels[y * w + x] = featheredArgb(intensity, 255, g, b)
            }
        }
        val tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tmp.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(tmp, 0f, 0f, null)
        tmp.recycle()
    }

    /** Cinema-grade horizontal anamorphic lens flare + 4-point optical starburst. */
    fun createAnamorphicLensFlare(): TextureResource = buildBitmap(256, 128) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = (y.toFloat() / (h - 1)) * 2f - 1f
            for (x in 0 until w) {
                val nx = (x.toFloat() / (w - 1)) * 2f - 1f
                val r = sqrt(nx * nx * 2.2f + ny * ny)
                val glow = (1f - r).coerceIn(0f, 1f).pow(2.4f)
                val anamorphicStreak = (1f - abs(ny) * 7.2f).coerceIn(0f, 1f).pow(1.7f) * (1f - abs(nx)).coerceIn(0f, 1f).pow(1.3f)
                val vertSpike = (1f - abs(nx) * 13f).coerceIn(0f, 1f).pow(1.7f) * (1f - abs(ny)).coerceIn(0f, 1f).pow(1.4f)
                val core = (1f - r * 3.0f).coerceIn(0f, 1f).pow(1.6f)
                val intensity = (glow * 0.65f + anamorphicStreak * 0.95f + vertSpike * 0.72f + core).coerceIn(0f, 1f)
                val red = (232 + 23 * core).toInt().coerceIn(0, 255)
                val grn = (242 + 13 * core).toInt().coerceIn(0, 255)
                pixels[y * w + x] = featheredArgb(intensity, red, grn, 255)
            }
        }
        val tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tmp.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(tmp, 0f, 0f, null)
        tmp.recycle()
    }

    /** Soft feathered cyan neon aura frame for the right protruding 2D Directory blade sign. */
    fun createBladeNeonAura(): TextureResource = buildBitmap(128, 128) { c, w, h ->
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = abs((y.toFloat() / (h - 1)) * 2f - 1f)
            for (x in 0 until w) {
                val nx = abs((x.toFloat() / (w - 1)) * 2f - 1f)
                val boxDist = max(nx, ny)
                val ringDist = abs(boxDist - 0.74f)
                val ringGlow = (1f - ringDist * 4.4f).coerceIn(0f, 1f).pow(2.0f)
                val softFill = (1f - boxDist).coerceIn(0f, 1f).pow(2.2f) * 0.20f
                val intensity = (ringGlow * 0.92f + softFill).coerceIn(0f, 1f)
                pixels[y * w + x] = featheredArgb(intensity, 76, 232, 255)
            }
        }
        val tmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tmp.setPixels(pixels, 0, w, 0, 0, w, h)
        c.drawBitmap(tmp, 0f, 0f, null)
        tmp.recycle()
    }
}

/**
 * Owns the 3A Art Deco 3D Museum Entrance Gate GLBs, hinged double glass doors, right blade sign collider,
 * additive optical VFX layers (feathered floor light rift, 3-layer parallax portal, 6 volumetric Tyndall
 * god-ray shafts, smooth radial-bloom chasing marquee bulbs, feathered door-seam spill, cinema anamorphic
 * collapse flare, 16 depth-layered bokeh dust motes), and 3 dynamic real-time [PointLightComponent]s.
 */
class SplashGateRig(
    private val addEntity: (Entity) -> Unit,
) {
    val gateRoot: Entity = Entity().apply {
        setName("space1up_splash_gate_root")
        components.set(TransformComponent())
    }.also(addEntity)

    private val gateVisualRoot: Entity = Entity().apply {
        setName("splash_gate_visual_root")
        components.set(TransformComponent())
    }.also { gateRoot.addChild(it) }

    private val leftDoorHinge: Entity = Entity().apply {
        setName("splash_gate_left_hinge")
        components.set(TransformComponent(Vector3(-SplashGateMath.DOOR_HINGE_HALF_WIDTH_M, 0f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
    }.also { gateVisualRoot.addChild(it) }

    private val rightDoorHinge: Entity = Entity().apply {
        setName("splash_gate_right_hinge")
        components.set(TransformComponent(Vector3(SplashGateMath.DOOR_HINGE_HALF_WIDTH_M, 0f, 0f), EulerAngles(), Vector3(1f, 1f, 1f)))
    }.also { gateVisualRoot.addChild(it) }

    private val doorHitEntity: Entity = Entity().apply {
        setName("splash_gate_door_hitbox")
        components.set(TransformComponent(Vector3(0f, 0.90f, 0.08f), EulerAngles(), Vector3(1f, 1f, 1f)))
    }.also { gateVisualRoot.addChild(it) }

    private val bladeHitEntity: Entity = Entity().apply {
        setName("splash_gate_2d_blade_hitbox")
        components.set(TransformComponent(Vector3(1.63f, 1.40f, 0.04f), EulerAngles(), Vector3(1f, 1f, 1f)))
    }.also { gateVisualRoot.addChild(it) }

    private var frameModel: Entity? = null
    private var leftDoorModel: Entity? = null
    private var rightDoorModel: Entity? = null

    // Multi-layer parallax portal + volumetric Tyndall god rays + warm floor welcome spill
    private val portalLayers = ArrayList<Pair<Entity, UnlitMaterial>>()
    private val volumetricRays = ArrayList<Pair<Entity, UnlitMaterial>>()
    private var floorCarpetGlowEntity: Entity? = null
    private var floorCarpetGlowMat: UnlitMaterial? = null

    private var groundRiftEntity: Entity? = null
    private var groundRiftMat: UnlitMaterial? = null
    private var bulbsEvenEntity: Entity? = null
    private var bulbsEvenMat: UnlitMaterial? = null
    private var bulbsOddEntity: Entity? = null
    private var bulbsOddMat: UnlitMaterial? = null
    private var seamGlowEntity: Entity? = null
    private var seamGlowMat: UnlitMaterial? = null
    private var bladeHaloEntity: Entity? = null
    private var bladeHaloMat: UnlitMaterial? = null
    private var crtBeamEntity: Entity? = null
    private var crtBeamMat: UnlitMaterial? = null
    private var crtStarEntity: Entity? = null
    private var crtStarMat: UnlitMaterial? = null
    private val idleMotes = ArrayList<Triple<Entity, UnlitMaterial, Float>>()

    // Dynamic real-time PointLights for physical brass speculars & warm doorway spill
    private var doorwayWarmLight: PointLightComponent? = null
    private var marqueeFillLight: PointLightComponent? = null
    private var bladeCyanLight: PointLightComponent? = null
    private var gatePvmScreenEntity: Entity? = null
    private var gatePvmScreenMat: UnlitMaterial? = null
    private val gateExtraScreens = arrayOfNulls<Pair<Entity, UnlitMaterial>>(3) // 0=GBC, 1=Arcade, 2=GBA

    private val managedMeshes = mutableListOf<MeshResource>()
    private val managedTextures = mutableListOf<TextureResource>()
    private val managedShapes = mutableListOf<ShapeResource>()
    private val managedPhysicsMats = mutableListOf<PhysicsMaterialResource>()
    private val baseColors = HashMap<UnlitMaterial, Triple<Float, Float, Float>>()
    private var assetsLoaded = false
    private var released = false

    init {
        attachHitBox(doorHitEntity, width = 1.68f, height = 1.88f, depth = 0.36f)
        bladeHitEntity.enabled = false
        buildDynamicLights()
        buildVfxEntities()
        buildGatePvmScreen()
    }

    private fun attachHitBox(entity: Entity, width: Float, height: Float, depth: Float) {
        val shape = ShapeResource.createBox(Vector3(width, height, depth))
        val mat = PhysicsMaterialResource(0.2f, 0.2f, 0.65f)
        managedShapes.add(shape)
        managedPhysicsMats.add(mat)
        entity.components.set(CollisionComponent(listOf(shape), mat))
        entity.components.set(InteractableComponent())
    }

    private fun buildGatePvmScreen() {
        // 1. Left Row 4 (Y=1.380): Sony PVM-1341 live GLB at RIGHT-CENTER (-0.950, yaw -10deg) + lush box/cart pile on left
        val pvmSpec = com.yuha.picoretromuseum.model.TvSkinStyle.CRT_PVM_1341.screenSpec
        val pvmMount = Entity().apply {
            setName("splash_gate_left_pvm_1341")
            // Left Row 4 shelf top Y = 1.380m, PVM height = 0.557m * 0.38 = 0.212m -> center Y = 1.380 + 0.106 = 1.486m
            components.set(TransformComponent(Vector3(-0.950f, 1.486f, 0.002f), EulerAngles(0f, -10f, 0f), Vector3(0.38f, 0.38f, 0.38f)))
        }
        runCatching { Entity.load("asset://models/tv_pvm_1341.glb") }.getOrNull()?.let { pvmGlb ->
            pvmGlb.components.set(TransformComponent(Vector3.ZERO, EulerAngles(), Vector3(1f, 1f, 1f)))
            pvmMount.addChild(pvmGlb)
        }
        val (scrEnt, scrMesh, scrMat) = ProceduralMeshFactory.curvedScreenEntity(
            name = "splash_gate_pvm_1341_screen",
            fullWidth = pvmSpec.widthMeters,
            fullHeight = pvmSpec.heightMeters,
            curvature = pvmSpec.curvature,
            bulgeMeters = pvmSpec.bulgeMeters,
            activeScaleX = 1f,
            activeScaleY = 1f,
        )
        managedMeshes.add(scrMesh)
        scrEnt.components.set(
            TransformComponent(
                Vector3(pvmSpec.offsetX, pvmSpec.offsetY, pvmSpec.baseZ),
                EulerAngles(pvmSpec.tiltPitchDeg, 0f, 0f),
                Vector3(1f, 1f, 1f),
            ),
        )
        scrEnt.enabled = false
        pvmMount.addChild(scrEnt)
        gateVisualRoot.addChild(pvmMount)
        gatePvmScreenEntity = scrEnt
        gatePvmScreenMat = scrMat

        // 2. 3 LIVE video-screen console GLBs in staggered asymmetric cubby positions:
        //    0 = GBC (Left Row 1, CENTER), 1 = Tabletop Arcade (Right Row 0, FAR RIGHT), 2 = GBA (Left Row 0, LEFT-CENTER)
        //    Each video screen is attached as a DIRECT CHILD using exact verified local MiniScreenMount coordinates!
        data class GateConsoleMount(
            val name: String,
            val glbAsset: String,
            val shelfPos: Vector3,
            val shelfEuler: EulerAngles,
            val shelfScale: Float,
            val screenW: Float,
            val screenH: Float,
            val screenLocalPos: Vector3,
            val screenLocalPitch: Float,
            val curved: Boolean,
        )
        val liveScreenConsoles = listOf(
            GateConsoleMount(
                name = "splash_gate_left_gbc",
                glbAsset = "gbc.glb",
                shelfPos = Vector3(-1.080f, 0.473f, 0.015f),
                shelfEuler = EulerAngles(-8f, 6f, 0f),
                shelfScale = 1.20f,
                screenW = 0.0600f,
                screenH = 0.0485f,
                screenLocalPos = Vector3(0.0005f, 0.0785f, 0.0158f),
                screenLocalPitch = 0f,
                curved = false,
            ),
            GateConsoleMount(
                name = "splash_gate_right_arcade",
                glbAsset = "arcade.glb",
                shelfPos = Vector3(1.230f, 0.103f, 0.005f),
                shelfEuler = EulerAngles(0f, -12f, 0f),
                shelfScale = 1.24f,
                screenW = 0.0740f,
                screenH = 0.0565f,
                screenLocalPos = Vector3(0f, 0.0841f, 0.0298f),
                screenLocalPitch = -20f,
                curved = true,
            ),
            GateConsoleMount(
                name = "splash_gate_left_gba",
                glbAsset = "gba.glb",
                shelfPos = Vector3(-1.200f, 0.129f, 0.012f),
                shelfEuler = EulerAngles(-8f, 12f, 0f),
                shelfScale = 1.40f,
                screenW = 0.0556f,
                screenH = 0.0378f,
                screenLocalPos = Vector3(0.0001f, 0.0205f, 0.0046f),
                screenLocalPitch = 0f,
                curved = false,
            ),
        )
        liveScreenConsoles.forEachIndexed { idx, c ->
            val mount = Entity().apply {
                setName(c.name)
                components.set(TransformComponent(c.shelfPos, c.shelfEuler, Vector3(c.shelfScale, c.shelfScale, c.shelfScale)))
            }
            runCatching { Entity.load("asset://models/${c.glbAsset}") }.getOrNull()?.let { glb ->
                glb.components.set(TransformComponent(Vector3.ZERO, EulerAngles(), Vector3(1f, 1f, 1f)))
                mount.addChild(glb)
            }
            val (ent, mesh, mat) = ProceduralMeshFactory.curvedScreenEntity(
                name = "${c.name}_screen",
                fullWidth = c.screenW,
                fullHeight = c.screenH,
                curvature = if (c.curved) {
                    com.yuha.picoretromuseum.model.ScreenCurvatureKind.SPHERICAL_CRT
                } else {
                    com.yuha.picoretromuseum.model.ScreenCurvatureKind.FLAT
                },
                bulgeMeters = if (c.curved) 0.003f else 0f,
                activeScaleX = 1f,
                activeScaleY = 1f,
            )
            managedMeshes.add(mesh)
            ent.components.set(TransformComponent(c.screenLocalPos, EulerAngles(c.screenLocalPitch, 0f, 0f), Vector3(1f, 1f, 1f)))
            ent.enabled = false
            mount.addChild(ent)
            gateVisualRoot.addChild(mount)
            gateExtraScreens[idx] = ent to mat
        }

        // 3. 4 remaining authentic console GLBs in staggered asymmetric cubby positions (Switch & PSP are baked into splash_gate_frame.glb):
        //    FC (Left Row 3, Left-Center), SFC (Left Row 2, Far Right), PS1 + opaque lid (Right Row 2, Center), MD (Right Row 1, Far Left)
        data class GateStaticConsole(
            val name: String,
            val glbAsset: String,
            val pos: Vector3,
            val yawDeg: Float,
            val scale: Float,
            val attachPs1OpaqueLid: Boolean = false,
        )
        val shelfConsoles = listOf(
            GateStaticConsole("splash_gate_left_fc", "fc.glb", Vector3(-1.215f, 1.080f, 0.006f), 12f, 1.60f),
            GateStaticConsole("splash_gate_left_sfc", "sfc.glb", Vector3(-0.935f, 0.740f, 0.006f), -14f, 1.54f),
            GateStaticConsole("splash_gate_right_ps1", "ps1.glb", Vector3(1.080f, 0.740f, 0.008f), -6f, 1.30f, attachPs1OpaqueLid = true),
            GateStaticConsole("splash_gate_right_md", "md.glb", Vector3(0.945f, 0.420f, 0.008f), 14f, 1.48f),
        )
        shelfConsoles.forEach { sc ->
            runCatching { Entity.load("asset://models/${sc.glbAsset}") }.getOrNull()?.let { glb ->
                if (sc.attachPs1OpaqueLid) {
                    runCatching { Entity.load("asset://models/ps1_lid_opaque.glb") }.getOrNull()?.let { lid ->
                        lid.components.set(
                            TransformComponent(
                                Vector3(-0.0001f, 0.0266f, -0.0503f),
                                EulerAngles(0f, 0f, 0f),
                                Vector3(1f, 1f, 1f),
                            ),
                        )
                        glb.addChild(lid)
                    }
                }
                val holder = Entity().apply {
                    setName(sc.name)
                    components.set(TransformComponent(sc.pos, EulerAngles(0f, sc.yawDeg, 0f), Vector3(sc.scale, sc.scale, sc.scale)))
                    addChild(glb)
                }
                gateVisualRoot.addChild(holder)
            }
        }
    }

    /** Displays a muted live preview video frame on the built-in small CRT TV inside the entrance gate. */
    fun updateGatePvmVideoTexture(tex: TextureResource?) {
        val ent = gatePvmScreenEntity ?: return
        val mat = gatePvmScreenMat ?: return
        if (tex != null) {
            runCatching { mat.setBaseColorTexture(tex) }
            if (!ent.enabled) ent.enabled = true
        } else {
            if (ent.enabled) ent.enabled = false
        }
    }

    /** Displays a muted live preview video frame on right-shelf GBC (0), Arcade (1), or GBA (2). */
    fun updateGateExtraScreenTexture(slotIndex: Int, tex: TextureResource?) {
        val pair = gateExtraScreens.getOrNull(slotIndex) ?: return
        val (ent, mat) = pair
        if (tex != null) {
            runCatching { mat.setBaseColorTexture(tex) }
            if (!ent.enabled) ent.enabled = true
        } else {
            if (ent.enabled) ent.enabled = false
        }
    }

    private fun buildDynamicLights() {
        val warmDoorLight = PointLightComponent(Color4(1.0f, 0.78f, 0.40f, 1f), 1.4f, 3.4f)
        doorwayWarmLight = warmDoorLight
        Entity().apply {
            setName("splash_gate_doorway_warm_light")
            components.set(TransformComponent(Vector3(0f, 1.05f, -0.22f), EulerAngles(), Vector3(1f, 1f, 1f)))
            components.set(warmDoorLight)
        }.also { gateVisualRoot.addChild(it) }

        val marqueeLight = PointLightComponent(Color4(1.0f, 0.88f, 0.62f, 1f), 2.0f, 2.8f)
        marqueeFillLight = marqueeLight
        Entity().apply {
            setName("splash_gate_marquee_fill_light")
            components.set(TransformComponent(Vector3(0f, 2.02f, 0.48f), EulerAngles(), Vector3(1f, 1f, 1f)))
            components.set(marqueeLight)
        }.also { gateVisualRoot.addChild(it) }

        val cyanLight = PointLightComponent(Color4(0.18f, 0.88f, 1.0f, 1f), 1.6f, 1.7f)
        bladeCyanLight = cyanLight
        Entity().apply {
            setName("splash_gate_blade_cyan_light")
            components.set(TransformComponent(Vector3(1.63f, 1.40f, 0.28f), EulerAngles(), Vector3(1f, 1f, 1f)))
            components.set(cyanLight)
        }.also { gateVisualRoot.addChild(it) }
    }

    private fun makeAdditiveTexturedMat(r: Float, g: Float, b: Float, tex: TextureResource): UnlitMaterial =
        UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            baseColors[this] = Triple(r, g, b)
            setBaseColor(Color4(r, g, b, 1f))
            setBaseColorTexture(tex)
            setOpacity(0f)
            setDepthWrite(false)
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
        }

    private fun UnlitMaterial.setGlowLevel(level: Float) {
        setOpacity(level.coerceIn(0f, 1f))
    }

    private fun buildCenteredQuadMesh(name: String, width: Float, height: Float): MeshResource {
        val hw = width * 0.5f
        val hh = height * 0.5f
        return ProceduralMeshFactory.MeshBuilder().apply {
            addQuad(
                Vector3(-hw, -hh, 0f),
                Vector3(hw, -hh, 0f),
                Vector3(hw, hh, 0f),
                Vector3(-hw, hh, 0f),
            )
        }.buildResource(name).also { managedMeshes.add(it) }
    }

    private fun buildFloorQuadMesh(name: String, width: Float, depth: Float): MeshResource {
        val hw = width * 0.5f
        val hd = depth * 0.5f
        return ProceduralMeshFactory.MeshBuilder().apply {
            addQuad(
                Vector3(-hw, 0f, -hd),
                Vector3(hw, 0f, -hd),
                Vector3(hw, 0f, hd),
                Vector3(-hw, 0f, hd),
            )
        }.buildResource(name).also { managedMeshes.add(it) }
    }

    private fun buildVfxEntities() {
        val discTex = SplashGateOpticalTextures.createSoftGlowDisc().also { managedTextures.add(it) }
        val portalTex = SplashGateOpticalTextures.createPortalVortex().also { managedTextures.add(it) }
        val rayTex = SplashGateOpticalTextures.createVolumetricRay().also { managedTextures.add(it) }
        val riftTex = SplashGateOpticalTextures.createGroundRiftHalo().also { managedTextures.add(it) }
        val beamTex = SplashGateOpticalTextures.createFeatheredVerticalBeam().also { managedTextures.add(it) }
        val flareTex = SplashGateOpticalTextures.createAnamorphicLensFlare().also { managedTextures.add(it) }
        val bladeTex = SplashGateOpticalTextures.createBladeNeonAura().also { managedTextures.add(it) }

        // 1. 3-Layer Parallax Portal Backdrop behind the double doors (genuine VR stereo depth)
        val portalSpecs = listOf(
            Triple(1.52f, 1.72f, -0.14f) to Triple(1.00f, 0.88f, 0.56f),
            Triple(1.68f, 1.84f, -0.28f) to Triple(0.98f, 0.72f, 0.30f),
            Triple(1.88f, 1.98f, -0.44f) to Triple(0.32f, 0.70f, 1.00f),
        )
        portalSpecs.forEachIndexed { idx, (geom, col) ->
            val mesh = buildCenteredQuadMesh("splash_portal_layer_$idx", geom.first, geom.second)
            val mat = makeAdditiveTexturedMat(col.first, col.second, col.third, portalTex)
            val ent = ModelEntity(mesh, mat).apply {
                setName("splash_portal_vortex_$idx")
                components.set(TransformComponent(Vector3(0f, 0.86f, geom.third), EulerAngles(), Vector3(1f, 1f, 1f)))
                enabled = false
            }.also { gateVisualRoot.addChild(it) }
            portalLayers.add(ent to mat)
        }

        // 1b. 6 Angled Volumetric Tyndall God-Ray Light Shafts fanning from doorway out into the room
        val rayMesh = buildCenteredQuadMesh("splash_volumetric_godray", 0.56f, 1.55f)
        val rayConfigs = listOf(
            // (xPos, yPos, zPos, pitchDeg, yawDeg, rollDeg)
            floatArrayOf(-0.42f, 0.94f, 0.42f, -66f, 22f, -14f),
            floatArrayOf(-0.18f, 1.02f, 0.48f, -72f, 9f, -6f),
            floatArrayOf(0.18f, 1.02f, 0.48f, -72f, -9f, 6f),
            floatArrayOf(0.42f, 0.94f, 0.42f, -66f, -22f, 14f),
            floatArrayOf(-0.28f, 0.72f, 0.38f, -80f, 16f, 82f),
            floatArrayOf(0.28f, 0.72f, 0.38f, -80f, -16f, -82f),
        )
        rayConfigs.forEachIndexed { idx, cfg ->
            val warmMix = if (idx < 4) Triple(1.0f, 0.84f, 0.48f) else Triple(1.0f, 0.74f, 0.34f)
            val mat = makeAdditiveTexturedMat(warmMix.first, warmMix.second, warmMix.third, rayTex)
            val ent = ModelEntity(rayMesh, mat).apply {
                setName("splash_volumetric_ray_$idx")
                components.set(
                    TransformComponent(
                        Vector3(cfg[0], cfg[1], cfg[2]),
                        EulerAngles(cfg[3], cfg[4], cfg[5]),
                        Vector3(1f, 1f, 1f),
                    ),
                )
                enabled = false
            }.also { gateVisualRoot.addChild(it) }
            volumetricRays.add(ent to mat)
        }

        // 1c. Warm Golden Welcome Light Carpet spilling forward on the physical floor
        val carpetMesh = buildFloorQuadMesh("splash_floor_welcome_carpet", 2.35f, 1.45f)
        floorCarpetGlowMat = makeAdditiveTexturedMat(1.0f, 0.80f, 0.38f, riftTex)
        floorCarpetGlowEntity = ModelEntity(carpetMesh, floorCarpetGlowMat!!).apply {
            setName("splash_floor_welcome_carpet_ent")
            components.set(TransformComponent(Vector3(0f, 0.014f, 0.56f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }.also { gateRoot.addChild(it) }

        // 2. Feathered Ground Entrance Golden Light Rift (horizontal glowing portal pool on floor)
        val riftMesh = buildFloorQuadMesh("splash_ground_rift_halo", 3.35f, 0.85f)
        groundRiftMat = makeAdditiveTexturedMat(1.0f, 0.86f, 0.44f, riftTex)
        groundRiftEntity = ModelEntity(riftMesh, groundRiftMat!!).apply {
            components.set(TransformComponent(Vector3(0f, 0.016f, 0.04f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }.also { gateRoot.addChild(it) }

        // 3. Optical Radial-Bloom Marquee Bulb Halos (feathered additive quads instead of flat cubes)
        val evenBuilder = ProceduralMeshFactory.MeshBuilder()
        val oddBuilder = ProceduralMeshFactory.MeshBuilder()
        fun addBulbGlowQuad(builder: ProceduralMeshFactory.MeshBuilder, cx: Float, cy: Float, cz: Float, halfSize: Float) {
            builder.addQuad(
                Vector3(cx - halfSize, cy - halfSize, cz),
                Vector3(cx + halfSize, cy - halfSize, cz),
                Vector3(cx + halfSize, cy + halfSize, cz),
                Vector3(cx - halfSize, cy + halfSize, cz),
            )
        }
        // Exact 32 marquee crown bulb coordinates exported directly from splash_gate_frame.glb
        var bIdx = 0
        val exactCrownBulbs = listOf(
            -0.775f to 1.9200f, -0.7168f to 1.8249f, -0.6025f to 1.8100f, -0.4854f to 1.8100f,
            -0.3683f to 1.8100f, -0.2513f to 1.8100f, -0.1342f to 1.8100f, -0.0171f to 1.8100f,
            0.1000f to 1.8100f, 0.2171f to 1.8100f, 0.3342f to 1.8100f, 0.4513f to 1.8100f,
            0.5683f to 1.8100f, 0.6850f to 1.8140f, 0.7683f to 1.8865f, 0.7750f to 2.0029f,
            0.7750f to 2.1200f, 0.7168f to 2.2151f, 0.6025f to 2.2300f, 0.4854f to 2.2300f,
            0.3683f to 2.2300f, 0.2513f to 2.2300f, 0.1342f to 2.2300f, 0.0171f to 2.2300f,
            -0.1000f to 2.2300f, -0.2171f to 2.2300f, -0.3342f to 2.2300f, -0.4513f to 2.2300f,
            -0.5683f to 2.2300f, -0.6850f to 2.2260f, -0.7683f to 2.1535f, -0.7750f to 2.0371f,
        )
        for ((bx, by) in exactCrownBulbs) {
            val targetB = if (bIdx % 2 == 0) evenBuilder else oddBuilder
            addBulbGlowQuad(targetB, bx, by, 0.236f, 0.044f)
            bIdx++
        }
        // Seated enlarged doorway jamb bulbs (aligned to exact 13 left + 13 right bulbs in splash_gate_frame.glb)
        val jambYs = floatArrayOf(
            0.16f, 0.288f, 0.416f, 0.544f, 0.672f, 0.80f, 0.928f,
            1.056f, 1.184f, 1.312f, 1.44f, 1.52f, 1.5812f,
        )
        for (by in jambYs) {
            for (bx in listOf(-0.755f, 0.755f)) {
                val targetB = if (bIdx % 2 == 0) evenBuilder else oddBuilder
                addBulbGlowQuad(targetB, bx, by, 0.206f, 0.040f)
                bIdx++
            }
        }
        val evenMesh = evenBuilder.buildResource("splash_bulbs_even").also { managedMeshes.add(it) }
        val oddMesh = oddBuilder.buildResource("splash_bulbs_odd").also { managedMeshes.add(it) }
        bulbsEvenMat = makeAdditiveTexturedMat(1.0f, 0.86f, 0.46f, discTex)
        bulbsOddMat = makeAdditiveTexturedMat(1.0f, 0.86f, 0.46f, discTex)
        bulbsEvenEntity = ModelEntity(evenMesh, bulbsEvenMat!!).apply {
            components.set(TransformComponent())
            enabled = false
        }.also { gateVisualRoot.addChild(it) }
        bulbsOddEntity = ModelEntity(oddMesh, bulbsOddMat!!).apply {
            components.set(TransformComponent())
            enabled = false
        }.also { gateVisualRoot.addChild(it) }

        // 4. Feathered Warm Light Spill leaking through the center double-door seam
        val seamMesh = buildCenteredQuadMesh("splash_door_seam_glow", 0.22f, 1.56f)
        seamGlowMat = makeAdditiveTexturedMat(1.0f, 0.84f, 0.42f, beamTex)
        seamGlowEntity = ModelEntity(seamMesh, seamGlowMat!!).apply {
            components.set(TransformComponent(Vector3(0f, 0.84f, 0.036f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }.also { gateVisualRoot.addChild(it) }

        // 5. Soft Feathered Cyan Neon Aura Frame around the right protruding "2D 桌面目录" blade sign
        val haloMesh = buildCenteredQuadMesh("splash_2d_blade_halo", 0.56f, 0.56f)
        bladeHaloMat = makeAdditiveTexturedMat(0.24f, 0.90f, 1.0f, bladeTex)
        bladeHaloEntity = ModelEntity(haloMesh, bladeHaloMat!!).apply {
            components.set(TransformComponent(Vector3(1.63f, 1.40f, 0.044f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }.also { gateVisualRoot.addChild(it) }

        // 6. Cinema Optical Vertical Collapse Beam + Anamorphic Starburst Lens Flare (replaces boxy + cross!)
        val beamMesh = buildCenteredQuadMesh("splash_crt_collapse_beam", 0.34f, 2.55f)
        crtBeamMat = makeAdditiveTexturedMat(1.0f, 0.92f, 0.68f, beamTex)
        crtBeamEntity = ModelEntity(beamMesh, crtBeamMat!!).apply {
            components.set(TransformComponent(Vector3(0f, 1.12f, -0.55f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }.also { gateRoot.addChild(it) }

        val starMesh = buildCenteredQuadMesh("splash_crt_collapse_star", 1.35f, 0.68f)
        crtStarMat = makeAdditiveTexturedMat(0.95f, 0.96f, 1.0f, flareTex)
        crtStarEntity = ModelEntity(starMesh, crtStarMat!!).apply {
            components.set(TransformComponent(Vector3(0f, 1.12f, -0.52f), EulerAngles(), Vector3(1f, 1f, 1f)))
            enabled = false
        }.also { gateRoot.addChild(it) }

        // 7. 16 Depth-Layered Optical Bokeh Dust Motes drifting softly in museum light
        val moteMesh = buildCenteredQuadMesh("splash_idle_mote", 0.068f, 0.068f)
        val moteColors = listOf(
            Triple(1.0f, 0.86f, 0.42f),
            Triple(0.32f, 0.90f, 1.0f),
            Triple(1.0f, 0.72f, 0.36f),
            Triple(1.0f, 0.56f, 0.72f),
            Triple(1.0f, 0.92f, 0.64f),
            Triple(0.40f, 0.88f, 1.0f),
        )
        for (idx in 0 until 16) {
            val (r, g, b) = moteColors[idx % moteColors.size]
            val mMat = makeAdditiveTexturedMat(r, g, b, discTex)
            val sizeScale = 0.55f + (idx % 4) * 0.28f
            val mEnt = ModelEntity(moteMesh, mMat).apply {
                setName("splash_idle_mote_$idx")
                components.set(TransformComponent())
                enabled = false
            }.also { gateVisualRoot.addChild(it) }
            idleMotes.add(Triple(mEnt, mMat, sizeScale))
        }
    }

    suspend fun loadAssetsAsync() {
        if (assetsLoaded || released) return
        assetsLoaded = true
        val loadedBundle = withContext(Dispatchers.IO) {
            val frame = runCatching { Entity.load("asset://models/splash_gate_frame.glb") }
                .onFailure { Log.e("Space1UPGate", "Failed to load splash_gate_frame.glb", it) }
                .getOrNull()
            val doorL = runCatching { Entity.load("asset://models/splash_gate_door_left.glb") }
                .onFailure { Log.e("Space1UPGate", "Failed to load splash_gate_door_left.glb", it) }
                .getOrNull()
            val doorR = runCatching { Entity.load("asset://models/splash_gate_door_right.glb") }
                .onFailure { Log.e("Space1UPGate", "Failed to load splash_gate_door_right.glb", it) }
                .getOrNull()
            Triple(frame, doorL, doorR)
        }

        if (released) {
            runCatching { loadedBundle.first?.destroy(true) }
            runCatching { loadedBundle.second?.destroy(true) }
            runCatching { loadedBundle.third?.destroy(true) }
            return
        }

        loadedBundle.first?.let { ent ->
            runCatching { ent.components.set(GroundShadowComponent(true, false)) }
            frameModel = ent
            gateVisualRoot.addChild(ent)
            runCatching {
                val b = ent.getVisualBounds(gateVisualRoot, true, false)
                val minY = b.center.y - b.halfExtent.y
                val maxY = b.center.y + b.halfExtent.y
                Log.i(
                    "Space1UPGate",
                    "Frame loaded bounds: center=(${b.center.x}, ${b.center.y}, ${b.center.z}) " +
                        "half=(${b.halfExtent.x}, ${b.halfExtent.y}, ${b.halfExtent.z}) minY=$minY maxY=$maxY",
                )
            }
        }
        loadedBundle.second?.let { ent ->
            runCatching { ent.components.set(GroundShadowComponent(true, false)) }
            leftDoorModel = ent
            leftDoorHinge.addChild(ent)
        }
        loadedBundle.third?.let { ent ->
            runCatching { ent.components.set(GroundShadowComponent(true, false)) }
            rightDoorModel = ent
            rightDoorHinge.addChild(ent)
        }
    }

    fun isDoorEntity(entity: Entity?): Boolean = isDescendantOf(entity, doorHitEntity) ||
        isDescendantOf(entity, leftDoorHinge) ||
        isDescendantOf(entity, rightDoorHinge)

    fun isGateOrDoorEntity(entity: Entity?): Boolean = isDoorEntity(entity) ||
        isDescendantOf(entity, gateRoot)

    fun isBladeSignEntity(entity: Entity?): Boolean = isDescendantOf(entity, bladeHitEntity)

    private fun isDescendantOf(entity: Entity?, ancestor: Entity?): Boolean {
        if (entity == null || ancestor == null) return false
        var cur: Entity? = entity
        var guard = 0
        while (cur != null && guard < 12) {
            if (cur == ancestor) return true
            cur = cur.getParent()
            guard++
        }
        return false
    }

    val isGateGlbReady: Boolean
        get() = frameModel != null

    fun setGateVisible(showGate: Boolean) {
        // Keep entire gate (bulbs, shelf screens, VFX) hidden until splash_gate_frame.glb & doors finish loading!
        val effective = showGate && frameModel != null
        if (gateRoot.enabled != effective) gateRoot.enabled = effective
    }

    private fun setPortalAndRaysEnabled(enabled: Boolean) {
        portalLayers.forEach { (ent, _) -> if (ent.enabled != enabled) ent.enabled = enabled }
        volumetricRays.forEach { (ent, _) -> if (ent.enabled != enabled) ent.enabled = enabled }
    }

    private fun setIdleMotesVisible(visible: Boolean, elapsedSec: Float = 0f) {
        idleMotes.forEachIndexed { idx, (ent, mat, baseScale) ->
            if (!visible) {
                if (ent.enabled) ent.enabled = false
            } else {
                if (!ent.enabled) ent.enabled = true
                val (offset, alpha) = SplashGateMath.computeIdleMoteLocalOffset(idx, idleMotes.size, elapsedSec)
                val depthZ = offset.z + (idx % 3) * 0.14f
                val shimmer = 0.72f + 0.28f * sin(elapsedSec * 3.1f + idx * 1.7f)
                val s = baseScale * (0.85f + 0.25f * shimmer)
                ent.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(offset.x * 1.35f, offset.y, depthZ))
                    setEulerAngles(EulerAngles(0f, 0f, elapsedSec * 14f + idx * 25f))
                    setScaleVector(Vector3(s, s, 1f))
                }
                mat.setGlowLevel((alpha * shimmer * 0.68f).coerceIn(0f, 0.80f))
            }
        }
    }

    /** Act 1: Feathered golden floor rift + architectural rise + warm marquee ignition flicker. */
    fun stepEntering(elapsedSec: Float, gatePos: Vec3, gateYawDeg: Float): Boolean {
        val xf = SplashGateMath.computeEntranceTransform(elapsedSec)
        setGateVisible(showGate = true)
        doorHitEntity.enabled = false
        bladeHitEntity.enabled = false
        setPortalAndRaysEnabled(false)
        floorCarpetGlowEntity?.enabled = false
        seamGlowEntity?.enabled = false
        crtBeamEntity?.enabled = false
        crtStarEntity?.enabled = false
        setIdleMotesVisible(false)

        gateRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(gatePos.x, gatePos.y, gatePos.z))
            setEulerAngles(EulerAngles(0f, gateYawDeg, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }

        groundRiftEntity?.let { ge ->
            ge.enabled = xf.groundRiftAlpha > 0.02f
            ge.components[TransformComponent::class.java]?.setScaleVector(Vector3(xf.groundRiftScaleX, 1f, 0.75f + 0.35f * xf.groundRiftScaleX))
            groundRiftMat?.setGlowLevel((xf.groundRiftAlpha * 0.92f).coerceIn(0f, 0.95f))
        }

        gateVisualRoot.enabled = xf.visible
        if (xf.visible) {
            // Keep uniform architectural proportions during rise, scaled to 1.430f (1.716f / 1.2)
            val solidScale = 1.430f * (0.88f + 0.12f * SplashGateMath.easeOutCubic(((elapsedSec - 0.12f) / 0.60f).coerceIn(0f, 1f)))
            gateVisualRoot.components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(0f, xf.offsetY, 0f))
                setScaleVector(Vector3(solidScale, solidScale, solidScale))
            }
            leftDoorHinge.components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(0f, 0f, 0f))
            rightDoorHinge.components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(0f, 0f, 0f))
            bulbsEvenEntity?.enabled = true
            bulbsOddEntity?.enabled = true
            bulbsEvenMat?.setGlowLevel((xf.marqueePowerAlpha * 0.78f).coerceIn(0f, 0.88f))
            bulbsOddMat?.setGlowLevel((xf.marqueePowerAlpha * 0.78f).coerceIn(0f, 0.88f))
            bladeHaloEntity?.enabled = false

            marqueeFillLight?.intensity = 0.4f + xf.marqueePowerAlpha * 2.4f
            doorwayWarmLight?.intensity = 0.5f + xf.marqueePowerAlpha * 1.1f
            bladeCyanLight?.intensity = 0f
        }
        return xf.done
    }

    /** Act 2: Alive 3A Art Deco game-shop storefront waiting to be pushed open. */
    fun syncClosedIdle(gatePos: Vec3, gateYawDeg: Float, elapsedSec: Float) {
        val fx = SplashGateMath.computeIdleEffect(elapsedSec)
        setGateVisible(showGate = true)
        gateVisualRoot.enabled = true
        doorHitEntity.enabled = true
        bladeHitEntity.enabled = false
        setPortalAndRaysEnabled(false)
        groundRiftEntity?.enabled = false
        crtBeamEntity?.enabled = false
        crtStarEntity?.enabled = false

        gateRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(gatePos.x, gatePos.y + fx.breathOffsetY, gatePos.z))
            setEulerAngles(EulerAngles(0f, gateYawDeg, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
        gateVisualRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(0f, 0f, 0f))
            setScaleVector(Vector3(1.430f, 1.430f, 1.430f))
        }

        leftDoorHinge.components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(0f, fx.doorTeaseAngleDeg, 0f))
        rightDoorHinge.components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(0f, -fx.doorTeaseAngleDeg, 0f))

        bulbsEvenEntity?.enabled = true
        bulbsOddEntity?.enabled = true
        bulbsEvenMat?.setGlowLevel((fx.evenBulbAlpha * 0.82f).coerceIn(0.12f, 0.88f))
        bulbsOddMat?.setGlowLevel((fx.oddBulbAlpha * 0.82f).coerceIn(0.12f, 0.88f))

        seamGlowEntity?.enabled = true
        seamGlowMat?.setGlowLevel((fx.seamGlowAlpha * 0.88f).coerceIn(0.16f, 0.72f))

        floorCarpetGlowEntity?.let { fc ->
            fc.enabled = true
            fc.components[TransformComponent::class.java]?.setScaleVector(Vector3(0.85f, 1f, 0.72f))
            floorCarpetGlowMat?.setGlowLevel((0.18f + fx.seamGlowAlpha * 0.28f).coerceIn(0.15f, 0.42f))
        }

        bladeHaloEntity?.enabled = false

        marqueeFillLight?.intensity = 2.0f + 0.35f * sin(elapsedSec * 2.1f)
        doorwayWarmLight?.intensity = 1.4f + fx.seamGlowAlpha * 0.8f
        bladeCyanLight?.intensity = 0f

        setIdleMotesVisible(true, elapsedSec)
    }

    /** Act 3: Inward hinge swing + volumetric Tyndall god-rays + cinema anamorphic collapse exit. */
    fun stepOpeningFlyout(
        elapsedSec: Float,
        gatePos: Vec3,
        gateYawDeg: Float,
        @Suppress("UNUSED_PARAMETER") forwardXZ: Vec3,
        @Suppress("UNUSED_PARAMETER") rightXZ: Vec3,
    ): Boolean {
        val crt = SplashGateMath.computeCrtExitTransform(elapsedSec)
        setGateVisible(showGate = !crt.done)
        doorHitEntity.enabled = false
        bladeHitEntity.enabled = false
        groundRiftEntity?.enabled = false
        seamGlowEntity?.enabled = false
        bladeHaloEntity?.enabled = false
        setIdleMotesVisible(false)
        if (crt.done) return true

        gateRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(gatePos.x, gatePos.y, gatePos.z))
            setEulerAngles(EulerAngles(0f, gateYawDeg, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }

        val glow = SplashGateMath.computePortalGlowIntensity(elapsedSec)

        gateVisualRoot.enabled = crt.gateVisible
        if (crt.gateVisible) {
            // Smooth uniform retreat & optical dissolve instead of ugly horizontal paper-squash
            val retreatScale = 1.430f * if (elapsedSec < SplashGateMath.CRT_COLLAPSE_START_SEC) {
                1f
            } else {
                val u = ((elapsedSec - SplashGateMath.CRT_COLLAPSE_START_SEC) /
                    (SplashGateMath.CRT_STAR_PHASE_SEC - SplashGateMath.CRT_COLLAPSE_START_SEC)).coerceIn(0f, 1f)
                (1f - 0.88f * SplashGateMath.easeInOutQuad(u)).coerceIn(0.12f, 1f)
            }
            gateVisualRoot.components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(0f, 0f, -crt.retreatDistM))
                setScaleVector(Vector3(retreatScale, retreatScale, retreatScale))
            }
            val (leftYaw, rightYaw) = SplashGateMath.computeDoorAnglesDeg(elapsedSec)
            leftDoorHinge.components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(0f, leftYaw, 0f))
            rightDoorHinge.components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(0f, rightYaw, 0f))

            bulbsEvenEntity?.enabled = true
            bulbsOddEntity?.enabled = true
            val bulbOp = if (elapsedSec < SplashGateMath.CRT_COLLAPSE_START_SEC) 0.90f else 0.40f
            bulbsEvenMat?.setGlowLevel(bulbOp)
            bulbsOddMat?.setGlowLevel(bulbOp)
        }

        // Dynamic warm doorway point light surges as doors open, bathing brass & room in golden light
        doorwayWarmLight?.intensity = (1.6f + glow * 5.8f)
        marqueeFillLight?.intensity = if (crt.gateVisible) 2.4f else 0.4f
        bladeCyanLight?.intensity = 0f

        // 3-Layer Parallax Portal Backdrop
        val showPortal = crt.gateVisible && glow > 0.02f
        portalLayers.forEachIndexed { idx, (pe, pMat) ->
            pe.enabled = showPortal
            if (showPortal) {
                val spinDir = if (idx % 2 == 0) 1f else -1f
                val pulse = 1f + sin(elapsedSec * (4.5f + idx * 1.5f)) * 0.035f
                pe.components[TransformComponent::class.java]?.apply {
                    setEulerAngles(EulerAngles(0f, 0f, elapsedSec * (12f + idx * 8f) * spinDir))
                    setScaleVector(Vector3(pulse, pulse, 1f))
                }
                val layerWeight = when (idx) {
                    0 -> 0.82f
                    1 -> 0.58f
                    else -> 0.42f
                }
                pMat.setGlowLevel((glow * layerWeight).coerceIn(0f, 0.92f))
            }
        }

        // 6 Volumetric Tyndall God-Ray Light Shafts pouring outward from the open doorway
        volumetricRays.forEachIndexed { idx, (re, rMat) ->
            re.enabled = showPortal
            if (showPortal) {
                val shimmer = 0.78f + 0.22f * sin(elapsedSec * 3.8f + idx * 1.3f)
                val reach = 0.65f + 0.55f * glow
                re.components[TransformComponent::class.java]?.setScaleVector(Vector3(0.85f + 0.25f * glow, reach, 1f))
                rMat.setGlowLevel((glow * shimmer * 0.46f).coerceIn(0f, 0.58f))
            }
        }

        // Warm Golden Floor Welcome Carpet surges outward as doors open
        floorCarpetGlowEntity?.let { fc ->
            val showCarpet = glow > 0.02f && !crt.done
            fc.enabled = showCarpet
            if (showCarpet) {
                fc.components[TransformComponent::class.java]?.setScaleVector(Vector3(0.95f + 0.45f * glow, 1f, 0.90f + 0.65f * glow))
                floorCarpetGlowMat?.setGlowLevel((glow * 0.74f).coerceIn(0f, 0.82f))
            }
        }

        // Cinema Optical Vertical Beam + Anamorphic Starburst Lens Flare Finale
        crtBeamEntity?.let { be ->
            be.enabled = crt.beamVisible
            if (crt.beamVisible) {
                be.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, 1.12f, -crt.retreatDistM))
                    setScaleVector(Vector3(crt.beamScaleX * 1.15f, crt.beamScaleY, 1f))
                }
                crtBeamMat?.setGlowLevel((crt.beamAlpha * 0.92f).coerceIn(0f, 0.95f))
            }
        }
        crtStarEntity?.let { se ->
            se.enabled = crt.starVisible
            if (crt.starVisible) {
                se.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, 1.12f, -crt.retreatDistM + 0.03f))
                    setScaleVector(Vector3(crt.starScale * 1.35f, crt.starScale * 1.05f, 1f))
                }
                crtStarMat?.setGlowLevel((crt.starAlpha * 0.96f).coerceIn(0f, 0.98f))
            }
        }

        return false
    }

    /** Act 4: Cyan blade sign pulses and gate zips smoothly into the 2D Directory direction before closeStage. */
    fun stepExitingTo2D(elapsedSec: Float, gatePos: Vec3, gateYawDeg: Float): Boolean {
        val xf = SplashGateMath.computeExitTo2DTransform(elapsedSec)
        setGateVisible(showGate = !xf.done)
        doorHitEntity.enabled = false
        bladeHitEntity.enabled = false
        groundRiftEntity?.enabled = false
        setPortalAndRaysEnabled(false)
        floorCarpetGlowEntity?.enabled = false
        crtBeamEntity?.enabled = false
        crtStarEntity?.enabled = false
        seamGlowEntity?.enabled = false
        setIdleMotesVisible(false)
        if (xf.done) return true

        gateRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(gatePos.x, gatePos.y, gatePos.z))
            setEulerAngles(EulerAngles(0f, gateYawDeg, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
        gateVisualRoot.enabled = true
        gateVisualRoot.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3(xf.offsetRightM, xf.offsetUpM, 0f))
            val exitScale = xf.scale * 1.430f
            setScaleVector(Vector3(exitScale, exitScale, exitScale))
        }
        bladeHaloEntity?.let { bh ->
            bh.enabled = xf.bladePulseAlpha > 0.02f
            bh.components[TransformComponent::class.java]?.setScaleVector(
                Vector3(xf.bladePulseScale, xf.bladePulseScale, 1f),
            )
            bladeHaloMat?.setGlowLevel(xf.bladePulseAlpha)
        }
        return false
    }

    fun release() {
        released = true
        runCatching { frameModel?.destroy(true) }
        runCatching { leftDoorModel?.destroy(true) }
        runCatching { rightDoorModel?.destroy(true) }
        runCatching { gateRoot.destroy(true) }
        managedMeshes.forEach { runCatching { it.close() } }
        managedMeshes.clear()
        managedTextures.forEach { runCatching { it.close() } }
        managedTextures.clear()
        managedShapes.forEach { runCatching { it.close() } }
        managedShapes.clear()
        managedPhysicsMats.forEach { runCatching { it.close() } }
        managedPhysicsMats.clear()
    }
}
