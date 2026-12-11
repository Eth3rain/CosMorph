package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 信息流的排序、分类入口和每个分类里的动态。 */
class CommunityFeedTest {

    private val hour = 3_600_000L

    /** 固定的「现在」。 */
    private val now = 100L * 24 * hour

    private fun post(id: String, likes: Int, ageHours: Long, topics: List<String> = emptyList()) = Post(
        id = id,
        authorId = "u_a",
        createdAt = now - ageHours * hour,
        text = id,
        likeCount = likes,
        topics = topics,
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
    fun `a topic category only shows posts with that topic`() {
        val kimono = post("kimono", likes = 1, ageHours = 1, topics = listOf("和服", "浴衣"))
        val other = post("other", likes = 9, ageHours = 1, topics = listOf("礼服"))
        val category = FeedCategory(label = "和服", topic = "和服")

        assertEquals(listOf("kimono"), CommunityQueries.forCategory(listOf(other, kimono), category, now = now).map { it.id })
        assertEquals(listOf("kimono"), CommunityQueries.inTopic(listOf(other, kimono), "浴衣").map { it.id })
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
    fun `the recommend category shows everything`() {
        val posts = listOf(post("a", likes = 1, ageHours = 1), post("b", likes = 2, ageHours = 2))

        assertEquals(posts, CommunityQueries.forCategory(posts, FeedCategory.RECOMMEND, sort = FeedSort.LATEST, now = now))
    }

    @Test
    fun `categories start with recommend following and events, then hot topics`() {
        val categories = CommunityQueries.categories(listOf("和服", "量体打卡", "礼服", "别的"))

        assertEquals(listOf("推荐", "关注", "漫展活动", "和服", "量体打卡", "礼服"), categories.map { it.label })
        assertEquals(listOf("和服", "量体打卡", "礼服"), categories.drop(3).map { it.topic })
        // 漫展活动这个分类不带话题
        assertNull(FeedCategory.EVENTS.topic)
        assertEquals(true, FeedCategory.EVENTS.events)
    }

    @Test
    fun `there are always the three fixed categories`() {
        assertEquals(3, CommunityQueries.categories(emptyList()).size)
        // 负数也不出错
        assertEquals(3, CommunityQueries.categories(listOf("和服"), count = -1).size)
    }
}
