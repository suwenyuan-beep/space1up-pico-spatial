package com.yuha.picoretromuseum.ui.ingame

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.TvSkinStyle
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import java.util.concurrent.ConcurrentHashMap

private object UiThumbCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun load(context: Context, assetPath: String): ImageBitmap? {
        cache[assetPath]?.let { return it }
        val loaded = runCatching {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull() ?: return null
        cache[assetPath] = loaded
        return loaded
    }
}

@Composable
fun rememberUiThumbBitmap(assetPath: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(assetPath) { UiThumbCache.load(context, assetPath) }
}

fun TvSkinStyle.thumbAssetPath(): String {
    val stem = (glbAssetName ?: "tv_pvm_1341.glb").removeSuffix(".glb")
    return "ui_thumbs/$stem.png"
}

fun DockSkinStyle.thumbAssetPath(): String {
    val stem = glbAssetName.removeSuffix(".glb")
    return "ui_thumbs/$stem.png"
}

/**
 * Scrollable visual thumbnail grid for all 10 3D TV / Handheld / Switch / Arcade skins
 * (strictly excluding BORDERLESS_2D).
 */
@Composable
fun TvSkinThumbnailGrid(
    selectedSkin: TvSkinStyle,
    columns: Int = 5,
    cardHeight: Dp = 148.dp,
    modifier: Modifier = Modifier,
    onSelect: (TvSkinStyle) -> Unit,
) {
    val skins = remember { TvSkinStyle.entries.filter { it != TvSkinStyle.BORDERLESS_2D } }
    val scroll = rememberScrollState()
    Column(
        modifier = modifier.verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        skins.chunked(columns).forEach { rowSkins ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowSkins.forEach { style ->
                    HardwareThumbCard(
                        title = style.displayName,
                        subtitle = style.eraTag,
                        thumbAssetPath = style.thumbAssetPath(),
                        selected = style == selectedSkin,
                        cardHeight = cardHeight,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(style) },
                    )
                }
                repeat(columns - rowSkins.size) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Visual 2x2 thumbnail grid for all 4 3D console-themed Docks.
 */
@Composable
fun DockSkinThumbnailGrid(
    selectedSkin: DockSkinStyle,
    cardHeight: Dp = 152.dp,
    modifier: Modifier = Modifier,
    onSelect: (DockSkinStyle) -> Unit,
) {
    val skins = DockSkinStyle.entries
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        skins.chunked(2).forEach { rowSkins ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowSkins.forEach { style ->
                    val subtitle = when (style) {
                        DockSkinStyle.ORBITAL_RING -> "经典红白双色主机造型"
                        DockSkinStyle.RETRO_HIFI_WALNUT -> "超任四色彩条复古基座"
                        DockSkinStyle.FAMICOM_TECH -> "半透明原子紫掌机风格"
                        DockSkinStyle.CRYSTAL_PCB_GLASS -> "曜石黑竖纹经典主机基座"
                    }
                    HardwareThumbCard(
                        title = style.displayName,
                        subtitle = subtitle,
                        thumbAssetPath = style.thumbAssetPath(),
                        selected = style == selectedSkin,
                        cardHeight = cardHeight,
                        imagePadding = 0.dp,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(style) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HardwareThumbCard(
    title: String,
    subtitle: String,
    thumbAssetPath: String,
    selected: Boolean,
    cardHeight: Dp,
    imagePadding: Dp = 3.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bmp = rememberUiThumbBitmap(thumbAssetPath)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .height(cardHeight)
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(
                if (selected) {
                    Brush.verticalGradient(listOf(PlanarColors.SurfaceSelected, PlanarColors.Surface))
                } else {
                    Brush.verticalGradient(listOf(PlanarColors.Surface, PlanarColors.SurfaceSoft))
                },
            )
            .border(
                width = if (selected) 1.8.dp else 1.dp,
                color = if (selected) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(11.dp))
                .background(PlanarColors.SurfaceSoft),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(imagePadding),
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(PlanarColors.AccentCyan)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "✓ 使用中",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF06131F),
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 5.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 9.5.sp,
                    color = if (selected) PlanarColors.AccentGold else PlanarColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
