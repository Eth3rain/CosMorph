package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.data.local.CommunityData
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.EventKind
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostTopics
import com.eth3rain.customtailoring.domain.PostZone
import com.eth3rain.customtailoring.markdown.Markdown
import com.eth3rain.customtailoring.markdown.mediaMarkdown
import java.util.concurrent.TimeUnit

/**
 * 社区第一次打开时放进去的演示内容：几位 cos 服装作者、几条动态、几条评论，还有几场虚构的漫展和活动。
 * 配图和头像由调用方按「图片键」提供（见 [CommunityDemoAssets]），缺图时那条动态就没有配图。
 * 活动的时间按传入的「现在」往后排，所以永远是即将开始。其中三场配了海报，放在探索顶上的轮播里。
 */
object DemoCommunity {

    /**
     * 演示内容的版本。存档里的版本比它低时，打开社区会换成新版的演示内容，见 [upgrade]。
     * 第三版给活动加了海报。第四版修正了升级规则：第二、三版的升级把后来加的几位演示用户的旧动态留了下来，
     * 和新版的重复，信息流往下滑到那里会崩；第四版把这些重复的换成新版的。
     * 第五版给动态加了分区（作品展示、教程攻略、求助问答、闲聊同好），并补了求助和闲聊的演示动态。
     * 第六版把教程类的演示动态写成了图文（Markdown 正文：标题、小标题、列表、公式、表格，配图夹在正文里，第一张置顶）。
     */
    const val VERSION = 7

    private val MINUTE = TimeUnit.MINUTES.toMillis(1)

    private val HOUR = TimeUnit.HOURS.toMillis(1)

    private val DAY = TimeUnit.DAYS.toMillis(1)

    fun seed(images: Map<String, String>, now: Long = System.currentTimeMillis()): CommunityData {
        val users = listOf(
            user(images, "u_ling", "小鹿缝缝", "接 cos 服定制，和风与礼服都做", 1280),
            user(images, "u_mu", "木木打版中", "版房产出，量体数据控", 860),
            user(images, "u_ye", "叶师傅的版房", "铠甲和外套都打版，细节控", 2140),
            user(images, "u_nan", "南栀的手作", "旗袍、韩服和 Lolita 都喜欢", 570),
            user(images, "u_zhou", "周周试衣间", "每一件 cos 服都先试穿", 1730),
            user(images, "u_xi", "汐月工坊", "打歌服和舞台装", 940),
            user(images, "u_tao", "桃井制衣", "JK 制服和水手服日常", 620),
            user(images, "u_qing", "青野裁缝铺", "男装 cos 也能量身做", 410),
        )
        return CommunityData(
            seeded = true,
            seedVersion = VERSION,
            users = users,
            posts = listOf(
                // 作品展示：做好的衣服、上身的效果，顺手说一句是怎么做的
                post(images, "p1", "u_ling", now - 13 * MINUTE,
                    "浴衣做好了，第一次完全按量体数据来做，腰带一次就系准了。腰带的位置比日常裤腰高 3 cm，花火大会的味道才对。#浴衣 #和服",
                    imageKeys = listOf("post01_a", "post01_b"), likes = 128, zone = PostZone.SHOWCASE),
                // 教程攻略：量体、打版、缝纫怎么做
                article(images, "p2", "u_nan", now - 42 * MINUTE, "旗袍的领围和盘扣", likes = 96, body = """旗袍的领围只留 **1 cm 松量**，盘扣全部手缝。肩宽量准了，襟型才服帖。#旗袍 #手缝

## 领围

领围 ${'$'}N = N_0 + 1\,\text{cm}${'$'}，${'$'}N_0${'$'} 是净领围。

- 领衬先烫出弧度再上
- 领口缝好之后熨一遍，等凉了再拆粗缝线

{{post02_a}}

## 盘扣

1. 布条斜着裁，折烫成细条
2. 按图盘出花型，边盘边缝定型
3. 全部手缝，一颗一颗对齐

{{post02_b}}

| 部位 | 松量 |
| --- | --- |
| 领围 | 1 cm |
| 肩宽 | 0 cm |
| 胸围 | 3 ~ 4 cm |
"""),
                article(images, "p3", "u_mu", now - 2 * HOUR, "做 cos 服前的量体打卡", allowAsExample = true, likes = 214, body = """做 cos 服之前先量一次体，之后的每一套衣服都能接着用这几个数据。#量体打卡 #新手向

## 拍照前的准备

1. 穿贴身的薄衣服，不要太厚
2. 头发扎起来，露出脖子和肩线
3. 站直，双脚与肩同宽，手自然下垂

{{post03_a}}

## 怎么拍

- 正面、侧面各拍一张
- 离镜头 **2 到 3 米**，全身都要在画面里
- 光从正面来，别背光

{{post03_b}}

## 量完之后

成品尺寸是在净体尺寸上加放松量：

$$\text{成品胸围} = \text{净胸围} + \text{放松量}$$

| 部位 | 从哪量 | 注意 |
| --- | --- | --- |
| 身高 | 头顶到脚底 | 不穿鞋 |
| 胸围 | 胸点水平一圈 | 不要憋气 |
| 腰围 | 腰最细处一圈 | 手自然放下 |
| 肩宽 | 左肩点到右肩点 | 沿背面量 |

这几个数据存好，之后每一套衣服都能接着用。
"""),
                article(images, "p4", "u_ye", now - 5 * HOUR, "铠甲的下摆和肩甲", likes = 173, body = """铠甲的下摆加了衬布才立得住，肩甲的弧度按肩宽和臂根围放样。打版图在第二张。#铠甲 #打版

- 下摆：里面衬一层硬衬布，边缘包边
- 肩甲：弧度按肩宽 ${'$'}S${'$'} 和臂根围 ${'$'}A${'$'} 放样

{{post04_a}}

## 放样的顺序

1. 先在纸上画出肩线
2. 按臂根围定肩甲的下缘
3. 每隔 3 cm 画一条弧线，连起来就是弧度

{{post04_b}}
"""),
                // 求助问答：提问题，等回答（回答在评论里）
                post(images, "p21", "u_tao", now - 7 * HOUR,
                    "求助：旗袍的襟总是往一边跑，是不是肩宽量大了？我按量体数据做的，胸围放量留了 4 cm，有人遇到过吗？#旗袍 #求助",
                    likes = 18, zone = PostZone.HELP),
                post(images, "p5", "u_zhou", now - 27 * HOUR,
                    "打歌服上身了。袖口按臂长收短 2 cm，抬手的时候不会再往下滑。#打歌服 #试穿",
                    imageKeys = listOf("post05_a", "post05_b"), likes = 203, zone = PostZone.SHOWCASE),
                post(images, "p6", "u_xi", now - 50 * HOUR,
                    "舞台礼服做好了。裙撑换了三层硬纱，比钢圈款轻一半，转圈的时候裙摆还是开的。#礼服 #舞台装",
                    imageKeys = listOf("post06_a", "post06_b"), likes = 157, zone = PostZone.SHOWCASE),
                article(images, "p7", "u_tao", now - 74 * HOUR, "水手服的裙长和褶量", likes = 88, pinned = 2, body = """水手服的裙长按**膝上 15 cm** 来量，褶量 3 倍最挺，洗完也不会塌。#JK制服 #水手服

- 裙长：从腰线量到膝上 15 cm
- 褶量：裙摆的总宽是腰围的 3 倍

${'$'}${'$'}W = 3 \times C$$

其中 ${'$'}W${'$'} 是裙摆总宽，${'$'}C${'$'} 是腰围。

{{post07_a}}

## 缝的时候

1. 褶子先烫定型再车上腰
2. 腰头里衬一层硬衬
3. 洗之前把褶子理顺，阴干

{{post07_b}}
"""),
                // 闲聊同好：找同好、晒收藏
                post(images, "p23", "u_nan", now - 3 * DAY,
                    "有没有同好一起做古风这条线？韩服、汉服、和服都想试试，想找几个人一起交流面料和版型。#古风 #找同好",
                    likes = 57, zone = PostZone.CHAT),
                article(images, "p8", "u_qing", now - 4 * DAY, "男装 cos 也要量身", likes = 64, body = """男装 cos 也要量身：衬衫的领围和胸围放量比女装小，肩线要刚好落在肩点上。#男装 #量体打卡

- 领围：留 1 cm，能塞进一根手指
- 胸围：放量 ${'$'}4 \sim 6\,\text{cm}${'$'}
- 肩线：落在肩点上，不往外

{{post08_a}}
"""),
                article(images, "p9", "u_nan", now - 5 * DAY, "女仆装的衬裙和抽褶", likes = 141, pinned = 2, body = """女仆装的围裙和荷叶边靠里面的衬裙撑起来，抽褶比例 **1 : 2.5** 最自然。#女仆装 #Lolita

$$\text{抽褶后长度} = \text{布料长度} \div 2.5$$

{{post09_a}}

- 衬裙两层，外面一层硬纱
- 荷叶边先抽褶再上，边上一圈细蕾丝

{{post09_b}}
"""),
                article(images, "p10", "u_ye", now - 6 * DAY, "花饰礼服的胸衣", likes = 119, pinned = 2, body = """花饰礼服的胸衣：胸围和腰围差得越多，鲸骨排得越密。#礼服 #打版

${'$'}${'$'}d = \frac{W}{n}$$

${'$'}d${'$'} 是鲸骨间距，${'$'}W${'$'} 是胸衣一周的宽度，${'$'}n${'$'} 是鲸骨根数。差得多的时候 ${'$'}n${'$'} 取大一点。

| 胸围 − 腰围 | 鲸骨根数 | 间距 |
| :---: | :---: | --- |
| 15 cm 以下 | 8 | 约 6 cm |
| 15 ~ 22 cm | 10 | 约 5 cm |
| 22 cm 以上 | 12 | 约 4 cm |

{{post10_a}}

- 鲸骨不要顶到胸点
- 侧缝那里留一点活动的余量

{{post10_b}}
"""),
                article(images, "p11", "u_ling", now - 8 * DAY, "访问着的腰带", likes = 92, pinned = 2, body = """访问着先按腰围做好腰带，再配羽织。量体的时候记得穿贴身衣物，和服的腰位比西服高。#和服 #访问着

- 腰位：肚脐上 5 cm，以腰围为准
- 腰带：${'$'}4\,\text{cm}${'$'} 宽，长度按腰围的 3 倍

{{post11_a}}

{{post11_b}}
"""),
                post(images, "p12", "u_zhou", now - 9 * DAY,
                    "芭蕾舞裙做好了。裙撑是平的：腰围量准，直径按身高来定。足尖鞋比日常鞋小半码。#芭蕾 #裙撑",
                    imageKeys = listOf("post12_a", "post12_b"), likes = 230, zone = PostZone.SHOWCASE),
                article(images, "p13", "u_mu", now - 11 * DAY, "新手先量准这三个数", likes = 301, body = """新手问得最多的三个数：**身高、胸围、腰围**。这三个量准了，大部分 cos 服的尺码就不用再猜。#新手向 #量体打卡

## 这三个数怎么量

1. **身高**：不穿鞋，头顶到脚底
2. **胸围**：过胸点水平一圈，尺贴着不勒
3. **腰围**：腰最细的地方水平一圈

## 为什么要量准

放量是在净体尺寸上加的，净体量偏了，加出来的成品尺寸也跟着偏：

$$\text{成品尺寸} = \text{净体尺寸} + \text{放松量}$$

比如做衬衫的时候，胸围的放松量 ${'$'}e${'$'} 一般留 ${'$'}6 \sim 10\,\text{cm}${'$'}，那么

${'$'}${'$'}B = B_0 + e$$

## 再加量两个

- **臀围**：裙子、裤子的依据
- **肩宽**：外套、铠甲的依据

> 每套衣服的放量不一样，数据存好，放量单独记。
"""),
                post(images, "p14", "u_xi", now - 12 * DAY,
                    "机甲服的头盔做好了。3D 打印后打磨的，领口的卡扣按颈围留了 2 cm，穿脱才不卡下巴。#机甲 #道具",
                    imageKeys = listOf("post14_a", "post14_b"), likes = 176, zone = PostZone.SHOWCASE),
                article(images, "p15", "u_qing", now - 14 * DAY, "哥特风大衣的立领", likes = 83, pinned = 2, body = """哥特风大衣：立领的高度按颈长定，袖口做了双层，里面那层贴手腕。#哥特 #大衣

1. 量颈长：从颈根到下颌
2. 立领高度取颈长的三分之一
3. 袖口外层放宽 2 cm，里层按腕围收

{{post15_a}}

{{post15_b}}
"""),
                article(images, "p16", "u_nan", now - 16 * DAY, "韩服的量法", likes = 70, body = """韩服的裙腰系在胸下，所以胸围和下胸围都要量，裙长从胸下量到脚踝。#韩服 #古风

1. **胸围**：过胸点一圈
2. **下胸围**：胸下缘一圈，裙腰就系在这里
3. **裙长**：从下胸围量到脚踝

{{post16_a}}

> 短袄的袖子按臂长加 5 cm，袖口才垂得下来。
"""),
                post(images, "p22", "u_qing", now - 17 * DAY,
                    "第一次给自己做铠甲，肩甲的弧度是先出纸样，还是直接在模型上调？#铠甲 #求助",
                    likes = 9, zone = PostZone.HELP),
                post(images, "p17", "u_ling", now - 19 * DAY,
                    "浴衣第二版。落肩量减了 1 cm，肩线刚好在肩点上。#浴衣 #和服",
                    imageKeys = listOf("post17_a"), likes = 108, zone = PostZone.SHOWCASE),
                post(images, "p24", "u_zhou", now - 20 * DAY,
                    "今天整理试衣间，翻出去年做的三套 cos 服，每一套的量体数据都还留着。数据存好真的方便，想返工随时能接着改。#晒一晒",
                    likes = 42, zone = PostZone.CHAT),
                article(images, "p18", "u_zhou", now - 22 * DAY, "试穿的时候记得拍背面", likes = 154, body = """试穿的时候记得拍背面。腰带的位置、下摆的长短，很多问题从背面才看得出来。#试穿 #小技巧

- 手机架在身后 2 米处，和腰一样高
- 正面、背面、侧面各拍一张
- 拍完和制版数据对一遍

> 背面的照片也可以交给「试穿」的对话流程。
"""),
                post(images, "p25", "u_xi", now - 23 * DAY,
                    "下个月的漫展有人一起吗？想约一场打歌服的场照，摄影还在找。#漫展 #约拍",
                    likes = 35, zone = PostZone.CHAT),
                post(images, "p19", "u_tao", now - 25 * DAY,
                    "歌剧风的半面具做好了。纸浆翻模的，里面衬了绒布，戴一晚上也不磨。#歌剧 #面具",
                    imageKeys = listOf("post19_a", "post19_b"), likes = 67, zone = PostZone.SHOWCASE),
                post(images, "p20", "u_ye", now - 28 * DAY,
                    "舞会礼服做好了。拖尾按身高的 1.2 倍来算，走动的时候不会踩到。#礼服 #拖尾",
                    imageKeys = listOf("post20_a"), likes = 190, zone = PostZone.SHOWCASE),
            ),
            // 评论的时间都晚于对应动态的发布时间
            comments = listOf(
                Comment("c1", "p1", "u_mu", now - 11 * MINUTE, "腰带的位置有没有按身高调？我做的总是偏低。"),
                Comment("c2", "p1", "u_ling", now - 8 * MINUTE, "有，以肚脐上 5 cm 为基准，再按腰围数据微调。"),
                Comment("c3", "p3", "u_nan", now - 100 * MINUTE, "正面、侧面各拍一张，这条太有用了，原来要离镜头这么远。"),
                Comment("c4", "p5", "u_ye", now - 26 * HOUR, "袖子改短之后，袖口的扣位也要跟着挪。"),
                Comment("c5", "p4", "u_zhou", now - 4 * HOUR, "肩甲的弧度是先出纸样，还是直接在模型上调？"),
                Comment("c6", "p4", "u_ye", now - 3 * HOUR, "先出纸样，上身之后再让模型改。"),
                // 求助问答的回答
                Comment("c13", "p21", "u_mu", now - 6 * HOUR, "先看肩线的位置，落在肩点外面就会往一边拉。把肩宽按量体数据再核一遍，前片比后片多放 0.5 cm 试试。"),
                Comment("c14", "p21", "u_nan", now - 5 * HOUR, "盘扣的位置也有关系，第一颗扣子往上挪 1 cm 看看。"),
                Comment("c7", "p12", "u_nan", now - 8 * DAY, "裙撑的直径按身高的多少？"),
                Comment("c8", "p12", "u_zhou", now - 7 * DAY - 23 * HOUR, "大概是身高的一半，再小一点更利落。"),
                Comment("c9", "p13", "u_tao", now - 10 * DAY, "存一下，第一次做 cos 服正好用上。"),
                Comment("c10", "p13", "u_mu", now - 10 * DAY, "每套衣服的放量不一样，数据存好，放量单独记。"),
                Comment("c11", "p7", "u_ling", now - 3 * DAY, "褶量 3 倍是对的，我做 2.5 倍的时候洗一次就塌了。"),
                Comment("c16", "p23", "u_ling", now - 2 * DAY, "算我一个，和风的话可以先从访问着开始。"),
                Comment("c15", "p22", "u_ye", now - 15 * DAY - 21 * HOUR, "先出纸样，上身之后再让模型改。"),
                Comment("c12", "p20", "u_xi", now - 27 * DAY, "拖尾 1.2 倍身高，记下了，下次做礼服试试。"),
                Comment("c17", "p25", "u_zhou", now - 22 * DAY, "约我！打歌服我有两套，可以换着拍。"),
            ),
            events = events(images, now),
        )
    }

    /**
     * 活动都结束之后，按新的「现在」重新排一遍时间，封面和海报沿用原来的。
     * 演示活动的时间是从写入那天算的，一个半月后都会过完；不重排的话活动列表就一直空着。
     */
    fun rollEvents(data: CommunityData, now: Long = System.currentTimeMillis()): CommunityData {
        val before = data.events.associateBy { it.id }
        return data.copy(
            events = events(emptyMap(), now).map { event ->
                // 新增的演示活动以前没有配图，那就没有可沿用的
                val old = before[event.id] ?: return@map event
                event.copy(coverPath = old.coverPath, bannerPath = old.bannerPath, bannerFigurePath = old.bannerFigurePath)
            },
        )
    }

    /** 六场虚构的活动，时间从 [now] 往后排，最晚的一场在一个半月后结束。 */
    private fun events(images: Map<String, String>, now: Long): List<CommunityEvent> = listOf(
                event(images, "e1", "星海动漫游戏展", EventKind.CONVENTION, now + 9 * DAY, now + 11 * DAY, "上海",
                    "国家会展中心（上海）", "event_01",
                    "华东地区规模最大的综合漫展之一：主舞台、同人区、手办模型区和 cos 巡游。" +
                        "cos 服请走「服装道具」通道入场，大型道具限高 2 米。",
                    going = 23600, tags = listOf("综合漫展", "cos 巡游", "同人区"),
                    bannerKey = "banner_e1", figureKey = "figure_e1"),
                event(images, "e2", "冬日祭 · 白夜漫展", EventKind.CONVENTION, now + 21 * DAY, now + 22 * DAY, "广州",
                    "广交会展馆 B 区", "event_02",
                    "年末的二次元祭典：画师签名会、声优舞台，还有痛包和痛车展示。",
                    going = 12800, tags = listOf("签名会", "痛车", "冬装 cos")),
                event(images, "e3", "月下古风游园会", EventKind.MEETUP, now + 16 * DAY, now + 16 * DAY + 6 * HOUR, "杭州",
                    "曲院风荷", "event_03",
                    "汉服、和风与古风 cos 的同城面基：提灯夜游、妆造互助，现场可以借到屏风和灯笼拍照。",
                    going = 860, tags = listOf("古风", "面基", "夜游")),
                event(images, "e4", "假面舞会 · 同好晚宴", EventKind.MEETUP, now + 30 * DAY, now + 30 * DAY + 5 * HOUR, "上海",
                    "静安 · 艺术中心", "event_04",
                    "礼服与正装 cos 的主题面基：假面舞会加晚宴，进场需要着装符合主题。",
                    going = 420, tags = listOf("礼服", "假面舞会"),
                    bannerKey = "banner_e4", figureKey = "figure_e4"),
                event(images, "e5", "场外约拍 · 春日互勉", EventKind.SHOOT, now + 37 * DAY, now + 45 * DAY, "成都",
                    "青龙湖湿地公园", "event_05",
                    "约拍互助：登记想要的风格和时间段，现场匹配摄影和 coser，免费互勉。",
                    going = 5300, tags = listOf("约拍", "互勉", "春日"),
                    bannerKey = "banner_e5", figureKey = "figure_e5"),
                event(images, "e6", "新手量体与打版入门（线上）", EventKind.WORKSHOP, now + 5 * DAY, now + 5 * DAY + 2 * HOUR,
                    "线上", "直播会议", "event_06",
                    "从量体开始做第一套 cos 服：要量哪几个尺寸、放量怎么加、怎样把数据交给对话流程。" +
                        "结束后可以带着自己的数据来提问。",
                    going = 1500, tags = listOf("新手向", "量体", "线上")),
    )

    /**
     * 把旧版存档升级到当前版本：旧版演示用户和他们的动态、评论换成新版演示内容。
     * 本人发的动态和评论、关注的人都保留（评论所在的动态还在、关注的人还在的才留），
     * 演示用户以外的人也保留。
     *
     * 旧内容算不算演示内容，按**新版**的演示用户和演示动态来认：作者是新版演示用户，或者 id 和新版演示动态相同的，都换掉。
     * 不能只认第一版的那几位用户——后来加的演示用户会被漏掉，他们的旧动态留下来就和新版的重复
     * （信息流靠 id 认每一条，重复了会崩）。
     */
    fun upgrade(old: CommunityData, images: Map<String, String>, now: Long = System.currentTimeMillis()): CommunityData {
        val fresh = seed(images, now)
        val demoUsers = fresh.users.mapTo(mutableSetOf()) { it.id }
        val demoPosts = fresh.posts.mapTo(mutableSetOf()) { it.id }
        // 存档里同一条动态存了两份的话只留一份
        val keptPosts = old.posts.filterNot { it.authorId in demoUsers || it.id in demoPosts }.distinctBy { it.id }
        val keptPostIds = keptPosts.mapTo(mutableSetOf()) { it.id }
        val users = fresh.users + old.users.filterNot { it.id in demoUsers }
        return fresh.copy(
            users = users,
            posts = fresh.posts + keptPosts,
            comments = fresh.comments +
                old.comments.filterNot { it.authorId in demoUsers || it.postId !in keptPostIds }.distinctBy { it.id },
            // 关注的人还在的才留
            following = old.following.filter { id -> users.any { it.id == id } },
        )
    }

    /** 演示用户主页的横幅（图片键），借用活动封面的图。 */
    private val COVERS = mapOf(
        "u_ling" to "event_01",
        "u_mu" to "event_06",
        "u_ye" to "event_04",
        "u_nan" to "event_05",
        "u_zhou" to "event_02",
        "u_xi" to "event_06",
        "u_tao" to "event_01",
        "u_qing" to "event_03",
    )

    private fun user(images: Map<String, String>, id: String, nickname: String, bio: String, followers: Int) =
        CommunityUser(
            id,
            nickname,
            bio,
            followers = followers,
            avatarPath = images["avatar_${id.removePrefix("u_")}"],
            coverPath = COVERS[id]?.let(images::get),
        )

    /** 演示正文里单独一行的 `{{图片键}}`：换成那张演示配图。 */
    private val picture = Regex("""^\{\{([a-z0-9_]+)\}\}$""")

    /** 换好之后的一行图片：`![](<路径>)`。 */
    private val pictureLine = Regex("""^!\[\]\(<[^>]+>\)$""")

    /**
     * 一条只有一段文字加一排配图的演示动态（老写法）。[zone] 是发到了哪个分区；不写就是「教程攻略」（演示内容大都是做法和经验）。
     */
    private fun post(
        images: Map<String, String>,
        id: String,
        author: String,
        at: Long,
        text: String,
        imageKeys: List<String> = emptyList(),
        allowAsExample: Boolean = false,
        likes: Int = 0,
        zone: PostZone = PostZone.GUIDE,
    ): Post = Post(
        id = id,
        authorId = author,
        createdAt = at,
        text = text,
        imagePaths = imageKeys.mapNotNull(images::get),
        topics = PostTopics.extract(text),
        allowAsExample = allowAsExample,
        likeCount = likes,
        zone = zone,
    )

    /**
     * 一条图文演示动态：[body] 是 Markdown 正文，单独一行的 `{{图片键}}` 换成那张演示配图（没有图的那一行去掉）。
     * 开头 [pinned] 张图当置顶图，正文里不再重复它们；纯文字、话题、配图都从正文里算出来，和发布页发出去的一模一样。
     */
    private fun article(
        images: Map<String, String>,
        id: String,
        author: String,
        at: Long,
        title: String,
        allowAsExample: Boolean = false,
        likes: Int = 0,
        zone: PostZone = PostZone.GUIDE,
        pinned: Int = 1,
        body: String,
    ): Post {
        val lines = body.lines().mapNotNull { line ->
            val key = picture.find(line.trim())?.groupValues?.get(1) ?: return@mapNotNull line
            images[key]?.let(::mediaMarkdown)
        }
        // 开头几张图从正文里拿出来当置顶图（多了可以左右滑）
        val top = lines.indices.filter { pictureLine.containsMatchIn(lines[it]) }.take(pinned)
        val covers = top.mapNotNull { Markdown.imagesIn(lines[it]).firstOrNull() }
        val content = lines.filterIndexed { index, _ -> index !in top }.joinToString("\n")
        val plain = Markdown.plainText(content)
        val pictures = Markdown.imagesIn(content)
        return Post(
            id = id,
            authorId = author,
            createdAt = at,
            text = plain,
            imagePaths = covers + pictures,
            topics = PostTopics.extract(plain),
            allowAsExample = allowAsExample,
            likeCount = likes,
            title = title,
            zone = zone,
            content = content,
            covers = covers,
        )
    }

    private fun event(
        images: Map<String, String>,
        id: String,
        title: String,
        kind: EventKind,
        startAt: Long,
        endAt: Long,
        city: String,
        venue: String,
        coverKey: String,
        summary: String,
        going: Int,
        tags: List<String>,
        bannerKey: String? = null,
        figureKey: String? = null,
    ): CommunityEvent = CommunityEvent(
        id = id,
        title = title,
        coverPath = images[coverKey],
        kind = kind,
        startAt = startAt,
        endAt = endAt,
        city = city,
        venue = venue,
        summary = summary,
        going = going,
        tags = tags,
        bannerPath = bannerKey?.let(images::get),
        bannerFigurePath = figureKey?.let(images::get),
    )
}
