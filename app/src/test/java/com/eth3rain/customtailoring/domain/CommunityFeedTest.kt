package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 信息流的排序、三档标签和「分区」里的板块、每个板块里的动态。 */
class CommunityFeedTest {

    private val hour = 3_600_000L

    /** 固定的「现在」。 */
    private val now = 100L * 24 * hour

    private fun post(
        id: String,
        likes: Int,
        ageHours: Long,
        topics: List<String> = emptyList(),
        zone: PostZone? = null,
    ) = Post(
        id = id,
        authorId = "u_a",
        createdAt = now - ageHours * hour,
        text = id,
        likeCount = likes,
        topics = topics,
        zone = zone,
    )

    @Test
    fun `latest puts the newest post first`() {
        val older = post("older", likes = 50, ageHours = 10)
        val newer = post("newer", likes = 1, ageHours = 1)

        assertEquals(listOf("newer", "older"), CommunityQueries.sorted(listOf(older, newer), FeedSort.LATEST, now).map { it.id })
    }

    @Test
    fun `hot puts the most liked first and settles ties by time`() {
        val a = post("a", likes = 5, ageHours = 10)
        val b = post("b", likes = 9, ageHours = 20)
        val c = post("c", likes = 5, ageHours = 2)

        assertEquals(listOf("b", "c", "a"), CommunityQueries.sorted(listOf(a, b, c), FeedSort.HOT, now).map { it.id })
    }

    @Test
    fun `smart lets a fresh post beat an older one with a few more likes`() {
        // 新的那条：100 个赞加 71 分新鲜度；旧的：150 个赞，没有新鲜度
        val fresh = post("fresh", likes = 100, ageHours = 1)
        val older = post("older", likes = 150, ageHours = 120)

        assertEquals(listOf("fresh", "older"), CommunityQueries.sorted(listOf(older, fresh), FeedSort.SMART, now).map { it.id })

        // 赞多得多的还是排在前面
        val popular = post("popular", likes = 300, ageHours = 120)
        assertEquals(
            listOf("popular", "fresh"),
            CommunityQueries.sorted(listOf(fresh, popular), FeedSort.SMART, now).map { it.id },
        )
    }

    @Test
    fun `freshness starts at 72 and runs out after three days`() {
        assertEquals(72, CommunityQueries.freshness(now, now))
        // 发布时间在将来也不会超过满分
        assertEquals(72, CommunityQueries.freshness(now + hour, now))
        assertEquals(42, CommunityQueries.freshness(now - 30 * hour, now))
        assertEquals(1, CommunityQueries.freshness(now - 70 * hour - 30 * 60_000L, now))
        assertEquals(0, CommunityQueries.freshness(now - 72 * hour, now))
        assertEquals(0, CommunityQueries.freshness(now - 1000 * hour, now))
    }

    @Test
    fun `a post zone only shows posts published in that zone`() {
        val showcase = post("showcase", likes = 1, ageHours = 1, topics = listOf("和服", "浴衣"), zone = PostZone.SHOWCASE)
        val guide = post("guide", likes = 9, ageHours = 1, topics = listOf("礼服"), zone = PostZone.GUIDE)
        val unzoned = post("unzoned", likes = 20, ageHours = 1, topics = listOf("和服"), zone = null)
        val category = FeedCategory.of(PostZone.SHOWCASE)

        // 分区只看发动态时选的分区；没选分区的哪一档都不进，但照样在「探索」里
        assertEquals(listOf("showcase"), CommunityQueries.forCategory(listOf(guide, unzoned, showcase), category, now = now).map { it.id })
        assertEquals(listOf("guide"), CommunityQueries.inZone(listOf(guide, unzoned, showcase), PostZone.GUIDE).map { it.id })
        assertEquals(emptyList<Post>(), CommunityQueries.inZone(listOf(guide, unzoned, showcase), PostZone.HELP))
        // 话题筛选还按正文里的 #话题
        assertEquals(listOf("showcase"), CommunityQueries.inTopic(listOf(guide, showcase), "浴衣").map { it.id })
    }

    @Test
    fun `the following category needs the people I follow`() {
        val mine = post("mine", likes = 1, ageHours = 1).copy(authorId = CommunityUser.ME)
        val theirs = post("theirs", likes = 1, ageHours = 2)
        val stranger = post("stranger", likes = 1, ageHours = 3).copy(authorId = "u_b")

        val shown = CommunityQueries.forCategory(listOf(mine, stranger, theirs), FeedCategory.FOLLOWING, followed = setOf("u_a"), now = now)

        assertEquals(listOf("theirs"), shown.map { it.id })
    }

    @Test
    fun `the explore tier shows everything`() {
        val posts = listOf(post("a", likes = 1, ageHours = 1), post("b", likes = 2, ageHours = 2))

        assertEquals(posts, CommunityQueries.forCategory(posts, FeedCategory.RECOMMEND, sort = FeedSort.LATEST, now = now))
    }

    @Test
    fun `zones are the four post zones followed by events`() {
        val zones = CommunityQueries.zones()

        assertEquals(listOf("作品展示", "教程攻略", "求助问答", "闲聊同好", "漫展活动"), zones.map { it.label })
        assertEquals(PostZone.entries, zones.take(4).map { it.zone })
        assertTrue(zones.take(4).none { it.events })
        // 漫展活动是最后一个，不对应动态分区，是按活动算的
        assertEquals(FeedCategory.EVENTS, zones.last())
        assertNull(FeedCategory.EVENTS.zone)
        assertTrue(FeedCategory.EVENTS.events)
    }

    @Test
    fun `only the explore and following tiers are outside zones`() {
        assertEquals(listOf("探索", "关注"), listOf(FeedCategory.RECOMMEND.label, FeedCategory.FOLLOWING.label))
        assertFalse(FeedCategory.RECOMMEND.isZone)
        assertFalse(FeedCategory.FOLLOWING.isZone)
        assertTrue(FeedCategory.EVENTS.isZone)
        assertTrue(PostZone.entries.all { FeedCategory.of(it).isZone })
    }
}
