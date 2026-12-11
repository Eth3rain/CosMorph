package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.data.local.CommunityData
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.EventKind
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostTopics
import java.util.concurrent.TimeUnit

/**
 * 社区第一次打开时放进去的演示内容：几位 cos 服装作者、几条动态、几条评论，还有几场虚构的漫展和活动。
 * 配图和头像由调用方按「图片键」提供（见 [CommunityDemoAssets]），缺图时那条动态就没有配图。
 * 活动的时间按传入的「现在」往后排，所以永远是即将开始。
 */
object DemoCommunity {

    /** 演示内容的版本。存档里的版本比它低时，打开社区会换成新版的演示内容，见 [upgrade]。 */
    const val VERSION = 2

    /** 第一版演示用户的 id。升级时只换掉这些人发的内容，本人发的都保留。 */
    private val OLD_USERS = setOf("u_ling", "u_mu", "u_ye", "u_nan", "u_zhou")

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
                post(images, "p1", "u_ling", now - 13 * MINUTE,
                    "浴衣的腰带位置比日常裤腰高 3 cm，花火大会的味道才对。第一次完全按量体数据来做，腰带一次就系准了。#浴衣 #和服",
                    imageKeys = listOf("post01_a", "post01_b"), likes = 128),
                post(images, "p2", "u_nan", now - 42 * MINUTE,
                    "旗袍的领围只留 1 cm 松量，盘扣全部手缝。肩宽量准了，襟型才服帖。#旗袍 #手缝",
                    imageKeys = listOf("post02_a", "post02_b"), likes = 96),
                post(images, "p3", "u_mu", now - 2 * HOUR,
                    "做 cos 服前的量体打卡：穿贴身的薄衣服，正面、侧面各拍一张，离镜头 2 到 3 米，全身都要在画面里。" +
                        "这几个数据存好，之后每一套衣服都能接着用。#量体打卡 #新手向",
                    imageKeys = listOf("post03_a", "post03_b"),
                    allowAsExample = true, likes = 214),
                post(images, "p4", "u_ye", now - 5 * HOUR,
                    "铠甲的下摆加了衬布才立得住，肩甲的弧度按肩宽和臂根围放样。打版图在第二张。#铠甲 #打版",
                    imageKeys = listOf("post04_a", "post04_b"), likes = 173),
                post(images, "p5", "u_zhou", now - 27 * HOUR,
                    "打歌服试穿：袖口按臂长收短 2 cm，抬手的时候不会再往下滑。#打歌服 #试穿",
                    imageKeys = listOf("post05_a", "post05_b"), likes = 203),
                post(images, "p6", "u_xi", now - 50 * HOUR,
                    "舞台礼服的裙撑换了三层硬纱，比钢圈款轻一半，转圈的时候裙摆还是开的。#礼服 #舞台装",
                    imageKeys = listOf("post06_a", "post06_b"), likes = 157),
                post(images, "p7", "u_tao", now - 74 * HOUR,
                    "水手服的裙长按膝上 15 cm 来量，褶量 3 倍最挺，洗完也不会塌。#JK制服 #水手服",
                    imageKeys = listOf("post07_a", "post07_b"), likes = 88),
                post(images, "p8", "u_qing", now - 4 * DAY,
                    "男装 cos 也要量身：衬衫的领围和胸围放量比女装小，肩线要刚好落在肩点上。#男装 #量体打卡",
                    imageKeys = listOf("post08_a"), likes = 64),
                post(images, "p9", "u_nan", now - 5 * DAY,
                    "女仆装的围裙和荷叶边靠里面的衬裙撑起来，抽褶比例 1 : 2.5 最自然。#女仆装 #Lolita",
                    imageKeys = listOf("post09_a", "post09_b"), likes = 141),
                post(images, "p10", "u_ye", now - 6 * DAY,
                    "花饰礼服的胸衣：胸围和腰围差得越多，鲸骨排得越密。#礼服 #打版",
                    imageKeys = listOf("post10_a", "post10_b"), likes = 119),
                post(images, "p11", "u_ling", now - 8 * DAY,
                    "访问着先按腰围做好腰带，再配羽织。量体的时候记得穿贴身衣物，和服的腰位比西服高。#和服 #访问着",
                    imageKeys = listOf("post11_a", "post11_b"), likes = 92),
                post(images, "p12", "u_zhou", now - 9 * DAY,
                    "芭蕾舞裙的裙撑是平的：腰围量准，直径按身高来定。足尖鞋比日常鞋小半码。#芭蕾 #裙撑",
                    imageKeys = listOf("post12_a", "post12_b"), likes = 230),
                post(images, "p13", "u_mu", now - 11 * DAY,
                    "新手问得最多的三个数：身高、胸围、腰围。这三个量准了，大部分 cos 服的尺码就不用再猜。" +
                        "再加量一次臀围和肩宽，裙子、外套、铠甲都能用上。#新手向 #量体打卡",
                    likes = 301),
                post(images, "p14", "u_xi", now - 12 * DAY,
                    "机甲服的头盔是 3D 打印后打磨的，领口的卡扣按颈围留了 2 cm，穿脱才不卡下巴。#机甲 #道具",
                    imageKeys = listOf("post14_a", "post14_b"), likes = 176),
                post(images, "p15", "u_qing", now - 14 * DAY,
                    "哥特风大衣：立领的高度按颈长定，袖口做了双层，里面那层贴手腕。#哥特 #大衣",
                    imageKeys = listOf("post15_a", "post15_b"), likes = 83),
                post(images, "p16", "u_nan", now - 16 * DAY,
                    "韩服的裙腰系在胸下，所以胸围和下胸围都要量，裙长从胸下量到脚踝。#韩服 #古风",
                    imageKeys = listOf("post16_a"), likes = 70),
                post(images, "p17", "u_ling", now - 19 * DAY,
                    "浴衣第二版：落肩量减了 1 cm，肩线刚好在肩点上。#浴衣 #和服",
                    imageKeys = listOf("post17_a"), likes = 108),
                post(images, "p18", "u_zhou", now - 22 * DAY,
                    "试穿的时候记得拍背面。腰带的位置、下摆的长短，很多问题从背面才看得出来。#试穿 #小技巧",
                    likes = 154),
                post(images, "p19", "u_tao", now - 25 * DAY,
                    "歌剧风的半面具是纸浆翻模的，里面衬了绒布，戴一晚上也不磨。#歌剧 #面具",
                    imageKeys = listOf("post19_a", "post19_b"), likes = 67),
                post(images, "p20", "u_ye", now - 28 * DAY,
                    "舞会礼服的拖尾按身高的 1.2 倍来算，走动的时候不会踩到。#礼服 #拖尾",
                    imageKeys = listOf("post20_a"), likes = 190),
            ),
            // 评论的时间都晚于对应动态的发布时间
            comments = listOf(
                Comment("c1", "p1", "u_mu", now - 11 * MINUTE, "腰带的位置有没有按身高调？我做的总是偏低。"),
                Comment("c2", "p1", "u_ling", now - 8 * MINUTE, "有，以肚脐上 5 cm 为基准，再按腰围数据微调。"),
                Comment("c3", "p3", "u_nan", now - 100 * MINUTE, "正面、侧面各拍一张，这条太有用了，原来要离镜头这么远。"),
                Comment("c4", "p5", "u_ye", now - 26 * HOUR, "袖子改短之后，袖口的扣位也要跟着挪。"),
                Comment("c5", "p4", "u_zhou", now - 4 * HOUR, "肩甲的弧度是先出纸样，还是直接在模型上调？"),
                Comment("c6", "p4", "u_ye", now - 3 * HOUR, "先出纸样，上身之后再让模型改。"),
                Comment("c7", "p12", "u_nan", now - 8 * DAY, "裙撑的直径按身高的多少？"),
                Comment("c8", "p12", "u_zhou", now - 7 * DAY - 23 * HOUR, "大概是身高的一半，再小一点更利落。"),
                Comment("c9", "p13", "u_tao", now - 10 * DAY, "存一下，第一次做 cos 服正好用上。"),
                Comment("c10", "p13", "u_mu", now - 10 * DAY, "每套衣服的放量不一样，数据存好，放量单独记。"),
                Comment("c11", "p7", "u_ling", now - 3 * DAY, "褶量 3 倍是对的，我做 2.5 倍的时候洗一次就塌了。"),
                Comment("c12", "p20", "u_xi", now - 27 * DAY, "拖尾 1.2 倍身高，记下了，下次做礼服试试。"),
            ),
            events = events(images, now),
        )
    }

    /**
     * 活动都结束之后，按新的「现在」重新排一遍时间，封面沿用原来的。
     * 演示活动的时间是从写入那天算的，一个半月后都会过完；不重排的话活动列表就一直空着。
     */
    fun rollEvents(data: CommunityData, now: Long = System.currentTimeMillis()): CommunityData {
        val covers = data.events.associate { it.id to it.coverPath }
        return data.copy(events = events(emptyMap(), now).map { it.copy(coverPath = covers[it.id]) })
    }

    /** 六场虚构的活动，时间从 [now] 往后排，最晚的一场在一个半月后结束。 */
    private fun events(images: Map<String, String>, now: Long): List<CommunityEvent> = listOf(
                event(images, "e1", "星海动漫游戏展", EventKind.CONVENTION, now + 9 * DAY, now + 11 * DAY, "上海",
                    "国家会展中心（上海）", "event_01",
                    "华东地区规模最大的综合漫展之一：主舞台、同人区、手办模型区和 cos 巡游。" +
                        "cos 服请走「服装道具」通道入场，大型道具限高 2 米。",
                    going = 23600, tags = listOf("综合漫展", "cos 巡游", "同人区")),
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
                    going = 420, tags = listOf("礼服", "假面舞会")),
                event(images, "e5", "场外约拍 · 春日互勉", EventKind.SHOOT, now + 37 * DAY, now + 45 * DAY, "成都",
                    "青龙湖湿地公园", "event_05",
                    "约拍互助：登记想要的风格和时间段，现场匹配摄影和 coser，免费互勉。",
                    going = 5300, tags = listOf("约拍", "互勉", "春日")),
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
     */
    fun upgrade(old: CommunityData, images: Map<String, String>, now: Long = System.currentTimeMillis()): CommunityData {
        val fresh = seed(images, now)
        val keptPosts = old.posts.filterNot { it.authorId in OLD_USERS }
        val keptPostIds = keptPosts.mapTo(mutableSetOf()) { it.id }
        val freshUserIds = fresh.users.mapTo(mutableSetOf()) { it.id }
        val users = fresh.users + old.users.filterNot { it.id in freshUserIds }
        return fresh.copy(
            users = users,
            posts = fresh.posts + keptPosts,
            comments = fresh.comments + old.comments.filterNot { it.authorId in OLD_USERS || it.postId !in keptPostIds },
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

    private fun post(
        images: Map<String, String>,
        id: String,
        author: String,
        at: Long,
        text: String,
        imageKeys: List<String> = emptyList(),
        allowAsExample: Boolean = false,
        likes: Int = 0,
    ): Post = Post(
        id = id,
        authorId = author,
        createdAt = at,
        text = text,
        imagePaths = imageKeys.mapNotNull(images::get),
        topics = PostTopics.extract(text),
        allowAsExample = allowAsExample,
        likeCount = likes,
    )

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
    )
}
