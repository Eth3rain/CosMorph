package com.eth3rain.customtailoring.ui.community

import com.eth3rain.customtailoring.domain.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 瀑布流卡片上取标题、取图片比例的规则。 */
class FeedCardsTest {

    @Test
    fun `the title is the text before the first topic`() {
        assertEquals("浴衣的腰带位置比日常裤腰高 3 cm。", feedTitle("浴衣的腰带位置比日常裤腰高 3 cm。#浴衣 #和服"))
    }

    @Test
    fun `full width hashes count as topics too`() {
        assertEquals("这句话还没写完", feedTitle("这句话还没写完＃全角话题 后面的内容"))
    }

    @Test
    fun `a post that starts with a topic has no title`() {
        assertEquals("", feedTitle("#量体打卡 开头就是话题"))
    }

    @Test
    fun `surrounding spaces are trimmed`() {
        assertEquals("正文", feedTitle("  正文  #话题"))
    }

    @Test
    fun `the shown title prefers the author's own title`() {
        val post = Post(id = "p1", authorId = "u_a", createdAt = 0, text = "正文的第一句 #话题", title = "作者起的标题")

        assertEquals("作者起的标题", postTitle(post))
        // 加标题之前发的动态：用正文里第一个话题之前的那一句；开头就是话题时用第一个话题
        assertEquals("正文的第一句", postTitle(post.copy(title = "")))
        assertEquals("#量体打卡", postTitle(post.copy(text = "#量体打卡 开头就是话题", topics = listOf("量体打卡"), title = "")))
    }

    @Test
    fun `card ratios alternate between portrait and square`() {
        val ratios = (1..20).map { cardRatio("p$it") }.toSet()

        assertEquals(setOf(0.75f, 1f), ratios)
        // 同一条动态每次的比例都一样
        assertEquals(cardRatio("p3"), cardRatio("p3"))
        assertTrue(cardRatio("p3") in 0.5f..1f)
    }
}
