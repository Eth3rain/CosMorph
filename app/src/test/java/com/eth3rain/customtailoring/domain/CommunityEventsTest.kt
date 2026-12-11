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
    }

    @Test
    fun `counts below ten thousand are plain and above are in wan`() {
        assertEquals("0", Formats.count(0))
        assertEquals("9999", Formats.count(9999))
        assertEquals("1.0 万", Formats.count(10_000))
        assertEquals("2.4 万", Formats.count(23_600))
    }
}
