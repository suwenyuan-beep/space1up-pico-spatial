package com.yuha.picoretromuseum.ui.planar

import com.yuha.picoretromuseum.model.DioramaTheme

data class CategoryDossier(
    val eraBadge: String,
    val richDescription: String,
)

/**
 * Curated museum historical dossiers for Series & Publisher Amiibos displayed
 * in the 2D mode Right Info Panel.
 */
object CategoryDossierCatalog {

    private val byTheme: Map<DioramaTheme, CategoryDossier> = mapOf(
        // ==================== Publishers (公司档案) ====================
        DioramaTheme.PUB_NINTENDO to CategoryDossier(
            eraBadge = "1889 · 日本京都",
            richDescription = "全球电子游戏行业的奠基者。从花札起家，凭借 FC 红白机、Game Boy、SFC 与 GBA 确立了现代主机与掌机标准，缔造马力欧、塞尔达、宝可梦等无数跨越世代的殿堂级 IP。",
        ),
        DioramaTheme.PUB_CAPCOM to CategoryDossier(
            eraBadge = "1979 · 动作天尊",
            richDescription = "以极致打击感与动作手感闻名的日本名厂。横跨街机 CPS 基板与家用机时代，开创《街头霸王》格斗热潮，并打造《洛克人》《生化危机》《逆转裁判》等常青经典。",
        ),
        DioramaTheme.PUB_KONAMI to CategoryDossier(
            eraBadge = "1969 · 科乐美",
            richDescription = "8 位与 16 位时代最具统治力的第三方巨头之一，著名的“上上下下左右左右BA”秘籍发源地。代表作涵盖《魂斗罗》《恶魔城》《宇宙巡航机》与《合金装备》。",
        ),
        DioramaTheme.PUB_SEGA to CategoryDossier(
            eraBadge = "1960 · 蓝色刺猬与街机霸主",
            richDescription = "曾与任天堂分庭抗礼的主机与街机先锋。以高速凌厉的街机基因打造《索尼克》《怒之铁拳》《忍》《战斧》与《梦幻之星》，在 MD 16 位时代留下浓墨重彩。",
        ),
        DioramaTheme.PUB_SQUARE_ENIX to CategoryDossier(
            eraBadge = "1975/1986 · JRPG 双璧",
            richDescription = "由史克威尔与艾尼克斯强强合并而成的日系角色扮演游戏王者。旗下《最终幻想》与《勇者斗恶龙》被称为日本国民级 RPG 双峰，定义了几代玩家的史诗冒险记忆。",
        ),
        DioramaTheme.PUB_SNK to CategoryDossier(
            eraBadge = "1978 · Neo Geo 街机之魂",
            richDescription = "街机厅绝对的格斗与动作霸主。依托强大的 Neo Geo 基板，打造出像素美术登峰造极的《拳皇》《合金弹头》与《侍魂》系列，成为无数玩家青春里的投币圣地。",
        ),
        DioramaTheme.PUB_NAMCO to CategoryDossier(
            eraBadge = "1955 · 南梦宫",
            richDescription = "日本最早的街机黄金时代缔造者之一。1980 年推出风靡全球的《吃豆人》，随后又在 3D 时代以《铁拳》《山脊赛车》《传说系列》持续领跑街机与家用机领域。",
        ),
        DioramaTheme.PUB_BANDAI to CategoryDossier(
            eraBadge = "1950 · 动漫游戏巨头",
            richDescription = "日本首屈一指的玩具与动漫娱乐集团。手握《高达》《龙珠》《超级机器人大战》等重量级版权，在 FC、SFC、GBA 与 PS1 时代推出海量热血动漫改编佳作。",
        ),
        DioramaTheme.PUB_KOEI to CategoryDossier(
            eraBadge = "1978 · 历史策略名门",
            richDescription = "深耕东亚历史模拟与策略战棋的殿堂级厂商。凭借《三国志》《信长之野望》与《大航海时代》系列，让全球玩家在方寸屏幕间体验运筹帷幄的历史厚重感。",
        ),
        DioramaTheme.PUB_ATLUS to CategoryDossier(
            eraBadge = "1986 · 另类 RPG 鬼才",
            richDescription = "以暗黑美学、都市神秘学与硬核策略系统著称的个性派厂商。打造《真·女神转生》《女神异闻录》及《世界树迷宫》等口碑神作，在玩家群中拥有极高忠诚度。",
        ),
        DioramaTheme.PUB_HUDSON to CategoryDossier(
            eraBadge = "1973 · 蜜蜂标志传奇",
            richDescription = "FC 时代最早加入任天堂阵营的功勋第三方，也是 PC Engine 主机的硬件研发主力。以《炸弹人》《冒险岛》和《桃太郎电铁》陪伴无数玩家度过欢乐的多人聚会时光。",
        ),
        DioramaTheme.PUB_TAITO to CategoryDossier(
            eraBadge = "1953 · 街机先驱太东",
            richDescription = "1978 年以《太空侵略者》引爆全球街机狂潮的传奇老厂。随后在动作与益智领域持续创新，推出《泡泡龙》《雪人兄弟》《赤影战士》等经久不衰的像素名作。",
        ),
        DioramaTheme.PUB_TECHNOS to CategoryDossier(
            eraBadge = "1981 · 热血硬派传奇",
            richDescription = "红白机与街机清版动作游戏的灵魂塑造者。凭借标志性的 Q 版不良少年《热血系列》以及双人合作清版鼻祖《双截龙》，定义了 80~90 年代最爽快的格斗过关体验。",
        ),
        DioramaTheme.PUB_IGS to CategoryDossier(
            eraBadge = "1991 · 华语街机之王",
            richDescription = "台湾鈊象电子打造的 PGM 基板成为 90 年代末华语街机厅的绝对主流。《三国战纪》《西游释厄传》融合法宝连招与隐藏路线，是一代华人玩家的共同青春符号。",
        ),
        DioramaTheme.PUB_TREASURE to CategoryDossier(
            eraBadge = "1992 · 动作神作工坊",
            richDescription = "由前科乐美精英创立的精品动作游戏工作室。坚持“少而精”的匠心哲学，推出《火枪英雄》《斑鸠》《守护英雄》等关卡设计惊艳的硬核动作神作。",
        ),
        DioramaTheme.PUB_SCE to CategoryDossier(
            eraBadge = "1993 · PlayStation 纪元",
            richDescription = "索尼电脑娱乐于 1994 年推出初代 PlayStation，以 CD-ROM 大容量与实时 3D 多边形技术改写主机格局，孕育出《GT 赛车》《古惑狼》等划时代大作。",
        ),
        DioramaTheme.PUB_ACTIVISION to CategoryDossier(
            eraBadge = "1979 · 全球首家第三方",
            richDescription = "由前雅达利核心程序员创立的史上首家独立第三方游戏发行商。从雅达利时代《陷阱》起步，在掌机与主机时代推出《蜘蛛侠》《托尼霍克滑板》等畅销作品。",
        ),
        DioramaTheme.PUB_UBISOFT to CategoryDossier(
            eraBadge = "1986 · 法国创意名厂",
            richDescription = "源自法国布列塔尼的国际游戏巨头。在 90 年代以色彩明快、手感流畅的《雷曼》系列惊艳全球，随后在 GBA 与家用机平台持续输出风格鲜明的动作冒险佳作。",
        ),
        DioramaTheme.PUB_THQ to CategoryDossier(
            eraBadge = "1989 · 掌机流行文化",
            richDescription = "活跃于 90 年代至 2000 年代的北美知名发行商。在 GBA 与 GBC 时代推出了大量高人气动漫、摔角与合家欢授权作品，是欧美掌机市场的重要参与者。",
        ),
        DioramaTheme.PUB_ATARI to CategoryDossier(
            eraBadge = "1972 · 电子游戏原点",
            richDescription = "人类商业电子游戏产业的开山鼻祖。1972 年以《Pong》点燃街机时代，并以 Atari 2600 普及家用卡带主机概念，为整个复古游戏史奠定了最初的火种。",
        ),
        DioramaTheme.PUB_EA to CategoryDossier(
            eraBadge = "1982 · 体育与赛车帝国",
            richDescription = "北美最具影响力的综合游戏发行商之一。以《FIFA》《极品飞车》《模拟人生》闻名全球，在 16 位 MD 至 GBA/PS1 时代带来了众多高质量体育与竞速经典。",
        ),
        DioramaTheme.PUB_BANPRESTO to CategoryDossier(
            eraBadge = "1977 · 眼镜厂机战传奇",
            richDescription = "被玩家亲切称为“眼镜厂”的万代旗下名厂。凭借将历代经典动漫机甲齐聚一堂的《超级机器人大战》系列，在 SFC、PS1 与 GBA 时代掀起经久不衰的战棋热潮。",
        ),
        DioramaTheme.PUB_MARVELOUS to CategoryDossier(
            eraBadge = "1997 · 田园治愈名厂",
            richDescription = "以细腻温润的日式生活模拟与奇幻动作著称。旗下《牧场物语》《符文工房》在 GBC 与 GBA 掌机上开创了种田、畜牧与社交结合的慢节奏治愈玩法。",
        ),

        // ==================== Series (经典系列档案) ====================
        DioramaTheme.MARIO_PIPE_BLOCK to CategoryDossier(
            eraBadge = "1985 · 平台跳跃之王",
            richDescription = "宫本茂打造的全球最具知名度游戏系列。从 FC《超级马力欧兄弟》确立横版卷轴黄金法则，到 SFC《马力欧世界》与 GBA 复刻典藏，每一代都是关卡设计的教科书。",
        ),
        DioramaTheme.ZELDA_PEDESTAL to CategoryDossier(
            eraBadge = "1986 · 动作冒险巅峰",
            richDescription = "海拉鲁大陆的传奇史诗。集迷宫解谜、开放探索与道具交互于一体，从 FC 初代电池存档到 SFC《众神的三角力量》与 GBA《缩小帽》，始终代表动作冒险的最高水准。",
        ),
        DioramaTheme.POKEMON_STADIUM to CategoryDossier(
            eraBadge = "1996 · 掌机社交奇迹",
            richDescription = "田尻智受童年捕虫启发创造的现象级收集对战 RPG。以联机交换与道馆挑战彻底引爆 Game Boy 与 GBA 掌机热潮，金银、红蓝宝石、火红叶绿皆为永恒经典。",
        ),
        DioramaTheme.KIRBY_VORTEX to CategoryDossier(
            eraBadge = "1992 · 粉色吞噬英雄",
            richDescription = "樱井政博在 HAL 研究所打造的轻快动作系列。可爱的粉色圆球卡比能吸入敌人并复制其能力，既有轻松上手的治愈氛围，也藏着丰富的隐藏收集与 Boss 挑战。",
        ),
        DioramaTheme.MEGAMAN_LAB to CategoryDossier(
            eraBadge = "1987 · 硬核横版标杆",
            richDescription = "Capcom 标志性的蓝色机器人传奇。独创自由选关与击败 Boss 夺取特殊武器的克制循环，横跨元祖、X、Zero 与 EXE 四大分支，音乐与手感俱为复古巅峰。",
        ),
        DioramaTheme.SONIC to CategoryDossier(
            eraBadge = "1991 · 音速蓝色旋风",
            richDescription = "世嘉为对抗马力欧打造的极速动作代表。360° 环形跑道、冲刺旋转与漫天飞散的金环带来前所未有的速度爽感，成为 MD 16 位时代最具酷感的流行符号。",
        ),
        DioramaTheme.CASTLEVANIA_GOTHIC to CategoryDossier(
            eraBadge = "1986 · 哥特恶魔城",
            richDescription = "科乐美打造的哥特暗黑动作经典。从早期的硬派鞭击闯关，到 PS1《月下夜想曲》与 GBA 三部曲确立“银河恶魔城”探索 RPG 范式，配乐与像素美术堪称艺术品。",
        ),
        DioramaTheme.METROID to CategoryDossier(
            eraBadge = "1986 · 科幻探索鼻祖",
            richDescription = "任天堂与横井军平团队开创的非线性科幻动作系列。赏金猎人萨姆斯孤身深入外星遗迹，通过获取能力解锁新区域，奠定了整个“银河城”品类的探索基因。",
        ),
        DioramaTheme.FF_CRYSTAL_SHRINE to CategoryDossier(
            eraBadge = "1987 · 水晶幻想史诗",
            richDescription = "坂口博信背水一战诞生的 JRPG 传奇。以水晶传说、飞空艇、陆行鸟与宏大电影化叙事著称，从像素时代 4/5/6 代到 PS1《最终幻想 VII》不断刷新游戏表现力上限。",
        ),
        DioramaTheme.DRAGON_QUEST to CategoryDossier(
            eraBadge = "1986 · 日本国民 RPG",
            richDescription = "堀井雄二编剧、鸟山明人设、椙山浩一配乐的黄金铁三角之作。以平易近人的指令战斗与温暖王道的勇者屠龙故事，奠定了整个日系 RPG 的核心语法。",
        ),
        DioramaTheme.STREET_FIGHTER to CategoryDossier(
            eraBadge = "1987 · 格斗游戏鼻祖",
            richDescription = "1991 年《街头霸王 II》以搓招必杀技、连段取消与多元世界格斗家引爆全球街机狂潮，直接确立了现代 2D 对战格斗游戏的全部基础规则。",
        ),
        DioramaTheme.KOF to CategoryDossier(
            eraBadge = "1994 · 3V3 格斗盛宴",
            richDescription = "SNK 集结旗下人气角色打造的 3 对 3 组队格斗巅峰。《拳皇 97/98》凭借疾风骤雨般的连招节奏与鲜明人物魅力，成为亚洲街机厅最具统治力的对战神作。",
        ),
        DioramaTheme.CONTRA to CategoryDossier(
            eraBadge = "1987 · 双人射击经典",
            richDescription = "科乐美打造的硬派横版卷轴动作射击代名词。S 散弹、L 激光与紧张刺激的双人协作闯关，让“魂斗罗”成为一代玩家心中最热血的红白机启蒙记忆。",
        ),
        DioramaTheme.METAL_SLUG to CategoryDossier(
            eraBadge = "1996 · 像素美术巅峰",
            richDescription = "SNK 旗下的手绘像素动作射击神作。以极其夸张幽默的逐帧动画、丰富的载具战车与爽快的爆破演出闻名，被誉为 2D 像素游戏动画表现力的天花板。",
        ),
        DioramaTheme.FIRE_EMBLEM_KEEP to CategoryDossier(
            eraBadge = "1990 · 战棋 SRPG 鼻祖",
            richDescription = "Intelligent Systems 开发的策略角色扮演开创者。武器三角克制、角色转职与不可逆的战死机制赋予每一步走位极高张力，GBA《封印/烈火/圣魔》三部曲广受赞誉。",
        ),
        DioramaTheme.DONKEY_KONG to CategoryDossier(
            eraBadge = "1981 · 丛林平台传奇",
            richDescription = "任天堂最早的街机大作之一，后由 Rare 在 SFC 上以预渲染 3D 风格重塑《超级大金刚》三部曲，以节奏感十足的矿车关卡与抓耳丛林配乐惊艳业界。",
        ),
        DioramaTheme.GOLDEN_SUN to CategoryDossier(
            eraBadge = "2001 · GBA 画面巅峰",
            richDescription = "Camelot 为 GBA 量身打造的原创奇幻 RPG。独创精灵附身转职、精神力地图解谜与震撼全屏的伪 3D 召唤兽演出，是 GBA 时代公认的必玩神作。",
        ),
        DioramaTheme.ADVANCE_WARS to CategoryDossier(
            eraBadge = "2001 · 掌机回合战棋",
            richDescription = "《火焰纹章》团队打造的现代军事回合制策略佳作。清新明快的卡通画风下隐藏着极其深邃的地形、补给与指挥官技能博弈，堪称“时间黑洞”级掌机神作。",
        ),
        DioramaTheme.ACE_ATTORNEY to CategoryDossier(
            eraBadge = "2001 · 法庭推理名作",
            richDescription = "巧舟在 Capcom 创作的文字推理冒险奇迹。玩家化身辩护律师成步堂龙一，在法庭上寻找证词矛盾并高喊“异议あり！”，以跌宕反转的剧本风靡全球。",
        ),
        DioramaTheme.RHYTHM_HEAVEN to CategoryDossier(
            eraBadge = "2006 · 鬼才音乐节奏",
            richDescription = "由淳君监制、任天堂打造的极简音乐节奏神作。仅需一两个按键即可跟随魔性洗脑的节拍完成各种脑洞小游戏，是 GBA 晚期最具创意的压轴佳作。",
        ),
        DioramaTheme.FZERO to CategoryDossier(
            eraBadge = "1990 · 未来极速竞速",
            richDescription = "任天堂展示 SFC Mode 7 旋转缩放技术的科幻高速赛车鼻祖。以超过 1000km/h 的磁悬浮竞速快感与硬核赛道漂移技巧著称，在 GBA 上同样表现凌厉。",
        ),
        DioramaTheme.BOMBERMAN to CategoryDossier(
            eraBadge = "1983 · 多人派对鼻祖",
            richDescription = "Hudson 最具代表性的益智动作系列。在方格迷宫里放置炸弹、拾取火力道具并巧妙围堵对手，简单易懂的规则让它成为跨越数十年的聚会神游。",
        ),
        DioramaTheme.YUGIOH to CategoryDossier(
            eraBadge = "1998 · 卡牌决斗传奇",
            richDescription = "改编自高桥和希同名漫画的集换式卡牌对战系列。GBC 与 GBA 时代推出大量还原度极高的掌机决斗作品，让无数玩家沉迷于构筑卡组与召唤青眼白龙。",
        ),
        DioramaTheme.PACMAN to CategoryDossier(
            eraBadge = "1980 · 流行文化图腾",
            richDescription = "岩谷彻在南梦宫设计的世界级街机经典。黄色圆缺小人在迷宫中吞食豆子与能量丸反击幽灵，成为首个风靡全球的电子游戏文化符号。",
        ),
        DioramaTheme.HARVEST_MOON to CategoryDossier(
            eraBadge = "1996 · 模拟种田鼻祖",
            richDescription = "开创田园生活模拟品类的温情系列。GBA《矿石镇的伙伴们》以自由耕种、养殖、采矿与小镇恋爱物语成为无数玩家心中最治愈的掌机回忆。",
        ),
        DioramaTheme.DOUBLE_DRAGON to CategoryDossier(
            eraBadge = "1987 · 清版过关鼻祖",
            richDescription = "Technos 打造的横版清版动作里程碑。李比利与李吉米双兄弟使用肘击、旋风腿和拾取武器营救恋人，奠定了整个街机横版过关品类的标准模板。",
        ),
        DioramaTheme.STREETS_OF_RAGE to CategoryDossier(
            eraBadge = "1991 · 都市清版巅峰",
            richDescription = "世嘉 MD 平台最具代表性的横版清版动作系列。扎实爽快的格斗连招搭配古代佑三震撼时代的电子舞曲配乐，被誉为 16 位时代清版过关的巅峰之作。",
        ),
        DioramaTheme.RESIDENT_EVIL to CategoryDossier(
            eraBadge = "1996 · 生存恐怖之父",
            richDescription = "三上真司在 PS1 时代打造的生存恐怖标杆。固定镜头、有限弹药与洋馆解谜营造出令人窒息的压迫感，开启了全球丧尸题材动作冒险的新纪元。",
        ),
        DioramaTheme.TOMB_RAIDER to CategoryDossier(
            eraBadge = "1996 · 3D 探险先锋",
            richDescription = "劳拉·克劳馥领衔的 3D 动作解谜探险系列。在 PS1 初期便以自由攀爬、古墓机关与双枪激战惊艳世界，成为欧美 3D 游戏最具影响力的女性主角。",
        ),
        DioramaTheme.TALES_OF to CategoryDossier(
            eraBadge = "1995 · 动作 JRPG 名门",
            richDescription = "南梦宫打造的招牌日式 RPG 系列。以类似格斗游戏的线性即时动作战斗系统（LMBS）搭配动漫剧场版级演出与同伴互动，开创独特的冒险魅力。",
        ),
        DioramaTheme.PERSONA_SMT to CategoryDossier(
            eraBadge = "1987 · 恶魔交涉 RPG",
            richDescription = "Atlus 独树一帜的现代都市奇幻 RPG 谱系。以恶魔仲魔合成、哲学思辨与时尚校园日常闻名，在 SFC 与 PS1 时代便展现出极高的艺术个性。",
        ),
        DioramaTheme.GRADIUS to CategoryDossier(
            eraBadge = "1985 · 横版射击宗师",
            richDescription = "科乐美打造的横版卷轴射击经典。标志性的底部能量槽自由升级系统与“子机”编队射击，深刻影响了此后数十年的射击游戏设计。",
        ),
        DioramaTheme.R_TYPE to CategoryDossier(
            eraBadge = "1987 · 科幻弹幕先驱",
            richDescription = "Irem 开发的硬核科幻横版射击名作。独创可分离附着的无敌“Force”武装球与蓄力波动炮，配合极具压迫感的异形机械美学成为街机传奇。",
        ),
        DioramaTheme.NINJA_GAIDEN to CategoryDossier(
            eraBadge = "1988 · 过场动画先驱",
            richDescription = "Tecmo 打造的硬派忍者动作系列。FC 三部曲不仅以高速攀墙斩击和高难度闻名，更开创性地在 8 位机上呈现了极具电影感的过场剧情演出。",
        ),
        DioramaTheme.SHINOBI to CategoryDossier(
            eraBadge = "1987 · 世嘉忍道经典",
            richDescription = "世嘉旗下的冷峻忍者动作系列。主角乔·武藏以精准的手里剑投掷、二段跳与华丽忍术纵横都市与古堡，在街机与 MD 平台留下多款硬核名作。",
        ),
        DioramaTheme.GOLDEN_AXE to CategoryDossier(
            eraBadge = "1989 · 剑与魔法街机",
            richDescription = "世嘉打造的奇幻风清版动作经典。战士、亚马逊女战士与矮人并肩骑乘喷火巨龙、释放全屏魔法对抗魔头，是街机厅里极具辨识度的奇幻名作。",
        ),
        DioramaTheme.TEKKEN to CategoryDossier(
            eraBadge = "1994 · 3D 格斗之王",
            richDescription = "南梦宫在 PS1 时代引爆 3D 格斗革命的王牌系列。四键独立对应左右手脚的直觉操控与行云流水的空中浮空连段，令《铁拳 3》成为 PS1 必玩殿堂神作。",
        ),
        DioramaTheme.ADVENTURE_ISLAND to CategoryDossier(
            eraBadge = "1986 · 高桥名人大冒险",
            richDescription = "Hudson 以明星玩家“高桥名人”为原型打造的横版动作经典。踩滑板、掷石斧、骑恐龙吃水果维持体力，是红白机时代人气极高的阳光闯关名作。",
        ),
        DioramaTheme.BUBBLE_BOBBLE to CategoryDossier(
            eraBadge = "1986 · 经典双人合作",
            richDescription = "太东打造的固定画面合作动作神作。两只可爱小恐龙吐泡泡困住敌人再一举踩破，隐藏关卡与多结局设计让它在街机与 FC 时代长盛不衰。",
        ),
        DioramaTheme.PHANTASY_STAR to CategoryDossier(
            eraBadge = "1987 · 科幻 JRPG 先驱",
            richDescription = "世嘉打造的太空歌剧风格科幻 RPG 传奇。率先引入女性主角、动态怪物动画与星际旅行设定，MD《梦幻之星 IV》被公认为 16 位时代 RPG 杰作之一。",
        ),
        DioramaTheme.SANGOKUSHI to CategoryDossier(
            eraBadge = "1985 · 三国题材传奇",
            richDescription = "跨越策略与街机清版的东方历史热潮。无论是光荣运筹帷幄的《三国志》还是街机厅热血沸腾的《三国战纪》《吞食天地》，都承载着华语玩家的深厚情怀。",
        ),
        DioramaTheme.CAPCOM_BEATEMUP to CategoryDossier(
            eraBadge = "1989 · 街机清版黄金时代",
            richDescription = "Capcom 在 CPS 基板上缔造的横版清版动作黄金谱系。《快打旋风》《恐龙快打》《名将》《圆桌骑士》以无与伦比的打击感统治了整个 90 年代街机厅。",
        ),
        DioramaTheme.DRAGON_BALL to CategoryDossier(
            eraBadge = "1986 · 热血动漫经典",
            richDescription = "鸟山明殿堂级漫画改编的动作格斗与冒险系列。从 FC 卡牌 RPG 到 SFC《超武斗传》与 GBA《大冒险》《舞空斗剧》，还原龟派气功与赛亚人激战。",
        ),
        DioramaTheme.ONE_PIECE to CategoryDossier(
            eraBadge = "2000 · 伟大航路冒险",
            richDescription = "尾田荣一郎人气海贼冒险漫画改编作品。在 GBA 与 PS1 时代以爽快的横版动作与多人大乱斗呈现草帽一伙的热血羁绊。",
        ),
        DioramaTheme.SPIDERMAN to CategoryDossier(
            eraBadge = "1982 · 漫威蛛丝英雄",
            richDescription = "以纽约高楼荡蛛丝、攀墙潜行与敏捷格斗为特色的超级英雄动作系列，在 PS1 与 GBA 平台上推出了多款手感出色的动作佳作。",
        ),
        DioramaTheme.RAYMAN to CategoryDossier(
            eraBadge = "1995 · 育碧手绘童话",
            richDescription = "育碧标志性的无肢体童话风平台动作系列。以瑰丽如绘本的 2D 手绘美术、灵动配乐与富有挑战性的跳跃关卡征服了 PS1 与 GBA 玩家。",
        ),
        DioramaTheme.CRASH to CategoryDossier(
            eraBadge = "1996 · PS1 吉祥物传奇",
            richDescription = "顽皮狗在 PS1 时代一战成名的 3D 平台动作经典。旋转撞箱、骑小野猪逃亡与阿库阿库面具带来紧凑幽默的闯关体验，成为 PlayStation 时代象征。",
        ),
    )

    fun lookup(theme: DioramaTheme): CategoryDossier? = byTheme[theme]
}
