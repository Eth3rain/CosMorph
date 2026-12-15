package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.data.local.CommunityData
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.EventKind
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostZone
import com.eth3rain.customtailoring.markdown.Markdown
import com.eth3rain.customtailoring.markdown.mediaMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 社区的演示内容：和随包带的插画对得上，评论和活动的时间合理，旧版存档能升级。 */
class DemoCommunityTest {

    /** 固定的「现在」，这样活动的时间都可以算出来。 */
    private val now = 1_800_000_000_000L

    /**
     * 随包带的插画：「图片键 → 路径」。
     * 测试的工作目录是 app/，也兼容从仓库根目录运行，所以往上找。
     */
    private fun bundled(): Map<String, String> {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val files = mutableListOf<File>()
        while (dir != null) {
            listOf(File(dir, "src/main/assets/community"), File(dir, "app/src/main/assets/community")).forEach { folder ->
                if (folder.isDirectory) files += folder.listFiles().orEmpty()
            }
            dir = dir.parentFile
        }
        return files.filter { it.isFile && it.extension == "jpg" }.associate { it.nameWithoutExtension to it.path }
    }

    private fun key(path: String) = File(path).nameWithoutExtension

    @Test
    fun `every bundled picture is used by the demo content and nothing it uses is missing`() {
        val pictures = bundled()
        assertTrue("assets/community 里没有找到插画", pictures.size >= 40)

        val data = DemoCommunity.seed(pictures, now)

        val used = buildList {
            data.posts.forEach { addAll(it.mediaPaths) }
            data.users.forEach {
                it.avatarPath?.let(::add)
                it.coverPath?.let(::add)
            }
            data.events.forEach {
                it.coverPath?.let(::add)
                it.bannerPath?.let(::add)
                it.bannerFigurePath?.let(::add)
            }
        }.map(::key).toSet()
        // 每一张图都用上了，演示内容用到的每一张图也都在包里
        assertEquals(pictures.keys, used)
    }

    @Test
    fun `demo users have avatars and profile covers when the pictures are there`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertEquals(8, data.users.size)
        assertTrue(data.seeded)
        assertEquals(DemoCommunity.VERSION, data.seedVersion)
        assertTrue(data.users.all { it.avatarPath != null })
        assertTrue(data.users.all { it.coverPath != null })
        assertEquals(data.users.map { it.id }.distinct(), data.users.map { it.id })
    }

    @Test
    fun `without pictures the demo content still loads`() {
        val data = DemoCommunity.seed(emptyMap(), now)

        assertEquals(25, data.posts.size)
        assertTrue(data.posts.all { it.imagePaths.isEmpty() })
        assertTrue(data.users.all { it.avatarPath == null })
        assertTrue(data.events.all { it.coverPath == null && it.bannerPath == null && it.bannerFigurePath == null })
        // 没有配图的动态谈不上「用作拍摄示例」
        assertTrue(data.posts.none { it.isExample })
    }

    @Test
    fun `every demo post has a zone and every post zone has content`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertTrue(data.posts.all { it.zone != null })
        PostZone.entries.forEach { zone ->
            assertTrue("演示内容里「${zone.label}」分区是空的", CommunityQueries.inZone(data.posts, zone).isNotEmpty())
        }
    }

    @Test
    fun `most demo posts have pictures and one of them is a photo example`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertTrue(data.posts.count { it.mediaPaths.isNotEmpty() } >= 18)
        assertTrue(data.posts.any { it.imagePaths.size >= 2 })
        val examples = data.posts.filter { it.isExample }
        assertEquals(1, examples.size)
        assertTrue(examples.single().text.contains("量体"))
    }

    @Test
    fun `tutorial posts are illustrated articles with their first picture on top`() {
        val data = DemoCommunity.seed(bundled(), now)
        val byId = data.posts.associateBy { it.id }
        val measure = byId.getValue("p3")

        // 正文是 Markdown：置顶图、标题、独占一行的公式、表格都在
        assertEquals("post03_a", measure.coverPictures.single().let(::key))
        assertEquals(measure.coverPictures.single(), measure.coverPath)
        assertEquals("做 cos 服前的量体打卡", measure.title)
        assertTrue(measure.content.startsWith("做 cos 服之前"))
        assertTrue(measure.content.contains("${'$'}${'$'}"))
        assertTrue(measure.content.contains("| 部位 | 从哪量 |"))
        // 纯文字、话题、配图都是从正文里算出来的，和发布页发出去的一样
        assertEquals(Markdown.plainText(measure.content), measure.text)
        assertEquals(listOf("量体打卡", "新手向"), measure.topics)
        assertEquals(measure.coverPictures + Markdown.imagesIn(measure.content), measure.imagePaths)
        assertEquals(measure.content, measure.body)
        // 没有配图的演示动态也是图文（有公式）
        assertTrue(byId.getValue("p13").content.contains("B = B_0 + e"))
        assertTrue(data.posts.count { it.content.isNotEmpty() } >= 12)

        // 只有文字加配图的老写法也还在：置顶的是第一张配图
        val yukata = byId.getValue("p1")
        assertEquals("", yukata.content)
        assertNull(yukata.cover)
        assertEquals(yukata.imagePaths.first(), yukata.coverPath)
        // 打开时现算正文：文字后面接上置顶图以外的配图
        assertEquals(yukata.text + "\n\n" + mediaMarkdown(yukata.imagePaths[1]), yukata.body)
    }

    @Test
    fun `an article without its pictures loses the picture lines and nothing else`() {
        val measure = DemoCommunity.seed(mapOf("post03_a" to "/img/post03_a.jpg"), now).posts.first { it.id == "p3" }
        val full = DemoCommunity.seed(bundled(), now).posts.first { it.id == "p3" }

        // 只找得到这一张：它当了置顶图，正文里就不剩图了
        assertEquals(listOf("/img/post03_a.jpg"), measure.covers)
        assertEquals(listOf("/img/post03_a.jpg"), measure.imagePaths)
        // 图片键没有留在正文里
        assertFalse(measure.content.contains("{{"))
        // 文字一样
        assertEquals(full.text, measure.text)
        assertEquals(full.topics, measure.topics)
        // 一张图都没有：没有置顶
        val bare = DemoCommunity.seed(emptyMap(), now).posts.first { it.id == "p3" }
        assertTrue(bare.covers.isEmpty())
        assertNull(bare.cover)
        assertTrue(bare.imagePaths.isEmpty())
        assertEquals(full.text, bare.text)
    }

    @Test
    fun `some articles have two pictures on top to swipe through and the rest still have one`() {
        val byId = DemoCommunity.seed(bundled(), now).posts.associateBy { it.id }

        listOf("p7", "p9", "p10", "p11", "p15").forEach { id ->
            val post = byId.getValue(id)
            assertEquals(id, 2, post.coverPictures.size)
            // 两张都在置顶里，正文里就不剩图了
            assertTrue(id, Markdown.imagesIn(post.content).isEmpty())
            assertEquals(id, post.coverPictures, post.picturePaths)
        }
        assertEquals(1, byId.getValue("p3").coverPictures.size)
        assertEquals(listOf("post03_b"), Markdown.imagesIn(byId.getValue("p3").content).map(::key))
    }

    @Test
    fun `comments are newer than their posts and always point at a post that exists`() {
        val data = DemoCommunity.seed(bundled(), now)
        val posts = data.posts.associateBy { it.id }

        assertTrue(data.comments.size >= 10)
        data.comments.forEach { comment ->
            val post = posts[comment.postId]
            assertTrue("评论 ${comment.id} 指向的动态不存在", post != null)
            assertTrue("评论 ${comment.id} 比动态还早", comment.createdAt >= post!!.createdAt)
        }
    }

    @Test
    fun `events are all still ahead, in every kind, and ordered by start`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertEquals(6, data.events.size)
        assertTrue(data.events.all { it.startAt > now })
        assertTrue(data.events.all { it.endAt > it.startAt })
        assertEquals(EventKind.entries.toSet(), data.events.map { it.kind }.toSet())
        assertTrue(data.events.all { it.city.isNotBlank() && it.venue.isNotBlank() && it.summary.isNotBlank() })

        val shown = CommunityQueries.upcomingEvents(data.events, now)
        assertEquals(data.events.size, shown.size)
        assertEquals(shown.map { it.startAt }.sorted(), shown.map { it.startAt })
    }

    @Test
    fun `the hot topics offered on the search page are the ones with the most posts`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertEquals(listOf("和服", "量体打卡", "礼服"), CommunityQueries.hotTopics(data.posts).take(3))
    }

    @Test
    fun `three events are posters, the nearest first`() {
        val data = DemoCommunity.seed(bundled(), now)

        // 配了海报的三场，按开始时间从近到远；每张都有背景和人物图
        val posters = CommunityQueries.posters(data.events, now)
        assertEquals(listOf("e1", "e4", "e5"), posters.map { it.id })
        assertTrue(posters.all { it.bannerPath != null && it.bannerFigurePath != null })
        assertTrue(posters.size <= CommunityQueries.POSTER_LIMIT)
        // 别的活动没有海报
        assertTrue(data.events.filterNot { it.id in posters.map { event -> event.id } }.all { it.bannerPath == null })
    }

    @Test
    fun `events that have all finished are rolled forward and keep their covers and posters`() {
        val data = DemoCommunity.seed(bundled(), now)
        val later = now + 60 * 24 * 3_600_000L

        val rolled = DemoCommunity.rollEvents(data, later)

        // 还是那六场，封面和海报不变，时间都在新的「现在」之后；别的内容一点没动
        assertEquals(data.events.map { it.id }, rolled.events.map { it.id })
        assertEquals(data.events.map { it.coverPath }, rolled.events.map { it.coverPath })
        assertEquals(data.events.map { it.bannerPath }, rolled.events.map { it.bannerPath })
        assertEquals(data.events.map { it.bannerFigurePath }, rolled.events.map { it.bannerFigurePath })
        assertTrue(rolled.events.all { it.startAt > later })
        assertTrue(rolled.events.all { it.endAt > it.startAt })
        assertEquals(data.copy(events = rolled.events), rolled)
    }

    @Test
    fun `upgrading keeps what I posted commented and followed, and drops the old demo content`() {
        val mine = Post(
            id = "mine1", authorId = CommunityUser.ME, createdAt = 50, text = "我自己的动态 #自制成衣",
            imagePaths = listOf("/img/mine.jpg"),
        )
        // 加分区之后本人发的一条：选了分区
        val mineZoned = Post(
            id = "mine2", authorId = CommunityUser.ME, createdAt = 60, text = "我发到作品展示里的动态",
            zone = PostZone.SHOWCASE,
        )
        val old = CommunityData(
            seeded = true,
            users = listOf(CommunityUser("u_ling", "裁缝阿玲"), CommunityUser("u_gone", "第一版别的用户")),
            posts = listOf(
                Post(id = "p1", authorId = "u_ling", createdAt = 10, text = "旧演示动态 #衬衫", imagePaths = listOf("/img/old_demo.jpg")),
                mine,
                mineZoned,
            ),
            comments = listOf(
                Comment("old-c", "p1", "u_ling", 12, "旧演示评论"),
                Comment("mine-c", "p1", CommunityUser.ME, 14, "我给旧演示动态的评论"),
                Comment("mine-c2", "mine1", CommunityUser.ME, 15, "给自己的评论"),
            ),
            following = listOf("u_ling", "u_gone", "u_vanished"),
        )

        val upgraded = DemoCommunity.upgrade(old, emptyMap(), now)

        assertEquals(DemoCommunity.VERSION, upgraded.seedVersion)
        assertTrue(upgraded.seeded)
        // 本人发的原样保留（没选分区的还是没选，选了的还在那个分区里），旧演示动态被换成新版的
        assertEquals(mine, upgraded.posts.firstOrNull { it.id == "mine1" })
        assertEquals(mineZoned, upgraded.posts.firstOrNull { it.id == "mine2" })
        assertEquals(listOf("mine2"), CommunityQueries.inZone(upgraded.posts, PostZone.SHOWCASE).map { it.id }.filter { it.startsWith("mine") })
        assertTrue(upgraded.posts.none { "/img/old_demo.jpg" in it.imagePaths })
        assertTrue(upgraded.posts.any { it.id == "p1" && it.authorId != "me" })
        // 旧演示评论和挂在旧演示动态上的评论都留不住
        assertEquals(listOf("mine-c2"), upgraded.comments.filter { it.authorId == CommunityUser.ME }.map { it.id })
        assertFalse(upgraded.comments.any { it.id == "old-c" })
        // 第一版演示用户换成新版的资料，别的用户保留
        assertNotEquals("裁缝阿玲", upgraded.users.first { it.id == "u_ling" }.nickname)
        assertTrue(upgraded.users.any { it.id == "u_gone" })
        // 关注的人里只留还在的：新旧演示用户和别的用户都在，已经不存在的那个不留
        assertEquals(listOf("u_ling", "u_gone"), upgraded.following)
        // 活动也补上了
        assertEquals(6, upgraded.events.size)
        // 没给图，所以没有头像
        assertNull(upgraded.users.first { it.id == "u_gone" }.avatarPath)
        // 给了图的话，升级之后的海报也在
        val withPictures = DemoCommunity.upgrade(old, bundled(), now)
        assertTrue(withPictures.events.any { it.id == "e1" && it.bannerPath != null && it.bannerFigurePath != null })
        // 动态和评论都没有重复的（信息流靠 id 认每一条）
        assertEquals(upgraded.posts.size, upgraded.posts.map { it.id }.toSet().size)
        assertEquals(upgraded.comments.size, upgraded.comments.map { it.id }.toSet().size)
    }

    @Test
    fun `upgrading a save that still holds every demo user's posts leaves nothing twice`() {
        // 上一版留下的整份存档：八位演示用户的动态和评论都在，另外有本人发的一条动态、本人给自己写的评论、
        // 演示用户给本人的动态写的评论
        val mine = Post(id = "mine1", authorId = CommunityUser.ME, createdAt = now - 3_600_000L, text = "我自己的动态 #自制成衣")
        val previous = DemoCommunity.seed(bundled(), now - 600_000L).let {
            it.copy(
                posts = it.posts + mine,
                comments = it.comments + Comment("mine-c", "mine1", CommunityUser.ME, now - 60_000L, "给自己的评论") +
                    Comment("demo-c", "mine1", "u_tao", now - 30_000L, "演示用户给我的评论"),
                following = listOf("u_tao", "u_gone"),
                users = it.users + CommunityUser("u_gone", "别的用户"),
            )
        }

        val upgraded = DemoCommunity.upgrade(previous, bundled(), now)

        // 2026-12-11 的真机崩溃就是这个：后来加的三位演示用户的旧动态被留了下来，和新版的重复
        assertEquals(upgraded.posts.size, upgraded.posts.map { it.id }.toSet().size)
        assertEquals(upgraded.comments.size, upgraded.comments.map { it.id }.toSet().size)
        assertEquals(upgraded.users.size, upgraded.users.map { it.id }.toSet().size)
        // 演示动态全换成新版的（按这次的时间排），本人发的那条原样在最后
        val fresh = DemoCommunity.seed(bundled(), now).posts
        assertEquals(fresh + mine, upgraded.posts)
        // 本人给自己的评论留着，演示用户给本人的动态写的评论和别的一样换成新版的
        assertTrue(upgraded.comments.any { it.id == "mine-c" })
        assertFalse(upgraded.comments.any { it.id == "demo-c" })
        assertEquals(listOf("u_tao", "u_gone"), upgraded.following)
    }

    @Test
    fun `a save that already holds the same demo post twice comes out clean`() {
        // 被旧规则的升级弄重复过的存档：同一条演示动态、同一条评论各存了两份
        val previous = DemoCommunity.seed(bundled(), now - 600_000L)
        val broken = previous.copy(
            posts = previous.posts + previous.posts.filter { it.authorId in setOf("u_xi", "u_tao", "u_qing") },
            comments = previous.comments + previous.comments.take(3),
        )

        val upgraded = DemoCommunity.upgrade(broken, bundled(), now)

        assertEquals(DemoCommunity.seed(bundled(), now).posts, upgraded.posts)
        assertEquals(upgraded.comments.size, upgraded.comments.map { it.id }.toSet().size)
        assertEquals(DemoCommunity.seed(bundled(), now).comments, upgraded.comments)
    }
}
