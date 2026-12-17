package com.yuha.picoretromuseum.repository

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.model.GenreDiorama
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.PublisherMonument
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.SeriesDiorama
import java.io.File

data class PagedResult<T>(
    val items: List<T>,
    val currentPage: Int,
    val totalPages: Int,
    val totalItems: Int,
)

object MuseumCatalogRepository {
    const val PAGE_SIZE = 8

    @Volatile
    private var sqliteLoaded = false

    private val seriesAliasToCanonical: Map<String, String> = mapOf(
        "series_1" to "series_340",
        "series_2" to "series_105",
        "series_3" to "series_125",
        "series_4" to "series_186",
        "series_5" to "series_130",
        "series_6" to "series_166",
        "series_7" to "series_192",
        "series_8" to "series_227",
        "series_10" to "series_217",
        "series_11" to "series_293",
        "series_12" to "series_244",
        "series_13" to "series_355",
        "series_14" to "series_71",
        "series_15" to "series_264",
        "series_16" to "series_174",
        "series_17" to "series_89",
        "series_19" to "series_307",
        "series_20" to "series_318",
        "series_21" to "series_393",
        "series_22" to "series_80",
        "series_24" to "series_391",
        "series_25" to "series_280",
        "series_26" to "series_50",
        "series_27" to "series_38",
        "series_28" to "series_155",
        "series_bomberman" to "series_229",
        "series_yugioh" to "series_223",
        "series_pacman" to "series_88",
        "series_donkey_kong" to "series_92",
        "series_advance_wars" to "series_350",
        "series_fzero" to "series_8",
        "series_golden_sun" to "series_363",
        "series_harvest_moon" to "series_233",
        "series_one_piece" to "series_221",
        "series_spiderman" to "series_290",
        "series_rayman" to "series_332",
        "series_crash" to "series_84",
    )

    private val publisherAliasToCanonical: Map<String, String> = mapOf(
        "pub_nintendo" to "pub_414",
        "pub_capcom" to "pub_109",
        "pub_konami" to "pub_339",
        "pub_sega" to "pub_483",
        "pub_square_enix" to "pub_532",
        "pub_snk" to "pub_488",
        "pub_namco" to "pub_78",
        "pub_koei" to "pub_337",
        "pub_atlus" to "pub_58",
        "pub_hudson" to "pub_269",
        "pub_taito" to "pub_561",
        "pub_treasure" to "pub_590",
        "pub_activision" to "pub_15",
        "pub_ubisoft" to "pub_595",
        "pub_thq" to "pub_557",
        "pub_atari" to "pub_53",
        "pub_ea" to "pub_183",
        "pub_banpresto" to "pub_84",
        "pub_marvelous" to "pub_373",
    )

    fun canonicalSeriesId(raw: String): String =
        if (raw.isBlank()) "" else seriesAliasToCanonical[raw] ?: raw

    fun canonicalPublisherId(raw: String): String =
        if (raw.isBlank()) "" else publisherAliasToCanonical[raw] ?: raw

    private val defaultSeriesList: List<SeriesDiorama> = listOf(
        SeriesDiorama(
            id = "megaman",
            name = "洛克人系列",
            pinyinInitials = "LKRXL",
            description = "Capcom 标志性横版动作系列，涵盖元祖、X、Zero 与 EXE 时代。底座配 E 能量罐与安全帽敌人小剧场。",
            animLabel = "蓄力连射 · 小剧场",
            dioramaTheme = DioramaTheme.MEGAMAN_LAB,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF1E3A8A,
            sampleCaptions = listOf("FC · 洛克人 2", "SFC · 洛克人 X", "GBA · 洛克人 Zero 3", "GBA · 洛克人 EXE 6"),
        ),
        SeriesDiorama(
            id = "mario",
            name = "超级马力欧系列",
            pinyinInitials = "CJMLO",
            description = "跨越红白机、超任与 GBA 的平台跳跃传奇。绿草红砖水管食人花旁跃起顶击「?」砖蹦出金币与红蘑菇。",
            animLabel = "管道食人花顶砖",
            dioramaTheme = DioramaTheme.MARIO_PIPE_BLOCK,
            accentColorHex = 0xFF4ADE80,
            baseColorHex = 0xFF166534,
            sampleCaptions = listOf("FC · 超级马力欧兄弟 3", "SFC · 超级马力欧世界", "N64 · 马力欧 64", "GBA · 耀西岛"),
        ),
        SeriesDiorama(
            id = "kirby",
            name = "星之卡比系列",
            pinyinInitials = "XZKB",
            description = "HAL 研究所打造的粉色梦幻吞噬动作名作。云朵星台上鼓腮大口吸气卷入星星、糖果与番茄。",
            animLabel = "漩涡吸星",
            dioramaTheme = DioramaTheme.KIRBY_VORTEX,
            accentColorHex = 0xFFF472B6,
            baseColorHex = 0xFF6D28D9,
            sampleCaptions = listOf("GB · 星之卡比", "FC · 梦之泉物语", "GBA · 镜之大迷宫", "GBA · 梦之泉蒂拉克丝"),
        ),
        SeriesDiorama(
            id = "pokemon",
            name = "宝可梦系列",
            pinyinInitials = "BKMXL",
            description = "丰缘与关都地区收集对战经典。道馆展台上精灵球弹开迸发进化辉光，伴生闪电尾迹与属性宝石。",
            animLabel = "道馆进化辉光",
            dioramaTheme = DioramaTheme.POKEMON_STADIUM,
            accentColorHex = 0xFFFACC15,
            baseColorHex = 0xFF047857,
            sampleCaptions = listOf("GB · 宝可梦 红/绿", "GBC · 宝可梦 水晶", "GBA · 宝可梦 绿宝石", "GBA · 火红/叶绿"),
        ),
        SeriesDiorama(
            id = "castlevania",
            name = "恶魔城系列",
            pinyinInitials = "EMCXL",
            description = "Konami 哥特风银河恶魔城巅峰谱系。血月钟楼石阶上双烛台摇曳，蝙蝠振翅盘旋十字圣印。",
            animLabel = "血月钟楼",
            dioramaTheme = DioramaTheme.CASTLEVANIA_GOTHIC,
            accentColorHex = 0xFFEF4444,
            baseColorHex = 0xFF581C87,
            sampleCaptions = listOf("PS1 · 月下夜想曲", "GBA · 晓月圆舞曲", "GBA · 白夜协奏曲", "MD · 血统"),
        ),
        SeriesDiorama(
            id = "zelda",
            name = "塞尔达传说系列",
            pinyinInitials = "SEDCS",
            description = "海拉鲁勇者传世史诗。森林神坛上大师之剑与海拉鲁盾镇守发光黄金三角神力。",
            animLabel = "大师剑圣台",
            dioramaTheme = DioramaTheme.ZELDA_PEDESTAL,
            accentColorHex = 0xFFFDE047,
            baseColorHex = 0xFF065F46,
            sampleCaptions = listOf("SFC · 众神的三角力量", "GBC · 织梦岛 DX", "N64 · 时之笛", "GBA · 缩小帽"),
        ),
        SeriesDiorama(
            id = "finalfantasy",
            name = "最终幻想系列",
            pinyinInitials = "ZZHX",
            description = "史克威尔水晶物语与策略战棋丰碑。魔晄水晶神坛斜倚破坏剑并环绕魔石光球。",
            animLabel = "魔晄水晶神坛",
            dioramaTheme = DioramaTheme.FF_CRYSTAL_SHRINE,
            accentColorHex = 0xFF7DD3FC,
            baseColorHex = 0xFF0F172A,
            sampleCaptions = listOf("SFC · 最终幻想 VI", "PS1 · 最终幻想 VII", "GBA · 最终幻想战略版 A", "GBA · FF IV/V/VI"),
        ),
        SeriesDiorama(
            id = "fireemblem",
            name = "火焰之纹章系列",
            pinyinInitials = "HYZWZ",
            description = "加贺昭三与 IS 打造的战棋策略殿堂。王城棋盘要塞上迎风飘扬战旗与双圣剑辉映圣徽盾。",
            animLabel = "圣徽棋盘要塞",
            dioramaTheme = DioramaTheme.FIRE_EMBLEM_KEEP,
            accentColorHex = 0xFFFBBF24,
            baseColorHex = 0xFF991B1B,
            sampleCaptions = listOf("FC · 外传", "SFC · 圣战之系谱", "GBA · 烈火之剑", "GBA · 圣魔之光石"),
        ),
        SeriesDiorama(
            id = "metroid",
            name = "密特罗德系列",
            pinyinInitials = "MTLD",
            description = "探索神秘异星与宇宙海盗巢穴的科幻银河恶魔城鼻祖，萨姆斯能量装甲与悬浮水母威慑全场。",
            animLabel = "能量罐与浮游水母",
            dioramaTheme = DioramaTheme.METROID,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF7C2D12,
            sampleCaptions = listOf("SFC · 超级密特罗德", "GBA · 密特罗德 融合", "GBA · 零点任务"),
        ),
        SeriesDiorama(
            id = "megaman_x",
            name = "洛克人 X 系列",
            pinyinInitials = "LKRX",
            description = "面向未来的思考型机器人动作名作，冲刺蹬墙与装甲胶囊开启高速战斗篇章。",
            animLabel = "脉冲光刃蓄力",
            dioramaTheme = DioramaTheme.MEGAMAN_X,
            accentColorHex = 0xFF60A5FA,
            baseColorHex = 0xFF1D4ED8,
            sampleCaptions = listOf("SFC · 洛克人 X", "SFC · 洛克人 X2", "PS1 · 洛克人 X4"),
        ),
        SeriesDiorama(
            id = "megaman_zero",
            name = "洛克人 Zero 系列",
            pinyinInitials = "LKRZERO",
            description = "红衣战神杰洛手持 Z 光剑斩破新阿卡迪亚阴谋，GBA 最具操作张力的硬核动作标杆。",
            animLabel = "Z 光剑斩击",
            dioramaTheme = DioramaTheme.MEGAMAN_ZERO,
            accentColorHex = 0xFFEF4444,
            baseColorHex = 0xFF991B1B,
            sampleCaptions = listOf("GBA · 洛克人 Zero", "GBA · 洛克人 Zero 3", "GBA · 洛克人 Zero 4"),
        ),
        SeriesDiorama(
            id = "contra",
            name = "魂斗罗系列",
            pinyinInitials = "HDL",
            description = "红蓝战士并肩突入异形要塞，S 散弹与经典 30 命秘技铭刻一代街机红白机记忆。",
            animLabel = "火力散射突击",
            dioramaTheme = DioramaTheme.CONTRA,
            accentColorHex = 0xFFFB923C,
            baseColorHex = 0xFF7F1D1D,
            sampleCaptions = listOf("FC · 魂斗罗", "FC · 超级魂斗罗", "MD · 铁血兵团"),
        ),
        SeriesDiorama(
            id = "sonic",
            name = "刺猬索尼克系列",
            pinyinInitials = "CWSNK",
            description = "世嘉高速蓝色刺猬穿行碧绿山丘大回环，收集音速金环冲破机械蛋头博士防线。",
            animLabel = "音速金环回旋",
            dioramaTheme = DioramaTheme.SONIC,
            accentColorHex = 0xFF3B82F6,
            baseColorHex = 0xFF1E3A8A,
            sampleCaptions = listOf("MD · 刺猬索尼克 2", "GBA · 索尼克 Advance"),
        ),
        SeriesDiorama(
            id = "kof",
            name = "拳皇 KOF 系列",
            pinyinInitials = "QHKOF",
            description = "SNK 梦幻 3v3 团队格斗巅峰，苍蓝与赤红烈焰交织街机厅永恒对决。",
            animLabel = "苍炎赤焰对决",
            dioramaTheme = DioramaTheme.KOF,
            accentColorHex = 0xFF60A5FA,
            baseColorHex = 0xFF0C4A6E,
            sampleCaptions = listOf("ARCADE · 拳皇 97", "ARCADE · 拳皇 98", "GBA · 拳皇 EX2"),
        ),
        SeriesDiorama(
            id = "metal_slug",
            name = "合金弹头系列",
            pinyinInitials = "HJDT",
            description = "极致像素手绘战车 SV-001 跃起开火，幽默夸张与密集弹幕并存的横版动作传奇。",
            animLabel = "SV-001 战车齐射",
            dioramaTheme = DioramaTheme.METAL_SLUG,
            accentColorHex = 0xFFFACC15,
            baseColorHex = 0xFF334155,
            sampleCaptions = listOf("ARCADE · 合金弹头 X", "ARCADE · 合金弹头 3", "GBA · 合金弹头 A"),
        ),
        SeriesDiorama(
            id = "srw",
            name = "超级机器人大战系列",
            pinyinInitials = "CJJQRDZ",
            description = "跨作品机甲英雄集结出击，热血精神指令与必杀技演出引爆战棋舞台。",
            animLabel = "机甲蓄力出击",
            dioramaTheme = DioramaTheme.SRW,
            accentColorHex = 0xFFFDA4AF,
            baseColorHex = 0xFF881337,
            sampleCaptions = listOf("GBA · 机战 A", "GBA · 机战 OG", "GBA · 机战 J"),
        ),
        SeriesDiorama(
            id = "kunio",
            name = "热血系列",
            pinyinInitials = "RXXL",
            description = "国夫君与白兰高校不良少年的爆笑热血物语，足球格斗躲避球样样精通。",
            animLabel = "热血爆裂必杀踢",
            dioramaTheme = DioramaTheme.KUNIO,
            accentColorHex = 0xFFF87171,
            baseColorHex = 0xFF15803D,
            sampleCaptions = listOf("FC · 热血物语", "FC · 热血足球", "GBA · 热血物语 EX"),
        ),
        SeriesDiorama(
            id = "tetris",
            name = "俄罗斯方块系列",
            pinyinInitials = "ELSFK",
            description = "跨越机种与年代的全球第一消除神话，七色方阵在机械节奏中无缝落位。",
            animLabel = "霓虹七色消行",
            dioramaTheme = DioramaTheme.TETRIS,
            accentColorHex = 0xFFA3E635,
            baseColorHex = 0xFF334155,
            sampleCaptions = listOf("GB · 俄罗斯方块", "GBA · 俄罗斯方块世界"),
        ),
    )

    private val defaultGenreList: List<GenreDiorama> = listOf(
        GenreDiorama(
            id = "act",
            name = "动作类 Action",
            pinyinInitials = "DZL",
            description = "横版过关、动作冒险与高速清版名作。内置属性不可更改，受左上角平台下拉实时过滤。",
            animLabel = "熔岩武道斩击",
            dioramaTheme = DioramaTheme.GENRE_ACTION,
            accentColorHex = 0xFFFB923C,
            baseColorHex = 0xFF991B1B,
            sampleCaptions = listOf("FC · 魂斗罗", "GBA · 洛克人 Zero 3", "GBA · 晓月圆舞曲"),
        ),
        GenreDiorama(
            id = "rpg",
            name = "角色扮演 RPG",
            pinyinInitials = "JSBY",
            description = "史诗剧情、回合制战斗与怪物养成。鎏金宝箱开启悬浮水晶圣剑与红蓝药水魔法阵。",
            animLabel = "鎏金宝箱圣剑",
            dioramaTheme = DioramaTheme.GENRE_RPG,
            accentColorHex = 0xFFA78BFA,
            baseColorHex = 0xFF4C1D95,
            sampleCaptions = listOf("GBA · 黄金太阳", "GBA · 宝可梦 绿宝石", "PS1 · 最终幻想 VII"),
        ),
        GenreDiorama(
            id = "stg",
            name = "射击类 Shooting",
            pinyinInitials = "SJL",
            description = "纵横卷轴弹幕名作与经典光枪街机。航母甲板上像素战机拉出激光弹幕击爆 UFO。",
            animLabel = "航母甲板弹幕",
            dioramaTheme = DioramaTheme.GENRE_SHOOTING,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF1E3A8A,
            sampleCaptions = listOf("FC · 沙罗曼蛇", "ARCADE · 怒首领蜂", "MD · 闪电出击 IV"),
        ),
        GenreDiorama(
            id = "slg",
            name = "策略战棋 Strategy",
            pinyinInitials = "CLZQ",
            description = "走格子排兵布阵与回合运筹帷幄。六角战棋沙盘耸立高塔、金色骑士棋与行军轨迹。",
            animLabel = "六角战棋攻城",
            dioramaTheme = DioramaTheme.GENRE_STRATEGY,
            accentColorHex = 0xFFFDE68A,
            baseColorHex = 0xFF78350F,
            sampleCaptions = listOf("GBA · 火焰之纹章", "GBA · 高级大战争", "GBA · 最终幻想战略版"),
        ),
        GenreDiorama(
            id = "ftg",
            name = "格斗类 Fighting",
            pinyinInitials = "GDL",
            description = "热血搓招、1v1 对决与街机厅辉煌回忆。道场木台上红蓝龙拳激烈碰撞迸发 KO。",
            animLabel = "道场龙拳激撞",
            dioramaTheme = DioramaTheme.GENRE_FIGHTING,
            accentColorHex = 0xFFEF4444,
            baseColorHex = 0xFF7F1D1D,
            sampleCaptions = listOf("ARCADE · 拳皇 97", "SFC · 街头霸王 2 Turbo", "PS1 · 铁拳 3"),
        ),
        GenreDiorama(
            id = "spg",
            name = "体育类 Sports",
            pinyinInitials = "TYL",
            description = "绿茵绝杀、篮球灌篮与热血运动会。绿茵球门网前耸立金杯并飞过带火轨迹的足球。",
            animLabel = "绿茵金杯夺冠",
            dioramaTheme = DioramaTheme.GENRE_SPORTS,
            accentColorHex = 0xFF34D399,
            baseColorHex = 0xFF065F46,
            sampleCaptions = listOf("FC · 热血足球", "GBA · 马力欧网球", "MD · NBA Jam"),
        ),
        GenreDiorama(
            id = "rcg",
            name = "竞速赛车 Racing",
            pinyinInitials = "JSSC",
            description = "F-Zero 高速反重力、马车道具战与湾岸漂移。红白路肩倾斜弯道旁方格旗迎风飘动。",
            animLabel = "倾斜弯道漂移",
            dioramaTheme = DioramaTheme.GENRE_RACING,
            accentColorHex = 0xFF7DD3FC,
            baseColorHex = 0xFF0C4A6E,
            sampleCaptions = listOf("SFC · F-Zero", "N64 · 马力欧赛车 64", "PS1 · 山脊赛车 R4"),
        ),
        GenreDiorama(
            id = "puz",
            name = "益智解谜 Puzzle",
            pinyinInitials = "YZJM",
            description = "俄罗斯方块、噗哟噗哟与迷宫解谜烧脑名作。金蓝咬合机械齿轮托举发光方阵与灵光。",
            animLabel = "机械齿轮魔方",
            dioramaTheme = DioramaTheme.GENRE_PUZZLE,
            accentColorHex = 0xFFF472B6,
            baseColorHex = 0xFF831843,
            sampleCaptions = listOf("GB · 俄罗斯方块", "SFC · 耀西的曲奇", "GBA · 牧场物语"),
        ),
        GenreDiorama(
            id = "beatemup",
            name = "街机清版 Beat'em Up",
            pinyinInitials = "JJQB",
            description = "双截龙、怒之铁拳与快打旋风领衔的街头横版清版铁拳狂潮。",
            animLabel = "街头铁拳突击",
            dioramaTheme = DioramaTheme.GENRE_BEATEMUP,
            accentColorHex = 0xFFFB923C,
            baseColorHex = 0xFF7C2D12,
            sampleCaptions = listOf("ARCADE · 快打旋风", "MD · 怒之铁拳 2"),
        ),
        GenreDiorama(
            id = "sim",
            name = "模拟经营 Simulation",
            pinyinInitials = "MNJY",
            description = "牧场耕作、城市建设与生活模拟箱庭世界，慢节奏治愈经营。",
            animLabel = "风车木屋牧场",
            dioramaTheme = DioramaTheme.GENRE_SIMULATION,
            accentColorHex = 0xFF34D399,
            baseColorHex = 0xFF065F46,
            sampleCaptions = listOf("GBA · 牧场物语", "SFC · 模拟城市"),
        ),
        GenreDiorama(
            id = "avg",
            name = "文字推理 Adventure",
            pinyinInitials = "WZTL",
            description = "逆转裁判、侦探推理与互动叙事殿堂，在法庭与谜案中指证真相。",
            animLabel = "异议法庭侦探",
            dioramaTheme = DioramaTheme.GENRE_ADVENTURE,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF0C4A6E,
            sampleCaptions = listOf("GBA · 逆转裁判", "GBA · 逆转裁判 3"),
        ),
        GenreDiorama(
            id = "rhythm",
            name = "音乐节奏 Rhythm",
            pinyinInitials = "YYJZ",
            description = "节拍节律、合唱团与聚会音游狂欢，随节拍律动点亮舞台。",
            animLabel = "节拍聚会舞台",
            dioramaTheme = DioramaTheme.GENRE_RHYTHM,
            accentColorHex = 0xFFE879F9,
            baseColorHex = 0xFF581C87,
            sampleCaptions = listOf("GBA · 节奏天国", "PS1 · 动感小子"),
        ),
    )

    private val defaultPublisherList: List<PublisherMonument> = listOf(
        PublisherMonument(
            id = "nintendo",
            name = "任天堂 Nintendo",
            shortBadge = "Nintendo",
            pinyinInitials = "RTT",
            description = "任天堂第一方黄金典藏。博物馆大理石台座环绕红白机手柄、发光「?」砖、金币与无敌星。",
            animLabel = "红白手柄+星币环绕",
            dioramaTheme = DioramaTheme.PUB_NINTENDO,
            accentColorHex = 0xFFEF4444,
            baseColorHex = 0xFF7F1D1D,
            sampleCaptions = listOf("FC · 超级马力欧 3", "GBA · 缩小帽", "N64 · 时之笛"),
        ),
        PublisherMonument(
            id = "sega",
            name = "世嘉 SEGA",
            shortBadge = "SEGA",
            pinyinInitials = "SJ",
            description = "高速蓝色刺猬与街机黄金时代的缔造者。标志旁高速盘旋音速金环与混沌翡翠宝石。",
            animLabel = "音速金环与宝石",
            dioramaTheme = DioramaTheme.PUB_SEGA,
            accentColorHex = 0xFF60A5FA,
            baseColorHex = 0xFF1E3A8A,
            sampleCaptions = listOf("MD · 刺猬索尼克 2", "MD · 怒之铁拳 2", "GBA · 索尼克 Advance"),
        ),
        PublisherMonument(
            id = "capcom",
            name = "卡普空 Capcom",
            shortBadge = "CAPCOM",
            pinyinInitials = "KPK",
            description = "动作与格斗之王。蓝金立体厂牌前悬浮波动气功波、红球街机摇杆与蓝色 E 能量罐。",
            animLabel = "气功波与 E 罐",
            dioramaTheme = DioramaTheme.PUB_CAPCOM,
            accentColorHex = 0xFFFACC15,
            baseColorHex = 0xFF1E3A8A,
            sampleCaptions = listOf("FC · 洛克人 2", "SFC · 街头霸王 2", "GBA · 逆转裁判"),
        ),
        PublisherMonument(
            id = "konami",
            name = "科乐美 Konami",
            shortBadge = "KONAMI",
            pinyinInitials = "KLM",
            description = "魂斗罗、恶魔城与宇宙巡航机的缔造者。双波红盾底座旁停泊 Vic Viper 与 UUDD 秘技铭牌。",
            animLabel = "战机双波与指令",
            dioramaTheme = DioramaTheme.PUB_KONAMI,
            accentColorHex = 0xFFF87171,
            baseColorHex = 0xFF450A0A,
            sampleCaptions = listOf("FC · 超级魂斗罗", "PS1 · 月下夜想曲", "GBA · 晓月圆舞曲"),
        ),
        PublisherMonument(
            id = "squareenix",
            name = "Square Enix",
            shortBadge = "SQUARE ENIX",
            pinyinInitials = "SE",
            description = "RPG 双璧合并后的幻想王朝。水晶方碑台座饰有璀璨魔石晶体与金色陆行鸟羽毛。",
            animLabel = "水晶方碑与陆行鸟",
            dioramaTheme = DioramaTheme.PUB_SQUARE_ENIX,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF1E293B,
            sampleCaptions = listOf("SFC · 时空之轮", "PS1 · 最终幻想 VII", "GBA · 最终幻想战略版"),
        ),
        PublisherMonument(
            id = "namco",
            name = "南梦宫 Namco",
            shortBadge = "NAMCO",
            pinyinInitials = "NMG",
            description = "黄金街机时代奠基者。展台上 3D 吃豆人咬碎光豆追逐樱桃，旁设小蜜蜂战机队形。",
            animLabel = "吃豆人与樱桃",
            dioramaTheme = DioramaTheme.PUB_NAMCO,
            accentColorHex = 0xFFFB923C,
            baseColorHex = 0xFF7C2D12,
            sampleCaptions = listOf("ARCADE · 吃豆人", "PS1 · 山脊赛车 R4", "PS1 · 铁拳 3"),
        ),
        PublisherMonument(
            id = "snk",
            name = "SNK",
            shortBadge = "SNK",
            pinyinInitials = "SNK",
            description = "Neo-Geo 百兆震撼与拳皇合金弹头传奇。舞台镶嵌标志性红黄绿蓝街机四键与摇杆。",
            animLabel = "街机双摇杆舞台",
            dioramaTheme = DioramaTheme.PUB_SNK,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF0C4A6E,
            sampleCaptions = listOf("ARCADE · 拳皇 97", "ARCADE · 合金弹头 3", "ARCADE · 侍魂 2"),
        ),
        PublisherMonument(
            id = "bandai",
            name = "万代 Bandai",
            shortBadge = "BANDAI",
            pinyinInitials = "WD",
            description = "机战与动漫游戏巨擘。赤红方徽机库旁陈列高达金色 V 天线徽记与经典扭蛋胶囊。",
            animLabel = "机甲徽记与扭蛋",
            dioramaTheme = DioramaTheme.PUB_BANDAI,
            accentColorHex = 0xFFFDA4AF,
            baseColorHex = 0xFF881337,
            sampleCaptions = listOf("GBA · 超级机器人大战 J", "GBC · 数码宝贝", "PS1 · SD高达 G世纪"),
        ),
        PublisherMonument(
            id = "koei",
            name = "光荣 Koei",
            shortBadge = "KOEI",
            pinyinInitials = "GR",
            description = "历史模拟与无双战略宗师，三国志、大航海时代与信长之野望响彻东方战场。",
            animLabel = "历史兵法卷轴",
            dioramaTheme = DioramaTheme.PUB_KOEI,
            accentColorHex = 0xFFFBBF24,
            baseColorHex = 0xFF78350F,
            sampleCaptions = listOf("GBA · 三国志", "FC · 霸王的大陆"),
        ),
        PublisherMonument(
            id = "atlus",
            name = "阿特拉斯 Atlus",
            shortBadge = "ATLUS",
            pinyinInitials = "ATLS",
            description = "真女神转生与杰克霜精领衔的硬派幻想 RPG 殿堂。",
            animLabel = "杰克霜精魔导书",
            dioramaTheme = DioramaTheme.PUB_ATLUS,
            accentColorHex = 0xFF60A5FA,
            baseColorHex = 0xFF1E3A8A,
            sampleCaptions = listOf("GBA · 真女神转生 恶魔之子"),
        ),
        PublisherMonument(
            id = "hudson",
            name = "哈德森 Hudson",
            shortBadge = "HUDSON",
            pinyinInitials = "HDS",
            description = "蜜蜂标志传奇社，打造炸弹人、冒险岛与桃太郎电铁等国民派对名作。",
            animLabel = "蜂巢炸弹人",
            dioramaTheme = DioramaTheme.PUB_HUDSON,
            accentColorHex = 0xFFFACC15,
            baseColorHex = 0xFF78350F,
            sampleCaptions = listOf("GBA · 炸弹人", "FC · 冒险岛"),
        ),
        PublisherMonument(
            id = "taito",
            name = "太东 Taito",
            shortBadge = "TAITO",
            pinyinInitials = "TD",
            description = "太空侵略者与泡泡龙的街机先驱，开辟黄金街机玩法范式。",
            animLabel = "侵略者泡泡双龙",
            dioramaTheme = DioramaTheme.PUB_TAITO,
            accentColorHex = 0xFF38BDF8,
            baseColorHex = 0xFF0F172A,
            sampleCaptions = listOf("ARCADE · 泡泡龙", "GBA · 太空侵略者"),
        ),
        PublisherMonument(
            id = "technos",
            name = "Technos Japan",
            shortBadge = "TECHNOS",
            pinyinInitials = "TCNS",
            description = "双截龙与热血系列缔造者，定义横版格斗清版与搞笑体育竞技。",
            animLabel = "热血双截龙",
            dioramaTheme = DioramaTheme.PUB_TECHNOS,
            accentColorHex = 0xFFEF4444,
            baseColorHex = 0xFF7F1D1D,
            sampleCaptions = listOf("FC · 热血足球", "ARCADE · 双截龙"),
        ),
        PublisherMonument(
            id = "igs",
            name = "鈊象电子 IGS",
            shortBadge = "IGS",
            pinyinInitials = "XXDZ",
            description = "华语街机荣光代表，三国战纪与西游释厄传令机厅铜板纷飞。",
            animLabel = "街头华语街机碑",
            dioramaTheme = DioramaTheme.PUB_IGS,
            accentColorHex = 0xFFF59E0B,
            baseColorHex = 0xFF7C2D12,
            sampleCaptions = listOf("ARCADE · 三国战纪"),
        ),
        PublisherMonument(
            id = "treasure",
            name = "财宝社 Treasure",
            shortBadge = "TREASURE",
            pinyinInitials = "CBS",
            description = "极客动作与弹幕工匠名厂，火枪英雄与斑鸠代表超高完成度手感。",
            animLabel = "宝箱黄金核心",
            dioramaTheme = DioramaTheme.PUB_TREASURE,
            accentColorHex = 0xFFFDE047,
            baseColorHex = 0xFF4C1D95,
            sampleCaptions = listOf("MD · 火枪英雄", "GBA · 守护英雄 A"),
        ),
        PublisherMonument(
            id = "sce",
            name = "索尼 SCE",
            shortBadge = "SCE",
            pinyinInitials = "SN",
            description = "PlayStation 黄金菱形与 △○×□ 四键符号开创 3D 光盘主机新纪元。",
            animLabel = "四键菱形纪念碑",
            dioramaTheme = DioramaTheme.PUB_SCE,
            accentColorHex = 0xFFFACC15,
            baseColorHex = 0xFF1E293B,
            sampleCaptions = listOf("PS1 · 最终幻想 VII", "PS1 · 月下夜想曲"),
        ),
    )

    private val defaultGames: List<RetroGame> = listOf(
        // GBA Classics
        RetroGame(
            id = "gba_aria",
            title = "恶魔城：晓月圆舞曲",
            englishTitle = "Castlevania: Aria of Sorrow",
            pinyinInitials = "EMCXYWQ",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "castlevania",
            genreId = "act",
            publisherId = "konami",
            releaseYear = 2003,
            description = "公元 2035 年日食之日，高中生来须苍真误入封印在日食中的德古拉城堡。觉醒支配魔物灵魂的魂魄系统，揭开城堡命运真相。",
            boxColorHex = 0xFF3B0764,
            accentColorHex = 0xFF2DD4BF,
            cartColorHex = 0xFF0D9488,
            hasPreviewVideo = true,
            isFavorite = true,
            lastPlayedEpochMs = 1700001000L,
        ),
        RetroGame(
            id = "gba_minish",
            title = "塞尔达传说：缩小帽",
            englishTitle = "The Legend of Zelda: The Minish Cap",
            pinyinInitials = "SEDCS SXM",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "zelda",
            genreId = "act",
            publisherId = "nintendo",
            releaseYear = 2004,
            description = "林克与会说话的魔法绿帽艾塞罗携手冒险，借皮克罗之力缩小身体探索微观迷宫世界。",
            boxColorHex = 0xFF065F46,
            accentColorHex = 0xFFFDE047,
            cartColorHex = 0xFF15803D,
            hasPreviewVideo = true,
            isFavorite = true,
        ),
        RetroGame(
            id = "gba_emerald",
            title = "宝可梦：绿宝石",
            englishTitle = "Pokemon Emerald",
            pinyinInitials = "BKMLBS",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "pokemon",
            genreId = "rpg",
            publisherId = "nintendo",
            releaseYear = 2004,
            description = "丰缘地区究极集大成之作！同时挑战火岩队与水舰队并唤醒天空之龙烈空坐，更收录耐玩度爆表的对战开拓区。",
            boxColorHex = 0xFF047857,
            accentColorHex = 0xFF34D399,
            cartColorHex = 0xFF059669,
            hasPreviewVideo = true,
            isFavorite = true,
            lastPlayedEpochMs = 1700002000L,
        ),
        RetroGame(
            id = "gba_metroid_fusion",
            title = "Metroid Fusion",
            englishTitle = "Metroid Fusion",
            pinyinInitials = "",
            isPureEnglish = true,
            platform = PlatformType.GBA,
            seriesId = "megaman",
            genreId = "act",
            publisherId = "nintendo",
            releaseYear = 2002,
            description = "纯英文原版卡带示例（不支持首字母 M/F 缩写，需键入完整单词 Metroid 或 Fusion）。萨姆斯在 BSL 空间站对抗寄生生命体 X。",
            boxColorHex = 0xFF1E3A8A,
            accentColorHex = 0xFF38BDF8,
            cartColorHex = 0xFF2563EB,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "gba_golden_sun",
            title = "Golden Sun",
            englishTitle = "Golden Sun",
            pinyinInitials = "",
            isPureEnglish = true,
            platform = PlatformType.GBA,
            seriesId = "finalfantasy",
            genreId = "rpg",
            publisherId = "nintendo",
            releaseYear = 2001,
            description = "纯英文原版卡带示例（不支持 GS 首字母缩写，仅显示静态图，测试无视频静默回退逻辑）。炼金术解放之旅。",
            boxColorHex = 0xFF9A3412,
            accentColorHex = 0xFFFACC15,
            cartColorHex = 0xFFB45309,
            hasPreviewVideo = false,
        ),
        RetroGame(
            id = "gba_fe_sacred",
            title = "火焰之纹章：圣魔之光石",
            englishTitle = "Fire Emblem: The Sacred Stones",
            pinyinInitials = "HYZWZSMZGS",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "fireemblem",
            genreId = "slg",
            publisherId = "nintendo",
            releaseYear = 2004,
            description = "鲁内斯王国兄妹艾瑞珂与伊弗列姆重振家国，大地图自由行军与双分支转职系统带来经典战棋魅力。",
            boxColorHex = 0xFF991B1B,
            accentColorHex = 0xFFFBBF24,
            cartColorHex = 0xFF7F1D1D,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "gba_zero3",
            title = "洛克人 Zero 3",
            englishTitle = "Mega Man Zero 3",
            pinyinInitials = "LKRZERO3",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "megaman",
            genreId = "act",
            publisherId = "capcom",
            releaseYear = 2004,
            description = "杰洛对决厄米茄与拜鲁博士的巅峰之作，高速光剑连斩、电子精灵养成与极限无伤评级令人百玩不厌。",
            boxColorHex = 0xFFB91C1C,
            accentColorHex = 0xFFF97316,
            cartColorHex = 0xFFDC2626,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "gba_ffta",
            title = "最终幻想战略版 Advance",
            englishTitle = "Final Fantasy Tactics Advance",
            pinyinInitials = "ZZHXZLB",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "finalfantasy",
            genreId = "slg",
            publisherId = "squareenix",
            releaseYear = 2003,
            description = "雪仗少年穿越至魔导书创造的伊瓦利斯幻想世界，数百项职业技能搭配与裁判法则构筑深度战棋。",
            boxColorHex = 0xFF1D4ED8,
            accentColorHex = 0xFF7DD3FC,
            cartColorHex = 0xFF1E40AF,
            hasPreviewVideo = false,
        ),
        RetroGame(
            id = "gba_mineral",
            title = "牧场物语：矿石镇的伙伴们",
            englishTitle = "Harvest Moon: Friends of Mineral Town",
            pinyinInitials = "MCWYKSZDHBM",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "kirby",
            genreId = "puz",
            publisherId = "bandai",
            releaseYear = 2003,
            description = "耕作四季农场、饲养鸡牛羊、挖矿温泉并结交镇上居民，无数玩家记忆中最温暖治愈的掌机田园诗。",
            boxColorHex = 0xFF0369A1,
            accentColorHex = 0xFF93C5FD,
            cartColorHex = 0xFF0284C7,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "gba_kirby_mirror",
            title = "星之卡比：镜之大迷宫",
            englishTitle = "Kirby & The Amazing Mirror",
            pinyinInitials = "XZKBJZDMG",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "kirby",
            genreId = "act",
            publisherId = "nintendo",
            releaseYear = 2004,
            description = "银河恶魔城式箱庭大地图！红黄绿粉四色卡比随时用手机呼叫并肩吞噬复制能力，收集全镜片。",
            boxColorHex = 0xFFBE185D,
            accentColorHex = 0xFFF9A8D4,
            cartColorHex = 0xFFDB2777,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "gba_srwj",
            title = "超级机器人大战 J",
            englishTitle = "Super Robot Wars J",
            pinyinInitials = "CJJQRDZJ",
            isPureEnglish = false,
            platform = PlatformType.GBA,
            seriesId = "fireemblem",
            genreId = "slg",
            publisherId = "bandai",
            releaseYear = 2005,
            description = "GBA 机能压榨级华丽战斗演出！集结全金属狂潮、机动武斗传与种子等机甲名作。",
            boxColorHex = 0xFF881337,
            accentColorHex = 0xFFFDA4AF,
            cartColorHex = 0xFF9F1239,
            hasPreviewVideo = true,
        ),

        // FC / NES Classics
        RetroGame(
            id = "fc_mario3",
            title = "超级马力欧兄弟 3",
            englishTitle = "Super Mario Bros. 3",
            pinyinInitials = "CJMLOXD3",
            isPureEnglish = false,
            platform = PlatformType.FC,
            seriesId = "mario",
            genreId = "act",
            publisherId = "nintendo",
            releaseYear = 1988,
            description = "首创大世界地图与浣熊尾巴飞行变身！红白机 2D 平台跳跃教科书级巅峰。",
            boxColorHex = 0xFFB91C1C,
            accentColorHex = 0xFFFDE047,
            cartColorHex = 0xFFDC2626,
            hasPreviewVideo = true,
            lastPlayedEpochMs = 1700001800L,
        ),
        RetroGame(
            id = "fc_megaman2",
            title = "洛克人 2：威利博士之谜",
            englishTitle = "Mega Man 2",
            pinyinInitials = "LKR2WLBSZM",
            isPureEnglish = false,
            platform = PlatformType.FC,
            seriesId = "megaman",
            genreId = "act",
            publisherId = "capcom",
            releaseYear = 1988,
            description = "奠定系列灵魂配乐与金属锯齿经典设计，八大头目克制系统炉火纯青。",
            boxColorHex = 0xFF1E3A8A,
            accentColorHex = 0xFF60A5FA,
            cartColorHex = 0xFF2563EB,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "fc_super_contra",
            title = "超级魂斗罗",
            englishTitle = "Super C",
            pinyinInitials = "CJHDL",
            isPureEnglish = false,
            platform = PlatformType.FC,
            seriesId = "castlevania",
            genreId = "stg",
            publisherId = "konami",
            releaseYear = 1990,
            description = "俯视角与横版双形态切换的红白机硬核射击爽游，双人协作散弹横扫异形巢穴。",
            boxColorHex = 0xFF7F1D1D,
            accentColorHex = 0xFFFB923C,
            cartColorHex = 0xFF991B1B,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "fc_nekketsu_soccer",
            title = "热血足球",
            englishTitle = "Kunio-kun no Nekketsu Soccer League",
            pinyinInitials = "RXZQ",
            isPureEnglish = false,
            platform = PlatformType.FC,
            seriesId = "mario",
            genreId = "spg",
            publisherId = "nintendo",
            releaseYear = 1993,
            description = "台风雷雨球场伴随夸张魔球必杀技与搞笑撞飞动画，客厅双人同乐欢声不断。",
            boxColorHex = 0xFF15803D,
            accentColorHex = 0xFF86EFAC,
            cartColorHex = 0xFF16A34A,
            hasPreviewVideo = false,
        ),

        // SFC / SNES
        RetroGame(
            id = "sfc_chrono",
            title = "时空之轮",
            englishTitle = "Chrono Trigger",
            pinyinInitials = "SKZL",
            isPureEnglish = false,
            platform = PlatformType.SFC,
            seriesId = "finalfantasy",
            genreId = "rpg",
            publisherId = "squareenix",
            releaseYear = 1995,
            description = "鸟山明、堀井雄二与坂口博信梦幻制作阵！穿越原始时代至末日未来的无缝 JRPG 皇冠。",
            boxColorHex = 0xFF312E81,
            accentColorHex = 0xFF38BDF8,
            cartColorHex = 0xFF475569,
            hasPreviewVideo = true,
            isFavorite = true,
        ),
        RetroGame(
            id = "sfc_megaman_x",
            title = "洛克人 X",
            englishTitle = "Mega Man X",
            pinyinInitials = "LKRX",
            isPureEnglish = false,
            platform = PlatformType.SFC,
            seriesId = "megaman",
            genreId = "act",
            publisherId = "capcom",
            releaseYear = 1993,
            description = "滑铲爬墙、隐藏盔甲胶囊与波动拳彩蛋震撼问世，全面革新高速动作手感。",
            boxColorHex = 0xFF1D4ED8,
            accentColorHex = 0xFF7DD3FC,
            cartColorHex = 0xFF64748B,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "sfc_fzero",
            title = "F-Zero",
            englishTitle = "F-Zero",
            pinyinInitials = "",
            isPureEnglish = true,
            platform = PlatformType.SFC,
            seriesId = "mario",
            genreId = "rcg",
            publisherId = "nintendo",
            releaseYear = 1990,
            description = "Mode 7 伪 3D 地板透视技术先驱，纯英文经典，体验 400km/h 悬空反重力极速竞速。",
            boxColorHex = 0xFF0C4A6E,
            accentColorHex = 0xFF38BDF8,
            cartColorHex = 0xFF334155,
            hasPreviewVideo = true,
        ),

        // GB & GBC
        RetroGame(
            id = "gb_tetris",
            title = "俄罗斯方块",
            englishTitle = "Tetris",
            pinyinInitials = "ELSFK",
            isPureEnglish = false,
            platform = PlatformType.GB,
            seriesId = "kirby",
            genreId = "puz",
            publisherId = "nintendo",
            releaseYear = 1989,
            description = "伴随初代灰砖掌机横扫全球的无双消除神话，经典 A-Type 配乐响起即可开局。",
            boxColorHex = 0xFF475569,
            accentColorHex = 0xFFA3E635,
            cartColorHex = 0xFF64748B,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "gbc_zelda_awakening",
            title = "塞尔达传说：织梦岛 DX",
            englishTitle = "The Legend of Zelda: Link's Awakening DX",
            pinyinInitials = "SEDCSZMDDX",
            isPureEnglish = false,
            platform = PlatformType.GBC,
            seriesId = "zelda",
            genreId = "act",
            publisherId = "nintendo",
            releaseYear = 1998,
            description = "在风之鱼睡眠守护的梦幻可湖琳特岛上寻找八件塞壬乐器，唯美隽永的彩色掌机诗篇。",
            boxColorHex = 0xFF064E3B,
            accentColorHex = 0xFFFDE047,
            cartColorHex = 0xFF1F2937,
            hasPreviewVideo = true,
        ),

        // MD / Genesis
        RetroGame(
            id = "md_sonic2",
            title = "刺猬索尼克 2",
            englishTitle = "Sonic the Hedgehog 2",
            pinyinInitials = "CWSNK2",
            isPureEnglish = false,
            platform = PlatformType.MD,
            seriesId = "kirby",
            genreId = "act",
            publisherId = "sega",
            releaseYear = 1992,
            description = "双尾狐狸塔尔斯首度登场！音速冲刺过碧绿山丘与化学工厂，收集 7 颗混沌翡翠变身超级索尼克。",
            boxColorHex = 0xFF1E3A8A,
            accentColorHex = 0xFFFACC15,
            cartColorHex = 0xFF0F172A,
            hasPreviewVideo = true,
            lastPlayedEpochMs = 1700001400L,
        ),
        RetroGame(
            id = "md_thunderforce4",
            title = "闪电出击 IV",
            englishTitle = "Thunder Force IV",
            pinyinInitials = "SDCJ4",
            isPureEnglish = false,
            platform = PlatformType.MD,
            seriesId = "megaman",
            genreId = "stg",
            publisherId = "sega",
            releaseYear = 1992,
            description = "世嘉 MD 机能展示王者！多图层海面波纹视差与硬派金属电子乐燃爆全程。",
            boxColorHex = 0xFF0F172A,
            accentColorHex = 0xFF38BDF8,
            cartColorHex = 0xFF1E293B,
            hasPreviewVideo = false,
        ),

        // PS1 (Supports Multi-Disc swap!)
        RetroGame(
            id = "ps1_sotn",
            title = "恶魔城：月下夜想曲",
            englishTitle = "Castlevania: Symphony of the Night",
            pinyinInitials = "EMCYXYXQ",
            isPureEnglish = false,
            platform = PlatformType.PS1,
            seriesId = "castlevania",
            genreId = "act",
            publisherId = "konami",
            releaseYear = 1997,
            description = "阿鲁卡多探索正逆双城堡！RPG 成长数值、百种神兵与史诗交响乐打造传世神作。",
            boxColorHex = 0xFF18181B,
            accentColorHex = 0xFFEF4444,
            cartColorHex = 0xFF09090B,
            hasPreviewVideo = true,
            isFavorite = true,
            lastPlayedEpochMs = 1700001900L,
        ),
        RetroGame(
            id = "ps1_ff7",
            title = "最终幻想 VII",
            englishTitle = "Final Fantasy VII",
            pinyinInitials = "ZZHX7",
            isPureEnglish = false,
            platform = PlatformType.PS1,
            seriesId = "finalfantasy",
            genreId = "rpg",
            publisherId = "squareenix",
            releaseYear = 1997,
            description = "支持 3 张 PS1 黑色光盘实时热切换！克劳德挥舞破坏剑对抗神罗公司与萨菲罗斯。",
            boxColorHex = 0xFF0F172A,
            accentColorHex = 0xFF34D399,
            cartColorHex = 0xFF18181B,
            hasPreviewVideo = true,
            isMultiDisc = true,
            totalDiscs = 3,
        ),
        RetroGame(
            id = "ps1_ridge_r4",
            title = "山脊赛车 Type 4",
            englishTitle = "Ridge Racer Type 4",
            pinyinInitials = "SJSC4",
            isPureEnglish = false,
            platform = PlatformType.PS1,
            seriesId = "",
            genreId = "rcg",
            publisherId = "namco",
            releaseYear = 1998,
            description = "PS1 画面美学巅峰，高饱和日落高架道配合丝滑 Acid-Jazz 配乐畅享漂移快感。",
            boxColorHex = 0xFF9A3412,
            accentColorHex = 0xFFFB923C,
            cartColorHex = 0xFF1E293B,
            hasPreviewVideo = true,
        ),

        // N64
        RetroGame(
            id = "n64_oot",
            title = "塞尔达传说：时之笛",
            englishTitle = "The Legend of Zelda: Ocarina of Time",
            pinyinInitials = "SEDCSSZD",
            isPureEnglish = false,
            platform = PlatformType.N64,
            seriesId = "zelda",
            genreId = "act",
            publisherId = "nintendo",
            releaseYear = 1998,
            description = "确立 3D 动作 Z 锁定标准！吹奏时之笛跨越少年与青年七年时空阻止加农多夫。",
            boxColorHex = 0xFF1E293B,
            accentColorHex = 0xFFFACC15,
            cartColorHex = 0xFF475569,
            hasPreviewVideo = true,
            isFavorite = true,
        ),
        RetroGame(
            id = "n64_mk64",
            title = "马力欧赛车 64",
            englishTitle = "Mario Kart 64",
            pinyinInitials = "MLOSC64",
            isPureEnglish = false,
            platform = PlatformType.N64,
            seriesId = "mario",
            genreId = "rcg",
            publisherId = "nintendo",
            releaseYear = 1996,
            description = "彩虹赛道与香蕉皮道具混战狂欢，聚会竞速欢乐永恒经典。",
            boxColorHex = 0xFFB91C1C,
            accentColorHex = 0xFFFDE047,
            cartColorHex = 0xFF334155,
            hasPreviewVideo = true,
        ),

        // ARCADE
        RetroGame(
            id = "arc_kof97",
            title = "拳皇 97",
            englishTitle = "The King of Fighters '97",
            pinyinInitials = "QH97",
            isPureEnglish = false,
            platform = PlatformType.ARCADE,
            seriesId = "fireemblem",
            genreId = "ftg",
            publisherId = "snk",
            releaseYear = 1997,
            description = "草薙京、八神庵与三神器联手封印大蛇！中国街机厅最具统治力的国民格斗神话。",
            boxColorHex = 0xFF0C4A6E,
            accentColorHex = 0xFF38BDF8,
            cartColorHex = 0xFF18181B,
            hasPreviewVideo = true,
            lastPlayedEpochMs = 1700001700L,
        ),
        RetroGame(
            id = "arc_ms3",
            title = "合金弹头 3",
            englishTitle = "Metal Slug 3",
            pinyinInitials = "HJDT3",
            isPureEnglish = false,
            platform = PlatformType.ARCADE,
            seriesId = "megaman",
            genreId = "act",
            publisherId = "snk",
            releaseYear = 2000,
            description = "2D 手绘像素艺术的登峰造极之作！分支路线、变身僵尸与太空激战目不暇接。",
            boxColorHex = 0xFF1E3A8A,
            accentColorHex = 0xFFFACC15,
            cartColorHex = 0xFF334155,
            hasPreviewVideo = true,
        ),
        RetroGame(
            id = "arc_pacman",
            title = "吃豆人",
            englishTitle = "Pac-Man",
            pinyinInitials = "CDR",
            isPureEnglish = false,
            platform = PlatformType.ARCADE,
            seriesId = "kirby",
            genreId = "puz",
            publisherId = "namco",
            releaseYear = 1980,
            description = "街机黄金纪元全球文化图腾，吞下大力丸反客为主追击四色幽灵。",
            boxColorHex = 0xFF7C2D12,
            accentColorHex = 0xFFFACC15,
            cartColorHex = 0xFFB45309,
            hasPreviewVideo = true,
        ),
    )

    @Volatile
    var seriesList: List<SeriesDiorama> = defaultSeriesList
        private set

    @Volatile
    var genreList: List<GenreDiorama> = defaultGenreList
        private set

    @Volatile
    var publisherList: List<PublisherMonument> = defaultPublisherList
        private set

    @Volatile
    var initialGames: List<RetroGame> = defaultGames.filter { it.platform in PlatformType.hardwareBays }
        private set

    @Synchronized
    fun loadFullCatalogFromAssets(context: Context) {
        if (sqliteLoaded) return
        val dbFile = File(context.cacheDir, "aya_catalog_033.sqlite")
        context.assets.open("catalog.sqlite").use { input ->
            val assetSize = input.available().toLong()
            if (!dbFile.exists() || dbFile.length() == 0L || (assetSize > 100_000L && dbFile.length() != assetSize)) {
                dbFile.outputStream().use { out -> input.copyTo(out) }
            }
        }
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val shellColors = readShellColors(db)
            val loadedGenres = readGenres(db)
            val rawGbaGames = readGbaGames(db, shellColors)
            val gamesBySeries = rawGbaGames.groupBy { it.seriesId }
            val gamesByPub = rawGbaGames.groupBy { it.publisherId }
            val loadedSeries = readSeries(db, gamesBySeries)
            val loadedPubs = readPublishers(db, gamesByPub)

            val remappedNonGba = defaultGames
                .filter { it.platform != PlatformType.GBA && it.platform in PlatformType.hardwareBays }
                .map { remapLegacyGame(it) }

            if (loadedGenres.isNotEmpty() && rawGbaGames.isNotEmpty()) {
                genreList = loadedGenres
                seriesList = loadedSeries
                publisherList = loadedPubs
                initialGames = (rawGbaGames + remappedNonGba).filter { it.platform in PlatformType.hardwareBays }
                sqliteLoaded = true
            }
        } finally {
            db.close()
        }
    }

    private fun readShellColors(db: SQLiteDatabase): Map<Int, Long> {
        val map = mutableMapOf<Int, Long>()
        return runCatching {
            db.rawQuery("SELECT game_id, shell_front FROM shell_region WHERE shell_front IS NOT NULL", null).use { c ->
                while (c.moveToNext()) {
                    val gid = c.getInt(0)
                    val hex = c.getString(1)?.trim().orEmpty()
                    if (!map.containsKey(gid)) {
                        parseHexColor(hex)?.let { map[gid] = it }
                    }
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun readGenres(db: SQLiteDatabase): List<GenreDiorama> {
        val genreThemes = listOf(
            DioramaTheme.GENRE_ACTION,     // 1 动作
            DioramaTheme.GENRE_BEATEMUP,   // 2 平台
            DioramaTheme.GENRE_ADVENTURE,  // 3 冒险
            DioramaTheme.GENRE_RPG,        // 4 角色扮演
            DioramaTheme.GENRE_STRATEGY,   // 5 战棋
            DioramaTheme.GENRE_TACTICS,    // 6 策略
            DioramaTheme.GENRE_SIMULATION, // 7 模拟
            DioramaTheme.GENRE_RACING,     // 8 竞速
            DioramaTheme.GENRE_SPORTS,     // 9 体育
            DioramaTheme.GENRE_FIGHTING,   // 10 格斗
            DioramaTheme.GENRE_SHOOTING,   // 11 射击
            DioramaTheme.GENRE_PUZZLE,     // 12 益智
            DioramaTheme.GENRE_RHYTHM,     // 13 音乐
            DioramaTheme.GENRE_CASUAL,     // 14 休闲
            DioramaTheme.GENRE_BOARD,      // 15 棋牌
        )
        val genreInitials = mapOf(
            1 to "DZ", 2 to "PT", 3 to "MX", 4 to "JSBY", 5 to "ZQ",
            6 to "CL", 7 to "MN", 8 to "JS", 9 to "TY", 10 to "GD",
            11 to "SJ", 12 to "YZ", 13 to "YY", 14 to "XX", 15 to "QP",
        )
        val genreAccents = listOf(
            0xFFFB923CL, 0xFF4ADE80L, 0xFF38BDF8L, 0xFFA78BFAL, 0xFFFDE047L,
            0xFFFACC15L, 0xFF34D399L, 0xFF7DD3FCL, 0xFF22C55EL, 0xFFEF4444L,
            0xFF60A5FAL, 0xFFF472B6L, 0xFFE879F9L, 0xFFFCA5A5L, 0xFFFBBF24L,
        )
        val genreBases = listOf(
            0xFF7F1D1DL, 0xFF14532DL, 0xFF0C4A6EL, 0xFF4C1D95L, 0xFF78350FL,
            0xFF713F12L, 0xFF065F46L, 0xFF1E3A8AL, 0xFF064E3BL, 0xFF881337L,
            0xFF1E1B4BL, 0xFF831843L, 0xFF581C87L, 0xFF7C2D12L, 0xFF451A03L,
        )
        val out = mutableListOf<GenreDiorama>()
        db.rawQuery("SELECT genre_id, name FROM genre ORDER BY genre_id ASC", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(0)
                val name = c.getString(1).orEmpty()
                val idx = (id - 1).coerceIn(0, genreThemes.lastIndex)
                out += GenreDiorama(
                    id = "genre_$id",
                    name = name,
                    pinyinInitials = genreInitials[id] ?: name.take(1).uppercase(),
                    description = "收录「$name」全部复古作品 · 来自 AYA Space 2 (catalog.sqlite) 标准 15 大游戏分类。",
                    animLabel = "$name · 立体微缩箱",
                    dioramaTheme = genreThemes[idx],
                    accentColorHex = genreAccents[idx],
                    baseColorHex = genreBases[idx],
                    sampleCaptions = listOf("GBA · $name 专题展柜"),
                )
            }
        }
        return out
    }

    private fun readSeries(
        db: SQLiteDatabase,
        gamesBySeries: Map<String, List<RetroGame>>,
    ): List<SeriesDiorama> {
        val bespokeThemes = mapOf(
            340 to DioramaTheme.MARIO_PIPE_BLOCK,
            105 to DioramaTheme.ZELDA_PEDESTAL,
            125 to DioramaTheme.POKEMON_STADIUM,
            186 to DioramaTheme.KIRBY_VORTEX,
            130 to DioramaTheme.METROID,
            227 to DioramaTheme.FIRE_EMBLEM_KEEP,
            217 to DioramaTheme.MEGAMAN_LAB,
            293 to DioramaTheme.STREET_FIGHTER,
            244 to DioramaTheme.RESIDENT_EVIL,
            166 to DioramaTheme.CASTLEVANIA_GOTHIC,
            355 to DioramaTheme.CONTRA,
            192 to DioramaTheme.FF_CRYSTAL_SHRINE,
            71 to DioramaTheme.DRAGON_QUEST,
            264 to DioramaTheme.SONIC,
            174 to DioramaTheme.KOF,
            89 to DioramaTheme.METAL_SLUG,
            307 to DioramaTheme.SRW,
            318 to DioramaTheme.ACE_ATTORNEY,
            393 to DioramaTheme.KUNIO,
            80 to DioramaTheme.DOUBLE_DRAGON,
            391 to DioramaTheme.WARIO,
            280 to DioramaTheme.RHYTHM_HEAVEN,
            50 to DioramaTheme.TALES_OF,
            38 to DioramaTheme.DRAGON_BALL,
            155 to DioramaTheme.TMNT,
            53 to DioramaTheme.TETRIS,
            // 12 Newly Modeled Series
            229 to DioramaTheme.BOMBERMAN,
            223 to DioramaTheme.YUGIOH,
            88 to DioramaTheme.PACMAN,
            92 to DioramaTheme.DONKEY_KONG,
            350 to DioramaTheme.ADVANCE_WARS,
            8 to DioramaTheme.FZERO,
            363 to DioramaTheme.GOLDEN_SUN,
            233 to DioramaTheme.HARVEST_MOON,
            221 to DioramaTheme.ONE_PIECE,
            290 to DioramaTheme.SPIDERMAN,
            332 to DioramaTheme.RAYMAN,
            84 to DioramaTheme.CRASH,
        )
        val fallbackThemes = listOf(
            DioramaTheme.MARIO_PIPE_BLOCK, DioramaTheme.ZELDA_PEDESTAL, DioramaTheme.POKEMON_STADIUM,
            DioramaTheme.KIRBY_VORTEX, DioramaTheme.METROID, DioramaTheme.FIRE_EMBLEM_KEEP,
            DioramaTheme.MEGAMAN_LAB, DioramaTheme.MEGAMAN_X, DioramaTheme.MEGAMAN_ZERO,
            DioramaTheme.STREET_FIGHTER, DioramaTheme.RESIDENT_EVIL, DioramaTheme.CASTLEVANIA_GOTHIC,
            DioramaTheme.CONTRA, DioramaTheme.FF_CRYSTAL_SHRINE, DioramaTheme.DRAGON_QUEST,
            DioramaTheme.SONIC, DioramaTheme.KOF, DioramaTheme.METAL_SLUG,
            DioramaTheme.METAL_GEAR, DioramaTheme.SRW, DioramaTheme.ACE_ATTORNEY,
            DioramaTheme.KUNIO, DioramaTheme.DOUBLE_DRAGON, DioramaTheme.STREETS_OF_RAGE,
            DioramaTheme.WARIO, DioramaTheme.RHYTHM_HEAVEN, DioramaTheme.TALES_OF,
            DioramaTheme.DRAGON_BALL, DioramaTheme.TMNT, DioramaTheme.TETRIS,
        )
        val out = mutableListOf<SeriesDiorama>()
        val sql = """
            SELECT
                s.series_id,
                COALESCE(NULLIF(s.name_zh, ''), s.name_original, s.name_en, ''),
                COALESCE(NULLIF(s.name_en, ''), s.name_original, ''),
                COALESCE(s.sort_pinyin, ''),
                COALESCE(NULLIF(s.summary_zh, ''), NULLIF(s.summary, ''), s.summary_en, ''),
                ih.first_year,
                (SELECT COUNT(*) FROM game g WHERE g.series_id = s.series_id) AS cnt
            FROM series s
            LEFT JOIN influence_hall ih ON ih.level = 'series' AND ih.entity_id = s.series_id
            WHERE cnt > 0
            ORDER BY CASE WHEN ih.rank IS NULL THEN 1 ELSE 0 END, ih.rank ASC, cnt DESC, s.series_id ASC
        """.trimIndent()
        db.rawQuery(sql, null).use { c ->
            var idx = 0
            while (c.moveToNext()) {
                val sid = c.getInt(0)
                val name = c.getString(1).orEmpty().ifEmpty { "系列 #$sid" }
                val enName = c.getString(2).orEmpty()
                val pinyin = c.getString(3).orEmpty().ifEmpty { enName }.uppercase()
                val rawSummary = c.getString(4).orEmpty()
                val firstYear = if (c.isNull(5)) null else c.getInt(5)
                val cnt = c.getInt(6)
                val idStr = "series_$sid"
                val repGames = gamesBySeries[idStr].orEmpty().take(4)
                val desc = rawSummary.ifEmpty {
                    val yearNote = firstYear?.let { " · 首作 ${it} 年" } ?: ""
                    "收录 $cnt 款「$name」系列作品$yearNote。"
                }
                val accent = repGames.firstOrNull()?.accentColorHex ?: 0xFF38BDF8L
                val base = repGames.firstOrNull()?.boxColorHex ?: 0xFF1E3A8AL
                out += SeriesDiorama(
                    id = idStr,
                    name = name,
                    pinyinInitials = pinyin,
                    description = desc,
                    animLabel = "系列馆 · 共 $cnt 款",
                    dioramaTheme = bespokeThemes[sid] ?: fallbackThemes[idx % fallbackThemes.size],
                    accentColorHex = accent,
                    baseColorHex = base,
                    sampleCaptions = repGames.map { "GBA · ${it.title}" }.ifEmpty { listOf("GBA · $name") },
                    hasBespokeModel = bespokeThemes.containsKey(sid),
                )
                idx++
            }
        }
        // Dedicated sub-series for Mega Man Zero 1~4 (split cleanly from Mega Man series_217)
        val zeroGames = gamesBySeries["series_megaman_zero"].orEmpty()
        if (zeroGames.isNotEmpty()) {
            out += SeriesDiorama(
                id = "series_megaman_zero",
                name = "洛克人 Zero",
                pinyinInitials = "LKRZERO",
                description = "收录 GBA 经典动作神作《洛克人 Zero》1~4 全系列共 ${zeroGames.size} 款作品。",
                animLabel = "系列馆 · 共 ${zeroGames.size} 款",
                dioramaTheme = DioramaTheme.MEGAMAN_ZERO,
                accentColorHex = 0xFFEF4444L,
                baseColorHex = 0xFF7F1D1DL,
                sampleCaptions = zeroGames.take(4).map { "GBA · ${it.title}" },
                hasBespokeModel = true,
            )
        }
        // Cross-platform legendary series (3 existing non-GBA + 16 newly sculpted all-8-platform Amiibos)
        val extraCrossPlatformSeries = listOf(
            SeriesDiorama("series_9", "洛克人 X 系列", "LKRX", "面向未来的思考型机器人高速动作经典。", "跨平台系列馆", DioramaTheme.MEGAMAN_X, 0xFF60A5FAL, 0xFF1D4ED8L, listOf("SFC · 洛克人 X", "PS1 · 洛克人 X4"), true),
            SeriesDiorama("series_18", "合金装备系列", "HJZB", "小岛秀夫潜行谍战传世丰碑。", "跨平台系列馆", DioramaTheme.METAL_GEAR, 0xFF94A3B8L, 0xFF1E293BL, listOf("PS1 · 合金装备", "FC · 合金装备"), true),
            SeriesDiorama("series_23", "怒之铁拳系列", "NZTQ", "世嘉 MD 黄金清版动作传奇。", "跨平台系列馆", DioramaTheme.STREETS_OF_RAGE, 0xFFF97316L, 0xFF7C2D12L, listOf("MD · 怒之铁拳 2"), true),
            SeriesDiorama("series_mortal_kombat", "真人快打系列", "ZRKD", "经典写实系格斗与终结技传奇系列。", "跨平台系列馆", DioramaTheme.MORTAL_KOMBAT, 0xFFF97316L, 0xFF7C2D12L, listOf("街机 · 真人快打 II", "MD · 终极真人快打 3"), true),
            SeriesDiorama("series_fatal_fury", "饿狼传说系列", "ELCS", "SNK 格斗金字招牌，特瑞·博加德热血格斗物语。", "跨平台系列馆", DioramaTheme.FATAL_FURY, 0xFFEF4444L, 0xFF7F1D1DL, listOf("街机 · 饿狼传说特别版", "街机 · 狼之印记"), true),
            SeriesDiorama("series_bubble_bobble", "泡泡龙系列", "PPL", "Taito 经典双人泡泡动作与消除名作。", "跨平台系列馆", DioramaTheme.BUBBLE_BOBBLE, 0xFF4ADE80L, 0xFF166534L, listOf("街机 · 泡泡龙", "FC · 泡泡龙 2"), true),
            SeriesDiorama("series_phantasy_star", "梦幻之星系列", "MHZX", "世嘉 MD 科幻史诗级角色扮演奠基之作。", "跨平台系列馆", DioramaTheme.PHANTASY_STAR, 0xFF38BDF8L, 0xFF0C4A6EL, listOf("MD · 梦幻之星 IV"), true),
            SeriesDiorama("series_tomb_raider", "古墓丽影系列", "GMLY", "劳拉·克劳馥探索古遗迹的 3D 动作冒险开山之作。", "跨平台系列馆", DioramaTheme.TOMB_RAIDER, 0xFFFACC15L, 0xFF78350FL, listOf("PS1 · 古墓丽影", "PS1 · 古墓丽影 II"), true),
            SeriesDiorama("series_samurai_shodown", "侍魂系列", "SH", "SNK 冷兵器一闪必杀和风剑戟格斗巅峰。", "跨平台系列馆", DioramaTheme.SAMURAI_SHODOWN, 0xFFF472B6L, 0xFF831843L, listOf("街机 · 真侍魂"), true),
            SeriesDiorama("series_persona_smt", "女神转生 / 女神异闻录", "NSZS", "Atlus 恶魔仲魔交涉与暗黑现代幻想 RPG 经典。", "跨平台系列馆", DioramaTheme.PERSONA_SMT, 0xFF38BDF8L, 0xFF1E3A8AL, listOf("SFC · 真·女神转生", "PS1 · 女神异闻录 2"), true),
            SeriesDiorama("series_gradius", "沙罗曼蛇 / 宇宙巡航机", "SLMS", "Konami 横版太空射击殿堂，Vic Viper 战机传奇。", "跨平台系列馆", DioramaTheme.GRADIUS, 0xFF60A5FAL, 0xFF1E3A8AL, listOf("FC · 沙罗曼蛇", "SFC · 宇宙巡航机 III"), true),
            SeriesDiorama("series_r_type", "异形战机 R-Type", "YXZJ", "Irem 硬核蓄力波动炮与 Force 子机射击神作。", "跨平台系列馆", DioramaTheme.R_TYPE, 0xFFFB923CL, 0xFF7C2D12L, listOf("街机 · R-Type", "SFC · R-Type III"), true),
            SeriesDiorama("series_sangokushi", "三国志 / 真·三国无双", "SGZ", "光荣经典三国历史策略与一骑当千动作名作。", "跨平台系列馆", DioramaTheme.SANGOKUSHI, 0xFFFBBF24L, 0xFF7F1D1DL, listOf("FC · 三国志 II", "PS1 · 三国志 VI"), true),
            SeriesDiorama("series_capcom_beatemup", "Capcom 街机清版经典", "JJQB", "名将、圆桌骑士、恐龙快打、吞食天地等街机厅神作。", "跨平台系列馆", DioramaTheme.CAPCOM_BEATEMUP, 0xFFFACC15L, 0xFF78350FL, listOf("街机 · 圆桌骑士", "街机 · 名将"), true),
            SeriesDiorama("series_shinobi", "忍 (Shinobi) 系列", "RSHINOBI", "世嘉王牌忍者动作系列，手里剑与忍术绝杀。", "跨平台系列馆", DioramaTheme.SHINOBI, 0xFFEF4444L, 0xFF1E293BL, listOf("MD · 超级忍 II", "街机 · 忍"), true),
            SeriesDiorama("series_adventure_island", "高桥名人冒险岛", "MXD", "Hudson 滑板、石斧与热带丛林横版跳跃童年记忆。", "跨平台系列馆", DioramaTheme.ADVENTURE_ISLAND, 0xFF4ADE80L, 0xFF166534L, listOf("FC · 冒险岛 3", "SFC · 超级冒险岛"), true),
            SeriesDiorama("series_ninja_gaiden", "忍者龙剑传系列", "RZLJZ", "Tecmo 高速忍术动作与电影级过场演出的 FC 传奇。", "跨平台系列馆", DioramaTheme.NINJA_GAIDEN, 0xFF60A5FAL, 0xFF1E1B4BL, listOf("FC · 忍者龙剑传 II"), true),
            SeriesDiorama("series_golden_axe", "战斧系列", "ZF", "世嘉剑与魔法骑龙清版动作街机名作。", "跨平台系列馆", DioramaTheme.GOLDEN_AXE, 0xFFFACC15L, 0xFF78350FL, listOf("MD · 战斧 II", "街机 · 战斧"), true),
            SeriesDiorama("series_tekken", "铁拳系列", "TQ", "Namco 3D 立体格斗之王，PS1 时代必玩神作。", "跨平台系列馆", DioramaTheme.TEKKEN, 0xFFEF4444L, 0xFF7F1D1DL, listOf("PS1 · 铁拳 3", "PS1 · 铁拳 2"), true),
        )
        val existingSeriesIds = out.map { it.id }.toHashSet()
        extraCrossPlatformSeries.forEach { s ->
            if (s.id !in existingSeriesIds) out += s
        }
        return out
    }

    private fun readPublishers(
        db: SQLiteDatabase,
        gamesByPub: Map<String, List<RetroGame>>,
    ): List<PublisherMonument> {
        val bespokeThemes = mapOf(
            414 to DioramaTheme.PUB_NINTENDO,
            109 to DioramaTheme.PUB_CAPCOM,
            339 to DioramaTheme.PUB_KONAMI,
            483 to DioramaTheme.PUB_SEGA,
            532 to DioramaTheme.PUB_SQUARE_ENIX,
            488 to DioramaTheme.PUB_SNK,
            78 to DioramaTheme.PUB_NAMCO,
            337 to DioramaTheme.PUB_KOEI,
            58 to DioramaTheme.PUB_ATLUS,
            269 to DioramaTheme.PUB_HUDSON,
            561 to DioramaTheme.PUB_TAITO,
            590 to DioramaTheme.PUB_TREASURE,
            // 7 Newly Modeled Publishers
            15 to DioramaTheme.PUB_ACTIVISION,
            595 to DioramaTheme.PUB_UBISOFT,
            557 to DioramaTheme.PUB_THQ,
            53 to DioramaTheme.PUB_ATARI,
            183 to DioramaTheme.PUB_EA,
            84 to DioramaTheme.PUB_BANPRESTO,
            373 to DioramaTheme.PUB_MARVELOUS,
        )
        val fallbackThemes = listOf(
            DioramaTheme.PUB_NINTENDO, DioramaTheme.PUB_CAPCOM, DioramaTheme.PUB_KONAMI, DioramaTheme.PUB_SEGA,
            DioramaTheme.PUB_SQUARE_ENIX, DioramaTheme.PUB_SNK, DioramaTheme.PUB_NAMCO, DioramaTheme.PUB_BANDAI,
            DioramaTheme.PUB_KOEI, DioramaTheme.PUB_ATLUS, DioramaTheme.PUB_HUDSON, DioramaTheme.PUB_TAITO,
            DioramaTheme.PUB_TECHNOS, DioramaTheme.PUB_IGS, DioramaTheme.PUB_TREASURE, DioramaTheme.PUB_SCE,
        )
        val out = mutableListOf<PublisherMonument>()
        val sql = """
            SELECT
                c.company_id,
                COALESCE(NULLIF(c.name_zh, ''), NULLIF(c.name_en, ''), c.name_original, ''),
                COALESCE(NULLIF(c.name_en, ''), c.name_original, ''),
                COALESCE(c.sort_pinyin, ''),
                (SELECT COUNT(*) FROM game g WHERE g.publisher_id = c.company_id) AS cnt
            FROM company c
            LEFT JOIN influence_hall ih ON ih.level = 'publisher' AND ih.entity_id = c.company_id
            WHERE cnt > 0
            ORDER BY CASE WHEN ih.rank IS NULL THEN 1 ELSE 0 END, ih.rank ASC, cnt DESC, c.company_id ASC
        """.trimIndent()
        db.rawQuery(sql, null).use { c ->
            var idx = 0
            while (c.moveToNext()) {
                val cid = c.getInt(0)
                val name = c.getString(1).orEmpty().ifEmpty { "厂商 #$cid" }
                val enName = c.getString(2).orEmpty().ifEmpty { name }
                val pinyin = c.getString(3).orEmpty().ifEmpty { enName }.uppercase()
                val cnt = c.getInt(4)
                val idStr = "pub_$cid"
                val repGames = gamesByPub[idStr].orEmpty().take(4)
                out += PublisherMonument(
                    id = idStr,
                    name = name,
                    shortBadge = enName.take(12).uppercase(),
                    pinyinInitials = pinyin,
                    description = "收录「$name」旗下共 $cnt 款典藏游戏作品。",
                    animLabel = "发行商 · $cnt 款",
                    dioramaTheme = bespokeThemes[cid] ?: fallbackThemes[idx % fallbackThemes.size],
                    accentColorHex = repGames.firstOrNull()?.accentColorHex ?: 0xFF7DD3FCL,
                    baseColorHex = repGames.firstOrNull()?.boxColorHex ?: 0xFF1E293BL,
                    sampleCaptions = repGames.map { "GBA · ${it.title}" }.ifEmpty { listOf("GBA · $name") },
                    hasBespokeModel = bespokeThemes.containsKey(cid),
                )
                idx++
            }
        }
        // Append 4 newly sculpted cross-platform Publishers (SCE, Bandai, IGS, Technos)
        val extraCrossPlatformPubs = listOf(
            PublisherMonument("pub_sce", "索尼 PlayStation (SCE)", "SCE", "SNPS", "开创 3D 主机黄金纪元的 PlayStation 第一方殿堂。", "跨平台发行商", DioramaTheme.PUB_SCE, 0xFF38BDF8L, 0xFF1E3A8AL, listOf("PS1 · 索尼第一方名作"), true),
            PublisherMonument("pub_bandai", "万代 (Bandai)", "BANDAI", "WD", "高达、龙珠与机甲动漫改编游戏巨头。", "跨平台发行商", DioramaTheme.PUB_BANDAI, 0xFFEF4444L, 0xFF881337L, listOf("PS1 · SD高达", "SFC · 龙珠"), true),
            PublisherMonument("pub_igs", "IGS 鈊象电子", "IGS", "IGS", "打造《三国战纪》《西游释厄传》的华语街机之王。", "跨平台发行商", DioramaTheme.PUB_IGS, 0xFFFACC15L, 0xFF7C2D12L, listOf("街机 · 三国战纪", "街机 · 西游释厄传"), true),
            PublisherMonument("pub_technos", "Technos", "TECHNOS", "TECHNOS", "缔造《热血系列》与《双截龙》的硬派动作传奇厂商。", "跨平台发行商", DioramaTheme.PUB_TECHNOS, 0xFFEF4444L, 0xFF7F1D1DL, listOf("FC · 热血物语", "街机 · 双截龙"), true),
        )
        val existingPubIds = out.map { it.id }.toHashSet()
        extraCrossPlatformPubs.forEach { p ->
            if (p.id !in existingPubIds) out += p
        }
        return out
    }

    private fun readGbaGames(db: SQLiteDatabase, shellColors: Map<Int, Long>): List<RetroGame> {
        val boxColors = listOf(0xFF312E81L, 0xFF065F46L, 0xFF7C2D12L, 0xFF1E3A8AL, 0xFF581C87L, 0xFF881337L, 0xFF0F766EL, 0xFF334155L)
        val accents = listOf(0xFFEF4444L, 0xFF4ADE80L, 0xFF38BDF8L, 0xFFFACC15L, 0xFFA78BFAL, 0xFFFB923CL, 0xFFF472B6L, 0xFFFDE047L)
        val out = mutableListOf<RetroGame>()
        val sql = """
            SELECT
                g.game_id,
                COALESCE(NULLIF(g.display_name_zh, ''), g.display_name, ''),
                COALESCE(NULLIF(g.display_name_en, ''), g.original_name, ''),
                COALESCE(g.display_name_initial, ''),
                g.series_id,
                g.primary_genre_id,
                g.publisher_id,
                COALESCE(g.release_year, 2001),
                COALESCE(NULLIF(g.summary_zh, ''), NULLIF(g.summary, ''), g.summary_en, ''),
                COALESCE(ig.sort_index, 999999) AS si
            FROM game g
            LEFT JOIN influence_game ig ON ig.game_id = g.game_id
            ORDER BY CASE WHEN ig.sort_index IS NULL THEN 1 ELSE 0 END, ig.sort_index ASC, g.game_id ASC
        """.trimIndent()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val gid = c.getInt(0)
                val title = c.getString(1).orEmpty().ifEmpty { "GBA #$gid" }
                val enTitle = c.getString(2).orEmpty().ifEmpty { title }
                val rawInitial = c.getString(3).orEmpty().uppercase()
                val hasCjk = title.any { it.code >= 0x4E00 }
                val initial = if (rawInitial == "#" || rawInitial.isEmpty()) {
                    enTitle.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                } else {
                    rawInitial
                }
                val rawSeriesId = if (c.isNull(4)) "series_none" else "series_${c.getInt(4)}"
                val seriesId = if (gid in setOf(317, 695, 912, 1174)) "series_megaman_zero" else rawSeriesId
                val genreId = if (c.isNull(5)) "genre_1" else "genre_${c.getInt(5)}"
                val pubId = if (c.isNull(6)) "pub_none" else "pub_${c.getInt(6)}"
                val year = c.getInt(7)
                val summary = c.getString(8).orEmpty().ifEmpty { "GBA 经典藏品（${year}年发行）。" }
                val sortIdx = c.getInt(9)
                val idx = gid.mod(boxColors.size)
                val cartColor = shellColors[gid] ?: boxColors[(gid + 3).mod(boxColors.size)]
                out += RetroGame(
                    id = "gba_$gid",
                    title = title,
                    englishTitle = enTitle,
                    pinyinInitials = initial,
                    isPureEnglish = !hasCjk,
                    platform = PlatformType.GBA,
                    seriesId = seriesId,
                    genreId = genreId,
                    publisherId = pubId,
                    releaseYear = year,
                    description = summary,
                    boxColorHex = boxColors[idx],
                    accentColorHex = accents[(gid + sortIdx).mod(accents.size)],
                    cartColorHex = cartColor,
                    hasPreviewVideo = true,
                    isFavorite = sortIdx in listOf(1, 3, 5, 12, 16, 17, 18),
                    lastPlayedEpochMs = if (sortIdx <= 5) (1700003000L - sortIdx * 100L) else 0L,
                )
            }
        }
        return out
    }

    private fun remapLegacyGame(game: RetroGame): RetroGame {
        val genreMap = mapOf(
            "act" to "genre_1",
            "beatemup" to "genre_2",
            "avg" to "genre_3",
            "rpg" to "genre_4",
            "slg" to "genre_5",
            "sim" to "genre_7",
            "rcg" to "genre_8",
            "spg" to "genre_9",
            "ftg" to "genre_10",
            "stg" to "genre_11",
            "puz" to "genre_12",
            "rhythm" to "genre_13",
        )
        val seriesMap = mapOf(
            "megaman" to "series_217",
            "megaman_x" to "series_217",
            "megaman_zero" to "series_217",
            "mario" to "series_340",
            "kirby" to "series_186",
            "pokemon" to "series_125",
            "castlevania" to "series_166",
            "zelda" to "series_105",
            "finalfantasy" to "series_192",
            "fireemblem" to "series_227",
            "metroid" to "series_130",
            "contra" to "series_355",
            "sonic" to "series_264",
            "kof" to "series_174",
            "metal_slug" to "series_89",
            "srw" to "series_307",
            "kunio" to "series_393",
            "tetris" to "series_53",
        )
        val pubMap = mapOf(
            "nintendo" to "pub_414",
            "sega" to "pub_483",
            "capcom" to "pub_109",
            "konami" to "pub_339",
            "squareenix" to "pub_532",
            "namco" to "pub_78",
            "bandai" to "pub_78",
            "snk" to "pub_488",
            "koei" to "pub_337",
            "atlus" to "pub_58",
            "hudson" to "pub_269",
            "taito" to "pub_561",
            "treasure" to "pub_590",
        )
        return game.copy(
            genreId = genreMap[game.genreId] ?: game.genreId,
            seriesId = seriesMap[game.seriesId] ?: game.seriesId,
            publisherId = pubMap[game.publisherId] ?: game.publisherId,
        )
    }

    private fun parseHexColor(hex: String): Long? {
        val clean = hex.removePrefix("#")
        if (clean.length != 6) return null
        return clean.toLongOrNull(16)?.let { 0xFF000000L or it }
    }

    fun matchesAzAndKeyword(
        title: String,
        englishTitle: String,
        pinyinInitials: String,
        isPureEnglish: Boolean,
        azBuffer: String,
        keywordQuery: String,
    ): Boolean {
        val cleanAz = azBuffer.trim().uppercase()
        if (cleanAz.isNotEmpty() && cleanAz != "全部") {
            val azHit = if (isPureEnglish) {
                // Strict rule: pure English games do NOT support multi-letter initials matching (e.g. "GS" does NOT match "Golden Sun").
                // Only single-letter A-Z quick index jump is allowed for 1-char selection; >= 2 chars requires Chinese pinyin initials.
                cleanAz.length == 1 && englishTitle.trim().uppercase().startsWith(cleanAz)
            } else {
                val upperInitials = pinyinInitials.replace(" ", "").uppercase()
                upperInitials.startsWith(cleanAz) || upperInitials.contains(cleanAz)
            }
            if (!azHit) return false
        }

        val cleanKw = keywordQuery.trim()
        if (cleanKw.isNotEmpty()) {
            val upperKw = cleanKw.uppercase()
            val kwHit = if (isPureEnglish) {
                // Pure English titles ONLY match substring / words of the game name, never acronym initials.
                title.contains(cleanKw, ignoreCase = true) ||
                    englishTitle.contains(cleanKw, ignoreCase = true)
            } else {
                val upperInitials = pinyinInitials.replace(" ", "").uppercase()
                title.contains(cleanKw, ignoreCase = true) ||
                    englishTitle.contains(cleanKw, ignoreCase = true) ||
                    upperInitials.startsWith(upperKw) ||
                    upperInitials.contains(upperKw)
            }
            if (!kwHit) return false
        }
        return true
    }

    private fun canonicalPublisherBrandKey(rawName: String): String {
        val trimmed = rawName.trim()
        val lower = trimmed.lowercase()
        return when {
            lower.contains("konami") || trimmed.contains("科乐美") -> "konami"
            lower.contains("hudson") -> "hudson"
            lower.contains("capcom") || trimmed.contains("卡普空") -> "capcom"
            lower.contains("atlus") || trimmed.contains("阿特拉斯") -> "atlus"
            lower.contains("sega") || trimmed.contains("世嘉") -> "sega"
            lower.contains("nintendo") || trimmed.contains("任天堂") -> "nintendo"
            lower.contains("square") || trimmed.contains("史克威尔") -> "squareenix"
            lower.contains("snk") -> "snk"
            lower.contains("namco") || trimmed.contains("南梦宫") -> "namco"
            lower.contains("bandai") || trimmed.contains("万代") -> "bandai"
            lower.contains("koei") || trimmed.contains("光荣") -> "koei"
            lower.contains("taito") -> "taito"
            lower.contains("treasure") -> "treasure"
            lower.contains("activision") || trimmed.contains("动视") -> "activision"
            lower.contains("ubisoft") || trimmed.contains("育碧") -> "ubisoft"
            lower.contains("electronic arts") || trimmed.contains("艺电") -> "ea"
            lower.contains("banpresto") -> "banpresto"
            lower.contains("marvelous") -> "marvelous"
            lower.contains("atari") -> "atari"
            lower.contains("thq") -> "thq"
            lower.contains("technos") -> "technos"
            lower.contains("igs") || trimmed.contains("鈊象") -> "igs"
            lower.contains("playstation") || lower.contains("sce") -> "sce"
            else -> {
                val stripped = trimmed
                    .replace(Regex("(?i)\\b(co\\.?|ltd\\.?|inc\\.?|corp\\.?|corporation|company|limited|llc|gmbh|u\\.s\\.a\\.?|usa|america|europe|japan|entertainment|interactive|games|software|soft|studios?|digital|publishing|electronics|computer|consumer|products|multimedia|playmore)\\b"), " ")
                    .replace(Regex("[.,&'\"()\\-_/]+"), " ")
                    .trim()
                    .lowercase()
                    .replace(Regex("\\s+"), "")
                stripped.ifEmpty { lower }
            }
        }
    }

    private fun matchingPublisherIds(publisherId: String): Set<String> {
        val target = publisherList.firstOrNull { it.id == publisherId } ?: return setOf(publisherId)
        val key = canonicalPublisherBrandKey(target.name)
        return publisherList
            .filter { canonicalPublisherBrandKey(it.name) == key }
            .map { it.id }
            .toSet()
            .ifEmpty { setOf(publisherId) }
    }

    fun filterGames(
        allGames: List<RetroGame>,
        platform: PlatformType,
        seriesId: String? = null,
        genreId: String? = null,
        publisherId: String? = null,
        onlyFavorites: Boolean = false,
        onlyRecent: Boolean = false,
        azBuffer: String = "",
        keywordQuery: String = "",
    ): List<RetroGame> {
        val matchedPubIds = publisherId?.let { matchingPublisherIds(it) }
        val filtered = allGames.filter { game ->
            val platformOk = platform == PlatformType.ALL || game.platform == platform
            val seriesOk = seriesId == null || game.seriesId == seriesId
            val genreOk = genreId == null || game.genreId == genreId
            val pubOk = matchedPubIds == null || game.publisherId in matchedPubIds
            val favOk = !onlyFavorites || game.isFavorite
            val recentOk = !onlyRecent || game.lastPlayedEpochMs > 0L
            platformOk && seriesOk && genreOk && pubOk && favOk && recentOk &&
                matchesAzAndKeyword(
                    title = game.title,
                    englishTitle = game.englishTitle,
                    pinyinInitials = game.pinyinInitials,
                    isPureEnglish = game.isPureEnglish,
                    azBuffer = azBuffer,
                    keywordQuery = keywordQuery,
                )
        }
        return if (onlyRecent) filtered.sortedByDescending { it.lastPlayedEpochMs } else filtered
    }

    fun filterSeries(
        allGames: List<RetroGame>,
        platform: PlatformType,
        azBuffer: String = "",
        keywordQuery: String = "",
    ): List<Pair<SeriesDiorama, Int>> {
        val counts = allGames
            .asSequence()
            .filter { platform == PlatformType.ALL || it.platform == platform }
            .groupingBy { it.seriesId }
            .eachCount()
        val seenThemes = HashSet<DioramaTheme>()
        return seriesList.mapNotNull { s ->
            val count = counts[s.id] ?: 0
            if (count <= 0 || !s.hasBespokeModel) return@mapNotNull null
            if (!seenThemes.add(s.dioramaTheme)) return@mapNotNull null
            val textOk = matchesAzAndKeyword(
                title = s.name,
                englishTitle = s.id,
                pinyinInitials = s.pinyinInitials,
                isPureEnglish = false,
                azBuffer = azBuffer,
                keywordQuery = keywordQuery,
            )
            if (textOk) s to count else null
        }
    }

    fun filterGenres(
        allGames: List<RetroGame>,
        platform: PlatformType,
        azBuffer: String = "",
        keywordQuery: String = "",
    ): List<Pair<GenreDiorama, Int>> {
        val counts = allGames
            .asSequence()
            .filter { platform == PlatformType.ALL || it.platform == platform }
            .groupingBy { it.genreId }
            .eachCount()
        return genreList.mapNotNull { g ->
            val count = counts[g.id] ?: 0
            if (count <= 0) return@mapNotNull null
            val textOk = matchesAzAndKeyword(
                title = g.name,
                englishTitle = g.name,
                pinyinInitials = g.pinyinInitials,
                isPureEnglish = false,
                azBuffer = azBuffer,
                keywordQuery = keywordQuery,
            )
            if (textOk) g to count else null
        }
    }

    fun filterPublishers(
        allGames: List<RetroGame>,
        platform: PlatformType,
        azBuffer: String = "",
        keywordQuery: String = "",
    ): List<Pair<PublisherMonument, Int>> {
        val counts = allGames
            .asSequence()
            .filter { platform == PlatformType.ALL || it.platform == platform }
            .groupingBy { it.publisherId }
            .eachCount()
        // Merge duplicate publisher brand entries (including subsidiaries like Hudson Soft -> Hudson,
        // Konami Computer Entertainment -> Konami) and unify 2D & 3D to bespoke-modeled publishers only
        // (prevents unmodeled small publishers from recycling Atlus/Capcom 3D statues in 2D).
        val mergedByBrand = LinkedHashMap<String, Pair<PublisherMonument, Int>>()
        for (p in publisherList) {
            val count = counts[p.id] ?: 0
            if (count <= 0) continue
            val brandKey = canonicalPublisherBrandKey(p.name)
            val prev = mergedByBrand[brandKey]
            if (prev == null) {
                mergedByBrand[brandKey] = p to count
            } else {
                // Always prefer the bespoke-modeled canonical brand entry; tie-break by shorter name
                val best = when {
                    p.hasBespokeModel && !prev.first.hasBespokeModel -> p
                    !p.hasBespokeModel && prev.first.hasBespokeModel -> prev.first
                    p.name.length < prev.first.name.length -> p
                    else -> prev.first
                }
                mergedByBrand[brandKey] = best to (prev.second + count)
            }
        }
        val seenThemes = HashSet<DioramaTheme>()
        return mergedByBrand.values.mapNotNull { (p, count) ->
            if (!p.hasBespokeModel) return@mapNotNull null
            if (!seenThemes.add(p.dioramaTheme)) return@mapNotNull null
            val textOk = matchesAzAndKeyword(
                title = p.name,
                englishTitle = p.shortBadge,
                pinyinInitials = p.pinyinInitials,
                isPureEnglish = false,
                azBuffer = azBuffer,
                keywordQuery = keywordQuery,
            )
            if (textOk) p to count else null
        }
    }

    fun <T> paginate(list: List<T>, requestedPage: Int, pageSize: Int = PAGE_SIZE): PagedResult<T> {
        val totalItems = list.size
        val totalPages = if (totalItems == 0) 1 else ((totalItems + pageSize - 1) / pageSize)
        val safePage = requestedPage.coerceIn(0, totalPages - 1)
        val from = safePage * pageSize
        val to = (from + pageSize).coerceAtMost(totalItems)
        val sub = if (from < to) list.subList(from, to) else emptyList()
        return PagedResult(
            items = sub,
            currentPage = safePage,
            totalPages = totalPages,
            totalItems = totalItems,
        )
    }

    fun seriesNameById(id: String): String = seriesList.firstOrNull { it.id == id }?.name ?: id
    fun genreNameById(id: String): String = genreList.firstOrNull { it.id == id }?.name ?: id
    fun publisherNameById(id: String): String = publisherList.firstOrNull { it.id == id }?.name ?: id
}
