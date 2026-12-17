package com.yuha.picoretromuseum.ui.planar

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.yuha.picoretromuseum.emulator.RomResolver
import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import com.yuha.picoretromuseum.spatial3d.PlanarDioramaHero3D
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.platformIntroductionText
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Detached far-right Planar info card (fixed 340x560 dp across Level 1, Level 2, and Level 3).
 */
@Composable
fun RightInfoPanel(
    controller: MuseumController,
    homePlatform: PlatformType,
    animPhase: Float,
    onReturnTo3D: () -> Unit = {},
) {
    Box(
        modifier = Modifier
            .size(PlanarLayoutSpec.RIGHT_INFO_WIDTH, PlanarLayoutSpec.RIGHT_INFO_HEIGHT)
            .planarGlassCard(cornerRadius = 28.dp)
            .padding(20.dp),
    ) {
        when (controller.windowNavLevel) {
            WindowNavLevel.HOME_TIMELINE -> HomePlatformInfoContent(
                controller = controller,
                platform = homePlatform,
                onReturnTo3D = onReturnTo3D,
            )
            WindowNavLevel.CATEGORY_AMIIBO -> CategoryAmiiboInfoContent(
                controller = controller,
                animPhase = animPhase,
            )
            WindowNavLevel.GAME_DETAIL,
            WindowNavLevel.FAVORITES_LIST,
            WindowNavLevel.HISTORY_LIST,
            -> GameDetailRightInfoContent(controller = controller)
            WindowNavLevel.SETTINGS -> SettingsSummaryRightInfo(controller = controller)
            WindowNavLevel.PLAYING_2D -> Unit
        }
    }
}

@Composable
private fun HomePlatformInfoContent(
    controller: MuseumController,
    platform: PlatformType,
    onReturnTo3D: () -> Unit,
) {
    var renovatingHint by remember(platform) { mutableStateOf(false) }
    val count = controller.games.count { it.platform == platform }
    val theme = homePlatformThemeSpec(platform)
    val accentPrimary = Color(theme.accentPrimaryHex)
    val headerShape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Platform-themed header dossier card matching per-console showcase renderings
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(headerShape)
                    .background(Brush.horizontalGradient(theme.pillFillColors.map { Color(it).copy(alpha = 0.72f) }))
                    .border(
                        width = 1.2.dp,
                        brush = Brush.horizontalGradient(theme.pillBorderColors.map(::Color)),
                        shape = headerShape,
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = theme.eraCode,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        theme.badgeDots.forEach { dotHex ->
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(dotHex)),
                            )
                        }
                    }
                }
                Text(
                    text = platform.displayName.uppercase(),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 4-row authentic hardware telemetry block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PlanarColors.Surface)
                    .border(1.dp, accentPrimary.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "HARDWARE SPECS",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentPrimary,
                )
                theme.hardwareSpecs.forEach { spec ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = spec.label,
                            fontSize = 10.5.sp,
                            color = PlanarColors.TextMuted,
                        )
                        Text(
                            text = spec.value,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Text(
                text = platformIntroductionText(platform),
                fontSize = 12.sp,
                color = PlanarColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Compact museum collection stat badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PlanarColors.Surface)
                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "馆藏统计",
                    fontSize = 11.sp,
                    color = PlanarColors.TextMuted,
                )
                Text(
                    text = "$count 款藏品 · ${platform.mediaLabel}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    controller.enterLibraryFromHome(LeftNavTab.SERIES, platform)
                    controller.windowLeftTab = com.yuha.picoretromuseum.model.Window2DLeftTab.PLATFORMS
                    controller.windowNavLevel = WindowNavLevel.CATEGORY_AMIIBO
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("浏览展厅 ▶")
            }
        }
    }
}

@Composable
private fun CategoryAmiiboInfoContent(
    controller: MuseumController,
    animPhase: Float,
) {
    val context = LocalContext.current
    val activePlatform = controller.selectedPlatform
    val isPublisher = controller.activeTab == LeftNavTab.PUBLISHER
    val isGenre = controller.activeTab == LeftNavTab.GENRE
    val matchedPublisher = if (isPublisher) {
        MuseumCatalogRepository.publisherList.firstOrNull { it.id == controller.selectedPublisherId }
    } else {
        null
    }
    val matchedGenre = if (isGenre) {
        MuseumCatalogRepository.genreList.firstOrNull { it.id == controller.selectedGenreId }
    } else {
        null
    }
    val matchedSeries = if (!isPublisher && !isGenre) {
        MuseumCatalogRepository.seriesList.firstOrNull { it.id == controller.selectedSeriesId }
    } else {
        null
    }

    if ((isPublisher && matchedPublisher == null) ||
        (isGenre && matchedGenre == null) ||
        (!isPublisher && !isGenre && matchedSeries == null)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "👀",
                fontSize = 40.sp,
                color = Color.White,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = when {
                    isPublisher -> "轻捏任意厂商手办"
                    isGenre -> "轻捏任意类型手办"
                    else -> "轻捏任意系列手办"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "轻捏选中可在此查看公司/系列历史档案与代表作，再捏一次进入游戏库",
                fontSize = 12.sp,
                color = PlanarColors.TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        return
    }

    val (title, badge, rawDescription, theme, captions, repGames, openAction) = when (controller.activeTab) {
        LeftNavTab.PUBLISHER -> {
            val p = matchedPublisher!!
            val matched = MuseumCatalogRepository.filterGames(controller.games, activePlatform, publisherId = p.id)
                .ifEmpty { MuseumCatalogRepository.filterGames(controller.games, PlatformType.ALL, publisherId = p.id) }
                .take(4)
            AmiiboInfoTuple(p.name, p.shortBadge, p.description, p.dioramaTheme, p.sampleCaptions, matched) {
                controller.expandCategoryToAllGames(publisherId = p.id)
                controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
            }
        }
        LeftNavTab.GENRE -> {
            val g = matchedGenre!!
            val matched = MuseumCatalogRepository.filterGames(controller.games, activePlatform, genreId = g.id)
                .ifEmpty { MuseumCatalogRepository.filterGames(controller.games, PlatformType.ALL, genreId = g.id) }
                .take(4)
            AmiiboInfoTuple(g.name, "游戏类型", g.description, g.dioramaTheme, emptyList(), matched) {
                controller.expandCategoryToAllGames(genreId = g.id)
                controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
            }
        }
        else -> {
            val s = matchedSeries!!
            val matched = MuseumCatalogRepository.filterGames(controller.games, activePlatform, seriesId = s.id)
                .ifEmpty { MuseumCatalogRepository.filterGames(controller.games, PlatformType.ALL, seriesId = s.id) }
                .take(4)
            AmiiboInfoTuple(s.name, s.animLabel, s.description, s.dioramaTheme, s.sampleCaptions, matched) {
                controller.expandCategoryToAllGames(seriesId = s.id)
                controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
            }
        }
    }

    val dossier = remember(theme) { CategoryDossierCatalog.lookup(theme) }
    val displayBadge = dossier?.eraBadge ?: badge
    val displayDescription = dossier?.richDescription ?: rawDescription
    val heroPreviewBmp = remember(theme) { loadDioramaPreviewBitmap(context, theme) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlanarPillButton(label = "● $displayBadge", selected = true) {}
                Text(
                    text = if (isPublisher) "厂商档案" else "系列档案",
                    fontSize = 11.sp,
                    color = PlanarColors.TextMuted,
                )
            }

            // High-res rendered Amiibo artwork (or 3D hero fallback)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(PlanarColors.SurfaceSoft)
                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (heroPreviewBmp != null) {
                    Image(
                        bitmap = heroPreviewBmp,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                    )
                } else {
                    PlanarDioramaHero3D(
                        theme = theme,
                        animPhase = animPhase,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = displayDescription,
                fontSize = 11.8.sp,
                lineHeight = 16.5.sp,
                color = PlanarColors.TextSecondary,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )

            // Representative real game cover thumbnails for this Series / Publisher
            if (repGames.isNotEmpty()) {
                Text(
                    text = "代表藏品 (${repGames.size})",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PlanarColors.TextMuted,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(repGames, key = { it.id }) { repGame ->
                        val coverBmp = remember(repGame.id) { loadGameCoverImageBitmap(context, repGame) }
                        Column(
                            modifier = Modifier
                                .width(66.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PlanarColors.Surface)
                                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(10.dp))
                                .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(PlanarColors.SurfaceSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (coverBmp != null) {
                                    Image(
                                        bitmap = coverBmp,
                                        contentDescription = repGame.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = repGame.platform.shortCode,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(repGame.accentColorHex),
                                    )
                                }
                            }
                            Text(
                                text = repGame.title,
                                fontSize = 9.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(captions) { cap ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(PlanarColors.Surface)
                                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Text(cap, fontSize = 10.5.sp, color = Color.White)
                        }
                    }
                }
            }
        }

        Button(
            onClick = openAction,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("查看分类游戏 ▶")
        }
    }
}

@Composable
private fun GameDetailRightInfoContent(controller: MuseumController) {
    val context = LocalContext.current
    val game: RetroGame? = controller.currentSelectedGame()
    if (game == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无游戏详情", fontSize = 14.sp, color = PlanarColors.TextMuted)
        }
        return
    }

    val videoAssetPath = remember(game.id) {
        val candidate = "game_videos/${game.id}.mp4"
        val exists = runCatching {
            context.assets.openFd(candidate).close()
            true
        }.getOrDefault(false)
        if (exists) candidate else null
    }
    val coverBitmap = remember(game.id) { loadGameCoverImageBitmap(context, game) }
    val hasLocalVideo = videoAssetPath != null
    val isPlayingVideo = hasLocalVideo && controller.previewVideoActive

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Video preview header + auto-play switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (isPlayingVideo) Color(0x3322C55E) else Color(0x2638BDF8))
                        .border(
                            1.dp,
                            if (isPlayingVideo) Color(0x7334D399) else Color(0x667DD3FC),
                            RoundedCornerShape(99.dp),
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isPlayingVideo) Color(0xFF34D399) else Color(0xFF38BDF8)),
                    )
                    Text(
                        text = when {
                            isPlayingVideo -> "实机视频播放中"
                            hasLocalVideo -> "实机视频就绪"
                            else -> "典藏封面展示"
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
                if (hasLocalVideo) {
                    Switch(
                        checked = controller.autoPlayVideoEnabled,
                        onCheckedChange = {
                            controller.autoPlayVideoEnabled = it
                            controller.previewVideoActive = it
                        },
                    )
                }
            }

            // Real Gameplay Video Player OR Real High-Res Cover Art
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(182.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(PlanarColors.SurfaceSoft)
                    .border(1.2.dp, PlanarColors.Border, RoundedCornerShape(18.dp))
                    .clickable(enabled = hasLocalVideo) {
                        controller.previewVideoActive = !controller.previewVideoActive
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isPlayingVideo && videoAssetPath != null) {
                    AssetLoopVideoPlayer(
                        assetPath = videoAssetPath,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = game.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                    )
                } else {
                    val matchedDiorama = MuseumCatalogRepository.seriesList
                        .firstOrNull { it.id == game.seriesId }?.dioramaTheme
                        ?: MuseumCatalogRepository.genreList
                            .firstOrNull { it.id == game.genreId }?.dioramaTheme
                    PreviewVideoCrtCanvas(
                        tick = controller.previewTick,
                        accentColor = Color(game.accentColorHex),
                        platform = game.platform,
                        dioramaTheme = matchedDiorama,
                    )
                }

                // Only show Play/Pause badge when a real local video exists
                if (hasLocalVideo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xAA0F172A))
                            .border(1.dp, Color(0xAAFFFFFF), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isPlayingVideo) "❚❚" else "▶",
                            fontSize = 12.sp,
                            color = Color.White,
                        )
                    }
                }
            }

            Text(
                text = game.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PlanarPillButton(label = "${game.releaseYear} · ${game.platform.shortCode}", selected = true) {}
                if (game.isMultiDisc) {
                    PlanarPillButton(label = "💿 ${game.totalDiscs} 盘", selected = false) {}
                }
            }

            Text(
                text = game.description,
                fontSize = 12.5.sp,
                color = PlanarColors.TextSecondary,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlanarPillButton(
                label = if (game.isFavorite) "⭐ 已收藏" else "☆ 加入收藏",
                selected = game.isFavorite,
                accentColor = PlanarColors.AccentGold.copy(alpha = 0.78f),
            ) {
                controller.toggleFavorite(game.id)
            }
            Text(
                text = "${controller.favoriteGamesCapped().size}/${RedesignConstants.MAX_FAVORITES}",
                fontSize = 11.sp,
                color = PlanarColors.TextMuted,
            )
        }
    }
}

@Composable
private fun SettingsSummaryRightInfo(controller: MuseumController) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("当前空间配置", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            InfoRowCard("基座皮肤", controller.dockSkin.displayName)
            InfoRowCard("显示模式", "MR 真实透视")
            InfoRowCard("显示终端", controller.tvSkin.displayName)
            InfoRowCard("沉浸单批上限", "${controller.zeroGBatchLimit} / ${RedesignConstants.MAX_ZERO_G_BATCH_LIMIT} 个")
            InfoRowCard("收藏 / 历史上限", "各 ${RedesignConstants.MAX_FAVORITES} 款（跨平台直连）")
        }
        Text(
            text = "提示：所有 2D 面板均由 PICO Planar 平面组件构建并锁定固定尺寸。",
            fontSize = 11.5.sp,
            color = PlanarColors.TextMuted,
        )
    }
}

@Composable
private fun InfoRowCard(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(label, fontSize = 11.sp, color = PlanarColors.TextMuted)
        Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun PreviewVideoCrtCanvas(
    tick: Int,
    accentColor: Color,
    platform: PlatformType = PlatformType.SFC,
    dioramaTheme: com.yuha.picoretromuseum.model.DioramaTheme? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val previewSlides = remember(platform, dioramaTheme) {
        val assetPaths = buildList {
            val platCode = when (platform) {
                PlatformType.ARCADE -> "sfc"
                PlatformType.ALL -> "fc"
                else -> platform.name.lowercase()
            }
            add("console_previews/$platCode.png")
            dioramaTheme?.let { theme ->
                val baseName = com.yuha.picoretromuseum.spatial3d.BundledGlbCatalog.dioramaGlbName(theme)
                    .removeSuffix(".glb")
                add("diorama_previews/$baseName.png")
            }
        }
        assetPaths.mapNotNull { path ->
            runCatching {
                context.assets.open(path).use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (previewSlides.isNotEmpty()) {
            val slideIdx = (tick / 120) % previewSlides.size
            androidx.compose.foundation.Image(
                bitmap = previewSlides[slideIdx],
                contentDescription = "Game Preview Slide",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Subtle CRT scanline & warm vignette overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (lineY in 0 until size.height.toInt() step 5) {
                    drawLine(
                        color = Color(0x22000000),
                        start = Offset(0f, lineY.toFloat()),
                        end = Offset(size.width, lineY.toFloat()),
                        strokeWidth = 1.4f,
                    )
                }
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = tick.toFloat() * 0.08f
                drawRect(Color(0xFF13112E), topLeft = Offset.Zero, size = size)
                drawRect(Color(0xFF0A081D), topLeft = Offset(0f, size.height * 0.66f), size = Size(size.width, size.height * 0.34f))
                val orbY = size.height * 0.38f + sin(t * 1.5f) * 10f
                drawCircle(accentColor, radius = 24f, center = Offset(size.width * 0.72f, orbY))
                drawCircle(Color(0xFFFDE047), radius = 11f, center = Offset(size.width * 0.72f, orbY))
                val jumpSin = abs(sin(t * 1.6f))
                val jumperX = size.width * (0.24f + 0.22f * abs(sin(t * 0.5f)))
                val jumperY = size.height * 0.62f - jumpSin * 32f
                drawRoundRect(
                    color = Color(0xFF38BDF8),
                    topLeft = Offset(jumperX, jumperY),
                    size = Size(24f, 30f),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                drawArc(
                    color = Color(0xFFFDE047),
                    startAngle = 200f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(jumperX - 8f, jumperY - 12f),
                    size = Size(40f, 40f),
                    style = Stroke(width = 3f),
                )
                for (lineY in 0 until size.height.toInt() step 6) {
                    drawLine(
                        color = Color(0x18000000),
                        start = Offset(0f, lineY.toFloat()),
                        end = Offset(size.width, lineY.toFloat()),
                        strokeWidth = 1.4f,
                    )
                }
            }
        }
    }
}

@Composable
private fun AssetLoopVideoPlayer(
    assetPath: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val playerHolder = remember(assetPath) { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(assetPath) {
        onDispose {
            runCatching {
                playerHolder.value?.stop()
                playerHolder.value?.release()
            }
            playerHolder.value = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        runCatching {
                            val afd = context.assets.openFd(assetPath)
                            val mp = MediaPlayer().apply {
                                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                                afd.close()
                                setSurface(Surface(surface))
                                isLooping = true
                                setVolume(0f, 0f)
                                setOnPreparedListener { it.start() }
                                prepareAsync()
                            }
                            playerHolder.value = mp
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        runCatching {
                            playerHolder.value?.stop()
                            playerHolder.value?.release()
                        }
                        playerHolder.value = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
    )
}

private fun loadGameCoverImageBitmap(context: Context, game: RetroGame): ImageBitmap? {
    // 1. Local hardware-ID-matched cover file first
    val localFront = RomResolver.findLocalCoverForGame(game, "_front")
        ?: RomResolver.findLocalCoverForGame(game, "_label")
    if (localFront != null) {
        runCatching {
            BitmapFactory.decodeFile(localFront.absolutePath)?.asImageBitmap()
        }.getOrNull()?.let { return it }
    }
    // 2. Bundled high-res cover or cartridge label
    val candidates = listOf(
        "game_covers/${game.id}_front.webp",
        "game_covers/${game.id}_label.webp",
    )
    for (path in candidates) {
        val bmp = runCatching {
            context.assets.open(path).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
        if (bmp != null) return bmp
    }
    return null
}

private fun loadDioramaPreviewBitmap(
    context: Context,
    theme: com.yuha.picoretromuseum.model.DioramaTheme,
): ImageBitmap? {
    val baseName = com.yuha.picoretromuseum.spatial3d.BundledGlbCatalog.dioramaGlbName(theme)
        .removeSuffix(".glb")
    return runCatching {
        context.assets.open("diorama_previews/$baseName.png").use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    }.getOrNull()
}

private data class AmiiboInfoTuple(
    val title: String,
    val badge: String,
    val description: String,
    val theme: com.yuha.picoretromuseum.model.DioramaTheme,
    val captions: List<String>,
    val repGames: List<RetroGame>,
    val onOpen: () -> Unit,
)
