package com.eth3rain.customtailoring.data.mock

import com.eth3rain.customtailoring.data.local.CommunityData
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.EventKind
import com.eth3rain.customtailoring.domain.Post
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
            data.posts.forEach { addAll(it.imagePaths) }
            data.users.forEach {
                it.avatarPath?.let(::add)
                it.coverPath?.let(::add)
            }
            data.events.forEach { it.coverPath?.let(::add) }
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

        assertEquals(20, data.posts.size)
        assertTrue(data.posts.all { it.imagePaths.isEmpty() })
        assertTrue(data.users.all { it.avatarPath == null })
        assertTrue(data.events.all { it.coverPath == null })
        // 没有配图的动态谈不上「用作拍摄示例」
        assertTrue(data.posts.none { it.isExample })
    }

    @Test
    fun `most demo posts have pictures and one of them is a photo example`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertTrue(data.posts.count { it.imagePaths.isNotEmpty() } >= 18)
        assertTrue(data.posts.any { it.imagePaths.size >= 2 })
        val examples = data.posts.filter { it.isExample }
        assertEquals(1, examples.size)
        assertTrue(examples.single().text.contains("量体"))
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
    fun `the three topic categories are the topics with the most posts`() {
        val data = DemoCommunity.seed(bundled(), now)

        assertEquals(listOf("和服", "量体打卡", "礼服"), CommunityQueries.hotTopics(data.posts).take(3))
    }

    @Test
    fun `events that have all finished are rolled forward and keep their covers`() {
        val data = DemoCommunity.seed(bundled(), now)
        val later = now + 60 * 24 * 3_600_000L

        val rolled = DemoCommunity.rollEvents(data, later)

        // 还是那六场，封面不变，时间都在新的「现在」之后；别的内容一点没动
        assertEquals(data.events.map { it.id }, rolled.events.map { it.id })
        assertEquals(data.events.map { it.coverPath }, rolled.events.map { it.coverPath })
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
        val old = CommunityData(
            seeded = true,
            users = listOf(CommunityUser("u_ling", "裁缝阿玲"), CommunityUser("u_gone", "第一版别的用户")),
            posts = listOf(
                Post(id = "p1", authorId = "u_ling", createdAt = 10, text = "旧演示动态 #衬衫", imagePaths = listOf("/img/old_demo.jpg")),
                mine,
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
        // 本人发的原样保留，旧演示动态被换成新版的
        assertEquals(mine, upgraded.posts.firstOrNull { it.id == "mine1" })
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
    }
}
