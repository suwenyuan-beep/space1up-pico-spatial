package com.yuha.picoretromuseum.ui.planar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.yuha.picoretromuseum.model.LeftNavTab
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RedesignConstants
import com.yuha.picoretromuseum.model.Window2DLeftTab
import com.yuha.picoretromuseum.model.WindowNavLevel
import com.yuha.picoretromuseum.repository.MuseumCatalogRepository
import com.yuha.picoretromuseum.state.MuseumController
import kotlinx.coroutines.delay

private val AZ_LETTERS = ('A'..'Z').map { it.toString() }

/**
 * Detached upper Planar toolbar split into 3 independent floating glass capsules
 * (Left: Back | Center: Filter / Breadcrumb | Right: Search + A-Z) with zero wasted bar space.
 */
@Composable
fun TopBarPanel(
    controller: MuseumController,
    homePlatform: PlatformType,
    onSelectHomePlatform: (PlatformType) -> Unit,
) {
    var azExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(controller.windowNavLevel, controller.selectedPlatform) {
        if (controller.azBuffer.isEmpty()) {
            azExpanded = false
        }
    }

    Box(
        modifier = Modifier
            .width(PlanarLayoutSpec.TOP_BAR_WIDTH)
            .wrapContentHeight(),
        contentAlignment = Alignment.Center,
    ) {
        when (controller.windowNavLevel) {
            WindowNavLevel.HOME_TIMELINE -> TimelineTopBar(
                activePlatform = homePlatform,
                onSelectPlatform = onSelectHomePlatform,
            )
            WindowNavLevel.CATEGORY_AMIIBO -> CategoryTopBar(
                controller = controller,
                azExpanded = azExpanded,
                onToggleAz = { azExpanded = !azExpanded },
                onBackHome = {
                    azExpanded = false
                    controller.windowLeftTab = Window2DLeftTab.PLATFORMS
                    controller.clearAllFilters()
                    controller.windowNavLevel = WindowNavLevel.HOME_TIMELINE
                },
            )
            WindowNavLevel.GAME_DETAIL,
            WindowNavLevel.FAVORITES_LIST,
            WindowNavLevel.HISTORY_LIST,
            -> GameListTopBar(
                controller = controller,
                azExpanded = azExpanded,
                onToggleAz = { azExpanded = !azExpanded },
                onBack = {
                    azExpanded = false
                    if (controller.windowNavLevel == WindowNavLevel.GAME_DETAIL) {
                        controller.returnFromGameDetailToCategory()
                    } else {
                        controller.windowLeftTab = Window2DLeftTab.PLATFORMS
                        controller.clearAllFilters()
                        controller.windowNavLevel = WindowNavLevel.HOME_TIMELINE
                    }
                },
            )
            WindowNavLevel.SETTINGS -> SettingsTopBar(
                controller = controller,
                onBack = {
                    azExpanded = false
                    controller.returnFromSettings2D()
                },
            )
            WindowNavLevel.PLAYING_2D -> Unit
        }
    }
}

@Composable
private fun FloatingTopCapsule(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .planarGlassCard(cornerRadius = 99.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun TopBackButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "← 返回",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
private fun TimelineTopBar(
    activePlatform: PlatformType,
    onSelectPlatform: (PlatformType) -> Unit,
) {
    val bays = PlatformType.chronologicalBays
    var hoveredPlatform by remember { mutableStateOf<PlatformType?>(null) }
    val latestOnSelect by rememberUpdatedState(onSelectPlatform)
    val latestActive by rememberUpdatedState(activePlatform)

    LaunchedEffect(hoveredPlatform) {
        val target = hoveredPlatform ?: return@LaunchedEffect
        delay(150L)
        if (hoveredPlatform == target && target != latestActive) {
            latestOnSelect(target)
        }
    }

    Row(
        modifier = Modifier
            .wrapContentWidth()
            .planarGlassCard(cornerRadius = 26.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        bays.forEach { platform ->
            val selected = platform == activePlatform
            val hovered = hoveredPlatform == platform
            val highlighted = selected || hovered
            val theme = homePlatformThemeSpec(platform)
            val pillShape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .clip(pillShape)
                    .spatialHoverEffect(SpatialHoverStyle.Highlight)
                    .then(
                        if (highlighted) {
                            Modifier
                                .background(Brush.horizontalGradient(theme.pillFillColors.map(::Color)))
                                .border(
                                    width = 1.6.dp,
                                    brush = Brush.horizontalGradient(theme.pillBorderColors.map(::Color)),
                                    shape = pillShape,
                                )
                        } else {
                            Modifier
                                .background(PlanarColors.SurfaceSoft)
                                .border(1.dp, PlanarColors.BorderSoft, pillShape)
                        },
                    )
                    .pointerInput(platform) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Enter,
                                    PointerEventType.Move,
                                    -> hoveredPlatform = platform
                                    PointerEventType.Exit -> {
                                        if (hoveredPlatform == platform) {
                                            hoveredPlatform = null
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .clickable { onSelectPlatform(platform) }
                    .padding(horizontal = 15.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = theme.eraCode,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = platform.shortCode,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (highlighted) Color.White else PlanarColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun CategoryTopBar(
    controller: MuseumController,
    azExpanded: Boolean,
    onToggleAz: () -> Unit,
    onBackHome: () -> Unit,
) {
    val platform = controller.selectedPlatform
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Pill 1 (Left): Dedicated Back + platform badge
            FloatingTopCapsule {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TopBackButton(onClick = onBackHome)
                    Text(
                        text = platform.shortCode,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PlanarColors.AccentCyan,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
            }

            // Pill 2 (Center): Dedicated Filter Selector [全部 | 系列 | 类型 | 厂商]
            FloatingTopCapsule {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PlanarPillButton(label = "全部", selected = false) {
                        controller.scopedSeriesId = null
                        controller.scopedGenreId = null
                        controller.scopedPublisherId = null
                        controller.switchLeftTab(LeftNavTab.ALL_GAMES)
                        controller.windowNavLevel = WindowNavLevel.GAME_DETAIL
                    }
                    listOf(
                        LeftNavTab.SERIES to "系列",
                        LeftNavTab.GENRE to "类型",
                        LeftNavTab.PUBLISHER to "厂商",
                    ).forEach { (tab, title) ->
                        PlanarPillButton(
                            label = title,
                            selected = controller.activeTab == tab,
                        ) {
                            controller.selectedSeriesId = ""
                            controller.selectedPublisherId = ""
                            controller.switchLeftTab(tab)
                        }
                    }
                }
            }

            // Pill 3 (Right): Dedicated Search + A-Z Toggle
            FloatingTopCapsule {
                SearchBoxWithAzToggle(
                    controller = controller,
                    azExpanded = azExpanded,
                    onToggleAz = onToggleAz,
                )
            }
        }

        if (azExpanded) {
            AzQuickFilterStrip(controller = controller)
        }
    }
}

@Composable
private fun GameListTopBar(
    controller: MuseumController,
    azExpanded: Boolean,
    onToggleAz: () -> Unit,
    onBack: () -> Unit,
) {
    val isFavorites = controller.windowNavLevel == WindowNavLevel.FAVORITES_LIST
    val isHistory = controller.windowNavLevel == WindowNavLevel.HISTORY_LIST
    val breadcrumb = when {
        isFavorites -> "我的收藏 (${controller.favoriteGamesCapped().size}/${RedesignConstants.MAX_FAVORITES})"
        isHistory -> "游戏历史 (${controller.recentGamesCapped().size}/${RedesignConstants.MAX_HISTORY})"
        else -> when {
            controller.scopedSeriesId != null -> MuseumCatalogRepository.seriesNameById(controller.scopedSeriesId!!)
            controller.scopedGenreId != null -> MuseumCatalogRepository.genreNameById(controller.scopedGenreId!!)
            controller.scopedPublisherId != null -> MuseumCatalogRepository.publisherNameById(controller.scopedPublisherId!!)
            else -> "全部游戏"
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Pill 1 (Left): Back + platform badge (consistent with CategoryTopBar!)
            FloatingTopCapsule {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TopBackButton(onClick = onBack)
                    if (!isFavorites && !isHistory) {
                        Text(
                            text = controller.selectedPlatform.shortCode,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PlanarColors.AccentCyan,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                }
            }

            // Pill 2 (Center): Breadcrumb
            FloatingTopCapsule {
                Text(
                    text = breadcrumb,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = PlanarColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            // Pill 3 (Right): Search + A-Z
            FloatingTopCapsule {
                SearchBoxWithAzToggle(
                    controller = controller,
                    azExpanded = azExpanded,
                    onToggleAz = onToggleAz,
                )
            }
        }

        if (azExpanded) {
            AzQuickFilterStrip(controller = controller)
        }
    }
}

@Composable
private fun SettingsTopBar(
    controller: MuseumController,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FloatingTopCapsule {
            TopBackButton(onClick = onBack)
        }
        FloatingTopCapsule {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    0 to "💾 本地 ROM",
                    1 to "🎮 手柄按键",
                    2 to "🌌 空间参数",
                ).forEach { (idx, label) ->
                    PlanarPillButton(
                        label = label,
                        selected = controller.settings2DTab == idx,
                    ) { controller.settings2DTab = idx }
                }
            }
        }
        Box(modifier = Modifier.width(86.dp))
    }
}

@Composable
private fun SearchBoxWithAzToggle(
    controller: MuseumController,
    azExpanded: Boolean,
    onToggleAz: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(210.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(PlanarColors.SurfaceSoft)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(99.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = controller.keywordQuery,
                onValueChange = { controller.updateKeywordQuery(it) },
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(PlanarColors.AccentCyan),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (controller.keywordQuery.isEmpty()) {
                            val hint = if (controller.azBuffer.isEmpty()) "🔍 搜索游戏 / 拼音..." else "A-Z: ${controller.azBuffer}"
                            Text(
                                text = hint,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
        if (controller.azBuffer.isNotEmpty() || controller.keywordQuery.isNotEmpty()) {
            PlanarPillButton(label = "✕", accentColor = Color(0x88EF4444)) {
                controller.clearSearchOnly()
            }
        }
        PlanarPillButton(
            label = if (controller.azBuffer.isNotEmpty()) "A-Z:${controller.azBuffer}" else "A-Z",
            selected = azExpanded || controller.azBuffer.isNotEmpty(),
            onClick = onToggleAz,
        )
    }
}

@Composable
private fun AzQuickFilterStrip(controller: MuseumController) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .planarGlassCard(cornerRadius = 18.dp)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AZ_LETTERS.forEach { ch ->
            val active = controller.azBuffer.endsWith(ch) || controller.azBuffer == ch
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .spatialHoverEffect(SpatialHoverStyle.Highlight)
                    .background(if (active) PlanarColors.SurfaceSelected else PlanarColors.SurfaceSoft)
                    .border(
                        width = 1.dp,
                        color = if (active) PlanarColors.BorderActive else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .clickable { controller.appendAzLetter(ch) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ch,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) Color.White else Color.White.copy(alpha = 0.88f),
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (controller.azBuffer.isNotEmpty()) Color(0x88EF4444) else PlanarColors.SurfaceSoft)
                .clickable { controller.clearSearchOnly() }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "清空", fontSize = 10.5.sp, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}
