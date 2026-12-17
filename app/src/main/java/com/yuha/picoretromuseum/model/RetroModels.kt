package com.yuha.picoretromuseum.model

import kotlin.math.atan2
import kotlin.math.sqrt

/** Physical coordinate helper decoupled from Android/ECS runtime so domain logic is 100% unit-testable. */
data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
) {
    fun distanceTo(other: Vec3): Float {
        val dx = x - other.x
        val dy = y - other.y
        val dz = z - other.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun lengthSq(): Float = x * x + y * y + z * z

    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
}

enum class PlatformType(
    val displayName: String,
    val shortCode: String,
    val eraYear: String,
    val mediaLabel: String,
    val primaryColorHex: Long,
) {
    ALL("所有平台", "ALL", "1983-2004", "全库媒介", 0xFFFACC15),
    FC("Famicom / NES", "FC", "1983", "红白机卡带", 0xFFDC2626),
    GB("Game Boy", "GB", "1989", "灰砖卡带", 0xFF64748B),
    GBA("Game Boy Advance", "GBA", "2001", "掌机透卡", 0xFF6366F1),
    SFC("Super Famicom", "SFC", "1990", "超任卡带", 0xFF8B5CF6),
    MD("Mega Drive", "MD", "1988", "世嘉黑卡", 0xFF1F2937),
    PS1("PlayStation 1", "PS1", "1994", "黑色光盘", 0xFF94A3B8),
    N64("Nintendo 64", "N64", "1996", "灰壳厚卡", 0xFF334155),
    GBC("Game Boy Color", "GBC", "1998", "果冻彩卡", 0xFF7C3AED),
    ARCADE("Arcade 街机基板", "ARCADE", "1986-1999", "街机基板", 0xFFEA580C);

    companion object {
        val hardwareBays: List<PlatformType> = listOf(FC, SFC, GBC, GBA, MD, PS1, ARCADE)
        val chronologicalBays: List<PlatformType> = listOf(FC, ARCADE, MD, SFC, PS1, GBC, GBA)
    }
}

enum class LeftNavTab(val label: String, val showOnHome: Boolean) {
    BACK("返回", showOnHome = false),
    SERIES("系列", showOnHome = true),
    GENRE("类型", showOnHome = true),
    PUBLISHER("厂商", showOnHome = true),
    ALL_GAMES("全部游戏", showOnHome = true),
    FAVORITES("收藏", showOnHome = true),
    RECENT("最近", showOnHome = true),
    SETTINGS("设置", showOnHome = true);

    companion object {
        val homeOrder: List<LeftNavTab> = listOf(SERIES, GENRE, PUBLISHER, ALL_GAMES, FAVORITES, RECENT, SETTINGS)
        val libraryOrder: List<LeftNavTab> = listOf(BACK, SERIES, GENRE, PUBLISHER, ALL_GAMES, FAVORITES, RECENT, SETTINGS)
    }
}

enum class SettingsSection(
    val title: String,
    val subtitle: String,
    val icon: String,
) {
    ROM_DIR("ROM 目录", "本地游戏 ROM 扫描与平台子目录映射", "💾"),
    MEDIA_DIR("媒体包目录", "封面、3D 包装盒、预览视频与厂商徽标资源", "🎞"),
    ABOUT("关于", "应用介绍、空间交互特性与版本信息", "🏛");
}

enum class HomeTopFilter(val label: String) {
    ALL_GAMES("★ 全部游戏"),
    ALL_CONSOLES("全部主机 (7)"),
    HANDHELDS("经典掌机"),
    HOME_CONSOLES("家用主机"),
    ARCADE("街机 / 光盘")
}

enum class SpaceDisplayMode(val badgeLabel: String) {
    HOME_WALL_SHARED("Shared · 硬件展柜墙"),
    LIBRARY_SHARED("Shared · 三栏藏品馆"),
    WAIT_INSERT_FULL("Full MR · 客厅失重插卡"),
    PLAYING_FULL("Full MR · 客厅 3D 电视畅玩"),
    PLAYING_SHARED_DOCKED("Shared · 方案 A 合体共享窗"),
    STAR_RING_FULL("Full MR · 360° 立体星环"),
    ZERO_G_FULL("Full MR · 炸弹引爆失重"),
}

/** Physical screen glass curvature profile for 3D TV viewports. */
enum class ScreenCurvatureKind {
    FLAT,
    SPHERICAL_CRT,
    CYLINDRICAL_TRINITRON,
    CURVED_CONCAVE_IMAX,
}

/** Exact aperture & surface curvature coordinates relative to centered TV root in glTF (+Z front, +Y up). */
data class TvScreenSpec(
    val widthMeters: Float,
    val heightMeters: Float,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val baseZ: Float,
    val tiltPitchDeg: Float = 0f,
    val curvature: ScreenCurvatureKind,
    val bulgeMeters: Float,
)

/** Shared pure-Kotlin curved CRT / cinema surface equations & aspect-ratio sub-domain solver. */
object TvCurvedScreenMath {
    fun surfaceZ(
        uNorm: Float,
        vNorm: Float,
        curvature: ScreenCurvatureKind,
        bulgeMeters: Float,
    ): Float = when (curvature) {
        ScreenCurvatureKind.FLAT -> 0f
        ScreenCurvatureKind.SPHERICAL_CRT ->
            bulgeMeters * (1f - 0.55f * uNorm * uNorm - 0.45f * vNorm * vNorm)
        ScreenCurvatureKind.CYLINDRICAL_TRINITRON ->
            bulgeMeters * (1f - uNorm * uNorm)
        ScreenCurvatureKind.CURVED_CONCAVE_IMAX ->
            bulgeMeters * (uNorm * uNorm)
    }

    private val ALWAYS_PROPORTIONAL_TV_SKINS = setOf(
        TvSkinStyle.MODERN_SLIM_4_3,
        TvSkinStyle.GBA_GIANT_CONSOLE,
        TvSkinStyle.SWITCH_4_3,
        TvSkinStyle.GBC_GIANT_CONSOLE,
    )

    fun computeActiveSubDomain(
        baseRatio: Float,
        frameAspect: Float,
        aspectMode: AspectRatioMode,
        isPlayingVideo: Boolean,
        tvSkin: TvSkinStyle? = null,
        activePlatform: PlatformType? = null,
    ): Pair<Float, Float> {
        if (!isPlayingVideo) return 1f to 1f
        val safeBase = baseRatio.coerceAtLeast(0.2f)
        val safeFrame = frameAspect.coerceIn(0.6f, 2.4f)
        val forceProportional = activePlatform == PlatformType.GBA ||
            (tvSkin != null && tvSkin in ALWAYS_PROPORTIONAL_TV_SKINS)

        // Non-GBA games on classic CRT / Arcade / PSP / 2D screens stretch full-screen by default under ORIGINAL mode.
        if (!forceProportional && tvSkin != null && aspectMode == AspectRatioMode.ORIGINAL) {
            return 1f to 1f
        }

        val targetRatio = if (activePlatform == PlatformType.GBA) {
            // GBA games ALWAYS preserve authentic proportional aspect ratio on every display device.
            safeFrame
        } else {
            when (aspectMode) {
                AspectRatioMode.ORIGINAL -> safeFrame
                AspectRatioMode.RATIO_4_3 -> 4f / 3f
                AspectRatioMode.RATIO_16_9 -> 16f / 9f
                AspectRatioMode.INTEGER_SCALE -> safeFrame
            }
        }
        var sx = if (targetRatio < safeBase) (targetRatio / safeBase).coerceIn(0.32f, 1f) else 1f
        var sy = if (targetRatio > safeBase) (safeBase / targetRatio).coerceIn(0.32f, 1f) else 1f
        if (aspectMode == AspectRatioMode.INTEGER_SCALE) {
            sx *= 0.84f
            sy *= 0.84f
        }
        return sx to sy
    }
}

enum class TvSkinStyle(
    val displayName: String,
    val eraTag: String,
    val widthMeters: Float,
    val heightMeters: Float,
    val depthMeters: Float,
    val defaultDistanceMeters: Float,
    val bodyColorHex: Long,
    val accentColorHex: Long,
    val glbAssetName: String?,
    val screenSpec: TvScreenSpec,
) {
    CRT_PVM_1341(
        displayName = "索尼 PVM-1341",
        eraTag = "广播级监视器",
        widthMeters = 0.580f,
        heightMeters = 0.557f,
        depthMeters = 0.739f,
        defaultDistanceMeters = 1.25f,
        bodyColorHex = 0xFF3E4249,
        accentColorHex = 0xFF22C55E,
        glbAssetName = "tv_pvm_1341.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.451f,
            heightMeters = 0.349f,
            offsetX = 0.0001f,
            offsetY = 0.0448f,
            baseZ = 0.3335f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.CYLINDRICAL_TRINITRON,
            bulgeMeters = 0.0110f,
        ),
    ),
    CRT_TRINITRON(
        displayName = "索尼特丽珑",
        eraTag = "KV-1340E 复古米黄",
        widthMeters = 0.680f,
        heightMeters = 0.696f,
        depthMeters = 0.757f,
        defaultDistanceMeters = 1.35f,
        bodyColorHex = 0xFFB8A98C,
        accentColorHex = 0xFFE11D48,
        glbAssetName = "tv_trinitron.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.512f,
            heightMeters = 0.384f,
            offsetX = -0.0080f,
            offsetY = 0.0763f,
            baseZ = 0.3655f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.CYLINDRICAL_TRINITRON,
            bulgeMeters = 0.0135f,
        ),
    ),
    CRT_29_CLASSIC(
        displayName = "29寸黑CRT",
        eraTag = "90s 复古VHS/DVD",
        widthMeters = 0.760f,
        heightMeters = 0.833f,
        depthMeters = 0.845f,
        defaultDistanceMeters = 1.35f,
        bodyColorHex = 0xFF1A1D22,
        accentColorHex = 0xFF64748B,
        glbAssetName = "tv_crt_29.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.652f,
            heightMeters = 0.524f,
            offsetX = 0f,
            offsetY = 0.085f,
            baseZ = 0.3110f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.SPHERICAL_CRT,
            bulgeMeters = 0.0750f,
        ),
    ),
    CRT_WOOD_80S(
        displayName = "80s木纹CRT",
        eraTag = "双旋钮老彩电",
        widthMeters = 0.780f,
        heightMeters = 0.580f,
        depthMeters = 0.560f,
        defaultDistanceMeters = 1.35f,
        bodyColorHex = 0xFF5C3A21,
        accentColorHex = 0xFFD97706,
        glbAssetName = "tv_crt_wood_80s.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.548f,
            heightMeters = 0.384f,
            offsetX = -0.0579f,
            offsetY = -0.0438f,
            baseZ = 0.2285f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.SPHERICAL_CRT,
            bulgeMeters = 0.0345f,
        ),
    ),
    MODERN_SLIM_4_3(
        displayName = "现代超薄 16:9",
        eraTag = "16:9 客厅超薄",
        widthMeters = 1.280f,
        heightMeters = 0.741f,
        depthMeters = 0.137f,
        defaultDistanceMeters = 2.10f,
        bodyColorHex = 0xFF1E232C,
        accentColorHex = 0xFF38BDF8,
        glbAssetName = "tv_modern_slim_43.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 1.268f,
            heightMeters = 0.674f,
            offsetX = 0f,
            offsetY = 0.0276f,
            baseZ = 0.0102f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.FLAT,
            bulgeMeters = 0f,
        ),
    ),
    TABLETOP_ARCADE(
        displayName = "桌面街机",
        eraTag = "双打迷你框体",
        widthMeters = 0.512f,
        heightMeters = 0.741f,
        depthMeters = 0.627f,
        defaultDistanceMeters = 1.15f,
        bodyColorHex = 0xFF232730,
        accentColorHex = 0xFFF59E0B,
        glbAssetName = "tv_tabletop_arcade.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.342f,
            heightMeters = 0.2565f,
            offsetX = 0f,
            offsetY = 0.014f,
            baseZ = 0.1149f,
            tiltPitchDeg = -20.0f,
            curvature = ScreenCurvatureKind.SPHERICAL_CRT,
            bulgeMeters = 0.0139f,
        ),
    ),
    GBC_GIANT_CONSOLE(
        displayName = "巨型GBC",
        eraTag = "半透原子紫",
        widthMeters = 0.331f,
        heightMeters = 0.552f,
        depthMeters = 0.117f,
        defaultDistanceMeters = 1.10f,
        bodyColorHex = 0xFF7B6BB0,
        accentColorHex = 0xFFC4B5FD,
        glbAssetName = "tv_gbc_giant.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.214f,
            heightMeters = 0.172f,
            offsetX = 0f,
            offsetY = 0.138f,
            baseZ = 0.0442f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.FLAT,
            bulgeMeters = 0f,
        ),
    ),
    GBA_GIANT_CONSOLE(
        displayName = "巨型GBA",
        eraTag = "半透冰蓝放大",
        widthMeters = 0.901f,
        heightMeters = 0.511f,
        depthMeters = 0.184f,
        defaultDistanceMeters = 1.25f,
        bodyColorHex = 0xFF9BCBE0,
        accentColorHex = 0xFFE2E8F0,
        glbAssetName = "tv_gba_giant.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.363f,
            heightMeters = 0.229f,
            offsetX = 0f,
            offsetY = 0.0356f,
            baseZ = 0.0705f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.FLAT,
            bulgeMeters = 0f,
        ),
    ),
    PSP_GIANT_CONSOLE(
        displayName = "巨型PSP",
        eraTag = "钢琴漆 16:9",
        widthMeters = 1.060f,
        heightMeters = 0.468f,
        depthMeters = 0.163f,
        defaultDistanceMeters = 1.35f,
        bodyColorHex = 0xFF14161B,
        accentColorHex = 0xFF94A3B8,
        glbAssetName = "tv_psp_giant.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.594f,
            heightMeters = 0.333f,
            offsetX = 0f,
            offsetY = 0.0156f,
            baseZ = 0.0642f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.FLAT,
            bulgeMeters = 0f,
        ),
    ),
    SWITCH_4_3(
        displayName = "Switch 巨幕",
        eraTag = "红蓝 Joy-Con",
        widthMeters = 1.120f,
        heightMeters = 0.518f,
        depthMeters = 0.095f,
        defaultDistanceMeters = 1.45f,
        bodyColorHex = 0xFF1C1F26,
        accentColorHex = 0xFF00B8F0,
        glbAssetName = "tv_switch_43.glb",
        screenSpec = TvScreenSpec(
            widthMeters = 0.696f,
            heightMeters = 0.440f,
            offsetX = 0f,
            offsetY = 0.0005f,
            baseZ = 0.0292f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.FLAT,
            bulgeMeters = 0f,
        ),
    ),
    BORDERLESS_2D(
        displayName = "无边框纯 2D 模式",
        eraTag = "纯平面全铺",
        widthMeters = 1.20f,
        heightMeters = 0.72f,
        depthMeters = 0.01f,
        defaultDistanceMeters = 1.35f,
        bodyColorHex = 0xFF090D16,
        accentColorHex = 0xFF38BDF8,
        glbAssetName = null,
        screenSpec = TvScreenSpec(
            widthMeters = 1.200f,
            heightMeters = 0.720f,
            offsetX = 0f,
            offsetY = 0f,
            baseZ = 0.005f,
            tiltPitchDeg = 0f,
            curvature = ScreenCurvatureKind.FLAT,
            bulgeMeters = 0f,
        ),
    );

    fun defaultPlacement(): Vec3 {
        val defaultY = when (this) {
            MODERN_SLIM_4_3 -> 1.30f
            TABLETOP_ARCADE -> 1.08f
            else -> 1.18f
        }
        return Vec3(0f, defaultY, -defaultDistanceMeters)
    }

    /**
     * Padded 3D Volumetric container dimensions (width, height, depth in meters) matching this
     * TV / Handheld / Arcade / Projector Screen so PICO Volumetric windows fit tightly and scale uniformly.
     */
    fun volumetricContainerSizeMeters(uniformScale: Float = 1f): Triple<Float, Float, Float> {
        val s = uniformScale.coerceIn(0.55f, 2.20f)
        val padW = (widthMeters * 1.05f).coerceAtLeast(0.32f) * s
        val padH = (heightMeters * 1.06f).coerceAtLeast(0.30f) * s
        val padD = (depthMeters * 1.06f).coerceAtLeast(0.10f) * s
        return Triple(padW, padH, padD)
    }
}

enum class FilterMode(val label: String) {
    CRISP_PIXELS("原生像素"),
    CRT_SCANLINES("CRT 扫描线"),
    PHOSPHOR_GLOW("复古荧光"),
    LCD_DOT_MATRIX("掌机点阵"),
}

enum class AspectRatioMode(val label: String) {
    ORIGINAL("原始比例"),
    RATIO_4_3("4:3"),
    RATIO_16_9("16:9"),
    INTEGER_SCALE("整数倍点对点"),
}

enum class AudioRouteMode(val label: String) {
    TV_SPATIAL("📺 虚拟电视空间发声"),
    PICO_DIRECT("🎧 PICO 设备直出"),
}

enum class EasterEggType(val title: String, val subtitle: String) {
    FIGHTER_SQUADRON("复古战机编队破窗飞过", "像素战机拉光束弹幕击爆小飞碟 (+1000 PTS)"),
    MARIO_QUESTION_COIN("顶出金币雨的 3D「？」砖", "跃起顶砖迸发金币、无敌星与蘑菇"),
    PACMAN_CHASE("3D 吃豆人巡游追逐小鬼", "吃豆人沿玻璃窗口外围巡游吃豆"),
}

enum class EjectState(val statusText: String) {
    LOCKED_IN_SLOT("卡带已机械锁定于主机槽内（端起整机把玩不误退）"),
    CLOSE_RANGE_HOTSPOT_READY("近距 <35cm：12cm 放大拔卡热区已激活，上拔 >6cm 退游"),
    SUSPENDED_15CM_PAUSED("已向上弹出 +15cm 悬停暂停（原力拉走退游 / 推回 ≤10cm 恢复）"),
}

enum class DioramaTheme {
    // 30 Series Dioramas
    MEGAMAN_LAB,
    MARIO_PIPE_BLOCK,
    KIRBY_VORTEX,
    POKEMON_STADIUM,
    CASTLEVANIA_GOTHIC,
    ZELDA_PEDESTAL,
    FF_CRYSTAL_SHRINE,
    FIRE_EMBLEM_KEEP,
    METROID,
    MEGAMAN_X,
    MEGAMAN_ZERO,
    STREET_FIGHTER,
    RESIDENT_EVIL,
    CONTRA,
    DRAGON_QUEST,
    SONIC,
    KOF,
    METAL_SLUG,
    METAL_GEAR,
    SRW,
    ACE_ATTORNEY,
    KUNIO,
    DOUBLE_DRAGON,
    STREETS_OF_RAGE,
    WARIO,
    RHYTHM_HEAVEN,
    TALES_OF,
    DRAGON_BALL,
    TMNT,
    TETRIS,
    // 12 Newly Added Series Dioramas
    BOMBERMAN,
    YUGIOH,
    PACMAN,
    DONKEY_KONG,
    ADVANCE_WARS,
    FZERO,
    GOLDEN_SUN,
    HARVEST_MOON,
    ONE_PIECE,
    SPIDERMAN,
    RAYMAN,
    CRASH,
    // 16 Cross-Platform Legendary Series Dioramas
    MORTAL_KOMBAT,
    FATAL_FURY,
    BUBBLE_BOBBLE,
    PHANTASY_STAR,
    TOMB_RAIDER,
    SAMURAI_SHODOWN,
    PERSONA_SMT,
    GRADIUS,
    R_TYPE,
    SANGOKUSHI,
    CAPCOM_BEATEMUP,
    SHINOBI,
    ADVENTURE_ISLAND,
    NINJA_GAIDEN,
    GOLDEN_AXE,
    TEKKEN,
    // 15 Genre Dioramas
    GENRE_ACTION,
    GENRE_BEATEMUP,
    GENRE_SHOOTING,
    GENRE_SPORTS,
    GENRE_RPG,
    GENRE_FIGHTING,
    GENRE_STRATEGY,
    GENRE_TACTICS,
    GENRE_RACING,
    GENRE_PUZZLE,
    GENRE_SIMULATION,
    GENRE_ADVENTURE,
    GENRE_RHYTHM,
    GENRE_CASUAL,
    GENRE_BOARD,
    // 23 Publisher Monuments
    PUB_NINTENDO,
    PUB_SEGA,
    PUB_CAPCOM,
    PUB_KONAMI,
    PUB_SQUARE_ENIX,
    PUB_NAMCO,
    PUB_SNK,
    PUB_BANDAI,
    PUB_KOEI,
    PUB_ATLUS,
    PUB_HUDSON,
    PUB_TAITO,
    PUB_TECHNOS,
    PUB_IGS,
    PUB_TREASURE,
    PUB_SCE,
    PUB_ACTIVISION,
    PUB_UBISOFT,
    PUB_THQ,
    PUB_ATARI,
    PUB_EA,
    PUB_BANPRESTO,
    PUB_MARVELOUS,
    // 3 Special Utility Amiibos (Favorites + Recent + Cartridge Galaxy Universe)
    FAVORITES,
    RECENT,
    GALAXY_UNIVERSE,
}

data class SeriesDiorama(
    val id: String,
    val name: String,
    val pinyinInitials: String,
    val description: String,
    val animLabel: String,
    val dioramaTheme: DioramaTheme,
    val accentColorHex: Long,
    val baseColorHex: Long,
    val sampleCaptions: List<String>,
    val hasBespokeModel: Boolean = true,
)

data class GenreDiorama(
    val id: String,
    val name: String,
    val pinyinInitials: String,
    val description: String,
    val animLabel: String,
    val dioramaTheme: DioramaTheme,
    val accentColorHex: Long,
    val baseColorHex: Long,
    val sampleCaptions: List<String>,
)

data class PublisherMonument(
    val id: String,
    val name: String,
    val shortBadge: String,
    val pinyinInitials: String,
    val description: String,
    val animLabel: String,
    val dioramaTheme: DioramaTheme,
    val accentColorHex: Long,
    val baseColorHex: Long,
    val sampleCaptions: List<String>,
    val hasBespokeModel: Boolean = true,
)

/** Game catalog entry with built-in immutable taxonomy fields. Only [isFavorite] is user-editable. */
data class RetroGame(
    val id: String,
    val title: String,
    val englishTitle: String,
    val pinyinInitials: String,
    val isPureEnglish: Boolean,
    val platform: PlatformType,
    val seriesId: String,
    val genreId: String,
    val publisherId: String,
    val releaseYear: Int,
    val description: String,
    val boxColorHex: Long,
    val accentColorHex: Long,
    val cartColorHex: Long,
    val hasPreviewVideo: Boolean = true,
    val isMultiDisc: Boolean = false,
    val totalDiscs: Int = 1,
    val isFavorite: Boolean = false,
    val lastPlayedEpochMs: Long = 0L,
    val hardwareSerial: String = "",
    val romCrc32: String = "",
)

data class SaveSlotInfo(
    val slotIndex: Int,
    val savedAtLabel: String,
    val frameSummary: String,
    val paletteSeed: Long,
    val tickSnapshot: Int,
    val playerScoreSnapshot: Int,
    val thumbnailPath: String? = null,
)

/** Manages per-TV custom positions and Force-move distance bounds (0.65m .. 3.50m). */
data class TvPlacementManager(
    val customOffsets: Map<TvSkinStyle, Vec3> = emptyMap(),
) {
    companion object {
        const val MIN_VIEW_DISTANCE_M = 0.65f
        const val MAX_VIEW_DISTANCE_M = 3.50f
        const val MIN_HEIGHT_M = 0.65f
        const val MAX_HEIGHT_M = 2.20f
        const val MAX_SIDE_OFFSET_M = 1.80f
    }

    fun positionFor(skin: TvSkinStyle): Vec3 = customOffsets[skin] ?: skin.defaultPlacement()

    fun distanceMetersFor(skin: TvSkinStyle): Float {
        val p = positionFor(skin)
        return sqrt(p.x * p.x + p.z * p.z)
    }

    /** Computes Y-axis yaw rotation in degrees so moved TV always angles comfortably back toward user at origin. */
    fun yawFacingUserDeg(skin: TvSkinStyle): Float {
        val p = positionFor(skin)
        return Math.toDegrees(atan2(-p.x.toDouble(), -p.z.toDouble())).toFloat()
    }

    fun applyForceDrag(skin: TvSkinStyle, delta: Vec3): TvPlacementManager {
        val current = positionFor(skin)
        val raw = current + delta
        val clamped = Vec3(
            x = raw.x.coerceIn(-MAX_SIDE_OFFSET_M, MAX_SIDE_OFFSET_M),
            y = raw.y.coerceIn(MIN_HEIGHT_M, MAX_HEIGHT_M),
            z = raw.z.coerceIn(-MAX_VIEW_DISTANCE_M, -MIN_VIEW_DISTANCE_M),
        )
        return copy(customOffsets = customOffsets + (skin to clamped))
    }

    fun recenterToEraDefault(skin: TvSkinStyle): TvPlacementManager =
        copy(customOffsets = customOffsets - skin)

    /** Console coordinate when docked under the 3D TV in Scheme A Shared window. */
    fun dockedConsolePositionFor(skin: TvSkinStyle): Vec3 {
        val tv = positionFor(skin)
        return Vec3(
            x = tv.x,
            y = tv.y - skin.heightMeters * 0.5f - 0.14f,
            z = tv.z + 0.08f,
        )
    }
}

/** Physics thresholds verified in the development specification. */
object SpatialPhysicsRules {
    const val MAGNETIC_INSERT_THRESHOLD_M = 0.10f
    const val CLOSE_RANGE_HAND_RADIUS_M = 0.35f
    const val MAGNIFIED_SLOT_SPHERE_DIAMETER_M = 0.12f
    const val PULL_OUT_EXIT_THRESHOLD_M = 0.06f
    const val REMOTE_EJECT_LIFT_HEIGHT_M = 0.15f

    val DEFAULT_FULL_CONSOLE_POS = Vec3(0f, 0.86f, -0.50f)
    val DEFAULT_WAIT_CART_POS = Vec3(0f, 1.14f, -0.40f)

    fun shouldMagneticSnap(cartPos: Vec3, consoleSlotPos: Vec3): Boolean =
        cartPos.distanceTo(consoleSlotPos) <= MAGNETIC_INSERT_THRESHOLD_M

    fun isCloseRangeHotspotActive(handToConsoleDistanceM: Float, isConsoleHeld: Boolean): Boolean =
        isConsoleHeld || handToConsoleDistanceM < CLOSE_RANGE_HAND_RADIUS_M

    fun resolvePullOutRelease(pullUpMeters: Float): Boolean =
        pullUpMeters > PULL_OUT_EXIT_THRESHOLD_M
}
