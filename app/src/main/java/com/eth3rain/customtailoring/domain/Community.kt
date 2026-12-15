package com.eth3rain.customtailoring.domain

import com.eth3rain.customtailoring.markdown.Markdown
import com.eth3rain.customtailoring.markdown.MediaKind
import com.eth3rain.customtailoring.markdown.mediaMarkdown
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** 一条动态最多能带几张图，置顶的也算。 */
const val MAX_POST_IMAGES = 20

/** 一条动态最多带几个视频，置顶的那个也算。 */
const val MAX_POST_VIDEOS = 3

/** 一个视频最大多少字节。 */
const val MAX_VIDEO_BYTES = 100L * 1024 * 1024

/** 正文（Markdown 源码）的最大长度。 */
const val MAX_POST_CONTENT = 20000

/** 没有正文字段的老动态，文字的最大长度。 */
const val MAX_POST_TEXT = 500

/** 一条动态标题的最大长度。标题是选填的。 */
const val MAX_POST_TITLE = 20

/** 一条评论的最大长度。 */
const val MAX_COMMENT_TEXT = 200

/** 社区里的一位用户。 */
@Serializable
data class CommunityUser(
    val id: String,
    val nickname: String,
    val bio: String = "",
    /** 关注这位用户的人数。 */
    val followers: Int = 0,
    /** 头像在应用内的路径；没有就显示昵称的第一个字。 */
    val avatarPath: String? = null,
    /** 主页顶上横幅在应用内的路径；没有就显示粉紫渐变。 */
    val coverPath: String? = null,
) {
    companion object {
        /** 这台手机上的用户在社区里的固定身份，不随本地 / 云端账户变化。 */
        const val ME = "me"
    }
}

/**
 * 动态发到了哪个分区。社区「分区」里的板块按发帖的目的分（用户 2026-12-14 选的），不看衣服是哪一类——那是话题（#）的事。
 * 发动态时选一个，也可以不选；不选的只出现在「探索」里，不进任何分区。加这个字段之前发的动态读出来也是没有分区。
 */
@Serializable
enum class PostZone(val label: String) {
    /** 做好的衣服、上身和舞台照。 */
    SHOWCASE("作品展示"),

    /** 量体、打版、缝纫的做法和经验。 */
    GUIDE("教程攻略"),

    /** 提问题、等回答。 */
    HELP("求助问答"),

    /** 找同好、晒收藏、闲聊。 */
    CHAT("闲聊同好"),
}

/** 一条社区动态。 */
@Serializable
data class Post(
    val id: String,
    val authorId: String,
    val createdAt: Long,
    val text: String,
    /** 配图的应用内路径，最多 [MAX_POST_IMAGES] 张。 */
    val imagePaths: List<String> = emptyList(),
    /** 话题，不带 #，由文字里解析出来。 */
    val topics: List<String> = emptyList(),
    /** 作者同意把这条动态的照片用作拍摄示例。 */
    val allowAsExample: Boolean = false,
    /** 点赞数。 */
    val likeCount: Int = 0,
    /** 本人是否已经点过赞。 */
    val liked: Boolean = false,
    /** 标题，选填，最长 [MAX_POST_TITLE] 个字；没填的是空串。加这个字段之前存的动态读出来也是空串。 */
    val title: String = "",
    /** 发到了哪个分区，没选的是空。 */
    val zone: PostZone? = null,
    /**
     * 正文，Markdown 写法：标题、列表、公式、夹在文字中间的图片和视频都写在里面。
     * 加这个字段之前发的动态是空串，正文按 [body] 现算。
     */
    val content: String = "",
    /**
     * 置顶的视频，最多一个；没有是空。加多张置顶图之前，这里存的也可能是唯一的那张置顶图，打开时并进 [coverPictures]。
     * 有置顶视频就没有置顶图，两个只能选一个。
     */
    val cover: String? = null,
    /** 置顶的图的应用内路径，按先后排，可以有多张；置顶的是视频时是空的。加这个字段之前存的动态读出来是空的。 */
    val covers: List<String> = emptyList(),
    /** 正文里的视频的应用内路径，最多 [MAX_POST_VIDEOS] 个（置顶是视频也算一个）。 */
    val videoPaths: List<String> = emptyList(),
) {
    /** 置顶的图也算：只放了置顶图、正文里没有图的动态同样是带照片的。 */
    val isExample: Boolean get() = allowAsExample && picturePaths.isNotEmpty()

    /** 置顶的视频：[cover] 是视频时才有。 */
    val coverVideo: String? get() = cover?.takeIf { MediaKind.of(it) == MediaKind.VIDEO }

    /**
     * 置顶的图，按先后排。置顶的是视频就没有图；老文件里只有一张的那张（存在 [cover] 里）也算。
     * 加置顶之前的老动态（正文是按 [body] 现算的）没有存过置顶，第一张配图就是置顶图；
     * 新版的动态没置顶就是没有，正文里的图不算。
     */
    val coverPictures: List<String>
        get() {
            if (coverVideo != null) return emptyList()
            val stored = (covers + listOfNotNull(cover)).filter { MediaKind.of(it) == MediaKind.IMAGE }.distinct()
            if (stored.isNotEmpty()) return stored
            return if (content.isEmpty()) imagePaths.filter { MediaKind.of(it) == MediaKind.IMAGE }.take(1) else emptyList()
        }

    /** 这条动态里的图片，置顶的在前，不重复；视频不在里面。 */
    val picturePaths: List<String>
        get() = (coverPictures + imagePaths).filter { MediaKind.of(it) == MediaKind.IMAGE }.distinct()

    /**
     * 详情页上有没有置顶（图或视频）：只看真的置顶了的，和 [coverPath] 不一样——那个是给卡片当封面用的，
     * 新版的动态没置顶时也拿第一张正文里的图顶上。
     */
    val hasPinned: Boolean get() = coverVideo != null || coverPictures.isNotEmpty()

    /** 信息流的卡片当封面用的那一个：置顶的视频、第一张置顶图；没置顶的用第一张配图。 */
    val coverPath: String? get() = coverVideo ?: coverPictures.firstOrNull() ?: imagePaths.firstOrNull()

    /**
     * 详情页的正文（Markdown）：新版动态存的就是正文；老动态是那段文字，后面接上置顶图以外的配图。
     * 老动态的文件不改，每次打开现算。
     */
    val body: String
        get() = if (content.isNotEmpty()) {
            content
        } else {
            buildString {
                append(text)
                imagePaths.drop(1).forEach { append("\n\n").append(mediaMarkdown(it)) }
            }
        }

    /** 这条动态用到的所有图片和视频文件：置顶的、正文里的图、正文里的视频，不重复。 */
    val mediaPaths: List<String> get() = (listOfNotNull(coverVideo) + covers + imagePaths + videoPaths).distinct()
}

/** 一条评论。 */
@Serializable
data class Comment(
    val id: String,
    val postId: String,
    val authorId: String,
    val createdAt: Long,
    val text: String,
)

/** 一张可以用作拍摄示例的社区照片。 */
data class ExamplePhoto(
    val path: String,
    val authorId: String,
    val authorName: String,
)

/** 活动的类型。 */
@Serializable
enum class EventKind(val label: String) {
    CONVENTION("漫展"),
    MEETUP("面基"),
    SHOOT("约拍"),
    WORKSHOP("讲座"),
}

/** 一场活动或漫展。现在是演示内容，只能看，不能报名。 */
@Serializable
data class CommunityEvent(
    val id: String,
    val title: String,
    /** 封面在应用内的路径；没有就不配图。 */
    val coverPath: String? = null,
    val kind: EventKind = EventKind.CONVENTION,
    val startAt: Long,
    val endAt: Long,
    val city: String = "",
    val venue: String = "",
    val summary: String = "",
    /** 想去的人数。 */
    val going: Int = 0,
    val tags: List<String> = emptyList(),
    /** 探索顶上海报的背景图（横版的场景）；没有就不做成海报。 */
    val bannerPath: String? = null,
    /** 海报右边的人物图；没有的话海报只放背景。 */
    val bannerFigurePath: String? = null,
)

/**
 * 发布或修改动态时交上来的内容，是这条动态改完之后的整个样子。话题从文字里解析，不用单独传。
 * 正文用 Markdown 写的时候由 [PostDraft.of] 从正文算出文字、配图和视频；只有一段文字加几张配图的老写法照旧能发。
 * 置顶的图（[covers]）和置顶的视频（[coverVideo]）只能选一个。
 */
data class PostDraft(
    /** 去掉 Markdown 记号的纯文字。 */
    val text: String,
    /** 配图的应用内路径，置顶的那张排在第一个。 */
    val imagePaths: List<String> = emptyList(),
    val allowAsExample: Boolean = false,
    /** 标题，选填；空串是不要标题。 */
    val title: String = "",
    /** 发到哪个分区，可以不选。 */
    val zone: PostZone? = null,
    /** 正文（Markdown）；空串表示这条动态只有文字和配图。 */
    val content: String = "",
    /** 置顶的视频，最多一个；有置顶图（[covers]）时是空。 */
    val coverVideo: String? = null,
    /** 正文里的视频的应用内路径。 */
    val videoPaths: List<String> = emptyList(),
    /** 置顶的图的应用内路径，可以有多张；置顶的是视频时是空的。 */
    val covers: List<String> = emptyList(),
) {
    companion object {
        /**
         * 正文用 Markdown 写的动态：文字、配图、视频都从正文 [content] 和置顶算出来。
         * 置顶的图 [covers] 和置顶的视频 [coverVideo] 只能选一个，两个都给了只认视频。
         */
        fun of(
            content: String,
            covers: List<String> = emptyList(),
            coverVideo: String? = null,
            title: String = "",
            zone: PostZone? = null,
            allowAsExample: Boolean = false,
        ): PostDraft {
            val video = coverVideo?.takeIf { it.isNotBlank() }
            val pictures = covers.filter { it.isNotBlank() }.distinct().takeIf { video == null }.orEmpty()
            return PostDraft(
                text = Markdown.plainText(content),
                imagePaths = Markdown.imagesIn(content).distinct(),
                allowAsExample = allowAsExample,
                title = title,
                zone = zone,
                content = content.trim(),
                coverVideo = video,
                videoPaths = (listOfNotNull(video) + Markdown.videosIn(content)).distinct(),
                covers = pictures,
            )
        }
    }
}

/**
 * 社区操作的门槛：只有云端账户能发动态、关注别人、点赞和评论，本地账户只能浏览。
 * 仓库写入之前和界面都用这一个判断。
 */
object CommunityAccess {

    /** 按现在的账户，能不能发动态、关注、点赞、评论。 */
    fun canInteract(account: AccountState): Boolean = account.isCloud

    /** 本地账户点了这些操作时的提示。 */
    const val SIGN_IN_HINT = "本地账户只能浏览社区，注册或登录云端账户后才能发动态、关注、点赞和评论"
}

/**
 * 社区数据仓库。后端接口还没有给出，目前只有本机实现。
 * 写入类的操作（发布、修改、删除、点赞、评论、关注）只有云端账户能做，本地账户只能浏览，见 [CommunityAccess]。
 */
interface CommunityRepository {

    /** 全部动态，最新的在前。 */
    val posts: StateFlow<List<Post>>

    /** 除本人以外的用户，按 id 索引。 */
    val users: StateFlow<Map<String, CommunityUser>>

    /** 全部评论，最新的在前。 */
    val comments: StateFlow<List<Comment>>

    /** 本人关注的用户 id。 */
    val following: StateFlow<Set<String>>

    /** 活动和漫展，按开始时间从近到远；已结束的不在里面。 */
    val events: StateFlow<List<CommunityEvent>>

    suspend fun ensureLoaded()

    suspend fun post(id: String): Post?

    /** 发布一条动态，返回发出去的那条；现在的账户不能发动态时返回 null。 */
    suspend fun publish(draft: PostDraft): Post?

    /**
     * 把本人的动态改成 [draft] 的样子：文字、正文、置顶图、配图、视频、标题、分区、示例授权全都以 [draft] 为准。
     * 话题跟着新文字重新解析；改完之后没有人再用的图片和视频文件会删掉。
     */
    suspend fun update(id: String, draft: PostDraft)

    /** 删除本人的动态，连同它的评论和不再使用的图片、视频。 */
    suspend fun delete(id: String)

    /** 点赞或取消点赞。 */
    suspend fun toggleLike(id: String)

    /** 给一条动态发评论；动态不存在或文字为空时返回 null。 */
    suspend fun addComment(postId: String, text: String): Comment?

    /** 只能删除本人的评论。 */
    suspend fun deleteComment(id: String)

    /** 关注或取消关注，返回操作之后是否已关注。不能关注自己。 */
    suspend fun toggleFollow(userId: String): Boolean

    /** 同意用作拍摄示例的动态，最新的在前。 */
    suspend fun examplePosts(): List<Post>

    fun isMine(post: Post): Boolean = post.authorId == CommunityUser.ME

    fun isMine(comment: Comment): Boolean = comment.authorId == CommunityUser.ME
}

/** 信息流的排序。 */
enum class FeedSort(val label: String) {
    SMART("综合"),
    LATEST("最新"),
    HOT("最热"),
}

/**
 * 社区主页上的一个板块。「探索」「关注」是固定的两档；「分区」里是按发帖的目的分的四个板块（见 [PostZone]）和「漫展活动」。
 * [following] 是「关注」，[events] 是「漫展活动」，[zone] 不为空时是动态的某个分区；三个都不是就是「探索」。
 */
data class FeedCategory(
    val label: String,
    val following: Boolean = false,
    val events: Boolean = false,
    val zone: PostZone? = null,
) {
    /** 是不是「分区」里的板块（漫展活动，或者动态的四个分区之一）。 */
    val isZone: Boolean get() = events || zone != null

    companion object {
        val RECOMMEND = FeedCategory(label = "探索")
        val FOLLOWING = FeedCategory(label = "关注", following = true)
        val EVENTS = FeedCategory(label = "漫展活动", events = true)

        /** 动态的某个分区。 */
        fun of(zone: PostZone) = FeedCategory(label = zone.label, zone = zone)
    }
}

/** 信息流的筛选和搜索规则，都是纯函数，界面按需组合。 */
object CommunityQueries {

    /** 「综合」排序里新鲜度的满分，也是满分保持的时长（小时）。 */
    const val FRESH_HOURS = 72

    private const val HOUR = 3_600_000L

    /** 「关注」栏目：只看关注的人发的动态。 */
    fun following(posts: List<Post>, following: Set<String>): List<Post> =
        posts.filter { it.authorId in following }

    /** 我关注的用户列表：按社区资料表取出，关注者多的在前，同样多的按昵称的字符顺序。 */
    fun followedUsers(users: Map<String, CommunityUser>, following: Set<String>): List<CommunityUser> =
        following.mapNotNull { users[it] }
            .sortedWith(compareByDescending<CommunityUser> { it.followers }.thenBy { it.nickname })

    fun byAuthor(posts: List<Post>, userId: String): List<Post> =
        posts.filter { it.authorId == userId }

    fun commentsOf(comments: List<Comment>, postId: String): List<Comment> =
        comments.filter { it.postId == postId }

    fun inTopic(posts: List<Post>, topic: String): List<Post> =
        posts.filter { topic in it.topics }

    /** 某个分区里的动态：发动态时选了这个分区的。没选分区的哪一档都不在。 */
    fun inZone(posts: List<Post>, zone: PostZone): List<Post> =
        posts.filter { it.zone == zone }

    /**
     * 给动态排序。「最新」按发布时间，「最热」按点赞数（一样的按时间），
     * 「综合」是点赞数加新鲜度（见 [freshness]），再按时间。
     */
    fun sorted(posts: List<Post>, sort: FeedSort, now: Long = System.currentTimeMillis()): List<Post> = when (sort) {
        FeedSort.LATEST -> posts.sortedByDescending { it.createdAt }
        FeedSort.HOT -> posts.sortedWith(compareByDescending<Post> { it.likeCount }.thenByDescending { it.createdAt })
        FeedSort.SMART -> posts.sortedWith(
            compareByDescending<Post> { it.likeCount + freshness(it.createdAt, now) }
                .thenByDescending { it.createdAt },
        )
    }

    /** 新鲜度：刚发布是 [FRESH_HOURS] 分，之后每小时少 1 分，发布满三天是 0 分。 */
    fun freshness(createdAt: Long, now: Long = System.currentTimeMillis()): Int =
        ((FRESH_HOURS * HOUR - (now - createdAt)) / HOUR).toInt().coerceIn(0, FRESH_HOURS)

    /** 某个分类里的动态：先按分类筛，再排序。「关注」要传入关注的人。 */
    fun forCategory(
        posts: List<Post>,
        category: FeedCategory,
        followed: Set<String> = emptySet(),
        sort: FeedSort = FeedSort.SMART,
        now: Long = System.currentTimeMillis(),
    ): List<Post> {
        val picked = when {
            category.following -> following(posts, followed)
            category.zone != null -> inZone(posts, category.zone)
            else -> posts
        }
        return sorted(picked, sort, now)
    }

    /**
     * 「分区」里的板块：按发帖的目的分的四个（作品展示、教程攻略、求助问答、闲聊同好，见 [PostZone]），最后是漫展活动。
     * 面板里五个正好排满一行（字体放大时会换行）。固定的，不随动态变。
     */
    fun zones(): List<FeedCategory> = PostZone.entries.map(FeedCategory::of) + FeedCategory.EVENTS

    /** 热门话题：按动态数量从多到少，数量相同的先出现的在前。 */
    fun hotTopics(posts: List<Post>, limit: Int = 8): List<String> = buildList {
        posts.forEach { post -> post.topics.forEach { if (it !in this) add(it) } }
    }.sortedByDescending { topic -> posts.count { topic in it.topics } }
        .take(limit.coerceAtLeast(0))

    /** 搜索词：去掉首尾空白和开头的 #（全角的 ＃ 也算），不区分大小写。 */
    fun normalizeQuery(raw: String): String = raw.trim().trimStart('#', '＃').lowercase()

    /** 标题、文字、话题或作者昵称里带搜索词的动态；搜索词以 # 开头时只按话题找。搜索词为空时返回空列表。 */
    fun search(posts: List<Post>, users: Map<String, CommunityUser>, rawQuery: String): List<Post> {
        val query = normalizeQuery(rawQuery)
        if (query.isEmpty()) return emptyList()
        val byTopic = posts.filter { post -> post.topics.any { it.lowercase().contains(query) } }
        val leading = rawQuery.trimStart().firstOrNull()
        if (leading != null && PostTopics.isHash(leading)) return byTopic
        return posts.filter { post ->
            post.title.lowercase().contains(query) ||
                post.text.lowercase().contains(query) ||
                post in byTopic ||
                users[post.authorId]?.nickname?.lowercase()?.contains(query) == true
        }
    }

    /** 昵称里带搜索词的用户。 */
    fun matchUsers(users: Collection<CommunityUser>, rawQuery: String): List<CommunityUser> {
        val query = normalizeQuery(rawQuery)
        if (query.isEmpty()) return emptyList()
        return users.filter { it.nickname.lowercase().contains(query) }
    }

    /** 带搜索词的话题，按热门程度排序。 */
    fun matchTopics(posts: List<Post>, rawQuery: String): List<String> {
        val query = normalizeQuery(rawQuery)
        if (query.isEmpty()) return emptyList()
        return hotTopics(posts, Int.MAX_VALUE).filter { it.lowercase().contains(query) }
    }

    /** 还没结束的活动，按开始时间从近到远。 */
    fun upcomingEvents(events: List<CommunityEvent>, now: Long = System.currentTimeMillis()): List<CommunityEvent> =
        events.filter { it.endAt >= now }.sortedWith(compareBy<CommunityEvent> { it.startAt }.thenBy { it.id })

    /** 某一类型的活动，顺序同 [upcomingEvents]。 */
    fun eventsOfKind(events: List<CommunityEvent>, kind: EventKind, now: Long = System.currentTimeMillis()): List<CommunityEvent> =
        upcomingEvents(events, now).filter { it.kind == kind }

    /** 探索顶上最多放几张海报。 */
    const val POSTER_LIMIT = 3

    /** 探索顶上的海报：配了背景图、还没结束的活动，按开始时间从近到远，最多 [limit] 张。 */
    fun posters(events: List<CommunityEvent>, now: Long = System.currentTimeMillis(), limit: Int = POSTER_LIMIT): List<CommunityEvent> =
        upcomingEvents(events, now).filter { it.bannerPath != null }.take(limit.coerceAtLeast(0))

    /**
     * 轮播的第 [page] 页放第几张海报。页码一直往后数，海报按 [count] 张循环；
     * 页码是负数时也落在 0 到 count - 1 之间。一张都没有时是 0。
     */
    fun posterIndex(page: Int, count: Int): Int = if (count <= 0) 0 else ((page % count) + count) % count

    /**
     * 拍摄示例：作者勾选了「同意用作拍摄示例」的动态里的照片（置顶图在前），每张一条，沿用传入的先后顺序。
     * 没有照片或没有同意的动态不算。
     */
    fun examplePhotos(posts: List<Post>, users: Map<String, CommunityUser>): List<ExamplePhoto> =
        posts.filter { it.isExample }.flatMap { post ->
            val name = if (post.authorId == CommunityUser.ME) "我" else users[post.authorId]?.nickname ?: "用户"
            post.picturePaths.map { path -> ExamplePhoto(path = path, authorId = post.authorId, authorName = name) }
        }
}

/** 示例授权条款的占位文案，正式上线前需要项目方过目。 */
const val EXAMPLE_CONSENT_TITLE = "拍摄示例使用授权"

const val EXAMPLE_CONSENT_TEXT =
    "我同意把这条动态里的照片用作本应用的拍摄示例，展示给其他用户，帮助他们拍出合格的量体照片。" +
        "撤回同意后，可以在「我的动态」里删除这条动态。"

/**
 * 从动态文字里解析话题：`#话题` 到下一个 #、空白或结尾为止；也支持微博式的 `#话题#`。
 * 结果去掉 #，去掉首尾空白，去重并保持出现顺序。
 */
object PostTopics {

    const val MAX_LENGTH = 20

    /** 话题的井号。中文输入法在中文状态下打出来的常常是全角的「＃」，两种都认。 */
    private const val HASH = "#＃"

    private val bracketed = Regex("[$HASH]([^$HASH\\s]+)[$HASH]")
    private val bare = Regex("[$HASH]([^$HASH\\s]+)")

    /** 正文里的一个话题（从 # 到下一个 #、空白或结尾为止，也支持微博式的 `#话题#`）：界面给话题染颜色时按它找。 */
    internal val SPAN = Regex("[$HASH][^$HASH\\s]+[$HASH]?")

    fun extract(text: String): List<String> = buildList {
        var rest = text
        bracketed.findAll(rest).forEach { add(it.groupValues[1]) }
        rest = rest.replace(bracketed, " ")
        bare.findAll(rest).forEach { add(it.groupValues[1]) }
    }.map { it.trim().take(MAX_LENGTH) }
        .filter { it.isNotEmpty() }
        .distinct()

    /** 井号本身：半角或全角都算。 */
    fun isHash(char: Char): Boolean = char in HASH
}
