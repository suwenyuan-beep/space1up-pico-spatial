package com.yuha.picoretromuseum.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.model.EasterEggType
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.spatial3d.BundledGlbCatalog
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private object DioramaPreviewBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(64) {}

    fun loadAssetBitmap(context: Context, assetPath: String): ImageBitmap? {
        cache.get(assetPath)?.let { return it }
        val loaded = runCatching {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
        if (loaded != null) {
            cache.put(assetPath, loaded)
        }
        return loaded
    }

    fun load(context: Context, theme: DioramaTheme): ImageBitmap? =
        loadAssetBitmap(context, BundledGlbCatalog.dioramaPreviewAssetPath(theme))
}

/**
 * Renders 4-layer Amiibo-grade miniature dioramas (Tiered Terrain Pedestal + Main Figure +
 * Companion Props + Dynamic VFX) for Series, Genres, and Publishers.
 */
@Composable
fun MiniatureDioramaArtwork(
    theme: DioramaTheme,
    animPhase: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val previewBitmap = remember(theme) { DioramaPreviewBitmapCache.load(context, theme) }
    if (previewBitmap != null) {
        Canvas(modifier = modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val (_, _, ringColor) = dioramaPalette(theme)
            val bob = if (animPhase != 0f) sin(animPhase * 2f * PI.toFloat()) * (h * 0.02f) else 0f
            val drawSide = (minOf(w, h) * 0.90f).toInt().coerceAtLeast(24)
            val radius = drawSide * 0.5f

            // Subtle ambient glow behind the 3D render card
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ringColor.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius * 1.18f,
                ),
                radius = radius * 1.18f,
                center = Offset(cx, cy),
            )

            val dstX = (cx - radius).toInt()
            val dstY = (cy - radius + bob).toInt()
            val clipCorner = (drawSide * 0.16f)
            val clipRound = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = dstX.toFloat(),
                        top = dstY.toFloat(),
                        right = (dstX + drawSide).toFloat(),
                        bottom = (dstY + drawSide).toFloat(),
                        cornerRadius = CornerRadius(clipCorner, clipCorner),
                    ),
                )
            }
            clipPath(clipRound) {
                drawImage(
                    image = previewBitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(previewBitmap.width, previewBitmap.height),
                    dstOffset = IntOffset(dstX, dstY),
                    dstSize = IntSize(drawSide, drawSide),
                    filterQuality = FilterQuality.Medium,
                )
            }
            drawRoundRect(
                color = ringColor.copy(alpha = if (animPhase != 0f) 0.85f else 0.42f),
                topLeft = Offset(dstX.toFloat(), dstY.toFloat()),
                size = Size(drawSide.toFloat(), drawSide.toFloat()),
                cornerRadius = CornerRadius(clipCorner, clipCorner),
                style = Stroke(width = if (animPhase != 0f) 2.4f else 1.4f),
            )
        }
        return
    }

    val spriteSheet = remember(theme) { loadDioramaSpriteSheet(context, theme) }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val baseY = h * 0.80f
        val rx = w * 0.38f
        val ry = h * 0.09f

        val (baseDark, baseTop, ringColor) = dioramaPalette(theme)

        // Layer 0: Halo aura underneath base
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(ringColor.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(cx, baseY),
                radius = rx * 1.35f,
            ),
            topLeft = Offset(cx - rx * 1.25f, baseY - ry * 1.5f),
            size = Size(rx * 2.5f, ry * 3.0f),
        )

        // Layer 1: Isometric 3D tiered terrain slab
        drawOval(
            color = baseDark,
            topLeft = Offset(cx - rx, baseY + h * 0.04f),
            size = Size(rx * 2f, ry * 2f),
        )
        drawOval(
            color = baseTop,
            topLeft = Offset(cx - rx, baseY - ry),
            size = Size(rx * 2f, ry * 2f),
        )
        drawOval(
            color = ringColor.copy(alpha = 0.85f),
            topLeft = Offset(cx - rx, baseY - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = 2.4f),
        )

        // Layers 2-4: Sprite Sheet (with extruded shadow + 4-layer parallax) or Procedural fallback
        val bob = sin(animPhase * 2f * PI.toFloat()) * (h * 0.025f)
        if (spriteSheet != null) {
            drawSpriteSheetDiorama(
                spriteSheet = spriteSheet,
                cx = cx,
                baseY = baseY,
                w = w,
                h = h,
                phase = animPhase,
                bob = bob,
                ringColor = ringColor,
            )
        } else {
            when (theme) {
                DioramaTheme.MEGAMAN_LAB -> drawMegaManDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.MARIO_PIPE_BLOCK -> drawMarioDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.KIRBY_VORTEX -> drawKirbyDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.POKEMON_STADIUM -> drawPokemonDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.CASTLEVANIA_GOTHIC -> drawCastlevaniaDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.ZELDA_PEDESTAL -> drawZeldaDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.FF_CRYSTAL_SHRINE -> drawFinalFantasyDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.FIRE_EMBLEM_KEEP -> drawFireEmblemDiorama(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_ACTION -> drawGenreAction(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_SHOOTING -> drawGenreShooting(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_SPORTS -> drawGenreSports(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_RPG -> drawGenreRpg(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_FIGHTING -> drawGenreFighting(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_STRATEGY -> drawGenreStrategy(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_RACING -> drawGenreRacing(cx, baseY, w, h, animPhase, bob)
                DioramaTheme.GENRE_PUZZLE -> drawGenrePuzzle(cx, baseY, w, h, animPhase, bob)
                else -> drawPublisherMonument(theme, cx, baseY, w, h, animPhase, bob, ringColor)
            }
        }
    }
}

private fun loadDioramaSpriteSheet(context: Context, theme: DioramaTheme): ImageBitmap? {
    val assetPath = "diorama_sprites/diorama_${theme.name.lowercase()}.png"
    return runCatching {
        context.assets.open(assetPath).use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    }.getOrNull()
}

private fun DrawScope.drawSpriteSheetDiorama(
    spriteSheet: ImageBitmap,
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    phase: Float,
    bob: Float,
    ringColor: Color,
) {
    val frameSize = spriteSheet.height.coerceAtLeast(1)
    val frameCount = (spriteSheet.width / frameSize).coerceAtLeast(1)
    val frameIdx = ((phase * frameCount).toInt()).coerceIn(0, frameCount - 1)
    val srcOffset = IntOffset(frameIdx * frameSize, 0)
    val srcSize = IntSize(frameSize, frameSize)

    val drawSide = minOf(w * 0.72f, h * 0.74f).toInt().coerceAtLeast(24)
    val parallaxX = sin(phase * 2f * PI.toFloat()) * (w * 0.025f)
    val dstX = (cx - drawSide * 0.5f + parallaxX).toInt()
    val dstY = (baseY - drawSide * 0.92f + bob * 0.45f).toInt()

    // Layer 2: Extruded 3D thickness shadow layers (back-right depth)
    val depthPx = (drawSide * 0.045f).toInt().coerceAtLeast(2)
    drawImage(
        image = spriteSheet,
        srcOffset = srcOffset,
        srcSize = srcSize,
        dstOffset = IntOffset(dstX + depthPx, dstY + depthPx),
        dstSize = IntSize(drawSide, drawSide),
        colorFilter = ColorFilter.tint(Color(0xBB090D16), BlendMode.SrcAtop),
        filterQuality = FilterQuality.None,
    )
    drawImage(
        image = spriteSheet,
        srcOffset = srcOffset,
        srcSize = srcSize,
        dstOffset = IntOffset(dstX + depthPx / 2, dstY + depthPx / 2),
        dstSize = IntSize(drawSide, drawSide),
        colorFilter = ColorFilter.tint(Color(0x881E293B), BlendMode.SrcAtop),
        filterQuality = FilterQuality.None,
    )

    // Layer 3: Crisp nearest-neighbor animated pixel sprite
    drawImage(
        image = spriteSheet,
        srcOffset = srcOffset,
        srcSize = srcSize,
        dstOffset = IntOffset(dstX, dstY),
        dstSize = IntSize(drawSide, drawSide),
        filterQuality = FilterQuality.None,
    )

    // Layer 4: Foreground parallax sparkle
    val orbitX = cx + cos(phase * 2f * PI.toFloat()) * (w * 0.30f)
    val orbitY = baseY - h * 0.48f + sin(phase * 4f * PI.toFloat()) * (h * 0.06f)
    drawCircle(
        color = ringColor.copy(alpha = 0.85f),
        radius = w * 0.018f,
        center = Offset(orbitX, orbitY),
    )
}

private fun dioramaPalette(theme: DioramaTheme): Triple<Color, Color, Color> = when (theme) {
    DioramaTheme.MEGAMAN_LAB -> Triple(Color(0xFF0F172A), Color(0xFF1E3A8A), Color(0xFF38BDF8))
    DioramaTheme.MARIO_PIPE_BLOCK -> Triple(Color(0xFF78350F), Color(0xFF15803D), Color(0xFF4ADE80))
    DioramaTheme.KIRBY_VORTEX -> Triple(Color(0xFF4C1D95), Color(0xFF7C3AED), Color(0xFFF472B6))
    DioramaTheme.POKEMON_STADIUM -> Triple(Color(0xFF1E293B), Color(0xFF334155), Color(0xFFFACC15))
    DioramaTheme.CASTLEVANIA_GOTHIC -> Triple(Color(0xFF18181B), Color(0xFF27272A), Color(0xFFEF4444))
    DioramaTheme.ZELDA_PEDESTAL -> Triple(Color(0xFF064E3B), Color(0xFF065F46), Color(0xFFFACC15))
    DioramaTheme.FF_CRYSTAL_SHRINE -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF7DD3FC))
    DioramaTheme.FIRE_EMBLEM_KEEP -> Triple(Color(0xFF450A0A), Color(0xFF7F1D1D), Color(0xFFFBBF24))
    DioramaTheme.METROID -> Triple(Color(0xFF451A03), Color(0xFF9A3412), Color(0xFF38BDF8))
    DioramaTheme.MEGAMAN_X -> Triple(Color(0xFF0F172A), Color(0xFF1D4ED8), Color(0xFF60A5FA))
    DioramaTheme.MEGAMAN_ZERO -> Triple(Color(0xFF450A0A), Color(0xFF991B1B), Color(0xFFEF4444))
    DioramaTheme.STREET_FIGHTER -> Triple(Color(0xFF450A0A), Color(0xFF7F1D1D), Color(0xFFFACC15))
    DioramaTheme.RESIDENT_EVIL -> Triple(Color(0xFF090D16), Color(0xFF1E293B), Color(0xFF22C55E))
    DioramaTheme.CONTRA -> Triple(Color(0xFF451A03), Color(0xFF7F1D1D), Color(0xFFFB923C))
    DioramaTheme.DRAGON_QUEST -> Triple(Color(0xFF0C4A6E), Color(0xFF0284C7), Color(0xFFFACC15))
    DioramaTheme.SONIC -> Triple(Color(0xFF0F172A), Color(0xFF1E3A8A), Color(0xFF3B82F6))
    DioramaTheme.KOF -> Triple(Color(0xFF1E1B4B), Color(0xFF0C4A6E), Color(0xFF60A5FA))
    DioramaTheme.METAL_SLUG -> Triple(Color(0xFF1E293B), Color(0xFF334155), Color(0xFFFACC15))
    DioramaTheme.METAL_GEAR -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF4ADE80))
    DioramaTheme.SRW -> Triple(Color(0xFF4C0519), Color(0xFF881337), Color(0xFFFDA4AF))
    DioramaTheme.ACE_ATTORNEY -> Triple(Color(0xFF1E3A8A), Color(0xFF78350F), Color(0xFFFDE047))
    DioramaTheme.KUNIO -> Triple(Color(0xFF064E3B), Color(0xFF15803D), Color(0xFFF87171))
    DioramaTheme.DOUBLE_DRAGON -> Triple(Color(0xFF1E293B), Color(0xFF7F1D1D), Color(0xFFFB923C))
    DioramaTheme.STREETS_OF_RAGE -> Triple(Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF38BDF8))
    DioramaTheme.WARIO -> Triple(Color(0xFF581C87), Color(0xFF7E22CE), Color(0xFFFACC15))
    DioramaTheme.RHYTHM_HEAVEN -> Triple(Color(0xFF4C1D95), Color(0xFFBE185D), Color(0xFFF472B6))
    DioramaTheme.TALES_OF -> Triple(Color(0xFF064E3B), Color(0xFF0F766E), Color(0xFF7DD3FC))
    DioramaTheme.DRAGON_BALL -> Triple(Color(0xFF7C2D12), Color(0xFFC2410C), Color(0xFFFACC15))
    DioramaTheme.TMNT -> Triple(Color(0xFF064E3B), Color(0xFF15803D), Color(0xFF4ADE80))
    DioramaTheme.TETRIS -> Triple(Color(0xFF1E293B), Color(0xFF334155), Color(0xFFA3E635))
    DioramaTheme.GENRE_ACTION -> Triple(Color(0xFF451A03), Color(0xFF27272A), Color(0xFFFB923C))
    DioramaTheme.GENRE_BEATEMUP -> Triple(Color(0xFF450A0A), Color(0xFF7C2D12), Color(0xFFFB923C))
    DioramaTheme.GENRE_SHOOTING -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF38BDF8))
    DioramaTheme.GENRE_SPORTS -> Triple(Color(0xFF064E3B), Color(0xFF15803D), Color(0xFF6EE7B7))
    DioramaTheme.GENRE_RPG -> Triple(Color(0xFF2E1065), Color(0xFF4C1D95), Color(0xFFC4B5FD))
    DioramaTheme.GENRE_FIGHTING -> Triple(Color(0xFF450A0A), Color(0xFF7F1D1D), Color(0xFFFCA5A5))
    DioramaTheme.GENRE_STRATEGY -> Triple(Color(0xFF451A03), Color(0xFF78350F), Color(0xFFFDE68A))
    DioramaTheme.GENRE_RACING -> Triple(Color(0xFF0F172A), Color(0xFF334155), Color(0xFF7DD3FC))
    DioramaTheme.GENRE_PUZZLE -> Triple(Color(0xFF500724), Color(0xFF831843), Color(0xFFF9A8D4))
    DioramaTheme.GENRE_SIMULATION -> Triple(Color(0xFF064E3B), Color(0xFF065F46), Color(0xFF34D399))
    DioramaTheme.GENRE_ADVENTURE -> Triple(Color(0xFF0C4A6E), Color(0xFF1E3A8A), Color(0xFF38BDF8))
    DioramaTheme.GENRE_RHYTHM -> Triple(Color(0xFF4C1D95), Color(0xFF7E22CE), Color(0xFFE879F9))
    DioramaTheme.PUB_NINTENDO -> Triple(Color(0xFF7F1D1D), Color(0xFF991B1B), Color(0xFFEF4444))
    DioramaTheme.PUB_SEGA -> Triple(Color(0xFF0F172A), Color(0xFF1E3A8A), Color(0xFF60A5FA))
    DioramaTheme.PUB_CAPCOM -> Triple(Color(0xFF1E3A8A), Color(0xFF1D4ED8), Color(0xFFFACC15))
    DioramaTheme.PUB_KONAMI -> Triple(Color(0xFF450A0A), Color(0xFF7F1D1D), Color(0xFFF87171))
    DioramaTheme.PUB_SQUARE_ENIX -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF38BDF8))
    DioramaTheme.PUB_NAMCO -> Triple(Color(0xFF7C2D12), Color(0xFF9A3412), Color(0xFFFB923C))
    DioramaTheme.PUB_SNK -> Triple(Color(0xFF0C4A6E), Color(0xFF0369A1), Color(0xFF38BDF8))
    DioramaTheme.PUB_BANDAI -> Triple(Color(0xFF881337), Color(0xFF9F1239), Color(0xFFFDA4AF))
    DioramaTheme.PUB_KOEI -> Triple(Color(0xFF451A03), Color(0xFF78350F), Color(0xFFFBBF24))
    DioramaTheme.PUB_ATLUS -> Triple(Color(0xFF0F172A), Color(0xFF1E3A8A), Color(0xFF60A5FA))
    DioramaTheme.PUB_HUDSON -> Triple(Color(0xFF451A03), Color(0xFF78350F), Color(0xFFFACC15))
    DioramaTheme.PUB_TAITO -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF38BDF8))
    DioramaTheme.PUB_TECHNOS -> Triple(Color(0xFF450A0A), Color(0xFF7F1D1D), Color(0xFFEF4444))
    DioramaTheme.PUB_IGS -> Triple(Color(0xFF451A03), Color(0xFF7C2D12), Color(0xFFF59E0B))
    DioramaTheme.PUB_TREASURE -> Triple(Color(0xFF2E1065), Color(0xFF4C1D95), Color(0xFFFDE047))
    DioramaTheme.PUB_SCE -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFFFACC15))
    else -> Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF38BDF8))
}

private fun DrawScope.drawMegaManDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    // Companion Prop 1: E-Tank on left
    drawRoundRect(
        color = Color(0xFF0284C7),
        topLeft = Offset(cx - w * 0.28f, baseY - h * 0.16f),
        size = Size(w * 0.11f, h * 0.15f),
        cornerRadius = CornerRadius(4f, 4f),
    )
    // Companion Prop 2: Yellow Metool Helmet Enemy on right
    drawArc(
        color = Color(0xFFFACC15),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(cx + w * 0.15f, baseY - h * 0.11f),
        size = Size(w * 0.16f, h * 0.14f),
    )
    // Mega Man Body & Helmet
    drawRoundRect(
        color = Color(0xFF2563EB),
        topLeft = Offset(cx - w * 0.15f, baseY - h * 0.34f + bob),
        size = Size(w * 0.18f, h * 0.22f),
        cornerRadius = CornerRadius(10f, 10f),
    )
    drawCircle(
        color = Color(0xFF3B82F6),
        radius = w * 0.12f,
        center = Offset(cx - w * 0.06f, baseY - h * 0.44f + bob),
    )
    drawCircle(
        color = Color(0xFFFDE68A),
        radius = w * 0.065f,
        center = Offset(cx - w * 0.03f, baseY - h * 0.43f + bob),
    )
    // Buster Cannon & Shooting Plasma Orbs
    drawRoundRect(
        color = Color(0xFF1D4ED8),
        topLeft = Offset(cx + w * 0.01f, baseY - h * 0.31f + bob),
        size = Size(w * 0.17f, h * 0.09f),
        cornerRadius = CornerRadius(8f, 8f),
    )
    val shotOffset = ((phase * 1.6f) % 1f) * (w * 0.22f)
    drawCircle(Color(0xFFFACC15), radius = w * 0.035f, center = Offset(cx + w * 0.20f + shotOffset * 0.5f, baseY - h * 0.27f + bob))
    drawCircle(Color(0xFF38BDF8), radius = w * 0.055f, center = Offset(cx + w * 0.27f + shotOffset, baseY - h * 0.27f + bob))
    drawCircle(Color.White, radius = w * 0.025f, center = Offset(cx + w * 0.27f + shotOffset, baseY - h * 0.27f + bob))
}

private fun DrawScope.drawMarioDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    // Green Warp Pipe & Piranha Plant on left
    drawRect(Color(0xFF15803D), topLeft = Offset(cx - w * 0.29f, baseY - h * 0.22f), size = Size(w * 0.14f, h * 0.20f))
    drawRect(Color(0xFF22C55E), topLeft = Offset(cx - w * 0.31f, baseY - h * 0.25f), size = Size(w * 0.18f, h * 0.05f))
    drawCircle(Color(0xFFDC2626), radius = w * 0.06f, center = Offset(cx - w * 0.22f, baseY - h * 0.32f - bob * 0.4f))

    // Glowing ? Block
    drawRoundRect(
        color = Color(0xFFD97706),
        topLeft = Offset(cx - w * 0.06f, baseY - h * 0.58f + bob * 0.5f),
        size = Size(w * 0.21f, h * 0.18f),
        cornerRadius = CornerRadius(8f, 8f),
    )
    // Popping Gold Coin & Mushroom prop
    val coinY = baseY - h * 0.65f - abs(sin(phase * PI.toFloat())) * (h * 0.10f)
    drawOval(Color(0xFFFACC15), topLeft = Offset(cx + w * 0.18f, coinY), size = Size(w * 0.08f, h * 0.11f))
    drawArc(
        color = Color(0xFFEF4444),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = true,
        topLeft = Offset(cx + w * 0.14f, baseY - h * 0.14f),
        size = Size(w * 0.15f, h * 0.13f),
    )
    // Jumping Mario silhouette
    drawCircle(Color(0xFFFCA5A5), radius = w * 0.075f, center = Offset(cx + w * 0.04f, baseY - h * 0.29f + bob))
    drawArc(Color(0xFFDC2626), 180f, 180f, true, topLeft = Offset(cx - w * 0.04f, baseY - h * 0.38f + bob), size = Size(w * 0.16f, h * 0.10f))
    drawRoundRect(Color(0xFF2563EB), topLeft = Offset(cx - w * 0.02f, baseY - h * 0.22f + bob), size = Size(w * 0.12f, h * 0.13f), cornerRadius = CornerRadius(6f, 6f))
}

private fun DrawScope.drawKirbyDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    // Pink Kirby body
    val kCenter = Offset(cx - w * 0.11f, baseY - h * 0.25f + bob)
    drawOval(Color(0xFFBE185D), topLeft = Offset(kCenter.x - w * 0.10f, baseY - h * 0.08f), size = Size(w * 0.14f, h * 0.07f))
    drawCircle(Color(0xFFF472B6), radius = w * 0.15f, center = kCenter)
    drawOval(Color(0xFF831843), topLeft = Offset(kCenter.x + w * 0.02f, kCenter.y - h * 0.04f), size = Size(w * 0.08f, h * 0.10f))
    // Inhaled spiral stars & tomato prop
    drawCircle(Color(0xFFEF4444), radius = w * 0.06f, center = Offset(cx + w * 0.22f, baseY - h * 0.09f))
    val pull = (phase * 2f) % 1f
    drawStarShape(Offset(cx + w * 0.28f - pull * w * 0.18f, baseY - h * 0.34f + bob * 0.5f), w * 0.07f, Color(0xFFFDE047))
    drawStarShape(Offset(cx + w * 0.18f - pull * w * 0.12f, baseY - h * 0.24f), w * 0.045f, Color.White)
}

private fun DrawScope.drawPokemonDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    // Opening glow beam
    drawPath(
        Path().apply {
            moveTo(cx, baseY - h * 0.24f)
            lineTo(cx - w * 0.19f, baseY - h * 0.62f)
            lineTo(cx + w * 0.19f, baseY - h * 0.62f)
            close()
        },
        color = Color(0xFFFACC15).copy(alpha = 0.25f + 0.15f * abs(sin(phase * PI.toFloat()))),
    )
    // Pokeball
    drawArc(Color(0xFFEF4444), 180f, 180f, true, topLeft = Offset(cx - w * 0.14f, baseY - h * 0.44f + bob), size = Size(w * 0.28f, h * 0.26f))
    drawArc(Color(0xFFF8FAFC), 0f, 180f, true, topLeft = Offset(cx - w * 0.14f, baseY - h * 0.38f), size = Size(w * 0.28f, h * 0.26f))
    drawCircle(Color(0xFF1E293B), radius = w * 0.055f, center = Offset(cx, baseY - h * 0.25f))
    drawCircle(Color(0xFFFACC15), radius = w * 0.03f, center = Offset(cx, baseY - h * 0.25f))
    // Side Emerald & Lightning Bolt props
    drawDiamond(Offset(cx + w * 0.24f, baseY - h * 0.11f), w * 0.06f, Color(0xFF10B981))
    drawDiamond(Offset(cx - w * 0.24f, baseY - h * 0.11f), w * 0.06f, Color(0xFFEF4444))
}

private fun DrawScope.drawCastlevaniaDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawCircle(Color(0xFFDC2626).copy(alpha = 0.42f), radius = w * 0.18f, center = Offset(cx, baseY - h * 0.40f))
    drawRect(Color(0xFFE2E8F0), topLeft = Offset(cx - w * 0.03f, baseY - h * 0.56f), size = Size(w * 0.06f, h * 0.46f))
    drawRect(Color(0xFFE2E8F0), topLeft = Offset(cx - w * 0.13f, baseY - h * 0.44f), size = Size(w * 0.26f, h * 0.06f))
    // Side Candelabras + Bats
    drawRect(Color(0xFF94A3B8), topLeft = Offset(cx - w * 0.26f, baseY - h * 0.22f), size = Size(w * 0.03f, h * 0.18f))
    drawCircle(Color(0xFFF59E0B), radius = w * 0.03f, center = Offset(cx - w * 0.245f, baseY - h * 0.24f + bob * 0.3f))
    drawRect(Color(0xFF94A3B8), topLeft = Offset(cx + w * 0.23f, baseY - h * 0.22f), size = Size(w * 0.03f, h * 0.18f))
    drawCircle(Color(0xFFF59E0B), radius = w * 0.03f, center = Offset(cx + w * 0.245f, baseY - h * 0.24f - bob * 0.3f))
}

private fun DrawScope.drawZeldaDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    val triY = baseY - h * 0.54f + bob
    drawTriangle(Offset(cx, triY), w * 0.08f, Color(0xFFFACC15))
    drawTriangle(Offset(cx - w * 0.08f, triY + h * 0.13f), w * 0.08f, Color(0xFFFACC15))
    drawTriangle(Offset(cx + w * 0.08f, triY + h * 0.13f), w * 0.08f, Color(0xFFFACC15))
    // Master Sword & Hylian Shield
    drawRect(Color(0xFFE2E8F0), topLeft = Offset(cx - w * 0.02f, baseY - h * 0.62f), size = Size(w * 0.04f, h * 0.56f))
    drawRoundRect(Color(0xFF2563EB), topLeft = Offset(cx + w * 0.15f, baseY - h * 0.24f), size = Size(w * 0.13f, h * 0.17f), cornerRadius = CornerRadius(6f, 6f))
}

private fun DrawScope.drawFinalFantasyDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawDiamond(Offset(cx, baseY - h * 0.38f + bob), w * 0.18f, Color(0xFF38BDF8).copy(alpha = 0.72f))
    drawLine(Color(0xFFE2E8F0), Offset(cx + w * 0.22f, baseY - h * 0.48f), Offset(cx + w * 0.10f, baseY - h * 0.04f), strokeWidth = 7f, cap = StrokeCap.Round)
    drawCircle(Color(0xFF10B981), radius = w * 0.05f, center = Offset(cx - w * 0.23f, baseY - h * 0.14f))
}

private fun DrawScope.drawFireEmblemDiorama(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    // Banner + Shield + Crossed Falchions
    drawRect(Color(0xFFFDE68A), topLeft = Offset(cx - w * 0.26f, baseY - h * 0.52f), size = Size(3f, h * 0.46f))
    drawPath(Path().apply {
        moveTo(cx - w * 0.24f, baseY - h * 0.50f)
        lineTo(cx - w * 0.06f, baseY - h * 0.44f)
        lineTo(cx - w * 0.24f, baseY - h * 0.36f)
        close()
    }, Color(0xFFDC2626))
    drawRoundRect(Color(0xFF991B1B), topLeft = Offset(cx - w * 0.12f, baseY - h * 0.46f), size = Size(w * 0.24f, h * 0.28f), cornerRadius = CornerRadius(12f, 12f))
    drawLine(Color.White, Offset(cx - w * 0.16f, baseY - h * 0.08f), Offset(cx + w * 0.16f, baseY - h * 0.54f), strokeWidth = 5f, cap = StrokeCap.Round)
    drawLine(Color(0xFFFDE047), Offset(cx + w * 0.16f, baseY - h * 0.08f), Offset(cx - w * 0.16f, baseY - h * 0.54f), strokeWidth = 5f, cap = StrokeCap.Round)
}

private fun DrawScope.drawGenreAction(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawLine(Color.White, Offset(cx - w * 0.19f, baseY - h * 0.10f), Offset(cx + w * 0.19f, baseY - h * 0.54f), strokeWidth = 6f, cap = StrokeCap.Round)
    drawLine(Color(0xFFFACC15), Offset(cx + w * 0.19f, baseY - h * 0.10f), Offset(cx - w * 0.19f, baseY - h * 0.54f), strokeWidth = 6f, cap = StrokeCap.Round)
    drawOval(Color(0xFF38BDF8), topLeft = Offset(cx - w * 0.26f, baseY - h * 0.42f + bob), size = Size(w * 0.52f, h * 0.18f), style = Stroke(3f))
}

private fun DrawScope.drawGenreShooting(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    val fighter = Offset(cx - w * 0.14f, baseY - h * 0.30f + bob)
    drawTriangle(fighter, w * 0.12f, Color(0xFFE0F2FE))
    drawLine(Color(0xFF38BDF8), fighter, Offset(cx + w * 0.22f, baseY - h * 0.48f), strokeWidth = 4f, cap = StrokeCap.Round)
    drawOval(Color(0xFF7C3AED), topLeft = Offset(cx + w * 0.14f, baseY - h * 0.56f), size = Size(w * 0.18f, h * 0.10f))
}

private fun DrawScope.drawGenreSports(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawRoundRect(Color(0xFFFACC15), topLeft = Offset(cx - w * 0.16f, baseY - h * 0.48f), size = Size(w * 0.18f, h * 0.22f), cornerRadius = CornerRadius(8f, 8f))
    drawRect(Color(0xFFD97706), topLeft = Offset(cx - w * 0.09f, baseY - h * 0.26f), size = Size(w * 0.05f, h * 0.14f))
    drawCircle(Color.White, radius = w * 0.065f, center = Offset(cx + w * 0.16f, baseY - h * 0.26f + bob))
}

private fun DrawScope.drawGenreRpg(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawRoundRect(Color(0xFF92400E), topLeft = Offset(cx - w * 0.18f, baseY - h * 0.26f), size = Size(w * 0.36f, h * 0.18f), cornerRadius = CornerRadius(6f, 6f))
    drawDiamond(Offset(cx, baseY - h * 0.46f + bob), w * 0.11f, Color(0xFF38BDF8))
    drawCircle(Color(0xFFEF4444), radius = w * 0.055f, center = Offset(cx - w * 0.25f, baseY - h * 0.12f))
    drawCircle(Color(0xFF3B82F6), radius = w * 0.055f, center = Offset(cx + w * 0.25f, baseY - h * 0.12f))
}

private fun DrawScope.drawGenreFighting(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawCircle(Color(0xFFEF4444), radius = w * 0.10f, center = Offset(cx - w * 0.15f, baseY - h * 0.32f + bob))
    drawCircle(Color(0xFF3B82F6), radius = w * 0.10f, center = Offset(cx + w * 0.15f, baseY - h * 0.32f - bob))
    drawStarShape(Offset(cx, baseY - h * 0.32f), w * 0.08f, Color(0xFFFACC15))
}

private fun DrawScope.drawGenreStrategy(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawRect(Color(0xFF94A3B8), topLeft = Offset(cx - w * 0.23f, baseY - h * 0.38f), size = Size(w * 0.14f, h * 0.30f))
    drawRoundRect(Color(0xFFFBBF24), topLeft = Offset(cx + w * 0.02f, baseY - h * 0.44f + bob), size = Size(w * 0.14f, h * 0.32f), cornerRadius = CornerRadius(8f, 8f))
}

private fun DrawScope.drawGenreRacing(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    rotate(-12f, pivot = Offset(cx, baseY - h * 0.24f)) {
        drawRoundRect(Color(0xFFEF4444), topLeft = Offset(cx - w * 0.18f, baseY - h * 0.28f + bob), size = Size(w * 0.36f, h * 0.14f), cornerRadius = CornerRadius(7f, 7f))
    }
    drawCircle(Color(0xFF0F172A), radius = w * 0.055f, center = Offset(cx - w * 0.12f, baseY - h * 0.14f))
    drawCircle(Color(0xFF0F172A), radius = w * 0.055f, center = Offset(cx + w * 0.12f, baseY - h * 0.16f))
    drawRect(Color.White, topLeft = Offset(cx + w * 0.24f, baseY - h * 0.56f), size = Size(w * 0.12f, h * 0.10f))
}

private fun DrawScope.drawGenrePuzzle(cx: Float, baseY: Float, w: Float, h: Float, phase: Float, bob: Float) {
    drawCircle(Color(0xFFF59E0B), radius = w * 0.09f, center = Offset(cx - w * 0.18f, baseY - h * 0.12f))
    drawCircle(Color(0xFF38BDF8), radius = w * 0.075f, center = Offset(cx + w * 0.18f, baseY - h * 0.12f))
    drawRoundRect(Color(0xFFFACC15), topLeft = Offset(cx - w * 0.14f, baseY - h * 0.50f + bob), size = Size(w * 0.12f, h * 0.11f), cornerRadius = CornerRadius(4f, 4f))
    drawRoundRect(Color(0xFF38BDF8), topLeft = Offset(cx, baseY - h * 0.50f + bob), size = Size(w * 0.12f, h * 0.11f), cornerRadius = CornerRadius(4f, 4f))
    drawRoundRect(Color(0xFF34D399), topLeft = Offset(cx, baseY - h * 0.37f + bob), size = Size(w * 0.12f, h * 0.11f), cornerRadius = CornerRadius(4f, 4f))
}

private fun DrawScope.drawPublisherMonument(
    theme: DioramaTheme,
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    phase: Float,
    bob: Float,
    accent: Color,
) {
    // Central Sculpted 3D Slab Crest + Iconic Companion Props on Base
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - w * 0.32f, baseY - h * 0.48f + bob),
        size = Size(w * 0.64f, h * 0.24f),
        cornerRadius = CornerRadius(14f, 14f),
    )
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(cx - w * 0.32f, baseY - h * 0.48f + bob),
        size = Size(w * 0.64f, h * 0.24f),
        cornerRadius = CornerRadius(14f, 14f),
        style = Stroke(width = 2.6f),
    )
    when (theme) {
        DioramaTheme.PUB_NINTENDO -> {
            drawRect(Color(0xFFFEF3C7), topLeft = Offset(cx - w * 0.24f, baseY - h * 0.16f), size = Size(w * 0.22f, h * 0.11f))
            drawStarShape(Offset(cx + w * 0.22f, baseY - h * 0.52f), w * 0.08f, Color(0xFFFACC15))
        }
        DioramaTheme.PUB_SEGA -> {
            drawCircle(Color(0xFFFACC15), radius = w * 0.06f, center = Offset(cx - w * 0.18f, baseY - h * 0.11f), style = Stroke(3.2f))
            drawCircle(Color(0xFFFDE047), radius = w * 0.06f, center = Offset(cx - w * 0.05f, baseY - h * 0.13f), style = Stroke(3.2f))
            drawDiamond(Offset(cx + w * 0.18f, baseY - h * 0.12f), w * 0.07f, Color(0xFF10B981))
        }
        else -> {
            drawCircle(Color(0xFF38BDF8), radius = w * 0.07f, center = Offset(cx - w * 0.18f, baseY - h * 0.11f))
            drawCircle(Color(0xFFFACC15), radius = w * 0.06f, center = Offset(cx + w * 0.18f, baseY - h * 0.11f))
        }
    }
}

/** Draws Collector's 3D Box Case & Open-Box Diorama: 3D Box Spine + Glossy Cover + Manual Booklet + Floating Cartridge with Gold Pins. */
@Composable
fun CollectorOpenBoxArtwork(
    game: RetroGame,
    isOpen: Boolean,
    animPhase: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.48f
        val cy = h * 0.52f
        val boxColor = Color(game.boxColorHex)
        val cartColor = Color(game.cartColorHex)
        val accentColor = Color(game.accentColorHex)

        if (!isOpen) {
            // Closed 3D Box Case on Display Shelf
            val boxW = w * 0.68f
            val boxH = h * 0.78f
            val spineW = boxW * 0.16f
            val coverW = boxW - spineW
            val left = cx - boxW * 0.50f
            val top = cy - boxH * 0.50f

            // 1. Soft Floor Contact Shadow
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x77000000), Color.Transparent),
                    center = Offset(cx + boxW * 0.04f, top + boxH + h * 0.04f),
                    radius = boxW * 0.58f,
                ),
                topLeft = Offset(left - boxW * 0.06f, top + boxH - h * 0.02f),
                size = Size(boxW * 1.15f, h * 0.16f),
            )

            // 2. 3D Box Spine (盒脊) - Left angled edge showing physical thickness
            drawRoundRect(
                color = boxColor.copy(alpha = 0.70f),
                topLeft = Offset(left, top),
                size = Size(spineW, boxH),
                cornerRadius = CornerRadius(8f, 8f),
            )
            drawRect(
                color = Color(0x44000000),
                topLeft = Offset(left, top),
                size = Size(spineW, boxH),
            )
            // Spine vertical platform pill
            val spinePlatformColor = when (game.platform) {
                PlatformType.GBA -> Color(0xFF6366F1)
                PlatformType.FC -> Color(0xFFDC2626)
                PlatformType.SFC -> Color(0xFF8B5CF6)
                PlatformType.MD -> Color(0xFF1E293B)
                PlatformType.PS1 -> Color(0xFF64748B)
                PlatformType.N64 -> Color(0xFF475569)
                PlatformType.GB, PlatformType.GBC -> Color(0xFF7C3AED)
                else -> Color(0xFF334155)
            }
            drawRoundRect(
                color = spinePlatformColor,
                topLeft = Offset(left + spineW * 0.22f, top + boxH * 0.08f),
                size = Size(spineW * 0.56f, boxH * 0.24f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            // Vertical barcode / Nintendo seal block on spine
            drawRect(
                color = Color(0x33FFFFFF),
                topLeft = Offset(left + spineW * 0.25f, top + boxH * 0.76f),
                size = Size(spineW * 0.50f, boxH * 0.14f),
            )

            // Crease Shadow & Fold Line between spine and front cover
            drawLine(
                color = Color(0x66000000),
                start = Offset(left + spineW, top),
                end = Offset(left + spineW, top + boxH),
                strokeWidth = 2.0f,
            )
            drawLine(
                color = Color(0x44FFFFFF),
                start = Offset(left + spineW + 1.2f, top),
                end = Offset(left + spineW + 1.2f, top + boxH),
                strokeWidth = 1.0f,
            )

            // 3. Front Box Cover (盒面)
            val coverLeft = left + spineW
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        boxColor,
                        boxColor.copy(alpha = 0.90f),
                        Color(0xFF0F172A).copy(alpha = 0.85f),
                    ),
                    startY = top,
                    endY = top + boxH,
                ),
                topLeft = Offset(coverLeft, top),
                size = Size(coverW, boxH),
                cornerRadius = CornerRadius(8f, 8f),
            )
            // Fine border frame
            drawRoundRect(
                color = Color(0x38FFFFFF),
                topLeft = Offset(coverLeft, top),
                size = Size(coverW, boxH),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 1.2f),
            )

            // Top Title Header Bar on cover
            drawRoundRect(
                color = Color(0x40000000),
                topLeft = Offset(coverLeft + coverW * 0.08f, top + boxH * 0.06f),
                size = Size(coverW * 0.84f, boxH * 0.16f),
                cornerRadius = CornerRadius(5f, 5f),
            )
            drawRoundRect(
                color = accentColor.copy(alpha = 0.85f),
                topLeft = Offset(coverLeft + coverW * 0.12f, top + boxH * 0.09f),
                size = Size(coverW * 0.76f, boxH * 0.04f),
                cornerRadius = CornerRadius(3f, 3f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.75f),
                topLeft = Offset(coverLeft + coverW * 0.20f, top + boxH * 0.14f),
                size = Size(coverW * 0.60f, boxH * 0.035f),
                cornerRadius = CornerRadius(2f, 2f),
            )

            // Central Emblem Art based on game theme
            val emblemCenter = Offset(coverLeft + coverW * 0.50f, top + boxH * 0.50f)
            drawCircle(
                color = Color(0x33000000),
                radius = coverW * 0.28f,
                center = emblemCenter,
            )
            drawBoxCenterEmblem(game, emblemCenter, coverW * 0.44f, accentColor)

            // Bottom Platform Banner Bar ("GAME BOY ADVANCE" / "NINTENDO", etc.)
            drawRoundRect(
                color = Color(0x60000000),
                topLeft = Offset(coverLeft + coverW * 0.08f, top + boxH * 0.78f),
                size = Size(coverW * 0.84f, boxH * 0.14f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = spinePlatformColor.copy(alpha = 0.80f),
                topLeft = Offset(coverLeft + coverW * 0.14f, top + boxH * 0.82f),
                size = Size(coverW * 0.72f, boxH * 0.05f),
                cornerRadius = CornerRadius(2f, 2f),
            )

            // 4. Glossy Specular Sheen (光泽扫光) across the box
            val sheenPath = Path().apply {
                moveTo(coverLeft, top + boxH * 0.40f)
                lineTo(coverLeft + coverW * 0.55f, top)
                lineTo(coverLeft + coverW * 0.82f, top)
                lineTo(coverLeft, top + boxH * 0.68f)
                close()
            }
            drawPath(
                path = sheenPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0x38FFFFFF),
                        Color(0x18FFFFFF),
                        Color.Transparent,
                    ),
                    start = Offset(coverLeft, top + boxH * 0.40f),
                    end = Offset(coverLeft + coverW, top),
                ),
            )
        } else {
            // Selected Collector Open-Box: Elevated Open Shell + Slanted Booklet + Floating Cartridge
            val bob = sin(animPhase * 2.8f * PI.toFloat()) * (h * 0.025f)
            val boxW = w * 0.64f
            val boxH = h * 0.60f
            val left = cx - boxW * 0.50f
            val top = cy - boxH * 0.18f

            // 1. Soft Floor Shadow beneath the entire open set
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x88000000), Color.Transparent),
                    center = Offset(cx + boxW * 0.08f, top + boxH + h * 0.04f),
                    radius = boxW * 0.65f,
                ),
                topLeft = Offset(left - boxW * 0.08f, top + boxH - h * 0.02f),
                size = Size(boxW * 1.30f, h * 0.18f),
            )

            // 2. Open Hinged Box Lid (perspective slant in background)
            val lidPath = Path().apply {
                moveTo(left - boxW * 0.06f, top - boxH * 0.18f)
                lineTo(left + boxW * 0.82f, top - boxH * 0.32f)
                lineTo(left + boxW * 0.94f, top - boxH * 0.14f)
                lineTo(left + boxW * 0.04f, top)
                close()
            }
            drawPath(
                path = lidPath,
                brush = Brush.verticalGradient(
                    colors = listOf(boxColor.copy(alpha = 0.85f), boxColor.copy(alpha = 0.55f)),
                    startY = top - boxH * 0.32f,
                    endY = top,
                ),
            )
            drawPath(lidPath, Color(0x33FFFFFF), style = Stroke(width = 1.0f))

            // 3. Unfolded Instruction Manual Booklet (peeking out to the right)
            rotate(12f, pivot = Offset(cx + boxW * 0.48f, top + boxH * 0.45f)) {
                // Multi-page stack shadow
                drawRoundRect(
                    color = Color(0x55000000),
                    topLeft = Offset(cx + boxW * 0.22f, top + boxH * 0.06f),
                    size = Size(boxW * 0.38f, boxH * 0.68f),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                // Vintage Creamy Pages Stack
                drawRoundRect(
                    color = Color(0xFFFEF9C3),
                    topLeft = Offset(cx + boxW * 0.20f, top + boxH * 0.04f),
                    size = Size(boxW * 0.38f, boxH * 0.68f),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                // Red/Navy Manual Header Strip
                drawRoundRect(
                    color = Color(0xFF991B1B),
                    topLeft = Offset(cx + boxW * 0.23f, top + boxH * 0.08f),
                    size = Size(boxW * 0.32f, boxH * 0.18f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
                // "MANUAL" text representation lines
                drawRoundRect(
                    color = Color(0xFFFDE047),
                    topLeft = Offset(cx + boxW * 0.26f, top + boxH * 0.12f),
                    size = Size(boxW * 0.26f, boxH * 0.04f),
                    cornerRadius = CornerRadius(2f, 2f),
                )
                for (line in 0..2) {
                    drawRect(
                        color = Color(0xFF94A3B8),
                        topLeft = Offset(cx + boxW * 0.24f, top + boxH * (0.34f + line * 0.09f)),
                        size = Size(boxW * (0.30f - line * 0.05f), boxH * 0.035f),
                    )
                }
            }

            // 4. Lower Box Shell & Clear Moulded Plastic Tray
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        boxColor.copy(alpha = 0.95f),
                        Color(0xFF0F172A),
                    ),
                    startY = top,
                    endY = top + boxH,
                ),
                topLeft = Offset(left, top),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(10f, 10f),
            )
            drawRoundRect(
                color = Color(0x44FFFFFF),
                topLeft = Offset(left, top),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(10f, 10f),
                style = Stroke(width = 1.4f),
            )
            // Clear plastic tray cavity
            drawRoundRect(
                color = Color(0x24FFFFFF),
                topLeft = Offset(left + boxW * 0.10f, top + boxH * 0.08f),
                size = Size(boxW * 0.80f, boxH * 0.32f),
                cornerRadius = CornerRadius(6f, 6f),
            )
            drawRoundRect(
                color = Color(0x44FFFFFF),
                topLeft = Offset(left + boxW * 0.10f, top + boxH * 0.08f),
                size = Size(boxW * 0.80f, boxH * 0.32f),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(width = 1.0f),
            )

            // Front cover label in lower half of open shell
            drawCircle(
                color = accentColor.copy(alpha = 0.90f),
                radius = boxW * 0.14f,
                center = Offset(cx, top + boxH * 0.65f),
            )
            drawBoxCenterEmblem(game, Offset(cx, top + boxH * 0.65f), boxW * 0.22f, Color.White)

            // 5. Emerging Cartridge / Disc Floating Above the Tray
            val floatCenter = Offset(cx, top - boxH * 0.16f + bob)
            // Radiant back aura beneath floating cartridge
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.45f),
                        Color.Transparent,
                    ),
                    center = floatCenter,
                    radius = boxW * 0.50f,
                ),
                radius = boxW * 0.50f,
                center = floatCenter,
            )

            drawFloatingMediaCollector(game, floatCenter, boxW * 0.72f, cartColor, accentColor)
        }
    }
}

/** Draws platform-specific floating media (Cartridge with Gold Pins or Iridescent CD-ROM). */
private fun DrawScope.drawFloatingMediaCollector(
    game: RetroGame,
    center: Offset,
    cartW: Float,
    cartColor: Color,
    accentColor: Color,
) {
    if (game.platform == PlatformType.PS1) {
        // PlayStation Optical CD-ROM Disc
        val discRadius = cartW * 0.42f
        // Holographic rainbow sweep gradient on disc surface
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color(0xFFCBD5E1),
                    Color(0xFF93C5FD),
                    Color(0xFFC084FC),
                    Color(0xFFFDE047),
                    Color(0xFF86EFAC),
                    Color(0xFFCBD5E1),
                ),
                center = center,
            ),
            radius = discRadius,
            center = center,
        )
        // Center clear hub + spindle hole
        drawCircle(Color(0xFF0F172A).copy(alpha = 0.55f), radius = discRadius * 0.32f, center = center)
        drawCircle(Color(0xFF0F172A), radius = discRadius * 0.16f, center = center)
        drawCircle(Color.White.copy(alpha = 0.8f), radius = discRadius, center = center, style = Stroke(1.2f))
    } else {
        // Cartridge with Golden Connector Pins
        val cartH = cartW * 0.65f
        val left = center.x - cartW * 0.50f
        val top = center.y - cartH * 0.50f

        // Cartridge Body
        drawRoundRect(
            color = cartColor,
            topLeft = Offset(left, top),
            size = Size(cartW, cartH),
            cornerRadius = CornerRadius(8f, 8f),
        )
        drawRoundRect(
            color = Color(0x40FFFFFF),
            topLeft = Offset(left, top),
            size = Size(cartW, cartH),
            cornerRadius = CornerRadius(8f, 8f),
            style = Stroke(width = 1.2f),
        )
        // Top finger-grip indentation
        drawRoundRect(
            color = Color(0x33000000),
            topLeft = Offset(left + cartW * 0.15f, top + cartH * 0.06f),
            size = Size(cartW * 0.70f, cartH * 0.12f),
            cornerRadius = CornerRadius(3f, 3f),
        )
        // Label Sticker
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(accentColor, accentColor.copy(alpha = 0.75f), Color(0xFF0F172A)),
                startY = top + cartH * 0.22f,
                endY = top + cartH * 0.82f,
            ),
            topLeft = Offset(left + cartW * 0.12f, top + cartH * 0.22f),
            size = Size(cartW * 0.76f, cartH * 0.60f),
            cornerRadius = CornerRadius(5f, 5f),
        )
        // Mini game emblem on label
        drawBoxCenterEmblem(game, Offset(center.x, top + cartH * 0.52f), cartW * 0.30f, Color.White)

        // Brilliant Metallic Gold Connector Pins at Bottom (金手指)
        val pinY = top + cartH
        drawRect(
            color = Color(0xFF1E293B),
            topLeft = Offset(left + cartW * 0.14f, pinY),
            size = Size(cartW * 0.72f, cartH * 0.11f),
        )
        val pinCount = 10
        val pinWidth = (cartW * 0.64f) / (pinCount * 1.5f)
        val pinStart = left + cartW * 0.18f
        for (p in 0 until pinCount) {
            val px = pinStart + p * pinWidth * 1.5f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFEF08A), Color(0xFFF59E0B)),
                    startY = pinY,
                    endY = pinY + cartH * 0.10f,
                ),
                topLeft = Offset(px, pinY + 1.5f),
                size = Size(pinWidth, cartH * 0.09f),
                cornerRadius = CornerRadius(1f, 1f),
            )
        }
    }
}

/** Draws iconic central emblem on box front cover based on game series/genre. */
private fun DrawScope.drawBoxCenterEmblem(
    game: RetroGame,
    c: Offset,
    size: Float,
    color: Color,
) {
    val s = size * 0.5f
    when {
        game.seriesId.contains("zelda", ignoreCase = true) -> {
            // Golden Triforce
            drawTriangle(Offset(c.x, c.y - s * 0.45f), s * 0.50f, color)
            drawTriangle(Offset(c.x - s * 0.45f, c.y + s * 0.42f), s * 0.50f, color)
            drawTriangle(Offset(c.x + s * 0.45f, c.y + s * 0.42f), s * 0.50f, color)
        }
        game.seriesId.contains("castlevania", ignoreCase = true) -> {
            // Gothic Red Crest & Bat Wings
            drawCircle(Color(0xFFDC2626), radius = s * 0.45f, center = c)
            drawRect(Color.White, topLeft = Offset(c.x - s * 0.12f, c.y - s * 0.60f), size = Size(s * 0.24f, s * 1.20f))
            drawRect(Color.White, topLeft = Offset(c.x - s * 0.50f, c.y - s * 0.25f), size = Size(s * 1.00f, s * 0.24f))
        }
        game.seriesId.contains("pokemon", ignoreCase = true) -> {
            // Emerald / Ruby Gemstone
            drawDiamond(c, s * 0.75f, color)
            drawDiamond(c, s * 0.40f, Color.White)
        }
        game.seriesId.contains("golden", ignoreCase = true) || game.seriesId.contains("sun", ignoreCase = true) -> {
            // Golden Sun with Rays
            drawCircle(color, radius = s * 0.38f, center = c)
            for (i in 0 until 8) {
                val angle = i * PI.toFloat() / 4f
                val rx = c.x + cos(angle) * s * 0.65f
                val ry = c.y + sin(angle) * s * 0.65f
                drawCircle(color, radius = s * 0.10f, center = Offset(rx, ry))
            }
        }
        game.seriesId.contains("megaman", ignoreCase = true) -> {
            // Mega Buster & Z Emblem
            drawCircle(color, radius = s * 0.50f, center = c)
            drawRect(Color.White, topLeft = Offset(c.x - s * 0.25f, c.y - s * 0.35f), size = Size(s * 0.50f, s * 0.15f))
            drawLine(Color.White, Offset(c.x + s * 0.25f, c.y - s * 0.35f), Offset(c.x - s * 0.25f, c.y + s * 0.35f), strokeWidth = s * 0.18f)
            drawRect(Color.White, topLeft = Offset(c.x - s * 0.25f, c.y + s * 0.20f), size = Size(s * 0.50f, s * 0.15f))
        }
        game.seriesId.contains("fire", ignoreCase = true) || game.seriesId.contains("emblem", ignoreCase = true) -> {
            // Crossed Falchions / Heraldic Cross
            drawLine(color, Offset(c.x - s * 0.55f, c.y - s * 0.55f), Offset(c.x + s * 0.55f, c.y + s * 0.55f), strokeWidth = s * 0.18f, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x + s * 0.55f, c.y - s * 0.55f), Offset(c.x - s * 0.55f, c.y + s * 0.55f), strokeWidth = s * 0.18f, cap = StrokeCap.Round)
            drawDiamond(c, s * 0.28f, Color(0xFFFDE047))
        }
        game.seriesId.contains("harvest", ignoreCase = true) -> {
            // Golden Sprout / Farm Barn
            drawRoundRect(color, topLeft = Offset(c.x - s * 0.40f, c.y - s * 0.15f), size = Size(s * 0.80f, s * 0.65f), cornerRadius = CornerRadius(4f, 4f))
            drawTriangle(Offset(c.x, c.y - s * 0.55f), s * 0.52f, color)
        }
        game.seriesId.contains("fantasy", ignoreCase = true) || game.genreId.contains("rpg", ignoreCase = true) -> {
            // Final Fantasy Crystal Diamond
            drawDiamond(c, s * 0.70f, color)
            drawCircle(Color.White, radius = s * 0.20f, center = c)
        }
        game.genreId.contains("racing", ignoreCase = true) -> {
            // Racing Checkered / Speed Chevron
            drawRoundRect(color, topLeft = Offset(c.x - s * 0.55f, c.y - s * 0.25f), size = Size(s * 1.10f, s * 0.50f), cornerRadius = CornerRadius(6f, 6f))
            drawLine(Color.White, Offset(c.x - s * 0.55f, c.y), Offset(c.x + s * 0.55f, c.y), strokeWidth = s * 0.14f)
        }
        else -> {
            // Radiant Star / Crown Trophy
            drawStarShape(c, s * 0.65f, color)
        }
    }
}

/**
 * Spatial Easter Eggs Overlay for Shared (40-60cm depth illusion over panel borders) and Full modes.
 * Never consumes pointer events so menus and cartridges remain 100% clickable beneath.
 */
@Composable
fun SpatialEasterEggsOverlay(
    eggType: EasterEggType?,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    if (eggType == null) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        when (eggType) {
            EasterEggType.FIGHTER_SQUADRON -> {
                val fx = w * (0.04f + progress * 0.92f)
                val fy = h * (0.14f - sin(progress * PI.toFloat()) * 0.06f)
                drawLine(Color(0xFF38BDF8).copy(alpha = 0.45f), Offset(fx - 120f, fy + 16f), Offset(fx, fy), strokeWidth = 10f, cap = StrokeCap.Round)
                drawTriangle(Offset(fx, fy), 22f, Color.White)
                drawCircle(Color(0xFFF97316), radius = 7f, center = Offset(fx - 28f, fy - 20f))
                drawCircle(Color(0xFFF97316), radius = 7f, center = Offset(fx - 32f, fy + 20f))
                drawLine(Color(0xFFFACC15), Offset(fx + 18f, fy), Offset((fx + 190f).coerceAtMost(w * 0.92f), fy), strokeWidth = 5f, cap = StrokeCap.Round)
                // Mini UFO target ahead
                val ufoX = (fx + 210f).coerceAtMost(w * 0.90f)
                drawOval(Color(0xFF7C3AED), topLeft = Offset(ufoX - 24f, fy - 12f), size = Size(48f, 22f))
                drawArc(Color(0xFF34D399), 180f, 180f, true, topLeft = Offset(ufoX - 12f, fy - 20f), size = Size(24f, 18f))
            }
            EasterEggType.MARIO_QUESTION_COIN -> {
                val bx = w * 0.84f
                val by = h * 0.16f - abs(sin(progress * 4f * PI.toFloat())) * 18f
                drawRoundRect(Color(0xFFD97706), topLeft = Offset(bx - 24f, by - 24f), size = Size(48f, 48f), cornerRadius = CornerRadius(9f, 9f))
                // Fountain of coins & star
                for (i in 0..3) {
                    val t = (progress * 1.4f - i * 0.15f).coerceIn(0f, 1f)
                    val cx = bx + (i - 1.5f) * 58f * t
                    val cy = by - sin(t * PI.toFloat()) * 110f + t * 80f
                    drawOval(Color(0xFFFACC15), topLeft = Offset(cx - 10f, cy - 14f), size = Size(20f, 28f))
                }
                drawStarShape(Offset(bx - 90f * progress, by - 60f * sin(progress * PI.toFloat())), 18f, Color(0xFFFDE047))
            }
            EasterEggType.PACMAN_CHASE -> {
                val px = w * (0.08f + progress * 0.84f)
                val py = h * 0.90f
                val mouth = 26f * abs(sin(progress * 18f * PI.toFloat())) + 6f
                drawArc(Color(0xFFFACC15), mouth, 360f - mouth * 2f, true, topLeft = Offset(px - 24f, py - 24f), size = Size(48f, 48f))
                // Pellets & Ghosts ahead
                for (i in 1..4) {
                    val pelletX = px + i * 38f
                    if (pelletX < w * 0.94f) {
                        drawCircle(Color(0xFFFEF08A), radius = 5f, center = Offset(pelletX, py))
                    }
                }
                drawCircle(Color(0xFF38BDF8), radius = 16f, center = Offset((px + 175f).coerceAtMost(w * 0.94f), py))
                drawCircle(Color(0xFFEC4899), radius = 16f, center = Offset((px + 225f).coerceAtMost(w * 0.96f), py))
            }
        }
    }
}

private fun DrawScope.drawStarShape(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val angle = -PI / 2.0 + i * PI / 5.0
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawDiamond(center: Offset, radius: Float, color: Color) {
    val p = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.72f, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.72f, center.y)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawTriangle(center: Offset, radius: Float, color: Color) {
    val p = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.9f, center.y + radius * 0.7f)
        lineTo(center.x - radius * 0.9f, center.y + radius * 0.7f)
        close()
    }
    drawPath(p, color)
}

fun platformIntroductionText(platform: PlatformType): String = when (platform) {
    PlatformType.ALL -> "ALL PLATFORMS · 1750+ 经典藏品全集"
    PlatformType.FC -> "1983 · 8-bit · 6191万台 · 现代手柄与十字键鼻祖"
    PlatformType.GB -> "1989 · 8-bit · 1.18亿台 · 掌上长青树与方块传奇"
    PlatformType.GBA -> "2001 · 32-bit · 8151万台 · 掌机黄金世代与2D点阵巅峰"
    PlatformType.SFC -> "1990 · 16-bit · 4910万台 · Mode 7 伪3D与经典RPG殿堂"
    PlatformType.MD -> "1988 · 16-bit · 3075万台 · 索尼克极速狂飙街机王"
    PlatformType.PS1 -> "1994 · 32-bit · 1.02亿台 · 3D多边形革命与CD容量爆发"
    PlatformType.N64 -> "1996 · 64-bit · 3293万台 · 3D类比摇杆与全景探索先驱"
    PlatformType.GBC -> "1998 · 8-bit · 彩色液晶突破与炫彩掌机潮"
    PlatformType.ARCADE -> "1986 · 街机框体 · 投币启动的街头热血争霸"
}

/** Standalone hero 3D-shaded console artwork for 2D Planar Stage and Showcase bays. */
@Composable
fun ConsoleShowcaseArtwork(
    platform: PlatformType,
    animPhase: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hdPreview = remember(platform) {
        DioramaPreviewBitmapCache.loadAssetBitmap(context, "console_previews/${platform.name.lowercase()}.png")
    }
    if (hdPreview != null) {
        val bobPx = sin(animPhase * 2f * PI.toFloat()) * 7f
        Image(
            bitmap = hdPreview,
            contentDescription = platform.displayName,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer { translationY = bobPx },
        )
        return
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val bob = sin(animPhase * 2f * PI.toFloat()) * (size.height * 0.025f)
        val c = Offset(size.width * 0.5f, size.height * 0.52f + bob)
        drawConsoleShowcaseArtwork(platform, c, size.minDimension * 0.85f)
    }
}

/** Draws realistic 3D isometric physical consoles on the display pedestal. */
fun DrawScope.drawConsoleShowcaseArtwork(
    platform: PlatformType,
    c: Offset,
    unit: Float,
) {
    val s = unit * 0.42f
    when (platform) {
        PlatformType.FC -> {
            drawRoundRect(Color(0xFFE2E8F0), Offset(c.x - s * 1.05f, c.y - s * 0.38f), Size(s * 2.1f, s * 0.95f), CornerRadius(8f, 8f))
            drawRoundRect(Color(0xFFF8FAFC), Offset(c.x - s * 1.05f, c.y - s * 0.46f), Size(s * 2.1f, s * 0.85f), CornerRadius(8f, 8f))
            drawRoundRect(Color(0xFF991B1B), Offset(c.x - s * 0.88f, c.y - s * 0.35f), Size(s * 1.76f, s * 0.50f), CornerRadius(5f, 5f))
            drawRect(Color(0xFF1E293B), Offset(c.x - s * 0.46f, c.y - s * 0.25f), Size(s * 0.92f, s * 0.16f))
            drawRect(Color(0xFFFACC15), Offset(c.x - s * 0.38f, c.y - s * 0.20f), Size(s * 0.76f, s * 0.04f))
            drawRect(Color(0xFFB91C1C), Offset(c.x - s * 0.78f, c.y + s * 0.18f), Size(s * 0.32f, s * 0.10f))
            drawRect(Color(0xFFB91C1C), Offset(c.x + s * 0.46f, c.y + s * 0.18f), Size(s * 0.32f, s * 0.10f))
            drawRoundRect(Color(0xFF7F1D1D), Offset(c.x - s * 0.95f, c.y + s * 0.52f), Size(s * 0.84f, s * 0.30f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFFFACC15), Offset(c.x - s * 0.87f, c.y + s * 0.56f), Size(s * 0.68f, s * 0.20f), CornerRadius(2f, 2f))
            drawRoundRect(Color(0xFF7F1D1D), Offset(c.x + s * 0.11f, c.y + s * 0.52f), Size(s * 0.84f, s * 0.30f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFFFACC15), Offset(c.x + s * 0.19f, c.y + s * 0.56f), Size(s * 0.68f, s * 0.20f), CornerRadius(2f, 2f))
        }
        PlatformType.GB -> {
            drawRoundRect(Color(0xFFA8A29E), Offset(c.x - s * 0.54f, c.y - s * 0.90f), Size(s * 1.20f, s * 1.76f), CornerRadius(10f, 10f))
            drawRoundRect(Color(0xFFE7E5E4), Offset(c.x - s * 0.60f, c.y - s * 0.94f), Size(s * 1.16f, s * 1.74f), CornerRadius(10f, 10f))
            drawRoundRect(Color(0xFF475569), Offset(c.x - s * 0.46f, c.y - s * 0.80f), Size(s * 0.88f, s * 0.74f), CornerRadius(6f, 6f))
            drawRect(Color(0xFFBE185D), Offset(c.x - s * 0.46f, c.y - s * 0.80f), Size(s * 0.88f, 3f))
            drawRect(Color(0xFF0284C7), Offset(c.x - s * 0.46f, c.y - s * 0.78f), Size(s * 0.88f, 2f))
            drawRect(Color(0xFF84A93C), Offset(c.x - s * 0.35f, c.y - s * 0.70f), Size(s * 0.66f, s * 0.54f))
            drawCircle(Color(0xFFEF4444), radius = 3f, center = Offset(c.x - s * 0.40f, c.y - s * 0.48f))
            drawRect(Color(0xFF1E293B), Offset(c.x - s * 0.38f, c.y + s * 0.16f), Size(s * 0.28f, s * 0.10f))
            drawRect(Color(0xFF1E293B), Offset(c.x - s * 0.29f, c.y + s * 0.07f), Size(s * 0.10f, s * 0.28f))
            drawCircle(Color(0xFF881337), radius = s * 0.09f, center = Offset(c.x + s * 0.32f, c.y + s * 0.16f))
            drawCircle(Color(0xFF881337), radius = s * 0.09f, center = Offset(c.x + s * 0.16f, c.y + s * 0.26f))
            drawLine(Color(0xFF64748B), Offset(c.x - s * 0.16f, c.y + s * 0.54f), Offset(c.x - s * 0.06f, c.y + s * 0.50f), strokeWidth = 4f)
            drawLine(Color(0xFF64748B), Offset(c.x + s * 0.02f, c.y + s * 0.54f), Offset(c.x + s * 0.12f, c.y + s * 0.50f), strokeWidth = 4f)
        }
        PlatformType.GBA -> {
            drawRoundRect(Color(0xFFCBD5E1), Offset(c.x - s * 1.10f, c.y - s * 0.60f), Size(s * 0.40f, s * 0.18f), CornerRadius(6f, 6f))
            drawRoundRect(Color(0xFFCBD5E1), Offset(c.x + s * 0.70f, c.y - s * 0.60f), Size(s * 0.40f, s * 0.18f), CornerRadius(6f, 6f))
            drawRoundRect(Color(0xFF3730A3), Offset(c.x - s * 1.12f, c.y - s * 0.50f), Size(s * 2.24f, s * 1.18f), CornerRadius(26f, 26f))
            drawRoundRect(Color(0xFF4F46E5), Offset(c.x - s * 1.12f, c.y - s * 0.56f), Size(s * 2.24f, s * 1.14f), CornerRadius(26f, 26f))
            drawRoundRect(Color(0xFF1E1B4B), Offset(c.x - s * 0.58f, c.y - s * 0.42f), Size(s * 1.16f, s * 0.84f), CornerRadius(8f, 8f))
            drawRect(Color(0xFF38BDF8), Offset(c.x - s * 0.48f, c.y - s * 0.32f), Size(s * 0.96f, s * 0.64f))
            drawLine(Color(0x77FFFFFF), Offset(c.x - s * 0.42f, c.y + s * 0.24f), Offset(c.x + s * 0.28f, c.y - s * 0.28f), strokeWidth = 3f)
            drawCircle(Color(0xFF94A3B8), radius = s * 0.13f, center = Offset(c.x - s * 0.82f, c.y - s * 0.04f))
            drawCircle(Color(0xFFCBD5E1), radius = s * 0.085f, center = Offset(c.x + s * 0.88f, c.y - s * 0.10f))
            drawCircle(Color(0xFFCBD5E1), radius = s * 0.085f, center = Offset(c.x + s * 0.72f, c.y + s * 0.04f))
        }
        PlatformType.SFC -> {
            drawRoundRect(Color(0xFF94A3B8), Offset(c.x - s * 1.05f, c.y - s * 0.44f), Size(s * 2.1f, s * 1.06f), CornerRadius(12f, 12f))
            drawRoundRect(Color(0xFFE2E8F0), Offset(c.x - s * 1.05f, c.y - s * 0.50f), Size(s * 2.1f, s * 1.02f), CornerRadius(12f, 12f))
            drawRoundRect(Color(0xFFCBD5E1), Offset(c.x - s * 0.80f, c.y - s * 0.38f), Size(s * 1.60f, s * 0.62f), CornerRadius(8f, 8f))
            drawRect(Color(0xFF334155), Offset(c.x - s * 0.50f, c.y - s * 0.22f), Size(s * 1.00f, s * 0.18f))
            drawRoundRect(Color(0xFF7C3AED), Offset(c.x - s * 0.90f, c.y + s * 0.08f), Size(s * 0.24f, s * 0.12f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFF64748B), Offset(c.x + s * 0.66f, c.y + s * 0.08f), Size(s * 0.24f, s * 0.12f), CornerRadius(3f, 3f))
            val badgeCols = listOf(Color(0xFFEF4444), Color(0xFFFACC15), Color(0xFF3B82F6), Color(0xFF22C55E))
            badgeCols.forEachIndexed { idx, col ->
                drawCircle(col, radius = s * 0.055f, center = Offset(c.x - s * 0.24f + idx * s * 0.16f, c.y + s * 0.38f))
            }
        }
        PlatformType.MD -> {
            drawRoundRect(Color(0xFF09090B), Offset(c.x - s * 1.08f, c.y - s * 0.42f), Size(s * 2.16f, s * 1.04f), CornerRadius(10f, 10f))
            drawRoundRect(Color(0xFF18181B), Offset(c.x - s * 1.08f, c.y - s * 0.48f), Size(s * 2.16f, s * 1.00f), CornerRadius(10f, 10f))
            drawCircle(Color(0xFF27272A), radius = s * 0.48f, center = Offset(c.x + s * 0.18f, c.y + s * 0.02f))
            drawCircle(Color(0xFFD4AF37), radius = s * 0.48f, center = Offset(c.x + s * 0.18f, c.y + s * 0.02f), style = Stroke(width = 2.5f))
            drawCircle(Color(0xFF09090B), radius = s * 0.36f, center = Offset(c.x + s * 0.18f, c.y + s * 0.02f))
            drawRect(Color(0xFFDC2626), Offset(c.x - s * 0.86f, c.y - s * 0.24f), Size(s * 0.48f, s * 0.10f))
            drawCircle(Color.White, radius = s * 0.04f, center = Offset(c.x - s * 0.62f, c.y - s * 0.19f))
        }
        PlatformType.PS1 -> {
            drawRoundRect(Color(0xFF94A3B8), Offset(c.x - s * 1.02f, c.y - s * 0.44f), Size(s * 2.04f, s * 1.06f), CornerRadius(10f, 10f))
            drawRoundRect(Color(0xFFCBD5E1), Offset(c.x - s * 1.02f, c.y - s * 0.50f), Size(s * 2.04f, s * 1.02f), CornerRadius(10f, 10f))
            drawCircle(Color(0xFFE2E8F0), radius = s * 0.48f, center = Offset(c.x, c.y - s * 0.02f))
            drawCircle(Color(0xFF64748B), radius = s * 0.48f, center = Offset(c.x, c.y - s * 0.02f), style = Stroke(width = 1.8f))
            drawCircle(Color(0xFF94A3B8), radius = s * 0.18f, center = Offset(c.x, c.y - s * 0.02f))
            drawCircle(Color(0xFF475569), radius = s * 0.11f, center = Offset(c.x - s * 0.74f, c.y + s * 0.26f))
            drawCircle(Color(0xFF475569), radius = s * 0.11f, center = Offset(c.x + s * 0.74f, c.y + s * 0.26f))
        }
        PlatformType.N64 -> {
            drawRoundRect(Color(0xFF0F172A), Offset(c.x - s * 1.05f, c.y - s * 0.38f), Size(s * 2.1f, s * 0.98f), CornerRadius(18f, 18f))
            drawRoundRect(Color(0xFF1E293B), Offset(c.x - s * 1.05f, c.y - s * 0.44f), Size(s * 2.1f, s * 0.94f), CornerRadius(18f, 18f))
            drawRoundRect(Color(0xFF334155), Offset(c.x - s * 0.46f, c.y - s * 0.66f), Size(s * 0.92f, s * 0.36f), CornerRadius(6f, 6f))
            drawRect(Color(0xFF020617), Offset(c.x - s * 0.36f, c.y - s * 0.58f), Size(s * 0.72f, s * 0.14f))
            drawCircle(Color(0xFFEF4444), radius = s * 0.08f, center = Offset(c.x - s * 0.68f, c.y + s * 0.24f))
            for (p in 0..3) {
                drawCircle(Color(0xFF020617), radius = s * 0.065f, center = Offset(c.x - s * 0.45f + p * s * 0.30f, c.y + s * 0.26f))
            }
        }
        PlatformType.GBC -> {
            drawRoundRect(Color(0xFF5B21B6), Offset(c.x - s * 0.56f, c.y - s * 0.86f), Size(s * 1.14f, s * 1.70f), CornerRadius(12f, 12f))
            drawRoundRect(Color(0xFF7C3AED), Offset(c.x - s * 0.58f, c.y - s * 0.90f), Size(s * 1.16f, s * 1.68f), CornerRadius(12f, 12f))
            drawRoundRect(Color(0xFF0F172A), Offset(c.x - s * 0.44f, c.y - s * 0.76f), Size(s * 0.88f, s * 0.72f), CornerRadius(6f, 6f))
            drawRect(Color(0xFF38BDF8), Offset(c.x - s * 0.33f, c.y - s * 0.65f), Size(s * 0.66f, s * 0.52f))
            drawCircle(Color(0xFF1E293B), radius = s * 0.11f, center = Offset(c.x - s * 0.26f, c.y + s * 0.22f))
            drawCircle(Color(0xFFFACC15), radius = s * 0.07f, center = Offset(c.x + s * 0.28f, c.y + s * 0.16f))
            drawCircle(Color(0xFFEC4899), radius = s * 0.07f, center = Offset(c.x + s * 0.14f, c.y + s * 0.26f))
        }
        PlatformType.ARCADE -> {
            // Miniature collectible Candy Cabinet (white streamlined sit-down arcade silhouette)
            drawRoundRect(Color(0xFFCBD5E1), Offset(c.x - s * 0.54f, c.y - s * 0.92f), Size(s * 1.12f, s * 1.82f), CornerRadius(14f, 14f))
            drawRoundRect(Color(0xFFF8FAFC), Offset(c.x - s * 0.50f, c.y - s * 0.90f), Size(s * 1.00f, s * 1.76f), CornerRadius(12f, 12f))
            drawRoundRect(Color(0xFF0F172A), Offset(c.x - s * 0.42f, c.y - s * 0.82f), Size(s * 0.84f, s * 0.20f), CornerRadius(4f, 4f))
            drawRect(Color(0xFF4ADE80), Offset(c.x - s * 0.34f, c.y - s * 0.76f), Size(s * 0.68f, s * 0.08f))
            drawRoundRect(Color(0xFF0F172A), Offset(c.x - s * 0.42f, c.y - s * 0.54f), Size(s * 0.84f, s * 0.58f), CornerRadius(6f, 6f))
            drawRect(Color(0xFF22D3EE), Offset(c.x - s * 0.34f, c.y - s * 0.46f), Size(s * 0.68f, s * 0.42f))
            drawRoundRect(Color(0xFFE2E8F0), Offset(c.x - s * 0.58f, c.y + s * 0.10f), Size(s * 1.16f, s * 0.18f), CornerRadius(6f, 6f))
            drawCircle(Color(0xFF22C55E), radius = s * 0.06f, center = Offset(c.x - s * 0.28f, c.y + s * 0.06f))
            drawCircle(Color(0xFFEC4899), radius = s * 0.05f, center = Offset(c.x + s * 0.16f, c.y + s * 0.18f))
            drawCircle(Color(0xFF3B82F6), radius = s * 0.05f, center = Offset(c.x + s * 0.30f, c.y + s * 0.18f))
        }
        else -> {
            drawRoundRect(Color(platform.primaryColorHex), Offset(c.x - s * 0.8f, c.y - s * 0.4f), Size(s * 1.6f, s * 0.8f), CornerRadius(8f, 8f))
        }
    }
}
