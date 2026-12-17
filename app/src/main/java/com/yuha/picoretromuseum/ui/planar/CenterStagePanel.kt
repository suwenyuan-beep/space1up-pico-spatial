package com.yuha.picoretromuseum.ui.planar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.model.DockSkinStyle
import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.SettingsSection
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import com.yuha.picoretromuseum.spatial3d.HomeConsole3DShowcase
import com.yuha.picoretromuseum.spatial3d.PlanarDioramaGrid3D
import com.yuha.picoretromuseum.spatial3d.PlanarDioramaSlotItem
import com.yuha.picoretromuseum.spatial3d.PlanarGameGrid3D
import com.yuha.picoretromuseum.spatial3d.PlanarGrid3DMath
import com.yuha.picoretromuseum.spatial3d.PlanarSlotRect
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.CollectorOpenBoxArtwork
import com.yuha.picoretromuseum.ui.MiniatureDioramaArtwork
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Center independent Planar stage (fixed 880x560 dp across Level 1, Level 2, Level 3, and Settings).
 */
@Composable
fun CenterStagePanel(
    controller: MuseumController,
    homePlatform: PlatformType,
    animPhase: Float,
    onSelectHomePlatform: (PlatformType) -> Unit,
) {
    val isHomeTimeline = controller.windowNavLevel == WindowNavLevel.HOME_TIMELINE
    Box(
        modifier = Modifier
            .size(PlanarLayoutSpec.CENTER_WIDTH, PlanarLayoutSpec.CENTER_HEIGHT)
            .then(
                if (isHomeTimeline) {
                    Modifier
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Transparent)
                } else {
                    Modifier.planarGlassCard(cornerRadius = 28.dp)
                },
            )
            .padding(20.dp),
    ) {
        when (controller.windowNavLevel) {
            WindowNavLevel.HOME_TIMELINE -> HomeTimelineCenterStage(
                controller = controller,
                homePlatform = homePlatform,
                animPhase = animPhase,
                onSelectHomePlatform = onSelectHomePlatform,
            )
            WindowNavLevel.CATEGORY_AMIIBO -> CategoryAmiiboCenterStage(
                controller = controller,
                animPhase = animPhase,
            )
            WindowNavLevel.GAME_DETAIL,
            WindowNavLevel.FAVORITES_LIST,
            WindowNavLevel.HISTORY_LIST,
            -> GameGalleryCenterStage(
                controller = controller,
                animPhase = animPhase,
            )
            WindowNavLevel.SETTINGS -> SettingsCenterStage(controller = controller)
            WindowNavLevel.PLAYING_2D -> Unit
        }
    }
}

@Composable
private fun HomeTimelineCenterStage(
    controller: MuseumController,
    homePlatform: PlatformType,
    animPhase: Float,
    onSelectHomePlatform: (PlatformType) -> Unit,
) {
    val bays = PlatformType.chronologicalBays
    val targetIdx = bays.indexOf(homePlatform).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = targetIdx, pageCount = { bays.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(targetIdx) {
        if (pagerState.currentPage != targetIdx || pagerState.currentPageOffsetFraction != 0f) {
            pagerState.animateScrollToPage(targetIdx)
        }
    }
    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress) {
            bays.getOrNull(pagerState.settledPage)?.let { settledPlatform ->
                if (settledPlatform != homePlatform) {
                    onSelectHomePlatform(settledPlatform)
                }
            }
        }
    }

    var renovatingBanner by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(renovatingBanner) {
        if (renovatingBanner != null) {
            kotlinx.coroutines.delay(2400L)
            renovatingBanner = null
        }
    }

    val homeBackingShape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(homeBackingShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        PlanarColors.GlassTop.copy(alpha = 0.56f),
                        PlanarColors.GlassBottom.copy(alpha = 0.68f),
                    ),
                ),
            )
            .border(1.2.dp, Color.White.copy(alpha = 0.22f), homeBackingShape)
            .padding(12.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { pageIdx ->
            val platform = bays[pageIdx]
            val count = controller.games.count { it.platform == platform }
            val theme = homePlatformThemeSpec(platform)
            val accentBorder = Color(theme.accentPrimaryHex).copy(alpha = 0.60f)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        controller.enterLibraryFromHome(LeftNavTab.SERIES, platform)
                        controller.windowLeftTab = com.yuha.picoretromuseum.model.Window2DLeftTab.PLATFORMS
                        controller.windowNavLevel = WindowNavLevel.CATEGORY_AMIIBO
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                val pillShape = RoundedCornerShape(99.dp)
                val cardShape = RoundedCornerShape(20.dp)
                val accentGlow = Color(theme.accentPrimaryHex).copy(alpha = 0.65f)
                Box(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(Brush.verticalGradient(listOf(PlanarColors.GlassTop, PlanarColors.GlassBottom)))
                        .border(1.2.dp, accentGlow, pillShape)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "${theme.eraTagline} · $count 款藏品",
                        fontSize = 12.5.sp,
                        color = PlanarColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    // Center hero console + themed 3D stage diorama showcase floating cleanly forward
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 36.dp, vertical = 4.dp),
                    ) {
                        HomeConsole3DShowcase(
                            platform = platform,
                            isCurrentPage = abs(pagerState.currentPage - pageIdx) <= 1,
                            isActiveCenterPage = pagerState.currentPage == pageIdx,
                            videoPool = remember(controller.games) { controller.games.filter { it.hasPreviewVideo } },
                            animPhase = animPhase,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .clip(cardShape)
                        .background(Brush.verticalGradient(listOf(PlanarColors.GlassTop, PlanarColors.GlassBottom)))
                        .border(1.2.dp, accentGlow, cardShape)
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = platform.displayName.uppercase(),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                    Text(
                        text = renovatingBanner ?: "主机博物馆档案 · 点击查看展厅状态",
                        fontSize = 12.sp,
                        color = if (renovatingBanner != null) Color(0xFFFACC15) else PlanarColors.TextMuted,
                        fontWeight = if (renovatingBanner != null) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }

        // Left / Right carousel navigation arrows
        CarouselArrowButton(
            glyph = "‹",
            enabled = pagerState.currentPage > 0,
            modifier = Modifier.align(Alignment.CenterStart),
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                }
            },
        )
        CarouselArrowButton(
            glyph = "›",
            enabled = pagerState.currentPage < bays.lastIndex,
            modifier = Modifier.align(Alignment.CenterEnd),
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(bays.lastIndex))
                }
            },
        )
    }
}

@Composable
private fun CarouselArrowButton(
    glyph: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (enabled) PlanarColors.SurfaceSelected else PlanarColors.SurfaceSoft)
            .border(1.dp, if (enabled) Color.White.copy(alpha = 0.45f) else PlanarColors.BorderSoft, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) Color.White else Color(0x55FFFFFF),
        )
    }
}

private data class AmiiboCardModel(
    val key: String,
    val title: String,
    val subtitle: String,
    val selected: Boolean,
    val theme: DioramaTheme,
    val accentColorHex: Long,
    val onHoverSelect: () -> Unit,
    val onClick: () -> Unit,
)

@Composable
private fun CategoryAmiiboCenterStage(
    controller: MuseumController,
    animPhase: Float,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            when (controller.activeTab) {
                LeftNavTab.GENRE -> {
                    val items = MuseumCatalogRepository.filterGenres(
                        controller.games,
                        controller.selectedPlatform,
                        controller.azBuffer,
                        controller.keywordQuery,
                    ).sortedByDescending { it.second }
                    val paged = MuseumCatalogRepository.paginate(items, controller.currentPage)
                    LaunchedEffect(controller.selectedPlatform, controller.activeTab, paged.currentPage) {
                        controller.selectedGenreId = ""
                    }
                    val cards = paged.items.map { (genre, count) ->
                        AmiiboCardModel(
                            key = "genre_${genre.id}",
                            title = genre.name,
                            subtitle = "$count 款",
                            selected = controller.selectedGenreId == genre.id,
                            theme = genre.dioramaTheme,
                            accentColorHex = genre.accentColorHex,
                            onHoverSelect = { controller.selectedGenreId = genre.id },
                            onClick = {
                                if (controller.selectedGenreId == genre.id) {
                                    controller.expandCategoryToAllGames(genreId = genre.id)
                                    controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
                                } else {
                                    controller.selectedGenreId = genre.id
                                }
                            },
                        )
                    }
                    AmiiboGrid2x4(
                        cards = cards,
                        emptyText = "当前条件下暂无匹配的游戏类型",
                        currentPage = paged.currentPage,
                        totalPages = paged.totalPages,
                        animPhase = animPhase,
                        isGrid3DHidden = false,
                        onPrevPage = { controller.currentPage = (paged.currentPage - 1).coerceAtLeast(0) },
                        onNextPage = { controller.currentPage = (paged.currentPage + 1).coerceAtMost(paged.totalPages - 1) },
                    )
                }
                LeftNavTab.PUBLISHER -> {
                    val items = MuseumCatalogRepository.filterPublishers(
                        controller.games,
                        controller.selectedPlatform,
                        controller.azBuffer,
                        controller.keywordQuery,
                    ).sortedByDescending { it.second }
                    val paged = MuseumCatalogRepository.paginate(items, controller.currentPage)
                    LaunchedEffect(controller.selectedPlatform, controller.activeTab, paged.currentPage) {
                        // Default unselected until user gazes/hovers a publisher card!
                        controller.selectedPublisherId = ""
                    }
                    val cards = paged.items.map { (pub, count) ->
                        AmiiboCardModel(
                            key = "pub_${pub.id}",
                            title = pub.name,
                            subtitle = "${pub.shortBadge} · $count 款",
                            selected = controller.selectedPublisherId == pub.id,
                            theme = pub.dioramaTheme,
                            accentColorHex = pub.accentColorHex,
                            onHoverSelect = { controller.selectedPublisherId = pub.id },
                            onClick = {
                                if (controller.selectedPublisherId == pub.id) {
                                    controller.expandCategoryToAllGames(publisherId = pub.id)
                                    controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
                                } else {
                                    controller.selectedPublisherId = pub.id
                                }
                            },
                        )
                    }
                    AmiiboGrid2x4(
                        cards = cards,
                        emptyText = "当前条件下暂无匹配的游戏厂商",
                        currentPage = paged.currentPage,
                        totalPages = paged.totalPages,
                        animPhase = animPhase,
                        isGrid3DHidden = false,
                        onPrevPage = { controller.currentPage = (paged.currentPage - 1).coerceAtLeast(0) },
                        onNextPage = { controller.currentPage = (paged.currentPage + 1).coerceAtMost(paged.totalPages - 1) },
                    )
                }
                else -> {
                    val items = MuseumCatalogRepository.filterSeries(
                        controller.games,
                        controller.selectedPlatform,
                        controller.azBuffer,
                        controller.keywordQuery,
                    ).sortedByDescending { it.second }
                    val paged = MuseumCatalogRepository.paginate(items, controller.currentPage)
                    LaunchedEffect(controller.selectedPlatform, controller.activeTab, paged.currentPage) {
                        // Default unselected until user gazes/hovers a series card!
                        controller.selectedSeriesId = ""
                    }
                    val cards = paged.items.map { (series, count) ->
                        AmiiboCardModel(
                            key = "series_${series.id}",
                            title = series.name,
                            subtitle = "$count 款",
                            selected = controller.selectedSeriesId == series.id,
                            theme = series.dioramaTheme,
                            accentColorHex = series.accentColorHex,
                            onHoverSelect = { controller.selectedSeriesId = series.id },
                            onClick = {
                                if (controller.selectedSeriesId == series.id) {
                                    controller.expandCategoryToAllGames(seriesId = series.id)
                                    controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
                                } else {
                                    controller.selectedSeriesId = series.id
                                }
                            },
                        )
                    }
                    AmiiboGrid2x4(
                        cards = cards,
                        emptyText = "当前条件下暂无匹配的游戏系列",
                        currentPage = paged.currentPage,
                        totalPages = paged.totalPages,
                        animPhase = animPhase,
                        isGrid3DHidden = false,
                        onPrevPage = { controller.currentPage = (paged.currentPage - 1).coerceAtLeast(0) },
                        onNextPage = { controller.currentPage = (paged.currentPage + 1).coerceAtMost(paged.totalPages - 1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AmiiboGrid2x4(
    cards: List<AmiiboCardModel>,
    emptyText: String,
    currentPage: Int,
    totalPages: Int,
    animPhase: Float,
    isGrid3DHidden: Boolean,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
) {
    var hoveredKey by remember { mutableStateOf<String?>(null) }
    var entityHoveredKey by remember { mutableStateOf<String?>(null) }
    var gridOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var gridSizePx by remember { mutableStateOf(IntSize.Zero) }
    val rawSlotRects = remember { mutableStateMapOf<String, PlanarSlotRect>() }
    val rawCardRects = remember { mutableStateMapOf<String, PlanarSlotRect>() }
    var loaded3DKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    val activeKeys = remember(cards) { cards.map { it.key }.toSet() }
    LaunchedEffect(activeKeys) {
        rawSlotRects.keys.filter { it !in activeKeys }.forEach { rawSlotRects.remove(it) }
        rawCardRects.keys.filter { it !in activeKeys }.forEach { rawCardRects.remove(it) }
        if (hoveredKey !in activeKeys) {
            hoveredKey = null
        }
        if (entityHoveredKey !in activeKeys) {
            entityHoveredKey = null
        }
    }

    val slotRects by remember {
        derivedStateOf {
            rawSlotRects.mapValues { (_, r) ->
                PlanarSlotRect(
                    leftPx = r.leftPx - gridOriginInRoot.x,
                    topPx = r.topPx - gridOriginInRoot.y,
                    widthPx = r.widthPx,
                    heightPx = r.heightPx,
                )
            }
        }
    }
    val cardRects by remember {
        derivedStateOf {
            rawCardRects.mapValues { (_, r) ->
                PlanarSlotRect(
                    leftPx = r.leftPx - gridOriginInRoot.x,
                    topPx = r.topPx - gridOriginInRoot.y,
                    widthPx = r.widthPx,
                    heightPx = r.heightPx,
                )
            }
        }
    }

    val latestCards by rememberUpdatedState(cards)
    val latestCardRects by rememberUpdatedState(cardRects)
    val selectedKey = cards.firstOrNull { it.selected }?.key
    val activeKey = entityHoveredKey ?: hoveredKey ?: selectedKey
    val slotItems = remember(cards) {
        cards.map { PlanarDioramaSlotItem(key = it.key, theme = it.theme) }
    }

    val safeTotalPages = totalPages.coerceAtLeast(1)
    val safeCurPage = currentPage.coerceIn(0, safeTotalPages - 1)
    val amiiboPagerState = rememberPagerState(initialPage = safeCurPage, pageCount = { safeTotalPages })
    val amiiboScope = rememberCoroutineScope()
    LaunchedEffect(safeCurPage, safeTotalPages) {
        if (amiiboPagerState.currentPage != safeCurPage || amiiboPagerState.currentPageOffsetFraction != 0f) {
            amiiboPagerState.animateScrollToPage(safeCurPage)
        }
    }
    LaunchedEffect(amiiboPagerState.settledPage, amiiboPagerState.isScrollInProgress) {
        if (!amiiboPagerState.isScrollInProgress) {
            val sp = amiiboPagerState.settledPage
            if (sp > safeCurPage) onNextPage()
            else if (sp < safeCurPage) onPrevPage()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (cards.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(emptyText, fontSize = 15.sp, color = PlanarColors.TextMuted)
            }
        } else {
            HorizontalPager(
                state = amiiboPagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { pageIdx ->
                if (pageIdx != safeCurPage) {
                    // Adjacent page placeholder grid so dragging slides smoothly like the Home screen
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (rowIdx in 0..1) {
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                for (colIdx in 0..3) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(PlanarColors.SurfaceSoft)
                                            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(18.dp)),
                                    )
                                }
                            }
                        }
                    }
                } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInRoot()
                        val sz = coords.size
                        if (abs(gridOriginInRoot.x - pos.x) > 0.5f || abs(gridOriginInRoot.y - pos.y) > 0.5f) {
                            gridOriginInRoot = pos
                        }
                        if (gridSizePx != sz) {
                            gridSizePx = sz
                        }
                    }
                    .pointerInput(activeKeys) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Enter,
                                    PointerEventType.Move,
                                    -> {
                                        val pos = event.changes.firstOrNull()?.position
                                        val hitKey = if (pos != null) {
                                            PlanarGrid3DMath.hitTestSlotKey(pos.x, pos.y, latestCardRects)
                                        } else {
                                            null
                                        }
                                        if (hitKey != hoveredKey) {
                                            hoveredKey = hitKey
                                            if (hitKey != null) {
                                                latestCards.firstOrNull { it.key == hitKey }?.onHoverSelect?.invoke()
                                            }
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        hoveredKey = null
                                    }
                                }
                            }
                        }
                    },
            ) {
                PlanarDioramaGrid3D(
                    items = slotItems,
                    slotRects = slotRects,
                    gridWidthPx = gridSizePx.width.toFloat(),
                    gridHeightPx = gridSizePx.height.toFloat(),
                    activeKey = activeKey,
                    animPhase = animPhase,
                    isHidden = isGrid3DHidden,
                    onLoadedKeysChanged = { loaded3DKeys = it },
                    onEntityHoverKeyChanged = { key ->
                        entityHoveredKey = key
                        if (key != null) {
                            cards.firstOrNull { it.key == key }?.onHoverSelect?.invoke()
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (rowIdx in 0..1) {
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            for (colIdx in 0..3) {
                                val card = cards.getOrNull(rowIdx * 4 + colIdx)
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    if (card != null) {
                                        AmiiboGridCard(
                                            card = card,
                                            isEntityHovered = entityHoveredKey == card.key,
                                            hasLoaded3D = card.key in loaded3DKeys,
                                            animPhase = animPhase,
                                            onHoverChanged = { isHov ->
                                                if (isHov) {
                                                    hoveredKey = card.key
                                                } else if (hoveredKey == card.key) {
                                                    hoveredKey = null
                                                }
                                            },
                                            onCardPositioned = { rectInRoot ->
                                                val prev = rawCardRects[card.key]
                                                if (prev == null ||
                                                    abs(prev.leftPx - rectInRoot.leftPx) > 0.5f ||
                                                    abs(prev.topPx - rectInRoot.topPx) > 0.5f ||
                                                    abs(prev.widthPx - rectInRoot.widthPx) > 0.5f ||
                                                    abs(prev.heightPx - rectInRoot.heightPx) > 0.5f
                                                ) {
                                                    rawCardRects[card.key] = rectInRoot
                                                }
                                            },
                                            onViewportPositioned = { rectInRoot ->
                                                val prev = rawSlotRects[card.key]
                                                if (prev == null ||
                                                    abs(prev.leftPx - rectInRoot.leftPx) > 0.5f ||
                                                    abs(prev.topPx - rectInRoot.topPx) > 0.5f ||
                                                    abs(prev.widthPx - rectInRoot.widthPx) > 0.5f ||
                                                    abs(prev.heightPx - rectInRoot.heightPx) > 0.5f
                                                ) {
                                                    rawSlotRects[card.key] = rectInRoot
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
                }
            }
        }

        PaginationFooter(
            currentPage = currentPage,
            totalPages = totalPages,
            onPrev = {
                if (safeCurPage > 0) {
                    amiiboScope.launch { amiiboPagerState.animateScrollToPage(safeCurPage - 1) }
                    onPrevPage()
                }
            },
            onNext = {
                if (safeCurPage + 1 < safeTotalPages) {
                    amiiboScope.launch { amiiboPagerState.animateScrollToPage(safeCurPage + 1) }
                    onNextPage()
                }
            },
        )
    }
}

@Composable
private fun AmiiboGridCard(
    card: AmiiboCardModel,
    isEntityHovered: Boolean,
    hasLoaded3D: Boolean,
    animPhase: Float,
    onHoverChanged: (Boolean) -> Unit,
    onCardPositioned: (PlanarSlotRect) -> Unit,
    onViewportPositioned: (PlanarSlotRect) -> Unit,
) {
    val latestCard by rememberUpdatedState(card)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(hovered, focused, isEntityHovered, card.key) {
        onHoverChanged(hovered || focused || isEntityHovered)
        if (hovered || focused || isEntityHovered) latestCard.onHoverSelect()
    }

    val emphasized = card.selected || hovered || isEntityHovered
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                val sz = coords.size
                onCardPositioned(
                    PlanarSlotRect(
                        leftPx = pos.x,
                        topPx = pos.y,
                        widthPx = sz.width.toFloat(),
                        heightPx = sz.height.toFloat(),
                    ),
                )
            }
            .clip(RoundedCornerShape(20.dp))
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (emphasized) PlanarColors.SurfaceSelected else PlanarColors.SurfaceSoft)
            .border(
                width = if (emphasized) 1.4.dp else 1.dp,
                color = if (emphasized) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                shape = RoundedCornerShape(20.dp),
            )
            .pointerInput(card.key) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        when (event.type) {
                            PointerEventType.Enter,
                            PointerEventType.Move,
                            -> {
                                onHoverChanged(true)
                                latestCard.onHoverSelect()
                            }
                            PointerEventType.Exit -> onHoverChanged(false)
                        }
                    }
                }
            }
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = card.onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    val sz = coords.size
                    onViewportPositioned(
                        PlanarSlotRect(
                            leftPx = pos.x,
                            topPx = pos.y,
                            widthPx = sz.width.toFloat(),
                            heightPx = sz.height.toFloat(),
                        ),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (hasLoaded3D) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    Color(card.accentColorHex).copy(alpha = if (emphasized) 0.28f else 0.14f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            } else if (!SpatialBuild.isSpatialPlatform()) {
                MiniatureDioramaArtwork(theme = card.theme, animPhase = if (emphasized) animPhase else 0f)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(card.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(card.subtitle, fontSize = 10.5.sp, color = PlanarColors.TextMuted, maxLines = 1)
        }
    }
}

@Composable
private fun GameGalleryCenterStage(
    controller: MuseumController,
    animPhase: Float,
) {
    val paged = controller.pagedGames()
    val selectedGame = controller.currentSelectedGame()
    var droppingGame by remember { mutableStateOf<RetroGame?>(null) }
    var dropProgress by remember { mutableFloatStateOf(0f) }

    var hoveredGameId by remember { mutableStateOf<String?>(null) }
    var stageOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var stageSizePx by remember { mutableStateOf(IntSize.Zero) }
    val rawSlotRects = remember { mutableStateMapOf<String, PlanarSlotRect>() }
    val rawCardRects = remember { mutableStateMapOf<String, PlanarSlotRect>() }
    var rawDropSlotRect by remember { mutableStateOf<PlanarSlotRect?>(null) }
    var loaded3DGameIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val activeGameIds = remember(paged.items) { paged.items.map { it.id }.toSet() }
    LaunchedEffect(activeGameIds) {
        rawSlotRects.keys.filter { it !in activeGameIds }.forEach { rawSlotRects.remove(it) }
        rawCardRects.keys.filter { it !in activeGameIds }.forEach { rawCardRects.remove(it) }
        if (hoveredGameId !in activeGameIds) {
            hoveredGameId = null
        }
    }

    val slotRects by remember {
        derivedStateOf {
            rawSlotRects.mapValues { (_, r) ->
                PlanarSlotRect(
                    leftPx = r.leftPx - stageOriginInRoot.x,
                    topPx = r.topPx - stageOriginInRoot.y,
                    widthPx = r.widthPx,
                    heightPx = r.heightPx,
                )
            }
        }
    }
    val gameCardRects by remember {
        derivedStateOf {
            rawCardRects.mapValues { (_, r) ->
                PlanarSlotRect(
                    leftPx = r.leftPx - stageOriginInRoot.x,
                    topPx = r.topPx - stageOriginInRoot.y,
                    widthPx = r.widthPx,
                    heightPx = r.heightPx,
                )
            }
        }
    }
    val dropSlotRect by remember {
        derivedStateOf {
            rawDropSlotRect?.let { r ->
                PlanarSlotRect(
                    leftPx = r.leftPx - stageOriginInRoot.x,
                    topPx = r.topPx - stageOriginInRoot.y,
                    widthPx = r.widthPx,
                    heightPx = r.heightPx,
                )
            }
        }
    }

    LaunchedEffect(droppingGame) {
        val target = droppingGame ?: return@LaunchedEffect
        dropProgress = 0f
        val steps = 18
        for (i in 1..steps) {
            dropProgress = i / steps.toFloat()
            delay(18L)
        }
        droppingGame = null
        dropProgress = 0f
        controller.launch2DWindowGameplay(target)
    }

    val safeGameTotalPages = paged.totalPages.coerceAtLeast(1)
    val safeGameCurPage = paged.currentPage.coerceIn(0, safeGameTotalPages - 1)
    val gamePagerState = rememberPagerState(initialPage = safeGameCurPage, pageCount = { safeGameTotalPages })
    LaunchedEffect(safeGameCurPage, safeGameTotalPages) {
        if (gamePagerState.currentPage != safeGameCurPage || gamePagerState.currentPageOffsetFraction != 0f) {
            gamePagerState.animateScrollToPage(safeGameCurPage)
        }
    }
    LaunchedEffect(gamePagerState.settledPage, gamePagerState.isScrollInProgress) {
        if (!gamePagerState.isScrollInProgress && gamePagerState.settledPage != safeGameCurPage) {
            controller.currentPage = gamePagerState.settledPage
        }
    }

    HorizontalPager(
        state = gamePagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
    ) { pageIdx ->
        if (pageIdx != safeGameCurPage) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (rowIdx in 0..1) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (colIdx in 0..3) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(PlanarColors.SurfaceSoft)
                                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(18.dp)),
                            )
                        }
                    }
                }
            }
        } else {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                val sz = coords.size
                if (abs(stageOriginInRoot.x - pos.x) > 0.5f || abs(stageOriginInRoot.y - pos.y) > 0.5f) {
                    stageOriginInRoot = pos
                }
                if (stageSizePx != sz) {
                    stageSizePx = sz
                }
            }
            .pointerInput(paged.items) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        when (event.type) {
                            PointerEventType.Enter,
                            PointerEventType.Move,
                            -> {
                                val pos = event.changes.firstOrNull()?.position
                                val hitId = if (pos != null) {
                                    PlanarGrid3DMath.hitTestSlotKey(pos.x, pos.y, gameCardRects)
                                } else {
                                    null
                                }
                                if (hitId != hoveredGameId) {
                                    hoveredGameId = hitId
                                    if (hitId != null) {
                                        controller.selectGame(hitId)
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                hoveredGameId = null
                            }
                        }
                    }
                }
            },
    ) {
        if (paged.items.isNotEmpty()) {
            PlanarGameGrid3D(
                games = paged.items,
                slotRects = slotRects,
                dropSlotRect = dropSlotRect,
                gridWidthPx = stageSizePx.width.toFloat(),
                gridHeightPx = stageSizePx.height.toFloat(),
                selectedGameId = selectedGame?.id,
                hoveredGameId = hoveredGameId,
                droppingGameId = droppingGame?.id,
                dropProgress = dropProgress,
                mediaPackDir = controller.mediaPackDirectoryPath,
                animPhase = animPhase,
                onLoadedGameIdsChanged = { loaded3DGameIds = it },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (paged.items.isEmpty()) {
                val emptyMsg = when (controller.windowNavLevel) {
                    WindowNavLevel.FAVORITES_LIST -> "收藏夹为空，可在游戏详情页点击「⭐ 加入收藏」"
                    WindowNavLevel.HISTORY_LIST -> "暂无最近游玩记录"
                    else -> "当前筛选条件下暂无匹配游戏"
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(emptyMsg, fontSize = 15.sp, color = PlanarColors.TextMuted)
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (rowIdx in 0..1) {
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            for (colIdx in 0..3) {
                                val game = paged.items.getOrNull(rowIdx * 4 + colIdx)
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    if (game != null) {
                                        val isSel = game.id == selectedGame?.id
                                        val interaction = remember(game.id) { MutableInteractionSource() }
                                        val hovered by interaction.collectIsHoveredAsState()
                                        LaunchedEffect(hovered) {
                                            if (hovered) {
                                                hoveredGameId = game.id
                                            } else if (hoveredGameId == game.id) {
                                                hoveredGameId = null
                                            }
                                        }
                                        val emphasized = isSel || hovered
                                        val hasLoaded3D = game.id in loaded3DGameIds

                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .onGloballyPositioned { coords ->
                                                    val pos = coords.positionInRoot()
                                                    val sz = coords.size
                                                    val next = PlanarSlotRect(
                                                        leftPx = pos.x,
                                                        topPx = pos.y,
                                                        widthPx = sz.width.toFloat(),
                                                        heightPx = sz.height.toFloat(),
                                                    )
                                                    val prev = rawCardRects[game.id]
                                                    if (prev == null ||
                                                        abs(prev.leftPx - next.leftPx) > 0.5f ||
                                                        abs(prev.topPx - next.topPx) > 0.5f ||
                                                        abs(prev.widthPx - next.widthPx) > 0.5f ||
                                                        abs(prev.heightPx - next.heightPx) > 0.5f
                                                    ) {
                                                        rawCardRects[game.id] = next
                                                    }
                                                }
                                                .clip(RoundedCornerShape(18.dp))
                                                .spatialHoverEffect(SpatialHoverStyle.Highlight)
                                                .background(if (emphasized) PlanarColors.SurfaceSelected else PlanarColors.SurfaceSoft)
                                                .border(
                                                    width = if (emphasized) 1.4.dp else 1.dp,
                                                    color = if (emphasized) PlanarColors.BorderActive else PlanarColors.BorderSoft,
                                                    shape = RoundedCornerShape(18.dp),
                                                )
                                                .pointerInput(game.id) {
                                                    awaitPointerEventScope {
                                                        while (true) {
                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                            when (event.type) {
                                                                PointerEventType.Enter,
                                                                PointerEventType.Move,
                                                                -> {
                                                                    if (hoveredGameId != game.id) {
                                                                        hoveredGameId = game.id
                                                                        controller.selectGame(game.id)
                                                                    }
                                                                }
                                                                PointerEventType.Exit -> {
                                                                    if (hoveredGameId == game.id) {
                                                                        hoveredGameId = null
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                .hoverable(interaction)
                                                .clickable(interactionSource = interaction, indication = null) {
                                                    if (isSel && droppingGame == null) {
                                                        droppingGame = game
                                                    } else if (droppingGame == null) {
                                                        controller.selectGame(game.id)
                                                    }
                                                }
                                                .padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .onGloballyPositioned { coords ->
                                                        val pos = coords.positionInRoot()
                                                        val sz = coords.size
                                                        val next = PlanarSlotRect(
                                                            leftPx = pos.x,
                                                            topPx = pos.y,
                                                            widthPx = sz.width.toFloat(),
                                                            heightPx = sz.height.toFloat(),
                                                        )
                                                        val prev = rawSlotRects[game.id]
                                                        if (prev == null ||
                                                            abs(prev.leftPx - next.leftPx) > 0.5f ||
                                                            abs(prev.topPx - next.topPx) > 0.5f ||
                                                            abs(prev.widthPx - next.widthPx) > 0.5f ||
                                                            abs(prev.heightPx - next.heightPx) > 0.5f
                                                        ) {
                                                            rawSlotRects[game.id] = next
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (hasLoaded3D) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(88.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                Brush.radialGradient(
                                                                    listOf(
                                                                        Color(game.accentColorHex).copy(alpha = if (emphasized) 0.30f else 0.14f),
                                                                        Color.Transparent,
                                                                    ),
                                                                ),
                                                            ),
                                                    )
                                                } else if (!SpatialBuild.isSpatialPlatform()) {
                                                    CollectorOpenBoxArtwork(
                                                        game = game,
                                                        isOpen = isSel,
                                                        animPhase = if (isSel) animPhase else 0f,
                                                    )
                                                }
                                            }
                                            Text(
                                                text = game.title,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Start Game Button + Physical Cartridge Drop Slot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                PaginationFooter(
                    currentPage = paged.currentPage,
                    totalPages = paged.totalPages,
                    onPrev = { controller.currentPage = (paged.currentPage - 1).coerceAtLeast(0) },
                    onNext = { controller.currentPage = (paged.currentPage + 1).coerceAtMost(paged.totalPages - 1) },
                    modifier = Modifier.width(240.dp),
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        enabled = selectedGame != null && droppingGame == null,
                        onClick = {
                            if (selectedGame != null && droppingGame == null) {
                                droppingGame = selectedGame
                            }
                        },
                    ) {
                        Text(if (droppingGame != null) "插卡启动中..." else "插卡")
                    }

                    // Physical cartridge drop slot at bottom center
                    Box(
                        modifier = Modifier
                            .size(210.dp, 26.dp)
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInRoot()
                                val sz = coords.size
                                val next = PlanarSlotRect(
                                    leftPx = pos.x,
                                    topPx = pos.y,
                                    widthPx = sz.width.toFloat(),
                                    heightPx = sz.height.toFloat(),
                                )
                                val prev = rawDropSlotRect
                                if (prev == null ||
                                    abs(prev.leftPx - next.leftPx) > 0.5f ||
                                    abs(prev.topPx - next.topPx) > 0.5f ||
                                    abs(prev.widthPx - next.widthPx) > 0.5f ||
                                    abs(prev.heightPx - next.heightPx) > 0.5f
                                ) {
                                    rawDropSlotRect = next
                                }
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(PlanarColors.Surface)
                            .border(
                                width = 1.2.dp,
                                color = if (droppingGame != null) PlanarColors.AccentCyan else Color.White.copy(alpha = 0.42f),
                                shape = RoundedCornerShape(10.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(154.dp, 7.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (droppingGame != null) PlanarColors.AccentCyan else Color(0x881E293B)),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(240.dp))
            }
        }

        // Animated 2D fallback cartridge drop overlay (only when 3D cartridge is not loaded / non-spatial)
        val activeDrop = droppingGame
        if (activeDrop != null && (!SpatialBuild.isSpatialPlatform() || activeDrop.id !in loaded3DGameIds)) {
            val offsetY = (dropProgress * 220f).roundToInt()
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(0, offsetY) }
                    .size(116.dp, 82.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(activeDrop.cartColorHex))
                    .border(2.dp, Color(activeDrop.accentColorHex), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (activeDrop.platform == PlatformType.PS1) "💿" else activeDrop.platform.shortCode,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
            }
        }
    }
        }
    }
}

@Composable
private fun PaginationFooter(
    currentPage: Int,
    totalPages: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    Row(
        modifier = modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlanarPillButton(label = "‹ 上一页", selected = false) {
            if (currentPage > 0) onPrev()
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "第 ${currentPage + 1} / $totalPages 页",
            fontSize = 12.sp,
            color = PlanarColors.TextSecondary,
        )
        Spacer(modifier = Modifier.width(12.dp))
        PlanarPillButton(label = "下一页 ›", selected = false) {
            if (currentPage < totalPages - 1) onNext()
        }
    }
}

@Composable
private fun SettingsCenterStage(controller: MuseumController) {
    val ctx = LocalContext.current
    val selectedSettingsTab = controller.settings2DTab.coerceIn(0, 2) // 0=本地 ROM, 1=手柄按键, 2=空间参数
    var hasStoragePerm by remember { mutableStateOf(com.yuha.picoretromuseum.emulator.RomResolver.hasAllFilesPermission()) }
    var hasHandPerm by remember { mutableStateOf(com.yuha.picoretromuseum.platform.LaunchActivity.isHandTrackingGranted(ctx)) }

    LaunchedEffect(Unit) {
        while (true) {
            hasStoragePerm = com.yuha.picoretromuseum.emulator.RomResolver.hasAllFilesPermission()
            hasHandPerm = com.yuha.picoretromuseum.platform.LaunchActivity.isHandTrackingGranted(ctx)
            kotlinx.coroutines.delay(800L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (selectedSettingsTab) {
            0 -> {
                com.yuha.picoretromuseum.ui.ingame.LocalRomImportStatusCard(
                    controller = controller,
                    hasStoragePerm = hasStoragePerm,
                    hasHandPerm = hasHandPerm,
                    onRequestStoragePerm = {
                        com.yuha.picoretromuseum.ui.ingame.openAllFilesStoragePermissionSettings(ctx)
                    },
                    onRequestHandPerm = {
                        val act = ctx as? android.app.Activity
                        if (act != null) {
                            val missing = com.yuha.picoretromuseum.platform.LaunchActivity.missingTrackingPermissions(ctx)
                            if (missing.isNotEmpty()) {
                                act.requestPermissions(missing, com.yuha.picoretromuseum.platform.LaunchActivity.REQ_PICO_TRACKING_PERMISSIONS)
                            }
                        }
                        hasHandPerm = com.yuha.picoretromuseum.platform.LaunchActivity.isHandTrackingGranted(ctx)
                    },
                )
                var draftPath by remember(controller.romDirectoryPath) { mutableStateOf(controller.romDirectoryPath) }
                Text("自定义 ROM 根目录（默认自动扫描 Download/roms/ 下的 fc/、sfc/、gba/、gbc/、md/、ps1/）", fontSize = 12.sp, color = PlanarColors.TextSecondary)
                TextField(
                    value = draftPath,
                    onValueChange = { draftPath = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("/sdcard/Download/roms/") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .spatialHoverEffect(SpatialHoverStyle.Highlight)
                            .background(PlanarColors.PillActive)
                            .border(1.dp, PlanarColors.BorderActive, RoundedCornerShape(12.dp))
                            .clickable {
                                controller.updateRomDirectory(draftPath)
                                controller.refreshLocalRomsWithProgress()
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "💾 保存路径并刷新",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PlanarColors.PillActiveContent,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .spatialHoverEffect(SpatialHoverStyle.Highlight)
                            .background(PlanarColors.PillIdle)
                            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(12.dp))
                            .clickable { controller.resetRomDirectory() }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "↺ 恢复默认",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PlanarColors.TextPrimary,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("/sdcard/Download/roms/", MuseumController.DEFAULT_ROM_DIR, "/sdcard/ROMs/").forEach { p ->
                        PlanarPillButton(label = p.removePrefix("/sdcard")) {
                            draftPath = p
                            controller.updateRomDirectory(p)
                        }
                    }
                }
            }
            1 -> {
                com.yuha.picoretromuseum.ui.ingame.GamepadMappingCard(controller = controller)
            }
            else -> {
                SettingsToggleRow(
                    label = if (controller.demoModeEnabled) {
                        "🎭 演示模式（仅为体验，关闭后切回本地普通模式）"
                    } else {
                        "📂 普通模式（读取 Download/roms 真实游戏）"
                    },
                    checked = controller.demoModeEnabled,
                    onCheckedChange = { controller.setDemoMode(it) },
                )
                SettingsToggleRow(
                    label = "🎵 环境背景音乐（随机播放，关闭后仅保留游戏音效）",
                    checked = controller.ambientBgmEnabled,
                    onCheckedChange = { controller.updateAmbientBgmEnabled(it) },
                )
                SettingsToggleRow(
                    label = if (controller.audioRoute == com.yuha.picoretromuseum.model.AudioRouteMode.TV_SPATIAL) {
                        "🔊 音频输出：虚拟电视空间声场"
                    } else {
                        "🎧 音频输出：PICO 耳机直出"
                    },
                    checked = controller.audioRoute == com.yuha.picoretromuseum.model.AudioRouteMode.TV_SPATIAL,
                    onCheckedChange = { controller.toggleAudioRoute() },
                )
                SettingsToggleRow(
                    label = "📌 记住上次启动模式（下次启动直达上次 2D/3D 模式）",
                    checked = controller.rememberLaunchMode,
                    onCheckedChange = { controller.toggleRememberLaunchMode() },
                )
                SettingsToggleRow(
                    label = "详情页自动播放实机预览视频",
                    checked = controller.autoPlayVideoEnabled,
                    onCheckedChange = { controller.autoPlayVideoEnabled = it },
                )
                SettingsToggleRow(
                    label = "复古倒带辅助（Rewind）",
                    checked = controller.rewindEnabled,
                    onCheckedChange = { controller.rewindEnabled = it },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PlanarColors.Surface)
                        .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("沉浸模式单批 3D 模型上限", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("当前安全上限 ${RedesignConstants.MAX_ZERO_G_BATCH_LIMIT} 个，防止真机过载", fontSize = 11.sp, color = PlanarColors.TextMuted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlanarPillButton(label = "−") { controller.updateZeroGBatchLimit(controller.zeroGBatchLimit - 1) }
                        Text("${controller.zeroGBatchLimit}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        PlanarPillButton(label = "+") { controller.updateZeroGBatchLimit(controller.zeroGBatchLimit + 1) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.5.sp, color = Color.White)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StatusCalloutBox(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.AccentCyan.copy(alpha = 0.60f), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Text(message, fontSize = 12.5.sp, color = Color.White)
    }
}
