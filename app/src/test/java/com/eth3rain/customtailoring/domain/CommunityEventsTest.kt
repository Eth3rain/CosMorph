package com.eth3rain.customtailoring.domain

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.util.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** 活动和漫展的查询规则，以及界面上用到的日期和人数格式。 */
class CommunityEventsTest {

    private val hour = 3_600_000L

    private val day = 24 * hour

    private val now = 100L * 24 * day

    private fun event(id: String, kind: EventKind, startsIn: Long, lasts: Long = day, going: Int = 0) = CommunityEvent(
        id = id,
        title = id,
        kind = kind,
        startAt = now + startsIn,
        endAt = now + startsIn + lasts,
        going = going,
    )

    @Test
    fun `upcoming events are ordered by start and finished ones are left out`() {
        val later = event("later", EventKind.CONVENTION, startsIn = 9 * day)
        val sooner = event("sooner", EventKind.CONVENTION, startsIn = 2 * day)
        // 已经结束；差一点才结束的那场还在进行中
        val finished = event("finished", EventKind.CONVENTION, startsIn = -3 * day, lasts = day)
        val running = event("running", EventKind.CONVENTION, startsIn = -hour, lasts = 2 * hour)

        val shown = CommunityQueries.upcomingEvents(listOf(later, finished, sooner, running), now)

        assertEquals(listOf("running", "sooner", "later"), shown.map { it.id })
    }

    @Test
    fun `one kind of event at a time`() {
        val convention = event("con", EventKind.CONVENTION, startsIn = day)
        val meetup = event("meet", EventKind.MEETUP, startsIn = 2 * day)
        val shoot = event("shoot", EventKind.SHOOT, startsIn = 3 * day)
        val workshop = event("class", EventKind.WORKSHOP, startsIn = 4 * day)

        val events = listOf(shoot, convention, workshop, meetup)

        assertEquals(listOf("shoot"), CommunityQueries.eventsOfKind(events, EventKind.SHOOT, now).map { it.id })
        assertEquals(emptyList<CommunityEvent>(), CommunityQueries.eventsOfKind(listOf(convention), EventKind.MEETUP, now))
    }

    @Test
    fun `every kind has a Chinese label`() {
        assertEquals(listOf("漫展", "面基", "约拍", "讲座"), EventKind.entries.map { it.label })
    }

    @Test
    fun `posters are the upcoming events that have a banner, nearest first, and only a few of them`() {
        val banner = event("banner", EventKind.CONVENTION, startsIn = 9 * day).copy(bannerPath = "/img/banner.jpg")
        val nearer = event("nearer", EventKind.MEETUP, startsIn = 2 * day)
            .copy(bannerPath = "/img/nearer.jpg", bannerFigurePath = "/img/figure.jpg")
        val finished = event("finished", EventKind.CONVENTION, startsIn = -3 * day, lasts = day).copy(bannerPath = "/img/finished.jpg")
        val plain = event("plain", EventKind.SHOOT, startsIn = day)

        // 配了背景图、还没结束的才算，人物图可有可无
        assertEquals(listOf("nearer", "banner"), CommunityQueries.posters(listOf(banner, finished, plain, nearer), now).map { it.id })
        assertEquals(emptyList<CommunityEvent>(), CommunityQueries.posters(listOf(plain, finished), now))

        // 最多三张，开始得晚的先不放
        val later = (4..6).map { event("e$it", EventKind.CONVENTION, startsIn = it * day).copy(bannerPath = "/img/e$it.jpg") }
        assertEquals(listOf("nearer", "e4", "e5"), CommunityQueries.posters(later + nearer + banner, now).map { it.id })
        assertEquals(listOf("nearer"), CommunityQueries.posters(listOf(nearer, banner), now, limit = 1).map { it.id })
    }

    @Test
    fun `a page of the carousel maps to a poster, round and round in both directions`() {
        assertEquals(listOf(0, 1, 0, 1), (0..3).map { CommunityQueries.posterIndex(it, 2) })
        assertEquals(listOf(0, 1, 2, 0), (0..3).map { CommunityQueries.posterIndex(it, 3) })
        // 往前翻，页码是负数时也落在海报上
        assertEquals(2, CommunityQueries.posterIndex(-1, 3))
        assertEquals(1, CommunityQueries.posterIndex(-3, 2))
        assertEquals(0, CommunityQueries.posterIndex(7, 0))
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 10): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `an event on one day shows one date`() {
        assertEquals("12月23日", Formats.eventDates(at(2026, 12, 23), at(2026, 12, 23, 18)))
    }

    @Test
    fun `an event over several days shows the last day without repeating the month`() {
        assertEquals("12月23日–25日", Formats.eventDates(at(2026, 12, 23), at(2026, 12, 25, 20)))
    }

    @Test
    fun `an event across months repeats only the month`() {
        assertEquals("11月30日–12月2日", Formats.eventDates(at(2026, 11, 30), at(2026, 12, 2)))
    }

    @Test
    fun `an event across years writes both dates in full`() {
        assertEquals("2026年12月30日–2027年1月2日", Formats.eventDates(at(2026, 12, 30), at(2027, 1, 2)))
    }

    @Test
    fun `events and users saved without the new fields still open`() {
        // 旧版本的存档：用户没有头像和横幅，也没有活动这个字段
        val user = AppJson.decodeFromString(CommunityUser.serializer(), """{"id":"u_old","nickname":"老用户","bio":"以前存的"}""")
        assertNull(user.avatarPath)
        assertNull(user.coverPath)

        val event = event("e", EventKind.MEETUP, day, going = 86)
        assertEquals(event, AppJson.decodeFromString(CommunityEvent.serializer(), AppJson.encodeToString(CommunityEvent.serializer(), event)))

        // 第二版存档里的活动：有封面，没有海报
        val oldEvent = AppJson.decodeFromString(
            CommunityEvent.serializer(),
            """{"id":"e_old","title":"老活动","coverPath":"/img/cover.jpg","kind":"CONVENTION","startAt":1,"endAt":2}""",
        )
        assertEquals("/img/cover.jpg", oldEvent.coverPath)
        assertNull(oldEvent.bannerPath)
        assertNull(oldEvent.bannerFigurePath)
    }

    @Test
    fun `counts below ten thousand are plain and above are in wan`() {
        assertEquals("0", Formats.count(0))
        assertEquals("9999", Formats.count(9999))
        assertEquals("1.0 万", Formats.count(10_000))
        assertEquals("2.4 万", Formats.count(23_600))
    }
}
